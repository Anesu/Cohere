package com.cohere.flow.integration

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.cohere.flow.CohereFlowApp
import com.cohere.flow.MainActivity
import com.cohere.flow.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Home Screen & Lock Screen Quick Dictate Widget.
 */
class FlowWidgetProvider : AppWidgetProvider() {

    companion object {
        fun updateAllWidgets(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, FlowWidgetProvider::class.java))
            if (ids.isEmpty()) return

            CoroutineScope(Dispatchers.IO).launch {
                val app = CohereFlowApp.instance
                val settings = app.preferences.current()
                val totalWords = runCatching { app.database.dictationDao().observeTotalWords().first() }.getOrDefault(0L)
                val subtitle = "${settings.selectedModel.family.paramCount} • $totalWords words dictated"

                for (id in ids) {
                    val views = buildViews(context, subtitle)
                    mgr.updateAppWidget(id, views)
                }
            }
        }

        private fun buildViews(context: Context, subtitle: String): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_flow_quick)
            views.setTextViewText(R.id.widget_subtitle, subtitle)

            val dictatePi = PendingIntent.getActivity(
                context,
                101,
                Intent(context, TriggerActivity::class.java).apply {
                    action = TriggerActivity.ACTION_TOGGLE_DICTATION
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val overlayPi = PendingIntent.getActivity(
                context,
                102,
                Intent(context, TriggerActivity::class.java).apply {
                    action = TriggerActivity.ACTION_TOGGLE_OVERLAY
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val openAppPi = PendingIntent.getActivity(
                context,
                103,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            views.setOnClickPendingIntent(R.id.widget_btn_dictate, dictatePi)
            views.setOnClickPendingIntent(R.id.widget_btn_overlay, overlayPi)
            views.setOnClickPendingIntent(R.id.widget_root, openAppPi)
            return views
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAllWidgets(context)
    }
}
