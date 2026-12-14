package com.khader.prayerclock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlin.math.abs

class AlarmReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_STOP_ALERT = "com.khader.prayerclock.STOP_ALERT"
        const val ACTION_STOP_OVERLAY = "com.khader.prayerclock.STOP_OVERLAY"
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            ACTION_STOP_ALERT -> AlertService.stop(ctx)
            ACTION_STOP_OVERLAY -> {
                Prefs(ctx).sp.edit().putBoolean("running", false).apply()
                ctx.stopService(Intent(ctx, FloatingService::class.java))
            }
            else -> {
                val now = System.currentTimeMillis()
                val whenMs = intent.getLongExtra("when", now)
                if (abs(now - whenMs) < 10 * 60_000L) {
                    AlertService.start(
                        ctx,
                        intent.getIntExtra("idx", 0),
                        intent.getIntExtra("pre", 0),
                        intent.getLongExtra("t", now)
                    )
                }
                Scheduler.scheduleNext(ctx)
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        try {
            Scheduler.scheduleNext(ctx)
            if (Prefs(ctx).running && Settings.canDrawOverlays(ctx)) {
                ContextCompat.startForegroundService(ctx, Intent(ctx, FloatingService::class.java))
            }
        } catch (e: Exception) {
            // ignore
        }
    }
}
