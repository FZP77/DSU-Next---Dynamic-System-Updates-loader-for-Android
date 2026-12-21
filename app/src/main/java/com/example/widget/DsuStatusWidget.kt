package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.installer.InstallSessionHolder

/**
 * Home screen widget showing DSU status and active mode.
 * Reboot action always opens the in-app confirmation dialog (never blind destructive reboot).
 */
class DsuStatusWidget : AppWidgetProvider() {

    companion object {
        const val EXTRA_OPEN_REBOOT_CONFIRM = "extra_open_reboot_confirm"

        fun requestRefresh(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, DsuStatusWidget::class.java))
            if (ids.isNotEmpty()) {
                val intent = Intent(context, DsuStatusWidget::class.java).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                }
                context.sendBroadcast(intent)
            }
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val statusText = InstallSessionHolder.lastKnownStatusText.value
        val modeLabel = InstallSessionHolder.lastKnownModeLabel.value

        appWidgetIds.forEach { widgetId ->
            val views = RemoteViews(context.packageName, R.layout.widget_dsu_status)
            views.setTextViewText(R.id.widget_status_title, statusText)
            views.setTextViewText(R.id.widget_mode_badge, modeLabel)

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val openPi = PendingIntent.getActivity(
                context, widgetId * 10 + 1, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_btn_open, openPi)
            views.setOnClickPendingIntent(R.id.widget_root, openPi)

            val rebootIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_OPEN_REBOOT_CONFIRM, true)
            }
            val rebootPi = PendingIntent.getActivity(
                context, widgetId * 10 + 2, rebootIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_btn_reboot, rebootPi)

            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }
}
