package com.example.download

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.Locale

class DownloadForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observerJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastNotifyAtMs: Long = 0L
    private var isStartedForeground: Boolean = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val downloader = DownloadEngineHolder.get(this)

        if (intent?.action == ACTION_PAUSE_ALL) {
            downloader.pauseAllActive()
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }

        val currentActive = downloader.activeDownloads.value.filter { it.isActiveState() }
        if (currentActive.isEmpty()) {
            // Android requires startForeground() within seconds if started via startForegroundService.
            promoteToForeground(buildProgressNotification(emptyList()))
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }

        promoteToForeground(buildProgressNotification(currentActive))
        acquireWakeLockIfNeeded()
        startObserving(downloader)
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Intentionally do nothing while downloads are active so swiping DewLeaf from recents
        // does not kill running background downloads.
        super.onTaskRemoved(rootIntent)
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15+ dataSync FGS time limit safeguard: pause cleanly and preserve downloaded chunks.
        DownloadEngineHolder.get(this).pauseAllActive()
        releaseWakeLock()
        stopForegroundCompat()
        stopSelf(startId)
    }

    override fun onDestroy() {
        observerJob?.cancel()
        observerJob = null
        releaseWakeLock()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startObserving(downloader: MultiChunkDownloader) {
        if (observerJob?.isActive == true) return
        observerJob = serviceScope.launch {
            downloader.activeDownloads.collectLatest { list ->
                val active = list.filter { it.isActiveState() }
                if (active.isEmpty()) {
                    releaseWakeLock()
                    stopForegroundCompat()
                    stopSelf()
                    return@collectLatest
                }

                acquireWakeLockIfNeeded()
                val now = SystemClock.elapsedRealtime()
                if (now - lastNotifyAtMs >= 650L) {
                    lastNotifyAtMs = now
                    val notification = buildProgressNotification(active)
                    if (!isStartedForeground) {
                        promoteToForeground(notification)
                    } else {
                        runCatching {
                            NotificationManagerCompat.from(this@DownloadForegroundService)
                                .notify(PROGRESS_NOTIFICATION_ID, notification)
                        }
                    }
                }
            }
        }
    }

    private fun promoteToForeground(notification: Notification) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    PROGRESS_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(PROGRESS_NOTIFICATION_ID, notification)
            }
            isStartedForeground = true
        }
    }

    private fun stopForegroundCompat() {
        releaseWakeLock()
        if (isStartedForeground) {
            runCatching {
                stopForeground(STOP_FOREGROUND_REMOVE)
            }
            isStartedForeground = false
        }
    }

    private fun acquireWakeLockIfNeeded() {
        if (wakeLock?.isHeld == true) return
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DewLeaf:DownloadLock").apply {
                setReferenceCounted(false)
                acquire(30 * 60 * 1000L)
            }
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
        wakeLock = null
    }

    private fun buildProgressNotification(active: List<ActiveDownloadItem>): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            this,
            901,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val pauseIntent = Intent(this, DownloadForegroundService::class.java).apply {
            action = ACTION_PAUSE_ALL
        }
        val pausePendingIntent = PendingIntent.getService(
            this,
            902,
            pauseIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title: String
        val contentText: String
        val progressPercent: Int
        val indeterminate: Boolean

        if (active.isEmpty()) {
            title = "DewLeaf Downloads"
            contentText = "Preparing download…"
            progressPercent = 0
            indeterminate = true
        } else if (active.size == 1) {
            val item = active.first()
            title = item.filename
            val total = item.totalBytes
            val done = item.downloadedBytes
            indeterminate = total <= 0L || item.status == DownloadStatus.PROBING
            progressPercent = if (total > 0L) ((done * 100L) / total).toInt().coerceIn(0, 100) else 0
            val speed = formatSpeed(item.speedBytesPerSec)
            contentText = when (item.status) {
                DownloadStatus.PROBING -> "Connecting…"
                DownloadStatus.MERGING -> "Saving file…"
                else -> {
                    val sizeText = if (total > 0L) "${formatBytes(done)} / ${formatBytes(total)}" else formatBytes(done)
                    if (speed.isNotBlank()) "$progressPercent% · $sizeText · $speed" else "$progressPercent% · $sizeText"
                }
            }
        } else {
            val totalBytes = active.sumOf { it.totalBytes.coerceAtLeast(0L) }
            val doneBytes = active.sumOf { it.downloadedBytes.coerceAtLeast(0L) }
            val speedBytes = active.sumOf { it.speedBytesPerSec.coerceAtLeast(0L) }
            indeterminate = totalBytes <= 0L
            progressPercent = if (totalBytes > 0L) ((doneBytes * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0
            val speed = formatSpeed(speedBytes)
            title = "${active.size} downloads active"
            contentText = if (speed.isNotBlank()) "$progressPercent% · $speed" else "$progressPercent% · ${formatBytes(doneBytes)}"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_leaf)
            .setColor(0xFF10B981.toInt())
            .setContentTitle(title)
            .setContentText(contentText)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setProgress(100, progressPercent, indeterminate)
            .setContentIntent(contentIntent)
            .addAction(
                R.drawable.ic_notification_leaf,
                getString(R.string.download_pause_all_action),
                pausePendingIntent
            )
            .build()
    }

    private fun ActiveDownloadItem.isActiveState(): Boolean {
        return status == DownloadStatus.PROBING ||
            status == DownloadStatus.DOWNLOADING ||
            status == DownloadStatus.MERGING
    }

    companion object {
        const val CHANNEL_ID = "dewleaf_downloads_channel"
        const val PROGRESS_NOTIFICATION_ID = 7001
        const val ACTION_SYNC = "com.example.download.ACTION_SYNC"
        const val ACTION_PAUSE_ALL = "com.example.download.ACTION_PAUSE_ALL"

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (nm.getNotificationChannel(CHANNEL_ID) != null) return
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.download_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = context.getString(R.string.download_channel_description)
                    setShowBadge(false)
                    enableVibration(false)
                }
                nm.createNotificationChannel(channel)
            }
        }

        fun startOrSync(context: Context) {
            ensureChannel(context)
            runCatching {
                val intent = Intent(context, DownloadForegroundService::class.java).apply {
                    action = ACTION_SYNC
                }
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun postCompletedNotification(context: Context, filename: String, totalBytes: Long, id: String) {
            ensureChannel(context)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) return
            }

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val contentIntent = PendingIntent.getActivity(
                context,
                id.hashCode(),
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val subtitle = if (totalBytes > 0L) {
                "Download complete · ${formatBytes(totalBytes)}"
            } else {
                "Download complete"
            }

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_leaf)
                .setColor(0xFF10B981.toInt())
                .setContentTitle(filename)
                .setContentText(subtitle)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(contentIntent)
                .build()

            runCatching {
                NotificationManagerCompat.from(context).notify(7100 + (id.hashCode() and 0x3FF), notification)
            }
        }

        private fun formatBytes(bytes: Long): String {
            if (bytes < 1024L) return "$bytes B"
            val kb = bytes / 1024.0
            if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
            val mb = kb / 1024.0
            if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
            return String.format(Locale.US, "%.2f GB", mb / 1024.0)
        }

        private fun formatSpeed(bytesPerSec: Long): String {
            if (bytesPerSec <= 0L) return ""
            val kb = bytesPerSec / 1024.0
            if (kb < 1024.0) return String.format(Locale.US, "%.0f KB/s", kb)
            return String.format(Locale.US, "%.1f MB/s", kb / 1024.0)
        }
    }
}
