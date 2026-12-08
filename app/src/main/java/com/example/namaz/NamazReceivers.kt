package com.example.namaz

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.local.BrowserPreferences
import com.example.update.AppUpdateManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class NamazAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val waqt = intent.getStringExtra(NamazNotificationScheduler.EXTRA_WAQT_NAME) ?: "Namaz"
        val time = intent.getStringExtra(NamazNotificationScheduler.EXTRA_WAQT_TIME) ?: ""
        val city = intent.getStringExtra(NamazNotificationScheduler.EXTRA_CITY_NAME) ?: "Dhaka"
        NamazNotificationScheduler.postNotification(context, waqt, time, city)

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = BrowserPreferences(context).settings.first()
                NamazNotificationScheduler.scheduleDailyReminders(
                    context = context,
                    cityIndex = settings.selectedCityIndex,
                    enabled = settings.namazNotificationsEnabled
                )
            } finally {
                pendingResult.finish()
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = BrowserPreferences(context).settings.first()
                NamazNotificationScheduler.scheduleDailyReminders(
                    context = context,
                    cityIndex = settings.selectedCityIndex,
                    enabled = settings.namazNotificationsEnabled
                )
                AppUpdateManager.schedulePeriodicChecks(
                    context = context,
                    enabled = AppUpdateManager.effectiveFeedUrl(context, settings.updateFeedUrl).isNotBlank()
                )
            } finally {
                pendingResult.finish()
            }
        }
    }
}
