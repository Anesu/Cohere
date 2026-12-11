package com.cohere.flow.integration

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.cohere.flow.CohereFlowApp
import com.cohere.flow.service.FlowSessionState

/**
 * One UI Quick Settings "Ambient Notes" Tile for 1-tap Discreet Background Recording:
 * - Starts/stops a silent, minimized-notification background capture (up to 3 hours via streaming)
 * - Auto-hides the Floating Pill and mutes chimes/haptics
 */
class DiscreetTileService : TileService() {

    companion object {
        fun requestTileRefresh(context: Context) {
            runCatching {
                requestListeningState(context, ComponentName(context, DiscreetTileService::class.java))
            }
        }
    }

    override fun onStartListening() {
        super.onStartListening()
        updateTileUi()
    }

    override fun onClick() {
        super.onClick()
        CohereFlowApp.instance.coordinator.toggleDiscreetSession()
        updateTileUi()
    }

    private fun updateTileUi() {
        val tile = qsTile ?: return
        val session = CohereFlowApp.instance.coordinator.sessionState.value
        val activeDiscreet = (session as? FlowSessionState.Recording)?.isDiscreetMode == true
        tile.label = "Ambient Notes"
        if (activeDiscreet) {
            tile.state = Tile.STATE_ACTIVE
            tile.subtitle = "Session active"
        } else {
            tile.state = Tile.STATE_INACTIVE
            tile.subtitle = "Discreet capture"
        }
        tile.updateTile()
    }
}
