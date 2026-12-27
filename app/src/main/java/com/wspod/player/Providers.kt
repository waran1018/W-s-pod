package com.wspod.player

import javax.crypto.spec.SecretKeySpec

import javax.crypto.spec.IvParameterSpec

import javax.crypto.Cipher

import java.math.BigInteger

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.Inflater

interface MusicProvider {
    val id: ProviderId
    val capabilities: ProviderCapabilities
        get() = ProviderCapabilities()
    suspend fun search(query: String, cookie: String): List<Track>
    suspend fun resolveUrl(track: Track, cookie: String, quality: String = "standard"): String?
    suspend fun lyrics(track: Track, cookie: String): List<LyricLine>
    suspend fun playlists(cookie: String): List<PlaylistInfo> = emptyList()
    suspend fun playlistTracks(playlistId: String, cookie: String): List<Track> = emptyList()
    suspend fun favorite(track: Track, cookie: String, add: Boolean): Boolean = false
    suspend fun addToPlaylist(track: Track, playlistId: String, cookie: String): Boolean = false
    suspend fun searchAlbums(query: String, cookie: String): List<AlbumInfo> = emptyList()
    suspend fun searchArtists(query: String, cookie: String): List<ArtistInfo> = emptyList()
    suspend fun albumTracks(albumId: String, albumTitle: String, albumArtist: String, cookie: String): List<Track> =
        if (albumId.isBlank() || albumId.startsWith("name:")) search((albumTitle + " " + albumArtist).trim(), cookie) else emptyList()
    suspend fun artistTracks(artistName: String, cookie: String): List<Track> = search(artistName, cookie)
    suspend fun recommendedPlaylists(cookie: String): List<PlaylistInfo> = emptyList()
}

object ProviderDiagnostics {
    private val pendingMap = ConcurrentHashMap<String, String>()
    private val resultMap = ConcurrentHashMap<String, String>()

    private fun key(provider: String, operation: String) = "$provider|$operation"

    fun clear(provider: String, operation: String) {
        val k = key(provider, operation)
        pendingMap.remove(k)
        resultMap.remove(k)
    }

    fun note(provider: String, operation: String, message: String) {
        resultMap[key(provider, operation)] = message
        Log.d("MusicProvider", "[$provider][$operation] $message")
    }

    fun response(provider: String, operation: String, root: JSONObject): String {
        val keys = ArrayList<String>()
        val it = root.keys()
        while (it.hasNext()) keys.add(it.next())
        val code = root.optInt("code", Int.MIN_VALUE)
        val status = root.optInt("status", Int.MIN_VALUE)
        val errorCode = root.optInt("error_code", Int.MIN_VALUE)
        val data = root.optJSONObject("data")
        val dataKeys = ArrayList<String>()
        if (data != null) {
            val dit = data.keys()
            while (dit.hasNext()) dataKeys.add(dit.next())
        }
        val sb = StringBuilder()
        if (code != Int.MIN_VALUE) sb.append("code=$code ")
        if (status != Int.MIN_VALUE) sb.append("status=$status ")
        if (errorCode != Int.MIN_VALUE) sb.append("errorCode=$errorCode ")
        sb.append("rootKeys=${keys.take(12)} ")
        if (dataKeys.isNotEmpty()) sb.append("dataKeys=${dataKeys.take(12)} ")
        val msg = sb.toString().trim()
        pendingMap[key(provider, operation)] = msg
        Log.d("MusicProvider", "[$provider][$operation] $msg")
        return msg
    }

    fun parsed(provider: String, operation: String, received: Int, accepted: Int) {
        val k = key(provider, operation)
        val prefix = pendingMap.remove(k).orEmpty()
        val msg = (if (prefix.isNotEmpty()) "$prefix " else "") + "received=$received accepted=$accepted"
        resultMap[k] = msg
        Log.d("MusicProvider", "[$provider][$operation] $msg")
    }

    fun failure(provider: String, operation: String, error: Throwable) {
        if (error is CancellationException) throw error
        val msg = "error=${error.javaClass.simpleName} message=${error.message?.take(80).orEmpty()}"
        resultMap[key(provider, operation)] = msg
        Log.w("MusicProvider", "[$provider][$operation] $msg")
    }

    fun lastResult(provider: String, operation: String): String? = resultMap[key(provider, operation)]
}

enum class PlaybackRoute { MEDIA3, SDK, EXTERNAL, NONE }

object MusicProviderRegistry {
    private val providers = LinkedHashMap<ProviderId, MusicProvider>()

    fun register(provider: MusicProvider) { providers[provider.id] = provider }

    fun get(id: ProviderId): MusicProvider? = providers[id]

    fun capabilities(id: ProviderId): ProviderCapabilities =
        providers[id]?.capabilities ?: ProviderCapabilities()

    fun all(): List<MusicProvider> = ProviderId.values().mapNotNull { providers[it] }
}

object PlaybackRouter {
    fun routeFor(track: Track): PlaybackRoute {
        if (track.provider == ProviderId.APPLE && !APPLE_FEATURE_ENABLED) return PlaybackRoute.NONE
        if (track.redirectOnly) return PlaybackRoute.EXTERNAL
        val caps = MusicProviderRegistry.capabilities(track.provider)
        return when {
            caps.directPlayback -> PlaybackRoute.MEDIA3
            caps.sdkPlayback -> PlaybackRoute.SDK
            caps.externalPlayback -> PlaybackRoute.EXTERNAL
            else -> PlaybackRoute.NONE
        }
    }
}

internal object Http {
    private const val UA = "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"

    fun get(url: String, headers: Map<String, String> = emptyMap(), cookie: String = ""): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"; connectTimeout = 15000; readTimeout = 15000; instanceFollowRedirects = true
            setRequestProperty("User-Agent", UA); setRequestProperty("Accept", "*/*")
            if (cookie.isNotBlank()) setRequestProperty("Cookie", cookie)
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) throw IOException("HTTP $code")
            return body
        } finally { conn.disconnect() }
    }

    fun resolve(url: String, headers: Map<String, String> = emptyMap(), cookie: String = ""): String? {
        val originHost = URL(url).host
        var current = url
        var hops = 0
        while (hops++ < 6) {
            val currentUrl = URL(current)
            val sameHost = currentUrl.host == originHost
            val conn = (currentUrl.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15000
                readTimeout = 15000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", UA)
                setRequestProperty("Range", "bytes=0-0")
                if (cookie.isNotBlank() && sameHost) setRequestProperty("Cookie", cookie)
                headers.forEach { (k, v) ->
                    if (sameHost || (!k.equals("Cookie", true) && !k.equals("Authorization", true))) {
                        setRequestProperty(k, v)
                    }
                }
            }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location") ?: return null
                    val next = URL(currentUrl, loc)
                    if (currentUrl.protocol.equals("https", true) && next.protocol.equals("http", true)) return null
                    current = next.toString()
                    continue
                }
                if (code in 200..299 || code == 416) return current
                return null
            } finally {
                conn.disconnect()
            }
        }
        return null
    }

    fun post(url: String, body: String, headers: Map<String, String> = emptyMap(), cookie: String = ""): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 15000
            readTimeout = 15000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            setRequestProperty("Accept", "*/*")
            if (cookie.isNotBlank()) setRequestProperty("Cookie", cookie)
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) throw IOException("HTTP $code")
            return text
        } finally { conn.disconnect() }
    }

    fun postFull(url: String, body: String, headers: Map<String, String> = emptyMap(), cookie: String = ""): Pair<String, List<String>> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true
            connectTimeout = 15000; readTimeout = 15000; instanceFollowRedirects = true
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            setRequestProperty("Accept", "*/*")
            if (cookie.isNotBlank()) setRequestProperty("Cookie", cookie)
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            val cookies = ArrayList<String>()
            conn.headerFields.forEach { (k, v) ->
                if (k != null && k.equals("Set-Cookie", true) && v != null) cookies.addAll(v)
            }
            if (code !in 200..299) throw IOException("HTTP $code")
            return text to cookies
        } finally { conn.disconnect() }
    }
    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
}

object LyricsParser {
    private val lrcTag = Regex("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]")
    private val richHeader = Regex("^\\[(\\d+),(\\d+)](.*)$")
    private val yrcWord = Regex("\\((\\d+),(\\d+),[-\\d]+\\)([^(]*)")
    private val krcWord = Regex("<(\\d+),(\\d+),[-\\d]+>([^<]*)")

    fun parseLrc(text: String): List<LyricLine> {
        val items = ArrayList<Pair<Long, String>>()
        text.lines().forEach { raw ->
            val line = raw.trim(); if (line.isEmpty()) return@forEach
            val ms = lrcTag.findAll(line).toList(); if (ms.isEmpty()) return@forEach
            val content = line.substring(ms.last().range.last + 1).trim(); if (content.isEmpty()) return@forEach
            ms.forEach { m ->
                val min = m.groupValues[1].toLongOrNull() ?: 0L
                val sec = m.groupValues[2].toLongOrNull() ?: 0L
                val fs = m.groupValues[3]
                val frac = when (fs.length) {
                    0 -> 0L
                    1 -> (fs.toLongOrNull() ?: 0L) * 100L
                    2 -> (fs.toLongOrNull() ?: 0L) * 10L
                    else -> fs.take(3).toLongOrNull() ?: 0L
                }
                items.add((min * 60000L + sec * 1000L + frac) to content)
            }
        }
        items.sortBy { it.first }
        return normalize(items.map { LyricLine(it.first, it.first + 5000L, it.second, emptyList()) }.toMutableList())
    }

    fun parseYrc(text: String): List<LyricLine> {
        val lines = ArrayList<LyricLine>()
        text.lines().forEach { raw ->
            val hm = richHeader.find(raw.trim()) ?: return@forEach
            val start = hm.groupValues[1].toLongOrNull() ?: return@forEach
            val dur = hm.groupValues[2].toLongOrNull() ?: 0L
            val rawWords = yrcWord.findAll(hm.groupValues[3]).mapNotNull { m ->
                val ws = m.groupValues[1].toLongOrNull() ?: return@mapNotNull null
                val wd = m.groupValues[2].toLongOrNull() ?: 0L
                val wt = m.groupValues[3]
                if (wt.isEmpty()) null else LyricWord(ws, ws + maxOf(wd, 1L), wt)
            }.toList()
            if (rawWords.isEmpty()) return@forEach
            val first = rawWords.first().startMs
            val maxEnd = rawWords.maxOf { it.endMs }
            val relative = dur > 0L && first < start && maxEnd <= dur + 1500L
            val words = rawWords.map {
                val ws = if (relative) start + it.startMs else it.startMs
                val we = if (relative) start + it.endMs else it.endMs
                LyricWord(ws, maxOf(we, ws + 1L), it.text)
            }
            val content = words.joinToString("") { it.text }.trim()
            if (content.isEmpty()) return@forEach
            val lineEnd = maxOf(start + dur, words.maxOf { it.endMs })
            lines.add(LyricLine(start, lineEnd, content, words, wordTimed = true))
        }
        return normalize(lines)
    }

    fun parseKrcText(text: String): List<LyricLine> {
        val lines = ArrayList<LyricLine>()
        text.lines().forEach { raw ->
            val hm = richHeader.find(raw.trim()) ?: return@forEach
            val start = hm.groupValues[1].toLongOrNull() ?: return@forEach
            val dur = hm.groupValues[2].toLongOrNull() ?: 0L
            val words = krcWord.findAll(hm.groupValues[3]).mapNotNull { m ->
                val off = m.groupValues[1].toLongOrNull() ?: return@mapNotNull null
                val wd = m.groupValues[2].toLongOrNull() ?: 0L
                val wt = m.groupValues[3]
                if (wt.isEmpty()) null else {
                    val ws = start + off; LyricWord(ws, ws + maxOf(wd, 1L), wt)
                }
            }.toList()
            if (words.isEmpty()) return@forEach
            val content = words.joinToString("") { it.text }.trim(); if (content.isEmpty()) return@forEach
            lines.add(LyricLine(start, start + dur, content, words, wordTimed = true))
        }
        return normalize(lines)
    }

    fun parseRich(text: String): List<LyricLine> {
        val t = text.trim(); if (t.isEmpty()) return emptyList()
        val hasKrc = Regex("<\\d+,\\d+").containsMatchIn(t)
        val hasYrc = Regex("\\(\\d+,\\d+").containsMatchIn(t) &&
            Regex("^\\[\\d+,\\d+]", RegexOption.MULTILINE).containsMatchIn(t)
        return when {
            hasKrc -> parseKrcText(t)
            hasYrc -> parseYrc(t)
            else -> parseLrc(t)
        }
    }

    fun parseQrc(text: String): List<LyricLine> {
        val lines = ArrayList<LyricLine>()
        val timeRx = Regex("\\((\\d+),(\\d+)(?:,\\d+)?\\)")
        text.lines().forEach { raw ->
            val line = raw.trim()
            val hm = richHeader.find(line) ?: return@forEach
            val start = hm.groupValues[1].toLongOrNull() ?: return@forEach
            val dur = hm.groupValues[2].toLongOrNull() ?: 0L
            val content = hm.groupValues[3]
            if (content.isBlank()) return@forEach
            val ms = timeRx.findAll(content).toList()
            if (ms.isEmpty()) {
                val txt = content.trim()
                if (txt.isNotEmpty()) {
                    val end = start + maxOf(dur, 1L)
                    lines.add(LyricLine(start, end, txt, listOf(LyricWord(start, end, txt))))
                }
                return@forEach
            }
            val timeBefore = content.trimStart().startsWith("(")
            val triples = ArrayList<Triple<Long, Long, String>>()
            if (timeBefore) {
                for (i in ms.indices) {
                    val from = ms[i].range.last + 1
                    val to = if (i + 1 < ms.size) ms[i + 1].range.first else content.length
                    val wt = if (to > from) content.substring(from, to) else ""
                    if (wt.isNotEmpty()) {
                        val ws = ms[i].groupValues[1].toLongOrNull() ?: 0L
                        val wd = ms[i].groupValues[2].toLongOrNull() ?: 0L
                        triples.add(Triple(ws, wd, wt))
                    }
                }
            } else {
                var cursor = 0
                for (i in ms.indices) {
                    val to = ms[i].range.first
                    val wt = if (to > cursor) content.substring(cursor, to) else ""
                    cursor = ms[i].range.last + 1
                    if (wt.isNotEmpty()) {
                        val ws = ms[i].groupValues[1].toLongOrNull() ?: 0L
                        val wd = ms[i].groupValues[2].toLongOrNull() ?: 0L
                        triples.add(Triple(ws, wd, wt))
                    }
                }
            }
            if (triples.isEmpty()) return@forEach
            val firstStart = triples.first().first
            val relative = firstStart < start
            val words = triples.map { (ws0, wd, wt) ->
                val ws = if (relative) start + ws0 else ws0
                LyricWord(ws, ws + maxOf(wd, 1L), wt)
            }
            val contentText = words.joinToString("") { it.text }.trim()
            if (contentText.isEmpty()) return@forEach
            val lineEnd = maxOf(start + dur, words.maxOf { it.endMs })
            lines.add(LyricLine(start, lineEnd, contentText, words, wordTimed = true))
        }
        return normalize(lines)
    }

    private fun cleanExtraText(s: String): String {
        val t = s.replace('\uFEFF', ' ').replace(Regex("\\s+"), " ").trim()
        if (t == "//" || t == "/") return ""
        if (t.startsWith("以下歌词翻译由") || t.contains("歌词翻译由文曲")) return ""
        return t
    }

    /** 翻译/罗马音：可能是 QQ 的 QRC 富文本，也可能是普通 LRC。 */
    fun parseAuxiliary(text: String): List<LyricLine> {
        val t = text.trim()
        if (t.isEmpty()) return emptyList()
        val hasTimedRich = Regex("(?m)^\\[\\d+,\\d+\\]").containsMatchIn(t)
        val parsed = if (hasTimedRich) parseQrc(t) else parseLrc(t)
        return parsed.mapNotNull { line ->
            val clean = cleanExtraText(line.text)
            if (clean.isEmpty()) null else line.copy(text = clean)
        }
    }

    /**
     * 把独立的翻译/罗马音按时间戳贴到主歌词行上。
     * 以辅助歌词行为准找最近的主歌词行：辅助歌词常常省略前奏/制作信息行，
     * 反向查找会把第一句翻译误贴到制作信息上。没有可靠近邻就留空，不猜内容。
     */
    fun attachExtras(
        lines: List<LyricLine>,
        translations: List<LyricLine> = emptyList(),
        romanizations: List<LyricLine> = emptyList(),
        translationToleranceMs: Long = 150L,
        romanizationToleranceMs: Long = 150L
    ): List<LyricLine> {
        if (lines.isEmpty()) return lines
        val tr = alignExtra(lines, translations, translationToleranceMs)
        val ro = alignExtra(lines, romanizations, romanizationToleranceMs)
        if (tr.all { it.isEmpty() } && ro.all { it.isEmpty() }) return lines
        return lines.mapIndexed { i, line ->
            line.copy(
                translation = tr[i].ifEmpty { line.translation },
                romanization = ro[i].ifEmpty { line.romanization }
            )
        }
    }

    private fun alignExtra(main: List<LyricLine>, aux: List<LyricLine>, toleranceMs: Long): Array<String> {
        val out = Array(main.size) { "" }
        if (aux.isEmpty()) return out
        val best = LongArray(main.size) { Long.MAX_VALUE }
        for (a in aux) {
            if (a.text.isBlank()) continue
            var hit = -1
            var dist = toleranceMs + 1L
            for (i in main.indices) {
                val d = kotlin.math.abs(a.startMs - main[i].startMs)
                if (d < dist) {
                    dist = d
                    hit = i
                }
            }
            if (hit >= 0 && dist < best[hit]) {
                best[hit] = dist
                out[hit] = a.text
            }
        }
        return out
    }

    private fun collectJsonTexts(value: Any?, sb: StringBuilder) {
        when (value) {
            is JSONArray -> for (i in 0 until value.length()) collectJsonTexts(value.opt(i), sb)
            is String -> sb.append(value)
            is Number, is Boolean -> sb.append(value.toString())
        }
    }

    /** 酷狗 KRC 的 [language:base64] 段：type=0 罗马音（按非空主行），type=1 翻译（按全部数字时间行）。 */
    fun attachKugouLanguage(lines: List<LyricLine>, text: String): List<LyricLine> {
        if (lines.isEmpty()) return lines
        val match = Regex("(?m)^\\[language:([^\\]\\r\\n]+)]\\s*$").find(text) ?: return lines
        val root = try {
            val bytes = java.util.Base64.getMimeDecoder().decode(match.groupValues[1].trim())
            JSONObject(String(bytes, Charsets.UTF_8))
        } catch (_: Exception) { return lines }
        val content = root.optJSONArray("content")?.takeIf { it.length() > 0 }
            ?: root.optJSONArray("contentV2")?.takeIf { it.length() > 0 }
            ?: return lines
        var transArr: JSONArray? = null
        var romaArr: JSONArray? = null
        for (i in 0 until content.length()) {
            val o = content.optJSONObject(i) ?: continue
            when (o.optInt("type", -1)) {
                0 -> if (romaArr == null) romaArr = o.optJSONArray("lyricContent")
                1 -> if (transArr == null) transArr = o.optJSONArray("lyricContent")
            }
        }
        val translationsArr: JSONArray? = transArr
        val romanizationsArr: JSONArray? = romaArr
        if (translationsArr == null && romanizationsArr == null) return lines

        val translations = HashMap<Long, String>()
        val romanizations = HashMap<Long, String>()
        val positions = HashMap<Long, Int>()
        lines.forEachIndexed { index, line -> if (!positions.containsKey(line.startMs)) positions[line.startMs] = index }
        var numericIndex = 0
        var nonEmptyIndex = 0
        for (raw in text.lines()) {
            val hm = richHeader.find(raw.trim()) ?: continue
            val start = hm.groupValues[1].toLongOrNull() ?: continue
            val body = hm.groupValues[3]
            val plain = krcWord.findAll(body).joinToString("") { it.groupValues[3] }.trim()
            val nonEmpty = plain.isNotEmpty()
            if (nonEmpty && positions.containsKey(start)) {
                if (translationsArr != null) {
                    val item = translationsArr.optJSONArray(numericIndex)
                    if (item != null) {
                        val parts = ArrayList<String>()
                        for (k in 0 until item.length()) {
                            val piece = cleanExtraText(item.optString(k))
                            if (piece.isNotEmpty()) parts.add(piece)
                        }
                        val t = cleanExtraText(parts.joinToString(" "))
                        if (t.isNotEmpty()) translations[start] = t
                    }
                }
                if (romanizationsArr != null) {
                    val item = romanizationsArr.optJSONArray(nonEmptyIndex)
                    if (item != null) {
                        val sb = StringBuilder()
                        collectJsonTexts(item, sb)
                        val t = cleanExtraText(sb.toString())
                        if (t.isNotEmpty()) romanizations[start] = t
                    }
                }
            }
            numericIndex++
            if (nonEmpty) nonEmptyIndex++
        }
        if (translations.isEmpty() && romanizations.isEmpty()) return lines
        return lines.map { line ->
            val tr = translations[line.startMs]
            val ro = romanizations[line.startMs]
            if (tr.isNullOrEmpty() && ro.isNullOrEmpty()) line
            else line.copy(
                translation = tr?.takeIf { it.isNotEmpty() } ?: line.translation,
                romanization = ro?.takeIf { it.isNotEmpty() } ?: line.romanization
            )
        }
    }

    private fun normalize(lines: MutableList<LyricLine>): List<LyricLine> {
        if (lines.isEmpty()) return lines
        lines.sortBy { it.startMs }
        val out = ArrayList<LyricLine>(lines.size)
        for (i in lines.indices) {
            val cur = lines[i]
            var end = lines.getOrNull(i + 1)?.startMs ?: (cur.startMs + 6000L)
            if (end <= cur.startMs) end = cur.startMs + 6000L
            val words: List<LyricWord> = if (cur.words.isNotEmpty()) cur.words else {
                if (cur.text.isBlank()) emptyList() else listOf(LyricWord(cur.startMs, end, cur.text))
            }
            out.add(cur.copy(endMs = end, words = words))
        }
        return out
    }
}

class LocalProvider(private val context: Context) : MusicProvider {
    override val id = ProviderId.LOCAL
    override val capabilities = ProviderCapabilities(
        localSearch = true,
        directPlayback = true
    )
    @Volatile private var cache: List<Track> = emptyList()

    private val permission: String
        get() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    fun hasPermission(): Boolean =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    suspend fun load(): List<Track> = withContext(Dispatchers.IO) {
        if (!hasPermission()) return@withContext emptyList()
        val list = ArrayList<Track>()
        try {
            val projection = arrayOf(
                MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION,
                MediaStore.MediaColumns.DISPLAY_NAME
            )
            val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} > 1000"
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, projection, selection, null,
                "${MediaStore.Audio.Media.DATE_ADDED} DESC"
            )?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                var count = 0
                while (c.moveToNext() && count < 1000) {
                    val mid = c.getLong(idCol)
                    val albumId = c.getLong(albumIdCol)
                    val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, mid)
                    val title = c.getString(titleCol)?.takeIf { it.isNotBlank() }
                        ?: c.getString(nameCol)?.substringBeforeLast('.') ?: "未知歌曲"
                    val artist = c.getString(artistCol)
                        ?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "未知艺术家"
                    val album = c.getString(albumCol)?.takeIf { it.isNotBlank() } ?: "未知专辑"
                    val art = if (albumId > 0L) "content://media/external/audio/albumart/$albumId" else null
                    list.add(
                        Track(
                            "local:$uri", ProviderId.LOCAL, uri.toString(), title, artist, album,
                            (c.getLong(durCol) / 1000L).toInt(), artUrl = art,
                            contentUri = uri.toString(), albumId = albumId.toString()
                        )
                    )
                    count++
                }
            }
        } catch (e: Exception) { Log.w("LocalProvider", "scan failed", e) }
        cache = list; list
    }

    override suspend fun search(query: String, cookie: String): List<Track> {
        val q = query.trim().lowercase(); if (q.isEmpty()) return emptyList()
        return cache.filter {
            it.title.lowercase().contains(q) ||
                it.artist.lowercase().contains(q) ||
                it.album.lowercase().contains(q)
        }.take(20)
    }

    override suspend fun resolveUrl(track: Track, cookie: String, quality: String): String? =
        track.contentUri ?: track.id.removePrefix("local:")

    override suspend fun lyrics(track: Track, cookie: String): List<LyricLine> = emptyList()

    override suspend fun playlistTracks(playlistId: String, cookie: String): List<Track> {
        if (playlistId != "local") return emptyList()
        return cache.ifEmpty { load() }
    }
}

object NeteaseProvider : MusicProvider {
    override val id = ProviderId.NETEASE
    override val capabilities = ProviderCapabilities(
        onlineSearch = true,
        albumSearch = true,
        artistSearch = true,
        lyrics = true,
        personalPlaylists = true,
        favorite = true,
        addToPlaylist = true,
        directPlayback = true,
        qualitySwitch = true
    )
    private val headers = mapOf(
        "Referer" to "https://music.163.com/",
        "Origin" to "https://music.163.com"
    )

    private fun parseSong(s: JSONObject): Track? {
        val id = s.optLong("id", 0L); if (id <= 0) return null
        val title = s.optString("name"); if (title.isBlank()) return null
        val artistsArr = s.optJSONArray("artists") ?: s.optJSONArray("ar")
        val artists = ArrayList<String>()
        if (artistsArr != null) for (j in 0 until artistsArr.length()) {
            artistsArr.optJSONObject(j)?.optString("name")
                ?.takeIf { it.isNotBlank() }?.let { artists.add(it) }
        }
        val artist = if (artists.isEmpty()) "未知艺术家" else artists.joinToString(" / ")
        val albumObj = s.optJSONObject("album") ?: s.optJSONObject("al")
        val album = albumObj?.optString("name")?.takeIf { it.isNotBlank() } ?: ""
        var pic = albumObj?.optString("picUrl")?.takeIf { it.isNotBlank() }
        if (pic == null) pic = artistsArr?.optJSONObject(0)?.optString("img1v1Url")?.takeIf { it.isNotBlank() }
        val albumIdValue = albumObj?.optLong("id", 0L)?.takeIf { it > 0L }?.toString()
        val fee = s.optInt("fee", 0)
        return Track(
            "netease:$id", ProviderId.NETEASE, id.toString(), title, artist, album,
            (s.optLong("duration", s.optLong("dt", 0L)) / 1000L).toInt(),
            artUrl = pic.asHttps(), albumId = albumIdValue,
            vip = fee == 1 || fee == 4
        )
    }

