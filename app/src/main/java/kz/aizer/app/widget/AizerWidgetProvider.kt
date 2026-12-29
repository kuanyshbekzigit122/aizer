package kz.aizer.app.widget

import android.Manifest
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import kz.aizer.app.MainActivity
import kz.aizer.app.R
import kz.aizer.app.overlay.OverlayService

/**
 * Material You (Android 12+ dynamic color) home-screen pill widget for 1-tap toggle
 * of the floating aizer Live Transcribe bubble.
 */
class AizerWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (id in appWidgetIds) {
            appWidgetManager.updateAppWidget(id, buildRemoteViews(context))
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_TOGGLE_OVERLAY) {
            if (OverlayService.isRunning.value) {
                context.startService(
                    Intent(context, OverlayService::class.java).apply {
                        action = OverlayService.ACTION_STOP
                    }
                )
            } else {
                val hasMic = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                val hasOverlay = Settings.canDrawOverlays(context)
                if (hasMic && hasOverlay) {
                    ContextCompat.startForegroundService(
                        context,
                        Intent(context, OverlayService::class.java).apply {
                            action = OverlayService.ACTION_SHOW_BUBBLE
                        }
                    )
                } else {
                    context.startActivity(
                        Intent(context, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        }
                    )
                }
            }
            refreshAll(context)
        }
    }

    companion object {
        const val ACTION_TOGGLE_OVERLAY = "kz.aizer.app.widget.ACTION_TOGGLE_OVERLAY"

        fun refreshAll(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, AizerWidgetProvider::class.java))
            if (ids.isEmpty()) return
            val views = buildRemoteViews(context)
            for (id in ids) {
                mgr.updateAppWidget(id, views)
            }
        }

        private fun buildRemoteViews(context: Context): RemoteViews {
            val running = OverlayService.isRunning.value
            val toggleIntent = Intent(context, AizerWidgetProvider::class.java).apply {
                action = ACTION_TOGGLE_OVERLAY
            }
            val pi = PendingIntent.getBroadcast(
                context,
                301,
                toggleIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            return RemoteViews(context.packageName, R.layout.aizer_widget).apply {
                setInt(
                    R.id.widget_root,
                    "setBackgroundResource",
                    if (running) R.drawable.widget_bg_active else R.drawable.widget_bg
                )
                setTextViewText(R.id.widget_title, "aizer")
                setTextViewText(
                    R.id.widget_subtitle,
                    if (running) "Белсенді · Тоқтату" else "1 басу · Оффлайн"
                )
                setImageViewResource(
                    R.id.widget_status_dot,
                    if (running) R.drawable.widget_dot_active else R.drawable.widget_dot_idle
                )
                setOnClickPendingIntent(R.id.widget_root, pi)
            }
        }
    }
}
