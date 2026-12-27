package com.wspod.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.roundToInt

object ArtworkCache {
    private val cache = object : LruCache<String, Bitmap>(32 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    fun get(key: String): Bitmap? = cache.get(key)
    fun put(key: String, bitmap: Bitmap) { cache.put(key, bitmap) }
}

/** 预模糊背景只需要很小的位图；尺寸远小于实时 RenderEffect 模糊的离屏层。 */
object BlurredArtworkCache {
    private val cache = object : LruCache<String, Bitmap>(2 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    fun get(key: String): Bitmap? = cache.get(key)
    fun put(key: String, bitmap: Bitmap) { cache.put(key, bitmap) }
}

private const val ART_UA = "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"
private const val ARTWORK_DISK_DIR = "artwork_cache_v1"
private const val ARTWORK_DISK_MAX_BYTES = 64L * 1024 * 1024
private const val ARTWORK_DISK_MAX_FILES = 400
private const val ARTWORK_DISK_SINGLE_MAX_BYTES = 6 * 1024 * 1024
private const val ARTWORK_NETWORK_MAX_BYTES = 16 * 1024 * 1024
private const val ARTWORK_MAX_SIDE = 720
private const val EMBEDDED_MAX_SIDE = 1024
private val fetchLocks = ConcurrentHashMap<String, Mutex>()

private fun refererFor(url: String): String? = when {
    url.contains("126.net") || url.contains("163.com") -> "https://music.163.com/"
    url.contains("gtimg.cn") || url.contains("qq.com") -> "https://y.qq.com/"
    url.contains("kugou.com") -> "https://www.kugou.com/"
    else -> null
}

private fun sha256Hex(value: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
    val sb = StringBuilder(digest.size * 2)
    for (b in digest) sb.append(((b.toInt() and 0xFF)).toString(16).padStart(2, '0'))
    return sb.toString()
}

private fun decodeSampled(bytes: ByteArray, maxSide: Int): Bitmap? {
    if (bytes.isEmpty()) return null
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }
}

private fun artworkDir(context: Context): File = File(context.applicationContext.cacheDir, ARTWORK_DISK_DIR)

private fun trimDiskArtwork(dir: File) {
    try {
        val files = dir.listFiles { f -> f.isFile && !f.name.startsWith(".tmp-") } ?: return
        var total = 0L
        for ((index, file) in files.sortedByDescending { it.lastModified() }.withIndex()) {
            val length = file.length()
            total += length
            if (index >= ARTWORK_DISK_MAX_FILES || total > ARTWORK_DISK_MAX_BYTES) file.delete()
        }
    } catch (_: Exception) { }
}

private fun readDiskArtwork(context: Context, url: String, maxSide: Int): Bitmap? {
    return try {
        val file = File(artworkDir(context), sha256Hex(url))
        if (!file.isFile || file.length() <= 0L) return null
        val bytes = file.readBytes()
        val bmp = decodeSampled(bytes, maxSide)
        if (bmp == null) {
            file.delete()
            null
        } else {
            try { file.setLastModified(System.currentTimeMillis()) } catch (_: Exception) { }
            bmp
        }
    } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }
}

private fun writeDiskArtwork(context: Context, url: String, bytes: ByteArray) {
    if (bytes.isEmpty() || bytes.size > ARTWORK_DISK_SINGLE_MAX_BYTES) return
    var tmp: File? = null
    try {
        val dir = artworkDir(context)
        if (!dir.exists() && !dir.mkdirs()) return
        val temp = File(dir, ".tmp-${System.nanoTime()}-${Thread.currentThread().id}")
        tmp = temp
        temp.writeBytes(bytes)
        val dest = File(dir, sha256Hex(url))
        if (!temp.renameTo(dest)) {
            temp.delete()
            return
        }
        trimDiskArtwork(dir)
    } catch (_: Exception) {
        try { tmp?.delete() } catch (_: Exception) { }
    }
}

