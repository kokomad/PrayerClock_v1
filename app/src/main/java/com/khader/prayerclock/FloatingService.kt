package com.khader.prayerclock

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

/** الساعة العائمة فوق كل التطبيقات: وقت + الصلاة القادمة + العد التنازلي. */
class FloatingService : Service() {

    companion object {
        @Volatile
        var running = false
        const val CH = "overlay"
    }

    private lateinit var wm: WindowManager
    private lateinit var p: Prefs
    private lateinit var lp: WindowManager.LayoutParams
    private val handler = Handler(Looper.getMainLooper())

    private var root: LinearLayout? = null
    private lateinit var tvTime: TextView
    private lateinit var tvSec: TextView
    private lateinit var tvAmPm: TextView
    private lateinit var timeRow: LinearLayout
    private lateinit var divider: View
    private lateinit var prayerRow: LinearLayout
    private lateinit var tvPrayer: TextView
    private lateinit var tvPrayerTime: TextView
    private lateinit var tvCountdown: TextView

    private var cached: PrayerCalc.Ev? = null
    private var pinchScale = 100f

    private val tick = object : Runnable {
        override fun run() {
            update()
            handler.postDelayed(this, 1000L - (System.currentTimeMillis() % 1000L) + 10L)
        }
    }

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key != "x" && key != "y" && key != "running") {
            cached = null
            applyStyle()
            update()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        p = Prefs(this)
        createChannel()
        val n = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1001, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1001, n)
        }
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        running = true
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        buildView()
        Scheduler.scheduleNext(this)
        p.sp.registerOnSharedPreferenceChangeListener(prefListener)
        handler.post(tick)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        running = false
        handler.removeCallbacksAndMessages(null)
        try { p.sp.unregisterOnSharedPreferenceChangeListener(prefListener) } catch (e: Exception) { }
        try { root?.let { wm.removeView(it) } } catch (e: Exception) { }
        root = null
        super.onDestroy()
    }

    // ---------- helpers ----------
    private fun dp(v: Float): Int = (v * resources.displayMetrics.density).toInt()
    private fun withAlpha(c: Int, pct: Int): Int = (c and 0x00FFFFFF) or ((pct.coerceIn(0, 100) * 255 / 100) shl 24)

    private fun mkText(bold: Boolean): TextView = TextView(this).apply {
        includeFontPadding = false
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }

    private fun buildView() {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.VERTICAL
        r.gravity = Gravity.CENTER_HORIZONTAL
        r.layoutDirection = View.LAYOUT_DIRECTION_RTL

        timeRow = LinearLayout(this)
        timeRow.orientation = LinearLayout.HORIZONTAL
        timeRow.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        timeRow.layoutDirection = View.LAYOUT_DIRECTION_LTR
        tvTime = mkText(true)
        tvSec = mkText(false)
        tvAmPm = mkText(false)
        timeRow.addView(tvTime)
        timeRow.addView(tvSec)
        timeRow.addView(tvAmPm)

        divider = View(this)

        prayerRow = LinearLayout(this)
        prayerRow.orientation = LinearLayout.HORIZONTAL
        prayerRow.gravity = Gravity.CENTER
        tvPrayer = mkText(true)
        tvPrayerTime = mkText(false)
        prayerRow.addView(tvPrayer)
        prayerRow.addView(tvPrayerTime)

        tvCountdown = mkText(true)
        tvCountdown.gravity = Gravity.CENTER

        r.addView(timeRow)
        r.addView(divider)
        r.addView(prayerRow)
        r.addView(tvCountdown)

        val type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.LEFT
        lp.x = p.sp.getInt("x", dp(24f))
        lp.y = p.sp.getInt("y", dp(120f))

        root = r
        pinchScale = p.scale.toFloat()
        setupTouch(r)
        applyStyle(false)
        wm.addView(r, lp)
        update()
    }

    private fun applyStyle(relayout: Boolean = true) {
        val r = root ?: return
        val sc = p.scale / 100f
        val th = Themes.get(p.theme)

        val bg = GradientDrawable()
        bg.cornerRadius = dp(18f * sc).toFloat()
        bg.setColor(withAlpha(th.bg, p.alpha))
        bg.setStroke(max(1, dp(1.5f * sc)), withAlpha(th.accent, 75))
        r.background = bg
        r.setPadding(dp(14f * sc), dp(8f * sc), dp(14f * sc), dp(10f * sc))

        tvTime.setTextSize(TypedValue.COMPLEX_UNIT_SP, 32f * sc)
        tvSec.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f * sc)
        tvAmPm.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f * sc)
        tvPrayer.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f * sc)
        tvPrayerTime.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f * sc)
        tvCountdown.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f * sc)

        tvTime.setTextColor(th.text)
        tvSec.setTextColor(th.accent)
        tvAmPm.setTextColor(th.sub)
        tvPrayer.setTextColor(th.accent)
        tvPrayerTime.setTextColor(th.text)
        divider.setBackgroundColor(withAlpha(th.accent, 45))

        tvSec.setPadding(dp(4f * sc), 0, 0, dp(3f * sc))
        tvAmPm.setPadding(dp(3f * sc), 0, 0, dp(4f * sc))
        tvPrayerTime.setPadding(dp(8f * sc), 0, 0, 0)

        val dl = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, max(1, dp(1f)))
        dl.topMargin = dp(4f * sc)
        dl.bottomMargin = dp(4f * sc)
        divider.layoutParams = dl

        val compact = p.compact
        divider.visibility = if (compact) View.GONE else View.VISIBLE
        prayerRow.visibility = if (compact) View.GONE else View.VISIBLE
        tvSec.visibility = if (p.showSec) View.VISIBLE else View.GONE

        if (relayout) {
            try { wm.updateViewLayout(r, lp) } catch (e: Exception) { }
        }
    }

    private fun update() {
        val r = root ?: return
        val th = Themes.get(p.theme)
        val now = System.currentTimeMillis()
        val cal = Calendar.getInstance()
        val h = cal.get(Calendar.HOUR_OF_DAY)
        val m = cal.get(Calendar.MINUTE)
        val s = cal.get(Calendar.SECOND)
        if (p.is24) {
            tvTime.text = String.format(Locale.US, "%02d:%02d", h, m)
            tvAmPm.visibility = View.GONE
        } else {
            val h12 = if (h % 12 == 0) 12 else h % 12
            tvTime.text = String.format(Locale.US, "%d:%02d", h12, m)
            tvAmPm.text = if (h < 12) "ص" else "م"
            tvAmPm.visibility = View.VISIBLE
        }
        tvSec.text = String.format(Locale.US, ":%02d", s)

        var ev = cached
        if (ev == null || now >= ev.time) {
            ev = PrayerCalc.next(p, now)
            cached = ev
        }
        val remMs = ev.time - now
        val rs = remMs / 1000
        val cd = String.format(Locale.US, "%02d:%02d:%02d", rs / 3600, (rs % 3600) / 60, rs % 60)
        val name = PrayerCalc.name(ev.idx, ev.time)
        tvPrayer.text = name
        tvPrayerTime.text = PrayerCalc.fmt(ev.time, p.is24)

        if (AlertService.active) {
            tvCountdown.text = "🔔 اضغط لإيقاف المنبه"
            tvCountdown.setTextColor(0xFFFF6B6B.toInt())
        } else {
            tvCountdown.text = if (p.compact) "$name  $cd" else "متبقي  $cd"
            tvCountdown.setTextColor(if (remMs < 10 * 60_000L) 0xFFFF8A65.toInt() else th.accent)
        }
        r.contentDescription = "الوقت ${tvTime.text} الصلاة القادمة $name"
    }

    // ---------- touch: drag / pinch to resize / double-tap compact / long-press settings ----------
    private fun setupTouch(v: View) {
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var sx = 0
        var sy = 0
        var tx = 0f
        var ty = 0f
        var moved = false
        var multi = false

        val sd = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(d: ScaleGestureDetector): Boolean {
                pinchScale = p.scale.toFloat()
                return true
            }

            override fun onScale(d: ScaleGestureDetector): Boolean {
                pinchScale = (pinchScale * d.scaleFactor).coerceIn(50f, 250f)
                val ns = pinchScale.toInt()
                if (ns != p.scale) p.sp.edit().putInt("scale", ns).apply()
                return true
            }
        })

        val gd = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onSingleTapUp(e: MotionEvent): Boolean {
                if (AlertService.active) {
                    AlertService.stop(this@FloatingService)
                    return true
                }
                return false
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                p.sp.edit().putBoolean("compact", !p.compact).apply()
                return true
            }

            override fun onLongPress(e: MotionEvent) {
                if (!moved && !multi) {
                    val i = Intent(this@FloatingService, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    try { startActivity(i) } catch (ex: Exception) { }
                }
            }
        })

        v.setOnTouchListener { _, e ->
            sd.onTouchEvent(e)
            gd.onTouchEvent(e)
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    sx = lp.x; sy = lp.y
                    tx = e.rawX; ty = e.rawY
                    moved = false; multi = false
                }
                MotionEvent.ACTION_POINTER_DOWN -> multi = true
                MotionEvent.ACTION_MOVE -> {
                    if (!multi && !sd.isInProgress && e.pointerCount == 1) {
                        val dx = e.rawX - tx
                        val dy = e.rawY - ty
                        if (moved || abs(dx) > slop || abs(dy) > slop) {
                            moved = true
                            val dm = resources.displayMetrics
                            val rw = root?.width ?: 0
                            val rh = root?.height ?: 0
                            lp.x = (sx + dx).toInt().coerceIn(0, max(0, dm.widthPixels - rw))
                            lp.y = (sy + dy).toInt().coerceIn(0, max(0, dm.heightPixels - rh))
                            try { wm.updateViewLayout(v, lp) } catch (ex: Exception) { }
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (moved) p.sp.edit().putInt("x", lp.x).putInt("y", lp.y).apply()
                    multi = false
                }
            }
            true
        }
    }

    // ---------- notification ----------
    private fun createChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = NotificationChannel(CH, "الساعة العائمة", NotificationManager.IMPORTANCE_LOW)
        nm.createNotificationChannel(ch)
    }

    private fun buildNotification(): Notification {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val stopPi = PendingIntent.getBroadcast(
            this, 5,
            Intent(this, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_STOP_OVERLAY), flags
        )
        val openPi = PendingIntent.getActivity(this, 6, Intent(this, MainActivity::class.java), flags)
        return NotificationCompat.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("ساعة الصلاة العائمة تعمل")
            .setContentText("تطوير: خضر أبو صالحه")
            .setOngoing(true)
            .setContentIntent(openPi)
            .addAction(0, "إيقاف الساعة", stopPi)
            .build()
    }
}
