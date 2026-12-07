package com.mist.browser

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.graphics.Bitmap
import android.os.Bundle
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.inputmethod.EditorInfo
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.widget.Toast
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.UUID

class MainActivity : AppCompatActivity() {

    companion object {
        // Clean Windows Chrome desktop UA — no "; wv", no "Mobile"
        const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
        const val HOME_URL = "https://duckduckgo.com"
        const val SEARCH_URL = "https://duckduckgo.com/?q="
    }

    private lateinit var tabStrip: RecyclerView
    private lateinit var urlBar: EditText
    private lateinit var backBtn: ImageButton
    private lateinit var fwdBtn: ImageButton
    private lateinit var refreshBtn: ImageButton
    private lateinit var profileBtn: ImageButton
    private lateinit var bookmarkBtn: ImageButton
    private lateinit var container: ViewGroup
    private lateinit var adBlocker: AdBlocker

    // Active WebViews kept in memory — switching tabs never reloads.
    private val webViews = LinkedHashMap<String, WebView>()
    private val tabs = mutableListOf<TabState>()
    private var activeTabId: String? = null
    private lateinit var tabAdapter: TabAdapter
    private var isFullscreen = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tabStrip = findViewById(R.id.tabStrip)
        urlBar = findViewById(R.id.urlBar)
        backBtn = findViewById(R.id.btnBack)
        fwdBtn = findViewById(R.id.btnForward)
        refreshBtn = findViewById(R.id.btnRefresh)
        profileBtn = findViewById(R.id.btnProfile)
        bookmarkBtn = findViewById(R.id.btnBookmark)
        container = findViewById(R.id.webContainer)
        adBlocker = AdBlocker(this) // on by default, local blocklist only

