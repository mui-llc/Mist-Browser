package com.mist.browser

import android.app.Application
import android.os.Build
import android.webkit.WebView

/**
 * Sets the WebView data-directory suffix BEFORE any WebView is created.
 *
 * This is the only correct place to call it: once, per process, in
 * Application.onCreate(). A suffix cannot be changed while the process
 * is alive, so switching profiles restarts the process (see
 * ProfileManager.switchProfile()).
 */
class MistApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val profileId = ProfileManager.getCurrentProfileId(this)
            // e.g. "personal" or "work" -> /app_webview_personal, /app_webview_work
            WebView.setDataDirectorySuffix(profileId)
        }
    }
}
