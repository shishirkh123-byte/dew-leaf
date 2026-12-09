package com.example.update

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class RemoteAppUpdate(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val changelog: String,
    val forceUpdate: Boolean
)

object AppUpdateManager {

    const val CHANNEL_ID = "dewleaf_app_updates_v2"
    const val EXTRA_TRIGGER_UPDATE_DOWNLOAD = "extra_trigger_update_download"
    private const val UPDATE_NOTIFICATION_ID = 9001
    private const val CHECK_ALARM_REQUEST_CODE = 9101

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun defaultFeedUrl(context: Context): String =
        runCatching { context.getString(R.string.default_update_feed_url).trim() }.getOrDefault("")

    fun normalizeFeedUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        return if (!trimmed.startsWith("https://", ignoreCase = true) &&
            !trimmed.startsWith("http://", ignoreCase = true)
        ) {
            "https://$trimmed"
        } else {
            trimmed
        }
    }

    fun effectiveFeedUrl(context: Context, savedFeedUrl: String): String =
        normalizeFeedUrl(savedFeedUrl).ifBlank { defaultFeedUrl(context) }

    fun parseUpdateManifest(jsonText: String): RemoteAppUpdate? {
        if (jsonText.isBlank()) return null
        return runCatching {
            val json = JSONObject(jsonText)
            val versionCode = json.optInt("versionCode", -1)
            val versionName = json.optString("versionName", "").trim()
            val apkUrl = json.optString("apkUrl", "").trim()
            val changelog = json.optString("changelog", "Performance and stability improvements.").trim()
            val forceUpdate = json.optBoolean("forceUpdate", false)
            if (versionCode <= 0 || versionName.isBlank()) return null
            RemoteAppUpdate(
                versionCode = versionCode,
                versionName = versionName,
                apkUrl = apkUrl,
                changelog = changelog,
                forceUpdate = forceUpdate
            )
        }.getOrNull()
    }

    fun isNewerVersion(
        remoteVersionCode: Int,
        currentVersionCode: Int = BuildConfig.VERSION_CODE
    ): Boolean = remoteVersionCode > currentVersionCode

    fun hasValidDownloadUrl(apkUrl: String): Boolean {
        val trimmed = apkUrl.trim()
        return (trimmed.startsWith("https://") || trimmed.startsWith("http://")) &&
            !trimmed.contains("REPLACE_WITH_")
    }

    suspend fun fetchManifest(feedUrl: String): Result<RemoteAppUpdate?> = withContext(Dispatchers.IO) {
        val cleanUrl = normalizeFeedUrl(feedUrl)
        if (!cleanUrl.startsWith("https://") && !cleanUrl.startsWith("http://")) {
            return@withContext Result.failure(IllegalArgumentException("Enter a valid https:// update.json URL"))
        }
        val firstAttempt = executeManifestRequest(cleanUrl)
        if (firstAttempt.isSuccess) return@withContext firstAttempt

        // If a stale GitHub ?token= query failed, retry once without query params
        val stripped = cleanUrl.substringBefore("?").replace("/refs/heads/", "/")
        if (stripped != cleanUrl) {
            val retryAttempt = executeManifestRequest(stripped)
            if (retryAttempt.isSuccess) return@withContext retryAttempt
        }
        firstAttempt
    }

    private fun executeManifestRequest(url: String): Result<RemoteAppUpdate?> = runCatching {
        val request = Request.Builder()
            .url(url)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .header("Accept", "application/json")
            .header("User-Agent", "DewLeaf-Android/${BuildConfig.VERSION_NAME}")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                error("HTTP ${response.code}")
            }
            val body = response.body?.string().orEmpty()
            parseUpdateManifest(body) ?: error("Invalid update.json format")
        }
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.update_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.update_channel_description)
                enableVibration(true)
                enableLights(true)
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    fun areNotificationsEnabled(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun postUpdateNotification(context: Context, update: RemoteAppUpdate): Boolean {
        ensureChannel(context)
        if (!areNotificationsEnabled(context)) return false

        val targetIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_TRIGGER_UPDATE_DOWNLOAD, true)
        }

        val contentIntent = PendingIntent.getActivity(
            context,
            UPDATE_NOTIFICATION_ID,
            targetIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val summary = update.changelog.ifBlank {
            "Tap to download DewLeaf v${update.versionName}"
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_leaf)
            .setColor(0xFF10B981.toInt())
            .setContentTitle("DewLeaf Update Ready — v${update.versionName}")
            .setContentText(summary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()

        return runCatching {
            NotificationManagerCompat.from(context).notify(UPDATE_NOTIFICATION_ID, notification)
            true
        }.getOrDefault(false)
    }

    fun openNotificationSettings(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        runCatching { context.startActivity(intent) }
    }

    suspend fun resolveDirectApkDownload(apkUrl: String): Result<String> = withContext(Dispatchers.IO) {
        val trimmed = apkUrl.trim()
        if (!hasValidDownloadUrl(trimmed)) {
            return@withContext Result.failure(IllegalStateException("NO_RELEASE_APK"))
        }
        val lower = trimmed.lowercase()
        if (lower.endsWith(".apk") || lower.contains(".apk?") || lower.contains("/releases/download/")) {
            return@withContext Result.success(trimmed)
        }

        // Handle GitHub repository releases page URLs (e.g. https://github.com/user/repo/releases/latest)
        val ghMatch = Regex("""https?://github\.com/([^/]+)/([^/]+)/releases(?:/.*)?""", RegexOption.IGNORE_CASE)
            .find(trimmed)
        if (ghMatch != null) {
            val owner = ghMatch.groupValues[1]
            val repo = ghMatch.groupValues[2]
            val apiUrl = "https://api.github.com/repos/$owner/$repo/releases/latest"
            val apiResult = fetchApkAssetFromGitHubReleaseApi(apiUrl)
            if (apiResult.isSuccess) return@withContext apiResult
            val listApiUrl = "https://api.github.com/repos/$owner/$repo/releases?per_page=1"
            val listResult = fetchApkAssetFromGitHubReleasesListApi(listApiUrl)
            if (listResult.isSuccess) return@withContext listResult
            return@withContext Result.failure(IllegalStateException("NO_RELEASE_APK"))
        }

        // Otherwise check if HEAD points to a binary APK stream
        val isApkStream = runCatching {
            val req = Request.Builder()
                .url(trimmed)
                .head()
                .header("User-Agent", "DewLeaf-Android/${BuildConfig.VERSION_NAME}")
                .build()
            client.newCall(req).execute().use { resp ->
                val ct = resp.header("Content-Type").orEmpty().lowercase()
                resp.isSuccessful && (ct.contains("android.package-archive") || ct.contains("octet-stream"))
            }
        }.getOrDefault(false)

        if (isApkStream) {
            Result.success(trimmed)
        } else {
            Result.failure(IllegalStateException("WEB_URL:$trimmed"))
        }
    }

    private fun fetchApkAssetFromGitHubReleaseApi(apiUrl: String): Result<String> = runCatching {
        val req = Request.Builder()
            .url(apiUrl)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "DewLeaf-Android/${BuildConfig.VERSION_NAME}")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("NO_RELEASE_APK")
            val json = JSONObject(resp.body?.string().orEmpty())
            extractApkDownloadUrlFromReleaseJson(json) ?: error("NO_RELEASE_APK")
        }
    }

    private fun fetchApkAssetFromGitHubReleasesListApi(apiUrl: String): Result<String> = runCatching {
        val req = Request.Builder()
            .url(apiUrl)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "DewLeaf-Android/${BuildConfig.VERSION_NAME}")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("NO_RELEASE_APK")
            val arr = org.json.JSONArray(resp.body?.string().orEmpty())
            if (arr.length() == 0) error("NO_RELEASE_APK")
            extractApkDownloadUrlFromReleaseJson(arr.getJSONObject(0)) ?: error("NO_RELEASE_APK")
        }
    }

    fun extractApkDownloadUrlFromReleaseJson(releaseJson: JSONObject): String? {
        val assets = releaseJson.optJSONArray("assets") ?: return null
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name", "").lowercase()
            val contentType = asset.optString("content_type", "").lowercase()
            val url = asset.optString("browser_download_url", "").trim()
            if (url.isNotBlank() && (name.endsWith(".apk") || contentType.contains("android.package-archive"))) {
                return url
            }
        }
        return null
    }

    fun openUpdateUrl(context: Context, apkUrl: String): Boolean {
        if (!hasValidDownloadUrl(apkUrl)) return false
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(apkUrl.trim())).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun schedulePeriodicChecks(context: Context, enabled: Boolean) {
        ensureChannel(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, AppUpdateCheckReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            CHECK_ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.cancel(pendingIntent)
        if (enabled) {
            val firstTrigger = System.currentTimeMillis() + AlarmManager.INTERVAL_HALF_DAY
            alarmManager.setInexactRepeating(
                AlarmManager.RTC_WAKEUP,
                firstTrigger,
                AlarmManager.INTERVAL_HALF_DAY,
                pendingIntent
            )
        }
    }
}
