package com.wspod.player

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

const val APP_VERSION = "1.1.1"
const val APP_VERSION_CODE = 148
const val APPLE_FEATURE_ENABLED = false
const val LYRIC_EXTRA_FONT_MIN = 8
const val LYRIC_EXTRA_FONT_MAX = 20
const val LYRIC_EXTRA_FONT_DEFAULT = 11
val MOBILE_DATA_QUALITY_OPTIONS = listOf("standard", "high", "lossless")
val FRAME_RATE_OPTIONS = listOf(0, 30, 45, 60, 90, 120)

enum class ProviderId(val key: String, val label: String, val supportsLyrics: Boolean) {
    NETEASE("netease", "网易云", true),
    QQ("qq", "QQ 音乐", true),
    KUGOU("kugou", "酷狗", true),
    LOCAL("local", "本地", false),
    APPLE("apple", "Apple Music", false)
}

data class ProviderCapabilities(
    val onlineSearch: Boolean = false,
    val localSearch: Boolean = false,
    val albumSearch: Boolean = false,
    val artistSearch: Boolean = false,
    val lyrics: Boolean = false,
    val personalPlaylists: Boolean = false,
    val playlistImport: Boolean = false,
    val favorite: Boolean = false,
    val addToPlaylist: Boolean = false,
    val directPlayback: Boolean = false,
    val sdkPlayback: Boolean = false,
    val externalPlayback: Boolean = false,
    val qualitySwitch: Boolean = false
)

data class Track(
    val key: String,
    val provider: ProviderId,
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationSec: Int,
    val artUrl: String? = null,
    val contentUri: String? = null,
    val redirectOnly: Boolean = false,
    val albumId: String? = null,
    val highHash: String? = null,
    val losslessHash: String? = null,
    val vip: Boolean = false,
    val encodeAlbumAudioId: String? = null,
    val albumAudioId: String? = null
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("key", key); put("provider", provider.name); put("id", id)
        put("title", title); put("artist", artist); put("album", album)
        put("durationSec", durationSec); put("artUrl", artUrl ?: "")
        put("contentUri", contentUri ?: ""); put("redirectOnly", redirectOnly)
        put("albumId", albumId ?: ""); put("highHash", highHash ?: "")
        put("losslessHash", losslessHash ?: "")
        put("encodeAlbumAudioId", encodeAlbumAudioId ?: "")
        put("albumAudioId", albumAudioId ?: "")
        put("vip", vip)
    }
    companion object {
        fun fromJson(o: JSONObject): Track? {
            val p = try { ProviderId.valueOf(o.optString("provider")) } catch (e: Exception) { return null }
            return Track(
                o.optString("key"), p, o.optString("id"), o.optString("title"),
                o.optString("artist"), o.optString("album"), o.optInt("durationSec", 0),
                o.optString("artUrl").ifBlank { null }, o.optString("contentUri").ifBlank { null },
                o.optBoolean("redirectOnly", false), o.optString("albumId").ifBlank { null },
                o.optString("highHash").ifBlank { null }, o.optString("losslessHash").ifBlank { null },
                o.optBoolean("vip", false),
                encodeAlbumAudioId = o.optString("encodeAlbumAudioId").ifBlank { null },
                albumAudioId = o.optString("albumAudioId").ifBlank { null }
            )
        }
    }
}

data class PlaylistInfo(
    val key: String,
    val provider: ProviderId,
    val id: String,
    val title: String,
    val subtitle: String = "",
    val artUrl: String? = null
)

data class AlbumInfo(
    val provider: ProviderId,
    val id: String,
    val title: String,
    val artist: String,
    val artUrl: String? = null
)

data class ArtistInfo(
    val provider: ProviderId,
    val id: String,
    val name: String,
    val artUrl: String? = null
)

data class QualityOption(val key: String, val label: String, val desc: String)

