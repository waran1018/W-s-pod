package com.wspod.player

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class ImportedPlaylist(
    val id: String,
    val name: String,
    val source: String,
    val createdAt: Long,
    val tracks: List<Track>
)

object ImportedPlaylistStore {
    private const val PREFS = "ipod_imported_playlists"
    private const val KEY = "playlists_json"

    fun load(context: Context): List<ImportedPlaylist> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<ImportedPlaylist>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id.isBlank()) continue
                val tracks = decodeTracks(o.optString("tracks"))
                out.add(
                    ImportedPlaylist(
                        id = id,
                        name = o.optString("name").ifBlank { "导入歌单" },
                        source = o.optString("source").ifBlank { "导入" },
                        createdAt = o.optLong("createdAt", 0L),
                        tracks = tracks
                    )
                )
            }
            out
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun save(context: Context, list: List<ImportedPlaylist>) {
        val arr = JSONArray()
        for (p in list) {
            arr.put(JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("source", p.source)
                put("createdAt", p.createdAt)
                put("tracks", encodeTracks(p.tracks))
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }

    fun add(context: Context, name: String, source: String, tracks: List<Track>): ImportedPlaylist {
        val p = ImportedPlaylist(
            id = "imp:" + System.currentTimeMillis() + ":" + (100..999).random(),
            name = name.ifBlank { "导入歌单" },
            source = source,
            createdAt = System.currentTimeMillis(),
            tracks = tracks
        )
        val list = load(context).toMutableList()
        list.add(0, p)
        save(context, list)
        return p
    }

    fun delete(context: Context, id: String) {
        val list = load(context).filter { it.id != id }
        save(context, list)
    }

    fun get(context: Context, id: String): ImportedPlaylist? = load(context).firstOrNull { it.id == id }
}