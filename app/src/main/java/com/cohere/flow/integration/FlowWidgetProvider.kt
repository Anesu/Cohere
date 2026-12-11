package com.cohere.flow.integration

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.cohere.flow.CohereFlowApp
import com.cohere.flow.MainActivity
import com.cohere.flow.R
import com.cohere.flow.asr.ModelFamily
import com.cohere.flow.service.FlowSessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

private object WidgetIntents {
    fun trigger(context: Context, requestCode: Int, action: String): PendingIntent =
        PendingIntent.getActivity(
            context,
            requestCode,
            Intent(context, TriggerActivity::class.java).apply { this.action = action },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    fun openApp(context: Context, requestCode: Int): PendingIntent =
        PendingIntent.getActivity(
            context,
            requestCode,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
}

/**
 * 1. Cohere Quick Dictate Widget (3×1, resizable) — Home & Lock Screen.
 * Also serves as the central updater (`updateAllWidgets`) for the entire 5-widget Great Zimbabwe suite.
 */
class FlowWidgetProvider : AppWidgetProvider() {

    companion object {
        fun updateAllWidgets(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val quickIds = mgr.getAppWidgetIds(ComponentName(context, FlowWidgetProvider::class.java))
            val orbIds = mgr.getAppWidgetIds(ComponentName(context, OrbWidgetProvider::class.java))
            val discreetIds = mgr.getAppWidgetIds(ComponentName(context, DiscreetWidgetProvider::class.java))
            val dockIds = mgr.getAppWidgetIds(ComponentName(context, CommandDockWidgetProvider::class.java))
            val notesIds = mgr.getAppWidgetIds(ComponentName(context, RecentNotesWidgetProvider::class.java))

            if (quickIds.isEmpty() && orbIds.isEmpty() && discreetIds.isEmpty() && dockIds.isEmpty() && notesIds.isEmpty()) {
                return
            }

            CoroutineScope(Dispatchers.IO).launch {
                val app = CohereFlowApp.instance
                val settings = app.preferences.current()
                val session = app.coordinator.sessionState.value
                val isRecording = session is FlowSessionState.Recording
                val isDiscreetRec = (session as? FlowSessionState.Recording)?.isDiscreetMode == true
                val activeRecModel = (session as? FlowSessionState.Recording)?.activeModelLabel.orEmpty()
                val nanoReady = app.modelManager.installedVariants.value.any { it.family == ModelFamily.NANO_2_0 }

                val totalWords = runCatching { app.database.dictationDao().observeTotalWords().first() }.getOrDefault(0L)
                val formattedWords = NumberFormat.getIntegerInstance(Locale.US).format(totalWords)

                if (quickIds.isNotEmpty()) {
                    val subtitle = when {
                        isDiscreetRec -> "● Ambient (${activeRecModel.ifBlank { "Nano" }}) · Tap to save"
                        isRecording -> "● Listening · Tap orb to finish"
                        else -> "${settings.selectedModel.family.paramCount} · $formattedWords words"
                    }
                    for (id in quickIds) {
                        mgr.updateAppWidget(id, buildQuickViews(context, subtitle, isRecording))
                    }
                }

                if (orbIds.isNotEmpty()) {
                    for (id in orbIds) {
                        mgr.updateAppWidget(id, OrbWidgetProvider.buildViews(context, isRecording))
                    }
                }

                if (discreetIds.isNotEmpty()) {
                    val subtitle = when {
                        isDiscreetRec -> "● Active (${activeRecModel.ifBlank { "Nano" }}) · Tap to save"
                        nanoReady -> "Nano 450M · Tap to start"
                        else -> "Silent capture · Tap to start"
                    }
                    for (id in discreetIds) {
                        mgr.updateAppWidget(id, DiscreetWidgetProvider.buildViews(context, subtitle, isDiscreetRec))
                    }
                }

                if (dockIds.isNotEmpty()) {
                    for (id in dockIds) {
                        mgr.updateAppWidget(
                            id,
                            CommandDockWidgetProvider.buildViews(
                                context = context,
                                isRecording = isRecording,
                                isDiscreetRec = isDiscreetRec,
                                biometricLockEnabled = settings.biometricLockEnabled
                            )
                        )
                    }
                }

                if (notesIds.isNotEmpty()) {
                    val totalCount = runCatching { app.database.dictationDao().observeTotalCount().first() }.getOrDefault(0)
                    val recentLines: List<String> = if (settings.biometricLockEnabled) {
                        emptyList()
                    } else {
                        runCatching {
                            app.database.dictationDao().observeRecent(3).first()
                                .map { it.decryptedWith(app.vaultCrypto).finalText.replace('\n', ' ').trim() }
                                .filter { it.isNotBlank() }
                        }.getOrDefault(emptyList())
                    }
                    for (id in notesIds) {
                        mgr.updateAppWidget(
                            id,
                            RecentNotesWidgetProvider.buildViews(
                                context = context,
                                isLocked = settings.biometricLockEnabled,
                                totalCount = totalCount,
                                recentLines = recentLines,
                                isRecording = isRecording
                            )
                        )
                    }
                }
            }
        }

        private fun buildQuickViews(context: Context, subtitle: String, isRecording: Boolean): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_flow_quick)
            views.setTextViewText(R.id.widget_subtitle, subtitle)
            views.setInt(
                R.id.widget_btn_dictate,
                "setBackgroundResource",
                if (isRecording) R.drawable.widget_orb_recording_bg else R.drawable.widget_orb_bg
            )

            views.setOnClickPendingIntent(
                R.id.widget_btn_dictate,
                WidgetIntents.trigger(context, 101, TriggerActivity.ACTION_TOGGLE_DICTATION)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_discreet,
                WidgetIntents.trigger(context, 104, TriggerActivity.ACTION_TOGGLE_DISCREET)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_overlay,
                WidgetIntents.trigger(context, 102, TriggerActivity.ACTION_TOGGLE_OVERLAY)
            )
            views.setOnClickPendingIntent(R.id.widget_root, WidgetIntents.openApp(context, 103))
            return views
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAllWidgets(context)
    }
}

/**
 * 2. Cohere Orb Widget (1×1) — Sculpted soapstone-gold orb for minimalist Home or Lock Screen.
 */
class OrbWidgetProvider : AppWidgetProvider() {
    companion object {
        internal fun buildViews(context: Context, isRecording: Boolean): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_cohere_orb)
            views.setInt(
                R.id.widget_orb_btn,
                "setBackgroundResource",
                if (isRecording) R.drawable.widget_orb_recording_bg else R.drawable.widget_orb_bg
            )
            views.setOnClickPendingIntent(
                R.id.widget_orb_btn,
                WidgetIntents.trigger(context, 201, TriggerActivity.ACTION_TOGGLE_DICTATION)
            )
            return views
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        FlowWidgetProvider.updateAllWidgets(context)
    }
}

