package com.mist.browser

import android.content.Context
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream

/**
 * Lightweight host-based ad blocker. Local only.
 *
 * - Blocklist lives in assets/blocklist.txt (one host per line, no wildcards needed).
 * - Loaded once into a HashSet. A request is blocked if its host equals a
 *   listed host, or is a subdomain of one (e.g. ads.example.com, example.com).
 * - Blocked requests get an empty 200 response in shouldInterceptRequest(),
 *   so the page keeps loading without the ad/tracker.
 * - No network fetch, no updates from a server, no analytics.
 *   To update the list, edit assets/blocklist.txt and rebuild.
 * - First-party requests are never blocked by the list as shipped;
 *   only known ad / tracker / analytics hosts are in it.
 */
class AdBlocker(context: Context) {

    var enabled: Boolean = true

    private val blockedHosts: Set<String> = try {
        context.assets.open("blocklist.txt").bufferedReader().useLines { lines ->
            lines.map { it.trim().lowercase() }
                .filter { it.isNotEmpty() && !it.startsWith("#") }
                .toSet()
        }
    } catch (e: Exception) {
        emptySet()
    }

    fun isBlocked(host: String?): Boolean {
        if (!enabled || host.isNullOrBlank()) return false
        val h = host.lowercase()
        // Exact match, or subdomain of a blocked host
        return blockedHosts.any { h == it || h.endsWith(".$it") }
    }

    /** Call from WebViewClient.shouldInterceptRequest(). Null = let it load. */
    fun intercept(request: WebResourceRequest): WebResourceResponse? {
        return if (isBlocked(request.url.host)) {
            WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
        } else {
            null
        }
    }
}