private fun fetchBytesFromUrl(url: String): ByteArray? {
    var conn: HttpURLConnection? = null
    return try {
        val http = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12000
            readTimeout = 12000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", ART_UA)
            setRequestProperty("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
            refererFor(url)?.let { setRequestProperty("Referer", it) }
        }
        conn = http
        val code = http.responseCode
        if (code !in 200..299) return null
        http.inputStream.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                total += n
                if (total > ARTWORK_NETWORK_MAX_BYTES) return null
                out.write(buf, 0, n)
            }
            out.toByteArray()
        }
    } catch (_: Exception) {
        null
    } finally {
        conn?.disconnect()
    }
}

/**
 * 封面读取顺序：内存 LRU → 磁盘缓存 → 网络。
 * 同一 URL 并发请求只下载一次；网络图按显示需要降采样；读到旧图时续期 LRU。
 */
suspend fun fetchArtwork(context: Context, rawUrl: String): Bitmap? {
    val url = rawUrl.trim()
    if (url.isEmpty()) return null
    ArtworkCache.get(url)?.let { return it }
    val lock = fetchLocks.computeIfAbsent(url) { Mutex() }
    return withContext(Dispatchers.IO) {
        lock.withLock {
            ArtworkCache.get(url)?.let { return@withLock it }

            if (url.startsWith("content://")) {
                val bmp = try {
                    context.contentResolver.openInputStream(Uri.parse(url))?.use {
                        decodeSampled(it.readBytes(), EMBEDDED_MAX_SIDE)
                    }
                } catch (_: Exception) { null }
                if (bmp != null) ArtworkCache.put(url, bmp)
                return@withLock bmp
            }

            readDiskArtwork(context, url, ARTWORK_MAX_SIDE)?.let {
                ArtworkCache.put(url, it)
                return@withLock it
            }

            val candidates = ArrayList<String>()
            when {
                url.startsWith("//") -> {
                    candidates.add("https:$url")
                    candidates.add(url)
                }
                url.startsWith("http://", ignoreCase = true) -> {
                    candidates.add("https://" + url.substring(7))
                    candidates.add(url)
                }
                else -> candidates.add(url)
            }

            for (candidate in candidates.distinct()) {
                val bytes = fetchBytesFromUrl(candidate) ?: continue
                val bmp = decodeSampled(bytes, ARTWORK_MAX_SIDE) ?: continue
                ArtworkCache.put(url, bmp)
                writeDiskArtwork(context, url, bytes)
                return@withLock bmp
            }
            null
        }
    }
}

suspend fun fetchEmbeddedArtwork(context: Context, uriString: String): Bitmap? = withContext(Dispatchers.IO) {
    val key = "embedded:$uriString"
    ArtworkCache.get(key)?.let { return@withContext it }
    val lock = fetchLocks.computeIfAbsent(key) { Mutex() }
    lock.withLock {
        ArtworkCache.get(key)?.let { return@withLock it }
        val retriever = MediaMetadataRetriever()
        try {
            if (uriString.startsWith("content://")) {
                retriever.setDataSource(context, Uri.parse(uriString))
            } else {
                retriever.setDataSource(uriString)
            }
            val bytes = retriever.embeddedPicture
            val bmp = if (bytes != null && bytes.isNotEmpty()) decodeSampled(bytes, EMBEDDED_MAX_SIDE) else null
            if (bmp != null) ArtworkCache.put(key, bmp)
            bmp
        } catch (_: Exception) {
            null
        } finally {
            try { retriever.release() } catch (_: Exception) { }
        }
    }
}

@Composable
fun rememberArtwork(url: String?): Bitmap? {
    val context = LocalContext.current
    val key = url?.trim().orEmpty()
    var bitmap by remember(key) { mutableStateOf(if (key.isBlank()) null else ArtworkCache.get(key)) }
    LaunchedEffect(key) {
        if (key.isNotBlank() && bitmap == null) {
            bitmap = fetchArtwork(context, key)
        }
    }
    return bitmap
}

