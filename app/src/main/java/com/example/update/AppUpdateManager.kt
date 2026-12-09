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

    const val CHANNEL_ID = "dewleaf_app_updates_channel"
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

    fun effectiveFeedUrl(context: Context, savedFeedUrl: String): String =
        savedFeedUrl.trim().ifBlank { defaultFeedUrl(context) }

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
        val cleanUrl = feedUrl.trim()
        if (!cleanUrl.startsWith("https://") && !cleanUrl.startsWith("http://")) {
            return@withContext Result.failure(IllegalArgumentException("Enter a valid https:// update.json URL"))
        }
        runCatching {
            val request = Request.Builder()
                .url(cleanUrl)
                .cacheControl(CacheControl.FORCE_NETWORK)
                .header("Accept", "application/json")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("HTTP ${response.code}")
                }
                val body = response.body?.string().orEmpty()
                parseUpdateManifest(body) ?: error("Invalid update.json format")
            }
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
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    fun postUpdateNotification(context: Context, update: RemoteAppUpdate): Boolean {
        ensureChannel(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }

        val targetIntent = if (hasValidDownloadUrl(update.apkUrl)) {
            Intent(Intent.ACTION_VIEW, Uri.parse(update.apkUrl)).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
        } else {
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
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
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()

        return runCatching {
            NotificationManagerCompat.from(context).notify(UPDATE_NOTIFICATION_ID, notification)
            true
        }.getOrDefault(false)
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