/**
 * 3. Ambient Notes Discreet Widget (2×1) — Low-profile 1-tap toggle for silent 3-hour Nano sessions.
 */
class DiscreetWidgetProvider : AppWidgetProvider() {
    companion object {
        internal fun buildViews(context: Context, subtitle: String, isActive: Boolean): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_cohere_discreet)
            views.setTextViewText(R.id.widget_discreet_title, if (isActive) "Ambient Active" else "Ambient Notes")
            views.setTextViewText(R.id.widget_discreet_subtitle, subtitle)
            views.setOnClickPendingIntent(
                R.id.widget_discreet_root,
                WidgetIntents.trigger(context, 301, TriggerActivity.ACTION_TOGGLE_DISCREET)
            )
            return views
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        FlowWidgetProvider.updateAllWidgets(context)
    }
}

/**
 * 4. Cohere Command Bar Widget (4×1) — Dictate, Ambient Nano, Command Mode, and Pill / Quick Lock.
 */
class CommandDockWidgetProvider : AppWidgetProvider() {
    companion object {
        internal fun buildViews(
            context: Context,
            isRecording: Boolean,
            isDiscreetRec: Boolean,
            biometricLockEnabled: Boolean
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_cohere_dock)

            views.setInt(
                R.id.dock_icon_dictate,
                "setBackgroundResource",
                if (isRecording && !isDiscreetRec) R.drawable.widget_orb_recording_bg else R.drawable.widget_orb_bg
            )
            views.setTextViewText(R.id.dock_label_dictate, if (isRecording && !isDiscreetRec) "Stop" else "Dictate")
            views.setTextViewText(R.id.dock_label_ambient, if (isDiscreetRec) "Save" else "Ambient")

            if (biometricLockEnabled) {
                views.setImageViewResource(R.id.dock_icon_aux, R.drawable.ic_vault_lock)
                views.setTextViewText(R.id.dock_label_aux, "Lock")
                views.setOnClickPendingIntent(
                    R.id.dock_btn_aux,
                    WidgetIntents.trigger(context, 404, TriggerActivity.ACTION_QUICK_LOCK)
                )
            } else {
                views.setImageViewResource(R.id.dock_icon_aux, R.drawable.ic_flow_bubble)
                views.setTextViewText(R.id.dock_label_aux, "Pill")
                views.setOnClickPendingIntent(
                    R.id.dock_btn_aux,
                    WidgetIntents.trigger(context, 405, TriggerActivity.ACTION_TOGGLE_OVERLAY)
                )
            }

            views.setOnClickPendingIntent(
                R.id.dock_btn_dictate,
                WidgetIntents.trigger(context, 401, TriggerActivity.ACTION_TOGGLE_DICTATION)
            )
            views.setOnClickPendingIntent(
                R.id.dock_btn_ambient,
                WidgetIntents.trigger(context, 402, TriggerActivity.ACTION_TOGGLE_DISCREET)
            )
            views.setOnClickPendingIntent(
                R.id.dock_btn_command,
                WidgetIntents.trigger(context, 403, TriggerActivity.ACTION_COMMAND_MODE)
            )
            return views
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        FlowWidgetProvider.updateAllWidgets(context)
    }
}