    override suspend fun search(query: String, cookie: String): List<Track> = withContext(Dispatchers.IO) {
        val enc = Http.enc(query)
        val urls = listOf(
            "https://music.163.com/api/cloudsearch/pc?s=$enc&type=1&limit=15&offset=0",
            "https://music.163.com/api/search/get/web?s=$enc&type=1&limit=15&offset=0"
        )
        for (u in urls) {
            try {
                val root = JSONObject(Http.get(u, headers, cookie))
                val songs = root.optJSONObject("result")?.optJSONArray("songs") ?: continue
                val out = ArrayList<Track>()
                for (i in 0 until songs.length()) songs.optJSONObject(i)?.let { parseSong(it)?.let { t -> out.add(t) } }
                if (out.isNotEmpty()) return@withContext out
            } catch (e: Exception) { Log.w("Netease", "search fail", e) }
        }
        emptyList()
    }

    private fun levelFor(quality: String): String = when (quality) {
        "high" -> "exhigh"
        "lossless" -> "lossless"
        "hires" -> "hires"
        else -> "standard"
    }

    private fun v1Url(id: String, level: String): String {
        val ids = Http.enc("[$id]")
        val encType = if (level == "lossless" || level == "hires") "flac" else "mp3"
        return "https://music.163.com/api/song/enhance/player/url/v1?id=$id&ids=$ids&level=$level&encodeType=$encType"
    }

    override suspend fun resolveUrl(track: Track, cookie: String, quality: String): String? = withContext(Dispatchers.IO) {
        var trialUrl: String? = null
        val desired = levelFor(quality)
        val levels = listOf(desired, "exhigh", "standard").distinct()

        for (level in levels) {
            try {
                val json = JSONObject(Http.get(v1Url(track.id, level), headers, cookie))
                val data = json.optJSONArray("data")?.optJSONObject(0) ?: continue
                val url = data.optString("url").orEmpty()
                val code = data.optInt("code", 200)
                val trial = data.optJSONObject("freeTrialInfo")
                if (url.isNotBlank() && code == 200) {
                    if (trial == null) return@withContext url
                    if (trialUrl == null) trialUrl = url
                }
            } catch (e: Exception) { Log.w("Netease", "v1 $level fail", e) }
        }

        try {
            val json = JSONObject(
                Http.get(
                    "https://music.163.com/api/song/enhance/player/url?id=${track.id}&ids=[${track.id}]&br=320000",
                    headers, cookie
                )
            )
            val data = json.optJSONArray("data")?.optJSONObject(0)
            val url = data?.optString("url").orEmpty()
            val trial = data?.optJSONObject("freeTrialInfo")
            if (url.isNotBlank()) {
                if (trial == null) return@withContext url
                if (trialUrl == null) trialUrl = url
            }
        } catch (e: Exception) { Log.w("Netease", "v0 fail", e) }

        try {
            val resolved = Http.resolve(
                "https://music.163.com/song/media/outer/url?id=${track.id}.mp3",
                headers, cookie
            )
            if (!resolved.isNullOrBlank() && !resolved.contains("/404") && !resolved.contains("error")) {
                return@withContext resolved
            }
        } catch (e: Exception) { Log.w("Netease", "outer fail", e) }

        trialUrl
    }

    private fun neteaseAux(lines: List<LyricLine>, root: JSONObject?, fromYrc: Boolean): List<LyricLine> {
        if (lines.isEmpty() || root == null) return lines
        fun raw(key: String) = root.optJSONObject(key)?.optString("lyric").orEmpty()
        fun pick(primary: String, fallback: String): Pair<List<LyricLine>, Long> {
            val p = LyricsParser.parseAuxiliary(raw(primary))
            if (p.isNotEmpty()) return p to 150L
            val f = LyricsParser.parseAuxiliary(raw(fallback))
            if (f.isNotEmpty()) return f to 900L
            return emptyList<LyricLine>() to 150L
        }
        val (tr, trTol) = if (fromYrc) pick("ytlrc", "tlyric") else pick("tlyric", "ytlrc")
        val (ro, roTol) = if (fromYrc) pick("yromalrc", "romalrc") else pick("romalrc", "yromalrc")
        if (tr.isEmpty() && ro.isEmpty()) return lines
        return LyricsParser.attachExtras(lines, tr, ro, trTol, roTol)
    }

    override suspend fun lyrics(track: Track, cookie: String): List<LyricLine> = withContext(Dispatchers.IO) {
        try {
            val urls = listOf(
                "https://music.163.com/api/song/lyric?id=${track.id}&lv=-1&kv=-1&tv=-1&yv=1&ytv=1&yrv=1",
                "https://music.163.com/api/song/lyric/v1?id=${track.id}&cp=false&lv=0&kv=0&tv=0&yv=1&ytv=0&yrv=0"
            )
            var firstRoot: JSONObject? = null
            for (u in urls) {
                try {
                    val root = JSONObject(Http.get(u, headers, cookie))
                    if (firstRoot == null) firstRoot = root
                    val yrc = root.optJSONObject("yrc")?.optString("lyric").orEmpty()
                    if (yrc.isNotBlank()) {
                        val p = LyricsParser.parseYrc(yrc)
                        if (p.isNotEmpty() && p.any { it.words.size > 1 }) return@withContext neteaseAux(p, root, true)
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                }
            }
            try {
                val key = (track.title + " " + track.artist).trim()
                val hits = KugouProvider.search(key, "")
                val hit = hits.firstOrNull {
                    it.title.equals(track.title, true) && it.artist.contains(track.artist, true)
                } ?: hits.firstOrNull { it.title.equals(track.title, true) }
                if (hit != null) {
                    val kg = KugouProvider.lyrics(hit, "")
                    if (kg.any { it.words.size > 1 }) return@withContext kg
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
            }
            val lrc = firstRoot?.optJSONObject("lrc")?.optString("lyric").orEmpty()
            if (lrc.isNotBlank()) return@withContext neteaseAux(LyricsParser.parseLrc(lrc), firstRoot, false)
            emptyList()
        } catch (e: Exception) { Log.w("Netease", "lyrics fail", e); emptyList() }
    }

    private fun parsePlaylists(arr: JSONArray?): List<PlaylistInfo> {
        val out = ArrayList<PlaylistInfo>()
        if (arr == null) return out
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optLong("id", 0L).takeIf { it > 0L } ?: o.optString("id").toLongOrNull() ?: continue
            val name = o.optString("name").ifBlank { o.optString("title") }.ifBlank { "歌单" }
            val cover = o.optString("coverImgUrl").ifBlank { o.optString("picUrl") }.ifBlank { o.optString("cover") }
            val count = o.optInt("trackCount", o.optInt("songCount", 0))
            out.add(PlaylistInfo("netease:$id", ProviderId.NETEASE, id.toString(), name, "网易云 · $count 首", cover.asHttps()))
        }
        return out
    }

    override suspend fun playlists(cookie: String): List<PlaylistInfo> = withContext(Dispatchers.IO) {
        val out = ArrayList<PlaylistInfo>()
        try {
            val acc = JSONObject(Http.get("https://music.163.com/api/nuser/account/get", headers, cookie))
            val uid = acc.optJSONObject("account")?.optLong("id", 0L)
                ?: acc.optJSONObject("profile")?.optLong("userId", 0L) ?: 0L
            if (uid > 0L) {
                val root = JSONObject(Http.get("https://music.163.com/api/user/playlist?uid=$uid&limit=100&offset=0", headers, cookie))
                out.addAll(parsePlaylists(root.optJSONArray("playlist")))
            }
        } catch (e: Exception) { Log.w("Netease", "user playlist fail", e) }
        if (out.isEmpty()) {
            try {
                val root = JSONObject(Http.get("https://music.163.com/api/personalized/playlist?limit=30", headers, cookie))
                out.addAll(parsePlaylists(root.optJSONArray("result") ?: root.optJSONArray("playlists")))
            } catch (e: Exception) { Log.w("Netease", "recommend playlist fail", e) }
        }
        out.distinctBy { it.id }.take(80)
    }

    override suspend fun playlistTracks(playlistId: String, cookie: String): List<Track> = withContext(Dispatchers.IO) {
        try {
            val root = JSONObject(Http.get("https://music.163.com/api/playlist/track/all?id=$playlistId&limit=1000&offset=0", headers, cookie))
            val songs = root.optJSONArray("songs")
            if (songs != null && songs.length() > 0) {
                val out = ArrayList<Track>()
                for (i in 0 until songs.length()) songs.optJSONObject(i)?.let { parseSong(it)?.let { t -> out.add(t) } }
                if (out.isNotEmpty()) return@withContext out
            }
        } catch (e: Exception) { Log.w("Netease", "track/all fail", e) }

        try {
            val root = JSONObject(Http.get("https://music.163.com/api/v6/playlist/detail?id=$playlistId&n=1000&s=0", headers, cookie))
            val tracks = root.optJSONObject("playlist")?.optJSONArray("tracks")
            if (tracks != null && tracks.length() > 0) {
                val out = ArrayList<Track>()
                for (i in 0 until tracks.length()) tracks.optJSONObject(i)?.let { parseSong(it)?.let { t -> out.add(t) } }
                if (out.isNotEmpty()) return@withContext out
            }
        } catch (e: Exception) { Log.w("Netease", "v6 detail fail", e) }

        try {
            val root = JSONObject(Http.get("https://music.163.com/api/playlist/detail?id=$playlistId", headers, cookie))
            val tracks = root.optJSONObject("playlist")?.optJSONArray("tracks") ?: return@withContext emptyList()
            val out = ArrayList<Track>()
            for (i in 0 until tracks.length()) tracks.optJSONObject(i)?.let { parseSong(it)?.let { t -> out.add(t) } }
            out
        } catch (e: Exception) { Log.w("Netease", "playlist detail fail", e); emptyList() }
    }

    private fun csrfFrom(cookie: String): String =
        Regex("__csrf=([^;]+)").find(cookie)?.groupValues?.get(1)?.trim().orEmpty()

    override suspend fun favorite(track: Track, cookie: String, add: Boolean): Boolean = withContext(Dispatchers.IO) {
        val ts = System.currentTimeMillis()
        val csrf = csrfFrom(cookie)
        val extra = if (csrf.isNotBlank()) "&csrf=$csrf" else ""
        val body = "alg=itembased&trackId=${track.id}&like=$add&timestamp=$ts$extra"

        try {
            val root = JSONObject(Http.post("https://music.163.com/api/radio/like", body, headers, cookie))
            if (root.optInt("code", 500) == 200) return@withContext true
        } catch (e: Exception) { Log.w("Netease", "favorite post fail", e) }

        try {
            val url = "https://music.163.com/api/radio/like?$body"
            val root = JSONObject(Http.get(url, headers, cookie))
            root.optInt("code", 500) == 200
        } catch (e: Exception) { Log.w("Netease", "favorite get fail", e); false }
    }

    override suspend fun addToPlaylist(track: Track, playlistId: String, cookie: String): Boolean = withContext(Dispatchers.IO) {
        val ts = System.currentTimeMillis()
        val csrf = csrfFrom(cookie)
        val extra = if (csrf.isNotBlank()) "&csrf=$csrf" else ""
        val trackIds = Http.enc("[${track.id}]")
        val body = "op=add&pid=$playlistId&trackIds=$trackIds&timestamp=$ts$extra"

        try {
            val root = JSONObject(Http.post("https://music.163.com/api/playlist/manipulate/tracks", body, headers, cookie))
            if (root.optInt("code", 500) == 200) return@withContext true
        } catch (e: Exception) { Log.w("Netease", "add playlist post fail", e) }

        try {
            val url = "https://music.163.com/api/playlist/manipulate/tracks?$body"
            val root = JSONObject(Http.get(url, headers, cookie))
            root.optInt("code", 500) == 200
        } catch (e: Exception) { Log.w("Netease", "add playlist get fail", e); false }
    }

    private fun parseAlbum(s: JSONObject): AlbumInfo? {
        val id = s.optLong("id", 0L)
        if (id <= 0L) return null
        val name = s.optString("name")
        if (name.isBlank()) return null
        var artist = s.optJSONObject("artist")?.optString("name").orEmpty()
        if (artist.isBlank()) {
            val arr = s.optJSONArray("artists")
            if (arr != null && arr.length() > 0) artist = arr.optJSONObject(0)?.optString("name").orEmpty()
        }
        val pic = s.optString("picUrl").ifBlank { s.optString("coverImgUrl") }.ifBlank { s.optString("img1v1Url") }
        return AlbumInfo(ProviderId.NETEASE, id.toString(), name, artist.ifBlank { "未知艺术家" }, pic.asHttps())
    }

    private fun parseArtist(s: JSONObject): ArtistInfo? {
        val id = s.optLong("id", 0L)
        if (id <= 0L) return null
        val name = s.optString("name")
        if (name.isBlank()) return null
        val pic = s.optString("picUrl").ifBlank { s.optString("img1v1Url") }.ifBlank { s.optString("cover") }
        return ArtistInfo(ProviderId.NETEASE, id.toString(), name, pic.asHttps())
    }

    override suspend fun searchAlbums(query: String, cookie: String): List<AlbumInfo> = withContext(Dispatchers.IO) {
        val enc = Http.enc(query)
        val urls = listOf(
            "https://music.163.com/api/cloudsearch/pc?s=$enc&type=10&limit=10&offset=0",
            "https://music.163.com/api/search/get/web?s=$enc&type=10&limit=10&offset=0"
        )
        for (u in urls) {
            try {
                val root = JSONObject(Http.get(u, headers, cookie))
                val arr = root.optJSONObject("result")?.optJSONArray("albums") ?: continue
                val out = ArrayList<AlbumInfo>()
                for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { parseAlbum(it)?.let { a -> out.add(a) } }
                if (out.isNotEmpty()) return@withContext out
            } catch (e: Exception) { Log.w("Netease", "search album fail", e) }
        }
        emptyList()
    }

    override suspend fun searchArtists(query: String, cookie: String): List<ArtistInfo> = withContext(Dispatchers.IO) {
        val enc = Http.enc(query)
        val urls = listOf(
            "https://music.163.com/api/cloudsearch/pc?s=$enc&type=100&limit=10&offset=0",
            "https://music.163.com/api/search/get/web?s=$enc&type=100&limit=10&offset=0"
        )
        for (u in urls) {
            try {
                val root = JSONObject(Http.get(u, headers, cookie))
                val arr = root.optJSONObject("result")?.optJSONArray("artists") ?: continue
                val out = ArrayList<ArtistInfo>()
                for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { parseArtist(it)?.let { a -> out.add(a) } }
                if (out.isNotEmpty()) return@withContext out
            } catch (e: Exception) { Log.w("Netease", "search artist fail", e) }
        }
        emptyList()
    }

    override suspend fun albumTracks(albumId: String, albumTitle: String, albumArtist: String, cookie: String): List<Track> =
        withContext(Dispatchers.IO) {
            val urls = listOf(
                "https://music.163.com/api/v1/album/$albumId",
                "https://music.163.com/api/album/$albumId"
            )
            for (url in urls) {
                try {
                    val root = JSONObject(Http.get(url, headers, cookie))
                    val songs = root.optJSONArray("songs")
                        ?: root.optJSONObject("album")?.optJSONArray("songs")
                    if (songs != null && songs.length() > 0) {
                        val out = ArrayList<Track>()
                        for (i in 0 until songs.length()) {
                            songs.optJSONObject(i)?.let { parseSong(it)?.let { t -> out.add(t) } }
                        }
                        if (out.isNotEmpty()) return@withContext out
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    Log.w("Netease", "albumTracks fail: $url", e)
                }
            }
            if (albumId.isBlank() || albumId.startsWith("name:")) {
                search((albumTitle + " " + albumArtist).trim(), cookie)
            } else emptyList()
        }

    override suspend fun artistTracks(artistName: String, cookie: String): List<Track> = search(artistName, cookie)
}

object QQProvider : MusicProvider {
    private val mediaMidCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    override val id = ProviderId.QQ
    override val capabilities = ProviderCapabilities(
        onlineSearch = true,
        albumSearch = true,
        artistSearch = true,
        lyrics = true,
        personalPlaylists = true,
        favorite = true,
        addToPlaylist = true,
        directPlayback = true,
        qualitySwitch = true
    )

    private val headers = mapOf(
        "Referer" to "https://y.qq.com/portal/player.html",
        "Origin" to "https://y.qq.com",
        "User-Agent" to "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"
    )
    private val playlistHeaders = mapOf(
        "Referer" to "https://y.qq.com/n/yqq/playlist",
        "Origin" to "https://y.qq.com",
        "User-Agent" to "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"
    )

    private fun cookieMap(cookie: String): Map<String, String> {
        val map = HashMap<String, String>()
        cookie.split(";").forEach { part ->
            val kv = part.trim(); val i = kv.indexOf('=')
            if (i > 0) map[kv.substring(0, i).trim()] = kv.substring(i + 1).trim()
        }
        return map
    }

    private fun cookieValue(map: Map<String, String>, vararg keys: String): String =
        keys.firstNotNullOfOrNull { map[it]?.takeIf { v -> v.isNotBlank() } } ?: ""

    private fun normalizeUin(raw: String): String {
        val s = raw.trim().removePrefix("o").removePrefix("O")
        val digits = s.filter { it.isDigit() }
        return digits.ifBlank { "0" }
    }

    private fun extractUin(cookie: String): String {
        val cm = cookieMap(cookie)
        return normalizeUin(cookieValue(cm, "uin", "qqmusic_uin", "p_uin", "wxuin", "o_uin"))
    }

    private fun gtkCandidates(cookie: String): List<Int> {
        val cm = cookieMap(cookie)
        val out = ArrayList<Int>()
        listOf("p_skey", "skey", "qqmusic_key", "qm_keyst").forEach { name ->
            val key = cm[name]?.takeIf { it.isNotBlank() } ?: return@forEach
            var hash = 5381
            for (c in key) hash += (hash shl 5) + c.code
            out.add(hash and 0x7fffffff)
        }
        if (out.isEmpty()) out.add(5381)
        return out.distinct()
    }

    private fun parseSong(s: JSONObject): Track? {
        val mid = s.optString("mid").ifBlank { s.optString("songmid") }.ifBlank { s.optString("songMid") }
        if (mid.isBlank()) return null
        val mediaMid = s.optString("media_mid").ifBlank { s.optString("mediaMid") }
            .ifBlank { s.optJSONObject("file")?.optString("media_mid").orEmpty() }
        if (mediaMid.isNotBlank()) mediaMidCache[mid] = mediaMid
        val title = s.optString("name").ifBlank { s.optString("title") }.ifBlank { s.optString("songname") }.ifBlank { s.optString("songName") }
        if (title.isBlank()) return null
        val singers = s.optJSONArray("singer") ?: s.optJSONArray("singerList")
        val names = ArrayList<String>()
        if (singers != null) for (j in 0 until singers.length()) {
            val o = singers.optJSONObject(j)
            val n = o?.optString("name").orEmpty().ifBlank { if (singers.opt(j) is String) singers.optString(j) else "" }
            if (n.isNotBlank()) names.add(n)
        }
        if (names.isEmpty()) {
            val single = s.optString("singername").ifBlank { s.optString("singer") }
            if (single.isNotBlank()) names.add(single)
        }
        val artist = if (names.isEmpty()) "未知艺术家" else names.joinToString(" / ")
        val albumObj = s.optJSONObject("album") ?: s.optJSONObject("al")
        val album = albumObj?.optString("name")?.takeIf { it.isNotBlank() }
            ?: albumObj?.optString("title")?.takeIf { it.isNotBlank() }
            ?: s.optString("albumname").ifBlank { s.optString("album_name") }
        val albumMid = albumObj?.optString("mid").orEmpty()
            .ifBlank { albumObj?.optString("albummid").orEmpty() }
            .ifBlank { s.optString("albummid") }
            .ifBlank { s.optString("album_mid") }
        val artUrl = if (albumMid.isNotBlank())
            "https://y.gtimg.cn/music/photo_new/T002R300x300M000$albumMid.jpg" else null
        val duration = s.optInt("interval", 0).let { if (it > 0) it else s.optInt("duration", 0) }
        val pay = s.optJSONObject("pay")
        val vip = pay?.optInt("pay_play", 0) == 1 ||
            pay?.optInt("payplay", 0) == 1 ||
            s.optInt("isonly", 0) == 1
        return Track(
            "qq:$mid", ProviderId.QQ, mid, title, artist, album,
            duration, artUrl = artUrl,
            albumId = albumMid.ifBlank { null },
            vip = vip
        )
    }

    private suspend fun searchClient(query: String, cookie: String): List<Track> = withContext(Dispatchers.IO) {
        val url = "https://c.y.qq.com/soso/fcgi-bin/client_search_cp?ct=24&qqmusic_ver=1298&new_json=1&remoteplace=txt.yqq.song&searchid=0&t=0&aggr=1&cr=1&catZhida=1&lossless=0&flag_qc=0&p=1&n=20&w=${Http.enc(query)}&g_tk=5381&loginUin=0&hostUin=0&format=json&inCharset=utf8&outCharset=utf-8&notice=0&platform=yqq.json&needNewCode=0"
        val root = JSONObject(Http.get(url, headers, cookie))
        ProviderDiagnostics.response("qq", "search_client", root)
        val list = root.optJSONObject("data")?.optJSONObject("song")?.optJSONArray("list")
            ?: return@withContext emptyList()
        val out = ArrayList<Track>()
        for (i in 0 until list.length()) list.optJSONObject(i)?.let { parseSong(it)?.let { t -> out.add(t) } }
        ProviderDiagnostics.parsed("qq", "search_client", list.length(), out.size)
        out
    }

    private fun qqMusicuSign(body: String): String {
        val md = java.security.MessageDigest.getInstance("SHA-1")
        val digest = md.digest(body.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        fun pick(vararg idx: Int): String {
            val sb = StringBuilder()
            for (i in idx) sb.append(hex[i])
            return sb.toString()
        }
        val mask = intArrayOf(89, 39, 179, 150, 218, 82, 58, 252, 177, 52, 186, 123, 120, 64, 242, 133, 143, 161, 121, 179)
        for (i in mask.indices) digest[i] = (digest[i].toInt() xor mask[i]).toByte()
        val middle = android.util.Base64
            .encodeToString(digest, android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING)
            .replace("+", "").replace("/", "").lowercase()
        return "zzc" + pick(23, 14, 6, 36, 16, 7, 19) + middle + pick(16, 1, 32, 12, 19, 27, 8, 5)
    }
    private suspend fun searchMusicu(query: String, cookie: String): List<Track> = withContext(Dispatchers.IO) {
        val searchId = java.util.UUID.randomUUID().toString().replace("-", "").uppercase() +
            (System.currentTimeMillis() % 100000L).toString().padStart(5, '0')
        val payload = JSONObject().apply {
            put("comm", JSONObject().apply {
                put("ct", "19")
                put("cv", "1859")
                put("uin", "0")
            })
            put("req_1", JSONObject().apply {
                put("module", "music.search.SearchCgiService")
                put("method", "DoSearchForQQMusicDesktop")
                put("param", JSONObject().apply {
                    put("grp", 1)
                    put("num_per_page", 20)
                    put("page_num", 1)
                    put("query", query)
                    put("remoteplace", "txt.newclient.top")
                    put("searchid", searchId)
                    put("search_type", 0)
                })
            })
        }.toString()
        val sign = qqMusicuSign(payload)
        val url = "https://u.y.qq.com/cgi-bin/musics.fcg?format=json&sign=$sign"
        val h = headers + mapOf("Content-Type" to "application/json", "Referer" to "https://y.qq.com/")
        val root = JSONObject(Http.post(url, payload, h, cookie))
        ProviderDiagnostics.response("qq", "search_musicu", root)
        val list = root.optJSONObject("req_1")?.optJSONObject("data")
            ?.optJSONObject("body")?.optJSONObject("song")?.optJSONArray("list")
            ?: root.optJSONObject("req")?.optJSONObject("data")
                ?.optJSONObject("body")?.optJSONObject("song")?.optJSONArray("list")
            ?: return@withContext emptyList()
        val out = ArrayList<Track>()
        for (i in 0 until list.length()) list.optJSONObject(i)?.let { parseSong(it)?.let { t -> out.add(t) } }
        ProviderDiagnostics.parsed("qq", "search_musicu", list.length(), out.size)
        out
    }

    override suspend fun search(query: String, cookie: String): List<Track> = withContext(Dispatchers.IO) {
        val attempts = ArrayList<String>()
        try {
            val out = searchMusicu(query, cookie)
            if (out.isNotEmpty()) {
                ProviderDiagnostics.note("qq", "search", "musicu=${out.size}")
                return@withContext out
            }
            attempts.add("musicu=0")
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            ProviderDiagnostics.failure("qq", "search_musicu", e)
            attempts.add("musicu=" + e.javaClass.simpleName)
        }
        try {
            val out = searchClient(query, cookie)
            if (out.isNotEmpty()) {
                ProviderDiagnostics.note("qq", "search", "client_search=${out.size}")
                return@withContext out
            }
            attempts.add("client_search=0")
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            ProviderDiagnostics.failure("qq", "search_client", e)
            attempts.add("client_search=" + e.javaClass.simpleName)
        }
        try {
            val out = searchSmartbox(query, cookie)
            if (out.isNotEmpty()) {
                ProviderDiagnostics.note("qq", "search", "smartbox=${out.size}")
                return@withContext out
            }
            attempts.add("smartbox=0")
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            attempts.add("smartbox=" + e.javaClass.simpleName)
        }
        ProviderDiagnostics.note("qq", "search", attempts.joinToString(" | "))
        emptyList()
    }

    private suspend fun searchSmartbox(query: String, cookie: String): List<Track> = withContext(Dispatchers.IO) {
        val url = "https://c.y.qq.com/splcloud/fcgi-bin/smartbox_new.fcg?key=${Http.enc(query)}&format=json&g_tk=5381"
        val root = JSONObject(Http.get(url, headers, cookie))
        val list = root.optJSONObject("data")?.optJSONObject("song")?.optJSONArray("itemlist")
            ?: return@withContext emptyList()
        val out = ArrayList<Track>()
        for (i in 0 until list.length()) {
            val o = list.optJSONObject(i) ?: continue
            val mid = o.optString("mid").ifBlank { o.optString("songmid") }
            if (mid.isBlank()) continue
            val name = o.optString("name").ifBlank { o.optString("title") }
            val singer = o.optString("singer").ifBlank { o.optString("singername") }
            val album = o.optString("albumname").ifBlank { o.optString("album") }
            val albumMid = o.optString("albummid")
            out.add(
                Track(
                    "qq:$mid", ProviderId.QQ, mid, name.ifBlank { "未知歌曲" },
                    singer.ifBlank { "未知艺术家" }, album, 0,
                    artUrl = if (albumMid.isNotBlank()) "https://y.gtimg.cn/music/photo_new/T002R300x300M000$albumMid.jpg" else null,
                    albumId = albumMid.takeIf { it.isNotBlank() }
                )
            )
        }
        out
    }
    private fun filenameFor(mid: String, quality: String): String = when (quality) {
        "lossless" -> "F000$mid.flac"
        "hires" -> "Q000$mid.flac"
        "high" -> "M800$mid.mp3"
        else -> "M500$mid.mp3"
    }

    private fun legacyQqResolve(mid: String, filename: String, guid: String, uin: String, cookie: String): String? {
        return try {
            val url = "https://c.y.qq.com/base/fcgi-bin/fcg_music_express_mobile3.fcg?format=json&platform=yqq&cid=205361747&songmid=$mid&filename=$filename&guid=$guid&uin=$uin&loginUin=$uin&hostUin=0&ct=24&cv=0&inCharset=utf8&outCharset=utf-8&notice=0&needNewCode=0&appid=1003103&g_tk=5381"
            val root = JSONObject(Http.get(url, headers, cookie))
            val vkey = root.optJSONObject("data")?.optJSONArray("items")?.optJSONObject(0)?.optString("vkey").orEmpty()
                .ifBlank { root.optJSONObject("req_0")?.optJSONObject("data")?.optJSONArray("midurlinfo")?.optJSONObject(0)?.optString("purl").orEmpty() }
            if (vkey.isBlank()) return null
            if (vkey.startsWith("http")) vkey
            else "https://dl.stream.qqmusic.qq.com/$filename?vkey=$vkey&guid=$guid&uin=$uin&fromtag=66"
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            null
        }
    }

    private fun decodeCookieValue(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        if (!trimmed.contains('%')) return trimmed
        return try {
            java.net.URLDecoder.decode(trimmed, "UTF-8")
        } catch (e: Exception) {
            trimmed
        }
    }
    override suspend fun resolveUrl(track: Track, cookie: String, quality: String): String? =
        withContext(Dispatchers.IO) resolve@{
            try {
                val cm = cookieMap(cookie)
                fun cv(vararg keys: String): String {
                    for (k in keys) {
                        val raw = cm[k]?.trim().orEmpty()
                        if (raw.isNotEmpty()) {
                            val dec = decodeCookieValue(raw)
                            if (dec.isNotEmpty()) return dec
                        }
                    }
                    return ""
                }
                val uin = normalizeUin(cv("uin", "qqmusic_uin", "p_uin", "wxuin", "o_uin", "luin"))
                val authRaw = listOf(cm["qm_keyst"], cm["qqmusic_key"], cm["p_skey"], cm["skey"])
                    .mapNotNull { it?.trim() }
                    .filter { it.isNotBlank() }
                val authDecoded = authRaw.map { decodeCookieValue(it) }.filter { it.isNotBlank() }
                val authList = (authRaw + authDecoded).distinct()
                val authCandidates = if (authList.isEmpty()) listOf("") else authList
                val guidCookie = cv("guid", "pgv_pvid").filter { it.isDigit() }
                val guid = guidCookie.ifBlank { (1000000000 + (Math.random() * 900000000).toLong()).toString() }
                val uinLong = uin.toLongOrNull() ?: 0L

                fun namesFor(mid: String): List<String> {
                    val out = LinkedHashSet<String>()
                    fun add(q: String) {
                        out.add(when (q) {
                            "hires" -> "Q000$mid.flac"
                            "lossless" -> "F000$mid.flac"
                            "high" -> "M800$mid.mp3"
                            else -> "M500$mid.mp3"
                        })
                    }
                    when (quality) {
                        "hires" -> {
                            add("hires"); add("lossless"); add("high"); add("standard")
                            out.add("C400$mid.m4a")
                        }
                        "lossless" -> {
                            add("lossless"); add("high"); add("standard")
                            out.add("C400$mid.m4a")
                        }
                        "high" -> {
                            add("high"); add("standard")
                            out.add("C400$mid.m4a")
                        }
                        else -> {
                            add("standard")
                            out.add("C400$mid.m4a")
                            add("high")
                            out.add("F000$mid.flac")
                        }
                    }
                    if (track.vip) {
                        out.add("M800$mid.mp3")
                        out.add("M500$mid.mp3")
                        out.add("C400$mid.m4a")
                        out.add("F000$mid.flac")
                    }
                    return out.toList()
                }

                fun toHttps(u: String): String {
                    val t = u.trim()
                    return if (t.startsWith("http://", ignoreCase = true)) "https://" + t.substring(7) else t
                }

                val cachedMedia = mediaMidCache[track.id]
                var filenames: List<String> = run {
                    val mids = ArrayList<String>()
                    cachedMedia?.let { if (it.isNotBlank()) mids.add(it) }
                    mids.add(track.id)
                    mids.distinct().flatMap { namesFor(it) }.distinct()
                }

                fun buildResult(data: JSONObject?, files: List<String>): String? {
                    if (data == null) return null
                    var sip = ""
                    val sipArr = data.optJSONArray("sip")
                    if (sipArr != null) {
                        for (i in 0 until sipArr.length()) {
                            val s = sipArr.optString(i).trim()
                            if (s.startsWith("https://", ignoreCase = true)) { sip = s; break }
                        }
                        if (sip.isBlank()) {
                            for (i in 0 until sipArr.length()) {
                                val s = sipArr.optString(i).trim()
                                if (s.isNotBlank()) { sip = s; break }
                            }
                        }
                    }
                    if (sip.isBlank()) sip = "https://ws.stream.qqmusic.qq.com/"
                    val base = toHttps(if (sip.endsWith("/")) sip else "$sip/")
                    val infoArr = data.optJSONArray("midurlinfo")
                    if (infoArr != null) {
                        for (i in 0 until infoArr.length()) {
                            val info = infoArr.optJSONObject(i) ?: continue
                            val fn = info.optString("filename").ifBlank {
                                files.getOrNull(i) ?: files.firstOrNull().orEmpty()
                            }
                            val purl = info.optString("purl").trim()
                            if (purl.isNotBlank()) {
                                return if (purl.startsWith("http://", true) || purl.startsWith("https://", true)) {
                                    toHttps(purl)
                                } else {
                                    base + purl.removePrefix("/")
                                }
                            }
                            val vkey = info.optString("vkey").trim()
                            if (vkey.isNotBlank() && fn.isNotBlank()) {
                                return "https://dl.stream.qqmusic.qq.com/$fn?vkey=$vkey&guid=$guid&uin=$uin&fromtag=66"
                            }
                        }
                    }
                    return null
                }

                suspend fun requestBatch(module: String, method: String, authst: String, files: List<String>): String? {
                    return try {
                        val mids = JSONArray()
                        val types = JSONArray()
                        val fnArr = JSONArray()
                        for (fn in files) {
                            mids.put(track.id)
                            types.put(0)
                            fnArr.put(fn)
                        }
                        val param = JSONObject().apply {
                            put("guid", guid)
                            put("songmid", mids)
                            put("songtype", types)
                            put("filename", fnArr)
                            put("uin", uin)
                            put("loginflag", 1)
                            put("platform", "20")
                        }
                        val comm = JSONObject().apply {
                            put("uin", uinLong)
                            put("format", "json")
                            put("ct", 24)
                            put("cv", 0)
                            put("platform", "20")
                            if (authst.isNotBlank()) put("authst", authst)
                        }
                        val payload = JSONObject().apply {
                            put("req_0", JSONObject().apply {
                                put("module", module)
                                put("method", method)
                                put("param", param)
                            })
                            put("comm", comm)
                        }.toString()
                        val url = "https://u.y.qq.com/cgi-bin/musicu.fcg?format=json&data=" + Http.enc(payload)
                        val root = JSONObject(Http.get(url, headers, cookie))
                        val data = root.optJSONObject("req_0")?.optJSONObject("data")
                        val result = buildResult(data, files)
                        if (!result.isNullOrBlank()) {
                            ProviderDiagnostics.note("qq", "resolve", "$method batch ok files=${files.size} auth=${authst.isNotBlank()}")
                        }
                        result
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        null
                    }
                }

                suspend fun requestOne(module: String, method: String, filename: String, authst: String): String? {
                    return try {
                        val param = JSONObject().apply {
                            put("guid", guid)
                            put("songmid", JSONArray().put(track.id))
                            put("songtype", JSONArray().put(0))
                            put("filename", JSONArray().put(filename))
                            put("uin", uin)
                            put("loginflag", 1)
                            put("platform", "20")
                        }
                        val comm = JSONObject().apply {
                            put("uin", uinLong)
                            put("format", "json")
                            put("ct", 24)
                            put("cv", 0)
                            put("platform", "20")
                            if (authst.isNotBlank()) put("authst", authst)
                        }
                        val payload = JSONObject().apply {
                            put("req_0", JSONObject().apply {
                                put("module", module)
                                put("method", method)
                                put("param", param)
                            })
                            put("comm", comm)
                        }.toString()
                        val url = "https://u.y.qq.com/cgi-bin/musicu.fcg?format=json&data=" + Http.enc(payload)
                        val root = JSONObject(Http.get(url, headers, cookie))
                        val data = root.optJSONObject("req_0")?.optJSONObject("data")
                        val result = buildResult(data, listOf(filename))
                        if (!result.isNullOrBlank()) {
                            ProviderDiagnostics.note("qq", "resolve", "$method ok file=$filename auth=${authst.isNotBlank()}")
                        }
                        result
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        null
                    }
                }

                suspend fun lookupMediaMid(): String? {
                    return try {
                        val payload = JSONObject().apply {
                            put("comm", JSONObject().apply {
                                put("ct", 24)
                                put("cv", 0)
                                put("uin", uinLong)
                                put("format", "json")
                            })
                            put("req", JSONObject().apply {
                                put("module", "music.pf_song_detail_svr")
                                put("method", "get_song_detail_yqq")
                                put("param", JSONObject().apply {
                                    put("song_type", 0)
                                    put("song_mid", track.id)
                                })
                            })
                        }.toString()
                        val url = "https://u.y.qq.com/cgi-bin/musicu.fcg?format=json&data=" + Http.enc(payload)
                        val root = JSONObject(Http.get(url, headers, cookie))
                        val ti = root.optJSONObject("req")?.optJSONObject("data")?.optJSONObject("track_info")
                        val mm = ti?.optString("media_mid").orEmpty().trim()
                        if (mm.isNotBlank() && mm != track.id) mm else null
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        null
                    }
                }

                val methods = listOf(
                    "vkey.GetVkeyServer" to "CgiGetVkey",
                    "music.vkey.GetVkey" to "UrlGetVkey",
                    "vkey.GetVkeyServer" to "GetVkey"
                )

                for (auth in authCandidates.take(4)) {
                    for ((module, method) in methods) {
                        val r = requestBatch(module, method, auth, filenames)
                        if (!r.isNullOrBlank()) return@resolve r
                    }
                }
                for (auth in authCandidates.take(4)) {
                    for ((module, method) in methods) {
                        for (fn in filenames) {
                            val r = requestOne(module, method, fn, auth)
                            if (!r.isNullOrBlank()) return@resolve r
                        }
                    }
                }
                for (fn in filenames) {
                    val legacy = legacyQqResolve(track.id, fn, guid, uin, cookie)
                    if (!legacy.isNullOrBlank()) {
                        ProviderDiagnostics.note("qq", "resolve", "legacy ok file=$fn")
                        return@resolve toHttps(legacy)
                    }
                }

                if (cachedMedia.isNullOrBlank()) {
                    val looked = lookupMediaMid()
                    if (looked != null && looked.isNotBlank()) {
                        mediaMidCache[track.id] = looked
                        filenames = (namesFor(looked) + filenames).distinct()
                        ProviderDiagnostics.note("qq", "resolve", "media_mid=$looked")
                        for ((module, method) in methods) {
                            val r = requestBatch(module, method, authCandidates.first(), filenames)
                            if (!r.isNullOrBlank()) return@resolve r
                        }
                        for (fn in filenames) {
                            val legacy = legacyQqResolve(track.id, fn, guid, uin, cookie)
                            if (!legacy.isNullOrBlank()) return@resolve toHttps(legacy)
                        }
                    }
                }

                ProviderDiagnostics.note("qq", "resolve", "no playable url for ${track.id} uin=$uin auth=${authList.size} files=${filenames.size}")
                null
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                ProviderDiagnostics.failure("qq", "resolve", e)
                null
            }
        }



    private fun qqQrcInflate(bytes: ByteArray): String? {
        val maxStart = minOf(8, maxOf(0, bytes.size - 1))
        for (start in 0..maxStart) {
            for (raw in booleanArrayOf(false, true)) {
                try {
                    val inf = java.util.zip.Inflater(raw)
                    inf.setInput(bytes, start, bytes.size - start)
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    while (!inf.finished()) {
                        val n = inf.inflate(buf)
                        if (n == 0) {
                            if (inf.needsInput() || inf.needsDictionary()) break
                        } else out.write(buf, 0, n)
                    }
                    inf.end()
                    val s = out.toString("UTF-8")
                    if (s.isNotBlank() && (s.contains("[") || s.contains("Lyric") || s.startsWith("<"))) return s
                } catch (_: Exception) { }
            }
        }
        return null
    }

    private fun qqQrcDecrypt(input: String): String? {
        val s = input.trim()
        if (s.isEmpty()) return null
        if (s.contains("LyricContent") || s.contains("[0,") || s.contains("[ti:")) {
            Log.i("WspodQqLyric", "qrc plain len=${s.length} head=${s.take(80)}")
            return s
        }
        val dec = QrcDes.decryptHex(s)
        Log.i("WspodQqLyric", "qrc decrypt in=${s.length} out=${dec?.length ?: -1} head=${dec?.take(120) ?: ""}")
        return dec
    }

    private fun qqQrcUnescape(s: String): String {
        var t = s
        t = Regex("&#(\\d+);").replace(t) { m ->
            val code = m.groupValues[1].toIntOrNull()
            if (code != null && code in 1..0x10FFFF) String(Character.toChars(code)) else m.value
        }
        t = Regex("&#x([0-9a-fA-F]+);").replace(t) { m ->
            val code = m.groupValues[1].toIntOrNull(16)
            if (code != null && code in 1..0x10FFFF) String(Character.toChars(code)) else m.value
        }
        t = t.replace("&quot;", "\"").replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">")
        t = t.replace("&amp;", "&")
        return t
    }
    private fun qqQrcContent(text: String): String? {
        val m = Regex("LyricContent=\"([^\"]*)\"").find(text)
        if (m != null) return qqQrcUnescape(m.groupValues[1])
        val m1 = Regex("LyricContent=\"([\\s\\S]*?)\"\\s*/?>").find(text)
        if (m1 != null) return qqQrcUnescape(m1.groupValues[1])
        val m2 = Regex("<Lyric_1[^>]*>([\\s\\S]*?)</Lyric_1>").find(text)
        if (m2 != null) return qqQrcUnescape(m2.groupValues[1])
        return null
    }

    private fun qqExtractQrcText(raw: String): String? {
        val t = raw.trim()
        if (t.isEmpty()) return null
        qqQrcContent(t)?.let { return it }
        val candidates = ArrayList<String>()
        try {
            val o = JSONObject(t)
            for (k in listOf("qrc", "lyric", "content")) {
                val v = o.optString(k)
                if (v.isNotBlank()) candidates.add(v)
            }
            val d = o.optJSONObject("data")
            if (d != null) {
                for (k in listOf("qrc", "lyric", "content")) {
                    val v = d.optString(k)
                    if (v.isNotBlank()) candidates.add(v)
                }
            }
        } catch (_: Exception) { }
        if (t.startsWith("[") || t.contains("[0,") || t.contains("(0,")) candidates.add(t)
        for (c in candidates) {
            val decoded = if (c.contains("[") || c.contains("(")) c else qqQrcDecrypt(c)
            if (!decoded.isNullOrBlank()) {
                val content = qqQrcContent(decoded) ?: decoded
                if (content.contains("[") || content.contains("(")) return decodeEntities(content)
            }
        }
        return null
    }

    private fun qqDecodeAux(raw: String): String? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        val timed = Regex("(?m)^\\[\\d+,\\d+\\]").containsMatchIn(s)
        val lrcLine = Regex("(?m)^\\[\\d{1,3}:\\d{1,2}").containsMatchIn(s)
        if (s.contains("LyricContent") || timed || s.contains("[ti:") || lrcLine) return s
        val hex = s.length >= 16 && s.length % 2 == 0 &&
            s.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }
        if (hex) {
            val dec = qqQrcDecrypt(s)
            if (!dec.isNullOrBlank()) return dec
        }
        val plainBase64 = try { String(Base64.decode(s, Base64.DEFAULT), Charsets.UTF_8) } catch (_: Exception) { null }
        if (!plainBase64.isNullOrBlank() &&
            (plainBase64.contains("LyricContent") || plainBase64.contains("[ti:") ||
                Regex("(?m)^\\[\\d{1,3}:\\d{1,2}").containsMatchIn(plainBase64))
        ) return plainBase64
        return qqQrcDecrypt(s)
    }

