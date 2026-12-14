package com.khader.prayerclock

import android.content.Context
import android.content.SharedPreferences

class Theme(val name: String, val bg: Int, val accent: Int, val text: Int, val sub: Int)

object Themes {
    val all = listOf(
        Theme("زمردي ذهبي", 0xFF0B2E2B.toInt(), 0xFFE6B84C.toInt(), 0xFFFFFFFF.toInt(), 0xFFB8CFCB.toInt()),
        Theme("ليلي أزرق", 0xFF0E1A33.toInt(), 0xFF5EC8F2.toInt(), 0xFFFFFFFF.toInt(), 0xFFB5C3DD.toInt()),
        Theme("أسود وذهبي", 0xFF111111.toInt(), 0xFFFFC93C.toInt(), 0xFFFFFFFF.toInt(), 0xFFBDBDBD.toInt()),
        Theme("أبيض أنيق", 0xFFF7F5EE.toInt(), 0xFF0F7A5A.toInt(), 0xFF1B1B1B.toInt(), 0xFF5A5A5A.toInt()),
        Theme("بنفسجي ملكي", 0xFF24153D.toInt(), 0xFFC9A6FF.toInt(), 0xFFFFFFFF.toInt(), 0xFFCFC2E6.toInt())
    )
    fun get(i: Int): Theme = all[i.coerceIn(0, all.size - 1)]
}

class Prefs(ctx: Context) {
    val sp: SharedPreferences =
        ctx.applicationContext.getSharedPreferences("prayerclock", Context.MODE_PRIVATE)

    val lat: Double get() = sp.getString("lat", null)?.toDoubleOrNull() ?: 31.9454
    val lng: Double get() = sp.getString("lng", null)?.toDoubleOrNull() ?: 35.9284
    val method: Int get() = sp.getInt("method", 0).coerceIn(0, PrayerCalc.methods.size - 1)
    val hanafi: Boolean get() = sp.getBoolean("hanafi", false)
    val adjust: Int get() = sp.getInt("adjust", 0)

    val scale: Int get() = sp.getInt("scale", 100)
    val alpha: Int get() = sp.getInt("alpha", 85)
    val theme: Int get() = sp.getInt("theme", 0)
    val is24: Boolean get() = sp.getBoolean("is24", false)
    val showSec: Boolean get() = sp.getBoolean("showSec", true)
    val compact: Boolean get() = sp.getBoolean("compact", false)
    val running: Boolean get() = sp.getBoolean("running", false)

    val alertsOn: Boolean get() = sp.getBoolean("alertsOn", true)
    val atAdhan: Boolean get() = sp.getBoolean("atAdhan", true)
    val preMin: Int get() = sp.getInt("preMin", 10)
    val sound: Boolean get() = sp.getBoolean("sound", true)
    val flash: Boolean get() = sp.getBoolean("flash", true)
    val vibrate: Boolean get() = sp.getBoolean("vibrate", true)
    val flashCount: Int get() = sp.getInt("flashCount", 8)
    val flashMs: Int get() = sp.getInt("flashMs", 350)
    val soundSec: Int get() = sp.getInt("soundSec", 20)
    val soundUri: String get() = sp.getString("soundUri", "") ?: ""
    val soundName: String get() = sp.getString("soundName", "") ?: ""

    fun prayerOn(i: Int): Boolean = sp.getBoolean("p$i", true)
}
