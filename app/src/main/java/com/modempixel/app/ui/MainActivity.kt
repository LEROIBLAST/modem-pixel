package com.modempixel.app.ui

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.modempixel.app.R
import com.modempixel.app.core.ModemController
import com.modempixel.app.core.Prefs
import com.modempixel.app.core.ShellBridge
import com.modempixel.app.service.ModemGuardService
import rikka.shizuku.Shizuku

/**
 * Single-screen pure black AMOLED UI.
 * No background timers, no animations, no unnecessary widgets.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs

    private lateinit var tvStatusBadge: TextView
    private lateinit var tvModeValue: TextView
    private lateinit var tvLastAction: TextView
    private lateinit var btnShizuku: Button

    private lateinit var swMaster: Switch
    private lateinit var swWifiData: Switch
    private lateinit var swLteScreenOff: Switch
    private lateinit var swForceLte: Switch
    private lateinit var swLowBattery: Switch

    private val shizukuPermissionListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == REQ_SHIZUKU) {
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    ShellBridge.bindShizukuIfReady()
                    if (prefs.enabled) {
                        ModemGuardService.startOrRefresh(this)
                    }
                }
                refreshStatusUi()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = Prefs(this)

        tvStatusBadge = findViewById(R.id.tvStatusBadge)
        tvModeValue = findViewById(R.id.tvModeValue)
        tvLastAction = findViewById(R.id.tvLastAction)
        btnShizuku = findViewById(R.id.btnShizuku)

        swMaster = findViewById(R.id.swMaster)
        swWifiData = findViewById(R.id.swWifiData)
        swLteScreenOff = findViewById(R.id.swLteScreenOff)
        swForceLte = findViewById(R.id.swForceLte)
        swLowBattery = findViewById(R.id.swLowBattery)

        Shizuku.addRequestPermissionResultListener(shizukuPermissionListener)

        bindControls()
        requestNotificationPermissionIfNeeded()
    }

    override fun onResume() {
        super.onResume()
        refreshStatusUi()
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener)
        super.onDestroy()
    }

    private fun bindControls() {
        swMaster.isChecked = prefs.enabled
        swWifiData.isChecked = prefs.wifiSavesData
        swLteScreenOff.isChecked = prefs.lteScreenOff
        swForceLte.isChecked = prefs.forceLteAlways
        swLowBattery.isChecked = prefs.lteOnLowBattery

        swMaster.setOnCheckedChangeListener { _, isChecked ->
            prefs.enabled = isChecked
            if (isChecked) {
                ModemGuardService.startOrRefresh(this)
            } else {
                ModemGuardService.stop(this)
                ModemController.restoreDefaults(prefs)
            }
            refreshStatusUi()
        }

        swWifiData.setOnCheckedChangeListener { _, isChecked ->
            prefs.wifiSavesData = isChecked
            refreshServiceIfActive()
        }

        swLteScreenOff.setOnCheckedChangeListener { _, isChecked ->
            prefs.lteScreenOff = isChecked
            refreshServiceIfActive()
        }

        swForceLte.setOnCheckedChangeListener { _, isChecked ->
            prefs.forceLteAlways = isChecked
            refreshServiceIfActive()
        }

        swLowBattery.setOnCheckedChangeListener { _, isChecked ->
            prefs.lteOnLowBattery = isChecked
            refreshServiceIfActive()
        }

        btnShizuku.setOnClickListener {
            if (ShellBridge.isShizukuAvailable()) {
                Shizuku.requestPermission(REQ_SHIZUKU)
            } else {
                Toast.makeText(this, R.string.toast_shizuku_missing, Toast.LENGTH_LONG).show()
            }
        }

        findViewById<Button>(R.id.btnRadioInfo).setOnClickListener {
            openRadioInfo()
        }
    }

    private fun refreshServiceIfActive() {
        if (prefs.enabled) {
            ModemGuardService.startOrRefresh(this)
        }
        refreshStatusUi()
    }

    private fun refreshStatusUi() {
        val mode = ShellBridge.currentMode()

        tvModeValue.text = when (mode) {
            ShellBridge.Mode.ROOT -> getString(R.string.mode_root)
            ShellBridge.Mode.SHIZUKU -> getString(R.string.mode_shizuku)
            ShellBridge.Mode.NONE -> getString(R.string.mode_limited)
        }

        btnShizuku.visibility = if (mode == ShellBridge.Mode.NONE) View.VISIBLE else View.GONE

        if (prefs.enabled) {
            tvStatusBadge.text = getString(R.string.status_active)
            tvStatusBadge.setTextColor(ContextCompat.getColor(this, R.color.accent_green))
            tvStatusBadge.setBackgroundResource(R.drawable.bg_badge_active)
        } else {
            tvStatusBadge.text = getString(R.string.status_inactive)
            tvStatusBadge.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
            tvStatusBadge.setBackgroundResource(R.drawable.bg_badge_inactive)
        }

        tvLastAction.text = prefs.lastAction
    }

    private fun openRadioInfo() {
        val radioIntent = Intent(Intent.ACTION_MAIN).apply {
            component = ComponentName(
                "com.android.phone",
                "com.android.phone.settings.RadioInfo"
            )
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            startActivity(radioIntent)
        } catch (_: Throwable) {
            startActivity(Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS))
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
            }
        }
    }

    companion object {
        private const val REQ_SHIZUKU = 100
        private const val REQ_NOTIF = 101
    }
}
