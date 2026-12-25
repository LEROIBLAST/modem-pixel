package com.modempixel.app.core

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Translates high-level modem optimization states into exact, minimal Android shell commands.
 * Targets Pixel 6 / 7 / 8 (Exynos 5123 / 5300) running Android 12–15+.
 */
object ModemController {

    // Standard TelephonyManager NETWORK_TYPE_BITMASK_* values (bit index = networkType - 1)
    private const val MASK_GPRS = 1L shl 0          // 1
    private const val MASK_EDGE = 1L shl 1          // 2
    private const val MASK_UMTS = 1L shl 2          // 4
    private const val MASK_HSDPA = 1L shl 7         // 128
    private const val MASK_HSUPA = 1L shl 8         // 256
    private const val MASK_HSPA = 1L shl 9          // 512
    private const val MASK_LTE = 1L shl 12          // 4096
    private const val MASK_HSPAP = 1L shl 14        // 16384
    private const val MASK_GSM = 1L shl 15          // 32768
    private const val MASK_LTE_CA = 1L shl 18       // 262144
    private const val MASK_NR = 1L shl 19           // 524288

    private const val BITMASK_4G_NO_5G: Long =
        MASK_GPRS or MASK_EDGE or MASK_UMTS or MASK_HSDPA or MASK_HSUPA or
            MASK_HSPA or MASK_LTE or MASK_HSPAP or MASK_GSM or MASK_LTE_CA

    private const val BITMASK_5G_AUTO: Long = BITMASK_4G_NO_5G or MASK_NR

    private val BITSTR_4G_ONLY: String = BITMASK_4G_NO_5G.toString(2)
    private val BITSTR_5G_AUTO: String = BITMASK_5G_AUTO.toString(2)

    @Volatile
    private var lastLteForced: Boolean? = null

    @Volatile
    private var lastDataDisabledForWifi: Boolean? = null

    @Volatile
    private var lastAlwaysOnZero: Boolean? = null

    fun resetCache() {
        lastLteForced = null
        lastDataDisabledForWifi = null
        lastAlwaysOnZero = null
    }

    /**
     * Prevents the Exynos modem from staying powered alongside Wi-Fi.
     */
    fun setMobileDataAlwaysOn(enabled: Boolean, prefs: Prefs) {
        val wantZero = !enabled
        if (lastAlwaysOnZero == wantZero) return
        val value = if (enabled) 1 else 0
        ShellBridge.runAsync("settings put global mobile_data_always_on $value") { ok ->
            if (ok) {
                lastAlwaysOnZero = wantZero
                stamp(prefs, if (enabled) "Always-on restauré" else "Modem veille Wi-Fi actif")
            }
        }
    }

    /**
     * Cuts or restores mobile data strictly on Wi-Fi connect/disconnect events.
     */
    fun setMobileDataEnabled(enabled: Boolean, prefs: Prefs, reason: String) {
        val wantDisabled = !enabled
        if (lastDataDisabledForWifi == wantDisabled) return
        val cmd = if (enabled) "svc data enable" else "svc data disable"
        ShellBridge.runAsync(cmd) { ok ->
            if (ok) {
                lastDataDisabledForWifi = wantDisabled
                stamp(prefs, reason)
            }
        }
    }

    /**
     * Switches between 4G/LTE (no 5G NR) and 5G/LTE auto on demand.
     * Avoids redundant radio commands so the modem never flaps unnecessarily.
     */
    fun setForceLte(forceLte: Boolean, prefs: Prefs, reason: String) {
        if (lastLteForced == forceLte) return
        val bits = if (forceLte) BITSTR_4G_ONLY else BITSTR_5G_AUTO
        val legacyMode = if (forceLte) 9 else 27
        val cmd =
            "cmd phone set-allowed-network-types-for-users -s 0 $bits || " +
                "settings put global preferred_network_mode $legacyMode"
        ShellBridge.runAsync(cmd) { ok ->
            if (ok) {
                lastLteForced = forceLte
                stamp(prefs, reason)
            }
        }
    }

    /**
     * Restores default Pixel modem behavior when user disables protection.
     */
    fun restoreDefaults(prefs: Prefs) {
        resetCache()
        val cmd =
            "settings put global mobile_data_always_on 1; " +
                "svc data enable; " +
                "cmd phone set-allowed-network-types-for-users -s 0 $BITSTR_5G_AUTO"
        ShellBridge.runAsync(cmd) { ok ->
            if (ok) {
                stamp(prefs, "Paramètres modem restaurés")
            }
        }
    }

    private fun stamp(prefs: Prefs, message: String) {
        val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        prefs.lastAction = "$time · $message"
    }
}
