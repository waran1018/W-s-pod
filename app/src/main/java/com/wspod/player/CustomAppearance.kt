package com.wspod.player

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class StickerTransform(
    val x: Float,
    val y: Float,
    val scale: Float,
    val rotation: Float
)

object CustomImageStore {
    const val COVER = "cover"
    const val BACKGROUND = "background"
    const val STICKER = "sticker"

    private const val STICKER_PREFS = "sticker_prefs"
    private const val KEY_TRANSFORMS = "sticker_transforms"

    private fun folder(context: Context, kind: String): File {
        val dir = File(context.filesDir, "custom_$kind")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun list(context: Context, kind: String): List<File> {
        return try {
            folder(context, kind).listFiles()
                ?.filter { it.isFile }
                ?.sortedBy { it.name }
                ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun count(context: Context, kind: String): Int = list(context, kind).size

    fun counts(context: Context): Map<String, Int> = mapOf(
        COVER to count(context, COVER),
        BACKGROUND to count(context, BACKGROUND),
        STICKER to count(context, STICKER)
    )

    fun importImage(context: Context, kind: String, uri: Uri): String? {
        return try {
            val mime = context.contentResolver.getType(uri).orEmpty()
            val ext = when {
                mime.contains("png", true) -> "png"
                mime.contains("webp", true) -> "webp"
                mime.contains("gif", true) -> "gif"
                else -> "jpg"
            }
            val file = File(folder(context, kind), "img_${UUID.randomUUID()}.$ext")
            val input = context.contentResolver.openInputStream(uri) ?: return null
            input.use { ins ->
                file.outputStream().use { outs -> ins.copyTo(outs) }
            }
            if (file.length() > 0) file.absolutePath else {
                file.delete()
                null
            }
        } catch (e: Exception) {
            null
        }
    }

    fun delete(context: Context, kind: String, path: String) {
        try {
            val file = File(path)
            val name = file.name
            file.delete()
            if (kind == STICKER) {
                removeStickerTransform(context, name)
            }
        } catch (e: Exception) { }
    }

    fun randomPick(context: Context, kind: String): File? {
        val files = list(context, kind)
        if (files.isEmpty()) return null
        return files[(0 until files.size).random()]
    }

    fun pickForSeed(context: Context, kind: String, seed: String): File? {
        val files = list(context, kind)
        if (files.isEmpty()) return null
        val h = seed.hashCode()
        val idx = ((h % files.size) + files.size) % files.size
        return files[idx]
    }

    fun defaultStickerTransform(name: String): StickerTransform {
        val h = name.hashCode()
        val fx = ((h and 0xFF) / 255f)
        val fy = (((h ushr 8) and 0xFF) / 255f)
        val x = 0.25f + fx * 0.5f
        val y = 0.25f + fy * 0.5f
        val rot = (((h ushr 16) and 0x1F) - 16) * 0.8f
        return StickerTransform(x, y, 1f, rot)
    }

    fun loadStickerTransforms(context: Context): Map<String, StickerTransform> {
        return try {
            val prefs = context.getSharedPreferences(STICKER_PREFS, Context.MODE_PRIVATE)
            val json = prefs.getString(KEY_TRANSFORMS, null) ?: return emptyMap()
            val obj = JSONObject(json)
            val result = HashMap<String, StickerTransform>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val o = obj.optJSONObject(k) ?: continue
                result[k] = StickerTransform(
                    x = o.optDouble("x", 0.5).toFloat(),
                    y = o.optDouble("y", 0.5).toFloat(),
                    scale = o.optDouble("scale", 1.0).toFloat(),
                    rotation = o.optDouble("rotation", 0.0).toFloat()
                )
            }
            result
        } catch (e: Exception) {
            emptyMap()
        }
    }

    fun saveStickerTransforms(context: Context, transforms: Map<String, StickerTransform>) {
        try {
            val obj = JSONObject()
            transforms.forEach { (k, t) ->
                val o = JSONObject()
                o.put("x", t.x.toDouble())
                o.put("y", t.y.toDouble())
                o.put("scale", t.scale.toDouble())
                o.put("rotation", t.rotation.toDouble())
                obj.put(k, o)
            }
            context.getSharedPreferences(STICKER_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_TRANSFORMS, obj.toString())
                .apply()
        } catch (e: Exception) { }
    }

    fun removeStickerTransform(context: Context, fileName: String) {
        try {
            val cur = loadStickerTransforms(context).toMutableMap()
            if (cur.remove(fileName) != null) {
                saveStickerTransforms(context, cur)
            }
        } catch (e: Exception) { }
    }
}