package com.khader.prayerclock

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/** خدمة المنبه: صوت + وميض الفلاش (يضيء ويطفئ عدة مرات) + اهتزاز. */
class AlertService : Service() {

    companion object {
        @Volatile
        var active = false
        const val CH = "alert"

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, AlertService::class.java))
        }

        fun start(ctx: Context, idx: Int, pre: Int, time: Long) {
            val i = Intent(ctx, AlertService::class.java)
                .putExtra("idx", idx).putExtra("pre", pre).putExtra("t", time)
            ContextCompat.startForegroundService(ctx, i)
        }
    }

    private val h = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var wl: PowerManager.WakeLock? = null
    private var cm: CameraManager? = null
    private var torchId: String? = null
    private var vib: Vibrator? = null
    private var flashStep = 0
    private var flashTotal = 0
    private var flashMs = 350L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        cleanup()
        val p = Prefs(this)
        val idx = (intent?.getIntExtra("idx", 0) ?: 0).coerceIn(0, 4)
        val pre = intent?.getIntExtra("pre", 0) ?: 0
        val t = intent?.getLongExtra("t", System.currentTimeMillis()) ?: System.currentTimeMillis()
        val name = PrayerCalc.name(idx, t)
        val title = if (pre > 0) "بقي $pre دقيقة على أذان $name" else "حان الآن موعد أذان $name"

        createChannel()
        val n = buildNotification(title)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(2001, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(2001, n)
        }
        active = true

        val soundMs = if (p.sound) p.soundSec * 1000L else 0L
        flashMs = p.flashMs.toLong().coerceAtLeast(80L)
        flashTotal = if (p.flash) p.flashCount * 2 else 0
        val flashDur = flashTotal * flashMs
        val vibDur = if (p.vibrate) 4000L else 0L
        val total = maxOf(soundMs, flashDur, vibDur, 1500L) + 400L

        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "prayerclock:alert")
            wl?.acquire(total + 5000L)
        } catch (e: Exception) {
        }

        if (p.sound) startSound(p)
        if (p.vibrate) startVibration(minOf(total, 15000L))
        if (p.flash && initTorch()) {
            flashStep = 0
            h.post(flashRunnable)
        }
        h.postDelayed({ stopSelf() }, total)
        return START_NOT_STICKY
    }

    private val flashRunnable = object : Runnable {
        override fun run() {
            if (flashStep >= flashTotal) {
                torch(false)
                return
            }
            torch(flashStep % 2 == 0)
            flashStep++
            h.postDelayed(this, flashMs)
        }
    }

    private fun initTorch(): Boolean {
        try {
            val m = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            cm = m
            for (id in m.cameraIdList) {
                val c = m.getCameraCharacteristics(id)
                val hasFlash = c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val back = c.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                if (hasFlash && back) {
                    torchId = id
                    return true
                }
            }
        } catch (e: Exception) {
        }
        return false
    }

    private fun torch(on: Boolean) {
        val id = torchId ?: return
        try {
            cm?.setTorchMode(id, on)
        } catch (e: Exception) {
        }
    }

    private fun startSound(p: Prefs) {
        val saved = p.soundUri
        val uris = ArrayList<Uri>()
        if (saved.isNotEmpty()) uris.add(Uri.parse(saved))
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)?.let { uris.add(it) }
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)?.let { uris.add(it) }
        for (u in uris) {
            try {
                val mp = MediaPlayer()
                mp.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                mp.setDataSource(this, u)
                mp.isLooping = true
                mp.prepare()
                mp.start()
                player = mp
                return
            } catch (e: Exception) {
                // جرّب النغمة التالية
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun startVibration(ms: Long) {
        try {
            val v: Vibrator = if (Build.VERSION.SDK_INT >= 31) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            vib = v
            val effect = VibrationEffect.createWaveform(longArrayOf(0, 700, 500), 0)
            v.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            h.postDelayed({ try { v.cancel() } catch (e: Exception) { } }, ms)
        } catch (e: Exception) {
        }
    }

    private fun cleanup() {
        h.removeCallbacksAndMessages(null)
        try { player?.stop() } catch (e: Exception) { }
        try { player?.release() } catch (e: Exception) { }
        player = null
        if (torchId != null) torch(false)
        try { vib?.cancel() } catch (e: Exception) { }
        try { if (wl?.isHeld == true) wl?.release() } catch (e: Exception) { }
        wl = null
        active = false
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    private fun createChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = NotificationChannel(CH, "منبه الأذان", NotificationManager.IMPORTANCE_HIGH)
        ch.setSound(null, null)
        ch.enableVibration(false)
        nm.createNotificationChannel(ch)
    }

    private fun buildNotification(title: String): Notification {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val stopPi = PendingIntent.getBroadcast(
            this, 2,
            Intent(this, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_STOP_ALERT), flags
        )
        val openPi = PendingIntent.getActivity(this, 3, Intent(this, MainActivity::class.java), flags)
        return NotificationCompat.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText("اضغط «إيقاف» لإسكات المنبه")
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openPi)
            .addAction(0, "إيقاف", stopPi)
            .build()
    }
}
