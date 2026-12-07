package com.mist.browser

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

data class Profile(val id: String, val name: String)

data class TabState(val id: String, val url: String, val title: String)

/**
 * 100% local storage. No cloud, no analytics, no servers.
 * Profiles: SharedPreferences "mist_profiles"
 * Tabs (per profile): SharedPreferences "mist_tabs_<profileId>" as JSON
 */
object ProfileManager {

    private const val PREFS = "mist_profiles"
    private const val KEY_CURRENT = "current_profile_id"

    val BUILT_IN = listOf(
        Profile("personal", "Personal"),
        Profile("work", "Work")
    )

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun getCurrentProfileId(context: Context): String =
        prefs(context).getString(KEY_CURRENT, "personal") ?: "personal"

    fun getCurrentProfile(context: Context): Profile =
        BUILT_IN.firstOrNull { it.id == getCurrentProfileId(context) } ?: BUILT_IN[0]

    fun getProfiles(): List<Profile> = BUILT_IN

    /** Save the new profile, then restart the whole process so
     *  WebView.setDataDirectorySuffix() can take effect for it. */
    fun switchProfile(context: Context, profile: Profile) {
        if (profile.id == getCurrentProfileId(context)) return
        prefs(context).edit().putString(KEY_CURRENT, profile.id).apply()

        val intent = context.packageManager
            .getLaunchIntentForPackage(context.packageName)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        context.startActivity(intent)
        // Kill this process; the launcher Intent starts a fresh one
        // with the new suffix. This is intentional, not a crash.
        android.os.Process.killProcess(android.os.Process.myPid())
        System.exit(0)
    }

    // ---- Tabs, per profile, saved locally as JSON ----

    private fun tabPrefs(context: Context): SharedPreferences =
        context.getSharedPreferences("mist_tabs_${getCurrentProfileId(context)}", Context.MODE_PRIVATE)

    fun saveTabs(context: Context, tabs: List<TabState>) {
        val arr = JSONArray()
        tabs.forEach { t ->
            arr.put(JSONObject().apply {
                put("id", t.id); put("url", t.url); put("title", t.title)
            })
        }
        tabPrefs(context).edit().putString("tabs", arr.toString()).apply()
    }

    fun loadTabs(context: Context): List<TabState> {
        val raw = tabPrefs(context).getString("tabs", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                TabState(o.getString("id"), o.getString("url"), o.optString("title", ""))
            }
        } catch (e: Exception) {
            emptyList()
        }
    }
}
