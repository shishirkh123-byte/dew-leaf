package com.example.namaz

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

object NamazNotificationScheduler {

    const val CHANNEL_ID = "namaz_waqt_channel"
    const val EXTRA_WAQT_NAME = "extra_waqt_name"
    const val EXTRA_WAQT_TIME = "extra_waqt_time"
    const val EXTRA_CITY_NAME = "extra_city_name"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = context.getString(R.string.namaz_channel_name)
            val desc = context.getString(R.string.namaz_channel_description)
            val channel = NotificationChannel(
                CHANNEL_ID,
                name,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = desc
                enableVibration(true)
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    fun scheduleDailyReminders(context: Context, cityIndex: Int, enabled: Boolean) {
        ensureChannel(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val schedule = NamazTimeCalculator.computeSchedule(cityIndex)
        val now = System.currentTimeMillis()

        schedule.waqtList.forEachIndexed { idx, waqt ->
            val intent = Intent(context, NamazAlarmReceiver::class.java).apply {
                putExtra(EXTRA_WAQT_NAME, waqt.name)
                putExtra(EXTRA_WAQT_TIME, waqt.displayTime)
                putExtra(EXTRA_CITY_NAME, schedule.city.name)
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                400 + idx,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            alarmManager.cancel(pendingIntent)
            if (enabled) {
                val triggerMillis = if (waqt.triggerAtMillis > now) {
                    waqt.triggerAtMillis
                } else {
                    waqt.triggerAtMillis + 24 * 3600_000L
                }
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerMillis,
                    pendingIntent
                )
            }
        }
    }

    fun postNotification(context: Context, waqtName: String, displayTime: String, cityName: String) {
        ensureChannel(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            100,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_leaf)
            .setColor(0xFF10B981.toInt())
            .setContentTitle("$waqtName Waqt — $displayTime")
            .setContentText("Peaceful Namaz reminder for $cityName. Take a quiet moment to pray.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()

        NotificationManagerCompat.from(context).notify(waqtName.hashCode(), notification)
    }

    fun playGentleChime() {
        Thread {
            runCatching {
                val sampleRate = 22050
                val durationSec = 0.65
                val numSamples = (sampleRate * durationSec).toInt()
                val pcm = ShortArray(numSamples)
                for (i in 0 until numSamples) {
                    val t = i.toDouble() / sampleRate
                    val env = exp(-t * 4.5)
                    val tone = sin(2.0 * PI * 528.0 * t) * 0.6 + sin(2.0 * PI * 792.0 * t) * 0.4
                    pcm[i] = (tone * env * Short.MAX_VALUE * 0.25).toInt().toShort()
                }
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(pcm.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(pcm, 0, pcm.size)
                track.play()
                Thread.sleep(700)
                track.release()
            }
        }.start()
    }
}
