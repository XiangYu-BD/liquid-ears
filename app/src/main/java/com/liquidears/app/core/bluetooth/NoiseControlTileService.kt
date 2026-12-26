package com.liquidears.app.core.bluetooth

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.liquidears.app.LiquidEarsApp
import com.liquidears.app.core.model.ConnectionState
import com.liquidears.app.core.model.NoiseMode

/**
 * Android Quick Settings Tile allowing 1-tap ANC -> Transparency -> Off cycling
 * straight from the notification shade without opening the app.
 */
class NoiseControlTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        val app = applicationContext as? LiquidEarsApp ?: return
        app.earbudManager.cycleNoiseMode()
        refreshTile()
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val app = applicationContext as? LiquidEarsApp ?: return
        val st = app.earbudManager.activeState.value

        tile.label = st.device?.name ?: "LiquidEars"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (st.connectionState == ConnectionState.CONNECTED) {
                st.noiseMode.label
            } else {
                "未连接"
            }
        }
        tile.state = when {
            st.connectionState != ConnectionState.CONNECTED -> Tile.STATE_UNAVAILABLE
            st.noiseMode == NoiseMode.OFF -> Tile.STATE_INACTIVE
            else -> Tile.STATE_ACTIVE
        }
        tile.updateTile()
    }
}