        // Persistent cookies, local only
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(null, true)
        }

        tabAdapter = TabAdapter(
            tabs = tabs,
            activeId = { activeTabId },
            onSelect = { selectTab(it) },
            onClose = { closeTab(it) },
            onNewTab = { newTab(HOME_URL) }
        )
        tabStrip.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        tabStrip.adapter = tabAdapter

        backBtn.setOnClickListener { currentWebView()?.goBack() }
        fwdBtn.setOnClickListener { currentWebView()?.goForward() }
        refreshBtn.setOnClickListener { currentWebView()?.reload() }
        profileBtn.setOnClickListener { showProfileSwitcher() }
        bookmarkBtn.setOnClickListener { toggleBookmark() }
        // Long-press the star to open your bookmarks list
        bookmarkBtn.setOnLongClickListener { showBookmarks(); true }
        findViewById<ImageButton>(R.id.btnNewTab).setOnClickListener { newTab(HOME_URL) }

        urlBar.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO) {
                navigateCurrent(urlBar.text.toString())
                true
            } else false
        }
        urlBar.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) urlBar.selectAll()
        }

        // Restore tabs for this profile, or open one home tab
        val saved = ProfileManager.loadTabs(this)
        if (saved.isEmpty()) {
            newTab(HOME_URL)
        } else {
            saved.forEach { createTab(it.url, it.title, it.id, select = false) }
            selectTab(saved.first().id)
        }
        updateProfileButton()
    }

    // ---------- Tabs ----------

    private fun currentWebView(): WebView? = activeTabId?.let { webViews[it] }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createTab(
        url: String,
        title: String = "New Tab",
        id: String = UUID.randomUUID().toString(),
        select: Boolean = true
    ): String {
        val webView = WebView(this).apply {
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                loadWithOverviewMode = true
                useWideViewPort = true
                // Desktop mode
                userAgentString = DESKTOP_UA
                // DeX / keyboard: allow text selection, no mobile quirks
                setSupportMultipleWindows(true)
                javaScriptCanOpenWindowsAutomatically = true
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                cacheMode = WebSettings.LOAD_DEFAULT
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView, request: WebResourceRequest
                ): Boolean = false // stay in this WebView

                // Host-based ad blocker: blocked hosts get an empty response
                override fun shouldInterceptRequest(
                    view: WebView, request: WebResourceRequest
                ): WebResourceResponse? {
                    return adBlocker.intercept(request)
                        ?: super.shouldInterceptRequest(view, request)
                }

                override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                    if (view == currentWebView()) urlBar.setText(url ?: "")
                    updateNavButtons()
                }

                override fun onPageFinished(view: WebView, url: String?) {
                    updateTabTitle(view)
                    saveTabs()
                    updateNavButtons()
                    if (view == currentWebView()) updateBookmarkButton()
                }
            }
            webChromeClient = object : WebChromeClient() {
                // target="_blank" -> new tab, in this app, not an external browser
                override fun onCreateWindow(
                    view: WebView, isDialog: Boolean, isUserGesture: Boolean,
                    resultMsg: android.os.Message
                ): Boolean {
                    val transport = resultMsg.obj as WebView.WebViewTransport
                    val newId = newTab("about:blank", select = true)
                    transport.webView = webViews[newId]
                    resultMsg.sendToTarget()
                    return true
                }

                override fun onReceivedTitle(view: WebView, title: String?) {
                    updateTabTitle(view)
                }
            }
            loadUrl(url)
        }

        webViews[id] = webView
        tabs.add(TabState(id, url, title))
        tabAdapter.notifyItemInserted(tabs.size - 1)
        if (select) selectTab(id)
        saveTabs()
        return id
    }

    private fun newTab(url: String, select: Boolean = true): String =
        createTab(url, select = select)

    private fun selectTab(id: String) {
        activeTabId = id
        container.removeAllViews()
        webViews[id]?.let { container.addView(it) }
        val tab = tabs.firstOrNull { it.id == id }
        urlBar.setText(tab?.url ?: "")
        updateNavButtons()
        updateBookmarkButton()
        tabAdapter.notifyDataSetChanged()
        tabStrip.scrollToPosition(tabs.indexOfFirst { it.id == id }.coerceAtLeast(0))
    }

    private fun closeTab(id: String) {
        val index = tabs.indexOfFirst { it.id == id }
        if (index < 0) return
        webViews[id]?.apply {
            stopLoading(); destroy()
        }
        webViews.remove(id)
        tabs.removeAt(index)
        tabAdapter.notifyItemRemoved(index)
        if (tabs.isEmpty()) {
            newTab(HOME_URL)
        } else if (activeTabId == id) {
            selectTab(tabs[index.coerceAtMost(tabs.size - 1)].id)
        }
        saveTabs()
    }

    private fun updateTabTitle(view: WebView) {
        val entry = webViews.entries.firstOrNull { it.value == view } ?: return
        val i = tabs.indexOfFirst { it.id == entry.key }
        if (i < 0) return
        tabs[i] = tabs[i].copy(
            url = view.url ?: tabs[i].url,
            title = view.title?.takeIf { it.isNotBlank() } ?: tabs[i].title
        )
        tabAdapter.notifyItemChanged(i)
        if (entry.key == activeTabId) urlBar.setText(view.url ?: "")
    }

    private fun updateNavButtons() {
        currentWebView()?.let {
            backBtn.isEnabled = it.canGoBack()
            fwdBtn.isEnabled = it.canGoForward()
        }
    }

    private fun navigateCurrent(input: String) {
        val trimmed = input.trim()
        val url = when {
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            trimmed.contains(".") && !trimmed.contains(" ") -> "https://$trimmed"
            else -> SEARCH_URL + java.net.URLEncoder.encode(trimmed, "UTF-8")
        }
        currentWebView()?.loadUrl(url)
        urlBar.clearFocus()
    }

    private fun saveTabs() {
        val states = tabs.map { t ->
            val wv = webViews[t.id]
            TabState(t.id, wv?.url ?: t.url, wv?.title ?: t.title)
        }
        ProfileManager.saveTabs(this, states)
    }

    // ---------- Bookmarks (local JSON) + Ad blocker toggle ----------

    private fun updateBookmarkButton() {
        val url = currentWebView()?.url ?: return
        val on = BookmarkManager.isBookmarked(this, url)
        bookmarkBtn.setImageResource(
            if (on) android.R.drawable.btn_star_big_on
            else android.R.drawable.btn_star_big_off
        )
    }

    private fun toggleBookmark() {
        val wv = currentWebView() ?: return
        val url = wv.url ?: return
        val added = BookmarkManager.toggle(this, wv.title ?: url, url)
        updateBookmarkButton()
        Toast.makeText(
            this,
            if (added) "Bookmarked" else "Bookmark removed",
            Toast.LENGTH_SHORT
        ).show()
    }

    /** Long-press the star: pick a bookmark to open, or delete one. */
    private fun showBookmarks(): Boolean {
        val list = BookmarkManager.load(this)
        if (list.isEmpty()) {
            Toast.makeText(this, "No bookmarks yet — tap the star to add one", Toast.LENGTH_SHORT).show()
            return true
        }
        val titles = list.map { it.title }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Bookmarks — ${ProfileManager.getCurrentProfile(this).name}")
            .setItems(titles) { _, which ->
                newTab(list[which].url)
            }
            .setNeutralButton("Delete…") { _, _ -> showDeleteBookmark() }
            .setPositiveButton("Ad blocker: ${if (adBlocker.enabled) "ON" else "OFF"}") { _, _ ->
                adBlocker.enabled = !adBlocker.enabled
                Toast.makeText(
                    this,
                    "Ad blocker ${if (adBlocker.enabled) "on" else "off"}",
                    Toast.LENGTH_SHORT
                ).show()
            }
            .setNegativeButton("Close", null)
            .show()
        return true
    }

    private fun showDeleteBookmark() {
        val list = BookmarkManager.load(this)
        val titles = list.map { it.title }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Delete a bookmark")
            .setItems(titles) { _, which ->
                BookmarkManager.remove(this, list[which].url)
                updateBookmarkButton()
                Toast.makeText(this, "Deleted", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---------- Profile switcher ----------

    private fun updateProfileButton() {
        profileBtn.contentDescription =
            "Profile: ${ProfileManager.getCurrentProfile(this).name}"
    }

    private fun showProfileSwitcher() {
        val profiles = ProfileManager.getProfiles()
        val current = ProfileManager.getCurrentProfile(this)
        AlertDialog.Builder(this)
            .setTitle("Switch profile (local only)")
            .setSingleChoiceItems(
                profiles.map { it.name }.toTypedArray(),
                profiles.indexOf(current)
            ) { dialog, which ->
                dialog.dismiss()
                // Restarts the process so the new WebView data dir applies.
                ProfileManager.switchProfile(this, profiles[which])
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---------- Keyboard shortcuts (DeX) ----------

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            val ctrl = event.isCtrlPressed
            when {
                ctrl && event.keyCode == KeyEvent.KEYCODE_T -> {
                    newTab(HOME_URL); return true
                }
                ctrl && event.keyCode == KeyEvent.KEYCODE_W -> {
                    activeTabId?.let { closeTab(it) }; return true
                }
                ctrl && event.keyCode == KeyEvent.KEYCODE_TAB -> {
                    if (tabs.size > 1) {
                        val i = tabs.indexOfFirst { it.id == activeTabId }
                        selectTab(tabs[(i + 1) % tabs.size].id)
                    }
                    return true
                }
                event.keyCode == KeyEvent.KEYCODE_F11 -> {
                    toggleFullscreen(); return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun toggleFullscreen() {
        isFullscreen = !isFullscreen
        val controller = window.insetsController ?: return
        if (isFullscreen) {
            controller.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
            controller.systemBarsBehavior =
                WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            controller.show(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
        }
    }

    override fun onBackPressed() {
        val wv = currentWebView()
        if (wv != null && wv.canGoBack()) wv.goBack()
        else super.onBackPressed()
    }

    override fun onPause() {
        super.onPause()
        saveTabs()
        CookieManager.getInstance().flush()
    }

    override fun onDestroy() {
        // WebViews are destroyed on tab close; on process exit Android reclaims them.
        super.onDestroy()
    }

    // ---------- Tab strip adapter (48dp targets) ----------

    private class TabAdapter(
        private val tabs: List<TabState>,
        private val activeId: () -> String?,
        private val onSelect: (String) -> Unit,
        private val onClose: (String) -> Unit,
        private val onNewTab: () -> Unit
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        companion object {
            private const val TYPE_TAB = 0
            private const val TYPE_ADD = 1
        }

        override fun getItemCount(): Int = tabs.size + 1
        override fun getItemViewType(position: Int): Int =
            if (position < tabs.size) TYPE_TAB else TYPE_ADD

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return if (viewType == TYPE_TAB) {
                TabVH(inflater.inflate(R.layout.item_tab, parent, false))
            } else {
                AddVH(inflater.inflate(R.layout.item_tab_add, parent, false))
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            if (holder is TabVH && position < tabs.size) {
                val tab = tabs[position]
                holder.title.text = tab.title.ifBlank { "New Tab" }
                holder.itemView.isSelected = tab.id == activeId()
                holder.itemView.setOnClickListener { onSelect(tab.id) }
                holder.close.setOnClickListener { onClose(tab.id) }
            } else if (holder is AddVH) {
                holder.itemView.setOnClickListener { onNewTab() }
            }
        }

        class TabVH(v: View) : RecyclerView.ViewHolder(v) {
            val title: TextView = v.findViewById(R.id.tabTitle)
            val close: ImageButton = v.findViewById(R.id.tabClose)
        }

        class AddVH(v: View) : RecyclerView.ViewHolder(v)
    }
}
