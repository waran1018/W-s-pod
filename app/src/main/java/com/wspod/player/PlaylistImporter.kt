package com.wspod.player

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ImportResult(
    val playlist: ImportedPlaylist? = null,
    val error: String? = null
)

object PlaylistImporter {

    suspend fun importUri(
        context: Context,
        uri: Uri,
        cookieFor: (ProviderId) -> String
    ): ImportResult = withContext(Dispatchers.IO) {
        val name = queryDisplayName(context, uri)
        val text = try {
            context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        } catch (e: Exception) {
            return@withContext ImportResult(error = "读取文件失败：${e.message ?: e.javaClass.simpleName}")
        }
        if (text.isBlank()) return@withContext ImportResult(error = "文件内容为空")
        importText(context, text, name, cookieFor)
    }

    suspend fun importText(
        context: Context,
        raw: String,
        suggestedName: String,
        cookieFor: (ProviderId) -> String
    ): ImportResult {
        val text = raw.trim()
        if (text.isEmpty()) return ImportResult(error = "内容为空")
        if (text.contains("#EXT-X-", true)) {
            return ImportResult(error = "检测到 HLS(m3u8) 流，当前版本暂不支持直接播放")
        }

        val firstUrl = extractUrl(text)
        val looksLink = firstUrl != null &&
            !text.contains("#EXTINF", true) &&
            !text.startsWith("{") &&
            !text.startsWith("[") &&
            text.lines().count { it.isNotBlank() } <= 4

        if (looksLink) {
            return importLink(context, firstUrl!!, suggestedName, cookieFor)
        }

        val tracks: List<Track> = when {
            text.contains("#EXTM3U", true) || text.contains("#EXTINF", true) -> parseM3u(text)
            text.startsWith("{") || text.startsWith("[") -> parseJson(text)
            looksCsv(text) -> parseCsv(text)
            else -> parseM3u(text)
        }

        if (tracks.isEmpty()) return ImportResult(error = "没有解析到可导入的歌曲")
        val name = suggestedName.ifBlank {
            "导入歌单 " + SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
        }
        val p = ImportedPlaylistStore.add(context, name, "文本/文件", tracks)
        return ImportResult(playlist = p)
    }

