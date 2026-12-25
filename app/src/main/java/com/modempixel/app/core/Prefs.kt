package com.modempixel.app.core

import android.content.Context
import android.content.SharedPreferences

/**
 * Ultra-lightweight preference store backed by a single SharedPreferences file.
 * Zero database or serialization overhead.
 */
class Prefs(context: Context) {

    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = sp.getBoolean(KEY_ENABLED, false)
        set(value) = sp.edit().putBoolean(KEY_ENABLED, value).apply()

    /** Disables mobile_data_always_on and cuts cellular data while Wi-Fi is connected. */
    var wifiSavesData: Boolean
        get() = sp.getBoolean(KEY_WIFI_SAVES_DATA, true)
        set(value) = sp.edit().putBoolean(KEY_WIFI_SAVES_DATA, value).apply()

    /** Switches preferred network to LTE/4G (no 5G) after screen-off debounce. */
    var lteScreenOff: Boolean
        get() = sp.getBoolean(KEY_LTE_SCREEN_OFF, true)
        set(value) = sp.edit().putBoolean(KEY_LTE_SCREEN_OFF, value).apply()

    /** Keeps 5G disabled permanently (forces 4G/LTE). */
    var forceLteAlways: Boolean
        get() = sp.getBoolean(KEY_FORCE_LTE_ALWAYS, false)
        set(value) = sp.edit().putBoolean(KEY_FORCE_LTE_ALWAYS, value).apply()

    /** Forces 4G/LTE when battery drops below low-battery threshold. */
    var lteOnLowBattery: Boolean
        get() = sp.getBoolean(KEY_LTE_LOW_BATTERY, true)
        set(value) = sp.edit().putBoolean(KEY_LTE_LOW_BATTERY, value).apply()

    var lastAction: String
        get() = sp.getString(KEY_LAST_ACTION, "Aucune action") ?: "Aucune action"
        set(value) = sp.edit().putString(KEY_LAST_ACTION, value).apply()

    companion object {
        private const val FILE_NAME = "modem_pixel_prefs"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_WIFI_SAVES_DATA = "wifi_saves_data"
        private const val KEY_LTE_SCREEN_OFF = "lte_screen_off"
        private const val KEY_FORCE_LTE_ALWAYS = "force_lte_always"
        private const val KEY_LTE_LOW_BATTERY = "lte_low_battery"
        private const val KEY_LAST_ACTION = "last_action"
    }
}
