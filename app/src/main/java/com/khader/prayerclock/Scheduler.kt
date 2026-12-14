package com.khader.prayerclock

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/** يجدول أقرب تنبيه قادم (قبل الأذان / عند الأذان) عبر AlarmClock (دقيق ولا يحتاج إذناً خاصاً). */
object Scheduler {
    fun scheduleNext(ctx: Context) {
        try {
            val p = Prefs(ctx)
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            am.cancel(PendingIntent.getBroadcast(ctx, 1, Intent(ctx, AlarmReceiver::class.java), flags))
            if (!p.alertsOn) return

            val now = System.currentTimeMillis()
            var bestWhen = Long.MAX_VALUE
            var bestIdx = 0
            var bestPre = 0
            var bestT = 0L
            for (d in 0..2) {
                val a = PrayerCalc.day(p, now, d)
                for (idx in 0..4) {
                    if (!p.prayerOn(idx)) continue
                    val t = a[PrayerCalc.slot[idx]]
                    if (p.atAdhan && t > now + 1000 && t < bestWhen) {
                        bestWhen = t; bestIdx = idx; bestPre = 0; bestT = t
                    }
                    if (p.preMin > 0) {
                        val tp = t - p.preMin * 60_000L
                        if (tp > now + 1000 && tp < bestWhen) {
                            bestWhen = tp; bestIdx = idx; bestPre = p.preMin; bestT = t
                        }
                    }
                }
            }
            if (bestWhen == Long.MAX_VALUE) return

            val i = Intent(ctx, AlarmReceiver::class.java)
                .putExtra("idx", bestIdx)
                .putExtra("pre", bestPre)
                .putExtra("t", bestT)
                .putExtra("when", bestWhen)
            val op = PendingIntent.getBroadcast(ctx, 1, i, flags)
            val show = PendingIntent.getActivity(
                ctx, 4, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
            )
            am.setAlarmClock(AlarmManager.AlarmClockInfo(bestWhen, show), op)
        } catch (e: Exception) {
            // best-effort
        }
    }
}