    private fun parseQqAux(raw: String, kind: String): List<LyricLine> {
        if (raw.isBlank()) return emptyList()
        return try {
            val dec = qqDecodeAux(raw) ?: return emptyList()
            val text = qqQrcContent(dec) ?: dec
            val parsed = LyricsParser.parseAuxiliary(text)
            Log.i("WspodQqLyric", "$kind lines=${parsed.size} len=${text.length}")
            parsed
        } catch (e: Exception) {
            Log.w("WspodQqLyric", "$kind parse fail: ${e.message}")
            emptyList()
        }
    }

    override suspend fun lyrics(track: Track, cookie: String): List<LyricLine> = withContext(Dispatchers.IO) {
        var qqTransRaw = ""
        var qqRomaRaw = ""
        fun finish(lines: List<LyricLine>): List<LyricLine> {
            if (lines.isEmpty() || (qqTransRaw.isBlank() && qqRomaRaw.isBlank())) return lines
            val trans = parseQqAux(qqTransRaw, "trans")
            val roma = parseQqAux(qqRomaRaw, "roma")
            if (trans.isEmpty() && roma.isEmpty()) return lines
            return LyricsParser.attachExtras(lines, trans, roma, translationToleranceMs = 150L, romanizationToleranceMs = 150L)
        }
        try {
            try {
                val body = "{\"comm\":{\"ct\":24,\"cv\":0,\"uin\":\"0\"},\"req_0\":{\"module\":\"music.musichallSong.PlayLyricInfo\",\"method\":\"GetPlayLyricInfo\",\"param\":{\"songMID\":\"${track.id}\",\"songID\":0,\"type\":1,\"qrc\":1,\"crypt\":1,\"trans\":1,\"roma\":1,\"lrc_t\":0}}}"
                val postHeaders = headers + mapOf("Content-Type" to "application/json", "Referer" to "https://y.qq.com/")
                val resp = Http.post("https://u.y.qq.com/cgi-bin/musicu.fcg", body, postHeaders, cookie)
                val root = JSONObject(resp)
                val d = root.optJSONObject("req_0")?.optJSONObject("data")
                val songId = d?.optString("songID").orEmpty()
                val lyric = d?.optString("lyric").orEmpty()
                val qrc = d?.optString("qrc").orEmpty()
                qqTransRaw = d?.optString("trans").orEmpty()
                qqRomaRaw = d?.optString("roma").orEmpty()
                Log.i("WspodQqLyric", "musicu id=${track.id} songId=$songId lyricLen=${lyric.length} qrcLen=${qrc.length} crypt=${d?.optInt("crypt", -1)} head=${lyric.take(32)}")
                for (cand in listOf(lyric, qrc)) {
                    if (cand.length > 20) {
                        val dec = qqQrcDecrypt(cand)
                        if (!dec.isNullOrBlank()) {
                            val text = qqQrcContent(dec) ?: dec
                            Log.i("WspodQqLyric", "content len=${text.length} head=${text.take(120)}")
                            val q = LyricsParser.parseQrc(text)
                            Log.i("WspodQqLyric", "parseQrc lines=${q.size} multi=${q.count { it.words.size > 1 }}")
                            if (q.isNotEmpty() && q.any { it.words.size > 1 }) return@withContext finish(q)
                            val parsed = LyricsParser.parseRich(text)
                            Log.i("WspodQqLyric", "parseRich lines=${parsed.size} multi=${parsed.count { it.words.size > 1 }}")
                            if (parsed.isNotEmpty() && parsed.any { it.words.size > 1 }) return@withContext finish(parsed)
                        }
                    }
                }
                if (songId.isNotBlank() && songId != "0") {
                    val u = "https://c.y.qq.com/qqmusic/fcgi-bin/lyric_download.fcg?version=15&miniversion=82&lrctype=4&musicid=$songId&format=json"
                    val raw = Http.get(u, headers, cookie)
                    val m = Regex("<!\\[CDATA\\[([\\s\\S]*?)\\]\\]>").find(raw)
                    val cdata = m?.groupValues?.get(1)?.trim().orEmpty()
                    Log.i("WspodQqLyric", "lyric_download songId=$songId cdataLen=${cdata.length}")
                    if (cdata.isNotEmpty()) {
                        val dec = qqQrcDecrypt(cdata)
                        if (!dec.isNullOrBlank()) {
                            val text = qqQrcContent(dec) ?: dec
                            Log.i("WspodQqLyric", "dl content len=${text.length} head=${text.take(120)}")
                            val q = LyricsParser.parseQrc(text)
                            Log.i("WspodQqLyric", "dl parseQrc lines=${q.size} multi=${q.count { it.words.size > 1 }}")
                            if (q.isNotEmpty() && q.any { it.words.size > 1 }) return@withContext finish(q)
                            val parsed = LyricsParser.parseRich(text)
                            Log.i("WspodQqLyric", "dl parseRich lines=${parsed.size} multi=${parsed.count { it.words.size > 1 }}")
                            if (parsed.isNotEmpty() && parsed.any { it.words.size > 1 }) return@withContext finish(parsed)
                        }
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w("WspodQqLyric", "musicu fail: ${e.message}")
            }

            val url = "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid=${track.id}&format=json&nobase64=1&g_tk=5381&lrctype=4"
            val raw = JSONObject(Http.get(url, headers, cookie)).optString("lyric").orEmpty()
            if (raw.isBlank()) {
                Log.i("WspodQqLyric", "fcg empty")
                return@withContext emptyList()
            }
            val text = if (raw.contains('[')) decodeEntities(raw)
            else decodeEntities(String(Base64.decode(raw, Base64.DEFAULT), Charsets.UTF_8))
            Log.i("WspodQqLyric", "fcg fallback len=${text.length} head=${text.take(100)}")
            val plain = qqQrcContent(text)
            if (plain != null && (plain.contains("[0,") || plain.contains("("))) {
                val q = LyricsParser.parseQrc(plain)
                Log.i("WspodQqLyric", "fcg parseQrc lines=${q.size} multi=${q.count { it.words.size > 1 }}")
                if (q.isNotEmpty() && q.any { it.words.size > 1 }) return@withContext finish(q)
                val parsed = LyricsParser.parseRich(plain)
                Log.i("WspodQqLyric", "fcg parseRich lines=${parsed.size} multi=${parsed.count { it.words.size > 1 }}")
                if (parsed.isNotEmpty() && parsed.any { it.words.size > 1 }) return@withContext finish(parsed)
            }
            val lrc = LyricsParser.parseLrc(text)
            Log.i("WspodQqLyric", "fallback LRC lines=${lrc.size}")
            finish(lrc)
        } catch (e: Exception) { Log.w("QQ", "lyrics fail", e); emptyList() }
    }

    private fun decodeEntities(s: String): String {
        var out = s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
            .replace("&quot;", "\"").replace("&apos;", "'").replace("&#39;", "'")
        out = Regex("&#(\\d+);").replace(out) { m ->
            m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: m.value
        }
        out = Regex("&#x([0-9a-fA-F]+);").replace(out) { m ->
            m.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: m.value
        }
        return out
    }

    private fun parseDissList(arr: JSONArray?): List<PlaylistInfo> {
        val out = ArrayList<PlaylistInfo>()
        if (arr == null) return out

        fun readInt(o: JSONObject, vararg keys: String): Int {
            for (k in keys) {
                val n = when (val v = o.opt(k)) {
                    is Number -> v.toInt()
                    is String -> v.trim().toIntOrNull() ?: 0
                    else -> 0
                }
                if (n > 0) return n
            }
            return 0
        }

        fun readText(o: JSONObject, vararg keys: String): String {
            for (k in keys) {
                val s = o.optString(k).trim()
                if (s.isNotBlank() && s != "null" && s != "[]") return s
            }
            return ""
        }

        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = readText(o, "dissid", "diss_id", "dissId", "tid", "id")
            if (id.isBlank() || id == "0") continue

            val title = readText(o, "dissname", "diss_name", "dissName", "title", "name")
                .ifBlank { "QQ 歌单" }

            var cover = readText(
                o,
                "logo", "diss_cover", "disscover", "cover", "coverUrl", "cover_url",
                "picurl", "picUrl", "imgurl", "img", "diss_pic"
            )
            if (cover.isBlank()) {
                cover = o.optJSONObject("cover")?.let { readText(it, "url", "pic", "img") }.orEmpty()
            }
            if (cover.isBlank()) {
                cover = o.optJSONObject("pic")?.let { readText(it, "url", "pic", "img") }.orEmpty()
            }

            val count = readInt(
                o,
                "song_cnt", "song_count", "songnum", "song_num", "songNum",
                "total_song_num", "total_song_count", "song_total", "songcount"
            )
            val subtitle = if (count > 0) "QQ 音乐 · $count 首" else "QQ 音乐"
            val artUrl = if (cover.isBlank()) null else cover.asHttps()

            out.add(PlaylistInfo("qq:$id", ProviderId.QQ, id, title, subtitle, artUrl))
        }
        return out
    }

    override suspend fun playlists(cookie: String): List<PlaylistInfo> = withContext(Dispatchers.IO) {
        val out = ArrayList<PlaylistInfo>()
        val uin = extractUin(cookie)
        if (uin == "0") {
            ProviderDiagnostics.note("qq", "playlists", "missing uin in cookie")
            return@withContext emptyList()
        }
        val urls = ArrayList<String>()
        gtkCandidates(cookie).forEach { g ->
            urls.add("https://c.y.qq.com/rsc/fcgi-bin/fcg_user_created_diss?hostuin=$uin&sin=0&size=100&format=json&inCharset=utf8&outCharset=utf-8&notice=0&platform=yqq.json&needNewCode=0&g_tk=$g")
            urls.add("https://c.y.qq.com/rsc/fcgi-bin/fcg_user_created_diss?hostuin=$uin&format=json&inCharset=utf8&outCharset=utf-8&notice=0&platform=yqq.json&needNewCode=0&g_tk=$g")
        }
        for (u in urls.distinct()) {
            try {
                val root = JSONObject(Http.get(u, playlistHeaders, cookie))
                ProviderDiagnostics.response("qq", "playlists", root)
                val data = root.optJSONObject("data")
                val list = parseDissList(
                    data?.optJSONArray("disslist")
                        ?: data?.optJSONArray("list")
                        ?: data?.optJSONArray("v_disslist")
                )
                if (list.isNotEmpty()) {
                    out.addAll(list)
                    ProviderDiagnostics.note("qq", "playlists", "received=${list.size}")
                    break
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                ProviderDiagnostics.failure("qq", "playlists", e)
            }
        }
        if (out.isEmpty()) ProviderDiagnostics.note("qq", "playlists", "no personal playlists returned")
        out.distinctBy { it.id }.take(100)
    }

    override suspend fun recommendedPlaylists(cookie: String): List<PlaylistInfo> = withContext(Dispatchers.IO) {
        try {
            val url = "https://c.y.qq.com/splcloud/fcgi-bin/fcg_get_diss_by_tag.fcg?picmid=1&rnd=0.123&g_tk=5381&format=json&inCharset=utf8&outCharset=utf-8&notice=0&platform=yqq.json&needNewCode=0&categoryId=10000000&sortId=5&sin=0&ein=29"
            val root = JSONObject(Http.get(url, playlistHeaders, cookie))
            ProviderDiagnostics.response("qq", "recommended", root)
            val data = root.optJSONObject("data")
            val list = parseDissList(data?.optJSONArray("disslist") ?: data?.optJSONArray("list"))
            ProviderDiagnostics.note("qq", "recommended", "received=${list.size}")
            list.map { it.copy(subtitle = it.subtitle + " · 推荐") }.distinctBy { it.id }.take(80)
        } catch (e: Exception) {
            ProviderDiagnostics.failure("qq", "recommended", e)
            emptyList()
        }
    }

    override suspend fun playlistTracks(playlistId: String, cookie: String): List<Track> = withContext(Dispatchers.IO) {
        val g = gtkCandidates(cookie).first()
        val urls = listOf(
            "https://c.y.qq.com/qzone/fcg-bin/fcg_ucc_getcdinfo_byids_cp.fcg?type=1&json=1&utf8=1&onlysong=0&new_format=1&disstid=$playlistId&format=json&g_tk=$g&inCharset=utf8&outCharset=utf-8&notice=0&platform=yqq.json&needNewCode=0",
            "https://c.y.qq.com/qzone/fcg-bin/fcg_ucc_getcdinfo_byids_cp.fcg?type=1&json=1&utf8=1&onlysong=0&disstid=$playlistId&format=json&g_tk=$g&inCharset=utf8&outCharset=utf-8&notice=0&platform=yqq.json&needNewCode=0",
            "https://i.y.qq.com/qzone-music/fcg-bin/fcg_ucc_getcdinfo_byids_cp.fcg?type=1&json=1&utf8=1&onlysong=0&disstid=$playlistId&format=json&g_tk=$g&inCharset=utf8&outCharset=utf-8&notice=0&platform=yqq.json&needNewCode=0"
        )
        for (u in urls) {
            try {
                val root = JSONObject(Http.get(u, playlistHeaders, cookie))
                ProviderDiagnostics.response("qq", "playlist_tracks", root)
                val cdlist = root.optJSONArray("cdlist") ?: continue
                val songlist = cdlist.optJSONObject(0)?.optJSONArray("songlist") ?: continue
                val out = ArrayList<Track>()
                for (i in 0 until songlist.length()) {
                    songlist.optJSONObject(i)?.let { parseSong(it)?.let { t -> out.add(t) } }
                }
                if (out.isNotEmpty()) {
                    ProviderDiagnostics.note("qq", "playlist_tracks", "received=${songlist.length()} accepted=${out.size}")
                    return@withContext out
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                ProviderDiagnostics.failure("qq", "playlist_tracks", e)
            }
        }
        emptyList()
    }

    private suspend fun addSongToTid(track: Track, tid: String, cookie: String): Boolean = withContext(Dispatchers.IO) {
        val uin = extractUin(cookie)
        if (uin == "0") return@withContext false
        for (g in gtkCandidates(cookie)) {
            try {
                val url = "https://c.y.qq.com/splcloud/fcgi-bin/fcg_music_add2song_by_tid.fcg?format=json&inCharset=utf8&outCharset=utf-8&notice=0&platform=yqq.json&needNewCode=0&uin=$uin&tid=$tid&songmid=${track.id}&songtype=0&g_tk=$g&loginUin=$uin&hostUin=0&appid=1003103"
                val root = JSONObject(Http.get(url, playlistHeaders, cookie))
                val code = root.optInt("code", -1)
                if (code == 0 || code == 1 || root.optString("message") == "ok") return@withContext true
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w("QQ", "add2song fail", e)
            }
        }
        false
    }

    override suspend fun favorite(track: Track, cookie: String, add: Boolean): Boolean {
        if (!add) {
            ProviderDiagnostics.note("qq", "favorite", "取消收藏未实现")
            return false
        }
        return addSongToTid(track, "201", cookie)
    }

    override suspend fun addToPlaylist(track: Track, playlistId: String, cookie: String): Boolean {
        return addSongToTid(track, playlistId, cookie)
    }

    private fun parseAlbum(s: JSONObject): AlbumInfo? {
        val mid = s.optString("albummid").ifBlank { s.optString("mid") }
        if (mid.isBlank()) return null
        val name = s.optString("albumname").ifBlank { s.optString("name") }.ifBlank { s.optString("title") }
        if (name.isBlank()) return null
        val artist = s.optString("singername").ifBlank { s.optString("singer") }.ifBlank { "未知艺术家" }
        val cover = s.optString("pic").ifBlank { s.optString("cover") }
        val art = if (cover.isNotBlank()) cover.asHttps()
        else "https://y.gtimg.cn/music/photo_new/T002R300x300M000$mid.jpg"
        return AlbumInfo(ProviderId.QQ, mid, name, artist, art)
    }

    private fun parseArtist(s: JSONObject): ArtistInfo? {
        val mid = s.optString("mid").ifBlank { s.optString("singermid") }
        if (mid.isBlank()) return null
        val name = s.optString("name").ifBlank { s.optString("singername") }
        if (name.isBlank()) return null
        val pic = s.optString("pic").ifBlank { s.optString("avatar") }
        val art = if (pic.isNotBlank()) pic.asHttps()
        else "https://y.gtimg.cn/music/photo_new/T001R300x300M000$mid.jpg"
        return ArtistInfo(ProviderId.QQ, mid, name, art)
    }

    override suspend fun searchAlbums(query: String, cookie: String): List<AlbumInfo> = withContext(Dispatchers.IO) {
        try {
            val url = "https://c.y.qq.com/soso/fcgi-bin/client_search_cp?ct=24&qqmusic_ver=1298&new_json=1&remoteplace=txt.yqq.album&t=2&aggr=1&cr=1&catZhida=1&lossless=0&flag_qc=0&p=1&n=10&w=${Http.enc(query)}&g_tk=5381&loginUin=0&hostUin=0&format=json&inCharset=utf8&outCharset=utf-8&notice=0&platform=yqq.json&needNewCode=0"
            val root = JSONObject(Http.get(url, headers, cookie))
            ProviderDiagnostics.response("qq", "albums", root)
            val data = root.optJSONObject("data")
            val list = data?.optJSONObject("album")?.optJSONArray("list") ?: data?.optJSONArray("album")
            if (list != null && list.length() > 0) {
                val out = ArrayList<AlbumInfo>()
                for (i in 0 until list.length()) list.optJSONObject(i)?.let { parseAlbum(it)?.let { a -> out.add(a) } }
                if (out.isNotEmpty()) {
                    ProviderDiagnostics.parsed("qq", "albums", list.length(), out.size)
                    return@withContext out.take(10)
                }
            }
            ProviderDiagnostics.note("qq", "albums", "empty")
            emptyList()
        } catch (e: Exception) {
            ProviderDiagnostics.failure("qq", "albums", e)
            emptyList()
        }
    }

    override suspend fun searchArtists(query: String, cookie: String): List<ArtistInfo> = withContext(Dispatchers.IO) {
        try {
            val url = "https://c.y.qq.com/soso/fcgi-bin/client_search_cp?ct=24&qqmusic_ver=1298&new_json=1&remoteplace=txt.yqq.singer&t=1&aggr=1&cr=1&catZhida=1&lossless=0&flag_qc=0&p=1&n=10&w=${Http.enc(query)}&g_tk=5381&loginUin=0&hostUin=0&format=json&inCharset=utf8&outCharset=utf-8&notice=0&platform=yqq.json&needNewCode=0"
            val root = JSONObject(Http.get(url, headers, cookie))
            ProviderDiagnostics.response("qq", "artists", root)
            val data = root.optJSONObject("data")
            val list = data?.optJSONObject("singer")?.optJSONArray("list") ?: data?.optJSONArray("singer")
            if (list != null && list.length() > 0) {
                val out = ArrayList<ArtistInfo>()
                for (i in 0 until list.length()) list.optJSONObject(i)?.let { parseArtist(it)?.let { a -> out.add(a) } }
                if (out.isNotEmpty()) {
                    ProviderDiagnostics.parsed("qq", "artists", list.length(), out.size)
                    return@withContext out.take(10)
                }
            }
            ProviderDiagnostics.note("qq", "artists", "empty")
            emptyList()
        } catch (e: Exception) {
            ProviderDiagnostics.failure("qq", "artists", e)
            emptyList()
        }
    }

    override suspend fun albumTracks(albumId: String, albumTitle: String, albumArtist: String, cookie: String): List<Track> =
        withContext(Dispatchers.IO) {
            val urls = listOf(
                "https://c.y.qq.com/v8/fcg-bin/fcg_v8_album_info_cp.fcg?albummid=$albumId&format=json&inCharset=utf8&outCharset=utf-8&notice=0&platform=yqq.json&needNewCode=0",
                "https://i.y.qq.com/v8/fcg-bin/fcg_v8_album_info_cp.fcg?albummid=$albumId&format=json&inCharset=utf8&outCharset=utf-8&notice=0&platform=yqq.json&needNewCode=0"
            )
            for (url in urls) {
                try {
                    val root = JSONObject(Http.get(url, headers, cookie))
                    ProviderDiagnostics.response("qq", "album_tracks", root)
                    val data = root.optJSONObject("data")
                    val list = data?.optJSONArray("list") ?: data?.optJSONArray("songs")
                    if (list != null && list.length() > 0) {
                        val out = ArrayList<Track>()
                        for (i in 0 until list.length()) list.optJSONObject(i)?.let { parseSong(it)?.let { t -> out.add(t) } }
                        if (out.isNotEmpty()) return@withContext out
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    ProviderDiagnostics.failure("qq", "album_tracks", e)
                }
            }
            if (albumId.isBlank() || albumId.startsWith("name:")) search((albumTitle + " " + albumArtist).trim(), cookie) else emptyList()
        }

    override suspend fun artistTracks(artistName: String, cookie: String): List<Track> = search(artistName, cookie)
}
internal fun kgUidFromToken(token: String): String {
    val t = token.trim()
    if (t.isEmpty()) return ""
    if (t.all { it.isDigit() } && t.length >= 5) return t
    fun matchUid(s: String): String {
        val patterns = listOf(
            Regex("(?i)(?:uid|userid|user_id)[=:_-](\\d{5,})"),
            Regex("^(\\d{5,})[_|:.]"),
            Regex("[_|:.](\\d{5,})$")
        )
        for (p in patterns) {
            val m = p.find(s)
            if (m != null) return m.groupValues[1]
        }
        return ""
    }
    matchUid(t).let { if (it.isNotBlank()) return it }
    try {
        val decoded = String(android.util.Base64.decode(t, android.util.Base64.DEFAULT))
        matchUid(decoded).let { if (it.isNotBlank()) return it }
        val m = Regex("\\d{6,10}").find(decoded)
        if (m != null) return m.value
    } catch (_: Exception) { }
    return ""
}
data class KgLoginOutcome(
    val ok: Boolean,
    val message: String,
    val token: String,
    val uid: String,
    val vipToken: String = "",
    val vipType: String = "",
    val t1: String = ""
)
object KugouProvider : MusicProvider {
    private val kgFailCache = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val kgEncodeCache = java.util.concurrent.ConcurrentHashMap<String, String>()
    private const val KG_PREVIEW_MIN_BYTES = 200 * 1024
    private val kgEncryptedAudioExts = setOf("kgm", "kgma", "vpr", "mflac", "mgg")
    override val id = ProviderId.KUGOU
    override val capabilities = ProviderCapabilities(
        onlineSearch = true,
        albumSearch = true,
        artistSearch = true,
        lyrics = true,
        personalPlaylists = true,
        favorite = false,
        addToPlaylist = false,
        directPlayback = true,
        qualitySwitch = true
    )

    private val headers = mapOf(
        "Referer" to "https://www.kugou.com/",
        "User-Agent" to "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"
    )
    private val searchHosts = listOf(
        "https://mobilecdn.kugou.com",
        "https://mobiles.kugou.com",
        "https://msearchcdn.kugou.com"
    )

    private enum class KugouPlaylistType { SPECIAL, USER_LIST, COLLECTION }
    private data class KugouPlaylistKey(val type: KugouPlaylistType, val value: String)

    private fun cookieMap(cookie: String): Map<String, String> {
        val map = HashMap<String, String>()
        cookie.split(";").forEach { part ->
            val kv = part.trim(); val i = kv.indexOf('=')
            if (i > 0) map[kv.substring(0, i).trim()] = kv.substring(i + 1).trim()
        }
        return map
    }

    private fun coverUrl(raw: String?): String? {
        val cleaned = raw?.trim()?.replace("{size}", "240")?.replace("{width}", "240")?.replace("{height}", "240")
        if (cleaned.isNullOrBlank()) return null
        return cleaned.asHttps()
    }

    private fun JSONObject.firstText(vararg keys: String): String {
        for (key in keys) {
            if (!has(key) || isNull(key)) continue
            val value = opt(key)
            if (value !is String && value !is Number) continue
            val text = value.toString().trim()
            if (text.isNotEmpty() && !text.equals("null", ignoreCase = true)) return text
        }
        return ""
    }

    private fun JSONObject.firstInt(vararg keys: String): Int {
        for (key in keys) {
            if (!has(key) || isNull(key)) continue
            val value = opt(key)?.toString()?.toIntOrNull()
            if (value != null) return value
        }
        return 0
    }

    private fun cleanKugouText(text: String): String =
        text.replace(Regex("</?em>", RegexOption.IGNORE_CASE), "").trim()

    private fun parseSearchSong(s: JSONObject): Track? {
        val hash = s.firstText("hash", "FileHash", "fileHash", "file_hash", "Hash")
        try { Log.i("WspodKgSearch", "hashLen=${hash.length} raw=" + s.toString().take(3000)) } catch (_: Exception) { }
        if (hash.isBlank()) return null
        val filename = cleanKugouText(s.firstText("filename", "FileName", "fileName", "file_name"))
        val parts = filename.split(" - ", limit = 2)
        val title = cleanKugouText(
            s.firstText("songname", "SongName", "song_name", "audio_name", "title")
        ).ifBlank { parts.getOrNull(1)?.trim().orEmpty() }.ifBlank { filename }
        if (title.isBlank()) return null
        val artist = cleanKugouText(
            s.firstText("singername", "singer_name", "SingerName", "singerName", "artist")
        ).ifBlank {
            if (parts.size == 2) parts[0].trim() else ""
        }.ifBlank { "未知艺术家" }
        val album = cleanKugouText(s.firstText("album_name", "albumname", "AlbumName", "albumName"))
        val albumId = s.firstText("album_id", "albumid", "AlbumID", "albumId")
        val duration = s.firstInt("duration", "Duration", "durationSec").coerceAtLeast(0)
        val tp = s.optJSONObject("trans_param") ?: s.optJSONObject("TransParam")
        val cover = tp?.firstText("union_cover", "cover", "imgurl").orEmpty().ifBlank {
            s.firstText("imgurl", "img", "ImgUrl", "album_img", "AlbumImg", "cover", "Cover", "Image")
        }
        val high = s.firstText("320hash", "hash_320", "HQFileHash", "hqhash")
        val lossless = s.firstText("sqhash", "flachash", "hash_sq", "SQFileHash")
        val encodeRaw = s.firstText("encode_album_audio_id", "EMixSongID", "emixsongid", "encodeAlbumAudioId", "album_audio_id", "mixsongid")
        val encodeId = if (encodeRaw.length >= 15 || encodeRaw.contains("_")) encodeRaw else ""
        val albumAudioId = s.firstText("album_audio_id", "AlbumAudioID", "mixsongid").takeIf { it.isNotBlank() }
        val privilege = s.firstInt("privilege", "Privilege")
        val payType = s.firstInt("pay_type", "payType")
        val vip = privilege == 8 || privilege == 10 || payType == 3
        return Track(
            "kugou:$hash", ProviderId.KUGOU, hash, title, artist,
            album, duration,
            artUrl = coverUrl(cover), albumId = albumId.takeIf { it.isNotBlank() },
            highHash = high.takeIf { it.isNotBlank() }, losslessHash = lossless.takeIf { it.isNotBlank() },
            vip = vip,
            encodeAlbumAudioId = encodeId.takeIf { it.isNotBlank() },
            albumAudioId = albumAudioId
        )
    }

    override suspend fun search(query: String, cookie: String): List<Track> = withContext(Dispatchers.IO) {
        val attempts = ArrayList<String>()
        for (host in searchHosts) {
            val hostName = host.substringAfter("//").substringBefore(".")
            try {
                val url = "$host/api/v3/search/song?format=json&keyword=${Http.enc(query)}&page=1&pagesize=20&showtype=1"
                val root = JSONObject(Http.get(url, headers, cookie))
                ProviderDiagnostics.response("kugou", "search_$hostName", root)
                val data = root.optJSONObject("data")
                val info = data?.optJSONArray("info")
                    ?: data?.optJSONArray("lists")
                    ?: data?.optJSONArray("list")
                if (info == null) {
                    attempts.add("$hostName=no_array")
                    continue
                }
                val out = ArrayList<Track>()
                for (i in 0 until info.length()) {
                    info.optJSONObject(i)?.let { parseSearchSong(it)?.let { t -> out.add(t) } }
                }
                ProviderDiagnostics.parsed("kugou", "search_$hostName", info.length(), out.size)
                if (out.isNotEmpty()) {
                    ProviderDiagnostics.note("kugou", "search", "host=$hostName received=${info.length()} accepted=${out.size}")
                    return@withContext out.distinctBy { it.id }
                }
                attempts.add("$hostName=0/${info.length()}")
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                attempts.add("$hostName=${e.javaClass.simpleName}")
            }
        }
        ProviderDiagnostics.note("kugou", "search", attempts.joinToString(" | ").ifBlank { "no host" })
        emptyList()
    }

    private fun buildGetDataUrl(hash: String, track: Track, cookie: String): String {
        return buildGetDataUrlV2(hash, track, cookie, false, "2000", "4", null)
    }

    private fun buildGetDataUrlV2(
        hash: String, track: Track, cookie: String,
        sign: Boolean, clientver: String, platid: String, tokenOverride: String?
    ): String {
        val cm = cookieMap(cookie)
        val token = tokenOverride?.takeIf { it.isNotBlank() }
            ?: cm["t"].orEmpty().ifBlank { cm["token"].orEmpty() }
        var uid = cm["uid"].orEmpty().ifBlank { cm["userid"].orEmpty() }
        if (uid.isBlank() && token.isNotBlank()) uid = kgUidFromToken(token)
        val mid = cm["kg_mid"].orEmpty().ifBlank { cm["mid"].orEmpty() }
        val dfid = cm["kg_dfid"].orEmpty().ifBlank { cm["dfid"].orEmpty() }
        val uuid = cm["kg_uuid"].orEmpty().ifBlank { cm["uuid"].orEmpty() }
        val isEnc = hash.startsWith("enc:")
        val cachedEnc = kgEncodeCache[track.id]?.takeIf { it.isNotBlank() }
        val trackEnc = track.encodeAlbumAudioId?.takeIf { it.length >= 15 || it.contains("_") }
        val params = java.util.TreeMap<String, String>()
        params["appid"] = "1014"
        params["platid"] = platid
        params["clientver"] = clientver
        params["clienttime"] = (System.currentTimeMillis() / 1000L).toString()
        if (isEnc) {
            params["encode_album_audio_id"] = hash.removePrefix("enc:")
        } else {
            params["hash"] = hash
            (cachedEnc ?: trackEnc)?.let { params["encode_album_audio_id"] = it }
        }
        track.albumId?.takeIf { it.isNotBlank() }?.let { params["album_id"] = it }
        track.albumAudioId?.takeIf { it.isNotBlank() }?.let { params["album_audio_id"] = it }
        if (dfid.isNotBlank()) params["dfid"] = dfid
        if (mid.isNotBlank()) params["mid"] = mid
        if (uuid.isNotBlank()) params["uuid"] = uuid
        if (uid.isNotBlank()) params["userid"] = uid
        if (token.isNotBlank()) params["token"] = token
        if (track.vip) params["vip"] = "1"
        if (sign) {
            val raw = params.entries.joinToString("&") { "${it.key}=${it.value}" }
            val salt = "NVPh5oo715z5DIWAeQlhMDsWXXQV4hwt"
            params["signature"] = kgMd5Hex(salt + raw + salt)
        }
        params["_"] = System.currentTimeMillis().toString()
        val query = params.entries.joinToString("&") { "${it.key}=${Http.enc(it.value)}" }
        return "https://wwwapi.kugou.com/yy/index.php?r=play/getdata&$query"
    }

    private fun buildGetDataUrlV2(
        hash: String, track: Track, cookie: String,
        sign: Boolean, clientver: String, tokenOverride: String?
    ): String {
        val cm = cookieMap(cookie)
        val token = tokenOverride?.takeIf { it.isNotBlank() }
            ?: cm["t"].orEmpty().ifBlank { cm["token"].orEmpty() }
        var uid = cm["uid"].orEmpty().ifBlank { cm["userid"].orEmpty() }
        if (uid.isBlank() && token.isNotBlank()) uid = kgUidFromToken(token)
        val mid = cm["kg_mid"].orEmpty().ifBlank { cm["mid"].orEmpty() }
        val dfid = cm["kg_dfid"].orEmpty().ifBlank { cm["dfid"].orEmpty() }
        val uuid = cm["kg_uuid"].orEmpty().ifBlank { cm["uuid"].orEmpty() }
        val isEnc = hash.startsWith("enc:")
        val params = java.util.TreeMap<String, String>()
        params["srcappid"] = "2919"
        params["appid"] = "1014"
        params["platid"] = "4"
        params["clientver"] = clientver
        params["clienttime"] = (System.currentTimeMillis() / 1000L).toString()
        if (isEnc) {
            params["encode_album_audio_id"] = hash.removePrefix("enc:")
        } else {
            params["hash"] = hash
            track.encodeAlbumAudioId?.takeIf { it.length >= 15 || it.contains("_") }?.let { params["encode_album_audio_id"] = it }
        }
        track.albumId?.takeIf { it.isNotBlank() }?.let { params["album_id"] = it }
        if (dfid.isNotBlank()) params["dfid"] = dfid
        if (mid.isNotBlank()) params["mid"] = mid
        if (uuid.isNotBlank()) params["uuid"] = uuid
        if (uid.isNotBlank()) params["userid"] = uid
        if (token.isNotBlank()) params["token"] = token
        if (track.vip) params["vip"] = "1"
        if (sign) {
            val raw = params.entries.joinToString("&") { "${it.key}=${it.value}" }
            val salt = "NVPh5oo715z5DIWAeQlhMDsWXXQV4hwt"
            params["signature"] = kgMd5Hex(salt + raw + salt)
        }
        val query = params.entries.joinToString("&") { "${it.key}=${Http.enc(it.value)}" }
        return "https://wwwapi.kugou.com/yy/index.php?r=play/getdata&$query"
    }

    private fun kgMd5Hex(s: String): String {
        val md = java.security.MessageDigest.getInstance("MD5")
        return md.digest(s.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    private fun kgSongInfoUrl2(encodeId: String, track: Track, cookie: String, sepMode: Int, tokenName: String): String? {
        val cm = cookieMap(cookie)
        val tVal = cm["t"].orEmpty()
        val tkVal = cm["token"].orEmpty()
        val token = if (tokenName == "token") tkVal.ifBlank { tVal } else tVal.ifBlank { tkVal }
        var uid = cm["uid"].orEmpty().ifBlank { cm["userid"].orEmpty() }
        if (uid.isBlank() && token.isNotBlank()) uid = kgUidFromToken(token)
        val mid = cm["kg_mid"].orEmpty().ifBlank { cm["mid"].orEmpty() }
        val dfid = cm["kg_dfid"].orEmpty().ifBlank { cm["dfid"].orEmpty() }
        if (uid.isBlank() || token.isBlank() || mid.isBlank() || dfid.isBlank()) return null
        val uuid = cm["kg_uuid"].orEmpty().ifBlank { cm["uuid"].orEmpty() }.ifBlank {
            java.util.UUID.randomUUID().toString().replace("-", "")
        }
        val params = java.util.TreeMap<String, String>()
        params["srcappid"] = "2919"
        params["clientver"] = "20000"
        params["clienttime"] = (System.currentTimeMillis() / 1000L).toString()
        params["mid"] = mid
        params["uuid"] = uuid
        params["dfid"] = dfid
        params["appid"] = "1014"
        params["platid"] = "4"
        params["encode_album_audio_id"] = encodeId
        params["token"] = token
        params["userid"] = uid
        params["vipType"] = "6"
        val vipToken = cm["vip_token"].orEmpty().ifBlank { cm["kg_vip_token"].orEmpty() }.ifBlank { cm["vipToken"].orEmpty() }
        if (vipToken.isNotBlank()) params["vip_token"] = vipToken
        val rawQuery = params.entries.joinToString("&") { "${it.key}=${it.value}" }
        val salt = "NVPh5oo715z5DIWAeQlhMDsWXXQV4hwt"
        val signature = if (sepMode == 1) kgMd5Hex(salt + rawQuery.replace("&", "") + salt)
        else kgMd5Hex(salt + rawQuery + salt)
        val query = params.entries.joinToString("&") { "${it.key}=${Http.enc(it.value)}" }
        return "https://wwwapi.kugou.com/play/songinfo?$query&signature=$signature"
    }
    private fun kgJsonKeys(o: JSONObject?): String {
        if (o == null) return ""
        return try {
            val it = o.keys()
            val sb = StringBuilder()
            while (it.hasNext()) {
                if (sb.isNotEmpty()) sb.append(",")
                sb.append(it.next())
            }
            sb.toString().take(200)
        } catch (e: Exception) { "" }
    }
    private suspend fun fetchEncodeId(track: Track, cookie: String): String {
        try {
            val cm = cookieMap(cookie)
            val token = cm["t"].orEmpty().ifBlank { cm["token"].orEmpty() }
            var uid = cm["uid"].orEmpty().ifBlank { cm["userid"].orEmpty() }
            if (uid.isBlank() && token.isNotBlank()) uid = kgUidFromToken(token)
            val mid = cm["kg_mid"].orEmpty().ifBlank { cm["mid"].orEmpty() }
            val dfid = cm["kg_dfid"].orEmpty().ifBlank { cm["dfid"].orEmpty() }
            val uuid = cm["kg_uuid"].orEmpty().ifBlank { cm["uuid"].orEmpty() }
            if (mid.isBlank() || dfid.isBlank()) return ""
            val keyword = (track.title + " " + track.artist).trim()
            if (keyword.isBlank()) return ""
            val salt = "NVPh5oo715z5DIWAeQlhMDsWXXQV4hwt"
            var workingMode = -1

            fun sign(params: Map<String, String>, mode: Int): String {
                val sorted = java.util.TreeMap<String, String>(params)
                return when (mode) {
                    0 -> kgMd5Hex(salt + sorted.entries.joinToString("&") { "${it.key}=${it.value}" } + salt)
                    1 -> kgMd5Hex(salt + sorted.entries.joinToString("") { "${it.key}=${it.value}" } + salt)
                    2 -> kgMd5Hex(sorted.entries.joinToString("&") { "${it.key}=${it.value}" } + salt)
                    else -> kgMd5Hex(salt + sorted.entries.joinToString("&") { "${it.key}=${it.value}" })
                }
            }

            fun tryParams(label: String, params: LinkedHashMap<String, String>): String {
                val modes = if (workingMode >= 0) listOf(workingMode) else listOf(1, 0, 2, 3)
                for (mode in modes) {
                    try {
                        val sig = sign(params, mode)
                        val sorted = java.util.TreeMap<String, String>(params)
                        val q = sorted.entries.joinToString("&") { "${it.key}=${Http.enc(it.value)}" }
                        val url = "https://complexsearch.kugou.com/v2/search/song?$q&signature=$sig"
                        val body = Http.get(url, headers, cookie)
                        val root = JSONObject(body)
                        val ok = root.optInt("status", 0) == 1
                        try {
                            Log.i(
                                "WspodKgComplex",
                                "$label mode=$mode status=${root.optInt("status", 0)} err=${root.optString("error_code")} msg=${root.optString("error_msg")} len=${body.length}"
                            )
                        } catch (_: Exception) { }
                        if (!ok) continue
                        if (workingMode < 0) workingMode = mode
                        val data = root.optJSONObject("data")
                        val arr = data?.optJSONArray("lists") ?: data?.optJSONArray("info") ?: root.optJSONArray("lists")
                        if (arr == null || arr.length() == 0) {
                            try { Log.i("WspodKgComplex", "$label mode=$mode lists empty body=${body.take(200)}") } catch (_: Exception) { }
                            continue
                        }
                        var fallbackEnc = ""
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val enc = o.optString("EMixSongID")
                                .ifBlank { o.optString("emixsongid") }
                                .ifBlank { o.optString("encode_album_audio_id") }
                                .ifBlank { o.optString("MixSongID") }
                            if (enc.isBlank()) continue
                            val h = o.optString("FileHash").ifBlank { o.optString("hash") }
                            val aaid = o.optString("AlbumAudioID").ifBlank { o.optString("album_audio_id") }
                            val hashMatch = h.isNotBlank() && (
                                h.equals(track.id, true) ||
                                h.equals(track.highHash ?: "-", true) ||
                                h.equals(track.losslessHash ?: "-", true)
                            )
                            val audioMatch = track.albumAudioId != null && aaid == track.albumAudioId
                            if (hashMatch || audioMatch) {
                                try { Log.i("WspodKgComplex", "$label mode=$mode matched hash=$h enc=$enc") } catch (_: Exception) { }
                                return enc
                            }
                            if (fallbackEnc.isBlank()) fallbackEnc = enc
                        }
                        if (fallbackEnc.isNotBlank()) {
                            try { Log.i("WspodKgComplex", "$label mode=$mode fallback first enc=$fallbackEnc") } catch (_: Exception) { }
                            return fallbackEnc
                        }
                    } catch (e: Exception) {
                        try { Log.i("WspodKgComplex", "$label mode=$mode fail ${e.javaClass.simpleName}: ${e.message}") } catch (_: Exception) { }
                    }
                }
                return ""
            }

            fun baseParams(withUser: Boolean, clientver: String): LinkedHashMap<String, String> {
                val p = LinkedHashMap<String, String>()
                p["appid"] = "1014"
                p["clienttime"] = (System.currentTimeMillis() / 1000L).toString()
                p["clientver"] = clientver
                p["dfid"] = dfid
                p["keyword"] = keyword
                p["mid"] = mid
                p["page"] = "1"
                p["pagesize"] = "30"
                p["platform"] = "WebFilter"
                p["srcappid"] = "2919"
                if (withUser) {
                    if (uid.isNotBlank()) p["userid"] = uid
                    if (uuid.isNotBlank()) p["uuid"] = uuid
                    if (token.isNotBlank()) p["token"] = token
                }
                return p
            }

            tryParams("A", baseParams(true, "2000")).let { if (it.isNotBlank()) return it }
            tryParams("B", baseParams(false, "2000")).let { if (it.isNotBlank()) return it }
            val c = baseParams(true, "2000"); c.remove("srcappid")
            tryParams("C", c).let { if (it.isNotBlank()) return it }
            tryParams("D", baseParams(true, "20000")).let { if (it.isNotBlank()) return it }
        } catch (e: Exception) {
            try { Log.i("WspodKgComplex", "fail ${e.javaClass.simpleName}: ${e.message}") } catch (_: Exception) { }
        }
        return ""
    }
    private fun kgAppQualityRank(q: String): Int = when (q) {
        "high" -> 1
        "lossless" -> 2
        "hires" -> 3
        else -> 0
    }

    private fun kgPayloadQualityRank(q: String): Int = when (q.trim().lowercase()) {
        "128", "standard" -> 0
        "320", "high_quality" -> 1
        "flac", "lossless" -> 2
        "high", "super", "viper_clear", "viper_tape", "viper_atmos", "multitrack" -> 3
        else -> -1
    }

    private fun kgFailFlag(value: Any?): Boolean = when (value) {
        null, JSONObject.NULL -> false
        is Boolean -> value
        is Number -> value.toLong() != 0L
        is String -> value.isNotBlank() && value != "0" && !value.equals("false", true) && !value.equals("null", true)
        is JSONArray -> value.length() > 0
        is JSONObject -> value.length() > 0
        else -> false
    }

    private fun kgFirstPositiveLong(obj: JSONObject?, vararg keys: String): Long {
        if (obj == null) return 0L
        for (k in keys) {
            if (!obj.has(k) || obj.isNull(k)) continue
            val n = obj.opt(k)?.toString()?.trim()?.toLongOrNull()
            if (n != null && n > 0L) return n
        }
        return 0L
    }

    private fun kgPlainPlayableUrl(raw: String?, payload: JSONObject?): String? {
        val u = raw?.trim().orEmpty()
        if (!u.startsWith("http://", true) && !u.startsWith("https://", true)) return null
        val path = u.substringBefore('?').substringBefore('#').lowercase()
        val ext = path.substringAfterLast('.', "")
        if (ext in kgEncryptedAudioExts) return null
        val declared = payload?.optString("extname", payload.optString("extName", "")).orEmpty().trim().lowercase()
        if (declared in kgEncryptedAudioExts) return null
        return u
    }

    private fun kgSingleUrl(value: Any?): String? = when (value) {
        null, JSONObject.NULL -> null
        is String -> value.split(Regex(",\\s*(?=https?://)", RegexOption.IGNORE_CASE))
            .map { it.trim() }.firstOrNull { it.startsWith("http://", true) || it.startsWith("https://", true) }
        is JSONObject -> kgSingleUrl(value.optString("url").ifBlank { value.optString("play_url") })
        is JSONArray -> (0 until value.length()).asSequence().mapNotNull { kgSingleUrl(value.opt(it)) }.firstOrNull()
        else -> null
    }

    private fun kgExtractPrivilegedUrl(payload: JSONObject, desiredRank: Int): String? {
        // 只接受明确“整曲”的答复。游客/凭证失效时的 60 秒试听会带 fail_process 或 tracker_type=part。
        if (payload.has("status") && payload.optInt("status", -1) != 1) return null
        if (payload.has("priv_status") && payload.optInt("priv_status", 0) <= 0) return null
        if (kgFailFlag(payload.opt("fail_process"))) return null
        if (payload.optBoolean("preview", false) || payload.optBoolean("is_preview", false)) return null
        val payloadTracker = payload.optString("tracker_type", "").lowercase()
        if (payloadTracker == "part" || payloadTracker == "preview") return null
        val info = payload.optJSONObject("info")
        if (info != null) {
            if (kgFailFlag(info.opt("fail_process"))) return null
            val trackerType = info.optString("tracker_type", "").lowercase()
            if (trackerType == "part" || trackerType == "preview") return null
            if (info.has("tracker_status") && info.optInt("tracker_status", 1) != 1) return null
        }
        val size = kgFirstPositiveLong(payload, "filesize", "fileSize", "file_size", "size")
            .let { if (it > 0L) it else kgFirstPositiveLong(info, "filesize", "fileSize", "file_size", "size") }
        if (size in 1 until KG_PREVIEW_MIN_BYTES.toLong()) return null

        val direct = payload.opt("url") ?: payload.opt("play_url")
        if (direct is JSONArray && direct.length() > 1) {
            // /song/url/new 返回的数组按 标准/高品/无损/Hi-Res 排列；优先请求档位，再逐档向下退。
            var index = minOf(desiredRank, direct.length() - 1)
            while (index >= 0) {
                val raw = kgSingleUrl(direct.opt(index))
                    ?: if (direct.opt(index) is JSONObject) {
                        val o = direct.optJSONObject(index)
                        o?.optString("url")?.ifBlank { o.optString("play_url") }.orEmpty()
                    } else ""
                kgPlainPlayableUrl(raw, payload)?.let { return it }
                index--
            }
        } else {
            direct?.let { d ->
                val raw = if (d is String) d else kgSingleUrl(d)
                kgPlainPlayableUrl(raw, payload)?.let { return it }
            }
        }

        // 原始 Android 网关答复把普通直链放在 info.tracker_url；en_tracker_url 是加密容器，不采用。
        val tracker = info?.opt("tracker_url") ?: payload.opt("tracker_url")
        val trackerRaw = when (tracker) {
            is JSONArray -> (0 until tracker.length()).asSequence().mapNotNull { kgSingleUrl(tracker.opt(it)) }.firstOrNull()
            else -> kgSingleUrl(tracker)
        }
        kgPlainPlayableUrl(trackerRaw, null)?.let { return it }
        return null
    }

    internal fun parsePrivilegedResponse(raw: String, quality: String): String? {
        return try {
            val root = JSONObject(raw)
            if (root.optInt("status", 0) != 1) return null
            if (root.has("error_code") && root.optInt("error_code", 0) != 0) return null
            val desiredRank = kgAppQualityRank(quality)
            val arr = root.optJSONArray("data")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val payload = arr.optJSONObject(i) ?: continue
                    kgExtractPrivilegedUrl(payload, desiredRank)?.let { return it }
                }
            } else {
                root.optJSONObject("data")?.let { payload ->
                    kgExtractPrivilegedUrl(payload, desiredRank)?.let { return it }
                }
            }
            null
        } catch (_: Exception) { null }
    }

    private fun kgTrackerQualityValue(q: String): String = when (q) {
        "high" -> "320"
        "lossless" -> "flac"
        "hires" -> "high"
        else -> "128"
    }

    /**
     * 概念版 Android 的普通取链接口 /v5/url。带同渠道登录态时，VIP 歌曲会返回完整、未加密的
     * mp3/flac 直链（priv_status>0、fileSize 为整曲大小），不会像 /v6/priv_url 那样给 mgg 容器。
     */
    private fun tryTrackerV5Url(track: Track, cookie: String, quality: String): String? {
        fun tlog(msg: String) { try { Log.i("WspodKgTracker", msg) } catch (_: Exception) { } }
        val cm = cookieMap(cookie)
        val token = cm["t"].orEmpty().ifBlank { cm["token"].orEmpty() }
        val uid = cm["userid"].orEmpty().ifBlank { cm["uid"].orEmpty() }
        val mid = cm["KUGOU_API_MID"].orEmpty().ifBlank { cm["kg_mid"].orEmpty() }.ifBlank { cm["mid"].orEmpty() }
        val dfid = cm["dfid"].orEmpty().ifBlank { cm["kg_dfid"].orEmpty() }
        if (token.isBlank() || uid.isBlank() || mid.isBlank() || dfid.isBlank()) {
            tlog("skip: login=${token.isNotBlank()} uid=${uid.isNotBlank()} mid=${mid.isNotBlank()} dfid=${dfid.isNotBlank()}")
            return null
        }
        val appid = "3116"
        val hash = track.id.lowercase()
        val aaid = track.albumAudioId?.takeIf { it.isNotBlank() } ?: "0"
        val albumId = track.albumId?.takeIf { it.isNotBlank() } ?: "0"
        val keySalt = "185672dd44712f60bb1736df5a377e82"
        val start = kgTrackerQualityValue(quality)
        val order = when (start) {
            "high" -> listOf("high", "flac", "320", "128")
            "flac" -> listOf("flac", "320", "128")
            "320" -> listOf("320", "128")
            else -> listOf("128")
        }
        val headers = mapOf(
            "User-Agent" to "Android15-1070-11083-46-0-DiscoveryDRADProtocol-wifi",
            "x-router" to "trackercdn.kugou.com",
            "dfid" to dfid,
            "mid" to mid,
            "kg-rc" to "1",
            "kg-thash" to "5d816a0",
            "kg-rec" to "1",
            "kg-rf" to "B9EDA08A64250DEFFBCADDEE00F8F25F"
        )
        val trackerKey = kgMd5Hex(hash + keySalt + appid + mid + uid)
        for (q in order) {
            try {
                val nowSec = (System.currentTimeMillis() / 1000L).toString()
                val params = linkedMapOf(
                    "dfid" to dfid,
                    "mid" to mid,
                    "uuid" to "-",
                    "appid" to appid,
                    "clientver" to "11430",
                    "clienttime" to nowSec,
                    "token" to token,
                    "userid" to uid,
                    "album_id" to albumId,
                    "area_code" to "1",
                    "hash" to hash,
                    "ssa_flag" to "is_fromtrack",
                    "version" to "11430",
                    "page_id" to "967177915",
                    "quality" to q,
                    "album_audio_id" to aaid,
                    "behavior" to "play",
                    "pid" to "411",
                    "cmd" to "26",
                    "pidversion" to "3001",
                    "IsFreePart" to "0",
                    "ppage_id" to "356753938,823673182,967485191",
                    "cdnBackup" to "1",
                    "module" to ""
                )
                val withKey = LinkedHashMap(params)
                withKey["key"] = trackerKey
                val signature = kgAndroidSign(withKey, "")
                val query = withKey.entries.joinToString("&") { "${it.key}=${Http.enc(it.value)}" } + "&signature=$signature"
                val reqHeaders = headers + ("clienttime" to nowSec)
                val raw = Http.get("https://gateway.kugou.com/v5/url?$query", reqHeaders, cookie)
                val root = JSONObject(raw)
                val st = root.optInt("status", 0)
                if (st != 1) {
                    tlog("q=$q status=$st err=${root.optInt("errcode", root.optInt("error_code",0))}")
                    continue
                }
                if (kgFailFlag(root.opt("fail_process"))) {
                    tlog("q=$q reject fail_process")
                    continue
                }
                val size = kgFirstPositiveLong(root, "fileSize", "filesize", "size")
                if (size in 1 until KG_PREVIEW_MIN_BYTES.toLong()) {
                    tlog("q=$q reject small size=$size")
                    continue
                }
                val rawUrl = kgSingleUrl(root.opt("url"))
                    ?: kgSingleUrl(root.opt("backupUrl"))
                    ?: kgSingleUrl(root.opt("backup_url"))
                val playable = kgPlainPlayableUrl(rawUrl, root)
                if (playable == null) {
                    tlog("q=$q reject no decodable plain url ext=${root.optString("extName", root.optString("extname", "")).take(12)}")
                    continue
                }
                val path = playable.substringBefore('?').lowercase()
                if (path.contains("/yp/p_") || path.contains("/part/")) {
                    tlog("q=$q reject trial path")
                    continue
                }
                tlog("OK q=$q priv=${root.optInt("priv_status", -1)} size=$size ext=${root.optString("extName", root.optString("extname", ""))}")
                return playable
            } catch (e: Exception) {
                tlog("q=$q fail ${e.javaClass.simpleName}: ${e.message?.take(60).orEmpty()}")
            }
        }
        return null
    }

    /**
     * 概念版（lite）Android 网关的付费/VIP 取链接口：/v6/priv_url。
     * 只有拿到同渠道的 vip_token 才请求；答复必须是可解码的整曲，试听/加密容器一律拒绝。
     */
    private fun tryPrivilegedUrl(track: Track, cookie: String, quality: String): String? {
        fun plog(msg: String) { try { Log.i("WspodKgVip", msg) } catch (_: Exception) { } }
        val cm = cookieMap(cookie)
        val token = cm["t"].orEmpty().ifBlank { cm["token"].orEmpty() }
        val uid = cm["userid"].orEmpty().ifBlank { cm["uid"].orEmpty() }
        val vipToken = cm["vip_token"].orEmpty().ifBlank { cm["kg_vip_token"].orEmpty() }.ifBlank { cm["vipToken"].orEmpty() }
        val vipType = cm["vip_type"].orEmpty().ifBlank { cm["kg_vip_type"].orEmpty() }
        val mid = cm["KUGOU_API_MID"].orEmpty().ifBlank { cm["kg_mid"].orEmpty() }.ifBlank { cm["mid"].orEmpty() }
        val dfid = cm["dfid"].orEmpty().ifBlank { cm["kg_dfid"].orEmpty() }
        if (token.isBlank() || uid.isBlank() || vipToken.isBlank() || mid.isBlank() || dfid.isBlank()) {
            plog("skip: token=${token.isNotBlank()} uid=${uid.isNotBlank()} vipToken=${vipToken.isNotBlank()} mid=${mid.isNotBlank()} dfid=${dfid.isNotBlank()}")
            return null
        }
        return try {
            val hash = track.id.lowercase()
            val albumAudioId = track.albumAudioId?.takeIf { it.isNotBlank() } ?: "0"
            val appid = "3116"
            val clientver = "11440"
            val nowMs = System.currentTimeMillis()
            val nowSec = (nowMs / 1000L).toString()
            val trackerKey = kgMd5Hex(hash + "185672dd44712f60bb1736df5a377e82" + appid + mid + uid)
            val qualities = JSONArray()
            for (q in listOf("128", "320", "flac", "high", "multitrack", "viper_atmos", "viper_tape", "viper_clear", "super")) qualities.put(q)
            val resource = JSONObject().apply {
                put("album_audio_id", albumAudioId)
                put("collect_list_id", "3")
                put("collect_time", nowMs)
                put("hash", hash)
                put("id", 0)
                put("page_id", 1)
                put("type", "audio")
            }
            val trackerParam = JSONObject().apply {
                put("all_m", 1)
                put("auth", "")
                put("is_free_part", 0)
                put("key", trackerKey)
                put("module_id", 0)
                put("need_climax", 1)
                put("need_xcdn", 1)
                put("open_time", "")
                put("pid", "411")
                put("pidversion", "3001")
                put("priv_vip_type", "6")
                put("viptoken", vipToken)
            }
            val bodyObj = JSONObject().apply {
                put("area_code", "1")
                put("behavior", "play")
                put("qualities", qualities)
                put("resource", resource)
                put("token", token)
                put("tracker_param", trackerParam)
                put("userid", uid)
                if (vipType.isBlank()) put("vip", 0) else put("vip", vipType)
            }
            val body = bodyObj.toString()
            val params = linkedMapOf(
                "dfid" to dfid,
                "mid" to mid,
                "uuid" to "-",
                "appid" to appid,
                "clientver" to clientver,
                "clienttime" to nowSec,
                "token" to token,
                "userid" to uid
            )
            val signature = kgAndroidSign(params, body)
            val query = params.keys.sorted().joinToString("&") { k -> k + "=" + Http.enc(params[k].orEmpty()) } + "&signature=$signature"
            val headers = mapOf(
                "User-Agent" to "Android15-1070-11083-46-0-DiscoveryDRADProtocol-wifi",
                "Content-Type" to "application/json;charset=utf-8",
                "x-router" to "tracker.kugou.com",
                "dfid" to dfid,
                "clienttime" to nowSec,
                "mid" to mid,
                "kg-rc" to "1",
                "kg-thash" to "5d816a0",
                "kg-rec" to "1",
                "kg-rf" to "B9EDA08A64250DEFFBCADDEE00F8F25F",
                "Cookie" to cookie
            )
            val raw = kgGatewayPost("https://gateway.kugou.com/v6/priv_url?$query", body, headers)
            if (raw.isBlank()) {
                plog("empty response q=${quality}")
                return null
            }
            val root = JSONObject(raw)
            val st = root.optInt("status", 0)
            val err = root.optInt("error_code", root.optInt("errcode", 0))
            plog("resp status=$st error=$err len=${raw.length} q=$quality vipType=${vipType.ifBlank { "-" }}")
            if (st != 1 || err != 0) return null
            val url = parsePrivilegedResponse(raw, quality)
            if (url != null) {
                val dataArr = root.optJSONArray("data")
                val p = dataArr?.optJSONObject(0) ?: root.optJSONObject("data")
                val info = p?.optJSONObject("info")
                plog("OK priv_status=${p?.opt("priv_status") ?: "-"} tracker=${info?.optString("tracker_type").orEmpty().ifBlank { "-" }} q=${quality}")
            } else {
                val dataArr = root.optJSONArray("data")
                val p = dataArr?.optJSONObject(0) ?: root.optJSONObject("data")
                val info = p?.optJSONObject("info")
                plog("rejected preview/undecodable status=${p?.opt("status")} privilege=${p?.opt("privilege")} fail=${p?.opt("fail_process")} tracker=${info?.optString("tracker_type").orEmpty().ifBlank { "-" }}")
            }
            url
        } catch (e: Exception) {
            plog("fail ${e.javaClass.simpleName}: ${e.message?.take(80).orEmpty()}")
            null
        }
    }

    private suspend fun tryHash(hash: String, track: Track, cookie: String): String? {
        fun https(u: String): String {
            val t = u.trim()
            if (t.isEmpty()) return ""
            if (t.startsWith("http://", true)) return "https://" + t.substring(7)
            return t
        }
        fun diag(msg: String) {
            try { Log.i("WspodKg", msg) } catch (_: Exception) { }
            try { ProviderDiagnostics.note("kugou", "diag", msg) } catch (_: Exception) { }
        }
        val isEnc = hash.startsWith("enc:")
        val cachedEnc = kgEncodeCache[track.id]?.takeIf { it.isNotBlank() }
        val trackEnc = track.encodeAlbumAudioId?.takeIf { it.length >= 15 || it.contains("_") }
        val encBefore = cachedEnc ?: trackEnc
            ?: if (isEnc) hash.removePrefix("enc:").takeIf { it.length >= 15 || it.contains("_") } else null
        val encId: String? = encBefore ?: run {
            val fetched = fetchEncodeId(track, cookie)
            if (fetched.isNotBlank()) {
                kgEncodeCache[track.id] = fetched
                diag("enc from complexsearch=$fetched")
            }
            fetched.takeIf { it.isNotBlank() }
        }
        val cm = cookieMap(cookie)
        val tVal = cm["t"].orEmpty()
        val tkVal = cm["token"].orEmpty()
        val token = tVal.ifBlank { tkVal }
        var uid = cm["uid"].orEmpty().ifBlank { cm["userid"].orEmpty() }
        if (uid.isBlank() && token.isNotBlank()) uid = kgUidFromToken(token)
        val mid = cm["kg_mid"].orEmpty().ifBlank { cm["mid"].orEmpty() }
        val dfid = cm["kg_dfid"].orEmpty().ifBlank { cm["dfid"].orEmpty() }
        val pureHash = (if (isEnc) "" else hash).lowercase()
        diag("try hash=${hash.take(20)} enc=${!encId.isNullOrBlank()} encId=${encId?.take(10) ?: "-"} uid=${uid.isNotBlank()} t=${tVal.isNotBlank()} mid=${mid.take(8)} dfid=${dfid.take(10)} album=${track.albumId ?: "-"}")

        fun parseUrl(raw: String, tag: String): String? {
            try {
                val root = JSONObject(raw)

                fun fromObj(d: JSONObject?): String? {
                    if (d == null) return null
                    val pu = d.optString("play_url")
                    if (pu.isNotBlank()) return https(pu)
                    val backups = d.optJSONArray("play_backup_url") ?: d.optJSONArray("backup_url")
                    if (backups != null) {
                        for (i in 0 until backups.length()) {
                            val b = backups.optString(i).trim()
                            if (b.isNotBlank()) return https(b)
                        }
                    }
                    val u2 = d.optString("url")
                    if (u2.isNotBlank()) return https(u2)
                    return null
                }

                val fromData = fromObj(root.optJSONObject("data"))
                if (fromData != null) { diag("$tag OK data"); return fromData }
                val dArr = root.optJSONArray("data")
                if (dArr != null) {
                    for (i in 0 until dArr.length()) {
                        val r = fromObj(dArr.optJSONObject(i))
                        if (r != null) { diag("$tag OK data[$i]"); return r }
                    }
                }
                val top = root.optString("url")
                if (top.isNotBlank()) { diag("$tag OK url"); return https(top) }
                diag("$tag no_url err=${root.optInt("err_code", root.optInt("errcode", root.optInt("error_code", -1)))} raw=${raw.take(160)}")
            } catch (e: Exception) {
                diag("$tag parse fail ${e.javaClass.simpleName}: ${e.message}")
            }
            return null
        }

        // 主路径：play/songinfo（sep=1 + cookie t，已确认可用）
        if (!encId.isNullOrBlank()) {
            try {
                val infoUrl = kgSongInfoUrl2(encId, track, cookie, 1, "t")
                if (infoUrl != null) {
                    val raw = Http.get(infoUrl, headers, cookie)
                    parseUrl(raw, "songinfo main")?.let { return it }
                } else {
                    diag("songinfo main skipped: missing params")
                }
            } catch (e: Exception) {
                diag("songinfo main fail ${e.javaClass.simpleName}: ${e.message}")
            }
            // 备用签名
            try {
                val infoUrl = kgSongInfoUrl2(encId, track, cookie, 0, "t")
                if (infoUrl != null) {
                    val raw = Http.get(infoUrl, headers, cookie)
                    parseUrl(raw, "songinfo alt")?.let { return it }
                }
            } catch (e: Exception) {
                diag("songinfo alt fail ${e.javaClass.simpleName}: ${e.message}")
            }
        }

        val slimCookie = "kg_mid=$mid; kg_dfid=$dfid" + (if (token.isNotBlank()) "; t=$token" else "")
        val cookieVariants = ArrayList<Pair<String, String>>()
        cookieVariants.add("full" to cookie)
        if (cookie != slimCookie) cookieVariants.add("slim" to slimCookie)

        // 备用：带 enc 的 play/getdata
        if (!isEnc && !encId.isNullOrBlank()) {
            try {
                val url = buildGetDataUrlV2("enc:$encId", track, cookie, false, "2000", "4", token)
                val raw = Http.get(url, headers, cookie)
                val root = JSONObject(raw)
                root.optJSONObject("data")?.optString("encode_album_audio_id")?.takeIf { it.isNotBlank() }?.let { kgEncodeCache[track.id] = it }
                parseUrl(raw, "getdata enc")?.let { return it }
            } catch (e: Exception) {
                diag("getdata enc fail ${e.javaClass.simpleName}: ${e.message}")
            }
        }

        // 备用：classic
        if (!isEnc) {
            try {
                val params = LinkedHashMap<String, String>()
                params["r"] = "play/getdata"
                params["hash"] = pureHash
                track.albumId?.takeIf { it.isNotBlank() }?.let { params["album_id"] = it }
                if (dfid.isNotBlank()) params["dfid"] = dfid
                if (mid.isNotBlank()) params["mid"] = mid
                params["platid"] = "4"
                if (uid.isNotBlank()) params["userid"] = uid
                if (token.isNotBlank()) params["token"] = token
                params["_"] = System.currentTimeMillis().toString()
                val q = params.entries.joinToString("&") { "${it.key}=${Http.enc(it.value)}" }
                val raw = Http.get("https://wwwapi.kugou.com/yy/index.php?$q", headers, cookie)
                parseUrl(raw, "classic")?.let { return it }
            } catch (e: Exception) {
                diag("classic fail ${e.javaClass.simpleName}: ${e.message}")
            }
        }

        // 备用：v2
        for ((label, ck) in cookieVariants) {
            try {
                val url = buildGetDataUrlV2(hash, track, ck, false, "2000", "4", token)
                val raw = Http.get(url, headers, ck)
                val root = JSONObject(raw)
                root.optJSONObject("data")?.optString("encode_album_audio_id")?.takeIf { it.isNotBlank() }?.let { kgEncodeCache[track.id] = it }
                parseUrl(raw, "v2 cookie=$label")?.let { return it }
            } catch (e: Exception) {
                diag("v2 fail ${e.javaClass.simpleName}: ${e.message}")
            }
        }

        // 备用：tracker v1
        if (!isEnc) {
            try {
                val key = kgMd5Hex(pureHash + "kgcloud")
                val sb = StringBuilder("https://trackercdn.kugou.com/i/?cmd=4&hash=$pureHash&key=$key&pid=1&forceDown=0&vip=1")
                if (uid.isNotBlank()) sb.append("&userid=$uid")
                if (token.isNotBlank()) sb.append("&token=${Http.enc(token)}")
                val raw = Http.get(sb.toString(), headers, cookie)
                parseUrl(raw, "tracker1")?.let { return it }
            } catch (e: Exception) {
                diag("tracker1 fail ${e.javaClass.simpleName}: ${e.message}")
            }
        }

        diag("all failed hash=${hash.take(20)} enc=${!encId.isNullOrBlank()}")
        return null
    }

    override suspend fun resolveUrl(track: Track, cookie: String, quality: String): String? = withContext(Dispatchers.IO) {
        val failAt = kgFailCache[track.id] ?: 0L
        val now = System.currentTimeMillis()
        if (now - failAt in 0 until 8000L) return@withContext null
        val trackerUrl = tryTrackerV5Url(track, cookie, quality)
        if (!trackerUrl.isNullOrBlank()) {
            kgFailCache.remove(track.id)
            return@withContext trackerUrl
        }
        val privileged = tryPrivilegedUrl(track, cookie, quality)
        if (!privileged.isNullOrBlank()) {
            kgFailCache.remove(track.id)
            return@withContext privileged
        }
        val candidates = ArrayList<String>()
        val cachedEnc = kgEncodeCache[track.id]?.takeIf { it.isNotBlank() }
        val trackEnc = track.encodeAlbumAudioId?.takeIf { it.length >= 15 || it.contains("_") }
        (cachedEnc ?: trackEnc)?.let { candidates.add("enc:$it") }
        when (quality) {
            "lossless" -> {
                track.losslessHash?.let { candidates.add(it) }
                track.highHash?.let { candidates.add(it) }
                candidates.add(track.id)
            }
            "high" -> {
                track.highHash?.let { candidates.add(it) }
                candidates.add(track.id)
                track.losslessHash?.let { candidates.add(it) }
            }
            else -> {
                candidates.add(track.id)
                track.highHash?.let { candidates.add(it) }
            }
        }
        for (hash in candidates.distinct()) {
            val url = tryHash(hash, track, cookie)
            if (!url.isNullOrBlank()) {
                kgFailCache.remove(track.id)
                return@withContext url
            }
        }
        kgFailCache[track.id] = now
        null
    }

    override suspend fun lyrics(track: Track, cookie: String): List<LyricLine> = withContext(Dispatchers.IO) {
        ProviderDiagnostics.clear("kugou", "lyrics")
        val lyricHeaders = mapOf(
            "Referer" to "https://www.kugou.com/",
            "Origin" to "https://www.kugou.com"
        )
        val keyword = Http.enc(track.title + " " + track.artist)
        val searchUrls = listOf(
            "https://krcs.kugou.com/search?ver=1&man=yes&client=mobi&keyword=$keyword&duration=${track.durationSec * 1000}&hash=${track.id}",
            "https://krcs.kugou.com/search?ver=1&man=yes&client=mobi&keyword=$keyword&hash=${track.id}",
            "https://krcs.kugou.com/search?ver=1&man=yes&client=mobi&keyword=$keyword&duration=${track.durationSec}&hash=${track.id}",
            "https://krcs.kugou.com/search?ver=1&man=yes&client=mobi&keyword=$keyword&duration=${track.durationSec * 1000}&hash=${track.id.lowercase()}",
            "https://lyrics.kugou.com/search?ver=1&man=yes&client=mobi&keyword=$keyword&duration=${track.durationSec * 1000}&hash=${track.id}"
        )
        for (u in searchUrls) {
            try {
                val root = JSONObject(Http.get(u, lyricHeaders, cookie))
                ProviderDiagnostics.response("kugou", "lyrics_search", root)
                val arr = root.optJSONArray("candidates")
                    ?: root.optJSONObject("data")?.optJSONArray("candidates")
                    ?: root.optJSONArray("info")
                if (arr == null || arr.length() == 0) continue
                val maxTry = minOf(arr.length(), 6)
                for (i in 0 until maxTry) {
                    val c = arr.optJSONObject(i) ?: continue
                    val id = c.optString("id").ifBlank { c.optString("lyricid") }
                    val key = c.optString("accesskey").ifBlank { c.optString("access_key") }
                    if (id.isBlank() || key.isBlank()) continue
                    val krcContent = downloadKugouLyric(id, key, "krc", cookie, lyricHeaders)
                    if (!krcContent.isNullOrBlank()) {
                        val parsed = parseKugouLyricContent(krcContent)
                        if (parsed.isNotEmpty()) {
                            ProviderDiagnostics.note("kugou", "lyrics", "krcs krc ok candidate=$i lines=${parsed.size}")
                            return@withContext parsed
                        }
                    }
                    val lrcContent = downloadKugouLyric(id, key, "lrc", cookie, lyricHeaders)
                    if (!lrcContent.isNullOrBlank()) {
                        val parsed = parseKugouLyricContent(lrcContent)
                        if (parsed.isNotEmpty()) {
                            ProviderDiagnostics.note("kugou", "lyrics", "krcs lrc ok candidate=$i lines=${parsed.size}")
                            return@withContext parsed
                        }
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                ProviderDiagnostics.failure("kugou", "lyrics_search", e)
            }
        }
        try {
            val data = JSONObject(Http.get(buildGetDataUrl(track.id, track, cookie), lyricHeaders, cookie)).optJSONObject("data")
            val raw = data?.optString("lyrics").orEmpty()
            if (raw.isNotBlank()) {
                val parsed = parseKugouLyricContent(raw)
                if (parsed.isNotEmpty()) {
                    ProviderDiagnostics.note("kugou", "lyrics", "getdata ok lines=${parsed.size}")
                    return@withContext parsed
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            ProviderDiagnostics.failure("kugou", "lyrics_getdata", e)
        }
        ProviderDiagnostics.note("kugou", "lyrics", "no lyrics found")
        emptyList()
    }

    private suspend fun downloadKugouLyric(id: String, key: String, fmt: String, cookie: String, h: Map<String, String>): String? {
        return try {
            val url = "https://lyrics.kugou.com/download?ver=1&client=pc&id=$id&accesskey=${Http.enc(key)}&fmt=$fmt&charset=utf8"
            val root = JSONObject(Http.get(url, h, cookie))
            root.optString("content").takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            null
        }
    }

    private fun parseKugouLyricContent(raw: String): List<LyricLine> {
        val text = raw.trim()
        if (text.isEmpty()) return emptyList()
        if (text.contains("[00:") || text.contains("[ti:") || text.contains("[ar:")) {
            val parsed = LyricsParser.parseRich(text)
            return LyricsParser.attachKugouLanguage(parsed, text)
        }
        val bytes = try { Base64.decode(text, Base64.DEFAULT) } catch (e: Exception) { return emptyList() }
        val decrypted = decryptKrc(bytes)
        if (!decrypted.isNullOrBlank()) {
            val parsed = LyricsParser.parseRich(decrypted)
            if (parsed.isNotEmpty()) return LyricsParser.attachKugouLanguage(parsed, decrypted)
        }
        val plain = String(bytes, Charsets.UTF_8)
        if (plain.contains("[00:") || plain.contains("[ti:") || plain.contains("[")) {
            val parsed = LyricsParser.parseRich(plain)
            if (parsed.isNotEmpty()) return LyricsParser.attachKugouLanguage(parsed, plain)
        }
        return emptyList()
    }

    private fun decryptKrc(input: ByteArray): String? {
        if (input.size < 8) return null
        val key = intArrayOf(
            0x40, 0x47, 0x61, 0x77, 0x5e, 0x32, 0x74, 0x47,
            0x51, 0x36, 0x31, 0x2d, 0xce, 0xd2, 0x6e, 0x69
        )
        fun inflate(data: ByteArray): String? {
            return try {
                val inflater = Inflater()
                inflater.setInput(data)
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                while (!inflater.finished()) {
                    val n = inflater.inflate(buf)
                    if (n == 0) {
                        if (inflater.needsInput() || inflater.needsDictionary()) break
                    } else out.write(buf, 0, n)
                }
                inflater.end()
                val s = out.toString("UTF-8")
                if (s.isNotBlank()) s else null
            } catch (e: Exception) { null }
        }
        val header = if (input.size >= 4) String(input, 0, 4, Charsets.US_ASCII) else ""
        if (header == "krc1") {
            val data = input.copyOfRange(4, input.size)
            for (i in data.indices) data[i] = (data[i].toInt() xor key[i % key.size]).toByte()
            inflate(data)?.let { return it }
        }
        // 兼容旧逻辑：整个数组参与 XOR
        val data2 = input.copyOf()
        for (i in data2.indices) data2[i] = (data2[i].toInt() xor key[i % key.size]).toByte()
        if (data2.size >= 4 && String(data2, 0, 4, Charsets.US_ASCII) == "krc1") {
            inflate(data2.copyOfRange(4, data2.size))?.let { return it }
        }
        return null
    }

    private fun parsePlaylistKey(o: JSONObject): KugouPlaylistKey? {
        val specialId = o.firstText("specialid")
        val listId = o.firstText("listid")
        val collectionId = o.firstText("global_collection_id")
        return when {
            specialId.isNotBlank() && specialId != "0" -> KugouPlaylistKey(KugouPlaylistType.SPECIAL, specialId)
            collectionId.isNotBlank() && collectionId != "0" -> KugouPlaylistKey(KugouPlaylistType.COLLECTION, collectionId)
            listId.isNotBlank() && listId != "0" -> KugouPlaylistKey(KugouPlaylistType.USER_LIST, listId)
            else -> null
        }
    }

    private fun encodePlaylistId(key: KugouPlaylistKey): String = when (key.type) {
        KugouPlaylistType.SPECIAL -> key.value
        KugouPlaylistType.COLLECTION -> "collection:${key.value}"
        KugouPlaylistType.USER_LIST -> "list:${key.value}"
    }

    fun parsePlaylistJson(raw: String): List<PlaylistInfo> {
        if (raw.isBlank()) return emptyList()
        return try {
            val root = JSONObject(raw)
            val data = root.optJSONObject("data") ?: root
            val arr = data.optJSONArray("info")
                ?: data.optJSONArray("lists")
                ?: data.optJSONArray("playlists")
                ?: data.optJSONArray("list")
                ?: data.optJSONObject("list")?.optJSONArray("info")
                ?: root.optJSONArray("info")
                ?: root.optJSONObject("plist")?.optJSONObject("list")?.optJSONArray("info")
            parsePlaylistArray(arr)
        } catch (e: Exception) {
            emptyList()
        }
    }
    private fun parsePlaylistArray(arr: JSONArray?): List<PlaylistInfo> {
        val out = ArrayList<PlaylistInfo>()
        if (arr == null) return out
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val key = parsePlaylistKey(o)
            val listId = o.firstText("listid", "list_id", "listId", "cloud_listid").trim()
            if (key == null && listId.isBlank()) continue
            val name = cleanKugouText(
                o.firstText("specialname", "listname", "name", "global_collection_name")
            ).ifBlank { "歌单" }
            val cover = o.firstText("imgurl", "pic", "cover")
            val count = o.firstInt("count", "songcount", "song_count", "songnum")
            val id = if (listId.isNotBlank() && listId != "0" && listId.all { it.isDigit() }) {
                "collection:$listId"
            } else {
                encodePlaylistId(key!!)
            }
            out.add(PlaylistInfo("kugou:$id", ProviderId.KUGOU, id, name, "酷狗 · $count 首", coverUrl(cover)))
        }
        return out
    }

    private fun kgAndroidSign(params: Map<String, String>, data: String): String {
        val salt = "LnT6xpN3khm36zse0QzvmgTZ3waWdRSA"
        val sb = StringBuilder()
        params.keys.sorted().forEach { k -> sb.append(k).append('=').append(params[k] ?: "") }
        return kgMd5Hex(salt + sb.toString() + data + salt)
    }

    private fun kgGatewayPost(url: String, body: String, headers: Map<String, String>): String {
        return try {
            val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 12000
            conn.readTimeout = 15000
            headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            try { conn.disconnect() } catch (_: Exception) { }
            if (code !in 200..299) {
                try { Log.i("WspodKgPlaylist", "gateway http $code body=${text.take(200)}") } catch (_: Exception) { }
            }
            text
        } catch (e: Exception) {
            try { Log.i("WspodKgPlaylist", "gateway fail ${e.javaClass.simpleName}: ${e.message}") } catch (_: Exception) { }
            ""
        }
    }
    private fun kgRandom6Lower(): String {
        val pool = "1234567890ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        val rnd = java.security.SecureRandom()
        val sb = StringBuilder()
        for (i in 0 until 6) sb.append(pool[rnd.nextInt(pool.length)])
        return sb.toString().lowercase()
    }

    private fun kgAesEncryptB64(plain: String): Pair<String, String> {
        val key = kgRandom6Lower()
        val md = kgMd5Hex(key)
        val encKey = md.substring(0, 16).toByteArray(Charsets.UTF_8)
        val iv = md.substring(16, 32).toByteArray(Charsets.UTF_8)
        val cipher = javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, javax.crypto.spec.SecretKeySpec(encKey, "AES"), javax.crypto.spec.IvParameterSpec(iv))
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return key to android.util.Base64.encodeToString(ct, android.util.Base64.NO_WRAP)
    }

    private fun kgAesDecryptB64(b64: String, key: String): String {
        return try {
            val md = kgMd5Hex(key)
            val encKey = md.substring(0, 16).toByteArray(Charsets.UTF_8)
            val iv = md.substring(16, 32).toByteArray(Charsets.UTF_8)
            val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
            val cipher = javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(javax.crypto.Cipher.DECRYPT_MODE, javax.crypto.spec.SecretKeySpec(encKey, "AES"), javax.crypto.spec.IvParameterSpec(iv))
            String(cipher.doFinal(bytes), Charsets.UTF_8)
        } catch (e: Exception) { "" }
    }

    private fun kgRsaPkcs1Hex(plain: String): String {
        return try {
            val b64Key = "MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDECi0Np2UR87scwrvTr72L6oO01rBbbBPriSDFPxr3Z5syug0O24QyQO8bg27+0+4kBzTBTBOZ/WWU0WryL1JSXRTXLgFVxtzIY41Pe7lPOgsfTCn5kZcvKhYKJesKnnJDNr5/abvTGf+rHG3YRwsCHcQ08/q6ifSioBszvb3QiwIDAQAB"
            val der = android.util.Base64.decode(b64Key, android.util.Base64.DEFAULT)
            val pub = java.security.KeyFactory.getInstance("RSA").generatePublic(java.security.spec.X509EncodedKeySpec(der))
            val c = javax.crypto.Cipher.getInstance("RSA/ECB/PKCS1Padding")
            c.init(javax.crypto.Cipher.ENCRYPT_MODE, pub)
            val out = c.doFinal(plain.toByteArray(Charsets.UTF_8))
            out.joinToString("") { "%02x".format(it) }
        } catch (e: Exception) { "" }
    }

    private fun kgPostRaw(url: String, body: String, headers: Map<String, String>): ByteArray? {
        return try {
            val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 15000
            conn.readTimeout = 20000
            headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
            try { conn.disconnect() } catch (_: Exception) { }
            if (code !in 200..299) {
                try { Log.i("WspodKgReg", "http $code body=${String(bytes, Charsets.UTF_8).take(200)}") } catch (_: Exception) { }
            }
            bytes
        } catch (e: Exception) {
            try { Log.i("WspodKgReg", "post fail ${e.javaClass.simpleName}: ${e.message}") } catch (_: Exception) { }
            null
        }
    }

    suspend fun kgDevRegister(guid: String, mid: String, userid: String, token: String): String = withContext(Dispatchers.IO) {
        fun rlog(msg: String) { try { Log.i("WspodKgReg", msg) } catch (_: Exception) { } }
        try {
            val dm = JSONObject()
            dm.put("availableRamSize", 4983533568L)
            dm.put("availableRomSize", 48114719L)
            dm.put("availableSDSize", 48114717L)
            dm.put("basebandVer", "")
            dm.put("batteryLevel", 100)
            dm.put("batteryStatus", 3)
            dm.put("brand", "Redmi")
            dm.put("buildSerial", "unknown")
            dm.put("device", "marble")
            dm.put("imei", guid)
            dm.put("imsi", "")
            dm.put("manufacturer", "Xiaomi")
            dm.put("uuid", guid)
            for (f in listOf("accelerometer", "gravity", "gyroscope", "light", "magnetic", "orientation", "pressure", "step_counter", "temperature")) {
                dm.put(f, false)
                dm.put(f + "Value", "")
            }
            val dataJson = dm.toString()
            val (aesKey, aesStr) = kgAesEncryptB64(dataJson)
            val pHex = kgRsaPkcs1Hex("{\"aes\":\"$aesKey\",\"uid\":0,\"token\":\"\"}")
            if (pHex.isBlank()) { rlog("rsa fail"); return@withContext "" }
            val clientTime = (System.currentTimeMillis() / 1000L).toString()
            val params = linkedMapOf(
                "dfid" to "-",
                "mid" to mid,
                "uuid" to "-",
                "appid" to "3116",
                "clientver" to "11440",
                "clienttime" to clientTime,
                "part" to "1",
                "platid" to "1",
                "p" to pHex
            )
            val signature = kgAndroidSign(params, aesStr)
            val query = params.keys.sorted().joinToString("&") { k -> k + "=" + Http.enc(params[k].orEmpty()) } + "&signature=$signature"
            val url = "https://userservice.kugou.com/risk/v3/r_register_dev?$query"
            val headers = mapOf(
                "User-Agent" to "Android15-1070-11083-46-0-DiscoveryDRADProtocol-wifi",
                "Content-Type" to "application/x-www-form-urlencoded",
                "dfid" to "-",
                "clienttime" to clientTime,
                "mid" to mid,
                "kg-rc" to "1",
                "kg-thash" to "5d816a0",
                "kg-rec" to "1",
                "kg-rf" to "B9EDA08A64250DEFFBCADDEE00F8F25F"
            )
            val bytes = kgPostRaw(url, aesStr, headers)
            if (bytes == null || bytes.isEmpty()) { rlog("empty response"); return@withContext "" }
            val b64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
            val dec = kgAesDecryptB64(b64, aesKey)
            rlog("resp bytes=${bytes.size} dec=${dec.take(300)}")
            if (dec.isBlank()) {
                rlog("plain=${String(bytes, Charsets.UTF_8).take(300)}")
                return@withContext ""
            }
            val o = JSONObject(dec)
            val dfid = o.optJSONObject("data")?.optString("dfid").orEmpty().ifBlank { o.optString("dfid") }
            rlog("status=${o.optInt("status", -1)} dfid=${dfid.take(20)}")
            dfid
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            rlog("fail ${e.javaClass.simpleName}: ${e.message}")
            ""
        }
    }
    fun kgRandomDev(): String {
        val pool = "1234567890ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        val rnd = java.security.SecureRandom()
        val sb = StringBuilder()
        for (i in 0 until 10) sb.append(pool[rnd.nextInt(pool.length)])
        return sb.toString()
    }

    private fun kgHexToBytes(hex: String): ByteArray {
        val s = hex.trim()
        val n = s.length / 2
        val out = ByteArray(n)
        for (i in 0 until n) {
            out[i] = s.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return out
    }

    private fun kgAesEncHexFixed(plain: String, key: String, iv: String): String {
        return try {
            val cipher = javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(
                javax.crypto.Cipher.ENCRYPT_MODE,
                javax.crypto.spec.SecretKeySpec(key.toByteArray(Charsets.UTF_8), "AES"),
                javax.crypto.spec.IvParameterSpec(iv.toByteArray(Charsets.UTF_8))
            )
            val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            ct.joinToString("") { b -> (b.toInt() and 0xFF).toString(16).padStart(2, '0') }
        } catch (e: Exception) { "" }
    }

    private fun kgAesEncHexRandom(plain: String): Pair<String, String> {
        val pool = "1234567890abcdefghijklmnopqrstuvwxyz"
        val rnd = java.security.SecureRandom()
        val sb = StringBuilder()
        for (i in 0 until 16) sb.append(pool[rnd.nextInt(pool.length)])
        val tempKey = sb.toString()
        val md = kgMd5Hex(tempKey)
        val key = md.substring(0, 32)
        val iv = key.substring(key.length - 16)
        return tempKey to kgAesEncHexFixed(plain, key, iv)
    }

    private fun kgAesDecryptHexDynamic(hexCipher: String, tempKey: String): String {
        return try {
            val md = kgMd5Hex(tempKey)
            val key = md.substring(0, 32)
            val iv = key.substring(key.length - 16)
            val ct = kgHexToBytes(hexCipher)
            val cipher = javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(
                javax.crypto.Cipher.DECRYPT_MODE,
                javax.crypto.spec.SecretKeySpec(key.toByteArray(Charsets.UTF_8), "AES"),
                javax.crypto.spec.IvParameterSpec(iv.toByteArray(Charsets.UTF_8))
            )
            String(cipher.doFinal(ct), Charsets.UTF_8)
        } catch (e: Exception) { "" }
    }

    private fun kgRsaRawHex(plain: String): String {
        return try {
            val b64Key = "MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDECi0Np2UR87scwrvTr72L6oO01rBbbBPriSDFPxr3Z5syug0O24QyQO8bg27+0+4kBzTBTBOZ/WWU0WryL1JSXRTXLgFVxtzIY41Pe7lPOgsfTCn5kZcvKhYKJesKnnJDNr5/abvTGf+rHG3YRwsCHcQ08/q6ifSioBszvb3QiwIDAQAB"
            val der = android.util.Base64.decode(b64Key, android.util.Base64.DEFAULT)
            val pub = java.security.KeyFactory.getInstance("RSA")
                .generatePublic(java.security.spec.X509EncodedKeySpec(der)) as java.security.interfaces.RSAPublicKey
            val modLen = (pub.modulus.bitLength() + 7) / 8
            val data = plain.toByteArray(Charsets.UTF_8)
            val padded = ByteArray(modLen)
            System.arraycopy(data, 0, padded, 0, minOf(data.size, modLen))
            val m = java.math.BigInteger(1, padded)
            val c = m.modPow(pub.publicExponent, pub.modulus)
            var hex = c.toString(16)
            if (hex.length < modLen * 2) hex = "0".repeat(modLen * 2 - hex.length) + hex
            hex
        } catch (e: Exception) { "" }
    }

    private fun kgPostString(url: String, body: String, headers: Map<String, String>): String {
        return try {
            val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 15000
            conn.readTimeout = 20000
            headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            try { conn.disconnect() } catch (_: Exception) { }
            if (code !in 200..299) {
                try { Log.i("WspodKgLogin", "http $code body=${text.take(200)}") } catch (_: Exception) { }
            }
            text
        } catch (e: Exception) {
            try { Log.i("WspodKgLogin", "post fail ${e.javaClass.simpleName}: ${e.message} url=${url.take(90)}") } catch (_: Exception) { }
            ""
        }
    }

    private fun kgSignParamsKey(data: String): String =
        kgMd5Hex("3116" + "LnT6xpN3khm36zse0QzvmgTZ3waWdRSA" + "11440" + data)

    suspend fun sendSmsCode(mobile: String, cookie: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        fun slog(msg: String) { try { Log.i("WspodKgLogin", msg) } catch (_: Exception) { } }
        val cm = cookieMap(cookie)
        val mid = cm["KUGOU_API_MID"].orEmpty().ifBlank { cm["kg_mid"].orEmpty() }.ifBlank { "-" }
        val dfid = cm["dfid"].orEmpty().ifBlank { cm["kg_dfid"].orEmpty() }.ifBlank { "-" }
        val body = "{\"businessid\":5,\"mobile\":\"$mobile\",\"plat\":3}"
        val ct = (System.currentTimeMillis() / 1000L).toString()
        val params = linkedMapOf(
            "dfid" to dfid,
            "mid" to mid,
            "uuid" to "-",
            "appid" to "3116",
            "clientver" to "11440",
            "clienttime" to ct
        )
        val sig = kgAndroidSign(params, body)
        val query = params.keys.sorted().joinToString("&") { k -> k + "=" + Http.enc(params[k].orEmpty()) } + "&signature=$sig"
        val headers = mapOf(
            "User-Agent" to "Android15-1070-11083-46-0-DiscoveryDRADProtocol-wifi",
            "Content-Type" to "application/json",
            "dfid" to dfid,
            "clienttime" to ct,
            "mid" to mid,
            "kg-rc" to "1",
            "kg-thash" to "5d816a0",
            "kg-rec" to "1",
            "kg-rf" to "B9EDA08A64250DEFFBCADDEE00F8F25F",
            "Cookie" to cookie
        )
        var raw = kgPostString("https://login.user.kugou.com/v7/send_mobile_code?$query", body, headers)
        if (raw.isBlank() || !raw.trim().startsWith("{")) {
            val httpRaw = kgPostString("http://login.user.kugou.com/v7/send_mobile_code?$query", body, headers)
            if (httpRaw.isNotBlank()) raw = httpRaw
        }
        slog("send_code raw=${raw.take(300)}")
        if (raw.isBlank()) return@withContext Pair(false, "短信接口无响应")
        try {
            val o = JSONObject(raw)
            val st = o.optInt("status", -1)
            val ec = o.optInt("error_code", o.optInt("errcode", -1))
            val msg = o.optString("errmsg").ifBlank { o.optString("error") }.ifBlank { o.optString("message") }
            if (st == 1) Pair(true, "验证码已发送")
            else Pair(false, msg.ifBlank { "发送失败($ec)" })
        } catch (e: Exception) {
            Pair(false, "返回解析失败")
        }
    }

    suspend fun loginByCode(mobile: String, code: String, cookie: String): KgLoginOutcome = withContext(Dispatchers.IO) {
        fun llog(msg: String) { try { Log.i("WspodKgLogin", msg) } catch (_: Exception) { } }
        try {
            val cm = cookieMap(cookie)
            val guid = cm["KUGOU_API_GUID"].orEmpty()
            val mid = cm["KUGOU_API_MID"].orEmpty().ifBlank { "-" }
            val mac = cm["KUGOU_API_MAC"].orEmpty().ifBlank { "02:00:00:00:00:00" }
            val dev = cm["KUGOU_API_DEV"].orEmpty()
            val dfid = cm["dfid"].orEmpty().ifBlank { "-" }
            val dateTime = System.currentTimeMillis()

            val enc = kgAesEncHexRandom("{\"mobile\":\"$mobile\",\"code\":\"$code\"}")
            val t1 = kgAesEncHexFixed("|$dateTime", "5e4ef500e9597fe004bd09a46d8add98", "04bd09a46d8add98")
            val t2 = kgAesEncHexFixed(
                "$guid|0f607264fc6318a92b9e13c65db7cd3c|$mac|$dev|$dateTime",
                "fd14b35e3f81af3817a20ae7adae7020",
                "17a20ae7adae7020"
            )
            val masked = if (mobile.length >= 11) {
                mobile.substring(0, 2) + "*****" + mobile.substring(10, 11)
            } else mobile
            val key = kgSignParamsKey(dateTime.toString())
            val pkPlain = "{\"clienttime_ms\":$dateTime,\"key\":\"${enc.first}\"}"
            val pk = kgRsaRawHex(pkPlain).uppercase()
            val body = "{\"plat\":1,\"support_multi\":1,\"t1\":\"$t1\",\"t2\":\"$t2\",\"clienttime_ms\":$dateTime,\"mobile\":\"$masked\",\"key\":\"$key\",\"pk\":\"$pk\",\"params\":\"${enc.second}\",\"dfid\":\"$dfid\",\"dev\":\"$dev\",\"gitversion\":\"5f0b7c4\"}"

            val ct = (dateTime / 1000L).toString()
            val params = linkedMapOf(
                "dfid" to dfid,
                "mid" to mid,
                "uuid" to "-",
                "appid" to "3116",
                "clientver" to "11440",
                "clienttime" to ct
            )
            val sig = kgAndroidSign(params, body)
            val query = params.keys.sorted().joinToString("&") { k -> k + "=" + Http.enc(params[k].orEmpty()) } + "&signature=$sig"
            val loginCookie = "dfid=$dfid; mid=$mid; KUGOU_API_MID=$mid; KUGOU_API_GUID=$guid; KUGOU_API_DEV=$dev; KUGOU_API_MAC=$mac"
            val headers = mapOf(
                "User-Agent" to "Android16-1070-11440-130-0-LOGIN-wifi",
                "support-calm" to "1",
                "Content-Type" to "application/json",
                "dfid" to dfid,
                "clienttime" to ct,
                "mid" to mid,
                "kg-rc" to "1",
                "kg-thash" to "5d816a0",
                "kg-rec" to "1",
                "kg-rf" to "B9EDA08A64250DEFFBCADDEE00F8F25F",
                "Cookie" to loginCookie
            )
            val raw = kgPostString("https://loginserviceretry.kugou.com/v7/login_by_verifycode?$query", body, headers)
            llog("login raw=${raw.take(400)}")
            if (raw.isBlank()) return@withContext KgLoginOutcome(false, "登录接口无响应", "", "")

            val o = JSONObject(raw)
            val st = o.optInt("status", -1)
            if (st != 1) {
                val ec = o.optInt("error_code", o.optInt("errcode", -1))
                val msg = o.optString("errmsg").ifBlank { o.optString("error") }.ifBlank { o.optString("message") }
                return@withContext KgLoginOutcome(false, msg.ifBlank { "登录失败($ec)" }, "", "")
            }
            val data = o.optJSONObject("data")
            var token = data?.optString("token").orEmpty().let { if (it == "null") "" else it }
            var uid = data?.optString("userid").orEmpty().let { if (it == "null") "" else it }
            fun present(obj: JSONObject?, key: String): String {
                if (obj == null || !obj.has(key) || obj.isNull(key)) return ""
                val s = obj.opt(key)?.toString()?.trim().orEmpty()
                return if (s == "" || s.equals("null", true) || s.equals("undefined", true)) "" else s
            }
            var vipToken = present(data, "vip_token")
            var vipType = present(data, "vip_type")
            var loginT1 = present(data, "t1")
            val sec = data?.optString("secu_params").orEmpty()
            if (sec.isNotBlank() && sec != "null") {
                val dec = kgAesDecryptHexDynamic(sec, enc.first)
                llog("secu dec=${dec.take(300)}")
                if (dec.isNotBlank()) {
                    try {
                        val so = JSONObject(dec)
                        if (token.isBlank()) token = so.optString("token").orEmpty().let { if (it == "null") "" else it }
                        if (uid.isBlank()) uid = so.optString("userid").orEmpty().let { if (it == "null") "" else it }
                        present(so, "vip_token").takeIf { it.isNotBlank() }?.let { vipToken = it }
                        present(so, "vip_type").takeIf { it.isNotBlank() }?.let { vipType = it }
                        present(so, "t1").takeIf { it.isNotBlank() }?.let { loginT1 = it }
                    } catch (e: Exception) {
                        if (token.isBlank() && !dec.trim().startsWith("{")) token = dec.trim()
                    }
                }
            }
            if (uid.isBlank()) uid = data?.optString("userid").orEmpty().let { if (it == "null") "" else it }
            if (token.isBlank()) return@withContext KgLoginOutcome(false, "登录成功但未返回 token", "", uid)
            llog("login ok tokenLen=${token.length} uid=$uid vipType=$vipType vipTokenLen=${vipToken.length} t1Len=${loginT1.length}")
            KgLoginOutcome(true, "登录成功", token, uid, vipToken, vipType, loginT1)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            llog("login fail ${e.javaClass.simpleName}: ${e.message}")
            KgLoginOutcome(false, e.message ?: "登录失败", "", "")
        }
    }

    /**
     * 用已有登录 token 续期会话，并取回当前渠道的 vip_token / vip_type。
     * 概念版 Android 网关的 VIP 取链接口认这套凭证；旧版只保存 token/userid 的登录态需要续一次。
     */
    suspend fun refreshLoginToken(token: String, uid: String, cookie: String): KgLoginOutcome = withContext(Dispatchers.IO) {
        fun rlog(msg: String) { try { Log.i("WspodKgRefresh", msg) } catch (_: Exception) { } }
        val oldToken = token.trim()
        val userId = uid.trim()
        if (oldToken.isBlank() || userId.isBlank()) return@withContext KgLoginOutcome(false, "缺少 token 或 userid", oldToken, userId)
        try {
            val cm = cookieMap(cookie)
            val dfid = cm["dfid"].orEmpty().ifBlank { cm["kg_dfid"].orEmpty() }.ifBlank { "-" }
            val mid = cm["KUGOU_API_MID"].orEmpty().ifBlank { cm["kg_mid"].orEmpty() }.ifBlank { cm["mid"].orEmpty() }
            val guid = cm["KUGOU_API_GUID"].orEmpty().ifBlank { cm["kg_uuid"].orEmpty() }
            val mac = cm["KUGOU_API_MAC"].orEmpty().ifBlank { "02:00:00:00:00:00" }
            val dev = cm["KUGOU_API_DEV"].orEmpty()
            if (mid.isBlank() || guid.isBlank() || dev.isBlank()) {
                rlog("skip: missing device fields mid=${mid.isNotBlank()} guid=${guid.isNotBlank()} dev=${dev.isNotBlank()}")
                return@withContext KgLoginOutcome(false, "缺少酷狗设备信息，请重新登录", oldToken, userId)
            }
            val oldT1 = cm["t1"].orEmpty()
            val dateNow = System.currentTimeMillis()
            val ct = dateNow / 1000L
            val p3 = kgAesEncHexFixed(
                "{\"clienttime\":$ct,\"token\":${JSONObject.quote(oldToken)}}",
                "c24f74ca2820225badc01946dba4fdf7", "adc01946dba4fdf7"
            )
            val encParams = kgAesEncHexRandom("{}")
            val pkPlain = "{\"clienttime_ms\":$dateNow,\"key\":\"${encParams.first}\"}"
            val pk = kgRsaRawHex(pkPlain)
            val t2 = kgAesEncHexFixed(
                "$guid|0f607264fc6318a92b9e13c65db7cd3c|$mac|$dev|$dateNow",
                "fd14b35e3f81af3817a20ae7adae7020", "17a20ae7adae7020"
            )
            val t1 = kgAesEncHexFixed(
                "$oldT1|$dateNow",
                "5e4ef500e9597fe004bd09a46d8add98", "04bd09a46d8add98"
            )
            val dataMap = JSONObject().apply {
                put("dfid", dfid)
                put("p3", p3)
                put("plat", 1)
                put("t1", t1)
                put("t2", t2)
                put("t3", "MCwwLDAsMCwwLDAsMCwwLDA=")
                put("pk", pk)
                put("params", encParams.second)
                put("userid", userId)
                put("clienttime_ms", dateNow)
                put("dev", dev)
            }
            val body = dataMap.toString()
            val params = linkedMapOf(
                "dfid" to dfid,
                "mid" to mid,
                "uuid" to "-",
                "appid" to "3116",
                "clientver" to "11440",
                "clienttime" to ct.toString(),
                "token" to oldToken,
                "userid" to userId
            )
            val signature = kgAndroidSign(params, body)
            val query = params.keys.sorted().joinToString("&") { k -> k + "=" + Http.enc(params[k].orEmpty()) } + "&signature=$signature"
            val headers = mapOf(
                "User-Agent" to "Android15-1070-11083-46-0-DiscoveryDRADProtocol-wifi",
                "Content-Type" to "application/json",
                "dfid" to dfid,
                "clienttime" to ct.toString(),
                "mid" to mid,
                "kg-rc" to "1",
                "kg-thash" to "5d816a0",
                "kg-rec" to "1",
                "kg-rf" to "B9EDA08A64250DEFFBCADDEE00F8F25F",
                "Cookie" to cookie
            )
            var raw = kgPostString("http://login.user.kugou.com/v5/login_by_token?$query", body, headers)
            if (raw.isBlank() || !raw.trim().startsWith("{")) {
                val alt = kgPostString("https://login.user.kugou.com/v5/login_by_token?$query", body, headers)
                if (alt.isNotBlank()) raw = alt
            }
            if (raw.isBlank()) return@withContext KgLoginOutcome(false, "凭证续期接口无响应", oldToken, userId)
            val root = JSONObject(raw)
            val st = root.optInt("status", -1)
            if (st != 1) {
                val ec = root.optInt("error_code", root.optInt("errcode", -1))
                rlog("refresh refused status=$st err=$ec msg=${root.optString("error_msg", root.optString("errmsg", "")).take(80)}")
                return@withContext KgLoginOutcome(false, root.optString("error_msg", root.optString("errmsg", "凭证续期失败($ec)")), oldToken, userId)
            }
            val rd = root.optJSONObject("data")
            fun present(obj: JSONObject?, key: String): String {
                if (obj == null || !obj.has(key) || obj.isNull(key)) return ""
                val s = obj.opt(key)?.toString()?.trim().orEmpty()
                return if (s == "" || s.equals("null", true) || s.equals("undefined", true)) "" else s
            }
            var newToken = present(rd, "token")
            val respUid = present(rd, "userid").ifBlank { present(rd, "user_id") }
            var vipToken = present(rd, "vip_token")
            var vipType = present(rd, "vip_type")
            var newT1 = present(rd, "t1")
            present(rd, "secu_params").takeIf { it.isNotBlank() }?.let { sec ->
                val dec = kgAesDecryptHexDynamic(sec, encParams.first)
                if (dec.isNotBlank()) {
                    try {
                        val so = JSONObject(dec)
                        present(so, "token").takeIf { it.isNotBlank() }?.let { newToken = it }
                        present(so, "vip_token").takeIf { it.isNotBlank() }?.let { vipToken = it }
                        present(so, "vip_type").takeIf { it.isNotBlank() }?.let { vipType = it }
                        present(so, "t1").takeIf { it.isNotBlank() }?.let { newT1 = it }
                    } catch (_: Exception) {
                        if (newToken.isBlank() && !dec.trim().startsWith("{")) newToken = dec.trim()
                    }
                }
            }
            if (respUid.isNotBlank() && respUid != userId) {
                rlog("refresh account mismatch")
                return@withContext KgLoginOutcome(false, "续期返回账号不一致", oldToken, userId)
            }
            if (newToken.isBlank()) newToken = oldToken
            if (vipType == "0") vipType = ""
            rlog("refresh ok tokenChanged=${newToken != oldToken} vipTokenLen=${vipToken.length} vipType=${vipType.ifBlank { "-" }} t1Len=${newT1.length}")
            KgLoginOutcome(true, "续期成功", newToken, userId, vipToken, vipType, newT1)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            rlog("refresh fail ${e.javaClass.simpleName}: ${e.message}")
            KgLoginOutcome(false, e.message ?: "凭证续期失败", oldToken, userId)
        }
    }
    override suspend fun playlists(cookie: String): List<PlaylistInfo> = withContext(Dispatchers.IO) {
        val out = ArrayList<PlaylistInfo>()
        fun plog(msg: String) { try { Log.i("WspodKgPlaylist", msg) } catch (_: Exception) { } }
        val cm = cookieMap(cookie)
        val token = cm["token"].orEmpty().ifBlank { cm["t"].orEmpty() }
        var uid = cm["userid"].orEmpty().ifBlank { cm["uid"].orEmpty() }.ifBlank { cm["KugooID"].orEmpty() }
        if (uid.isBlank() && token.isNotBlank()) uid = kgUidFromToken(token)
        if (uid.isBlank() || token.isBlank()) {
            plog("gateway skip uid=${uid.isNotBlank()} token=${token.isNotBlank()}")
            return@withContext emptyList()
        }
        val mid = cm["KUGOU_API_MID"].orEmpty().ifBlank { cm["kg_mid"].orEmpty() }.ifBlank { cm["mid"].orEmpty() }.ifBlank { "-" }
        val dfid = cm["dfid"].orEmpty().ifBlank { cm["kg_dfid"].orEmpty() }.ifBlank { "-" }
        val body = "{\"userid\":\"$uid\",\"token\":\"$token\",\"total_ver\":979,\"type\":2,\"page\":1,\"pagesize\":100}"
        val clientTime = (System.currentTimeMillis() / 1000L).toString()
        val params = linkedMapOf(
            "dfid" to dfid,
            "mid" to mid,
            "uuid" to "-",
            "appid" to "3116",
            "clientver" to "11440",
            "clienttime" to clientTime,
            "token" to token,
            "userid" to uid,
            "plat" to "1"
        )
        val signature = kgAndroidSign(params, body)
        val query = params.keys.sorted().joinToString("&") { k -> k + "=" + Http.enc(params[k].orEmpty()) } + "&signature=$signature"
        val url = "https://gateway.kugou.com/v7/get_all_list?$query"
        val headers = mapOf(
            "User-Agent" to "Android15-1070-11083-46-0-DiscoveryDRADProtocol-wifi",
            "Content-Type" to "application/json",
            "x-router" to "cloudlist.service.kugou.com",
            "dfid" to dfid,
            "clienttime" to clientTime,
            "mid" to mid,
            "kg-rc" to "1",
            "kg-thash" to "5d816a0",
            "kg-rec" to "1",
            "kg-rf" to "B9EDA08A64250DEFFBCADDEE00F8F25F",
            "Cookie" to cookie
        )
        val raw = kgGatewayPost(url, body, headers)
        plog("gateway dfid=${dfid.take(12)} mid=${mid.take(8)} len=${raw.length} head=${raw.take(300)}")
        if (raw.isNotBlank()) {
            try {
                val root = JSONObject(raw)
                ProviderDiagnostics.response("kugou", "playlists", root)
                val data = root.optJSONObject("data")
                val arrays = listOfNotNull(
                    data?.optJSONArray("info"),
                    data?.optJSONArray("list"),
                    root.optJSONArray("info"),
                    root.optJSONArray("list")
                )
                var parsed: List<PlaylistInfo> = emptyList()
                for (a in arrays) {
                    val l = parsePlaylistArray(a)
                    if (l.isNotEmpty()) { parsed = l; break }
                }
                plog("gateway status=${root.optInt("status", -1)} err=${root.optInt("errcode", root.optInt("error_code", -1))} parsed=${parsed.size}")
                if (parsed.isNotEmpty()) {
                    out.addAll(parsed)
                    ProviderDiagnostics.note("kugou", "playlists", "gateway=${parsed.size}")
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                plog("gateway parse fail ${e.javaClass.simpleName}: ${e.message}")
            }
        }
        if (out.isEmpty()) ProviderDiagnostics.note("kugou", "playlists", "gateway empty")
        out.distinctBy { it.id }.take(100)
    }

    override suspend fun recommendedPlaylists(cookie: String): List<PlaylistInfo> = withContext(Dispatchers.IO) {
        val attempts = ArrayList<String>()
        val urls = listOf(
            "https://mobilecdn.kugou.com/api/v3/plist/index?page=1&pagesize=30&version=9108",
            "https://m.kugou.com/plist/index?json=true"
        )
        for (u in urls) {
            try {
                val root = JSONObject(Http.get(u, headers, cookie))
                ProviderDiagnostics.response("kugou", "recommended", root)
                val arr = root.optJSONObject("data")?.optJSONArray("info")
                    ?: root.optJSONObject("plist")?.optJSONObject("list")?.optJSONArray("info")
                    ?: root.optJSONArray("info")
                val list = parsePlaylistArray(arr)
                    .map { it.copy(subtitle = if (it.subtitle.contains("推荐")) it.subtitle else it.subtitle + " · 推荐") }
                if (list.isNotEmpty()) {
                    ProviderDiagnostics.note("kugou", "recommended", "received=${list.size}")
                    return@withContext list.distinctBy { it.id }.take(80)
                }
                attempts.add("empty")
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                attempts.add(e.javaClass.simpleName)
            }
        }
        ProviderDiagnostics.note("kugou", "recommended", attempts.joinToString(" | ").ifBlank { "no data" })
        emptyList()
    }

    private fun parseGatewaySong(s: JSONObject): Track? {
        val hash = s.firstText("hash", "audio_hash").trim()
        if (hash.isBlank()) return null
        val rawName = s.firstText("name", "filename", "file_name").trim()
        var title = rawName.substringBeforeLast('.').trim()
        var artist = ""
        val parts = title.split(" - ", limit = 2)
        if (parts.size == 2) {
            artist = parts[0].trim()
            title = parts[1].trim()
        }
        val singers = s.optJSONArray("singerinfo")
        if (singers != null) {
            val names = ArrayList<String>()
            for (i in 0 until singers.length()) {
                val so = singers.optJSONObject(i)
                val nm = so?.optString("name").orEmpty()
                if (nm.isNotBlank()) names.add(nm)
            }
            if (names.isNotEmpty()) artist = names.joinToString(" / ")
        }
        val albumObj = s.optJSONObject("albuminfo")
        val album = cleanKugouText(albumObj?.optString("name").orEmpty())
        val albumId = albumObj?.optString("id").orEmpty().ifBlank { s.firstText("album_id") }
        val durMs = s.optLong("timelen", 0L)
        val duration = if (durMs > 0L) ((durMs + 999L) / 1000L).toInt() else s.optInt("duration", 0)
        val cover = s.firstText("cover", "imgurl", "pic")
        val tp = s.optJSONObject("trans_param")
        val high = tp?.optString("ogg_320_hash").orEmpty().ifBlank { tp?.optString("320hash").orEmpty() }
        val lossless = tp?.optString("flac_hash").orEmpty().ifBlank { tp?.optString("sqhash").orEmpty() }
        val priv = s.optInt("media_privilege", 0)
        val vip = priv == 8 || priv == 10
        val audioId = s.optString("audio_id").orEmpty()
        val mixId = s.optString("mixsongid").orEmpty()
        return Track(
            "kugou:$hash", ProviderId.KUGOU, hash,
            title.ifBlank { rawName }, artist.ifBlank { "未知艺术家" }, album, duration,
            artUrl = coverUrl(cover), albumId = albumId.takeIf { it.isNotBlank() },
            highHash = high.takeIf { it.isNotBlank() },
            losslessHash = lossless.takeIf { it.isNotBlank() },
            vip = vip,
            encodeAlbumAudioId = mixId.takeIf { it.length >= 10 },
            albumAudioId = audioId.takeIf { it.isNotBlank() }
        )
    }
    override suspend fun playlistTracks(playlistId: String, cookie: String): List<Track> = withContext(Dispatchers.IO) {
        val out = ArrayList<Track>()
        fun plog(msg: String) { try { Log.i("WspodKgPlaylist", msg) } catch (_: Exception) { } }
        val type: KugouPlaylistType
        val rawId: String
        when {
            playlistId.startsWith("collection:") -> {
                type = KugouPlaylistType.COLLECTION
                rawId = playlistId.removePrefix("collection:")
            }
            playlistId.startsWith("list:") -> {
                type = KugouPlaylistType.USER_LIST
                rawId = playlistId.removePrefix("list:")
            }
            else -> {
                type = KugouPlaylistType.SPECIAL
                rawId = playlistId
            }
        }
        if (rawId.isBlank()) return@withContext emptyList()
        val cm = cookieMap(cookie)
        val appToken = cm["token"].orEmpty().ifBlank { cm["t"].orEmpty() }
        var uid = cm["userid"].orEmpty().ifBlank { cm["uid"].orEmpty() }
        if (uid.isBlank() && appToken.isNotBlank()) uid = kgUidFromToken(appToken)
        val mid = cm["KUGOU_API_MID"].orEmpty().ifBlank { cm["kg_mid"].orEmpty() }.ifBlank { "-" }
        val dfid = cm["dfid"].orEmpty().ifBlank { cm["kg_dfid"].orEmpty() }.ifBlank { "-" }

        fun extractSongs(arr: JSONArray?): Int {
            if (arr == null) return 0
            var n = 0
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                (parseSearchSong(o) ?: parseGatewaySong(o))?.let { out.add(it); n++ }
            }
            return n
        }

        // 1) 云歌单 gateway /v4/get_list_all_file_v3
        if (appToken.isNotBlank() && uid.isNotBlank()) {
            val listTypes = if (type == KugouPlaylistType.SPECIAL) listOf(0, 2) else listOf(2, 0)
            for (ltype in listTypes) {
                try {
                    val body = "{\"listid\":\"$rawId\",\"userid\":\"$uid\",\"type\":$ltype,\"page\":1,\"pagesize\":300,\"area_code\":1,\"allplatform\":1,\"show_cover\":1,\"token\":\"$appToken\"}"
                    val ct = (System.currentTimeMillis() / 1000L).toString()
                    val params = linkedMapOf(
                        "dfid" to dfid,
                        "mid" to mid,
                        "uuid" to "-",
                        "appid" to "3116",
                        "clientver" to "11440",
                        "clienttime" to ct,
                        "token" to appToken,
                        "userid" to uid,
                        "plat" to "1"
                    )
                    val sig = kgAndroidSign(params, body)
                    val query = params.keys.sorted().joinToString("&") { k -> k + "=" + Http.enc(params[k].orEmpty()) } + "&signature=$sig"
                    val url = "https://gateway.kugou.com/v4/get_list_all_file_v3?$query"
                    val gwHeaders = mapOf(
                        "User-Agent" to "Android15-1070-11083-46-0-DiscoveryDRADProtocol-wifi",
                        "Content-Type" to "application/json",
                        "x-router" to "cloudlist.service.kugou.com",
                        "dfid" to dfid,
                        "clienttime" to ct,
                        "mid" to mid,
                        "kg-rc" to "1",
                        "kg-thash" to "5d816a0",
                        "kg-rec" to "1",
                        "kg-rf" to "B9EDA08A64250DEFFBCADDEE00F8F25F",
                        "Cookie" to cookie
                    )
                    val raw = kgGatewayPost(url, body, gwHeaders)
                    if (raw.isNotBlank()) {
                        val root = JSONObject(raw)
                        val data = root.optJSONObject("data") ?: root
                        val arr = data.optJSONArray("info")
                            ?: data.optJSONArray("songs")
                            ?: data.optJSONArray("list")
                            ?: root.optJSONArray("info")
                        val n = extractSongs(arr)
                        plog("gateway tracks type=$type rawId=$rawId ltype=$ltype status=${root.optInt("status", -1)} err=${root.optInt("errcode", root.optInt("error_code", -1))} n=$n raw=${raw.take(220)}")
                        if (out.isNotEmpty()) break
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    plog("gateway tracks fail ${e.javaClass.simpleName}: ${e.message}")
                }
            }
        }
        if (out.isNotEmpty()) return@withContext out.distinctBy { it.id }

        // 2) 旧接口兜底
        val token = appToken
        val urls = LinkedHashSet<String>()
        when (type) {
            KugouPlaylistType.SPECIAL -> {
                urls.add("https://mobilecdn.kugou.com/api/v3/special/song?specialid=$rawId&page=1&pagesize=100&version=9108")
                urls.add("https://m.kugou.com/plist/list/$rawId?json=true")
            }
            KugouPlaylistType.USER_LIST -> {
                urls.add("https://mobilecdn.kugou.com/api/v3/user/songlist?listid=$rawId&page=1&pagesize=100&version=9108")
                urls.add("https://mobilecdn.kugou.com/api/v3/playlist/song?listid=$rawId&page=1&pagesize=100&version=9108")
                urls.add("https://wwwapi.kugou.com/yy/index.php?r=playlist/user/song&listid=$rawId&page=1&pagesize=100&platid=4&userid=$uid&token=${Http.enc(token)}")
                urls.add("https://m.kugou.com/plist/list/$rawId?json=true")
            }
            KugouPlaylistType.COLLECTION -> {
                urls.add("https://mobilecdn.kugou.com/api/v3/special/song?specialid=$rawId&page=1&pagesize=100&version=9108")
                urls.add("https://wwwapi.kugou.com/yy/index.php?r=playlist/collection/song&global_collection_id=$rawId&page=1&pagesize=100&platid=4&userid=$uid&token=${Http.enc(token)}")
                urls.add("https://m.kugou.com/plist/list/$rawId?json=true")
            }
        }
        for (u in urls) {
            try {
                val raw = Http.get(u, headers, cookie)
                val root = JSONObject(raw)
                ProviderDiagnostics.response("kugou", "playlist_tracks", root)
                val data = root.optJSONObject("data") ?: root
                val arr = data.optJSONArray("info")
                    ?: data.optJSONArray("songs")
                    ?: data.optJSONArray("list")
                    ?: root.optJSONArray("info")
                    ?: root.optJSONObject("plist")?.optJSONObject("list")?.optJSONArray("info")
                    ?: root.optJSONObject("info")?.optJSONObject("list")?.optJSONArray("info")
                val n = extractSongs(arr)
                plog("tracks type=$type rawId=$rawId url=${u.take(70)} status=${root.optInt("status", -1)} err=${root.optInt("errcode", root.optInt("error_code", -1))} n=$n raw=${raw.take(200)}")
                if (out.isNotEmpty()) break
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                plog("tracks fail ${u.take(70)} ${e.javaClass.simpleName}: ${e.message}")
                ProviderDiagnostics.failure("kugou", "playlist_tracks", e)
            }
        }
        ProviderDiagnostics.note("kugou", "playlist_tracks", "type=$type count=${out.size}")
        out.distinctBy { it.id }
    }

    private fun parseAlbumInfo(o: JSONObject): AlbumInfo? {
        val id = o.firstText("albumid", "album_id", "id")
        val name = cleanKugouText(o.firstText("albumname", "album_name", "name"))
        if (id.isBlank() || name.isBlank()) return null
        val artist = cleanKugouText(o.firstText("singername", "singer_name", "singer")).ifBlank { "未知艺术家" }
        val cover = o.firstText("imgurl", "cover", "pic")
        return AlbumInfo(ProviderId.KUGOU, id, name, artist, coverUrl(cover))
    }

    private fun parseArtistInfo(o: JSONObject): ArtistInfo? {
        val id = o.firstText("singerid", "singer_id", "id")
        val name = cleanKugouText(o.firstText("singername", "singer_name", "name"))
        if (name.isBlank()) return null
        val cover = o.firstText("imgurl", "avatar", "pic")
        return ArtistInfo(ProviderId.KUGOU, id.ifBlank { name }, name, coverUrl(cover))
    }

    override suspend fun searchAlbums(query: String, cookie: String): List<AlbumInfo> = withContext(Dispatchers.IO) {
        val attempts = ArrayList<String>()
        for (host in searchHosts) {
            val hostName = host.substringAfter("//").substringBefore(".")
            try {
                val url = "$host/api/v3/search/album?format=json&keyword=${Http.enc(query)}&page=1&pagesize=10&showtype=1"
                val root = JSONObject(Http.get(url, headers, cookie))
                ProviderDiagnostics.response("kugou", "albums", root)
                val info = root.optJSONObject("data")?.optJSONArray("info")
                if (info != null && info.length() > 0) {
                    val out = ArrayList<AlbumInfo>()
                    for (i in 0 until info.length()) info.optJSONObject(i)?.let { parseAlbumInfo(it)?.let { a -> out.add(a) } }
                    if (out.isNotEmpty()) {
                        ProviderDiagnostics.parsed("kugou", "albums", info.length(), out.size)
                        return@withContext out.distinctBy { it.id }.take(10)
                    }
                }
                attempts.add("$hostName=0")
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                attempts.add("$hostName=${e.javaClass.simpleName}")
            }
        }
        ProviderDiagnostics.note("kugou", "albums", attempts.joinToString(" | ").ifBlank { "empty" })
        emptyList()
    }

    override suspend fun searchArtists(query: String, cookie: String): List<ArtistInfo> = withContext(Dispatchers.IO) {
        val attempts = ArrayList<String>()
        for (host in searchHosts) {
            val hostName = host.substringAfter("//").substringBefore(".")
            try {
                val url = "$host/api/v3/search/singer?format=json&keyword=${Http.enc(query)}&page=1&pagesize=10&showtype=1"
                val root = JSONObject(Http.get(url, headers, cookie))
                ProviderDiagnostics.response("kugou", "artists", root)
                val info = root.optJSONObject("data")?.optJSONArray("info")
                if (info != null && info.length() > 0) {
                    val out = ArrayList<ArtistInfo>()
                    for (i in 0 until info.length()) info.optJSONObject(i)?.let { parseArtistInfo(it)?.let { a -> out.add(a) } }
                    if (out.isNotEmpty()) {
                        ProviderDiagnostics.parsed("kugou", "artists", info.length(), out.size)
                        return@withContext out.distinctBy { it.id }.take(10)
                    }
                }
                attempts.add("$hostName=0")
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                attempts.add("$hostName=${e.javaClass.simpleName}")
            }
        }
        ProviderDiagnostics.note("kugou", "artists", attempts.joinToString(" | ").ifBlank { "empty" })
        emptyList()
    }

    override suspend fun albumTracks(albumId: String, albumTitle: String, albumArtist: String, cookie: String): List<Track> =
        withContext(Dispatchers.IO) {
            if (albumId.isNotBlank() && !albumId.startsWith("name:")) {
                val out = ArrayList<Track>()
                for (host in searchHosts) {
                    try {
                        var page = 1
                        while (page <= 3) {
                            val url = "$host/api/v3/album/song?albumid=$albumId&page=$page&pagesize=100&version=9108"
                            val root = JSONObject(Http.get(url, headers, cookie))
                            if (page == 1 && out.isEmpty()) ProviderDiagnostics.response("kugou", "album_tracks", root)
                            val info = root.optJSONObject("data")?.optJSONArray("info") ?: break
                            if (info.length() == 0) break
                            for (i in 0 until info.length()) {
                                info.optJSONObject(i)?.let { parseSearchSong(it)?.let { t -> out.add(t) } }
                            }
                            if (info.length() < 100) break
                            page++
                        }
                        if (out.isNotEmpty()) return@withContext out.distinctBy { it.id }
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                    }
                }
            }
            if (albumId.isBlank() || albumId.startsWith("name:")) search((albumTitle + " " + albumArtist).trim(), cookie) else emptyList()
        }

    override suspend fun artistTracks(artistName: String, cookie: String): List<Track> = search(artistName, cookie)
}

internal data class LoginApiResult(
    val ok: Boolean,
    val message: String = "",
    val cookie: String = "",
    val needsCaptcha: Boolean = false
)

internal object LoginApi {
    private const val PRESET_KEY = "0CoJUm6Qyw8W8jud"
    private const val IV = "0102030405060708"
    private const val RSA_MODULUS = "e0b509f6259df8642dbc35662901477df22677ec152b5ff68ace615bb7b725152b3ab17a876aea8a5aa76d2e417629ec4ee341f56135fccf695280104e0312ecbda92557c93870114af6c9d05c4f7f0c3685b7a46bee255932575cce10b424d813cfe4875d3e82047b97ddef52741d546b8e289dc6935b3ece0462db0a22b8e7"
    private const val RSA_EXPONENT = "010001"
    private const val BASE62 = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
    private const val KG_SALT = "NVPh5oo715z5DIWAeQlhMDsWXXQV4hwt"
    private const val LOGIN_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    private fun md5Hex(s: String): String {
        val md = java.security.MessageDigest.getInstance("MD5")
        return md.digest(s.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    private fun aesEncrypt(text: String, key: String): String {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key.toByteArray(Charsets.UTF_8), "AES"), IvParameterSpec(IV.toByteArray(Charsets.UTF_8)))
        return Base64.encodeToString(cipher.doFinal(text.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }

    private fun rsaEncrypt(text: String): String {
        val m = BigInteger(RSA_MODULUS, 16)
        val e = BigInteger(RSA_EXPONENT, 16)
        val input = BigInteger(1, text.toByteArray(Charsets.UTF_8))
        return input.modPow(e, m).toString(16).padStart(256, '0')
    }

    private fun weapiBody(json: JSONObject): String {
        val sb = StringBuilder()
        repeat(16) { sb.append(BASE62[(Math.random() * BASE62.length).toInt()]) }
        val secret = sb.toString()
        val inner = aesEncrypt(json.toString(), PRESET_KEY)
        val params = aesEncrypt(inner, secret)
        val encSecKey = rsaEncrypt(secret.reversed())
        return "params=" + java.net.URLEncoder.encode(params, "UTF-8") + "&encSecKey=" + encSecKey
    }

    private fun postWeapi(path: String, payload: JSONObject): Pair<String, List<String>> {
        val body = weapiBody(payload)
        val headers = mapOf("Referer" to "https://music.163.com/", "Origin" to "https://music.163.com")
        return Http.postFull("https://music.163.com" + path, body, headers, "os=pc; appver=8.9.70")
    }

    private fun parseCookieMap(cookie: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        cookie.split(";").forEach { part ->
            val kv = part.trim(); val i = kv.indexOf('=')
            if (i > 0) map[kv.substring(0, i).trim()] = kv.substring(i + 1).trim()
        }
        return map
    }

    private fun collectSetCookies(setCookies: List<String>, into: MutableMap<String, String>) {
        setCookies.forEach { sc ->
            val first = sc.split(";").firstOrNull().orEmpty()
            val i = first.indexOf('=')
            if (i > 0) into[first.substring(0, i).trim()] = first.substring(i + 1).trim()
        }
    }

    suspend fun sendSms(providerKey: String, phone: String, cookie: String): LoginApiResult = withContext(Dispatchers.IO) {
        try {
            when (providerKey) {
                "netease" -> sendNeteaseSms(phone)
                "kugou" -> sendKugouSms(phone, cookie)
                else -> LoginApiResult(false, "QQ 音乐请使用扫码或官方登录")
            }
        } catch (e: Exception) {
            LoginApiResult(false, e.javaClass.simpleName + ": " + (e.message ?: "发送失败"))
        }
    }

    suspend fun login(providerKey: String, phone: String, code: String, cookie: String): LoginApiResult = withContext(Dispatchers.IO) {
        try {
            when (providerKey) {
                "netease" -> loginNetease(phone, code)
                "kugou" -> loginKugou(phone, code, cookie)
                else -> LoginApiResult(false, "QQ 音乐请使用扫码或官方登录")
            }
        } catch (e: Exception) {
            LoginApiResult(false, e.javaClass.simpleName + ": " + (e.message ?: "登录失败"))
        }
    }

    private fun extractUidFromJson(o: JSONObject?): String {
        if (o == null) return ""
        val keys = listOf("userid", "uid", "user_id", "userId", "t_userid")
        for (k in keys) {
            val v = o.optString(k).trim()
            if (v.isNotBlank() && v.all { it.isDigit() } && v.length >= 5) return v
        }
        val it = o.keys()
        while (it.hasNext()) {
            val key = it.next()
            val child = o.opt(key)
            val found = when (child) {
                is JSONObject -> extractUidFromJson(child)
                is JSONArray -> {
                    var r = ""
                    for (i in 0 until child.length()) {
                        val sub = child.optJSONObject(i)
                        if (sub != null) { r = extractUidFromJson(sub); if (r.isNotBlank()) break }
                    }
                    r
                }
                else -> ""
            }
            if (found.isNotBlank()) return found
        }
        return ""
    }

    suspend fun fetchKugouUid(token: String, cookie: String): String = withContext(Dispatchers.IO) {
        fun ulog(msg: String) { try { Log.i("WspodKgUid", msg) } catch (_: Exception) { } }
        val tk = token.trim()
        if (tk.isBlank()) { ulog("fetch uid: empty token"); return@withContext "" }
        val fromT = kgUidFromToken(tk)
        if (fromT.isNotBlank()) { ulog("fetch uid from token=$fromT"); return@withContext fromT }
        try {
            val decoded = java.net.URLDecoder.decode(tk, "UTF-8")
            val u = kgUidFromToken(decoded)
            if (u.isNotBlank()) { ulog("fetch uid from decoded token=$u"); return@withContext u }
        } catch (_: Exception) { }
        val cm0 = parseCookieMap(cookie)
        ulog("cookie names=" + cm0.keys.joinToString(","))
        for ((k, v0) in cm0) {
            val lk = k.lowercase()
            if (lk == "uid" || lk == "userid" || lk == "user_id" || lk == "kugouid" || lk == "kugou_id") {
                val v = v0.trim()
                if (v.all { it.isDigit() } && v.length >= 5) { ulog("fetch uid from cookie $k=$v"); return@withContext v }
            }
        }
        for (k in listOf("KuGoo", "KuGoo2", "kugoo")) {
            val raw = cm0[k] ?: continue
            val tries = ArrayList<String>()
            tries.add(raw)
            try { tries.add(java.net.URLDecoder.decode(raw, "UTF-8")) } catch (_: Exception) { }
            for (s in tries) {
                val m = Regex("\\d{6,12}").find(s)
                if (m != null) { ulog("fetch uid from $k raw match=${m.value}"); return@withContext m.value }
                try {
                    val dec = String(android.util.Base64.decode(s, android.util.Base64.DEFAULT))
                    val m2 = Regex("\\d{6,12}").find(dec)
                    if (m2 != null) { ulog("fetch uid from $k base64=${m2.value}"); return@withContext m2.value }
                } catch (_: Exception) { }
            }
        }
        val (mid, dfid) = kugouIds(cookie)
        val uuid = cm0["kg_uuid"].orEmpty().ifBlank { cm0["uuid"].orEmpty() }.ifBlank {
            java.util.UUID.randomUUID().toString().replace("-", "")
        }
        val bases = listOf(
            "https://login-user.kugou.com/v1/userinfo",
            "https://login-user.kugou.com/v1/user_info",
            "https://login-user.kugou.com/login/userinfo",
            "https://login.kugou.com/v1/userinfo",
            "https://u.kugou.com/api/userinfo",
            "https://www.kugou.com/yy/index.php?r=user/info",
            "https://wwwapi.kugou.com/yy/index.php?r=user/info",
            "https://m.kugou.com/api/v1/userinfo"
        )
        for (base in bases) {
            try {
                val params = LinkedHashMap<String, String>()
                params["appid"] = "1014"
                params["plat"] = "4"
                params["platid"] = "4"
                params["clientver"] = "20000"
                params["clienttime"] = (System.currentTimeMillis() / 1000L).toString()
                params["mid"] = mid
                params["dfid"] = dfid
                params["uuid"] = uuid
                params["token"] = tk
                params["userid"] = "0"
                val signed = kgSignedQuery(params)
                val url = if (base.contains("?")) base + "&" + signed else base + "?" + signed
                val body = Http.get(url, kgHeaders(), cookie)
                val uid = extractUidFromJson(JSONObject(body))
                ulog("signed $base -> ${body.take(240)}")
                if (uid.isNotBlank()) { ulog("signed $base uid=$uid"); return@withContext uid }
            } catch (e: Exception) { ulog("signed $base fail ${e.javaClass.simpleName}: ${e.message}") }
            try {
                val plain = "appid=1014&plat=4&platid=4&clientver=20000&mid=$mid&dfid=$dfid&uuid=$uuid&token=${Http.enc(tk)}&userid=0"
                val url = if (base.contains("?")) base + "&" + plain else base + "?" + plain
                val body = Http.get(url, kgHeaders(), cookie)
                val uid = extractUidFromJson(JSONObject(body))
                ulog("plain $base -> ${body.take(240)}")
                if (uid.isNotBlank()) { ulog("plain $base uid=$uid"); return@withContext uid }
            } catch (e: Exception) { ulog("plain $base fail ${e.javaClass.simpleName}: ${e.message}") }
        }
        ulog("fetch uid failed all endpoints")
        ""
    }
    private fun sendNeteaseSms(phone: String): LoginApiResult {
        val payload = JSONObject().apply {
            put("cellphone", phone)
            put("ctcode", "86")
            put("countrycode", "86")
        }
        val (body, _) = postWeapi("/weapi/sms/captcha/sent", payload)
        val o = JSONObject(body)
        val code = o.optInt("code", -1)
        if (code == 200) return LoginApiResult(true, "验证码已发送")
        val msg = o.optString("message").ifBlank { o.optString("msg") }.ifBlank { "发送失败（code=$code）" }
        val need = o.optBoolean("needCaptcha", false) || code == -1 || body.contains("captcha", true) || body.contains("验证码", true)
        return LoginApiResult(false, msg, needsCaptcha = need)
    }

    private fun loginNetease(phone: String, code: String): LoginApiResult {
        val payload = JSONObject().apply {
            put("phone", phone)
            put("countrycode", "86")
            put("captcha", code)
            put("password", "")
            put("rememberLogin", true)
            put("csrf_token", "")
        }
        var lastMsg = "登录失败"
        val paths = listOf("/weapi/w/login/cellphone", "/weapi/login/cellphone")
        for (path in paths) {
            try {
                val (body, setCookies) = postWeapi(path, payload)
                val o = JSONObject(body)
                val map = LinkedHashMap<String, String>()
                collectSetCookies(setCookies, map)
                val bodyCookie = o.optString("cookie")
                if (bodyCookie.isNotBlank()) map.putAll(parseCookieMap(bodyCookie))
                val codeVal = o.optInt("code", -1)
                if (codeVal == 200 || map.containsKey("MUSIC_U")) {
                    val cookie = map.entries.joinToString("; ") { "${it.key}=${it.value}" }
                    return LoginApiResult(true, "登录成功", cookie)
                }
                lastMsg = o.optString("message").ifBlank { o.optString("msg") }.ifBlank { "登录失败（code=$codeVal）" }
                val need = codeVal == -1 || body.contains("captcha", true) || lastMsg.contains("验证", true)
                if (need) return LoginApiResult(false, lastMsg, needsCaptcha = true)
            } catch (e: Exception) {
                lastMsg = e.javaClass.simpleName + ": " + (e.message ?: "")
            }
        }
        return LoginApiResult(false, lastMsg)
    }

    private fun kugouIds(cookie: String): Pair<String, String> {
        val cm = parseCookieMap(cookie)
        val mid = cm["kg_mid"].orEmpty().ifBlank { cm["mid"].orEmpty() }.ifBlank {
            java.util.UUID.randomUUID().toString().replace("-", "")
        }
        val dfid = cm["kg_dfid"].orEmpty().ifBlank { cm["dfid"].orEmpty() }.ifBlank {
            "1" + java.util.UUID.randomUUID().toString().replace("-", "").take(23)
        }
        return mid to dfid
    }

    private fun kgSignedQuery(params: Map<String, String>): String {
        val sorted = params.toSortedMap()
        val raw = sorted.entries.joinToString("&") { "${it.key}=${it.value}" } + KG_SALT
        val sig = md5Hex(raw)
        val q = sorted.entries.joinToString("&") { "${it.key}=${Http.enc(it.value)}" }
        return "$q&signature=$sig"
    }

    private fun kgHeaders(): Map<String, String> = mapOf(
        "Referer" to "https://www.kugou.com/",
        "User-Agent" to LOGIN_UA
    )

    private fun sendKugouSms(phone: String, cookie: String): LoginApiResult {
        val (mid, dfid) = kugouIds(cookie)
        val uuid = java.util.UUID.randomUUID().toString().replace("-", "")
        val params = LinkedHashMap<String, String>()
        params["appid"] = "1014"
        params["plat"] = "4"
        params["mobile"] = phone
        params["clienttime"] = (System.currentTimeMillis() / 1000).toString()
        params["clientver"] = "2000"
        params["mid"] = mid
        params["dfid"] = dfid
        params["uuid"] = uuid
        val url = "https://login-user.kugou.com/v1/sms_send?" + kgSignedQuery(params)
        val body = Http.get(url, kgHeaders(), cookie)
        val o = JSONObject(body)
        val status = o.optInt("status", o.optInt("errcode", -1))
        if (status == 1 || status == 0) return LoginApiResult(true, "验证码已发送")
        val msg = o.optString("error").ifBlank { o.optString("errmsg") }.ifBlank { o.optString("message") }.ifBlank { "发送失败（status=$status）" }
        val need = msg.contains("验证", true) || msg.contains("captcha", true) || body.contains("captcha", true)
        return LoginApiResult(false, msg, needsCaptcha = need)
    }

    private fun loginKugou(phone: String, code: String, cookie: String): LoginApiResult {
        val (mid, dfid) = kugouIds(cookie)
        val uuid = java.util.UUID.randomUUID().toString().replace("-", "")
        val params = LinkedHashMap<String, String>()
        params["appid"] = "1014"
        params["plat"] = "4"
        params["mobile"] = phone
        params["code"] = code
        params["clienttime"] = (System.currentTimeMillis() / 1000).toString()
        params["clientver"] = "2000"
        params["mid"] = mid
        params["dfid"] = dfid
        params["uuid"] = uuid
        val url = "https://login-user.kugou.com/v1/login?" + kgSignedQuery(params)
        val body = Http.get(url, kgHeaders(), cookie)
        val o = JSONObject(body)
        val status = o.optInt("status", o.optInt("errcode", -1))
        val data = o.optJSONObject("data")
        val token = data?.optString("token").orEmpty().ifBlank { data?.optString("t").orEmpty() }.ifBlank { o.optString("token") }
        val uid = data?.optString("userid").orEmpty().ifBlank { data?.optString("uid").orEmpty() }.ifBlank { o.optString("userid") }
        if ((status == 1 || status == 0) && token.isNotBlank() && uid.isNotBlank()) {
            val full = "t=$token; uid=$uid; userid=$uid; kg_mid=$mid; kg_dfid=$dfid; kg_dfid_collect=$dfid"
            return LoginApiResult(true, "登录成功", full)
        }
        val msg = o.optString("error").ifBlank { o.optString("errmsg") }.ifBlank { o.optString("message") }.ifBlank { "登录失败（status=$status）" }
        val need = msg.contains("验证", true) || body.contains("captcha", true)
        return LoginApiResult(false, msg, needsCaptcha = need)
    }
}
