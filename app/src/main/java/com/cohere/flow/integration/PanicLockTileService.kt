package com.cohere.flow.integration

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.cohere.flow.CohereFlowApp

/**
 * One UI Quick Settings "Panic Lock" Tile for instant duress / privacy lockdown:
 * - Cancels any active mic recording
 * - Locks the Cohere biometric vault immediately
 * - Clears the system clipboard
 * - Unloads warm ONNX models from RAM
 * - Hides the Floating Pill
 */
class PanicLockTileService : TileService() {

    companion object {
        fun requestTileRefresh(context: Context) {
            runCatching {
                requestListeningState(context, ComponentName(context, PanicLockTileService::class.java))
            }
        }
    }

    override fun onStartListening() {
        super.onStartListening()
        updateTileUi()
    }

    override fun onClick() {
        super.onClick()
        CohereFlowApp.instance.coordinator.quickLockVault()
        updateTileUi()
    }

    private fun updateTileUi() {
        val tile = qsTile ?: return
        val locked = CohereFlowApp.instance.biometricLock.isVaultLocked.value
        tile.label = "Cohere Lock"
        if (locked) {
            tile.state = Tile.STATE_ACTIVE
            tile.subtitle = "Vault Locked · RAM Cold"
        } else {
            tile.state = Tile.STATE_INACTIVE
            tile.subtitle = "Tap for Panic Lock"
        }
        tile.updateTile()
    }
}
