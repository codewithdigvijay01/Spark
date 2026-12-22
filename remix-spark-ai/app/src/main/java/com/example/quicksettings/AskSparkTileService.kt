package com.example.quicksettings

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.TileService
import com.example.ui.quickask.QuickAskActivity

/**
 * Quick Settings Tile: "Ask Spark".
 * Launches QuickAskActivity directly from the notification shade.
 * On Android 14+ (Upside Down Cake), uses startActivityAndCollapse with a PendingIntent.
 */
class AskSparkTileService : TileService() {

    override fun onClick() {
        super.onClick()
        val intent = Intent(this, QuickAskActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                101,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            collapseBeforeAndroid14(intent)
        }
    }

    // The PendingIntent overload was added in API 34. Older tile services only
    // offer the Intent overload, guarded here as well as at the call site.
    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    private fun collapseBeforeAndroid14(intent: Intent) {
        if (Build.VERSION.SDK_INT < 34) startActivityAndCollapse(intent)
    }
}
