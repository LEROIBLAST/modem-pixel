package com.modempixel.app.service

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.modempixel.app.R
import com.modempixel.app.core.ModemController
import com.modempixel.app.core.Prefs

/**
 * Quick Settings tile to toggle Modem Pixel on/off without opening the app.
 */
class ModemTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        val prefs = Prefs(this)
        val next = !prefs.enabled
        prefs.enabled = next
        if (next) {
            ModemGuardService.startOrRefresh(this)
        } else {
            ModemGuardService.stop(this)
            ModemController.restoreDefaults(prefs)
        }
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val enabled = Prefs(this).enabled
        tile.state = if (enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.app_name)
        tile.subtitle = if (enabled) getString(R.string.tile_on) else getString(R.string.tile_off)
        tile.updateTile()
    }
}