@Composable
fun rememberTrackArtwork(track: Track?): Bitmap? {
    val context = LocalContext.current
    val key = if (track == null) "" else "track:${track.key}|${track.artUrl.orEmpty()}|${track.contentUri.orEmpty()}"
    var bitmap by remember(key) {
        mutableStateOf(
            if (key.isBlank()) null else (ArtworkCache.get(key) ?: track?.artUrl?.let { ArtworkCache.get(it) })
        )
    }
    LaunchedEffect(key) {
        if (track == null) { bitmap = null; return@LaunchedEffect }
        var bmp = bitmap
        val url = track.artUrl?.trim().orEmpty()
        if (bmp == null && url.isNotBlank()) bmp = fetchArtwork(context, url)
        if (bmp == null && !track.contentUri.isNullOrBlank()) {
            bmp = fetchEmbeddedArtwork(context, track.contentUri!!)
        }
        if (bmp != null) ArtworkCache.put(key, bmp)
        bitmap = bmp
    }
    return bitmap
}

private fun boxBlur(src: IntArray, w: Int, h: Int, radius: Int): IntArray {
    val div = radius * 2 + 1
    val tmp = IntArray(w * h)
    val out = IntArray(w * h)
    for (y in 0 until h) {
        val row = y * w
        for (x in 0 until w) {
            var ca = 0; var cr = 0; var cg = 0; var cb = 0
            for (k in -radius..radius) {
                val c = src[row + (x + k).coerceIn(0, w - 1)]
                ca += (c ushr 24) and 0xFF; cr += (c ushr 16) and 0xFF
                cg += (c ushr 8) and 0xFF; cb += c and 0xFF
            }
            tmp[row + x] = ((ca / div) shl 24) or ((cr / div) shl 16) or ((cg / div) shl 8) or (cb / div)
        }
    }
    for (y in 0 until h) {
        for (x in 0 until w) {
            var ca = 0; var cr = 0; var cg = 0; var cb = 0
            for (k in -radius..radius) {
                val c = tmp[(y + k).coerceIn(0, h - 1) * w + x]
                ca += (c ushr 24) and 0xFF; cr += (c ushr 16) and 0xFF
                cg += (c ushr 8) and 0xFF; cb += c and 0xFF
            }
            out[y * w + x] = ((ca / div) shl 24) or ((cr / div) shl 16) or ((cg / div) shl 8) or (cb / div)
        }
    }
    return out
}

/** 缩到最长边 48px 后做两次可分离盒式模糊，放大显示由 GPU 双线性采样完成。 */
private fun makeBlurredBackdrop(source: Bitmap): Bitmap? {
    val sw = source.width
    val sh = source.height
    if (sw <= 0 || sh <= 0) return null
    return try {
        val scale = minOf(1f, 48f / max(sw, sh))
        val w = max(1, (sw * scale).roundToInt())
        val h = max(1, (sh * scale).roundToInt())
        val small = Bitmap.createScaledBitmap(source, w, h, true)
        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)
        if (small !== source) small.recycle()
        val radius = if (max(w, h) <= 24) 2 else 3
        var data = pixels
        repeat(2) { data = boxBlur(data, w, h, radius) }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(data, 0, w, 0, 0, w, h)
        out
    } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }
}

private fun loadCustomCoverBitmap(context: Context, seed: String): Bitmap? {
    if (seed.isBlank()) return null
    return try {
        val file = CustomImageStore.pickForSeed(context, CustomImageStore.COVER, seed) ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > 160) sample *= 2
        BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
    } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }
}

/**
 * 异步准备静态预模糊背景，结果按歌曲缓存。原图到达前/自定义封面用本地图兜底；
 * 两者都没有时返回 null，界面只显示主题色，不会退回昂贵的实时模糊。
 */
@Composable
fun rememberBlurredBackdrop(track: Track?, source: Bitmap?, salt: Long = 0L): Bitmap? {
    val context = LocalContext.current
    val key = if (track == null) "" else "blur:${track.key}|${track.artUrl.orEmpty()}|${track.contentUri.orEmpty()}|$salt"
    var blurred by remember(key) {
        mutableStateOf(if (key.isBlank()) null else BlurredArtworkCache.get(key))
    }
    LaunchedEffect(key, source) {
        if (key.isBlank()) { blurred = null; return@LaunchedEffect }
        if (blurred != null) return@LaunchedEffect
        val b = withContext(Dispatchers.Default) {
            val src = source ?: loadCustomCoverBitmap(context, track?.key.orEmpty())
            if (src == null) null else makeBlurredBackdrop(src)
        }
        if (b != null) {
            BlurredArtworkCache.put(key, b)
            blurred = b
        }
    }
    return blurred
}
