package com.ayomidade.journal.android.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.ayomidade.journal.android.MainActivity
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.reminders.ReminderContract

/**
 * Minimal 2x1 resizable home-screen widget displaying only the Velora mark and "New entry".
 * Intentionally never reads the database or displays entry content, counts, or dates.
 */
class QuickCaptureWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val views = buildRemoteViews(context)
        for (widgetId in appWidgetIds) {
            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }

    companion object {
        private const val REQUEST_CODE_QUICK_CAPTURE = 7101

        fun buildLaunchIntent(context: Context): Intent =
            Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(ReminderContract.EXTRA_DESTINATION, ReminderContract.DESTINATION_NEW_ENTRY)
            }

        fun buildRemoteViews(context: Context): RemoteViews {
            val intent = buildLaunchIntent(context)
            val pendingIntent = PendingIntent.getActivity(
                context,
                REQUEST_CODE_QUICK_CAPTURE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            return RemoteViews(context.packageName, R.layout.widget_quick_capture).apply {
                setOnClickPendingIntent(R.id.widget_quick_capture_root, pendingIntent)
            }
        }
    }
}
