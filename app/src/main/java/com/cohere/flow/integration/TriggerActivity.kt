package com.cohere.flow.integration

import android.app.Activity
import android.os.Build
import android.os.Bundle
import com.cohere.flow.CohereFlowApp
import com.cohere.flow.service.FlowEngineService

/**
 * Zero-UI translucent trampoline activity (<16ms lifetime, excluded from Recents).
 *
 * Designed specifically for Galaxy S26 Ultra hardware, gesture, shortcut & widget triggers:
 * - Samsung Side Button Double-Press (Settings -> Advanced features -> Side button -> Open app -> "Cohere Trigger")
 * - Good Lock RegiStar (Back-Tap double/triple tap, Side-Key press & hold)
 * - Samsung S Pen Air Actions & Modes & Routines
 * - One Hand Operation+ diagonal swipe triggers
 * - App Shortcuts & all 5 Home/Lock Screen Widgets
 *
 * Launches invisibly, fires dictation / Ambient Nano / Quick Lock immediately, and finishes without stealing focus!
 */
class TriggerActivity : Activity() {

    companion object {
        const val ACTION_TOGGLE_DICTATION = "com.cohere.flow.ACTION_TOGGLE_DICTATION"
        const val ACTION_START_DICTATION = "com.cohere.flow.ACTION_START_DICTATION"
        const val ACTION_STOP_DICTATION = "com.cohere.flow.ACTION_STOP_DICTATION"
        const val ACTION_TOGGLE_DISCREET = "com.cohere.flow.ACTION_TOGGLE_DISCREET"
        const val ACTION_COMMAND_MODE = "com.cohere.flow.ACTION_COMMAND_MODE"
        const val ACTION_TOGGLE_OVERLAY = "com.cohere.flow.ACTION_TOGGLE_OVERLAY"
        const val ACTION_QUICK_LOCK = "com.cohere.flow.ACTION_QUICK_LOCK"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val coordinator = CohereFlowApp.instance.coordinator

        when (intent?.action) {
            ACTION_START_DICTATION -> coordinator.startDictation(commandMode = false)
            ACTION_STOP_DICTATION -> coordinator.stopDictationAndProcess()
            ACTION_TOGGLE_DISCREET -> coordinator.toggleDiscreetSession()
            ACTION_COMMAND_MODE -> coordinator.toggleDictation(commandMode = true)
            ACTION_TOGGLE_OVERLAY -> FlowEngineService.toggleOverlay(this)
            ACTION_QUICK_LOCK -> coordinator.quickLockVault()
            else -> coordinator.toggleDictation(commandMode = false)
        }

        // Finish immediately with zero transition animation so focus returns seamlessly to underlying app
        finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }
}
