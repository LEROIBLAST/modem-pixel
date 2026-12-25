package com.modempixel.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.modempixel.app.R
import com.modempixel.app.core.ModemController
import com.modempixel.app.core.Prefs
import com.modempixel.app.core.ShellBridge
import com.modempixel.app.ui.MainActivity

/**
 * 100% event-driven background service — zero polling loops, zero AlarmManager wakeups,
 * zero location/GPS access. Sleeps at 0.0% CPU until the OS delivers a real state event:
 *  - Wi-Fi connected / lost
 *  - Screen OFF / ON (with a 45s debounce to prevent modem flapping)
 *  - Battery LOW / OKAY
 */
class ModemGuardService : Service() {

    private lateinit var prefs: Prefs
    private lateinit var connectivityManager: ConnectivityManager
    private lateinit var powerManager: PowerManager

    private val mainHandler = Handler(Looper.getMainLooper())
    private var wifiConnected = false
    private var batteryLow = false
    private var screenOff = false
    private var receiversRegistered = false

    private val screenOffRunnable = Runnable {
        if (!prefs.enabled || !screenOff) return@Runnable
        if (prefs.lteScreenOff && !wifiConnected) {
            ModemController.setForceLte(true, prefs, "4G forcée (veille)")
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            wifiConnected = true
            mainHandler.removeCallbacks(screenOffRunnable)
            applyCurrentState(reasonWifi = "Data coupée (Wi-Fi)")
        }

        override fun onLost(network: Network) {
            wifiConnected = isWifiCurrentlyConnected()
            if (!wifiConnected) {
                applyCurrentState(reasonWifi = "Data réactivée (hors Wi-Fi)")
            }
        }
    }

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!prefs.enabled) return
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    screenOff = true
                    mainHandler.removeCallbacks(screenOffRunnable)
                    if (prefs.lteScreenOff && !prefs.forceLteAlways && !batteryLow && !wifiConnected) {
                        // Debounce prevents modem flapping on quick lock/unlock
                        mainHandler.postDelayed(screenOffRunnable, SCREEN_OFF_DEBOUNCE_MS)
                    }
                }

                Intent.ACTION_SCREEN_ON -> {
                    screenOff = false
                    mainHandler.removeCallbacks(screenOffRunnable)
                    if (!prefs.forceLteAlways && !batteryLow) {
                        ModemController.setForceLte(false, prefs, "5G auto (écran actif)")
                    }
                }

                Intent.ACTION_BATTERY_LOW -> {
                    batteryLow = true
                    if (prefs.lteOnLowBattery) {
                        ModemController.setForceLte(true, prefs, "4G forcée (batterie faible)")
                    }
                }

                Intent.ACTION_BATTERY_OKAY -> {
                    batteryLow = false
                    if (!prefs.forceLteAlways && !(screenOff && prefs.lteScreenOff)) {
                        ModemController.setForceLte(false, prefs, "5G auto (batterie OK)")
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        connectivityManager = getSystemService(ConnectivityManager::class.java)
        powerManager = getSystemService(PowerManager::class.java)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!prefs.enabled) {
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildSilentNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        ShellBridge.bindShizukuIfReady()

        if (!receiversRegistered) {
            registerListeners()
            receiversRegistered = true
        }

        // Sync initial state once immediately
        wifiConnected = isWifiCurrentlyConnected()
        screenOff = !powerManager.isInteractive
        batteryLow = isBatteryLowNow()

        if (intent?.action == ACTION_REFRESH) {
            ModemController.resetCache()
        }
        applyCurrentState(reasonWifi = if (wifiConnected) "Data coupée (Wi-Fi)" else "Data active")

        return START_STICKY
    }

    private fun applyCurrentState(reasonWifi: String) {
        if (!prefs.enabled) return

        // 1) Disable mobile_data_always_on when Wi-Fi optimization is active
        ModemController.setMobileDataAlwaysOn(!prefs.wifiSavesData, prefs)

        // 2) Toggle cellular data strictly with Wi-Fi state
        if (prefs.wifiSavesData) {
            ModemController.setMobileDataEnabled(!wifiConnected, prefs, reasonWifi)
        } else {
            ModemController.setMobileDataEnabled(true, prefs, "Data maintenue active")
        }

        // 3) Preferred network mode (4G/LTE vs 5G auto)
        val shouldForceLte = prefs.forceLteAlways ||
            (prefs.lteOnLowBattery && batteryLow) ||
            (prefs.lteScreenOff && screenOff && !wifiConnected)

        val lteReason = when {
            prefs.forceLteAlways -> "4G permanente active"
            prefs.lteOnLowBattery && batteryLow -> "4G forcée (batterie faible)"
            prefs.lteScreenOff && screenOff -> "4G forcée (veille)"
            else -> "5G auto active"
        }
        ModemController.setForceLte(shouldForceLte, prefs, lteReason)
    }

    private fun registerListeners() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_BATTERY_LOW)
            addAction(Intent.ACTION_BATTERY_OKAY)
        }
        registerReceiver(systemReceiver, filter, RECEIVER_NOT_EXPORTED)

        val wifiRequest = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        connectivityManager.registerNetworkCallback(wifiRequest, networkCallback)
    }

    private fun unregisterListeners() {
        if (!receiversRegistered) return
        receiversRegistered = false
        try {
            unregisterReceiver(systemReceiver)
        } catch (_: Throwable) {
        }
        try {
            connectivityManager.unregisterNetworkCallback(networkCallback)
        } catch (_: Throwable) {
        }
    }

    private fun isWifiCurrentlyConnected(): Boolean {
        val active = connectivityManager.activeNetwork ?: return false
        val caps = connectivityManager.getNetworkCapabilities(active) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    private fun isBatteryLowNow(): Boolean {
        val bm = getSystemService(BatteryManager::class.java)
        val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return pct in 1..20
    }

    private fun createNotificationChannel() {
        val mgr = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
            setSound(null, null)
            lockscreenVisibility = Notification.VISIBILITY_SECRET
        }
        mgr.createNotificationChannel(channel)
    }

    private fun buildSilentNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_modem_tile)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.notif_active_text))
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(openIntent)
            .build()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(screenOffRunnable)
        unregisterListeners()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "modem_guard_silent"
        private const val NOTIFICATION_ID = 1001
        private const val SCREEN_OFF_DEBOUNCE_MS = 45_000L
        const val ACTION_REFRESH = "com.modempixel.app.ACTION_REFRESH"

        fun startOrRefresh(context: Context) {
            val intent = Intent(context, ModemGuardService::class.java).apply {
                action = ACTION_REFRESH
            }
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ModemGuardService::class.java))
        }
    }
}
