package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.namaz.NamazTimeCalculator
import com.example.shield.ContentShieldEngine
import com.example.update.AppUpdateManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("DewLeaf", appName)
    }

    @Test
    fun `shield blocks strict adult urls while preserving file and app downloads`() {
        assertTrue(ContentShieldEngine.isStrictlyAdultUrl("https://pornhub.com/watch"))
        assertTrue(ContentShieldEngine.isStrictlyAdultUrl("https://example.xxx/gallery"))
        assertTrue(ContentShieldEngine.isAdOrTrackerHost("https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js"))

        // Downloads, APKs, GitHub, F-Droid, and regular sites must NEVER be blocked
        assertFalse(ContentShieldEngine.isStrictlyAdultUrl("https://github.com/trending"))
        assertFalse(ContentShieldEngine.isStrictlyAdultUrl("https://f-droid.org/repo/app.apk"))
        assertFalse(ContentShieldEngine.isStrictlyAdultUrl("https://apkmirror.com/apk/download"))
        assertFalse(ContentShieldEngine.isStrictlyAdultUrl("https://cdn.example.org/files/lecture_notes.pdf?token=abc"))
        assertFalse(ContentShieldEngine.isAdOrTrackerHost("https://objects.githubusercontent.com/release/app.apk"))

        assertTrue(ContentShieldEngine.shouldBlockResource(android.net.Uri.parse("https://www.googletagmanager.com/gtm.js"), adBlockEnabled = true))
        assertTrue(ContentShieldEngine.shouldBlockResource(android.net.Uri.parse("https://googleads.g.doubleclick.net/pagead/id"), adBlockEnabled = true))
        assertFalse(ContentShieldEngine.shouldBlockResource(android.net.Uri.parse("https://rr1---sn-4g5e6nzz.googlevideo.com/videoplayback"), adBlockEnabled = true))
        assertFalse(ContentShieldEngine.shouldBlockResource(android.net.Uri.parse("https://release-assets.githubusercontent.com/app.apk"), adBlockEnabled = true))
        assertTrue(ContentShieldEngine.isTrustedFastHost("https://m.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertTrue(ContentShieldEngine.isTrustedFastHost("https://github.com/trending"))
        assertTrue(ContentShieldEngine.isTrustedFastHost("https://www.google.com/search?q=kotlin"))
        assertFalse(ContentShieldEngine.isTrustedFastHost("https://random-unknown-site.example/page"))
    }

    @Test
    fun `safe search enforces safe query without altering download links`() {
        val searchUrl = ContentShieldEngine.enforceSafeSearchIfNeeded("android kotlin tutorial")
        assertTrue(searchUrl.contains("safe=active"))

        val directApk = ContentShieldEngine.enforceSafeSearchIfNeeded("https://f-droid.org/F-Droid.apk")
        assertEquals("https://f-droid.org/F-Droid.apk", directApk)
    }

    @Test
    fun `namaz calculator produces five chronological daily waqt times for Dhaka`() {
        val schedule = NamazTimeCalculator.computeSchedule(cityIndex = 0)
        assertEquals("Dhaka", schedule.city.name)
        assertEquals(5, schedule.waqtList.size)
        assertEquals(listOf("Fajr", "Dhuhr", "Asr", "Maghrib", "Isha"), schedule.waqtList.map { it.name })
        for (i in 0 until schedule.waqtList.lastIndex) {
            assertTrue(schedule.waqtList[i].triggerAtMillis < schedule.waqtList[i + 1].triggerAtMillis)
        }
    }

    @Test
    fun `app update manager parses manifest and detects newer version codes`() {
        val raw = """
            {
              "versionCode": 2,
              "versionName": "1.1.0",
              "apkUrl": "https://github.com/example/dewleaf/releases/download/v1.1.0/app-release.apk",
              "changelog": "Faster YouTube fullscreen playback",
              "forceUpdate": false
            }
        """.trimIndent()
        val parsed = AppUpdateManager.parseUpdateManifest(raw)
        assertEquals(2, parsed?.versionCode)
        assertEquals("1.1.0", parsed?.versionName)
        assertTrue(AppUpdateManager.isNewerVersion(parsed!!.versionCode, currentVersionCode = 1))
        assertFalse(AppUpdateManager.isNewerVersion(1, currentVersionCode = 1))
        assertTrue(AppUpdateManager.hasValidDownloadUrl(parsed.apkUrl))
        assertFalse(AppUpdateManager.hasValidDownloadUrl("REPLACE_WITH_APK_DOWNLOAD_URL"))
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(
            "https://raw.githubusercontent.com/shishirkh123-byte/dew-leaf/main/update.json",
            AppUpdateManager.defaultFeedUrl(context)
        )
        assertEquals(
            "https://raw.githubusercontent.com/shishirkh123-byte/dew-leaf/main/update.json",
            AppUpdateManager.normalizeFeedUrl("raw.githubusercontent.com/shishirkh123-byte/dew-leaf/main/update.json")
        )
        val releaseJson = org.json.JSONObject(
            """
            {
              "assets": [
                {
                  "name": "DewLeaf-v1.0.1.apk",
                  "content_type": "application/vnd.android.package-archive",
                  "browser_download_url": "https://github.com/shishirkh123-byte/dew-leaf/releases/download/v1.0.1/DewLeaf-v1.0.1.apk"
                }
              ]
            }
            """.trimIndent()
        )
        assertEquals(
            "https://github.com/shishirkh123-byte/dew-leaf/releases/download/v1.0.1/DewLeaf-v1.0.1.apk",
            AppUpdateManager.extractApkDownloadUrlFromReleaseJson(releaseJson)
        )
    }

    @Test
    fun `proxy parser validates host and port cleanly and expanded ad block works`() {
        val httpProxy = com.example.network.BrowserProxyManager.parseCustomProxy("45.12.34.56:8080")
        assertEquals("http", httpProxy?.scheme)
        assertEquals("45.12.34.56", httpProxy?.host)
        assertEquals(8080, httpProxy?.port)

        val socksProxy = com.example.network.BrowserProxyManager.parseCustomProxy("socks5://10.0.0.2:1080")
        assertEquals("socks5", socksProxy?.scheme)
        assertEquals("10.0.0.2", socksProxy?.host)
        assertEquals(1080, socksProxy?.port)

        assertEquals(null, com.example.network.BrowserProxyManager.parseCustomProxy("bad proxy input"))
        assertEquals(null, com.example.network.BrowserProxyManager.parseCustomProxy("1.2.3.4:99999"))

        assertTrue(ContentShieldEngine.shouldBlockResource(android.net.Uri.parse("https://www.highperformanceformat.com/abc/invoke.js"), adBlockEnabled = true))
        assertTrue(ContentShieldEngine.shouldBlockResource(android.net.Uri.parse("https://example.org/assets/popunder.js"), adBlockEnabled = true))
        assertFalse(ContentShieldEngine.shouldBlockResource(android.net.Uri.parse("https://example.org/files/app.apk"), adBlockEnabled = true))
    }
}
