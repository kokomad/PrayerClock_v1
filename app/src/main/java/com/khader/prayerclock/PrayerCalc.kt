package com.khader.prayerclock

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

/** حساب أوقات الصلاة محلياً بدون إنترنت (خوارزمية فلكية قياسية). */
object PrayerCalc {
    val names = arrayOf("الفجر", "الظهر", "العصر", "المغرب", "العشاء")

    /** موضع كل صلاة داخل مصفوفة اليوم [فجر، شروق، ظهر، عصر، مغرب، عشاء] */
    val slot = intArrayOf(0, 2, 3, 4, 5)

    class Method(val name: String, val fajr: Double, val isha: Double, val ishaMin: Int = 0)

    val methods = listOf(
        Method("الأردن - وزارة الأوقاف (18° / 18°)", 18.0, 18.0),
        Method("رابطة العالم الإسلامي (18° / 17°)", 18.0, 17.0),
        Method("أم القرى - مكة (18.5° / عشاء +90 د)", 18.5, 0.0, 90),
        Method("الهيئة المصرية (19.5° / 17.5°)", 19.5, 17.5),
        Method("كراتشي (18° / 18°)", 18.0, 18.0),
        Method("أمريكا الشمالية ISNA (15° / 15°)", 15.0, 15.0)
    )

    class Ev(val idx: Int, val time: Long)

    private fun rad(d: Double) = Math.toRadians(d)
    private fun deg(r: Double) = Math.toDegrees(r)
    private fun fixAngle(a: Double): Double { var x = a % 360.0; if (x < 0) x += 360.0; return x }
    private fun fixHour(a: Double): Double { var x = a % 24.0; if (x < 0) x += 24.0; return x }

    private fun julian(year: Int, month: Int, day: Int): Double {
        var y = year
        var m = month
        if (m <= 2) { y -= 1; m += 12 }
        val a = floor(y / 100.0)
        val b = 2 - a + floor(a / 4.0)
        return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + day + b - 1524.5
    }

    private class Sun(val decl: Double, val eqt: Double)

    private fun sun(jd: Double): Sun {
        val d = jd - 2451545.0
        val g = fixAngle(357.529 + 0.98560028 * d)
        val q = fixAngle(280.459 + 0.98564736 * d)
        val l = fixAngle(q + 1.915 * sin(rad(g)) + 0.020 * sin(rad(2 * g)))
        val e = 23.439 - 0.00000036 * d
        val ra = fixHour(deg(atan2(cos(rad(e)) * sin(rad(l)), cos(rad(l)))) / 15.0)
        val eqt = q / 15.0 - ra
        val decl = deg(asin(sin(rad(e)) * sin(rad(l))))
        return Sun(decl, eqt)
    }

    private fun compute(
        lat: Double, lng: Double, y: Int, m: Int, d: Int, tz: Double, mt: Method, hanafi: Boolean
    ): DoubleArray {
        val jd = julian(y, m, d) - lng / (15.0 * 24.0)

        fun ct(angle: Double, t: Double, ccw: Boolean): Double {
            val s = sun(jd + t / 24.0)
            val noon = fixHour(12.0 - s.eqt)
            val cv = (-sin(rad(angle)) - sin(rad(s.decl)) * sin(rad(lat))) /
                (cos(rad(s.decl)) * cos(rad(lat)))
            if (cv < -1.0 || cv > 1.0) return Double.NaN
            val v = deg(acos(cv)) / 15.0
            return if (ccw) noon - v else noon + v
        }

        val decl13 = sun(jd + 13.0 / 24.0).decl
        val factor = if (hanafi) 2.0 else 1.0
        val asrAngle = -deg(atan(1.0 / (factor + tan(rad(abs(lat - decl13))))))

        val dhuhr = fixHour(12.0 - sun(jd + 0.5).eqt)
        var sunrise = ct(0.833, 6.0, true)
        var maghrib = ct(0.833, 18.0, false)
        if (sunrise.isNaN()) sunrise = dhuhr - 6.0
        if (maghrib.isNaN()) maghrib = dhuhr + 6.0
        var fajr = ct(mt.fajr, 5.0, true)
        var asr = ct(asrAngle, 13.0, false)
        var isha = if (mt.ishaMin > 0) maghrib + mt.ishaMin / 60.0 else ct(mt.isha, 18.0, false)
        if (fajr.isNaN()) fajr = sunrise - 1.5
        if (asr.isNaN()) asr = dhuhr + 3.0
        if (isha.isNaN()) isha = maghrib + 1.5

        val off = tz - lng / 15.0
        return doubleArrayOf(fajr + off, sunrise + off, dhuhr + off, asr + off, maghrib + off, isha + off)
    }

    /** أوقات يوم (اليوم الحالي + plus) بالميلي ثانية: [فجر، شروق، ظهر، عصر، مغرب، عشاء] */
    fun day(p: Prefs, base: Long, plus: Int): LongArray {
        val c = Calendar.getInstance()
        c.timeInMillis = base
        c.add(Calendar.DAY_OF_YEAR, plus)
        val y = c.get(Calendar.YEAR)
        val m = c.get(Calendar.MONTH) + 1
        val d = c.get(Calendar.DAY_OF_MONTH)
        c.set(Calendar.HOUR_OF_DAY, 0)
        c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        val start = c.timeInMillis
        val tz = TimeZone.getDefault().getOffset(start + 12 * 3600_000L) / 3600_000.0
        val h = compute(p.lat, p.lng, y, m, d, tz, methods[p.method], p.hanafi)
        return LongArray(6) { i ->
            val extra = if (i == 1) 0L else p.adjust * 60_000L
            start + Math.round(h[i] * 3600_000.0) + extra
        }
    }

    fun next(p: Prefs, now: Long): Ev {
        for (d in 0..2) {
            val a = day(p, now, d)
            for (i in 0..4) {
                if (a[slot[i]] > now) return Ev(i, a[slot[i]])
            }
        }
        return Ev(0, now + 3600_000L)
    }

    fun name(idx: Int, time: Long): String {
        if (idx == 1) {
            val c = Calendar.getInstance()
            c.timeInMillis = time
            if (c.get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY) return "الجمعة"
        }
        return names[idx]
    }

    fun fmt(ms: Long, is24: Boolean): String {
        val c = Calendar.getInstance()
        c.timeInMillis = ms
        val h = c.get(Calendar.HOUR_OF_DAY)
        val m = c.get(Calendar.MINUTE)
        if (is24) return String.format(Locale.US, "%02d:%02d", h, m)
        val h12 = if (h % 12 == 0) 12 else h % 12
        return String.format(Locale.US, "%d:%02d %s", h12, m, if (h < 12) "ص" else "م")
    }
}
