package com.wspod.player

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import java.util.concurrent.Executor

enum class ThemeMode { SYSTEM, WHITE, BLACK, MINI_SILVER, MINI_PINK, MINI_BLUE, MINI_GREEN, MINI_GOLD, NANO_PURPLE, NANO_RED, CLASSIC_CLEAR }
enum class RepeatMode { OFF, ONE, ALL }
enum class WheelSector { MENU, PREV, NEXT, PLAY }

sealed interface IpodScreen {
    val sel: Int
    data class Main(override val sel: Int = 0) : IpodScreen
    data class Search(val query: String = "", override val sel: Int = 0) : IpodScreen
    data class Recent(override val sel: Int = 0) : IpodScreen
    data class Local(override val sel: Int = 0) : IpodScreen
    data class Playlists(override val sel: Int = 0) : IpodScreen
    data class PlaylistList(val providerKey: String, override val sel: Int = 0) : IpodScreen
    data class PlaylistDetail(val providerKey: String, val playlistId: String, val title: String, override val sel: Int = 0) : IpodScreen
    data class Album(val providerKey: String, val albumId: String, val title: String, val artist: String, override val sel: Int = 0) : IpodScreen
    data class Artist(val providerKey: String, val artistName: String, override val sel: Int = 0) : IpodScreen
    data class Settings(override val sel: Int = 0) : IpodScreen
    data class Login(override val sel: Int = 0) : IpodScreen
    data class Playback(override val sel: Int = 0) : IpodScreen
    data class ThemeColors(override val sel: Int = 0) : IpodScreen
    data class Provider(val providerKey: String, override val sel: Int = 0) : IpodScreen
    data class Appearance(override val sel: Int = 0) : IpodScreen
    data class Repeat(override val sel: Int = 0) : IpodScreen
    data class LyricSize(override val sel: Int = 0) : IpodScreen
    data class LyricMode(override val sel: Int = 0) : IpodScreen
    data class Lyrics(override val sel: Int = 0) : IpodScreen
    data class LyricTranslation(override val sel: Int = 0) : IpodScreen
    data class LyricTranslationSize(override val sel: Int = 0) : IpodScreen
    data class MobileData(override val sel: Int = 0) : IpodScreen
    data class MobileDataQuality(override val sel: Int = 0) : IpodScreen
    data class Performance(override val sel: Int = 0) : IpodScreen
    data class FrameRate(override val sel: Int = 0) : IpodScreen
    data class Quality(override val sel: Int = 0) : IpodScreen
    data class PlaylistPicker(override val sel: Int = 0) : IpodScreen
    data class PhoneLogin(val providerKey: String, override val sel: Int = 0) : IpodScreen
    data class EmbeddedLogin(val providerKey: String, override val sel: Int = 0) : IpodScreen
    data class About(override val sel: Int = 0) : IpodScreen
    data class NowPlaying(override val sel: Int = 0) : IpodScreen
    data class ImportManager(override val sel: Int = 0) : IpodScreen
    data class HomeTitleEdit(override val sel: Int = 0) : IpodScreen
    data class Guide(override val sel: Int = 0) : IpodScreen
    data class LoginGuide(override val sel: Int = 0) : IpodScreen
    data class ImageManager(val kind: String, override val sel: Int = 0) : IpodScreen
}

data class MenuItem(
    val title: String,
    val subtitle: String? = null,
    val value: String? = null,
    val chevron: Boolean = false,
    val check: Boolean = false,
    val trackId: String? = null,
    val action: String? = null,
    val imageUrl: String? = null,
    val vip: Boolean = false
)

data class AppState(
    val stack: List<IpodScreen> = listOf(IpodScreen.Main()),
    val items: List<MenuItem> = emptyList(),
    val toast: String? = null,
    val toastSeq: Long = 0L,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val statusBar: Boolean = false, val showNowPlayingStrip: Boolean = true,
    val haptics: Boolean = true,
    val touch: Boolean = true,
    val lyricMode: String = "word",
    val lyricFontSize: Int = 22,
    val lyricTranslation: Boolean = false,
    val lyricRomanization: Boolean = false,
    val lyricExtraFontSize: Int = LYRIC_EXTRA_FONT_DEFAULT,
    val lyricsBlurBackground: Boolean = true,
    val coverReflection: Boolean = true,
    val coverLayout: String = "horizontal",
    val audioQuality: String = "standard",
    val mobileDataAutoQuality: Boolean = true,
    val mobileDataQuality: String = "standard",
    val lowPerformance: Boolean = false,
    val frameRateCap: Int = 0,
    val onMobileData: Boolean = false,
    val appInForeground: Boolean = true,
    val searchSource: String = "all",
    val providerEnabled: Map<String, Boolean> = emptyMap(),
    val cookieDrafts: Map<String, String> = emptyMap(),
    val favoriteKeys: Set<String> = emptySet(),
    val searchResults: List<Track> = emptyList(),
    val searchAlbums: List<AlbumInfo> = emptyList(),
    val searchArtists: List<ArtistInfo> = emptyList(),
    val searchLoading: Boolean = false,
    val searchStatuses: Map<String, String> = emptyMap(),
    val localTracks: List<Track> = emptyList(),
    val localLoading: Boolean = false,
    val audioPermissionGranted: Boolean = false,
    val appleInstalled: Boolean = false,
    val appleLocalCount: Int = 0,
    val appleLocalLoading: Boolean = false,
    val appleLocalTracks: List<Track> = emptyList(),
    val playlists: List<PlaylistInfo> = emptyList(),
    val playlistsLoading: Boolean = false,
    val playlistTracks: List<Track> = emptyList(),
    val playlistTracksLoading: Boolean = false,
    val collectionTracks: List<Track> = emptyList(),
    val collectionLoading: Boolean = false,
    val pickerVisible: Boolean = false,
    val pickerTrackKey: String? = null,
    val pickerPlaylists: List<PlaylistInfo> = emptyList(),
    val pickerLoading: Boolean = false,
    val webLoginProviderKey: String? = null,
    val loginPhone: String = "",
    val loginCode: String = "",
    val loginCountdown: Int = 0,
    val loginSending: Boolean = false,
    val loginSubmitting: Boolean = false,
    val loginError: String? = null,
    val navDirection: Int = 1,
    val requestAudioPermissionSeq: Long = 0L,
    val importedPlaylistCount: Int = 0,
    val importedPlaylists: List<ImportedPlaylist> = emptyList(),
    val homeTitle: String = "W's pod"
,
    val showWheelLabels: Boolean = true,
    val guideVisible: Boolean = false,
    val guideNeverShow: Boolean = false,
    val customImageVersion: Long = 0L,
    val customImageCounts: Map<String, Int> = emptyMap(),
    val stickerEditMode: Boolean = false
)

data class PlaybackState(
    val current: Track? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val durationMs: Long = 0L,
    val volume: Int = 70,
    val queue: List<Track> = emptyList(),
    val queueIndex: Int = 0,
    val shuffle: Boolean = false,
    val repeat: RepeatMode = RepeatMode.OFF,
    val lyrics: List<LyricLine> = emptyList(),
    val lyricsLoading: Boolean = false,
    val lyricsVisible: Boolean = false,
    val activeLyricIndex: Int = -1,
    val lyricPendingIndex: Int = -1,
    val lyricScrollSeq: Long = 0L,
    val lyricScrollDelta: Float = 0f,
    val osd: String? = null,
    val osdSeq: Long = 0L
)

class IpodViewModel(application: Application) : AndroidViewModel(application) {
    private val store = SettingsStore(application)
    private val localProvider = LocalProvider(application)
    private val appleProvider = AppleLocalProvider(application)
    private val knownTracks = LinkedHashMap<String, Track>()
    private val knownAlbums = LinkedHashMap<String, AlbumInfo>()
    private val knownArtists = LinkedHashMap<String, ArtistInfo>()
    private val recentTracks = ArrayList<Track>()

    private val _appState = MutableStateFlow(AppState())
    val appState: StateFlow<AppState> = _appState.asStateFlow()
    private val _playback = MutableStateFlow(PlaybackState())
    val playback: StateFlow<PlaybackState> = _playback.asStateFlow()
    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private var controller: MediaController? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var searchJob: Job? = null
    private var lyricsJob: Job? = null
    private var positionJob: Job? = null
    private var playlistsJob: Job? = null
    private var playlistTracksJob: Job? = null
    private var searchGeneration = 0L
    private var lyricBrowseJob: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var appInForeground = true
    private val lyricsMemoryCache = android.util.LruCache<String, List<LyricLine>>(20)

    init {
        MusicProviderRegistry.register(NeteaseProvider)
        MusicProviderRegistry.register(QQProvider)
        MusicProviderRegistry.register(KugouProvider)
        MusicProviderRegistry.register(localProvider)
        MusicProviderRegistry.register(appleProvider)
        loadPersisted()
        startNetworkMonitor()
        refreshImportedCount()
        _appState.update { app -> app.copy(items = buildItems(app.stack.lastOrNull() ?: IpodScreen.Main(), app)) }
        if (localProvider.hasPermission()) {
            _appState.update { it.copy(audioPermissionGranted = true) }
            loadLocal()
        }
        if (APPLE_FEATURE_ENABLED && appleProvider.isAppInstalled() && localProvider.hasPermission()) loadAppleLocal(false)
        viewModelScope.launch { delay(350L); connectController() }
    }