/**
 * 5. Cohere Vault Notes Widget (4×2) — Recent transcripts with automatic Vault Lock privacy shielding.
 */
class RecentNotesWidgetProvider : AppWidgetProvider() {
    companion object {
        internal fun buildViews(
            context: Context,
            isLocked: Boolean,
            totalCount: Int,
            recentLines: List<String>,
            isRecording: Boolean
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_cohere_notes)
            views.setTextViewText(
                R.id.widget_notes_meta,
                if (isLocked) "$totalCount encrypted notes · Fingerprint locked" else "$totalCount notes · AES-256 on-device"
            )
            views.setInt(
                R.id.widget_notes_btn_dictate,
                "setBackgroundResource",
                if (isRecording) R.drawable.widget_orb_recording_bg else R.drawable.widget_orb_bg
            )

            if (isLocked) {
                views.setViewVisibility(R.id.widget_notes_locked_box, View.VISIBLE)
                views.setViewVisibility(R.id.widget_notes_list, View.GONE)
                views.setTextViewText(
                    R.id.widget_notes_locked_text,
                    "Vault Locked · $totalCount encrypted notes · Tap to unlock"
                )
            } else {
                views.setViewVisibility(R.id.widget_notes_locked_box, View.GONE)
                views.setViewVisibility(R.id.widget_notes_list, View.VISIBLE)
                views.setTextViewText(
                    R.id.widget_note_1,
                    recentLines.getOrNull(0) ?: "Tap the gold orb to start dictating with Cohere Transcribe 2."
                )
                val line2 = recentLines.getOrNull(1).orEmpty()
                val line3 = recentLines.getOrNull(2).orEmpty()
                views.setTextViewText(R.id.widget_note_2, if (line2.isNotBlank()) "• $line2" else "")
                views.setTextViewText(R.id.widget_note_3, if (line3.isNotBlank()) "• $line3" else "")
                views.setViewVisibility(R.id.widget_note_2, if (line2.isNotBlank()) View.VISIBLE else View.GONE)
                views.setViewVisibility(R.id.widget_note_3, if (line3.isNotBlank()) View.VISIBLE else View.GONE)
            }

            views.setOnClickPendingIntent(
                R.id.widget_notes_btn_dictate,
                WidgetIntents.trigger(context, 501, TriggerActivity.ACTION_TOGGLE_DICTATION)
            )
            views.setOnClickPendingIntent(
                R.id.widget_notes_btn_ambient,
                WidgetIntents.trigger(context, 502, TriggerActivity.ACTION_TOGGLE_DISCREET)
            )
            views.setOnClickPendingIntent(R.id.widget_notes_root, WidgetIntents.openApp(context, 503))
            return views
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        FlowWidgetProvider.updateAllWidgets(context)
    }
}
