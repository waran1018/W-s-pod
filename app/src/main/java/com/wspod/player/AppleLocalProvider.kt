package com.wspod.player

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

class AppleLocalProvider(private val context: Context) : MusicProvider {
    override val id = ProviderId.APPLE
    override val capabilities = ProviderCapabilities(
        onlineSearch = true,
        albumSearch = true,
        artistSearch = true,
        directPlayback = true,
        externalPlayback = true
    )

    private val prefs = context.getSharedPreferences("ipod_prefs", Context.MODE_PRIVATE)
    @Volatile private var filterLive: Boolean = prefs.getBoolean("apple_filter_live", true)

    @Volatile private var cache: List<Track> = emptyList()
    @Volatile private var loaded = false

    private val itunesHeaders = mapOf(
        "Accept" to "application/json",
        "Referer" to "https://music.apple.com/"
    )

    private val livePattern = Regex("(?i)(^|[^a-z])live([^a-z]|$)|现场|演唱会|unplugged|karaoke|伴奏|instrumental|翻唱")

    fun setFilterLive(enabled: Boolean) {
        filterLive = enabled
        prefs.edit().putBoolean("apple_filter_live", enabled).apply()
    }

    fun isFilterLive(): Boolean = filterLive

    private fun isLiveText(text: String): Boolean = livePattern.containsMatchIn(text)

    private fun filterLiveTracks(list: List<Track>): List<Track> =
        if (!filterLive) list else list.filter { !isLiveText(it.title) && !isLiveText(it.album) }

    private fun filterLiveAlbums(list: List<AlbumInfo>): List<AlbumInfo> =
        if (!filterLive) list else list.filter { !isLiveText(it.title) }

    fun isAppInstalled(): Boolean = try {
        context.packageManager.getPackageInfo("com.apple.android.music", 0); true
    } catch (e: Exception) { false }

    private fun hasAudioPermission(): Boolean {
        val p = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
        return context.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    }

