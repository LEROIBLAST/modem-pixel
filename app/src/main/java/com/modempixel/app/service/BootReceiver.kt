package com.modempixel.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.modempixel.app.core.Prefs

/**
 * Re-arms ModemGuardService silently after reboot if protection was enabled.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_LOCKED_BOOT_COMPLETED
        ) return

        val prefs = Prefs(context)
        if (prefs.enabled) {
            ModemGuardService.startOrRefresh(context)
        }
    }
}
