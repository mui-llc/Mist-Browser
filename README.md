# Mist-Browser
Mist Browser — an ultra-lightweight, single-activity Android browser in Kotlin + WebView. Local profiles, multi-tab, desktop mode, built for Samsung DeX. No cloud, no tracking.
-----------------------------------------------------------------------------
# Mist Browser

Ultra-lightweight, single-activity Android browser in Kotlin + XML Views + WebView.
No Jetpack Compose, no cloud sync, no analytics, no external servers.
All profiles, tabs and session data are 100% local.

## Files

```
app/src/main/AndroidManifest.xml
app/src/main/java/com/mist/browser/
  MainActivity.kt       — tabs, WebView, top bar, shortcuts, F11, bookmarks UI
  MistApplication.kt    — WebView.setDataDirectorySuffix(), before any WebView
  ProfileManager.kt     — profiles + per-profile tabs in SharedPreferences (JSON)
  BookmarkManager.kt    — bookmarks in a local JSON file, per profile
  AdBlocker.kt          — host-based blocker, local blocklist only
app/src/main/assets/blocklist.txt — ad / tracker hosts, edit + rebuild to change
app/src/main/res/layout/activity_main.xml   — tab strip + top bar + WebView container
app/src/main/res/layout/item_tab.xml        — tab row, 48dp close button
app/src/main/res/layout/item_tab_add.xml    — '+' tab button, 48dp
app/src/main/res/values/strings.xml, themes.xml
app/build.gradle.kts    — AppCompat + RecyclerView only
```

## Build

```bash
# in Android Studio: Open this folder, Sync Gradle, Run on a device / emulator
# or from the command line, with Android SDK installed:
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

minSdk 24, targetSdk 34. Profile isolation needs Android 9+ (API 28).

## What it does

- **Profiles — Personal / Work, local only:** `MistApplication.onCreate()`
  calls `WebView.setDataDirectorySuffix(profileId)` *before* any WebView
  is created. Each profile gets its own WebView folder, so cookies,
  logins and storage are isolated.
  > Important, real Android limit: the suffix can only be set **once per
  > process**. Switching profiles therefore saves the new profile and
  > restarts the app process (`ProfileManager.switchProfile()`).
  > You stay logged in per profile — you just don't switch profiles
  > without a quick restart. There is no way around this in stock WebView.
- **Tabs kept in memory:** active `WebView`s live in a `LinkedHashMap`
  in `MainActivity`. Switching tabs swaps the view in the container —
  no reload. Tab list is saved per profile in SharedPreferences as JSON
  and restored on launch.
- **Tab strip:** horizontal `RecyclerView`, tab title + 48dp `X`, `+` button.
- **Top bar:** Back, Forward, Refresh, URL bar (type a URL, or a search
  goes to DuckDuckGo), Profile switcher, New Tab. All buttons 48dp.
- **Desktop mode:** User-Agent forced to clean Windows Chrome:
  `Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36`
  — no `; wv`, no `Mobile`.
- **WebView:** JavaScript on, DOM storage on, persistent cookies
  (`CookieManager.setAcceptCookie(true)`, flushed in `onPause()`),
  pinch-to-zoom (`setSupportZoom(true)`, `builtInZoomControls=true`,
  `displayZoomControls=false`).
- **`target="_blank"`:** `WebChromeClient.onCreateWindow()` opens it in a
  new in-app tab, not an external browser.
- **DeX / keyboard shortcuts:** Ctrl+T new tab, Ctrl+W close tab,
  Ctrl+Tab next tab, F11 fullscreen (hides status/nav bars).
  `resizeableActivity="true"` in the manifest, `configChanges` handled
  so rotation / DeX resize doesn't reload tabs.

## Why it's lightweight

- Standard XML Views: no Compose runtime / build libraries — APK is
  a couple of MB, not hundreds of MB of extra dependencies.
- `WebView.setDataDirectorySuffix()`: built into Android, no extra
  database or sync code needed for profile isolation.
- Only dependencies: AppCompat + RecyclerView + core-ktx.

## Bookmarks + ad blocker — added

- **Bookmarks:** `BookmarkManager.kt` — saved as a simple local JSON file
  in internal storage, one file per profile:
  `filesDir/bookmarks_<profileId>.json`. No cloud, no account.
  Tap the star in the top bar to add/remove the current page.
  Long-press the star to open your bookmarks list, open one in a new
  tab, delete one, or toggle the ad blocker.
- **Ad blocker:** `AdBlocker.kt` + `app/src/main/assets/blocklist.txt`
  (~50 known ad / tracker / analytics hosts, one per line).
  Loaded once into a `HashSet`; a request is blocked if its host
  matches, or is a subdomain of, a listed host. Blocked in
  `WebViewClient.shouldInterceptRequest()` with an empty response,
  so pages keep loading without the ad. On by default, toggle in the
  bookmarks dialog. To change the list, edit `blocklist.txt` and rebuild —
  it never downloads anything.