    suspend fun loadLocal(force: Boolean = false): List<Track> = withContext(Dispatchers.IO) {
        if (!hasAudioPermission()) { cache = emptyList(); loaded = false; return@withContext emptyList() }
        if (!force && loaded) return@withContext cache
        val result = ArrayList<Track>()
        if (Build.VERSION.SDK_INT < 29) { cache = result; loaded = true; return@withContext result }
        try {
            val projection = arrayOf(
                MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION,
                MediaStore.MediaColumns.DISPLAY_NAME, "owner_package_name"
            )
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, projection,
                "owner_package_name = ?", arrayOf("com.apple.android.music"), null
            )?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                var count = 0
                while (c.moveToNext() && count < 500) {
                    val mid = c.getLong(idCol)
                    val albumId = c.getLong(albumIdCol)
                    val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, mid)
                    val title = c.getString(titleCol)?.takeIf { it.isNotBlank() }
                        ?: c.getString(nameCol)?.substringBeforeLast('.') ?: "未知歌曲"
                    val artist = c.getString(artistCol)?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "未知艺术家"
                    val album = c.getString(albumCol)?.takeIf { it.isNotBlank() } ?: "未知专辑"
                    val art = if (albumId > 0L) "content://media/external/audio/albumart/$albumId" else null
                    result.add(Track("apple-local:$uri", ProviderId.APPLE, uri.toString(), title, artist, album,
                        (c.getLong(durCol) / 1000L).toInt(), artUrl = art,
                        contentUri = uri.toString(), albumId = albumId.toString()))
                    count++
                }
            }
        } catch (e: Exception) { Log.w("AppleLocalProvider", "read local Apple Music failed", e) }
        cache = result; loaded = true; result
    }

    private fun artworkUrl(raw: String?): String? {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return null
        return s.replace("100x100bb", "600x600bb").replace("60x60bb", "600x600bb").asHttps()
    }

    private suspend fun itunesQuery(endpoint: String, params: String): JSONObject? = withContext(Dispatchers.IO) {
        for (country in listOf("CN", "US")) {
            val url = "https://itunes.apple.com/$endpoint?$params&country=$country"
            try {
                val root = JSONObject(Http.get(url, itunesHeaders))
                val arr = root.optJSONArray("results")
                if (arr != null && arr.length() > 0) return@withContext root
            } catch (e: Exception) { Log.w("AppleItunes", "query fail $country", e) }
        }
        null
    }

    private fun parseItunesTrack(o: JSONObject): Track? {
        val trackId = o.optLong("trackId", 0L); if (trackId <= 0L) return null
        val title = o.optString("trackName").ifBlank { o.optString("trackCensoredName") }; if (title.isBlank()) return null
        val artist = o.optString("artistName").ifBlank { "未知艺术家" }
        val album = o.optString("collectionName")
        val durSec = (o.optLong("trackTimeMillis", 0L) / 1000L).toInt()
        val preview = o.optString("previewUrl").trim().takeIf { it.isNotBlank() }?.asHttps()
        val art = artworkUrl(o.optString("artworkUrl100").ifBlank { o.optString("artworkUrl60") })
        val collectionId = o.optLong("collectionId", 0L).takeIf { it > 0L }?.toString()
        return Track(
            key = "apple-itunes:$trackId",
            provider = ProviderId.APPLE,
            id = trackId.toString(),
            title = title,
            artist = artist,
            album = album,
            durationSec = durSec,
            artUrl = art,
            contentUri = preview,
            redirectOnly = preview == null,
            albumId = collectionId
        )
    }

    private fun parseItunesAlbum(o: JSONObject): AlbumInfo? {
        val id = o.optLong("collectionId", 0L); if (id <= 0L) return null
        val name = o.optString("collectionName"); if (name.isBlank()) return null
        val artist = o.optString("artistName").ifBlank { "未知艺术家" }
        val art = artworkUrl(o.optString("artworkUrl100").ifBlank { o.optString("artworkUrl60") })
        return AlbumInfo(ProviderId.APPLE, id.toString(), name, artist, art)
    }

    private fun parseItunesArtist(o: JSONObject): ArtistInfo? {
        val id = o.optLong("artistId", 0L); if (id <= 0L) return null
        val name = o.optString("artistName"); if (name.isBlank()) return null
        return ArtistInfo(ProviderId.APPLE, id.toString(), name, null)
    }

    private suspend fun searchItunesSongs(query: String): List<Track> {
        val out = ArrayList<Track>()
        for (country in listOf("CN", "US")) {
            val url = "https://itunes.apple.com/search?term=${Http.enc(query)}&media=music&entity=song&limit=30&country=$country"
            val root = try { JSONObject(Http.get(url, itunesHeaders)) } catch (e: Exception) { null } ?: continue
            val arr = root.optJSONArray("results") ?: continue
            val part = ArrayList<Track>()
            for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { parseItunesTrack(it)?.let { t -> part.add(t) } }
            val filtered = filterLiveTracks(part)
            if (filtered.isNotEmpty()) { out.addAll(filtered); break }
        }
        return out.distinctBy { it.key }.take(30)
    }

    private suspend fun searchItunesAlbums(query: String): List<AlbumInfo> {
        val out = ArrayList<AlbumInfo>()
        for (country in listOf("CN", "US")) {
            val url = "https://itunes.apple.com/search?term=${Http.enc(query)}&media=music&entity=album&limit=15&country=$country"
            val root = try { JSONObject(Http.get(url, itunesHeaders)) } catch (e: Exception) { null } ?: continue
            val arr = root.optJSONArray("results") ?: continue
            val part = ArrayList<AlbumInfo>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (o.optString("wrapperType") == "collection") parseItunesAlbum(o)?.let { part.add(it) }
            }
            val filtered = filterLiveAlbums(part)
            if (filtered.isNotEmpty()) { out.addAll(filtered); break }
        }
        return out.distinctBy { it.id }.take(10)
    }

    private suspend fun searchItunesArtists(query: String): List<ArtistInfo> {
        val root = itunesQuery("search", "term=${Http.enc(query)}&media=music&entity=musicArtist&limit=10") ?: return emptyList()
        val arr = root.optJSONArray("results") ?: return emptyList()
        val out = ArrayList<ArtistInfo>()
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { parseItunesArtist(it)?.let { a -> out.add(a) } }
        return out.distinctBy { it.id }.take(10)
    }

    private fun redirectStub(q: String) = Track(
        "apple:search:$q", ProviderId.APPLE, q, "在 Apple Music 中搜索「$q」", "跳转至官方 App", "", 0, redirectOnly = true
    )

    override suspend fun search(query: String, cookie: String): List<Track> {
        val q = query.trim(); if (q.isEmpty()) return emptyList()
        val lower = q.lowercase()
        val local = try {
            filterLiveTracks(loadLocal().filter {
                it.title.lowercase().contains(lower) || it.artist.lowercase().contains(lower) || it.album.lowercase().contains(lower)
            }).take(12)
        } catch (e: Exception) { emptyList() }
        val itunes = try { searchItunesSongs(q) } catch (e: Exception) { emptyList() }
        return (local + itunes).distinctBy { it.key } + redirectStub(q)
    }

    override suspend fun searchAlbums(query: String, cookie: String): List<AlbumInfo> =
        try { searchItunesAlbums(query) } catch (e: Exception) { emptyList() }

    override suspend fun searchArtists(query: String, cookie: String): List<ArtistInfo> =
        try { searchItunesArtists(query) } catch (e: Exception) { emptyList() }

    override suspend fun albumTracks(albumId: String, albumTitle: String, albumArtist: String, cookie: String): List<Track> =
        withContext(Dispatchers.IO) {
            val root = try {
                itunesQuery("lookup", "id=$albumId&entity=song&limit=200")
            } catch (e: Exception) { null }
            val arr = root?.optJSONArray("results")
            val out = ArrayList<Track>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    if (o.optString("wrapperType") == "track") parseItunesTrack(o)?.let { out.add(it) }
                }
            }
            if (out.isNotEmpty()) out
            else try { searchItunesSongs((albumTitle + " " + albumArtist).trim()) } catch (e: Exception) { emptyList() }
        }

    override suspend fun artistTracks(artistName: String, cookie: String): List<Track> =
        withContext(Dispatchers.IO) {
            val out = ArrayList<Track>()
            for (country in listOf("CN", "US")) {
                val url = "https://itunes.apple.com/search?term=${Http.enc(artistName)}&media=music&entity=song&attribute=artistTerm&limit=25&country=$country"
                val root = try { JSONObject(Http.get(url, itunesHeaders)) } catch (e: Exception) { null } ?: continue
                val arr = root.optJSONArray("results") ?: continue
                val part = ArrayList<Track>()
                for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { parseItunesTrack(it)?.let { t -> part.add(t) } }
                val filtered = filterLiveTracks(part)
                if (filtered.isNotEmpty()) { out.addAll(filtered); break }
            }
            if (out.isNotEmpty()) out.distinctBy { it.key }
            else try { searchItunesSongs(artistName) } catch (e: Exception) { emptyList() }
        }

    override suspend fun resolveUrl(track: Track, cookie: String, quality: String): String? = track.contentUri
    override suspend fun lyrics(track: Track, cookie: String): List<LyricLine> = emptyList()

    override suspend fun playlists(cookie: String): List<PlaylistInfo> {
        val list = loadLocal()
        return listOf(PlaylistInfo("apple-local", ProviderId.APPLE, "apple-local", "Apple Music 本机资料库", "共 ${list.size} 首", null))
    }

    override suspend fun playlistTracks(playlistId: String, cookie: String): List<Track> {
        if (playlistId != "apple-local") return emptyList()
        return loadLocal(true)
    }
}