    private fun queryDisplayName(context: Context, uri: Uri): String {
        var name = ""
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) name = c.getString(idx).orEmpty()
                }
            }
        } catch (e: Exception) { }
        return name
    }

    private fun extractUrl(text: String): String? {
        val m = Regex("https?://[^\\s\"'<>]+").find(text) ?: return null
        return m.value.trimEnd('.', ',', '。', '，', ')', '）', ']', '】')
    }

    private fun looksCsv(text: String): Boolean {
        val first = text.lineSequence().firstOrNull { it.isNotBlank() }?.lowercase() ?: return false
        if (!first.contains(",")) return false
        return first.contains("title") || first.contains("name") || first.contains("artist") ||
            first.contains("url") || first.contains("song") || first.contains("歌曲") || first.contains("歌名")
    }

    private fun parseM3u(text: String): List<Track> {
        val out = ArrayList<Track>()
        var duration = 0
        var title = ""
        var artist = ""
        for (raw in text.lines()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#EXTINF", true)) {
                val payload = line.substringAfter(":", "")
                val parts = payload.split(",", limit = 2)
                duration = parts.getOrNull(0)?.trim()?.toIntOrNull() ?: 0
                val meta = parts.getOrNull(1)?.trim().orEmpty()
                val sep = meta.indexOf(" - ")
                if (sep > 0) {
                    artist = meta.substring(0, sep).trim()
                    title = meta.substring(sep + 3).trim()
                } else {
                    artist = ""
                    title = meta
                }
                continue
            }
            if (line.startsWith("#")) continue
            val url = line
            if (url.startsWith("http://", true) || url.startsWith("https://", true) || url.startsWith("content://", true)) {
                val t = title.ifBlank {
                    url.substringAfterLast('/').substringBefore('?').ifBlank { "未知歌曲" }
                }
                out.add(makeLocalTrack(url, t, artist, "", duration, null))
            }
            duration = 0
            title = ""
            artist = ""
        }
        return out.distinctBy { it.key }
    }

    private fun parseJson(text: String): List<Track> {
        val trimmed = text.trim()
        var arr: JSONArray? = null
        var playlistName = ""
        if (trimmed.startsWith("[")) {
            arr = JSONArray(trimmed)
        } else {
            val root = JSONObject(trimmed)
            playlistName = root.optString("name").ifBlank { root.optString("title") }.ifBlank { root.optString("playlistName") }
            arr = root.optJSONArray("tracks")
                ?: root.optJSONArray("songs")
                ?: root.optJSONArray("items")
                ?: root.optJSONObject("playlist")?.optJSONArray("tracks")
                ?: root.optJSONObject("result")?.optJSONArray("tracks")
        }
        if (arr == null) return emptyList()
        val out = ArrayList<Track>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val title = o.firstString("title", "name", "trackName", "songname", "song_name").ifBlank { "未知歌曲" }
            val artist = extractArtists(o)
            val album = extractAlbum(o)
            val url = o.firstString("url", "contentUri", "location", "playUrl", "play_url", "previewUrl", "preview_url")
            val providerStr = o.firstString("provider", "source").lowercase()
            val id = o.firstString("id", "songmid", "mid", "hash", "FileHash", "trackId")
            val duration = o.optInt("duration", o.optInt("durationSec", (o.optLong("trackTimeMillis", 0L) / 1000L).toInt()))
            val art = o.firstString("artUrl", "artwork", "artworkUrl100", "cover", "imgurl")
            val albumId = o.firstString("albumId", "album_id", "albummid", "collectionId")
            val highHash = o.firstString("highHash", "320hash", "hqhash")
            val losslessHash = o.firstString("losslessHash", "sqhash", "flachash")
            val pid = providerFrom(providerStr)
            if (pid != null && id.isNotBlank()) {
                val isApple = pid == ProviderId.APPLE
                out.add(
                    Track(
                        key = "${pid.key}:$id",
                        provider = pid,
                        id = id,
                        title = title,
                        artist = artist,
                        album = album,
                        durationSec = duration,
                        artUrl = art.takeIf { it.startsWith("http") }?.asHttps(),
                        contentUri = if (isApple) url.takeIf { it.startsWith("http") }?.asHttps() else null,
                        redirectOnly = if (isApple) url.isBlank() else false,
                        albumId = albumId.takeIf { it.isNotBlank() },
                        highHash = highHash.takeIf { it.isNotBlank() },
                        losslessHash = losslessHash.takeIf { it.isNotBlank() }
                    )
                )
            } else if (url.startsWith("http", true) || url.startsWith("content://", true)) {
                out.add(makeLocalTrack(url, title, artist, album, duration, art))
            }
        }
        return out.distinctBy { it.key }
    }

    private fun parseCsv(text: String): List<Track> {
        val rows = text.lines().filter { it.isNotBlank() }.map { splitCsvLine(it) }
        if (rows.isEmpty()) return emptyList()
        var start = 0
        var idxTitle = 0
        var idxArtist = 1
        var idxAlbum = 2
        var idxUrl = 3
        var idxDur = 4
        var idxArt = 5
        val header = rows.first().map { it.trim().lowercase() }
        if (header.any { it == "title" || it == "name" || it == "song" || it == "歌曲" || it == "歌名" || it == "url" }) {
            start = 1
            idxTitle = header.indexOfFirst { it in listOf("title", "name", "song", "歌曲", "歌名") }.let { if (it >= 0) it else 0 }
            idxArtist = header.indexOfFirst { it in listOf("artist", "singer", "歌手") }.let { if (it >= 0) it else 1 }
            idxAlbum = header.indexOfFirst { it in listOf("album", "专辑") }.let { if (it >= 0) it else 2 }
            idxUrl = header.indexOfFirst { it in listOf("url", "contenturi", "location", "playurl", "link", "链接") }.let { if (it >= 0) it else 3 }
            idxDur = header.indexOfFirst { it in listOf("duration", "durationsec", "时长") }.let { if (it >= 0) it else 4 }
            idxArt = header.indexOfFirst { it in listOf("art", "arturl", "cover", "封面") }.let { if (it >= 0) it else 5 }
        }
        val out = ArrayList<Track>()
        for (i in start until rows.size) {
            val row = rows[i]
            val url = row.getOrNull(idxUrl)?.trim().orEmpty()
            if (!url.startsWith("http", true) && !url.startsWith("content://", true)) continue
            val title = row.getOrNull(idxTitle)?.trim().orEmpty().ifBlank { "未知歌曲" }
            val artist = row.getOrNull(idxArtist)?.trim().orEmpty().ifBlank { "未知艺术家" }
            val album = row.getOrNull(idxAlbum)?.trim().orEmpty()
            val dur = row.getOrNull(idxDur)?.trim()?.toIntOrNull() ?: 0
            val art = row.getOrNull(idxArt)?.trim().orEmpty()
            out.add(makeLocalTrack(url, title, artist, album, dur, art))
        }
        return out.distinctBy { it.key }
    }

    private fun splitCsvLine(line: String): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' && inQuotes && i + 1 < line.length && line[i + 1] == '"' -> {
                    sb.append('"'); i++
                }
                c == '"' -> inQuotes = !inQuotes
                c == ',' && !inQuotes -> {
                    out.add(sb.toString()); sb.setLength(0)
                }
                else -> sb.append(c)
            }
            i++
        }
        out.add(sb.toString())
        return out
    }

    private suspend fun importLink(
        context: Context,
        rawUrl: String,
        suggestedName: String,
        cookieFor: (ProviderId) -> String
    ): ImportResult = withContext(Dispatchers.IO) {
        val url = resolveShort(rawUrl.trim())
        val lower = url.lowercase()

        when {
            lower.contains("music.163.com") || lower.contains("163cn.tv") -> {
                val id = Regex("/playlist/(\\d+)").find(url)?.groupValues?.get(1)
                    ?: Regex("[?&#]id=(\\d+)").find(url)?.groupValues?.get(1)
                    ?: return@withContext ImportResult(error = "无法识别网易云歌单 ID")
                val tracks = try {
                    NeteaseProvider.playlistTracks(id, cookieFor(ProviderId.NETEASE))
                } catch (e: Exception) { emptyList() }
                if (tracks.isEmpty()) return@withContext ImportResult(error = "网易云歌单读取失败（可能非公开或需要登录）")
                val p = ImportedPlaylistStore.add(
                    context,
                    suggestedName.ifBlank { "网易云歌单 $id" },
                    "网易云链接",
                    tracks
                )
                return@withContext ImportResult(playlist = p)
            }
            lower.contains("y.qq.com") || lower.contains("qq.com") -> {
                val id = Regex("(?:disstid=|/taoge/|/playlist/)([A-Za-z0-9_-]+)").find(url)?.groupValues?.get(1)
                    ?: Regex("[?&]id=(\\d+)").find(url)?.groupValues?.get(1)
                    ?: return@withContext ImportResult(error = "无法识别 QQ 音乐歌单 ID")
                val tracks = try {
                    QQProvider.playlistTracks(id, cookieFor(ProviderId.QQ))
                } catch (e: Exception) { emptyList() }
                if (tracks.isEmpty()) return@withContext ImportResult(error = "QQ 音乐歌单读取失败（可能非公开或需要登录）")
                val p = ImportedPlaylistStore.add(
                    context,
                    suggestedName.ifBlank { "QQ 音乐歌单 $id" },
                    "QQ 音乐链接",
                    tracks
                )
                return@withContext ImportResult(playlist = p)
            }
            lower.contains("kugou.com") -> {
                val collection = Regex("global_collection_id=([A-Za-z0-9_-]+)").find(url)?.groupValues?.get(1)
                val id = if (collection != null) "collection:$collection" else {
                    Regex("special/single/([A-Za-z0-9_-]+)").find(url)?.groupValues?.get(1)
                        ?: Regex("specialid=(\\d+)").find(url)?.groupValues?.get(1)
                        ?: Regex("plist/list/([A-Za-z0-9_-]+)").find(url)?.groupValues?.get(1)
                }
                if (id == null) return@withContext ImportResult(error = "无法识别酷狗歌单 ID")
                val tracks = try {
                    KugouProvider.playlistTracks(id, cookieFor(ProviderId.KUGOU))
                } catch (e: Exception) { emptyList() }
                if (tracks.isEmpty()) return@withContext ImportResult(error = "酷狗歌单读取失败（可能非公开或需要登录）")
                val p = ImportedPlaylistStore.add(
                    context,
                    suggestedName.ifBlank { "酷狗歌单 $id" },
                    "酷狗链接",
                    tracks
                )
                return@withContext ImportResult(playlist = p)
            }
            lower.contains("music.apple.com") -> return@withContext importAppleLink(context, url, suggestedName)
            isDirectAudioUrl(lower) -> {
                val title = suggestedName.ifBlank {
                    url.substringAfterLast('/').substringBefore('?').ifBlank { "网络音频" }
                }
                val track = makeLocalTrack(url, title, "未知艺术家", "", 0, null)
                val p = ImportedPlaylistStore.add(context, title, "音频链接", listOf(track))
                return@withContext ImportResult(playlist = p)
            }
            else -> return@withContext ImportResult(error = "暂不支持该链接；支持网易云/QQ/酷狗公开歌单、Apple 专辑/单曲、音频直链，或改导入 M3U/JSON/CSV")
        }
    }

    private suspend fun resolveShort(url: String): String {
        val lower = url.lowercase()
        val need = lower.contains("t1.kugou.com") || lower.contains("163cn.tv") ||
            lower.contains("url.cn") || lower.contains("c6.y.qq.com") || lower.contains("c.y.qq.com")
        if (!need) return url
        return try { Http.resolve(url) ?: url } catch (e: Exception) { url }
    }

    private fun isDirectAudioUrl(lower: String): Boolean {
        val clean = lower.substringBefore('?')
        return clean.endsWith(".mp3") || clean.endsWith(".m4a") || clean.endsWith(".aac") ||
            clean.endsWith(".flac") || clean.endsWith(".ogg") || clean.endsWith(".wav")
    }

    private suspend fun importAppleLink(context: Context, url: String, suggestedName: String): ImportResult {
        if (!APPLE_FEATURE_ENABLED) return ImportResult(error = "Apple Music 已暂时关闭")
        if (url.contains("/playlist/")) {
            return ImportResult(error = "Apple Music 歌单链接需要官方开发者令牌，暂不支持；可改用 M3U/JSON 导入")
        }
        val albumId = Regex("/album/[^/]+/(\\d+)").find(url)?.groupValues?.get(1)
        if (albumId != null) {
            val tracks = try {
                AppleLocalProvider(context).albumTracks(albumId, "", "", "")
            } catch (e: Exception) { emptyList() }
            if (tracks.isEmpty()) return ImportResult(error = "Apple Music 专辑读取失败")
            val p = ImportedPlaylistStore.add(
                context,
                suggestedName.ifBlank { "Apple Music 专辑 $albumId" },
                "Apple Music 链接",
                tracks
            )
            return ImportResult(playlist = p)
        }
        val trackId = Regex("[?&]i=(\\d+)").find(url)?.groupValues?.get(1)
            ?: Regex("/song/[^/]+/(\\d+)").find(url)?.groupValues?.get(1)
        if (trackId != null) {
            val track = appleTrackById(trackId)
                ?: return ImportResult(error = "Apple Music 单曲读取失败")
            val p = ImportedPlaylistStore.add(
                context,
                suggestedName.ifBlank { track.title },
                "Apple Music 单曲链接",
                listOf(track)
            )
            return ImportResult(playlist = p)
        }
        return ImportResult(error = "无法识别该 Apple Music 链接")
    }

    private fun appleTrackById(id: String): Track? {
        return try {
            val url = "https://itunes.apple.com/lookup?id=$id&country=CN"
            val arr = JSONObject(Http.get(url, mapOf("Accept" to "application/json"))).optJSONArray("results") ?: return null
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (o.optString("wrapperType") != "track") continue
                val trackId = o.optLong("trackId", 0L).takeIf { it > 0L }?.toString() ?: continue
                val preview = o.optString("previewUrl").trim().takeIf { it.isNotBlank() }?.asHttps()
                val art = o.optString("artworkUrl100").ifBlank { o.optString("artworkUrl60") }
                    .replace("100x100bb", "600x600bb").takeIf { it.isNotBlank() }?.asHttps()
                return Track(
                    key = "apple-itunes:$trackId",
                    provider = ProviderId.APPLE,
                    id = trackId,
                    title = o.optString("trackName").ifBlank { "未知歌曲" },
                    artist = o.optString("artistName").ifBlank { "未知艺术家" },
                    album = o.optString("collectionName"),
                    durationSec = (o.optLong("trackTimeMillis", 0L) / 1000L).toInt(),
                    artUrl = art,
                    contentUri = preview,
                    redirectOnly = preview == null,
                    albumId = o.optLong("collectionId", 0L).takeIf { it > 0L }?.toString()
                )
            }
            null
        } catch (e: Exception) { null }
    }

    private fun makeLocalTrack(
        url: String,
        title: String,
        artist: String,
        album: String,
        durationSec: Int,
        artUrl: String?
    ): Track {
        val safeTitle = title.ifBlank {
            url.substringAfterLast('/').substringBefore('?').ifBlank { "未知歌曲" }
        }
        val id = sha1(url + "|" + safeTitle)
        return Track(
            key = "import:$id",
            provider = ProviderId.LOCAL,
            id = url,
            title = safeTitle,
            artist = artist.ifBlank { "未知艺术家" },
            album = album,
            durationSec = durationSec.coerceAtLeast(0),
            artUrl = artUrl?.takeIf { it.startsWith("http") }?.asHttps(),
            contentUri = url,
            redirectOnly = false
        )
    }

    private fun sha1(text: String): String {
        val bytes = MessageDigest.getInstance("SHA-1").digest(text.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder()
        for (b in bytes) sb.append("%02x".format(b))
        return sb.toString()
    }

    private fun providerFrom(s: String): ProviderId? = when {
        s.contains("netease") || s.contains("网易") -> ProviderId.NETEASE
        s.contains("qq") -> ProviderId.QQ
        s.contains("kugou") || s.contains("酷狗") -> ProviderId.KUGOU
        s.contains("apple") -> ProviderId.APPLE
        s.contains("local") || s.contains("本地") -> ProviderId.LOCAL
        else -> null
    }

    private fun JSONObject.firstString(vararg keys: String): String {
        for (k in keys) {
            if (!has(k) || isNull(k)) continue
            val v = opt(k)
            val s = when (v) {
                is String -> v
                is Number -> v.toString()
                else -> continue
            }.trim()
            if (s.isNotEmpty() && !s.equals("null", true)) return s
        }
        return ""
    }

    private fun extractArtists(o: JSONObject): String {
        val arr = o.optJSONArray("artists") ?: o.optJSONArray("ar") ?: o.optJSONArray("singer")
        if (arr != null) {
            val names = ArrayList<String>()
            for (i in 0 until arr.length()) {
                val a = arr.optJSONObject(i) ?: continue
                val n = a.firstString("name", "artistName")
                if (n.isNotBlank()) names.add(n)
            }
            if (names.isNotEmpty()) return names.joinToString(" / ")
        }
        val objArtist = o.optJSONObject("artist") ?: o.optJSONObject("ar")
        if (objArtist != null) {
            val n = objArtist.firstString("name")
            if (n.isNotBlank()) return n
        }
        return o.firstString("artist", "artistName", "singername", "singer_name", "singer").ifBlank { "未知艺术家" }
    }

    private fun extractAlbum(o: JSONObject): String {
        val objAlbum = o.optJSONObject("album") ?: o.optJSONObject("al")
        if (objAlbum != null) {
            val n = objAlbum.firstString("name", "title")
            if (n.isNotBlank()) return n
        }
        return o.firstString("album", "albumName", "albumname", "album_name").ifBlank { "" }
    }
}