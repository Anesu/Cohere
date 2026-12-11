package com.cohere.flow.integration

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.cohere.flow.CohereFlowApp
import com.cohere.flow.service.FlowEngineService
import com.cohere.flow.service.FlowSessionState

/**
 * One UI Quick Settings Tile for instant one-swipe access from the notification shade.
 * - Tap when idle: starts/stops dictation (or wakes overlay if not visible)
 * - Active highlight while recording or when overlay bubble is live
 */
class FlowTileService : TileService() {

    companion object {
        fun requestTileRefresh(context: Context) {
            runCatching {
                requestListeningState(context, ComponentName(context, FlowTileService::class.java))
            }
        }
    }

    override fun onStartListening() {
        super.onStartListening()
        updateTileUi()
    }

    override fun onClick() {
        super.onClick()
        val coordinator = CohereFlowApp.instance.coordinator
        if (coordinator.sessionState.value is FlowSessionState.Recording) {
            coordinator.stopDictationAndProcess()
        } else {
            FlowEngineService.setOverlayVisible(this, true)
            coordinator.startDictation(commandMode = false)
        }
        updateTileUi()
    }

    private fun updateTileUi() {
        val tile = qsTile ?: return
        val session = CohereFlowApp.instance.coordinator.sessionState.value
        when (session) {
            is FlowSessionState.Recording -> {
                tile.state = Tile.STATE_ACTIVE
                tile.label = "Listening..."
                tile.subtitle = "Tap to insert"
            }
            is FlowSessionState.Transcribing -> {
                tile.state = Tile.STATE_ACTIVE
                tile.label = "Cohere Flow"
                tile.subtitle = "Transcribing..."
            }
            else -> {
                tile.state = if (FlowEngineService.isOverlayVisible) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                tile.label = "Cohere Flow"
                tile.subtitle = if (FlowEngineService.isOverlayVisible) "Bubble active" else "Tap to dictate"
            }
        }
        tile.updateTile()
    }
}