    private fun connectivityManager(): ConnectivityManager? =
        getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    /** 移动数据或按流量计费的网络。Wi-Fi / 以太网（非计费）返回 false。 */
    private fun isOnMobileData(): Boolean {
        val cm = connectivityManager() ?: return false
        return try {
            val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return false) ?: return false
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        } catch (_: Exception) { false }
    }

    private fun refreshNetworkState() {
        val mobile = isOnMobileData()
        if (_appState.value.onMobileData != mobile) {
            _appState.update { it.copy(onMobileData = mobile) }
        }
    }

    private fun startNetworkMonitor() {
        refreshNetworkState()
        val cm = connectivityManager() ?: return
        if (networkCallback != null) return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { refreshNetworkState() }
            override fun onLost(network: Network) { refreshNetworkState() }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { refreshNetworkState() }
        }
        try {
            cm.registerDefaultNetworkCallback(cb)
            networkCallback = cb
        } catch (_: Exception) { }
    }

    private fun stopNetworkMonitor() {
        val cb = networkCallback ?: return
        networkCallback = null
        try { connectivityManager()?.unregisterNetworkCallback(cb) } catch (_: Exception) { }
    }

    /** Activity 前台/后台切换。后台省电只暂停界面轮询与重效果，播放服务继续。 */
    fun setAppInForeground(foreground: Boolean) {
        val changed = appInForeground != foreground
        appInForeground = foreground
        if (changed) _appState.update { it.copy(appInForeground = foreground) }
        if (!foreground) {
            stopPositionUpdates()
            return
        }
        val c = controller
        if (c != null && c.isPlaying) {
            val pos = c.currentPosition.coerceAtLeast(0L)
            _positionMs.value = pos
            updateActiveLyric(pos)
            startPositionUpdates()
        }
        val pb = _playback.value
        val cur = pb.current
        if (pb.lyricsVisible && pb.lyrics.isEmpty() && !pb.lyricsLoading && cur != null && canShowLyricsFor(cur)) {
            loadLyrics(cur)
        }
    }

    private fun albumKey(a: AlbumInfo) = "${a.provider.key}:${a.id}"
    private fun artistKey(a: ArtistInfo) = "${a.provider.key}:${a.id}"

    private fun loadPersisted() {
        val theme = enumOrDefault(store.themeMode, ThemeMode.SYSTEM)
        val repeat = enumOrDefault(store.repeatMode, RepeatMode.OFF)
        val enabled = HashMap<String, Boolean>()
        val cookies = HashMap<String, String>()
        ProviderId.values().forEach { pid ->
            enabled[pid.key] = store.enabled(pid.key)
            cookies[pid.key] = store.cookie(pid.key)
        }
        decodeTracks(store.recentJson).take(30).forEach { t ->
            if (recentTracks.none { it.key == t.key }) { recentTracks.add(t); knownTracks[t.key] = t }
        }
        val first = recentTracks.firstOrNull()
        _playback.value = PlaybackState(
            current = first,
            durationMs = (first?.durationSec ?: 0) * 1000L,
            volume = store.volume,
            queue = recentTracks.toList(),
            queueIndex = if (first == null) 0 else recentTracks.indexOf(first).coerceAtLeast(0),
            shuffle = store.shuffle,
            repeat = repeat
        )
        _appState.value = AppState(
            themeMode = theme,
            statusBar = store.statusBar, showNowPlayingStrip = store.showNowPlayingStrip,
            haptics = store.haptics,
            touch = store.touch,
            lyricMode = store.lyricMode,
            lyricFontSize = store.lyricFontSize,
            lyricTranslation = store.lyricTranslation,
            lyricRomanization = store.lyricRomanization,
            lyricExtraFontSize = store.lyricExtraFontSize,
            lyricsBlurBackground = store.lyricsBlurBackground,
            audioQuality = store.audioQuality,
            mobileDataAutoQuality = store.mobileDataAutoQuality,
            mobileDataQuality = store.mobileDataQuality,
            lowPerformance = store.lowPerformance,
            frameRateCap = store.frameRateCap,
            coverReflection = store.coverReflection,
            coverLayout = store.coverLayout,
            searchSource = if (!APPLE_FEATURE_ENABLED && store.searchSource == ProviderId.APPLE.key) "all" else store.searchSource,
            providerEnabled = enabled,
            cookieDrafts = cookies,
            favoriteKeys = decodeStringSet(store.favoriteKeysJson),
            importedPlaylists = ImportedPlaylistStore.load(getApplication()),
            homeTitle = store.homeTitle.ifBlank { "W's pod" },
            guideVisible = !store.guideNeverShow,
            guideNeverShow = store.guideNeverShow,
            customImageVersion = 1L,
            customImageCounts = CustomImageStore.counts(getApplication()),
            showWheelLabels = store.showWheelLabels,
            audioPermissionGranted = localProvider.hasPermission(),
            appleInstalled = appleProvider.isAppInstalled()
        )
    }

    private fun connectController() {
        if (controller != null || controllerFuture != null) return
        val app = getApplication<Application>()
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        controllerFuture = future
        val executor = Executor { command -> Handler(Looper.getMainLooper()).post(command) }
        future.addListener({
            try {
                val c = future.get()
                controller = c
                c.addListener(playerListener)
                c.setVolume(_playback.value.volume / 100f)
            } catch (e: Exception) {
                showToast("播放器初始化失败")
            }
        }, executor)
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _playback.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) {
                if (appInForeground) startPositionUpdates()
            } else {
                stopPositionUpdates()
                controller?.let {
                    _positionMs.value = it.currentPosition.coerceAtLeast(0L)
                    updateActiveLyric(_positionMs.value)
                }
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            _playback.update { it.copy(isBuffering = playbackState == Player.STATE_BUFFERING) }
            if (playbackState == Player.STATE_READY) controller?.let {
                if (it.duration != C.TIME_UNSET && it.duration > 0) _playback.update { p -> p.copy(durationMs = it.duration) }
            }
            if (playbackState == Player.STATE_ENDED) onTrackEnded()
        }

        override fun onPlayerError(error: PlaybackException) {
            _playback.update { it.copy(isBuffering = false, isPlaying = false) }
            showToast("播放失败：${error.message ?: "未知错误"}")
        }
    }

    private suspend fun awaitDisplayFrame() {
        suspendCancellableCoroutine<Unit> { cont ->
            val choreographer = Choreographer.getInstance()
            val callback = Choreographer.FrameCallback {
                if (cont.isActive) cont.resume(Unit)
            }
            cont.invokeOnCancellation {
                try { choreographer.removeFrameCallback(callback) } catch (_: Exception) { }
            }
            choreographer.postFrameCallback(callback)
        }
    }

    private fun startPositionUpdates() {
        if (positionJob?.isActive == true) return
        positionJob = viewModelScope.launch {
            while (isActive) {
                val c = controller ?: break
                if (!c.isPlaying) break
                if (!appInForeground) break
                val pos = c.currentPosition.coerceAtLeast(0L)
                _positionMs.value = pos
                updateActiveLyric(pos)
                val dur = c.duration
                if (dur != C.TIME_UNSET && dur > 0 && _playback.value.durationMs != dur) {
                    _playback.update { it.copy(durationMs = dur) }
                }
                val app = _appState.value
                val lyricsOn = _playback.value.lyricsVisible && app.lyricMode != "none"
                val low = app.lowPerformance
                val baseWaitMs = when {
                    lyricsOn && app.lyricMode == "word" -> if (low) 66L else 16L
                    lyricsOn -> if (low) 150L else 16L
                    else -> if (low) 500L else 250L
                }
                val capWaitMs = if (app.frameRateCap > 0) (1000L / app.frameRateCap).coerceAtLeast(8L) else 0L
                val waitMs = maxOf(baseWaitMs, capWaitMs)
                // 正常模式逐字歌词直接跟显示帧走：不再用 delay(16) 与屏幕刷新率错拍，快歌更跟手。
                if (lyricsOn && app.lyricMode == "word" && !low && app.frameRateCap == 0) {
                    awaitDisplayFrame()
                } else {
                    delay(waitMs)
                }
            }
        }
    }

    private fun stopPositionUpdates() {
        positionJob?.cancel()
        positionJob = null
    }

    private fun updateActiveLyric(position: Long) {
        val lines = _playback.value.lyrics
        val idx = if (lines.isEmpty()) -1 else lines.indexOfLast { it.startMs <= position }
        if (idx != _playback.value.activeLyricIndex) _playback.update { it.copy(activeLyricIndex = idx) }
    }

    private fun provider(id: ProviderId): MusicProvider =
        MusicProviderRegistry.get(id) ?: when (id) {
            ProviderId.NETEASE -> NeteaseProvider
            ProviderId.QQ -> QQProvider
            ProviderId.KUGOU -> KugouProvider
            ProviderId.LOCAL -> localProvider
            ProviderId.APPLE -> appleProvider
        }

    private fun capabilityFor(id: ProviderId): ProviderCapabilities = provider(id).capabilities
    private fun cookieFor(id: ProviderId): String {
        val raw = _appState.value.cookieDrafts[id.key] ?: ""
        if (id != ProviderId.KUGOU) return raw
        val uidResolved = store.kgUid.ifBlank { kgUidFromToken(store.kgToken) }
        // 这些字段以 SettingsStore 为准（登录/续期后覆盖旧 cookie 里的同名值），其余 cookie 原样保留。
        val managed = linkedMapOf(
            "t" to store.kgToken,
            "token" to store.kgToken,
            "uid" to uidResolved,
            "userid" to uidResolved,
            "vip_token" to store.kgVipToken,
            "vip_type" to store.kgVipType,
            "t1" to store.kgT1
        )
        val sb = StringBuilder()
        for (seg in raw.split(";")) {
            val kv = seg.trim()
            if (kv.isEmpty()) continue
            val i = kv.indexOf('=')
            val name = if (i > 0) kv.substring(0, i).trim() else ""
            if (name in managed) continue
            if (sb.isNotEmpty()) sb.append("; ")
            sb.append(kv)
        }
        for ((name, value) in managed) {
            if (value.isBlank()) continue
            if (sb.isNotEmpty()) sb.append("; ")
            sb.append(name).append('=').append(value)
        }
        // 设备标识保持原 cookie 中的值；只在缺失时补旧的 Store 字段。
        for ((name, value) in listOf("kg_mid" to store.kgMid, "kg_dfid" to store.kgDfid, "kg_uuid" to store.kgUuid)) {
            if (value.isBlank()) continue
            val exists = sb.split(";").any { seg ->
                val kv = seg.trim(); val eq = kv.indexOf('=')
                eq > 0 && kv.substring(0, eq).trim() == name && kv.substring(eq + 1).isNotBlank()
            }
            if (!exists) {
                if (sb.isNotEmpty()) sb.append("; ")
                sb.append(name).append('=').append(value)
            }
        }
        return sb.toString()
    }

    /**
     * 酷狗 VIP 取链需要概念版渠道的 vip_token。新登录直接拿到；旧登录态没有时用同一账号 token 续期一次。
     * 六小时刷新一次；失败/无 VIP 时按冷却时间重试，避免每首歌都额外请求。
     */
    private suspend fun ensureKugouVipCookie(): String {
        val token = store.kgToken.trim()
        val uid = store.kgUid.trim()
        if (token.isBlank() || uid.isBlank()) return cookieFor(ProviderId.KUGOU)
        val now = System.currentTimeMillis()
        val hasVip = store.kgVipToken.isNotBlank()
        val refreshAt = store.kgVipRefreshAt
        if (hasVip && refreshAt > 0L && now - refreshAt in 0 until 6L * 60L * 60L * 1000L) {
            return cookieFor(ProviderId.KUGOU)
        }
        val retryMs = if (hasVip) 10L * 60L * 1000L else 2L * 60L * 1000L
        val attemptAt = store.kgVipAttemptAt
        if (attemptAt > 0L && now - attemptAt in 0 until retryMs) return cookieFor(ProviderId.KUGOU)
        store.kgVipAttemptAt = now
        val outcome = try {
            KugouProvider.refreshLoginToken(token, uid, cookieFor(ProviderId.KUGOU))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (outcome?.ok == true) {
            if (outcome.token.isNotBlank()) store.kgToken = outcome.token
            store.kgT1 = outcome.t1
            store.kgVipToken = outcome.vipToken
            store.kgVipType = outcome.vipType
            store.kgVipRefreshAt = now
        }
        return cookieFor(ProviderId.KUGOU)
    }

    private fun qualityRank(q: String): Int = when (q) {
        "high" -> 1
        "lossless" -> 2
        "hires" -> 3
        else -> 0
    }

    /**
     * 移动数据下只降低“未缓存的在线流媒体”的音质：本地/内嵌音频直接跳过；
     * 目标音质高于当前音质时不会反向升级，避免省流模式反而更费流量。
     */
    private fun effectiveQualityFor(track: Track, requested: String = _appState.value.audioQuality): String {
        if (track.provider == ProviderId.LOCAL) return requested
        if (!track.contentUri.isNullOrBlank() && track.contentUri.startsWith("content://")) return requested
        val app = _appState.value
        if (!app.mobileDataAutoQuality || !app.onMobileData) return requested
        val target = app.mobileDataQuality
        return if (qualityRank(target) < qualityRank(requested)) target else requested
    }

    private fun canShowLyricsFor(track: Track?): Boolean =
        track != null && _appState.value.lyricMode != "none" &&
            capabilityFor(track.provider).lyrics && !track.redirectOnly

    /** 仅在用户正停留在歌词页时保留歌词视图状态；普通列表点歌仍从封面进入。 */
    private fun shouldKeepLyricsView(track: Track): Boolean =
        _playback.value.lyricsVisible && topView() is IpodScreen.NowPlaying && canShowLyricsFor(track)

    private fun loadLyrics(track: Track) {
        lyricsJob?.cancel()
        val cached = lyricsMemoryCache.get(track.key)
        if (cached != null) {
            _playback.update {
                it.copy(lyricsLoading = false, lyrics = cached, activeLyricIndex = -1, lyricPendingIndex = -1)
            }
            updateActiveLyric(_positionMs.value)
            return
        }
        _playback.update { it.copy(lyricsLoading = true, lyrics = emptyList(), activeLyricIndex = -1, lyricPendingIndex = -1) }
        lyricsJob = viewModelScope.launch {
            val lines = try {
                provider(track.provider).lyrics(track, cookieFor(track.provider))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            if (_playback.value.current?.key != track.key) return@launch
            if (lines.isNotEmpty()) lyricsMemoryCache.put(track.key, lines)
            _playback.update { it.copy(lyricsLoading = false, lyrics = lines) }
            updateActiveLyric(_positionMs.value)
        }
    }

    private fun resolveAndPlay(track: Track, startAtMs: Long = 0L) {
        val c = controller ?: return
        viewModelScope.launch {
            val quality = effectiveQualityFor(track)
            val requestCookie = if (track.provider == ProviderId.KUGOU) ensureKugouVipCookie() else cookieFor(track.provider)
            val url = try {
                provider(track.provider).resolveUrl(track, requestCookie, quality)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (_playback.value.current?.key != track.key) return@launch
            if (url.isNullOrBlank()) {
                _playback.update { it.copy(isBuffering = false, isPlaying = false) }
                showToast("无法获取播放地址，可能需要登录或受版权限制")
                return@launch
            }
            val uri = if (track.contentUri != null) Uri.parse(track.contentUri) else Uri.parse(url)
            val item = MediaItem.Builder()
                .setMediaId(track.key)
                .setUri(uri)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(track.title)
                        .setArtist(track.artist)
                        .setAlbumTitle(track.album)
                        .build()
                )
                .build()
            c.setMediaItem(item)
            c.prepare()
            if (startAtMs > 0L) c.seekTo(startAtMs)
            c.play()
        }
    }

    private fun playTrack(track: Track, context: List<Track>, openPlayer: Boolean) {
        val route = PlaybackRouter.routeFor(track)
        if (route == PlaybackRoute.NONE) {
            showToast(if (track.provider == ProviderId.APPLE && !APPLE_FEATURE_ENABLED) "Apple Music 已暂时关闭" else "当前来源不支持播放")
            return
        }
        if (route == PlaybackRoute.EXTERNAL || route == PlaybackRoute.SDK) {
            if (route == PlaybackRoute.SDK) showToast("SDK 播放暂未接入，改用外部 App 打开")
            controller?.pause()
            stopPositionUpdates()
            _positionMs.value = 0L
            _appState.update { it.copy(pickerVisible = false, pickerTrackKey = null) }
            _playback.update {
                it.copy(
                    current = track,
                    isPlaying = false,
                    isBuffering = false,
                    durationMs = 0L,
                    queue = listOf(track),
                    queueIndex = 0,
                    lyrics = emptyList(),
                    lyricsLoading = false,
                    lyricsVisible = false,
                    activeLyricIndex = -1, lyricPendingIndex = -1
                )
            }
            addRecent(track)
            if (openPlayer) pushScreen(IpodScreen.NowPlaying())
            return
        }

        val c = controller ?: run {
            showToast("播放器正在初始化，请稍后重试")
            return
        }
        c.stop()
        stopPositionUpdates()
        _positionMs.value = 0L
        _appState.update { it.copy(pickerVisible = false, pickerTrackKey = null) }
        val playable = context.filter { !it.redirectOnly }.distinctBy { it.key }
        val q = if (playable.any { it.key == track.key }) playable else playable + track
        val index = q.indexOfFirst { it.key == track.key }.coerceAtLeast(0)
        val keepLyricsView = shouldKeepLyricsView(track)
        _playback.update {
            it.copy(
                current = track,
                isPlaying = false,
                isBuffering = true,
                durationMs = track.durationSec * 1000L,
                queue = q,
                queueIndex = index,
                lyrics = emptyList(),
                lyricsLoading = false,
                lyricsVisible = keepLyricsView,
                activeLyricIndex = -1, lyricPendingIndex = -1,
                osd = null
            )
        }
        addRecent(track)
        if (openPlayer) pushScreen(IpodScreen.NowPlaying())
        if (keepLyricsView && appInForeground) loadLyrics(track)
        resolveAndPlay(track)
    }

    private fun playFromQueue(index: Int) {
        val pb = _playback.value
        val track = pb.queue.getOrNull(index) ?: return
        if (track.redirectOnly) return
        val c = controller ?: run {
            showToast("播放器正在初始化，请稍后重试")
            return
        }
        c.stop()
        stopPositionUpdates()
        _positionMs.value = 0L
        _appState.update { it.copy(pickerVisible = false, pickerTrackKey = null) }
        val keepLyricsView = shouldKeepLyricsView(track)
        _playback.update {
            it.copy(
                current = track,
                queueIndex = index,
                isPlaying = false,
                isBuffering = true,
                durationMs = track.durationSec * 1000L,
                lyrics = emptyList(),
                lyricsLoading = false,
                lyricsVisible = keepLyricsView,
                activeLyricIndex = -1, lyricPendingIndex = -1
            )
        }
        addRecent(track)
        if (keepLyricsView && appInForeground) loadLyrics(track)
        resolveAndPlay(track)
    }

    private fun onTrackEnded() { nextTrack(true) }

    private fun nextTrack(auto: Boolean) {
        val pb = _playback.value
        val cur = pb.current ?: return
        if (cur.redirectOnly) {
            if (!auto) showToast("Apple Music 曲目需在官方 App 打开")
            return
        }
        val c = controller ?: return
        if (auto && pb.repeat == RepeatMode.ONE) {
            c.seekTo(0L)
            c.play()
            return
        }
        val q = pb.queue
        if (q.isEmpty()) {
            c.pause()
            return
        }
        var idx = pb.queueIndex.coerceIn(0, q.lastIndex)
        if (pb.shuffle && q.size > 1) {
            var r = idx
            var g = 0
            while (r == idx && g < 20) {
                r = (0 until q.size).random()
                g++
            }
            idx = r
        } else if (idx < q.lastIndex) idx++
        else if (auto) {
            if (pb.repeat == RepeatMode.ALL) idx = 0
            else {
                c.pause()
                return
            }
        } else idx = 0
        playFromQueue(idx)
    }

    private fun prevTrack() {
        val pb = _playback.value
        val cur = pb.current ?: return
        if (cur.redirectOnly) {
            showToast("Apple Music 曲目需在官方 App 打开")
            return
        }
        val c = controller ?: return
        if (c.currentPosition > 3000L) {
            c.seekTo(0L)
            _positionMs.value = 0L
            updateActiveLyric(0L)
            return
        }
        val q = pb.queue
        if (q.isEmpty()) return
        var idx = pb.queueIndex.coerceIn(0, q.lastIndex)
        if (pb.shuffle && q.size > 1) {
            var r = idx
            var g = 0
            while (r == idx && g < 20) {
                r = (0 until q.size).random()
                g++
            }
            idx = r
        } else idx = if (idx > 0) idx - 1 else q.lastIndex
        playFromQueue(idx)
    }

    fun togglePlay() {
        val pb = _playback.value
        val cur = pb.current ?: run {
            showToast("还没有可播放的歌曲")
            return
        }
        if (cur.redirectOnly) {
            showToast("Apple Music 曲目需在官方 App 打开")
            return
        }
        val c = controller ?: run {
            showToast("播放器正在初始化，请稍后重试")
            return
        }
        if (c.isPlaying) c.pause()
        else if (c.currentMediaItem == null || c.currentMediaItem?.mediaId != cur.key) {
            _playback.update { it.copy(isBuffering = true) }
            resolveAndPlay(cur)
        } else {
            if (c.playbackState == Player.STATE_ENDED) c.seekTo(0L)
            c.play()
        }
    }

    fun seekTo(ms: Long) {
        val pb = _playback.value
        val cur = pb.current ?: return
        if (cur.redirectOnly) return
        val c = controller ?: return
        val dur = if (pb.durationMs > 0) pb.durationMs else cur.durationSec * 1000L
        val clamped = ms.coerceIn(0L, dur.coerceAtLeast(0L))
        c.seekTo(clamped)
        _positionMs.value = clamped
        if (_playback.value.lyricPendingIndex != -1) {
            lyricBrowseJob?.cancel()
            _playback.update { it.copy(lyricPendingIndex = -1) }
        }
        updateActiveLyric(clamped)
        showOsd("进度 ${formatTime(clamped)}")
    }

    private fun seekBy(deltaMs: Long) {
        val cur = _playback.value.current ?: return
        if (cur.redirectOnly) return
        val dur = if (_playback.value.durationMs > 0) _playback.value.durationMs else cur.durationSec * 1000L
        val base = controller?.currentPosition?.takeIf { it >= 0L } ?: _positionMs.value
        val target = (base + deltaMs).coerceIn(0L, dur.coerceAtLeast(0L))
        seekTo(target)
    }

    private fun adjustVolume(delta: Int) {
        val v = (_playback.value.volume + delta).coerceIn(0, 100)
        _playback.update { it.copy(volume = v) }
        controller?.setVolume(v / 100f)
        store.volume = v
        showOsd("音量 $v")
    }

    private fun showOsd(text: String) {
        _playback.update { it.copy(osd = text, osdSeq = it.osdSeq + 1L) }
    }

    fun clearOsd(seq: Long) {
        _playback.update { if (it.osdSeq == seq) it.copy(osd = null) else it }
    }

    private fun setLyricMode(mode: String) {
        if (mode != "none" && mode != "line" && mode != "word") return
        _appState.update { it.copy(lyricMode = mode) }
        store.lyricMode = mode
        if (mode == "none") {
            lyricsJob?.cancel()
            _playback.update { it.copy(lyricsVisible = false, lyricsLoading = false) }
        }
        refreshItems()
        showToast("歌词模式：${lyricModeLabel(mode)}")
    }

    fun openQualityScreen() {
        val cur = _playback.value.current
        if (cur == null) {
            showToast("还没有播放歌曲")
            return
        }
        val opts = qualityOptionsFor(cur.provider)
        val idx = opts.indexOfFirst { it.key == _appState.value.audioQuality }
        pushScreen(IpodScreen.Quality(sel = if (idx >= 0) idx + 1 else 0))
    }
    fun setQuality(q: String) {
        val cur = _playback.value.current
        if (cur != null && !capabilityFor(cur.provider).qualitySwitch) {
            showToast("当前来源不支持音质切换")
            return
        }
        val available = qualityOptionsFor(cur?.provider)
        if (available.isEmpty()) {
            showToast("当前来源不支持音质切换")
            return
        }
        if (available.none { it.key == q }) {
            showToast("当前来源不支持该音质")
            return
        }
        if (_appState.value.audioQuality == q) {
            showToast("已是 ${qualityLabel(q)}")
            return
        }
        _appState.update { it.copy(audioQuality = q) }
        store.audioQuality = q
        if (cur != null && !cur.redirectOnly && capabilityFor(cur.provider).qualitySwitch) {
            val pos = _positionMs.value
            _playback.update { it.copy(isBuffering = true) }
            resolveAndPlay(cur, pos)
        }
        refreshItems()
        val actual = cur?.let { effectiveQualityFor(it, q) } ?: q
        showToast(if (actual != q) "移动数据省流：${qualityLabel(actual)}" else "音质：${qualityLabel(q)}")
    }

    fun toggleLyricsView() {
        val pb = _playback.value
        val cur = pb.current ?: return
        if (_appState.value.lyricMode == "none") {
            showToast("当前为无歌词模式")
            return
        }
        if (!capabilityFor(cur.provider).lyrics) {
            showToast("当前来源暂无歌词")
            return
        }
        val visible = !pb.lyricsVisible
        lyricBrowseJob?.cancel()
        _playback.update { it.copy(lyricsVisible = visible, lyricPendingIndex = -1) }
        if (visible && pb.lyrics.isEmpty() && !pb.lyricsLoading) loadLyrics(cur)
    }

    fun toggleFavorite() {
        val cur = _playback.value.current ?: run {
            showToast("还没有正在播放的歌曲")
            return
        }
        if (cur.redirectOnly) {
            showToast("请在 Apple Music 官方 App 中收藏")
            return
        }
        if (_appState.value.favoriteKeys.contains(cur.key)) {
            showToast("已收藏")
            return
        }
        if (!capabilityFor(cur.provider).favorite) {
            showToast("当前来源不支持应用内收藏")
            return
        }
        viewModelScope.launch {
            val ok = try {
                provider(cur.provider).favorite(cur, cookieFor(cur.provider), true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
            if (ok) {
                val next = _appState.value.favoriteKeys + cur.key
                _appState.update { it.copy(favoriteKeys = next) }
                store.favoriteKeysJson = encodeStringSet(next)
                showToast("已收藏到 ${cur.provider.label}")
            } else {
                showToast("收藏失败，请确认已在设置中登录该平台")
            }
        }
    }

    fun openAddToPlaylist() {
        val cur = _playback.value.current ?: run {
            showToast("还没有正在播放的歌曲")
            return
        }
        if (cur.redirectOnly) {
            showToast("请在 Apple Music 官方 App 中操作")
            return
        }
        if (!capabilityFor(cur.provider).addToPlaylist) {
            showToast("当前来源暂不支持应用内添加到歌单")
            return
        }
        _appState.update {
            it.copy(
                pickerVisible = false,
                pickerTrackKey = cur.key,
                pickerPlaylists = emptyList(),
                pickerLoading = true
            )
        }
        pushScreen(IpodScreen.PlaylistPicker())
        viewModelScope.launch {
            val list = try {
                provider(cur.provider).playlists(cookieFor(cur.provider))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            _appState.update { it.copy(pickerPlaylists = list, pickerLoading = false) }
            refreshItems()
        }
    }

    fun closePlaylistPicker() {
        _appState.update { it.copy(pickerVisible = false, pickerTrackKey = null, pickerLoading = false) }
        if (_appState.value.stack.lastOrNull() is IpodScreen.PlaylistPicker) popScreen()
    }

    fun addTrackToPlaylist(playlistId: String) {
        val cur = _playback.value.current ?: return
        val pid = cur.provider
        _appState.update { it.copy(pickerVisible = false, pickerTrackKey = null, pickerLoading = false) }
        if (_appState.value.stack.lastOrNull() is IpodScreen.PlaylistPicker) popScreen()
        viewModelScope.launch {
            val ok = try {
                provider(pid).addToPlaylist(cur, playlistId, cookieFor(pid))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
            showToast(if (ok) "已添加到歌单" else "添加失败，请确认已在设置中登录该平台")
        }
    }

    fun openAlbumFromTrack(track: Track) {
        val album = track.album.trim()
        if (album.isBlank()) {
            showToast("没有专辑信息")
            return
        }
        val id = track.albumId?.takeIf { it.isNotBlank() } ?: ("name:" + album)
        openAlbum(AlbumInfo(track.provider, id, album, track.artist, track.artUrl))
    }

    fun openArtistFromTrack(track: Track) {
        val raw = track.artist.trim()
        if (raw.isBlank() || raw == "未知艺术家") {
            showToast("没有歌手信息")
            return
        }
        val first = raw.split("/").map { it.trim() }.firstOrNull { it.isNotBlank() } ?: raw
        openArtist(ArtistInfo(track.provider, first, first, null))
    }

    private fun openAlbum(album: AlbumInfo) {
        _appState.update { it.copy(collectionTracks = emptyList(), collectionLoading = true) }
        pushScreen(IpodScreen.Album(album.provider.key, album.id, album.title, album.artist))
        viewModelScope.launch {
            var real = album
            val needResolve = album.id.isBlank() || album.id.startsWith("name:")
            if (needResolve) {
                val found = try {
                    provider(album.provider).searchAlbums((album.title + " " + album.artist).trim(), cookieFor(album.provider))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emptyList()
                }
                val pick = found.firstOrNull {
                    it.title.equals(album.title, true) &&
                        (album.artist.isBlank() || it.artist.contains(album.artist, true))
                } ?: found.firstOrNull { it.title.equals(album.title, true) } ?: found.firstOrNull()
                if (pick != null) {
                    real = pick
                    knownAlbums[albumKey(pick)] = pick
                }
            }
            val list = try {
                provider(real.provider).albumTracks(real.id, real.title, real.artist, cookieFor(real.provider))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            list.forEach { knownTracks[it.key] = it }
            _appState.update { it.copy(collectionTracks = list, collectionLoading = false) }
            refreshItems()
            if (list.isEmpty()) showToast(if (needResolve && real.id == album.id) "未找到匹配专辑" else "专辑歌曲加载失败")
        }
    }

    private fun openArtist(artist: ArtistInfo) {
        _appState.update { it.copy(collectionTracks = emptyList(), collectionLoading = true) }
        pushScreen(IpodScreen.Artist(artist.provider.key, artist.name))
        viewModelScope.launch {
            val list = try {
                provider(artist.provider).artistTracks(artist.name, cookieFor(artist.provider))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            list.forEach { knownTracks[it.key] = it }
            _appState.update { it.copy(collectionTracks = list, collectionLoading = false) }
            refreshItems()
            if (list.isEmpty()) showToast("歌手歌曲加载失败")
        }
    }

    fun openApple(track: Track) {
        val term = if (track.key.startsWith("apple:search:")) track.id else (track.title + " " + track.artist).trim()
        val webUrl = "https://music.apple.com/cn/search?term=" + Http.enc(term)
        val app = getApplication<Application>()
        val base = Intent(Intent.ACTION_VIEW, Uri.parse(webUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val apple = Intent(base).setPackage("com.apple.android.music")
        try {
            app.startActivity(apple)
        } catch (e: Exception) {
            try {
                app.startActivity(base)
            } catch (e2: Exception) {
                showToast("未找到可打开 Apple Music 的应用")
            }
        }
    }

    fun openAppleRedirect() { _playback.value.current?.let { openApple(it) } }

    fun onSearchQueryChange(value: String) {
        val top = topView() as? IpodScreen.Search ?: return
        updateTop { top.copy(query = value, sel = 0) }
        launchSearch(value)
    }

    fun onSearchSubmit() {
        val app = _appState.value
        if (app.stack.lastOrNull() !is IpodScreen.Search) return
        val idx = app.items.indexOfFirst { it.trackId != null || it.action != null }
        if (idx < 0) return
        setSelection(idx)
        activateSelected()
    }

    fun onSearchSourceChange(key: String) {
        if (key != "all" && ProviderId.values().none { it.key == key }) return
        if (key == ProviderId.APPLE.key && !APPLE_FEATURE_ENABLED) return
        _appState.update { it.copy(searchSource = key) }
        store.searchSource = key
        refreshItems()
        val top = topView()
        if (top is IpodScreen.Search && top.query.isNotBlank()) launchSearch(top.query)
    }

    private fun launchSearch(query: String) {
        searchJob?.cancel()
        val generation = ++searchGeneration
        val keyword = query.trim()
        val snapshot = _appState.value
        val source = snapshot.searchSource
        _appState.update {
            it.copy(
                searchResults = emptyList(),
                searchAlbums = emptyList(),
                searchArtists = emptyList(),
                searchStatuses = emptyMap(),
                searchLoading = keyword.isNotEmpty()
            )
        }
        refreshItems()
        if (keyword.isEmpty()) return

        searchJob = viewModelScope.launch {
            delay(350L)
            val sources = ProviderId.values().filter { pid ->
                val selected = if (source == "all") snapshot.providerEnabled[pid.key] == true else pid.key == source
                if (!selected) return@filter false
                if (pid == ProviderId.APPLE && !APPLE_FEATURE_ENABLED) return@filter false
                val caps = provider(pid).capabilities
                if (!caps.onlineSearch && !caps.localSearch) return@filter false
                if (pid == ProviderId.LOCAL && !snapshot.audioPermissionGranted && source == "all") return@filter false
                true
            }

            val tracksByProvider = LinkedHashMap<ProviderId, List<Track>>()
            val albumsByProvider = LinkedHashMap<ProviderId, List<AlbumInfo>>()
            val artistsByProvider = LinkedHashMap<ProviderId, List<ArtistInfo>>()
            val statusParts = LinkedHashMap<ProviderId, MutableList<String>>()

            fun addStatus(pid: ProviderId, text: String) {
                statusParts.getOrPut(pid) { ArrayList() }.add(text)
            }

            fun statusSummary(): Map<String, String> =
                statusParts.entries.associate { (pid, list) -> pid.key to list.joinToString(" · ") }

            fun deriveAlbums(list: List<Track>): List<AlbumInfo> {
                val out = ArrayList<AlbumInfo>()
                for (t in list) {
                    val album = t.album.trim()
                    if (album.isBlank()) continue
                    val id = t.albumId?.takeIf { it.isNotBlank() } ?: album
                    if (out.none { it.id == id || it.title == album }) {
                        out.add(AlbumInfo(t.provider, id, album, t.artist, t.artUrl))
                    }
                }
                return out.take(10)
            }

            fun deriveArtists(list: List<Track>): List<ArtistInfo> {
                val out = ArrayList<ArtistInfo>()
                for (t in list) {
                    val raw = t.artist.trim()
                    if (raw.isBlank() || raw == "未知艺术家") continue
                    raw.split("/").map { it.trim() }.filter { it.isNotBlank() }.forEach { name ->
                        if (out.none { it.name == name }) out.add(ArtistInfo(t.provider, name, name, null))
                    }
                }
                return out.take(10)
            }

            fun isCurrent(): Boolean {
                if (generation != searchGeneration) return false
                if (_appState.value.searchSource != source) return false
                val screen = _appState.value.stack.filterIsInstance<IpodScreen.Search>().lastOrNull()
                return screen?.query?.trim() == keyword
            }

            fun publish(loading: Boolean) {
                if (!isCurrent()) return
                val tracks = sources.flatMap { tracksByProvider[it].orEmpty() }.distinctBy { it.key }
                val albums = sources.flatMap { pid ->
                    albumsByProvider[pid].orEmpty().ifEmpty { deriveAlbums(tracksByProvider[pid].orEmpty()) }
                }.distinctBy { albumKey(it) }
                val artists = sources.flatMap { pid ->
                    artistsByProvider[pid].orEmpty().ifEmpty { deriveArtists(tracksByProvider[pid].orEmpty()) }
                }.distinctBy { artistKey(it) }
                tracks.forEach { knownTracks[it.key] = it }
                albums.forEach { knownAlbums[albumKey(it)] = it }
                artists.forEach { knownArtists[artistKey(it)] = it }
                _appState.update {
                    it.copy(
                        searchResults = tracks,
                        searchAlbums = albums,
                        searchArtists = artists,
                        searchStatuses = statusSummary(),
                        searchLoading = loading
                    )
                }
                if (topView() is IpodScreen.Search) refreshItems()
            }

            supervisorScope {
                for (pid in sources) {
                    val engine = provider(pid)
                    val caps = engine.capabilities
                    val credential = cookieFor(pid)

                    launch songLaunch@ {
                        val tracks = safeSearch(pid, "songs") { engine.search(keyword, credential) }
                        ensureActive()
                        if (!isCurrent()) return@songLaunch
                        tracksByProvider[pid] = tracks
                        addStatus(pid, "歌曲 ${opStatus(pid, "songs", tracks.size)}")
                        publish(true)
                    }

                    if (caps.albumSearch && pid != ProviderId.LOCAL) {
                        launch albumLaunch@ {
                            val albums = safeSearch(pid, "albums") { engine.searchAlbums(keyword, credential) }
                            ensureActive()
                            if (!isCurrent()) return@albumLaunch
                            albumsByProvider[pid] = albums
                            addStatus(pid, if (albums.isEmpty()) "专辑 推导" else "专辑 ${albums.size}")
                            publish(true)
                        }
                    }

                    if (caps.artistSearch && pid != ProviderId.LOCAL) {
                        launch artistLaunch@ {
                            val artists = safeSearch(pid, "artists") { engine.searchArtists(keyword, credential) }
                            ensureActive()
                            if (!isCurrent()) return@artistLaunch
                            artistsByProvider[pid] = artists
                            addStatus(pid, if (artists.isEmpty()) "歌手 推导" else "歌手 ${artists.size}")
                            publish(true)
                        }
                    }
                }
            }

            ensureActive()
            publish(false)
        }
    }

    private suspend fun <T> safeSearch(
        pid: ProviderId,
        operation: String,
        block: suspend () -> List<T>
    ): List<T> {
        return try {
            val result = withTimeoutOrNull(15000L) { block() }
            if (result == null) {
                ProviderDiagnostics.note(pid.key, operation, "timeout")
                emptyList()
            } else {
                if (result.isEmpty()) ProviderDiagnostics.note(pid.key, operation, "empty")
                result
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ProviderDiagnostics.failure(pid.key, operation, e)
            emptyList()
        }
    }

    private fun opStatus(pid: ProviderId, operation: String, count: Int): String {
        if (count > 0) return count.toString()
        val detail = ProviderDiagnostics.lastResult(pid.key, operation).orEmpty()
        return when {
            detail.contains("error", true) || detail.contains("Exception") -> "失败"
            detail.contains("timeout", true) -> "超时"
            else -> "0"
        }
    }

    fun updateCookieDraft(providerKey: String, value: String) {
        _appState.update { it.copy(cookieDrafts = it.cookieDrafts + (providerKey to value)) }
    }

    fun kugouStoredToken(): String = store.kgToken
    fun kugouStoredUid(): String = store.kgUid
    fun onKugouPlaylistsSynced(raw: String) {
        val text = raw.trim()
        if (text.isBlank()) return
        val list = try { KugouProvider.parsePlaylistJson(text) } catch (e: Exception) { emptyList() }
        try { android.util.Log.i("WspodKgSync", "synced len=${text.length} parsed=${list.size}") } catch (_: Exception) { }
        if (list.isEmpty()) return
        store.kgPlaylistJson = text
        _appState.update { it.copy(playlists = list, playlistsLoading = false) }
        showToast("已同步酷狗歌单：${list.size} 个")
        refreshItems()
    }
    fun onWebLoginComplete(providerKey: String, cookieRaw: String) {
        val extra = try {
            val cm = android.webkit.CookieManager.getInstance()
            val urls = when (providerKey) {
                ProviderId.QQ.key -> listOf("https://y.qq.com", "https://u.y.qq.com", "https://c.y.qq.com", "https://qq.com")
                ProviderId.KUGOU.key -> listOf(
                    "https://www.kugou.com", "https://m.kugou.com", "https://login-user.kugou.com",
                    "https://passport.kugou.com", "https://wwwapi.kugou.com",
                    "https://login.kugou.com", "https://u.kugou.com", "https://user.kugou.com", "https://kugou.com"
                )
                ProviderId.NETEASE.key -> listOf("https://music.163.com", "https://interface.music.163.com")
                else -> emptyList()
            }
            urls.mapNotNull { cm.getCookie(it) }.filter { it.isNotBlank() }.joinToString(";")
        } catch (e: Exception) { "" }
        var cookie = if (extra.isNotBlank()) mergeCookieStrings(cookieRaw, extra) else cookieRaw
        if (providerKey == ProviderId.KUGOU.key) {
            fun part(name: String): String {
                for (seg in cookie.split(";")) {
                    val kv = seg.trim()
                    val i = kv.indexOf('=')
                    if (i > 0 && kv.substring(0, i).trim() == name) return kv.substring(i + 1).trim()
                }
                return ""
            }
            val token = part("t").ifBlank { part("token") }.ifBlank { store.kgToken }
            var uid = part("uid").ifBlank { part("userid") }.ifBlank { store.kgUid }
            if (uid.isBlank() && token.isNotBlank()) uid = kgUidFromToken(token)
            var mid = part("kg_mid").ifBlank { part("mid") }.ifBlank { store.kgMid }
            var dfid = part("kg_dfid").ifBlank { part("dfid") }.ifBlank { store.kgDfid }
            var uuid = part("kg_uuid").ifBlank { part("uuid") }.ifBlank { store.kgUuid }
            if (mid.isBlank()) mid = java.util.UUID.randomUUID().toString().replace("-", "")
            if (dfid.isBlank()) dfid = "1" + java.util.UUID.randomUUID().toString().replace("-", "").take(23)
            if (uuid.isBlank()) uuid = java.util.UUID.randomUUID().toString().replace("-", "")
            val previousKgToken = store.kgToken
            if (token.isNotBlank() && token != previousKgToken) {
                store.kgVipToken = ""
                store.kgVipType = ""
                store.kgT1 = ""
                store.kgVipRefreshAt = 0L
                store.kgVipAttemptAt = 0L
            }
            if (token.isNotBlank()) store.kgToken = token
            if (uid.isNotBlank()) store.kgUid = uid
            part("vip_token").takeIf { it.isNotBlank() }?.let { store.kgVipToken = it; store.kgVipRefreshAt = System.currentTimeMillis() }
            part("vip_type").takeIf { it.isNotBlank() }?.let { store.kgVipType = it }
            part("t1").takeIf { it.isNotBlank() }?.let { store.kgT1 = it }
            store.kgMid = mid
            store.kgDfid = dfid
            store.kgUuid = uuid

            val add = StringBuilder()
            fun put(k: String, v: String) {
                if (v.isNotBlank() && part(k).isBlank()) {
                    if (add.isNotEmpty()) add.append("; ")
                    add.append(k).append("=").append(v)
                }
            }
            put("t", token)
            put("token", token)
            put("uid", uid)
            put("userid", uid)
            put("kg_mid", mid)
            put("kg_dfid", dfid)
            put("kg_dfid_collect", dfid)
            put("kg_uuid", uuid)
            if (add.isNotBlank()) cookie = mergeCookieStrings(cookie, add.toString())
            android.util.Log.i(
                "WspodKgUid",
                "login tokenLen=${token.length} tokenPrefix=${token.take(10)} uid=${uid.ifBlank { "-" }} cookieNames=" +
                    cookie.split(";").map { it.substringBefore("=").trim() }.filter { it.isNotBlank() }.distinct().joinToString(",")
            )
            if (token.isBlank()) showToast("未获取到酷狗 token，VIP 播放可能需要重新登录")
            if (uid.isBlank()) showToast("正在获取酷狗账号信息…")
        }
        _appState.update {
            it.copy(
                cookieDrafts = it.cookieDrafts + (providerKey to cookie),
                webLoginProviderKey = null,
                loginError = null,
                loginCountdown = 0
            )
        }
        store.setCookie(providerKey, cookie)
        if (providerKey != ProviderId.KUGOU.key || (store.kgToken.isNotBlank() && store.kgUid.isNotBlank())) showToast("登录 Cookie 已保存")
        val top = _appState.value.stack.lastOrNull()
        if (top is IpodScreen.EmbeddedLogin || top is IpodScreen.PhoneLogin) popScreen()
        refreshItems()

        if (providerKey == ProviderId.KUGOU.key) {
            val token = store.kgToken
            if (token.isNotBlank() && store.kgUid.isBlank()) {
                viewModelScope.launch {
                    var uid = ""
                    for (attempt in 0 until 4) {
                        try {
                            val cm = android.webkit.CookieManager.getInstance()
                            val urls = listOf(
                                "https://www.kugou.com", "https://m.kugou.com", "https://login-user.kugou.com",
                                "https://passport.kugou.com", "https://login.kugou.com", "https://u.kugou.com",
                                "https://user.kugou.com", "https://kugou.com"
                            )
                            val merged = urls.mapNotNull { cm.getCookie(it) }.filter { it.isNotBlank() }.joinToString(";")
                            android.util.Log.i(
                                "WspodKgUid",
                                "poll$attempt cookieNames=" +
                                    merged.split(";").map { it.substringBefore("=").trim() }.filter { it.isNotBlank() }.distinct().joinToString(",")
                            )
                            for (seg in merged.split(";")) {
                                val kv = seg.trim(); val i = kv.indexOf('=')
                                if (i > 0) {
                                    val k = kv.substring(0, i).trim().lowercase()
                                    val value = kv.substring(i + 1).trim()
                                    if ((k == "uid" || k == "userid" || k == "user_id" || k == "kugouid" || k == "kugou_id") &&
                                        value.all { it.isDigit() } && value.length >= 5
                                    ) { uid = value; break }
                                }
                            }
                        } catch (e: Exception) { }
                        if (uid.isNotBlank()) break
                        val fetched = try {
                            LoginApi.fetchKugouUid(token, cookieFor(ProviderId.KUGOU))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) { "" }
                        if (fetched.isNotBlank()) { uid = fetched; break }
                        if (attempt < 3) delay(1000L)
                    }
                    if (uid.isNotBlank()) {
                        store.kgUid = uid
                        val base = _appState.value.cookieDrafts[ProviderId.KUGOU.key] ?: ""
                        val merged = mergeCookieStrings(base, "uid=$uid; userid=$uid")
                        _appState.update { it.copy(cookieDrafts = it.cookieDrafts + (ProviderId.KUGOU.key to merged)) }
                        store.setCookie(ProviderId.KUGOU.key, merged)
                        showToast("酷狗账号已就绪")
                        refreshItems()
                    } else {
                        showToast("未能获取酷狗 uid，请把日志发我")
                    }
                }
            }
        }
    }

    fun onWebLoginCancel() {
        _appState.update { it.copy(webLoginProviderKey = null) }
    }

    private fun loadLocal() {
        if (_appState.value.localLoading) return
        if (!localProvider.hasPermission()) {
            _appState.update { it.copy(audioPermissionGranted = false) }
            refreshItems()
            return
        }
        _appState.update { it.copy(localLoading = true, audioPermissionGranted = true) }
        refreshItems()
        viewModelScope.launch {
            val list = localProvider.load()
            list.forEach { knownTracks[it.key] = it }
            _appState.update { it.copy(localTracks = list, localLoading = false) }
            refreshItems()
            showToast("已扫描 ${list.size} 首本地音乐")
        }
    }

    private fun loadAppleLocal(force: Boolean) {
        if (_appState.value.appleLocalLoading) return
        _appState.update { it.copy(appleLocalLoading = true, appleInstalled = appleProvider.isAppInstalled()) }
        refreshItems()
        viewModelScope.launch {
            val list = appleProvider.loadLocal(force)
            list.forEach { knownTracks[it.key] = it }
            _appState.update {
                it.copy(
                    appleLocalLoading = false,
                    appleLocalCount = list.size,
                    appleLocalTracks = list,
                    appleInstalled = appleProvider.isAppInstalled()
                )
            }
            refreshItems()
            showToast(if (list.isEmpty()) "未读取到本机 Apple Music 内容" else "已读取 ${list.size} 首 Apple Music 本机内容")
        }
    }

    fun onAudioPermissionResult(granted: Boolean) {
        _appState.update { it.copy(audioPermissionGranted = granted) }
        if (granted) {
            loadLocal()
            if (APPLE_FEATURE_ENABLED && appleProvider.isAppInstalled()) loadAppleLocal(false)
        } else {
            showToast("未授予音频权限")
            refreshItems()
        }
    }

    private fun refreshImportedCount() {
        val list = ImportedPlaylistStore.load(getApplication())
        if (_appState.value.importedPlaylistCount != list.size || _appState.value.importedPlaylists != list) {
            _appState.update { it.copy(importedPlaylistCount = list.size, importedPlaylists = list) }
        }
    }

    fun refreshAppleState() {
        val installed = appleProvider.isAppInstalled()
        val imported = ImportedPlaylistStore.load(getApplication())
        val changed = installed != _appState.value.appleInstalled ||
            imported.size != _appState.value.importedPlaylistCount ||
            imported != _appState.value.importedPlaylists
        if (changed) {
            _appState.update {
                it.copy(appleInstalled = installed, importedPlaylistCount = imported.size, importedPlaylists = imported)
            }
            refreshItems()
        }
    }

    private fun shuffleAll() {
        val app = _appState.value
        val pool = (recentTracks + app.localTracks + app.appleLocalTracks + app.searchResults)
            .filter { !it.redirectOnly }.distinctBy { it.key }.shuffled()
        if (pool.isEmpty()) {
            showToast("没有可播放的歌曲，请先搜索或授权本地音乐")
            return
        }
        playTrack(pool.first(), pool, true)
    }

    private fun addRecent(track: Track) {
        recentTracks.removeAll { it.key == track.key }
        recentTracks.add(0, track)
        while (recentTracks.size > 30) recentTracks.removeAt(recentTracks.size - 1)
        knownTracks[track.key] = track
        store.recentJson = encodeTracks(recentTracks)
        if (topView() is IpodScreen.Recent) refreshItems()
    }

    fun onBack() { if (_appState.value.stack.size > 1) popScreen() }

    fun openDonationPage() { openUrl("https://afdian.com/a/waran258") }

    fun onMenu() {
        val app = _appState.value
        if (app.stack.size == 1 && app.stack.last() is IpodScreen.Main) pushScreen(IpodScreen.Settings())
        else if (app.stack.size > 1) popScreen()
    }

    fun onMenuLongPress() {
        if (topView() is IpodScreen.Settings) return
        pushScreen(IpodScreen.Settings())
    }

    fun cycleRepeatMode() {
        val cur = _playback.value.repeat
        val next = when (cur) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        _playback.update { it.copy(repeat = next) }
        store.repeatMode = next.name
        refreshItems()
        showOsd(
            when (next) {
                RepeatMode.OFF -> "顺序播放"
                RepeatMode.ALL -> "循环播放"
                RepeatMode.ONE -> "单曲循环"
            }
        )
    }
    fun onCenter() {
        // WSPOD_LYRIC_CONFIRM_V2
        val pbC = _playback.value
        val pIdx = pbC.lyricPendingIndex
        if (pIdx in pbC.lyrics.indices && pbC.lyricsVisible &&
            _appState.value.stack.lastOrNull() is IpodScreen.NowPlaying
        ) {
            val lineC = pbC.lyrics[pIdx]
            clearLyricPending()
            val posNow = _positionMs.value
            val isCurrent = pIdx == pbC.activeLyricIndex ||
                (posNow >= lineC.startMs && posNow < lineC.endMs)
            if (!isCurrent) seekTo(lineC.startMs)
            return
        }
        val pbConfirm = _playback.value
        val pendingIdx = pbConfirm.lyricPendingIndex
        if (pendingIdx in pbConfirm.lyrics.indices && pbConfirm.lyricsVisible &&
            _appState.value.stack.lastOrNull() is IpodScreen.NowPlaying
        ) {
            val targetLine = pbConfirm.lyrics[pendingIdx]
            clearLyricPending()
            seekTo(targetLine.startMs)
            return
        }
        when (topView()) {
            is IpodScreen.NowPlaying -> {
                val pb = _playback.value
                val cur = pb.current
                val lyricsShowing = pb.lyricsVisible && _appState.value.lyricMode != "none" &&
                    cur != null && capabilityFor(cur.provider).lyrics && !cur.redirectOnly
                if (lyricsShowing) {
                    val lines = pb.lyrics
                    val idx = pb.lyricPendingIndex
                    if (idx in lines.indices) {
                        val target = lines[idx].startMs
                        seekTo(target)
                        _playback.update { it.copy(lyricPendingIndex = -1) }
                        showOsd("跳转 ${formatTime(target)}")
                    }
                } else {
                    // 封面页按中间键不做任何操作
                }
            }
            is IpodScreen.About -> Unit
            else -> activateSelected()
        }
    }

    fun clearLyricPending() {
        lyricPendingResetJob?.cancel()
        lyricPendingResetJob = null
        if (_playback.value.lyricPendingIndex != -1) {
            _playback.update { it.copy(lyricPendingIndex = -1) }
        }
    }
    private var lyricPendingResetJob: Job? = null

    fun onLyricManualAnchor(index: Int) {
        val pb = _playback.value
        if (index !in pb.lyrics.indices) return
        if (pb.lyricPendingIndex != index) {
            _playback.update { it.copy(lyricPendingIndex = index) }
        }
        lyricPendingResetJob?.cancel()
        lyricPendingResetJob = viewModelScope.launch {
            delay(3000L)
            if (_playback.value.lyricPendingIndex == index) {
                _playback.update { it.copy(lyricPendingIndex = -1) }
            }
            lyricPendingResetJob = null
        }
    }

    fun onSector(sector: WheelSector) {
        when (sector) {
            WheelSector.MENU -> onMenu()
            WheelSector.PREV -> prevTrack()
            WheelSector.NEXT -> nextTrack(false)
            WheelSector.PLAY -> togglePlay()
        }
    }

    fun onRotate(dir: Int, steps: Int) {
        val top = topView() ?: return
        if (top is IpodScreen.NowPlaying) {
            val pb = _playback.value
            val cur = pb.current ?: return
            if (pb.lyricsVisible && pb.lyrics.isNotEmpty()) {
                val base = pb.lyricPendingIndex.takeIf { it in pb.lyrics.indices }
                    ?: pb.activeLyricIndex.takeIf { it in pb.lyrics.indices }
                    ?: 0
                val next = (base + dir * steps).coerceIn(0, pb.lyrics.lastIndex)
                if (next != base) onLyricManualAnchor(next)
            } else {
                val durationMs = (cur.durationSec * 1000L).coerceAtLeast(0L)
                val delta = dir.toLong() * steps.toLong() * 5000L
                val target = (_positionMs.value + delta).coerceIn(0L, durationMs)
                seekTo(target)
            }
            return
        }
        val items = itemsFor(top)
        if (items.isEmpty()) return
        val next = (top.sel + dir * steps).coerceIn(0, items.lastIndex)
        if (next != top.sel) setSelection(next)
    }

    fun onRowClick(index: Int) {
        val top = topView()
        if (top is IpodScreen.NowPlaying) return
        setSelection(index)
        if (top !is IpodScreen.About) activateSelected()
    }

    private fun activateSelected() {
        val app = _appState.value
        val top = app.stack.lastOrNull() ?: return
        if (top is IpodScreen.NowPlaying || top is IpodScreen.About) return
        val item = app.items.getOrNull(top.sel.coerceAtLeast(0)) ?: return
        val trackId = item.trackId
        if (trackId != null) {
            val track = knownTracks[trackId] ?: run {
                showToast("歌曲信息已失效，请重新搜索")
                return
            }
            val ctx = when (top) {
                is IpodScreen.Search -> app.searchResults
                is IpodScreen.Recent -> recentTracks.toList()
                is IpodScreen.Local -> app.localTracks
                is IpodScreen.PlaylistDetail -> app.playlistTracks
                is IpodScreen.Album, is IpodScreen.Artist -> app.collectionTracks
                else -> listOf(track)
            }
            playTrack(track, ctx, true)
            return
        }
        item.action?.let { handleAction(it) }
    }

    private fun openUrl(url: String) {
        try {
            getApplication<Application>().startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
            showToast("无法打开链接")
        }
    }

    private fun openLoginUrl(key: String) {
        val url = when (key) {
            ProviderId.NETEASE.key -> "https://music.163.com/#/login"
            ProviderId.QQ.key -> "https://y.qq.com/"
            ProviderId.KUGOU.key -> "https://www.kugou.com/"
            else -> return
        }
        openUrl(url)
    }

    private fun openAppleMusicApp() {
        val app = getApplication<Application>()
        val launch = app.packageManager.getLaunchIntentForPackage("com.apple.android.music")
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                app.startActivity(launch)
                return
            } catch (e: Exception) { }
        }
        showToast("未安装 Apple Music，已打开网页版")
        openUrl("https://music.apple.com/")
    }

    private fun openImportManager() {
        refreshImportedCount()
        pushScreen(IpodScreen.ImportManager())
    }

    fun setHomeTitle(raw: String) {
        val v = raw.trim().ifBlank { "W's pod" }.take(20)
        store.homeTitle = v
        _appState.update { it.copy(homeTitle = v) }
        refreshItems()
        showToast("首页标题：$v")
    }

    fun importPlaylistFromText(raw: String, onDone: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                PlaylistImporter.importText(getApplication(), raw, "") { pid -> store.cookie(pid.key) }
            }
            val p = result.playlist
            if (p != null) {
                refreshImportedCount()
                refreshItems()
                val msg = "已导入：${p.name}（${p.tracks.size} 首）"
                showToast(msg)
                onDone(true, msg)
            } else {
                val err = result.error ?: "导入失败"
                showToast(err)
                onDone(false, err)
            }
        }
    }

    fun importPlaylistFromUri(uri: Uri, onDone: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                PlaylistImporter.importUri(getApplication(), uri) { pid -> store.cookie(pid.key) }
            }
            val p = result.playlist
            if (p != null) {
                refreshImportedCount()
                refreshItems()
                val msg = "已导入：${p.name}（${p.tracks.size} 首）"
                showToast(msg)
                onDone(true, msg)
            } else {
                val err = result.error ?: "导入失败"
                showToast(err)
                onDone(false, err)
            }
        }
    }

    fun deleteImportedPlaylist(id: String) {
        ImportedPlaylistStore.delete(getApplication(), id)
        refreshImportedCount()
        refreshItems()
        showToast("已删除导入歌单")
    }

    fun openImportedPlaylist(id: String) {
        val p = ImportedPlaylistStore.get(getApplication(), id) ?: run {
            showToast("导入歌单不存在")
            return
        }
        pushScreen(IpodScreen.PlaylistDetail("imported", id, p.name))
        loadPlaylistTracks("imported", id)
    }

    private fun clearWebViewCookiesFor(providerKey: String) {
        val urls = when (providerKey) {
            ProviderId.NETEASE.key -> listOf("https://music.163.com/")
            ProviderId.QQ.key -> listOf("https://y.qq.com/", "https://c.y.qq.com/")
            ProviderId.KUGOU.key -> listOf("https://www.kugou.com/", "https://m.kugou.com/")
            else -> emptyList()
        }
        try {
            val cm = android.webkit.CookieManager.getInstance()
            for (u in urls) {
                val cookie = cm.getCookie(u).orEmpty()
                cookie.split(";").forEach { part ->
                    val name = part.substringBefore('=').trim()
                    if (name.isNotBlank()) cm.setCookie(u, "$name=; Max-Age=0; path=/")
                }
            }
            cm.flush()
        } catch (e: Exception) { }
    }

    private suspend fun prepareKugouDeviceCookie(): String {
        val base = cookieFor(ProviderId.KUGOU)
        var guid = store.kgDevGuid
        if (guid.isBlank()) {
            guid = java.util.UUID.randomUUID().toString().lowercase()
            store.kgDevGuid = guid
        }
        var mid = store.kgDevMid
        if (mid.isBlank()) {
            mid = try {
                val md = java.security.MessageDigest.getInstance("MD5").digest(guid.toByteArray(Charsets.UTF_8))
                java.math.BigInteger(1, md).toString(10)
            } catch (e: Exception) { "" }
            if (mid.isNotBlank()) store.kgDevMid = mid
        }
        var dev = store.kgDevDev
        if (dev.isBlank()) {
            dev = KugouProvider.kgRandomDev()
            store.kgDevDev = dev
        }
        var mac = store.kgDevMac
        if (mac.isBlank()) {
            mac = "02:00:00:00:00:00"
            store.kgDevMac = mac
        }
        var dfid = store.kgDevDfid
        if (dfid.isBlank()) {
            try {
                dfid = KugouProvider.kgDevRegister(guid, mid, store.kgUid, store.kgToken)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                dfid = ""
            }
            try { android.util.Log.i("WspodKgReg", "device register dfid=${dfid.take(16)} len=${dfid.length}") } catch (_: Exception) { }
            if (dfid.isNotBlank()) store.kgDevDfid = dfid
        }
        if (dfid.isBlank() || mid.isBlank()) return base
        return mergeCookieStrings(
            base,
            "dfid=$dfid; KUGOU_API_MID=$mid; KUGOU_API_GUID=$guid; KUGOU_API_DEV=$dev; KUGOU_API_MAC=$mac; kg_dfid=$dfid; kg_mid=$mid"
        )
    }
    private fun loadPlaylists(providerKey: String) {
        if (providerKey == "imported") {
            val list = ImportedPlaylistStore.load(getApplication()).map { p ->
                PlaylistInfo(
                    "imported:${p.id}",
                    ProviderId.LOCAL,
                    p.id,
                    p.name,
                    "${p.tracks.size} 首 · ${p.source}",
                    null
                )
            }
            _appState.update { it.copy(playlists = list, playlistsLoading = false) }
            refreshItems()
            return
        }
        val pid = ProviderId.values().firstOrNull { it.key == providerKey } ?: return
        playlistsJob?.cancel()
        playlistTracksJob?.cancel()
        if (pid == ProviderId.KUGOU) {
            val cached = try { KugouProvider.parsePlaylistJson(store.kgPlaylistJson) } catch (e: Exception) { emptyList() }
            if (cached.isNotEmpty()) {
                _appState.update {
                    it.copy(
                        playlists = cached,
                        playlistsLoading = false,
                        playlistTracks = emptyList(),
                        playlistTracksLoading = false
                    )
                }
                refreshItems()
                showToast("已读取同步的酷狗歌单 ${cached.size} 个")
                return
            }
        }
        _appState.update {
            it.copy(
                playlists = emptyList(),
                playlistsLoading = true,
                playlistTracks = emptyList(),
                playlistTracksLoading = false
            )
        }
        refreshItems()
        playlistsJob = viewModelScope.launch {
            val ck = if (pid == ProviderId.KUGOU) prepareKugouDeviceCookie() else cookieFor(pid)
            val result = try {
                withTimeoutOrNull(20000L) { provider(pid).playlists(ck) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ProviderDiagnostics.failure(pid.key, "playlists", e)
                null
            }
            ensureActive()
            val current = _appState.value.stack.filterIsInstance<IpodScreen.PlaylistList>().lastOrNull()
            if (current?.providerKey != providerKey) return@launch
            val finalList = if (result.isNullOrEmpty() && pid == ProviderId.KUGOU) {
                try { KugouProvider.parsePlaylistJson(store.kgPlaylistJson) } catch (e: Exception) { emptyList() }
            } else result.orEmpty()
            _appState.update { it.copy(playlists = finalList, playlistsLoading = false) }
            refreshItems()
            if (topView() !is IpodScreen.PlaylistList) return@launch
            when {
                result == null && finalList.isEmpty() -> showToast("${pid.label} 歌单加载失败")
                finalList.isEmpty() -> {
                    val detail = ProviderDiagnostics.lastResult(pid.key, "playlists")
                    showToast("${pid.label} 未返回个人歌单" + if (detail.isNullOrBlank()) "" else "（$detail）")
                }
                else -> showToast("已读取 ${finalList.size} 个歌单")
            }
        }
    }

    private fun loadPlaylistTracks(providerKey: String, playlistId: String) {
        if (providerKey == "imported") {
            val p = ImportedPlaylistStore.get(getApplication(), playlistId)
            _appState.update {
                it.copy(
                    playlistTracks = p?.tracks.orEmpty(),
                    playlistTracksLoading = false
                )
            }
            refreshItems()
            if (p == null) showToast("导入歌单不存在或已被删除")
            return
        }
        val pid = ProviderId.values().firstOrNull { it.key == providerKey } ?: return
        playlistTracksJob?.cancel()
        _appState.update { it.copy(playlistTracks = emptyList(), playlistTracksLoading = true) }
        refreshItems()
        playlistTracksJob = viewModelScope.launch {
            val list = try {
                withTimeoutOrNull(25000L) { provider(pid).playlistTracks(playlistId, cookieFor(pid)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ProviderDiagnostics.failure(pid.key, "playlist_tracks", e)
                null
            }
            ensureActive()
            val current = _appState.value.stack.filterIsInstance<IpodScreen.PlaylistDetail>().lastOrNull()
            if (current?.providerKey != providerKey || current.playlistId != playlistId) return@launch
            val tracks = list.orEmpty()
            tracks.forEach { knownTracks[it.key] = it }
            _appState.update { it.copy(playlistTracks = tracks, playlistTracksLoading = false) }
            refreshItems()
            if (topView() !is IpodScreen.PlaylistDetail) return@launch
            when {
                list == null -> showToast("${pid.label} 歌单歌曲加载失败")
                tracks.isEmpty() -> showToast("歌单为空或加载失败")
                else -> showToast("已读取 ${tracks.size} 首")
            }
        }
    }

    private fun handleAction(action: String) {
        when {
            action == "toggle_cover_layout" -> {
                val v = if (_appState.value.coverLayout == "horizontal") "vertical" else "horizontal"
                store.coverLayout = v
                _appState.update { it.copy(coverLayout = v) }
                refreshItems()
                showToast(if (v == "horizontal") "封面布局：左右" else "封面布局：上下")
            }
            action.startsWith("phone_login:") -> {
                val key = action.removePrefix("phone_login:")
                if (key == ProviderId.LOCAL.key || key == ProviderId.APPLE.key) {
                    pushScreen(IpodScreen.Provider(key))
                } else {
                    openPhoneLogin(key)
                }
            }
            action.startsWith("picker_pick:") -> addTrackToPlaylist(action.removePrefix("picker_pick:"))
            action == "toggle_cover_reflection" -> {
                val v = !_appState.value.coverReflection
                store.coverReflection = v
                _appState.update { it.copy(coverReflection = v) }
                refreshItems()
                showToast(if (v) "封面倒影已开启" else "封面倒影已关闭")
            }
            action == "theme_colors" -> pushScreen(IpodScreen.ThemeColors())
            action == "playback_screen" -> pushScreen(IpodScreen.Playback())
            action == "login_screen" -> pushScreen(IpodScreen.Login())
            action.startsWith("guide_login:") -> openWebLoginFromGuide(action.removePrefix("guide_login:"))
            action == "guide_toggle_never" -> setGuideNeverShow(!_appState.value.guideNeverShow)
            action == "guide_dismiss" -> dismissLoginGuide()
            action == "lyrics_screen" -> pushScreen(IpodScreen.Lyrics())
            action == "show_guide" -> pushScreen(IpodScreen.LoginGuide())
            action.startsWith("image_manager:") -> {
                val kind = action.removePrefix("image_manager:")
                if (kind == CustomImageStore.COVER || kind == CustomImageStore.BACKGROUND || kind == CustomImageStore.STICKER) {
                    pushScreen(IpodScreen.ImageManager(kind))
                }
            }
            action == "toggle_wheel_labels" -> {
                val v = !_appState.value.showWheelLabels
                store.showWheelLabels = v
                _appState.update { it.copy(showWheelLabels = v) }
                refreshItems()
                showToast(if (v) "轮盘标识已显示" else "轮盘标识已隐藏")
            }
            action == "import_manager" -> openImportManager()
            action == "guide" -> pushScreen(IpodScreen.Guide())
            action == "home_title_screen" -> pushScreen(IpodScreen.HomeTitleEdit())
            action == "search" -> pushScreen(IpodScreen.Search())
            action == "recent" -> pushScreen(IpodScreen.Recent())
            action == "local" -> pushScreen(IpodScreen.Local())
            action == "playlists" -> pushScreen(IpodScreen.Playlists())
            action == "settings" -> pushScreen(IpodScreen.Settings())
            action == "shuffle_all" -> shuffleAll()
            action == "nowplaying" -> openNowPlaying()
            action == "imported_playlists" -> openImportManager()
            action == "open_import_manager" -> openImportManager()
            action == "toggle_apple_live" -> {
                val v = !appleProvider.isFilterLive()
                appleProvider.setFilterLive(v)
                refreshItems()
                showToast("Apple 现场版过滤" + if (v) "已开启" else "已关闭")
                val top = topView()
                if (top is IpodScreen.Search && top.query.isNotBlank()) launchSearch(top.query)
            }
            action.startsWith("provider:") -> {
                val key = action.removePrefix("provider:")
                if (key == ProviderId.APPLE.key && !APPLE_FEATURE_ENABLED) showToast("Apple Music 已暂时关闭")
                else pushScreen(IpodScreen.Provider(key))
            }
            action.startsWith("playlists_platform:") -> {
                val key = action.removePrefix("playlists_platform:")
                pushScreen(IpodScreen.PlaylistList(key))
                loadPlaylists(key)
            }
            action.startsWith("playlist_open:") -> {
                val rest = action.removePrefix("playlist_open:")
                val sep = rest.indexOf(':')
                if (sep > 0) {
                    val key = rest.substring(0, sep)
                    val id = rest.substring(sep + 1)
                    val title = _appState.value.playlists.firstOrNull { it.id == id }?.title ?: "歌单"
                    pushScreen(IpodScreen.PlaylistDetail(key, id, title))
                    loadPlaylistTracks(key, id)
                }
            }
            action.startsWith("album_open:") -> {
                val rest = action.removePrefix("album_open:")
                val sep = rest.indexOf(':')
                if (sep > 0) {
                    val key = rest.substring(0, sep)
                    val id = rest.substring(sep + 1)
                    val album = knownAlbums["$key:$id"]
                    if (album != null) openAlbum(album) else showToast("专辑信息已失效，请重新搜索")
                }
            }
            action.startsWith("artist_open:") -> {
                val rest = action.removePrefix("artist_open:")
                val sep = rest.indexOf(':')
                if (sep > 0) {
                    val key = rest.substring(0, sep)
                    val id = rest.substring(sep + 1)
                    val artist = knownArtists["$key:$id"]
                    if (artist != null) openArtist(artist) else showToast("歌手信息已失效，请重新搜索")
                }
            }
            action.startsWith("toggle_provider:") -> {
                val key = action.removePrefix("toggle_provider:")
                val p = ProviderId.values().firstOrNull { it.key == key } ?: return
                val nv = !(_appState.value.providerEnabled[key] ?: true)
                _appState.update { it.copy(providerEnabled = it.providerEnabled + (key to nv)) }
                store.setEnabled(key, nv)
                refreshItems()
                showToast("${p.label}" + if (nv) "已开启" else "已关闭")
            }
            action.startsWith("open_web_login:") -> {
                val key = action.removePrefix("open_web_login:")
                if (ProviderId.values().any { it.key == key }) {
                    _appState.update { it.copy(webLoginProviderKey = key) }
                }
            }
            action.startsWith("open_login:") -> openLoginUrl(action.removePrefix("open_login:"))
            action.startsWith("save_cookie:") -> {
                val key = action.removePrefix("save_cookie:")
                val draft = (_appState.value.cookieDrafts[key] ?: "").trim()
                _appState.update { it.copy(cookieDrafts = it.cookieDrafts + (key to draft)) }
                store.setCookie(key, draft)
                showToast("Cookie 已保存")
            }
            action.startsWith("clear_cookie:") -> {
                val key = action.removePrefix("clear_cookie:")
                _appState.update { it.copy(cookieDrafts = it.cookieDrafts + (key to "")) }
                store.setCookie(key, "")
                clearWebViewCookiesFor(key)
                showToast("已清除该平台 Cookie")
            }
            action == "request_audio_permission" ->
                _appState.update { it.copy(requestAudioPermissionSeq = it.requestAudioPermissionSeq + 1L) }
            action == "reload_local" -> loadLocal()
            action == "apple_open_app" -> openAppleMusicApp()
            action == "apple_reload_local" -> loadAppleLocal(true)
            action == "appearance" -> pushScreen(IpodScreen.Appearance())
            action == "repeat_screen" -> pushScreen(IpodScreen.Repeat())
            action == "lyric_size_screen" -> pushScreen(IpodScreen.LyricSize())
            action == "lyric_mode_screen" -> pushScreen(IpodScreen.LyricMode())
            action == "lyric_translation_screen" -> pushScreen(IpodScreen.LyricTranslation())
            action == "lyric_translation_size_screen" -> pushScreen(IpodScreen.LyricTranslationSize())
            action == "mobile_data_screen" -> pushScreen(IpodScreen.MobileData())
            action == "mobile_data_quality_screen" -> pushScreen(IpodScreen.MobileDataQuality())
            action == "performance_screen" -> pushScreen(IpodScreen.Performance())
            action == "frame_rate_screen" -> pushScreen(IpodScreen.FrameRate())
            action == "quality_screen" -> pushScreen(IpodScreen.Quality())
            action.startsWith("lyric_size:") -> {
                val size = action.removePrefix("lyric_size:").toIntOrNull()?.coerceIn(14, 40) ?: return
                _appState.update { it.copy(lyricFontSize = size) }
                store.lyricFontSize = size
                refreshItems()
                showToast("歌词字号 $size")
            }
            action.startsWith("lyric_mode:") -> setLyricMode(action.removePrefix("lyric_mode:"))
            action == "toggle_lyric_translation" -> {
                val v = !_appState.value.lyricTranslation
                _appState.update { it.copy(lyricTranslation = v) }
                store.lyricTranslation = v
                refreshItems()
                showToast(if (v) "歌词翻译已开启" else "歌词翻译已关闭")
            }
            action == "toggle_lyric_romanization" -> {
                val v = !_appState.value.lyricRomanization
                _appState.update { it.copy(lyricRomanization = v) }
                store.lyricRomanization = v
                refreshItems()
                showToast(if (v) "罗马音已开启" else "罗马音已关闭")
            }
            action.startsWith("lyric_extra_size:") -> {
                val size = action.removePrefix("lyric_extra_size:").toIntOrNull()
                    ?.coerceIn(LYRIC_EXTRA_FONT_MIN, LYRIC_EXTRA_FONT_MAX) ?: return
                _appState.update { it.copy(lyricExtraFontSize = size) }
                store.lyricExtraFontSize = size
                refreshItems()
                showToast("翻译字号 $size")
            }
            action == "toggle_mobile_data_auto_quality" -> {
                val v = !_appState.value.mobileDataAutoQuality
                _appState.update { it.copy(mobileDataAutoQuality = v) }
                store.mobileDataAutoQuality = v
                refreshItems()
                showToast(if (v) "移动数据自动省流已开启" else "移动数据自动省流已关闭")
            }
            action.startsWith("mobile_data_quality:") -> {
                val q = action.removePrefix("mobile_data_quality:")
                if (q !in MOBILE_DATA_QUALITY_OPTIONS) return
                _appState.update { it.copy(mobileDataQuality = q) }
                store.mobileDataQuality = q
                refreshItems()
                showToast("移动数据音质：${qualityLabel(q)}")
            }
            action == "toggle_low_performance" -> {
                val v = !_appState.value.lowPerformance
                _appState.update { it.copy(lowPerformance = v) }
                store.lowPerformance = v
                refreshItems()
                showToast(if (v) "低性能模式已开启" else "低性能模式已关闭")
            }
            action.startsWith("frame_rate:") -> {
                val cap = action.removePrefix("frame_rate:").toIntOrNull() ?: return
                if (cap !in FRAME_RATE_OPTIONS) return
                _appState.update { it.copy(frameRateCap = cap) }
                store.frameRateCap = cap
                refreshItems()
                showToast(if (cap == 0) "帧率：跟随系统" else "帧率上限：$cap fps")
            }
            action.startsWith("quality:") -> {
                setQuality(action.removePrefix("quality:"))
                if (_appState.value.stack.lastOrNull() is IpodScreen.Quality) onBack()
            }
            action == "about" -> pushScreen(IpodScreen.About())
            action == "back" -> onBack()
            action == "toggle_lyrics_blur" -> {
                val v = !_appState.value.lyricsBlurBackground
                _appState.update { it.copy(lyricsBlurBackground = v) }
                store.lyricsBlurBackground = v
                refreshItems()
                showToast("歌词模糊背景" + if (v) "已开启" else "已关闭")
            }
            action == "toggle_player_strip" -> {
                val v = !_appState.value.showNowPlayingStrip
                _appState.update { it.copy(showNowPlayingStrip = v) }
                store.showNowPlayingStrip = v
                showToast("播放状态栏：" + if (v) "开启" else "关闭")
            }
            action == "toggle_status" -> {
                val v = !_appState.value.statusBar
                _appState.update { it.copy(statusBar = v) }
                store.statusBar = v
                refreshItems()
            }
            action == "toggle_haptics" -> {
                val v = !_appState.value.haptics
                _appState.update { it.copy(haptics = v) }
                store.haptics = v
                refreshItems()
            }
            action == "toggle_touch" -> {
                val v = !_appState.value.touch
                _appState.update { it.copy(touch = v) }
                store.touch = v
                refreshItems()
            }
            action == "toggle_shuffle" -> {
                val v = !_playback.value.shuffle
                _playback.update { it.copy(shuffle = v) }
                store.shuffle = v
                refreshItems()
            }
            action == "clear_recent" -> {
                recentTracks.clear()
                store.recentJson = "[]"
                refreshItems()
                showToast("最近播放已清空")
            }
            action.startsWith("theme:") -> {
                val m = enumOrDefault(action.removePrefix("theme:"), ThemeMode.SYSTEM)
                _appState.update { it.copy(themeMode = m) }
                store.themeMode = m.name
                refreshItems()
            }
            action.startsWith("repeat:") -> {
                val m = enumOrDefault(action.removePrefix("repeat:"), RepeatMode.OFF)
                _playback.update { it.copy(repeat = m) }
                store.repeatMode = m.name
                refreshItems()
            }
        }
    }

    private fun openNowPlaying() {
        var cur = _playback.value.current
        if (cur == null) {
            val t = recentTracks.firstOrNull() ?: _appState.value.localTracks.firstOrNull() ?: run {
                showToast("还没有播放记录")
                return
            }
            cur = t
            _playback.update {
                it.copy(
                    current = t,
                    durationMs = t.durationSec * 1000L,
                    queue = recentTracks.ifEmpty { listOf(t) },
                    queueIndex = recentTracks.indexOf(t).coerceAtLeast(0)
                )
            }
        }
        pushScreen(IpodScreen.NowPlaying())
    }

    fun openNowPlayingFromStrip() {
        if (topView() is IpodScreen.NowPlaying) return
        openNowPlaying()
    }

    fun itemsFor(screen: IpodScreen): List<MenuItem> = buildItems(screen, _appState.value)

    private fun searchStatusLine(statuses: Map<String, String>): String =
        ProviderId.values().mapNotNull { pid ->
            val s = statuses[pid.key] ?: return@mapNotNull null
            "${pid.label} $s"
        }.joinToString(" · ")

    private fun buildItems(screen: IpodScreen, app: AppState): List<MenuItem> {
        val pb = _playback.value
        return when (screen) {
            is IpodScreen.Main -> listOf(
                MenuItem("搜索", action = "search", chevron = true),
                MenuItem("最近播放", action = "recent", chevron = true),
                MenuItem("本地音乐", action = "local", chevron = true),
                MenuItem("歌单", action = "playlists", chevron = true),
                MenuItem("设置", action = "settings", chevron = true),
                MenuItem("随机播放", action = "shuffle_all"),
                MenuItem("正在播放", action = "nowplaying")
            )

            is IpodScreen.Search -> when {
                screen.query.isBlank() -> emptyList()
                else -> {
                    val hasAny = app.searchResults.isNotEmpty() || app.searchAlbums.isNotEmpty() || app.searchArtists.isNotEmpty()
                    val statusLine = searchStatusLine(app.searchStatuses)
                    if (app.searchLoading && !hasAny) {
                        listOf(MenuItem("搜索中…", subtitle = statusLine.takeIf { it.isNotBlank() }))
                    } else if (!hasAny) {
                        val list = ArrayList<MenuItem>()
                        list.add(MenuItem("没有找到结果"))
                        if (statusLine.isNotBlank()) list.add(MenuItem("来源状态", subtitle = statusLine))
                        list
                    } else {
                        val list = ArrayList<MenuItem>()
                        app.searchResults.forEach { list.add(trackItem(it)) }
                        app.searchAlbums.forEach { a ->
                            list.add(
                                MenuItem(
                                    a.title,
                                    subtitle = "专辑 · ${a.provider.label} · ${a.artist}",
                                    action = "album_open:${a.provider.key}:${a.id}",
                                    imageUrl = a.artUrl,
                                    chevron = true
                                )
                            )
                        }
                        app.searchArtists.forEach { a ->
                            list.add(
                                MenuItem(
                                    a.name,
                                    subtitle = "歌手 · ${a.provider.label}",
                                    action = "artist_open:${a.provider.key}:${a.id}",
                                    imageUrl = a.artUrl,
                                    chevron = true
                                )
                            )
                        }
                        val partialFail = app.searchStatuses.values.any {
                            it.contains("失败") || it.contains("超时")
                        }
                        if (partialFail && statusLine.isNotBlank()) {
                            list.add(MenuItem("部分来源失败", subtitle = statusLine))
                        }
                        list
                    }
                }
            }

            is IpodScreen.Recent ->
                if (recentTracks.isEmpty()) listOf(MenuItem("暂无最近播放"))
                else recentTracks.map { trackItem(it) } + MenuItem("清空最近播放", action = "clear_recent")

            is IpodScreen.Local -> when {
                app.localLoading -> listOf(MenuItem("正在扫描本地音乐…"))
                !app.audioPermissionGranted -> listOf(
                    MenuItem("授予音频权限", action = "request_audio_permission"),
                    MenuItem("重新扫描", action = "reload_local")
                )
                else -> listOf(MenuItem("重新扫描本地音乐", action = "reload_local")) +
                    if (app.localTracks.isEmpty()) listOf(MenuItem("没有找到本地音乐"))
                    else app.localTracks.map { trackItem(it) }
            }

            is IpodScreen.Playlists -> ProviderId.values().filter { it != ProviderId.APPLE || APPLE_FEATURE_ENABLED }.map { pid ->
                if (pid == ProviderId.KUGOU) {
                    MenuItem(pid.label, subtitle = "个人歌单 / 公开歌单（需先登录酷狗）", action = "playlists_platform:${pid.key}", chevron = true)
                } else {
                    MenuItem(
                        pid.label,
                        subtitle = when (pid) {
                            ProviderId.LOCAL -> "本地音乐"
                            ProviderId.APPLE -> "Apple Music 本机资料库"
                            else -> "个人歌单 / 推荐歌单（失败不再冒充）"
                        },
                        action = "playlists_platform:${pid.key}",
                        chevron = true
                    )
                }
            } + listOf(
                MenuItem(
                    "导入歌单",
                    subtitle = "导入与管理 M3U / JSON / CSV / 公开链接 · 已导入 ${app.importedPlaylistCount} 个",
                    action = "import_manager",
                    chevron = true
                )
            )
            is IpodScreen.PlaylistList -> when {
                screen.providerKey == "imported" -> when {
                    app.playlistsLoading -> listOf(MenuItem("正在加载导入歌单…"))
                    app.playlists.isEmpty() -> listOf(
                        MenuItem("暂无导入歌单", subtitle = "去“管理导入歌单”添加"),
                        MenuItem("打开导入管理", action = "open_import_manager", chevron = true)
                    )
                    else -> app.playlists.map { p ->
                        MenuItem(
                            p.title,
                            p.subtitle.ifBlank { "导入歌单" },
                            imageUrl = p.artUrl,
                            action = "playlist_open:imported:${p.id}",
                            chevron = true
                        )
                    } + MenuItem("管理导入歌单", action = "open_import_manager", chevron = true)
                }
                app.playlistsLoading -> listOf(MenuItem("正在加载歌单…"))
                app.playlists.isEmpty() -> listOf(
                    MenuItem("暂无歌单", subtitle = "可能需要先在设置中登录该平台")
                )
                else -> app.playlists.map { p ->
                    MenuItem(
                        p.title,
                        p.subtitle.ifBlank { "歌单" },
                        imageUrl = p.artUrl,
                        action = "playlist_open:${screen.providerKey}:${p.id}",
                        chevron = true
                    )
                }
            }

            is IpodScreen.PlaylistDetail -> when {
                app.playlistTracksLoading -> listOf(MenuItem("正在加载歌曲…"))
                app.playlistTracks.isEmpty() -> listOf(MenuItem("歌单为空"))
                else -> app.playlistTracks.map { trackItem(it) }
            }

            is IpodScreen.Album -> when {
                app.collectionLoading -> listOf(MenuItem("正在加载专辑…"))
                app.collectionTracks.isEmpty() -> listOf(MenuItem("专辑为空或加载失败"))
                else -> app.collectionTracks.map { trackItem(it) }
            }

            is IpodScreen.Artist -> when {
                app.collectionLoading -> listOf(MenuItem("正在加载歌手…"))
                app.collectionTracks.isEmpty() -> listOf(MenuItem("歌手歌曲为空或加载失败"))
                else -> app.collectionTracks.map { trackItem(it) }
            }

            is IpodScreen.Settings -> listOf(
                MenuItem("登录", subtitle = "平台登录 / 本地音乐 / 登录向导", action = "login_screen", chevron = true),
                MenuItem("播放页", subtitle = "重复模式 / 歌词 / 封面倒影", action = "playback_screen", chevron = true),
                MenuItem("外观", value = themeLabel(app.themeMode), action = "appearance", chevron = true),
                MenuItem("移动数据", subtitle = "自动省流 / 移动网络音质", value = if (app.onMobileData) "移动数据" else "Wi-Fi", action = "mobile_data_screen", chevron = true),
                MenuItem("性能", subtitle = "低性能模式 / 帧率上限 / 后台省电", value = if (app.lowPerformance) "低性能" else "标准", action = "performance_screen", chevron = true),
                MenuItem("触觉反馈", value = if (app.haptics) "开启" else "关闭", action = "toggle_haptics"),
                MenuItem("触摸屏", value = if (app.touch) "开启" else "关闭", action = "toggle_touch"),
                MenuItem("清除最近播放", action = "clear_recent"),
                MenuItem("关于", action = "about", chevron = true)
            )
            is IpodScreen.Login -> {
                fun row(pid: ProviderId, desc: String) = MenuItem(
                    pid.label,
                    desc,
                    if (app.providerEnabled[pid.key] == true) "开启" else "关闭",
                    true,
                    false,
                    null,
                    "phone_login:${pid.key}"
                )
                listOf(
                    row(ProviderId.NETEASE, "Cookie " + if ((app.cookieDrafts["netease"] ?: "").isBlank()) "未填写" else "已填写"),
                    row(ProviderId.QQ, "Cookie " + if ((app.cookieDrafts["qq"] ?: "").isBlank()) "未填写" else "已填写"),
                    row(ProviderId.KUGOU, "Cookie " + if ((app.cookieDrafts["kugou"] ?: "").isBlank()) "未填写" else "已填写")
                ) + (
                    if (APPLE_FEATURE_ENABLED) listOf(
                        row(ProviderId.APPLE, (if (app.appleInstalled) "已安装" else "未安装") + " · 本机 ${app.appleLocalCount} 首")
                    ) else emptyList<MenuItem>()
                ) + listOf(
                    row(ProviderId.LOCAL, "当前 ${app.localTracks.size} 首"),
                    MenuItem("登录向导", subtitle = "再次查看首次登录提示", action = "show_guide", chevron = true)
                )
            }
            is IpodScreen.Provider -> {
                val pid = ProviderId.values().firstOrNull { it.key == screen.providerKey } ?: ProviderId.NETEASE
                val items = ArrayList<MenuItem>()
                items.add(
                    MenuItem(
                        "启用",
                        value = if (app.providerEnabled[pid.key] == true) "开启" else "关闭",
                        action = "toggle_provider:${pid.key}"
                    )
                )
                when (pid) {
                    ProviderId.NETEASE, ProviderId.QQ, ProviderId.KUGOU -> {
                        items.add(
                            MenuItem(
                                "内置登录页（推荐）",
                                subtitle = "在应用内网页登录，自动保存 Cookie",
                                action = "open_web_login:${pid.key}",
                                chevron = true
                            )
                        )
                        items.add(
                            MenuItem(
                                "用浏览器登录",
                                subtitle = "登录后手动复制 Cookie",
                                action = "open_login:${pid.key}",
                                chevron = true
                            )
                        )
                        items.add(MenuItem("保存 Cookie", action = "save_cookie:${pid.key}"))
                        items.add(MenuItem("清除 Cookie", action = "clear_cookie:${pid.key}"))
                    }
                    ProviderId.LOCAL -> {
                        items.add(MenuItem("授予音频权限并扫描", action = "request_audio_permission"))
                        items.add(MenuItem("重新扫描本地音乐", action = "reload_local"))
                        items.add(MenuItem("已扫描", value = "${app.localTracks.size} 首"))
                    }
                    ProviderId.APPLE -> {
                        items.add(
                            MenuItem(
                                "打开 Apple Music",
                                subtitle = if (app.appleInstalled) "已安装，可登录账号" else "未安装官方 App",
                                action = "apple_open_app",
                                chevron = true
                            )
                        )
                        items.add(
                            MenuItem(
                                "读取本机内容",
                                subtitle = "本机 ${app.appleLocalCount} 首" + if (app.appleLocalLoading) " · 读取中" else "",
                                action = "apple_reload_local"
                            )
                        )
                        items.add(MenuItem("授予音频权限并读取", action = "request_audio_permission"))
                        items.add(
                            MenuItem(
                                "过滤现场版",
                                value = if (appleProvider.isFilterLive()) "开启" else "关闭",
                                action = "toggle_apple_live"
                            )
                        )
                    }
                }
                items.add(MenuItem("返回", action = "back"))
                items
            }

            is IpodScreen.ThemeColors -> ThemeMode.values().map { mode ->
                MenuItem(themeLabel(mode), action = "theme:${mode.name}", check = app.themeMode == mode)
            }
            is IpodScreen.Appearance -> {
                val list = ArrayList<MenuItem>()
                list.add(MenuItem("配色", value = themeLabel(app.themeMode), action = "theme_colors", chevron = true))
                list.add(MenuItem("系统状态栏", subtitle = "隐藏后全屏显示 iPod 界面", value = if (app.statusBar) "隐藏" else "显示", action = "toggle_status"))
                list.add(MenuItem("播放状态栏", subtitle = "屏幕下方的正在播放条", value = if (app.showNowPlayingStrip) "显示" else "隐藏", action = "toggle_player_strip"))
                list.add(MenuItem("显示轮盘标识", subtitle = "MENU 与上一首/下一首/播放图标", value = if (app.showWheelLabels) "开启" else "关闭", action = "toggle_wheel_labels"))
                list.add(MenuItem("首页标题", value = app.homeTitle, action = "home_title_screen", chevron = true))
                val coverCount = CustomImageStore.count(getApplication(), CustomImageStore.COVER)
                val bgCount = CustomImageStore.count(getApplication(), CustomImageStore.BACKGROUND)
                val stickerCount = CustomImageStore.count(getApplication(), CustomImageStore.STICKER)
                list.add(MenuItem("歌曲封面图片", subtitle = "$coverCount 张 · 无封面时随机使用", action = "image_manager:${CustomImageStore.COVER}", chevron = true))
                list.add(MenuItem("桌面背景图片", subtitle = "$bgCount 张 · 启动/修改后随机使用", action = "image_manager:${CustomImageStore.BACKGROUND}", chevron = true))
                list.add(MenuItem("iPod 贴纸", subtitle = "$stickerCount 张 · 自动贴在机身角落", action = "image_manager:${CustomImageStore.STICKER}", chevron = true))
                list
            }
            is IpodScreen.Playback -> listOf(
                MenuItem("重复", value = repeatLabel(pb.repeat), action = "repeat_screen", chevron = true),
                MenuItem("歌词模式", value = lyricModeLabel(app.lyricMode), action = "lyric_mode_screen", chevron = true),
                MenuItem("歌词字号", value = "${lyricSizeLabel(app.lyricFontSize)} · ${app.lyricFontSize}sp", action = "lyric_size_screen", chevron = true),
                MenuItem("歌词翻译", subtitle = "翻译与罗马音小字", value = lyricExtrasLabel(app), action = "lyric_translation_screen", chevron = true),
                MenuItem("歌词模糊背景", value = if (app.lyricsBlurBackground) "开启" else "关闭", action = "toggle_lyrics_blur"),
                MenuItem("封面倒影", value = if (app.coverReflection) "开启" else "关闭", action = "toggle_cover_reflection"),
                MenuItem("封面布局", value = if (app.coverLayout == "horizontal") "左右" else "上下", action = "toggle_cover_layout")
            )
            is IpodScreen.Repeat -> listOf(
                MenuItem("关闭", action = "repeat:OFF", check = pb.repeat == RepeatMode.OFF),
                MenuItem("单曲", action = "repeat:ONE", check = pb.repeat == RepeatMode.ONE),
                MenuItem("全部", action = "repeat:ALL", check = pb.repeat == RepeatMode.ALL)
            )

            is IpodScreen.Lyrics -> listOf(
                MenuItem("歌词模式", value = lyricModeLabel(app.lyricMode), action = "lyric_mode_screen", chevron = true),
                MenuItem("歌词字号", value = "${lyricSizeLabel(app.lyricFontSize)} · ${app.lyricFontSize}sp", action = "lyric_size_screen", chevron = true),
                MenuItem("歌词模糊背景", value = if (app.lyricsBlurBackground) "开启" else "关闭", action = "toggle_lyrics_blur")
            )
            is IpodScreen.LyricSize -> listOf(16, 18, 20, 22, 24, 26, 28, 30, 32).map { size ->
                MenuItem(
                    "${lyricSizeLabel(size)} · ${size}sp",
                    action = "lyric_size:$size",
                    check = app.lyricFontSize == size
                )
            }
            is IpodScreen.LyricTranslation -> listOf(
                MenuItem(
                    "显示翻译",
                    subtitle = "歌词正文下方显示翻译小字",
                    value = if (app.lyricTranslation) "开启" else "关闭",
                    action = "toggle_lyric_translation"
                ),
                MenuItem(
                    "显示罗马音",
                    subtitle = "歌词正文下方显示罗马音小字",
                    value = if (app.lyricRomanization) "开启" else "关闭",
                    action = "toggle_lyric_romanization"
                ),
                MenuItem(
                    "翻译字号",
                    subtitle = "翻译与罗马音共用",
                    value = "${app.lyricExtraFontSize}sp",
                    action = "lyric_translation_size_screen",
                    chevron = true
                )
            )
            is IpodScreen.LyricTranslationSize -> (LYRIC_EXTRA_FONT_MIN..LYRIC_EXTRA_FONT_MAX).map { size ->
                MenuItem(
                    if (size == LYRIC_EXTRA_FONT_DEFAULT) "${size}sp · 默认" else "${size}sp",
                    action = "lyric_extra_size:$size",
                    check = app.lyricExtraFontSize == size
                )
            }
            is IpodScreen.MobileData -> listOf(
                MenuItem("当前网络", value = if (app.onMobileData) "移动数据" else "Wi-Fi / 其他"),
                MenuItem(
                    "自动省流",
                    subtitle = "移动数据下，未缓存的在线歌曲自动使用右侧音质",
                    value = if (app.mobileDataAutoQuality) "开启" else "关闭",
                    action = "toggle_mobile_data_auto_quality"
                ),
                MenuItem(
                    "移动数据音质",
                    subtitle = "仅移动数据生效，不会高于当前音质；不打断正在播放的歌曲",
                    value = qualityLabel(app.mobileDataQuality),
                    action = "mobile_data_quality_screen",
                    chevron = true
                ),
                MenuItem("已自动启用", subtitle = "封面磁盘缓存、歌词内存缓存与重复请求合并，减少重复下载")
            )
            is IpodScreen.MobileDataQuality -> listOf(
                QualityOption("standard", "标准", "128k · 最省流量"),
                QualityOption("high", "高品", "320k · 音质与流量均衡"),
                QualityOption("lossless", "无损", "FLAC · 音质优先")
            ).map { q ->
                MenuItem(
                    q.label,
                    subtitle = q.desc,
                    action = "mobile_data_quality:${q.key}",
                    check = app.mobileDataQuality == q.key
                )
            }
            is IpodScreen.Performance -> listOf(
                MenuItem(
                    "低性能模式",
                    subtitle = "关闭模糊背景、封面倒影、装饰动效与跑马灯，保留全部播放、歌词、搜索、歌单与设置功能",
                    value = if (app.lowPerformance) "开启" else "关闭",
                    action = "toggle_low_performance"
                ),
                MenuItem(
                    "帧率上限",
                    subtitle = "按设备支持的显示模式限帧，减少发热与耗电",
                    value = frameRateLabel(effectiveFrameRateCap(app)),
                    action = "frame_rate_screen",
                    chevron = true
                ),
                MenuItem(
                    "后台省电",
                    subtitle = "退到后台自动暂停进度刷新、模糊背景、倒影与装饰动画，仅保留播放",
                    value = "自动"
                )
            )
            is IpodScreen.FrameRate -> FRAME_RATE_OPTIONS.map { cap ->
                MenuItem(
                    frameRateLabel(cap),
                    subtitle = when (cap) {
                        0 -> if (app.lowPerformance) "跟随系统；低性能模式下按 60 fps 执行" else "不主动限制，由系统决定"
                        30 -> "最省电，适合只求流畅可用"
                        45 -> "省电与顺滑之间的折中"
                        60 -> "推荐，流畅且比高刷省电"
                        90 -> "适合 90Hz 及以上屏幕"
                        else -> "适合 120Hz 屏幕"
                    },
                    action = "frame_rate:$cap",
                    check = app.frameRateCap == cap
                )
            }

            is IpodScreen.LyricMode -> listOf(
                MenuItem("无歌词", subtitle = "正在播放页不显示歌词", action = "lyric_mode:none", check = app.lyricMode == "none"),
                MenuItem("逐行", subtitle = "当前行整行高亮", action = "lyric_mode:line", check = app.lyricMode == "line"),
                MenuItem("逐字", subtitle = "按真实逐字时间戳平滑高亮", action = "lyric_mode:word", check = app.lyricMode == "word")
            )

            is IpodScreen.PlaylistPicker -> {
                when {
                    app.pickerLoading -> listOf(MenuItem("加载中…", subtitle = "正在读取歌单"))
                    app.pickerPlaylists.isEmpty() -> listOf(MenuItem("没有可用歌单", subtitle = "请确认已登录该平台并创建歌单"))
                    else -> app.pickerPlaylists.map { p ->
                        MenuItem(p.title, subtitle = p.subtitle, action = "picker_pick:${p.id}")
                    }
                }
            }
            is IpodScreen.PhoneLogin -> emptyList()
            is IpodScreen.EmbeddedLogin -> emptyList()
            is IpodScreen.Quality -> {
                val cur = pb.current
                if (cur == null) listOf(MenuItem("请先播放一首歌", subtitle = "音质按正在播放的来源显示"))
                else {
                    val opts = qualityOptionsFor(cur.provider)
                    if (opts.isEmpty()) listOf(
                        MenuItem("当前来源：${cur.provider.label}", subtitle = "该来源使用原文件，不支持音质切换")
                    ) else listOf(
                        MenuItem("当前来源：${cur.provider.label}", subtitle = "选择后会按当前进度重新加载")
                    ) + opts.map { q ->
                        MenuItem(q.label, q.desc, action = "quality:${q.key}", check = app.audioQuality == q.key)
                    }
                }
            }

            is IpodScreen.About -> listOf(
                MenuItem("关于作者", value = "Waran with deepseek"),
                MenuItem("版本", value = "v$APP_VERSION"),
                MenuItem("打赏渠道", subtitle = "微信赞赏码 · 爱发电", action = "donate_section"),
                MenuItem("操作指南", subtitle = "转盘、歌词、搜索、导入等使用说明", action = "guide", chevron = true),
                MenuItem("W's pod", subtitle = "iPod 风格音乐播放器 · 真实音源直连 + 本地音乐 + 专辑封面"),
                MenuItem("网易云 / QQ / 酷狗", subtitle = "QQ 双搜索通道；酷狗多域名与字段兼容；失败会显示来源状态"),
                MenuItem("Apple Music", subtitle = if (APPLE_FEATURE_ENABLED) "iTunes 歌曲/专辑/歌手搜索 + 30 秒官方预览 + 默认过滤现场版" else "暂已关闭（代码保留，后续可启用）"),
                MenuItem("歌单导入", subtitle = "M3U / JSON / CSV / 网易云、QQ、酷狗公开链接；本地管理页导入与删除"),
                MenuItem("歌单", subtitle = "首页 → 歌单 → 导入歌单 / 各平台"),
                MenuItem("专辑 / 歌手", subtitle = "搜索结果与单曲放在一起；播放页点击专辑名 / 歌手名可进入"),
                MenuItem("歌词", subtitle = "点击封面进入歌词；点击歌词跳转进度；轮盘旋转滚动歌词"),
                MenuItem("架构", subtitle = "MusicProviderRegistry + ProviderCapabilities + PlaybackRouter + ProviderDiagnostics"),
                MenuItem("数据说明", subtitle = "不内置任何媒体资源，不调用未授权接口，不伪造平台签名")
            )


            is IpodScreen.ImageManager -> emptyList()

            is IpodScreen.LoginGuide -> listOf(
                MenuItem("网易云登录", subtitle = "打开网易云登录页，登录后可搜索 / 播放 / 收藏", action = "guide_login:netease", chevron = true),
                MenuItem("QQ 音乐登录", subtitle = "打开 QQ 音乐登录页，登录后可搜索 / 播放 / 收藏", action = "guide_login:qq", chevron = true),
                MenuItem("酷狗登录", subtitle = "打开酷狗登录页，登录后可搜索 / 播放 / 收藏", action = "guide_login:kugou", chevron = true),
                MenuItem("不再提示", value = if (app.guideNeverShow) "开启" else "关闭", action = "guide_toggle_never"),
                MenuItem("稍后再说", subtitle = "关闭引导，进入 W's pod", action = "guide_dismiss")
            )
            is IpodScreen.NowPlaying -> emptyList()
            is IpodScreen.ImportManager -> emptyList()
            is IpodScreen.HomeTitleEdit -> emptyList()
            is IpodScreen.Guide -> listOf(
                MenuItem("转盘上下活动", subtitle = "在列表中移动选中项；在正在播放页调节进度或滚动歌词"),
                MenuItem("中间键", subtitle = "确认 / 播放暂停 / 进入正在播放"),
                MenuItem("MENU 键", subtitle = "返回上一级；主界面按 MENU 进入设置"),
                MenuItem("上一曲 / 下一曲", subtitle = "切换歌曲；播放键可暂停和继续"),
                MenuItem("正在播放", subtitle = "点击封面进入歌词；点击歌词跳转到对应进度；顶部按钮切换封面/歌词与音质"),
                MenuItem("专辑 / 歌手", subtitle = "搜索结果中直接显示；正在播放页点击专辑名或歌手名进入"),
                MenuItem("歌单导入", subtitle = "首页 → 歌单 → 导入歌单；支持 M3U / JSON / CSV、网易云/QQ/酷狗公开歌单链接、Apple 专辑/单曲、音频直链"),
                MenuItem("酷狗歌单", subtitle = "个人歌单需登录酷狗后读取；公开歌单可用导入歌单"),
                MenuItem("搜索来源", subtitle = "搜索页顶部可切换全部或单一来源；失败时列表底部显示来源状态"),
                MenuItem("歌词", subtitle = "设置中可切换无歌词 / 逐行 / 逐字，并调整字号与模糊背景"),
                MenuItem("Apple Music", subtitle = "iTunes 搜索，可播放 30 秒官方预览；设置里可开关现场版过滤"),
                MenuItem("VIP 标识", subtitle = "列表时长旁的蓝色 V 表示该平台标记为付费/VIP 的歌曲"),
                MenuItem("首页标题", subtitle = "设置 → 首页标题，可修改主界面顶部文字")
            )
        }
    }

    private fun trackItem(track: Track): MenuItem {
        val baseSub = if (track.redirectOnly) "${track.provider.label} · 需在官方 App 播放"
        else "${track.provider.label} · ${track.artist} · ${track.album}"
        val sub = if (!track.redirectOnly && track.contentUri?.startsWith("http") == true) "$baseSub · 预览" else baseSub
        return MenuItem(
            track.title,
            sub,
            if (track.redirectOnly) "↗" else formatTimeSec(track.durationSec),
            trackId = track.key,
            imageUrl = track.artUrl,
            vip = track.vip
        )
    }

    private fun lyricSizeLabel(size: Int) = when {
        size <= 18 -> "小"
        size <= 22 -> "标准"
        size <= 28 -> "大"
        else -> "特大"
    }

    private fun lyricExtrasLabel(app: AppState): String = when {
        app.lyricTranslation && app.lyricRomanization -> "翻译 + 罗马音"
        app.lyricTranslation -> "翻译"
        app.lyricRomanization -> "罗马音"
        else -> "关闭"
    }

    private fun themeLabel(m: ThemeMode) = when (m) {
        ThemeMode.SYSTEM -> "跟随系统"
        ThemeMode.WHITE -> "经典白"
        ThemeMode.BLACK -> "经典黑"
        ThemeMode.MINI_SILVER -> "iPod mini 银"
        ThemeMode.MINI_PINK -> "iPod mini 粉"
        ThemeMode.MINI_BLUE -> "iPod mini 蓝"
        ThemeMode.MINI_GREEN -> "iPod mini 绿"
        ThemeMode.MINI_GOLD -> "iPod mini 金"
        ThemeMode.NANO_PURPLE -> "iPod nano 紫"
        ThemeMode.NANO_RED -> "iPod nano 红"
        ThemeMode.CLASSIC_CLEAR -> "初代透明"
    }

    private fun repeatLabel(m: RepeatMode) = when (m) {
        RepeatMode.OFF -> "关闭"
        RepeatMode.ONE -> "单曲"
        RepeatMode.ALL -> "全部"
    }

    private fun topView(): IpodScreen? = _appState.value.stack.lastOrNull()

    private fun setSelection(index: Int) {
        val count = _appState.value.items.size
        if (count <= 0) return
        val safe = index.coerceIn(0, count - 1)
        updateTop { it.withSelection(safe) }
    }

    private fun moveSelection(delta: Int) {
        val app = _appState.value
        val count = app.items.size
        if (count <= 0) return
        val top = app.stack.lastOrNull() ?: return
        val next = ((top.sel + delta) % count + count) % count
        if (next != top.sel) updateTop { it.withSelection(next) }
    }

    private fun pushScreen(screen: IpodScreen) {
        _appState.update { it.copy(stack = it.stack + screen, navDirection = 1) }
        refreshItems()
    }

    private fun popScreen() {
        _appState.update { it.copy(stack = it.stack.dropLast(1), navDirection = -1) }
        refreshItems()
    }

    private fun updateTop(transform: (IpodScreen) -> IpodScreen) {
        _appState.update { app ->
            val s = app.stack
            if (s.isEmpty()) app else app.copy(stack = s.dropLast(1) + transform(s.last()))
        }
    }

    private fun refreshItems() {
        _appState.update { app ->
            val top = app.stack.lastOrNull() ?: return@update app
            val items = buildItems(top, app)
            val newTop = if (items.isEmpty()) top else top.withSelection(top.sel.coerceIn(0, items.lastIndex))
            app.copy(stack = app.stack.dropLast(1) + newTop, items = items)
        }
    }

    private fun IpodScreen.withSelection(sel: Int): IpodScreen = when (this) {
        is IpodScreen.Main -> copy(sel = sel)
        is IpodScreen.Search -> copy(sel = sel)
        is IpodScreen.Recent -> copy(sel = sel)
        is IpodScreen.Local -> copy(sel = sel)
        is IpodScreen.Playlists -> copy(sel = sel)
        is IpodScreen.PlaylistList -> copy(sel = sel)
        is IpodScreen.PlaylistDetail -> copy(sel = sel)
        is IpodScreen.Album -> copy(sel = sel)
        is IpodScreen.Artist -> copy(sel = sel)
        is IpodScreen.Settings -> copy(sel = sel)
        is IpodScreen.Provider -> copy(sel = sel)
        is IpodScreen.Appearance -> copy(sel = sel)
        is IpodScreen.Repeat -> copy(sel = sel)
        is IpodScreen.LyricSize -> copy(sel = sel)
        is IpodScreen.LyricMode -> copy(sel = sel)
        is IpodScreen.Lyrics -> copy(sel = sel)
        is IpodScreen.LyricTranslation -> copy(sel = sel)
        is IpodScreen.LyricTranslationSize -> copy(sel = sel)
        is IpodScreen.MobileData -> copy(sel = sel)
        is IpodScreen.MobileDataQuality -> copy(sel = sel)
        is IpodScreen.Performance -> copy(sel = sel)
        is IpodScreen.FrameRate -> copy(sel = sel)
        is IpodScreen.LoginGuide -> copy(sel = sel)
        is IpodScreen.PlaylistPicker -> copy(sel = sel)
        is IpodScreen.PhoneLogin -> copy(sel = sel)
        is IpodScreen.EmbeddedLogin -> copy(sel = sel)
        is IpodScreen.Login -> copy(sel = sel)
        is IpodScreen.Playback -> copy(sel = sel)
        is IpodScreen.ThemeColors -> copy(sel = sel)
        is IpodScreen.Quality -> copy(sel = sel)
        is IpodScreen.About -> copy(sel = sel)
        is IpodScreen.ImportManager -> copy(sel = sel)
        is IpodScreen.HomeTitleEdit -> copy(sel = sel)
        is IpodScreen.Guide -> copy(sel = sel)
        is IpodScreen.ImageManager -> copy(sel = sel)
        is IpodScreen.NowPlaying -> this
    }

    fun addCustomImages(kind: String, uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val added = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri -> CustomImageStore.importImage(getApplication(), kind, uri) }.size
            }
            refreshCustomImageState()
            showToast(if (added > 0) "已添加 $added 张图片" else "添加失败")
        }
    }
    private fun refreshCustomImageState() {
        val counts = CustomImageStore.counts(getApplication())
        _appState.update { it.copy(customImageVersion = it.customImageVersion + 1L, customImageCounts = counts) }
        refreshItems()
    }
    fun setGuideNeverShow(value: Boolean) {
        store.guideNeverShow = value
        _appState.update { it.copy(guideNeverShow = value) }
        refreshItems()
    }
    fun deleteCustomImage(kind: String, path: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { CustomImageStore.delete(getApplication(), kind, path) }
            refreshCustomImageState()
            showToast("已删除图片")
        }
    }
    private var loginGuidePrompted = false

    fun ensureLoginGuide() {
        if (loginGuidePrompted) return
        loginGuidePrompted = true
        val st = _appState.value
        if (!st.guideVisible) return
        if (st.stack.any { it is IpodScreen.LoginGuide }) return
        pushScreen(IpodScreen.LoginGuide())
    }
    fun dismissLoginGuide() {
        _appState.update { it.copy(guideVisible = false) }
        if (_appState.value.stack.lastOrNull() is IpodScreen.LoginGuide) popScreen()
        refreshItems()
    }
    fun openWebLoginFromGuide(key: String) {
        val topIsGuide = _appState.value.stack.lastOrNull() is IpodScreen.LoginGuide
        _appState.update { it.copy(guideVisible = false) }
        if (topIsGuide) popScreen()
        openPhoneLogin(key)
    }
    fun setStickerEditMode(value: Boolean) {
        _appState.update { it.copy(stickerEditMode = value) }
    }
private fun showToast(message: String) {
    if ((message.contains("已识别到") || message.contains("已扫描")) && message.contains("本地")) return
        _appState.update { it.copy(toast = message, toastSeq = it.toastSeq + 1L) }
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(value: String?, default: T): T =
        value?.let { runCatching { enumValueOf<T>(it) }.getOrNull() } ?: default

    override fun onCleared() {
        stopPositionUpdates()
        stopNetworkMonitor()
        searchJob?.cancel()
        lyricsJob?.cancel()
        lyricBrowseJob?.cancel()
        playlistsJob?.cancel()
        playlistTracksJob?.cancel()
        controller?.removeListener(playerListener)
        controller?.release()
        controller = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        store.volume = _playback.value.volume
        store.shuffle = _playback.value.shuffle
        store.repeatMode = _playback.value.repeat.name
        store.recentJson = encodeTracks(recentTracks)
        super.onCleared()
    }
    private var loginCountdownJob: Job? = null

    fun openPhoneLogin(providerKey: String) {
        loginCountdownJob?.cancel()
        _appState.update {
            it.copy(
                loginPhone = "", loginCode = "", loginCountdown = 0,
                loginSending = false, loginSubmitting = false, loginError = null
            )
        }
        pushScreen(IpodScreen.PhoneLogin(providerKey = providerKey))
    }

    fun updateLoginPhone(value: String) {
        _appState.update { it.copy(loginPhone = value.filter { ch -> ch.isDigit() }.take(11), loginError = null) }
    }

    fun updateLoginCode(value: String) {
        _appState.update { it.copy(loginCode = value.filter { ch -> ch.isDigit() }.take(6), loginError = null) }
    }

    private fun startLoginCountdown() {
        loginCountdownJob?.cancel()
        loginCountdownJob = viewModelScope.launch {
            for (sec in 60 downTo 1) {
                _appState.update { it.copy(loginCountdown = sec) }
                delay(1000L)
            }
            _appState.update { it.copy(loginCountdown = 0) }
        }
    }

    fun sendLoginCode(providerKey: String) {
        if (_appState.value.loginSending || _appState.value.loginCountdown > 0) return
        if (providerKey == ProviderId.QQ.key) {
            showToast("请在官方登录页完成登录")
            pushScreen(IpodScreen.EmbeddedLogin(providerKey = providerKey))
            return
        }
        val phone = _appState.value.loginPhone.trim()
        if (phone.length != 11) {
            _appState.update { it.copy(loginError = "请输入 11 位手机号") }
            showToast("请输入 11 位手机号")
            return
        }
        if (providerKey == ProviderId.KUGOU.key) {
            _appState.update { it.copy(loginSending = true, loginError = null) }
            viewModelScope.launch {
                val ck = try {
                    prepareKugouDeviceCookie()
                } catch (e: CancellationException) { throw e } catch (e: Exception) { cookieFor(ProviderId.KUGOU) }
                val res = try {
                    KugouProvider.sendSmsCode(phone, ck)
                } catch (e: CancellationException) { throw e } catch (e: Exception) { Pair(false, e.message ?: "发送失败") }
                _appState.update { it.copy(loginSending = false, loginError = if (res.first) null else res.second) }
                if (res.first) {
                    startLoginCountdown()
                    showToast("验证码已发送")
                } else {
                    showToast(res.second.ifBlank { "发送失败" })
                }
            }
            return
        }
        val pid = ProviderId.values().firstOrNull { it.key == providerKey } ?: ProviderId.NETEASE
        _appState.update { it.copy(loginSending = true, loginError = null) }
        viewModelScope.launch {
            val res = try {
                LoginApi.sendSms(providerKey, phone, cookieFor(pid))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LoginApiResult(false, e.message ?: "发送失败")
            }
            _appState.update { it.copy(loginSending = false, loginError = if (res.ok) null else res.message) }
            if (res.ok) {
                startLoginCountdown()
                showToast("验证码已发送")
            } else {
                showToast(res.message.ifBlank { "发送失败" })
                if (res.needsCaptcha) {
                    pushScreen(IpodScreen.EmbeddedLogin(providerKey = providerKey))
                }
            }
        }
    }

    fun submitPhoneLogin(providerKey: String) {
        if (_appState.value.loginSubmitting) return
        if (providerKey == ProviderId.QQ.key) {
            pushScreen(IpodScreen.EmbeddedLogin(providerKey = providerKey))
            return
        }
        val phone = _appState.value.loginPhone.trim()
        val code = _appState.value.loginCode.trim()
        if (phone.length != 11) {
            _appState.update { it.copy(loginError = "请输入 11 位手机号") }
            showToast("请输入 11 位手机号")
            return
        }
        if (code.length < 4) {
            _appState.update { it.copy(loginError = "请输入验证码") }
            showToast("请输入验证码")
            return
        }
        if (providerKey == ProviderId.KUGOU.key) {
            _appState.update { it.copy(loginSubmitting = true, loginError = null) }
            viewModelScope.launch {
                val ck = try {
                    prepareKugouDeviceCookie()
                } catch (e: CancellationException) { throw e } catch (e: Exception) { cookieFor(ProviderId.KUGOU) }
                val outcome = try {
                    KugouProvider.loginByCode(phone, code, ck)
                } catch (e: CancellationException) { throw e } catch (e: Exception) {
                    KgLoginOutcome(false, e.message ?: "登录失败", "", "")
                }
                _appState.update { it.copy(loginSubmitting = false, loginError = if (outcome.ok) null else outcome.message) }
                if (!outcome.ok || outcome.token.isBlank()) {
                    showToast(outcome.message.ifBlank { "登录失败" })
                    return@launch
                }
                loginCountdownJob?.cancel()
                val uidFinal = outcome.uid.ifBlank { store.kgUid }
                store.kgToken = outcome.token
                if (uidFinal.isNotBlank()) store.kgUid = uidFinal
                store.kgVipToken = outcome.vipToken
                store.kgVipType = outcome.vipType
                store.kgT1 = outcome.t1
                val loginAt = System.currentTimeMillis()
                store.kgVipRefreshAt = if (outcome.vipToken.isNotBlank()) loginAt else 0L
                store.kgVipAttemptAt = if (outcome.vipToken.isNotBlank()) 0L else loginAt

                val map = LinkedHashMap<String, String>()
                fun putAll(s: String) {
                    s.split(";").forEach { seg ->
                        val kv = seg.trim()
                        val i = kv.indexOf('=')
                        if (i > 0) map[kv.substring(0, i).trim()] = kv.substring(i + 1).trim()
                    }
                }
                putAll(ck)
                map["token"] = outcome.token
                map["userid"] = uidFinal
                if (uidFinal.isNotBlank()) map["uid"] = uidFinal
                if (map["t"].isNullOrBlank()) map["t"] = outcome.token
                map["vip_token"] = outcome.vipToken
                map["vip_type"] = outcome.vipType
                if (outcome.t1.isNotBlank()) map["t1"] = outcome.t1 else map.remove("t1")
                if (store.kgDevDfid.isNotBlank()) { map["dfid"] = store.kgDevDfid; map["kg_dfid"] = store.kgDevDfid }
                if (store.kgDevMid.isNotBlank()) { map["KUGOU_API_MID"] = store.kgDevMid; map["kg_mid"] = store.kgDevMid }
                if (store.kgDevGuid.isNotBlank()) map["KUGOU_API_GUID"] = store.kgDevGuid
                if (store.kgDevDev.isNotBlank()) map["KUGOU_API_DEV"] = store.kgDevDev
                if (store.kgDevMac.isNotBlank()) map["KUGOU_API_MAC"] = store.kgDevMac
                val merged = map.entries.joinToString("; ") { "${it.key}=${it.value}" }

                _appState.update {
                    it.copy(
                        cookieDrafts = it.cookieDrafts + (ProviderId.KUGOU.key to merged),
                        loginCountdown = 0,
                        loginError = null
                    )
                }
                store.setCookie(ProviderId.KUGOU.key, merged)
                showToast("酷狗 App 登录成功")
                if (_appState.value.stack.lastOrNull() is IpodScreen.PhoneLogin) popScreen()
                refreshItems()
            }
            return
        }
        val pid = ProviderId.values().firstOrNull { it.key == providerKey } ?: ProviderId.NETEASE
        _appState.update { it.copy(loginSubmitting = true, loginError = null) }
        viewModelScope.launch {
            val res = try {
                LoginApi.login(providerKey, phone, code, cookieFor(pid))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LoginApiResult(false, e.message ?: "登录失败")
            }
            _appState.update { it.copy(loginSubmitting = false, loginError = if (res.ok) null else res.message) }
            if (res.ok && res.cookie.isNotBlank()) {
                loginCountdownJob?.cancel()
                finishPhoneLogin(providerKey, res.cookie)
            } else {
                showToast(res.message.ifBlank { "登录失败" })
                if (res.needsCaptcha) {
                    pushScreen(IpodScreen.EmbeddedLogin(providerKey = providerKey))
                }
            }
        }
    }

    private fun finishPhoneLogin(providerKey: String, cookie: String) {
        val old = _appState.value.cookieDrafts[providerKey] ?: ""
        val merged = mergeCookieStrings(old, cookie)
        _appState.update {
            it.copy(
                cookieDrafts = it.cookieDrafts + (providerKey to merged),
                loginCountdown = 0,
                loginError = null
            )
        }
        store.setCookie(providerKey, merged)
        showToast("登录成功，Cookie 已保存")
        if (_appState.value.stack.lastOrNull() is IpodScreen.PhoneLogin) popScreen()
        refreshItems()
    }

    fun openEmbeddedLogin(providerKey: String) {
        pushScreen(IpodScreen.EmbeddedLogin(providerKey = providerKey))
    }
}

private fun mergeCookieStrings(a: String, b: String): String {
    val map = LinkedHashMap<String, String>()
    fun addAll(s: String) {
        for (part in s.split(";")) {
            val kv = part.trim()
            if (kv.isEmpty()) continue
            val idx = kv.indexOf('=')
            if (idx > 0) {
                val k = kv.substring(0, idx).trim()
                val v = kv.substring(idx + 1).trim()
                if (k.isNotEmpty()) map[k] = v
            }
        }
    }
    addAll(a)
    addAll(b)
    return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
}