fun qualityOptionsFor(provider: ProviderId?): List<QualityOption> = when (provider) {
    ProviderId.NETEASE -> listOf(
        QualityOption("standard", "标准", "128k MP3"),
        QualityOption("high", "高品", "320k MP3"),
        QualityOption("lossless", "无损", "FLAC"),
        QualityOption("hires", "Hi-Res", "高解析度")
    )
    ProviderId.QQ -> listOf(
        QualityOption("standard", "标准", "M500 128k"),
        QualityOption("high", "高品", "M800 320k"),
        QualityOption("lossless", "无损", "F000 FLAC"),
        QualityOption("hires", "Hi-Res", "Q000")
    )
    ProviderId.KUGOU -> listOf(
        QualityOption("standard", "标准", "128k"),
        QualityOption("high", "高品", "320k"),
        QualityOption("lossless", "无损", "FLAC")
    )
    else -> emptyList()
}

fun qualityLabel(key: String): String = when (key) {
    "standard" -> "标准"
    "high" -> "高品"
    "lossless" -> "无损"
    "hires" -> "Hi-Res"
    else -> key
}

fun lyricModeLabel(mode: String): String = when (mode) {
    "none" -> "无歌词"
    "line" -> "逐行"
    "word" -> "逐字"
    else -> "逐字"
}

fun frameRateLabel(cap: Int): String = if (cap <= 0) "跟随系统" else "$cap fps"

fun String?.asHttps(): String? {
    val s = this?.trim().orEmpty()
    if (s.isEmpty()) return null
    return when {
        s.startsWith("//") -> "https:$s"
        s.startsWith("http://") -> "https://" + s.removePrefix("http://")
        else -> s
    }
}

data class LyricWord(val startMs: Long, val endMs: Long, val text: String)
data class LyricLine(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val words: List<LyricWord>,
    val translation: String = "",
    val romanization: String = "",
    /** true 仅表示这一行来自真实的逐字/逐词时间戳（YRC/QRC/KRC）；LRC 合成整行词不算。 */
    val wordTimed: Boolean = false
)

fun formatTime(totalMs: Long): String {
    val sec = totalMs.coerceAtLeast(0L) / 1000L
    return "${sec / 60L}:${(sec % 60L).toString().padStart(2, '0')}"
}
fun formatTimeSec(totalSec: Int): String = formatTime(totalSec * 1000L)

fun encodeTracks(list: List<Track>): String {
    val arr = JSONArray(); list.forEach { arr.put(it.toJson()) }; return arr.toString()
}
fun decodeTracks(json: String): List<Track> = try {
    val arr = JSONArray(json); val out = ArrayList<Track>()
    for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { o -> Track.fromJson(o)?.let { out.add(it) } }
    out
} catch (e: Exception) { emptyList() }

fun encodeStringSet(set: Set<String>): String {
    val arr = JSONArray(); set.forEach { arr.put(it) }; return arr.toString()
}
fun decodeStringSet(json: String): Set<String> = try {
    val arr = JSONArray(json); val out = HashSet<String>()
    for (i in 0 until arr.length()) { val s = arr.optString(i); if (s.isNotBlank()) out.add(s) }
    out
} catch (e: Exception) { emptySet() }

class SettingsStore(context: Context) {
    private val p: SharedPreferences = context.getSharedPreferences("ipod_prefs", Context.MODE_PRIVATE)
    fun enabled(id: String) = p.getBoolean("enable_$id", true)
    fun setEnabled(id: String, v: Boolean) { p.edit().putBoolean("enable_$id", v).apply() }
    fun cookie(id: String) = p.getString("cookie_$id", "") ?: ""
    fun setCookie(id: String, v: String) { p.edit().putString("cookie_$id", v).apply() }

    var searchSource: String
        get() = p.getString("search_source", "all") ?: "all"
        set(v) { p.edit().putString("search_source", v).apply() }

