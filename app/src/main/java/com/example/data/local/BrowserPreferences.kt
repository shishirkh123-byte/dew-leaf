package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "noor_browser_prefs")

data class BrowserSettings(
    val isNightScene: Boolean = true,
    val aiShieldEnabled: Boolean = false,
    val adBlockEnabled: Boolean = true,
    val autoHideBottomBar: Boolean = true,
    val namazNotificationsEnabled: Boolean = true,
    val selectedCityIndex: Int = 0,
    val updateFeedUrl: String = "",
    val lastNotifiedUpdateCode: Int = 0,
    val hasPromptedNotificationPermission: Boolean = false
)

class BrowserPreferences(private val context: Context) {
    private object Keys {
        val NIGHT_SCENE = booleanPreferencesKey("night_scene")
        val AI_SHIELD = booleanPreferencesKey("ai_shield")
        val AD_BLOCK = booleanPreferencesKey("ad_block")
        val AUTO_HIDE_BAR = booleanPreferencesKey("auto_hide_bottom_bar")
        val NAMAZ_NOTIFS = booleanPreferencesKey("namaz_notifs")
        val CITY_INDEX = intPreferencesKey("city_index")
        val UPDATE_FEED_URL = stringPreferencesKey("update_feed_url")
        val LAST_NOTIFIED_UPDATE_CODE = intPreferencesKey("last_notified_update_code")
        val HAS_PROMPTED_NOTIF_PERMISSION = booleanPreferencesKey("has_prompted_notif_permission")
    }

    val settings: Flow<BrowserSettings> = context.dataStore.data.map { prefs ->
        BrowserSettings(
            isNightScene = prefs[Keys.NIGHT_SCENE] ?: true,
            aiShieldEnabled = false,
            adBlockEnabled = prefs[Keys.AD_BLOCK] ?: true,
            autoHideBottomBar = prefs[Keys.AUTO_HIDE_BAR] ?: true,
            namazNotificationsEnabled = prefs[Keys.NAMAZ_NOTIFS] ?: true,
            selectedCityIndex = prefs[Keys.CITY_INDEX] ?: 0,
            updateFeedUrl = prefs[Keys.UPDATE_FEED_URL] ?: "",
            lastNotifiedUpdateCode = prefs[Keys.LAST_NOTIFIED_UPDATE_CODE] ?: 0,
            hasPromptedNotificationPermission = prefs[Keys.HAS_PROMPTED_NOTIF_PERMISSION] ?: false
        )
    }

    suspend fun setNightScene(isNight: Boolean) {
        context.dataStore.edit { it[Keys.NIGHT_SCENE] = isNight }
    }

    suspend fun setAiShieldEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AI_SHIELD] = enabled }
    }

    suspend fun setAdBlockEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AD_BLOCK] = enabled }
    }

    suspend fun setAutoHideBottomBar(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_HIDE_BAR] = enabled }
    }

    suspend fun setNamazNotificationsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.NAMAZ_NOTIFS] = enabled }
    }

    suspend fun setCityIndex(index: Int) {
        context.dataStore.edit { it[Keys.CITY_INDEX] = index }
    }

    suspend fun setUpdateFeedUrl(url: String) {
        context.dataStore.edit { it[Keys.UPDATE_FEED_URL] = url.trim() }
    }

    suspend fun setLastNotifiedUpdateCode(versionCode: Int) {
        context.dataStore.edit { it[Keys.LAST_NOTIFIED_UPDATE_CODE] = versionCode }
    }

    suspend fun setHasPromptedNotificationPermission(prompted: Boolean) {
        context.dataStore.edit { it[Keys.HAS_PROMPTED_NOTIF_PERMISSION] = prompted }
    }
}
