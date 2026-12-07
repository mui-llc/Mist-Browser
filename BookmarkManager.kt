package com.mist.browser

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Bookmark(val title: String, val url: String, val addedAt: Long = System.currentTimeMillis())

/**
 * Local bookmarks, saved as a simple JSON file in internal storage.
 * One file per profile, so Personal and Work bookmarks stay separate.
 * No cloud, no account, no server. File: filesDir/bookmarks_<profileId>.json
 */
object BookmarkManager {

    private fun file(context: Context): File =
        File(context.filesDir, "bookmarks_${ProfileManager.getCurrentProfileId(context)}.json")

    fun load(context: Context): MutableList<Bookmark> {
        val f = file(context)
        if (!f.exists()) return mutableListOf()
        return try {
            val arr = JSONArray(f.readText())
            MutableList(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                Bookmark(o.optString("title"), o.getString("url"), o.optLong("addedAt", 0))
            }
        } catch (e: Exception) {
            mutableListOf()
        }
    }

    fun save(context: Context, list: List<Bookmark>) {
        val arr = JSONArray()
        list.forEach { b ->
            arr.put(JSONObject().apply {
                put("title", b.title); put("url", b.url); put("addedAt", b.addedAt)
            })
        }
        file(context).writeText(arr.toString())
    }

    fun isBookmarked(context: Context, url: String): Boolean =
        load(context).any { it.url == url }

    /** Returns true if it was added, false if it was removed. */
    fun toggle(context: Context, title: String, url: String): Boolean {
        val list = load(context)
        val existing = list.firstOrNull { it.url == url }
        return if (existing != null) {
            list.remove(existing)
            save(context, list)
            false
        } else {
            list.add(Bookmark(title.ifBlank { url }, url))
            save(context, list)
            true
        }
    }

    fun remove(context: Context, url: String) {
        val list = load(context)
        list.removeAll { it.url == url }
        save(context, list)
    }
}