    var lyricMode: String
        get() {
            val saved = p.getString("lyric_mode", null)
            if (saved != null) return saved
            return if (p.getBoolean("show_lyrics", true)) "word" else "none"
        }
        set(v) {
            p.edit().putString("lyric_mode", v).putBoolean("show_lyrics", v != "none").apply()
        }

    var lyricFontSize: Int
        get() = p.getInt("lyric_font_size", 22).coerceIn(14, 40)
        set(v) { p.edit().putInt("lyric_font_size", v.coerceIn(14, 40)).apply() }

    var lyricTranslation: Boolean
        get() = p.getBoolean("show_lyric_translation", false)
        set(v) { p.edit().putBoolean("show_lyric_translation", v).apply() }

    var lyricRomanization: Boolean
        get() = p.getBoolean("show_lyric_romanization", false)
        set(v) { p.edit().putBoolean("show_lyric_romanization", v).apply() }

    var lyricExtraFontSize: Int
        get() = p.getInt("lyric_extra_font_size", LYRIC_EXTRA_FONT_DEFAULT)
            .coerceIn(LYRIC_EXTRA_FONT_MIN, LYRIC_EXTRA_FONT_MAX)
        set(v) { p.edit().putInt("lyric_extra_font_size", v.coerceIn(LYRIC_EXTRA_FONT_MIN, LYRIC_EXTRA_FONT_MAX)).apply() }

    var audioQuality: String
        get() = p.getString("audio_quality", "standard") ?: "standard"
        set(v) { p.edit().putString("audio_quality", v).apply() }

    var mobileDataAutoQuality: Boolean
        get() = p.getBoolean("mobile_auto_quality", true)
        set(v) { p.edit().putBoolean("mobile_auto_quality", v).apply() }

    var mobileDataQuality: String
        get() = p.getString("mobile_quality", "standard")?.takeIf { it in MOBILE_DATA_QUALITY_OPTIONS } ?: "standard"
        set(v) {
            if (v in MOBILE_DATA_QUALITY_OPTIONS) p.edit().putString("mobile_quality", v).apply()
        }

    var lowPerformance: Boolean
        get() = p.getBoolean("low_performance", false)
        set(v) { p.edit().putBoolean("low_performance", v).apply() }

    var frameRateCap: Int
        get() = p.getInt("frame_rate_cap", 0).takeIf { it in FRAME_RATE_OPTIONS } ?: 0
        set(v) { p.edit().putInt("frame_rate_cap", v.takeIf { it in FRAME_RATE_OPTIONS } ?: 0).apply() }

    var lyricsBlurBackground: Boolean
        get() = p.getBoolean("lyrics_blur_bg", true)
        set(v) { p.edit().putBoolean("lyrics_blur_bg", v).apply() }

    var themeMode: String
        get() = p.getString("theme", ThemeMode.SYSTEM.name) ?: ThemeMode.SYSTEM.name
        set(v) { p.edit().putString("theme", v).apply() }
    var statusBar: Boolean
        get() = p.getBoolean("status_bar", false)
        set(v) { p.edit().putBoolean("status_bar", v).apply() }

    var showNowPlayingStrip: Boolean
        get() = p.getBoolean("show_player_strip", true)
        set(v) { p.edit().putBoolean("show_player_strip", v).apply() }
    var haptics: Boolean
        get() = p.getBoolean("haptics", true)
        set(v) { p.edit().putBoolean("haptics", v).apply() }
    var touch: Boolean
        get() = p.getBoolean("touch", true)
        set(v) { p.edit().putBoolean("touch", v).apply() }
    var shuffle: Boolean
        get() = p.getBoolean("shuffle", false)
        set(v) { p.edit().putBoolean("shuffle", v).apply() }
    var repeatMode: String
        get() = p.getString("repeat", RepeatMode.OFF.name) ?: RepeatMode.OFF.name
        set(v) { p.edit().putString("repeat", v).apply() }
    var volume: Int
        get() = p.getInt("volume", 70).coerceIn(0, 100)
        set(v) { p.edit().putInt("volume", v.coerceIn(0, 100)).apply() }
    var recentJson: String
        get() = p.getString("recent", "[]") ?: "[]"
        set(v) { p.edit().putString("recent", v).apply() }

