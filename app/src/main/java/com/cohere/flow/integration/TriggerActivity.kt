package com.cohere.flow.integration

import android.app.Activity
import android.os.Build
import android.os.Bundle
import com.cohere.flow.CohereFlowApp
import com.cohere.flow.service.FlowEngineService

/**
 * Zero-UI translucent trampoline activity (<16ms lifetime, excluded from Recents).
 *
 * Designed specifically for Galaxy S26 Ultra hardware & gesture triggers:
 * - Samsung Side Button Double-Press (Settings -> Advanced features -> Side button -> Open app -> "Cohere Trigger")
 * - Good Lock RegiStar (Back-Tap double/triple tap, Side-Key press & hold)
 * - Samsung S Pen Air Actions & Modes & Routines
 * - One Hand Operation+ diagonal swipe triggers
 * - App Shortcuts & Home/Lock Screen Widgets
 *
 * Launches invisibly, fires dictation immediately, and finishes without stealing keyboard focus!
 */
class TriggerActivity : Activity() {

    companion object {
        const val ACTION_TOGGLE_DICTATION = "com.cohere.flow.ACTION_TOGGLE_DICTATION"
        const val ACTION_START_DICTATION = "com.cohere.flow.ACTION_START_DICTATION"
        const val ACTION_STOP_DICTATION = "com.cohere.flow.ACTION_STOP_DICTATION"
        const val ACTION_COMMAND_MODE = "com.cohere.flow.ACTION_COMMAND_MODE"
        const val ACTION_TOGGLE_OVERLAY = "com.cohere.flow.ACTION_TOGGLE_OVERLAY"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val coordinator = CohereFlowApp.instance.coordinator

        when (intent?.action) {
            ACTION_START_DICTATION -> coordinator.startDictation(commandMode = false)
            ACTION_STOP_DICTATION -> coordinator.stopDictationAndProcess()
            ACTION_COMMAND_MODE -> coordinator.toggleDictation(commandMode = true)
            ACTION_TOGGLE_OVERLAY -> FlowEngineService.toggleOverlay(this)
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
