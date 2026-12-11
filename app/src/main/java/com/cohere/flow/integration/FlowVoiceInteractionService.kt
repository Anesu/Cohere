package com.cohere.flow.integration

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import com.cohere.flow.CohereFlowApp

/**
 * Handles `android.intent.action.ASSIST` & `VOICE_COMMAND`:
 * Powers Galaxy S26 Ultra Side Button Press-and-Hold (when Cohere is set as Digital Assistant App)
 * and Bluetooth headset voice assistant buttons!
 */
class AssistTriggerActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CohereFlowApp.instance.coordinator.toggleDictation(commandMode = false)
        finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }
}

/**
 * Android Digital Assistant VoiceInteractionService registration.
 * Selectable under Settings -> Apps -> Choose default apps -> Digital assistant app -> Cohere Flow,
 * which binds Samsung Galaxy S26 Ultra's Side Button Press-and-Hold directly to Cohere Flow!
 */
class FlowVoiceInteractionService : VoiceInteractionService()

class FlowVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession {
        return FlowVoiceInteractionSession(this)
    }
}

class FlowVoiceInteractionSession(context: android.content.Context) : VoiceInteractionSession(context) {
    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        // Toggle dictation via the Floating Overlay & Accessibility injector without obstructing the active app!
        CohereFlowApp.instance.coordinator.toggleDictation(commandMode = false)
        hide()
    }
}

/**
 * Minimal RecognitionService companion required by Android's VoiceInteractionService contract.
 */
class FlowRecognitionService : RecognitionService() {
    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        CohereFlowApp.instance.coordinator.startDictation(commandMode = false)
    }

    override fun onCancel(listener: Callback?) {
        CohereFlowApp.instance.coordinator.cancelDictation()
    }

    override fun onStopListening(listener: Callback?) {
        CohereFlowApp.instance.coordinator.stopDictationAndProcess()
    }
}
