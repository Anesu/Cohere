package com.cohere.flow.integration

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.cohere.flow.CohereFlowApp
import com.cohere.flow.asr.CohereModelVariant
import com.cohere.flow.service.FlowEngineService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Automation & Boot BroadcastReceiver for Samsung Modes & Routines, Tasker, MacroDroid, and ADB!
 *
 * Supported intents:
 * - `com.cohere.flow.BROADCAST_TOGGLE`
 * - `com.cohere.flow.BROADCAST_START`
 * - `com.cohere.flow.BROADCAST_STOP`
 * - `com.cohere.flow.BROADCAST_COMMAND`
 * - `com.cohere.flow.BROADCAST_SHOW_OVERLAY`
 * - `com.cohere.flow.BROADCAST_HIDE_OVERLAY`
 * - `com.cohere.flow.BROADCAST_SWITCH_MODEL` (extra `model_id`: e.g. `nano_q4` or `full_2b_q4`)
 */
class FlowBroadcastReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_TOGGLE = "com.cohere.flow.BROADCAST_TOGGLE"
        const val ACTION_START = "com.cohere.flow.BROADCAST_START"
        const val ACTION_STOP = "com.cohere.flow.BROADCAST_STOP"
        const val ACTION_COMMAND = "com.cohere.flow.BROADCAST_COMMAND"
        const val ACTION_SHOW_OVERLAY = "com.cohere.flow.BROADCAST_SHOW_OVERLAY"
        const val ACTION_HIDE_OVERLAY = "com.cohere.flow.BROADCAST_HIDE_OVERLAY"
        const val ACTION_SWITCH_MODEL = "com.cohere.flow.BROADCAST_SWITCH_MODEL"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val app = CohereFlowApp.instance
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> {
                CoroutineScope(Dispatchers.IO).launch {
                    val settings = app.preferences.current()
                    if (settings.autoStartOnBoot) {
                        FlowEngineService.startResident(context)
                    }
                }
            }
            ACTION_TOGGLE -> app.coordinator.toggleDictation(commandMode = false)
            ACTION_START -> app.coordinator.startDictation(commandMode = false)
            ACTION_STOP -> app.coordinator.stopDictationAndProcess()
            ACTION_COMMAND -> app.coordinator.toggleDictation(commandMode = true)
            ACTION_SHOW_OVERLAY -> FlowEngineService.setOverlayVisible(context, true)
            ACTION_HIDE_OVERLAY -> FlowEngineService.setOverlayVisible(context, false)
            ACTION_SWITCH_MODEL -> {
                val modelId = intent.getStringExtra("model_id") ?: return
                val variant = CohereModelVariant.fromId(modelId)
                CoroutineScope(Dispatchers.IO).launch {
                    app.preferences.update { it.copy(selectedModel = variant) }
                    app.coordinator.warmUpActiveModel()
                }
            }
        }
    }
}
