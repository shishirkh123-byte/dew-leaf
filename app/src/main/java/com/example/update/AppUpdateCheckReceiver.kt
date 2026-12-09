package com.example.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.local.BrowserPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AppUpdateCheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = BrowserPreferences(context)
                val settings = prefs.settings.first()
                val feedUrl = AppUpdateManager.effectiveFeedUrl(context, settings.updateFeedUrl)
                if (feedUrl.isBlank()) return@launch

                val remote = AppUpdateManager.fetchManifest(feedUrl).getOrNull() ?: return@launch
                if (AppUpdateManager.isNewerVersion(remote.versionCode) &&
                    remote.versionCode > settings.lastNotifiedUpdateCode
                ) {
                    if (AppUpdateManager.postUpdateNotification(context, remote)) {
                        prefs.setLastNotifiedUpdateCode(remote.versionCode)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
