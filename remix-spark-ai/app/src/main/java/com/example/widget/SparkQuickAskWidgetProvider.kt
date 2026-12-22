package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.R
import com.example.ui.quickask.QuickAskActivity

/**
 * Glass-style home screen widget providing 1-tap access to Ask Spark:
 * - Tap bar: opens Quick Ask
 * - Tap mic: opens Quick Ask in voice listening mode
 * - Tap camera: opens Quick Ask with camera photo picker
 */
class SparkQuickAskWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateAppWidget(context, appWidgetManager, appWidgetId)
        }
    }

    private fun updateAppWidget(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int
    ) {
        val views = RemoteViews(context.packageName, R.layout.widget_quick_ask)

        // 1. Bar click -> QuickAskActivity (text mode)
        val textIntent = Intent(context, QuickAskActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            putExtra(QuickAskActivity.EXTRA_MODE, QuickAskActivity.MODE_TEXT)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val textPendingIntent = PendingIntent.getActivity(
            context,
            0,
            textIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_root, textPendingIntent)
        views.setOnClickPendingIntent(R.id.widget_search_text, textPendingIntent)

        // 2. Mic click -> QuickAskActivity (voice mode)
        val micIntent = Intent(context, QuickAskActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            putExtra(QuickAskActivity.EXTRA_MODE, QuickAskActivity.MODE_VOICE)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val micPendingIntent = PendingIntent.getActivity(
            context,
            1,
            micIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_mic_button, micPendingIntent)

        // 3. Camera click -> QuickAskActivity (camera mode)
        val cameraIntent = Intent(context, QuickAskActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            putExtra(QuickAskActivity.EXTRA_MODE, QuickAskActivity.MODE_CAMERA)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val cameraPendingIntent = PendingIntent.getActivity(
            context,
            2,
            cameraIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_camera_button, cameraPendingIntent)

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }
}