    var favoriteKeysJson: String
        get() = p.getString("favorite_keys", "[]") ?: "[]"
        set(v) { p.edit().putString("favorite_keys", v).apply() }

    var homeTitle: String
        get() = p.getString("home_title", "W's pod") ?: "W's pod"
        set(v) { p.edit().putString("home_title", v).apply() }

    var showWheelLabels: Boolean
        get() = p.getBoolean("show_wheel_labels", true)
        set(v) { p.edit().putBoolean("show_wheel_labels", v).apply() }

    var guideNeverShow: Boolean
        get() = p.getBoolean("guide_never_show", false)
        set(v) { p.edit().putBoolean("guide_never_show", v).apply() }
    var coverReflection: Boolean
        get() = p.getBoolean("cover_reflection", true)
        set(v) { p.edit().putBoolean("cover_reflection", v).apply() }
    var coverLayout: String
        get() = p.getString("cover_layout", "horizontal") ?: "horizontal"
        set(v) { p.edit().putString("cover_layout", v).apply() }
    var kgToken: String
        get() = p.getString("kg_token", "") ?: ""
        set(v) { p.edit().putString("kg_token", v).apply() }
    var kgUid: String
        get() = p.getString("kg_uid", "") ?: ""
        set(v) { p.edit().putString("kg_uid", v).apply() }
    var kgVipToken: String
        get() = p.getString("kg_vip_token", "") ?: ""
        set(v) { p.edit().putString("kg_vip_token", v).apply() }
    var kgVipType: String
        get() = p.getString("kg_vip_type", "") ?: ""
        set(v) { p.edit().putString("kg_vip_type", v).apply() }
    var kgT1: String
        get() = p.getString("kg_t1", "") ?: ""
        set(v) { p.edit().putString("kg_t1", v).apply() }
    var kgVipRefreshAt: Long
        get() = p.getLong("kg_vip_refresh_at", 0L)
        set(v) { p.edit().putLong("kg_vip_refresh_at", v).apply() }
    var kgVipAttemptAt: Long
        get() = p.getLong("kg_vip_attempt_at", 0L)
        set(v) { p.edit().putLong("kg_vip_attempt_at", v).apply() }
    var kgMid: String
        get() = p.getString("kg_mid", "") ?: ""
        set(v) { p.edit().putString("kg_mid", v).apply() }
    var kgDfid: String
        get() = p.getString("kg_dfid", "") ?: ""
        set(v) { p.edit().putString("kg_dfid", v).apply() }
    var kgUuid: String
        get() = p.getString("kg_uuid", "") ?: ""
        set(v) { p.edit().putString("kg_uuid", v).apply() }
    var kgPlaylistJson: String
        get() = p.getString("kg_playlist_json", "") ?: ""
        set(v) { p.edit().putString("kg_playlist_json", v).apply() }
    var kgDevGuid: String
        get() = p.getString("kg_dev_guid", "") ?: ""
        set(v) { p.edit().putString("kg_dev_guid", v).apply() }

    var kgDevMid: String
        get() = p.getString("kg_dev_mid", "") ?: ""
        set(v) { p.edit().putString("kg_dev_mid", v).apply() }

    var kgDevDfid: String
        get() = p.getString("kg_dev_dfid", "") ?: ""
        set(v) { p.edit().putString("kg_dev_dfid", v).apply() }
    var kgDevDev: String
        get() = p.getString("kg_dev_dev", "") ?: ""
        set(v) { p.edit().putString("kg_dev_dev", v).apply() }

    var kgDevMac: String
        get() = p.getString("kg_dev_mac", "") ?: ""
        set(v) { p.edit().putString("kg_dev_mac", v).apply() }
}
