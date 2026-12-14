package com.khader.prayerclock

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.location.LocationManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.OpenableColumns
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat

class MainActivity : Activity() {

    private val BG = 0xFF0F1B1A.toInt()
    private val CARD = 0xFF17302D.toInt()
    private val GOLD = 0xFFE6B84C.toInt()
    private val TXT = Color.WHITE
    private val SUB = 0xFFA9C0BC.toInt()
    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private lateinit var p: Prefs
    private lateinit var box: LinearLayout
    private lateinit var toggleBtn: Button
    private lateinit var locText: TextView
    private lateinit var toneText: TextView
    private lateinit var timesBox: LinearLayout
    private lateinit var etLat: EditText
    private lateinit var etLng: EditText
    private val ui = Handler(Looper.getMainLooper())

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refreshInfo() }

    private val cities = listOf(
        Triple("عمّان", 31.9454, 35.9284), Triple("القدس", 31.7683, 35.2137),
        Triple("غزة", 31.5017, 34.4668), Triple("نابلس", 32.2211, 35.2544),
        Triple("دمشق", 33.5138, 36.2765), Triple("بيروت", 33.8938, 35.5018),
        Triple("بغداد", 33.3152, 44.3661), Triple("القاهرة", 30.0444, 31.2357),
        Triple("مكة المكرمة", 21.3891, 39.8579), Triple("المدينة المنورة", 24.4672, 39.6111),
        Triple("الرياض", 24.7136, 46.6753), Triple("جدة", 21.4858, 39.1925),
        Triple("الكويت", 29.3759, 47.9774), Triple("الدوحة", 25.2854, 51.5310),
        Triple("دبي", 25.2048, 55.2708), Triple("مسقط", 23.5880, 58.3829),
        Triple("صنعاء", 15.3694, 44.1910), Triple("الخرطوم", 15.5007, 32.5599),
        Triple("طرابلس (ليبيا)", 32.8872, 13.1913), Triple("تونس", 36.8065, 10.1815),
        Triple("الجزائر", 36.7538, 3.0588), Triple("الدار البيضاء", 33.5731, -7.5898),
        Triple("إسطنبول", 41.0082, 28.9784)
    )

    // ---------- helpers ----------
    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun round(color: Int, r: Int): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(color)
        g.cornerRadius = dp(r).toFloat()
        return g
    }

    private fun tv(t: String, size: Float = 14f, color: Int = TXT, bold: Boolean = false): TextView {
        val v = TextView(this)
        v.text = t
        v.textSize = size
        v.setTextColor(color)
        if (bold) v.typeface = Typeface.DEFAULT_BOLD
        v.setPadding(0, dp(4), 0, dp(4))
        return v
    }

    private fun card(title: String): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.background = round(CARD, 16)
        c.setPadding(dp(16), dp(12), dp(16), dp(14))
        val lp = LinearLayout.LayoutParams(MATCH, WRAP)
        lp.topMargin = dp(12)
        c.layoutParams = lp
        c.addView(tv(title, 17f, GOLD, true))
        box.addView(c)
        return c
    }

    private fun btn(t: String, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = t
        b.isAllCaps = false
        b.setTextColor(0xFF0F1B1A.toInt())
        b.textSize = 15f
        b.typeface = Typeface.DEFAULT_BOLD
        b.background = round(GOLD, 12)
        b.setOnClickListener { onClick() }
        val lp = LinearLayout.LayoutParams(MATCH, WRAP)
        lp.topMargin = dp(8)
        b.layoutParams = lp
        return b
    }

    private fun sw(parent: LinearLayout, label: String, key: String, def: Boolean) {
        val s = Switch(this)
        s.text = label
        s.textSize = 15f
        s.setTextColor(TXT)
        s.isChecked = p.sp.getBoolean(key, def)
        s.setOnCheckedChangeListener { _, v -> p.sp.edit().putBoolean(key, v).apply() }
        s.setPadding(0, dp(6), 0, dp(6))
        parent.addView(s)
    }

    private fun seek(parent: LinearLayout, label: String, key: String, min: Int, max: Int, def: Int, fmt: (Int) -> String) {
        val t = tv("", 14f)
        parent.addView(t)
        val sb = SeekBar(this)
        sb.max = max - min
        val cur = p.sp.getInt(key, def).coerceIn(min, max)
        sb.progress = cur - min
        t.text = "$label: ${fmt(cur)}"
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, pr: Int, user: Boolean) {
                val v = pr + min
                t.text = "$label: ${fmt(v)}"
                if (user) p.sp.edit().putInt(key, v).apply()
            }

            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        parent.addView(sb)
    }

    private fun spin(parent: LinearLayout, label: String, labels: List<String>, values: List<Int>, key: String, def: Int) {
        parent.addView(tv(label, 14f, SUB))
        val spn = Spinner(this)
        spn.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
        spn.setSelection(values.indexOf(p.sp.getInt(key, def)).coerceAtLeast(0))
        spn.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(a: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                p.sp.edit().putInt(key, values[pos]).apply()
            }

            override fun onNothingSelected(a: AdapterView<*>?) {}
        }
        parent.addView(spn)
    }

    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_SHORT).show()

    private fun digits(s: String): String {
        val sb = StringBuilder()
        for (ch in s.trim()) {
            sb.append(
                when (ch) {
                    in '٠'..'٩' -> ('0' + (ch - '٠'))
                    in '۰'..'۹' -> ('0' + (ch - '۰'))
                    '٫', '،', ',' -> '.'
                    '−', '–' -> '-'
                    else -> ch
                }
            )
        }
        return sb.toString()
    }

    // ---------- UI ----------
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p = Prefs(this)
        buildUi()
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 3)
        }
    }

    private fun buildUi() {
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(BG)
        box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.layoutDirection = View.LAYOUT_DIRECTION_RTL
        box.setPadding(dp(14), dp(28), dp(14), dp(28))
        scroll.addView(box)
        setContentView(scroll)

        // رأس الصفحة
        val head = tv("🕌  ساعة الصلاة العائمة", 24f, GOLD, true)
        head.gravity = Gravity.CENTER
        box.addView(head)
        val sub = tv("ساعة عائمة بأوقات الصلاة والعدّ التنازلي ومنبّه صوتي وضوئي", 13f, SUB)
        sub.gravity = Gravity.CENTER
        box.addView(sub)

        toggleBtn = btn("▶  تشغيل الساعة العائمة") { toggle() }
        toggleBtn.textSize = 18f
        toggleBtn.setPadding(0, dp(14), 0, dp(14))
        box.addView(toggleBtn)

        val tip = tv("نصيحة: اسحب الساعة لتحريكها • اقرص بإصبعين لتغيير الحجم • اضغط مرتين للوضع المصغّر • اضغط مطولاً لفتح الإعدادات", 12f, SUB)
        box.addView(tip)

        // --- الموقع ---
        val loc = card("📍 الموقع")
        locText = tv("", 13f, SUB)
        loc.addView(locText)
        loc.addView(btn("تحديد موقعي تلقائياً (GPS)") { fetchLocation() })
        loc.addView(tv("أو اختر مدينة:", 14f, SUB))
        val cs = Spinner(this)
        val cityLabels = ArrayList<String>()
        cityLabels.add("اختر مدينة…")
        for (c in cities) cityLabels.add(c.first)
        cs.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, cityLabels)
        cs.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(a: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (pos > 0) {
                    val c = cities[pos - 1]
                    saveLoc(c.second, c.third)
                    cs.setSelection(0)
                }
            }

            override fun onNothingSelected(a: AdapterView<*>?) {}
        }
        loc.addView(cs)
        loc.addView(tv("أو أدخل الإحداثيات يدوياً (خط العرض / خط الطول):", 13f, SUB))
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.layoutDirection = View.LAYOUT_DIRECTION_LTR
        etLat = coordField("Lat")
        etLng = coordField("Lng")
        row.addView(etLat)
        row.addView(etLng)
        loc.addView(row)
        loc.addView(btn("حفظ الإحداثيات") {
            val la = digits(etLat.text.toString()).toDoubleOrNull()
            val ln = digits(etLng.text.toString()).toDoubleOrNull()
            if (la == null || ln == null || la !in -90.0..90.0 || ln !in -180.0..180.0) toast("إحداثيات غير صحيحة")
            else { saveLoc(la, ln); toast("تم الحفظ") }
        })

        // --- الحساب ---
        val calc = card("🧮 طريقة الحساب")
        spin(calc, "المرجع", PrayerCalc.methods.map { it.name }, PrayerCalc.methods.indices.toList(), "method", 0)
        sw(calc, "العصر بالمذهب الحنفي (ظل مثلين)", "hanafi", false)
        seek(calc, "تعديل يدوي لكل الأوقات", "adjust", -15, 15, 0) { if (it > 0) "+$it د" else "$it د" }

        // --- أوقات اليوم ---
        val tcard = card("🕰 أوقات اليوم")
        timesBox = LinearLayout(this)
        timesBox.orientation = LinearLayout.VERTICAL
        tcard.addView(timesBox)

        // --- المظهر ---
        val look = card("🎨 المظهر والحجم")
        seek(look, "حجم الساعة", "scale", 50, 250, 100) { "$it%" }
        seek(look, "الشفافية (الخلفية)", "alpha", 20, 100, 85) { "$it%" }
        spin(look, "اللون", Themes.all.map { it.name }, Themes.all.indices.toList(), "theme", 0)
        sw(look, "إظهار الثواني", "showSec", true)
        sw(look, "نظام 24 ساعة", "is24", false)
        sw(look, "الوضع المصغّر (الوقت + العدّ التنازلي فقط)", "compact", false)

        // --- المنبه ---
        val al = card("⏰ المنبّه")
        sw(al, "تفعيل المنبّه", "alertsOn", true)
        sw(al, "تنبيه عند موعد الأذان", "atAdhan", true)
        spin(
            al, "تنبيه مسبق قبل الأذان",
            listOf("بدون", "5 دقائق", "10 دقائق", "15 دقيقة", "20 دقيقة", "30 دقيقة"),
            listOf(0, 5, 10, 15, 20, 30), "preMin", 10
        )
        al.addView(tv("الصلوات المفعّلة:", 14f, SUB))
        for (i in 0..4) sw(al, PrayerCalc.names[i], "p$i", true)
        al.addView(tv("نوع التنبيه", 15f, GOLD, true))
        sw(al, "🔊 صوت", "sound", true)
        sw(al, "🔦 وميض فلاش الجوال (يضيء ويطفئ)", "flash", true)
        sw(al, "📳 اهتزاز", "vibrate", true)
        seek(al, "عدد مرات الوميض", "flashCount", 1, 60, 8) { "$it" }
        seek(al, "سرعة الوميض (زمن كل ومضة)", "flashMs", 100, 1000, 350) { "$it م.ث" }
        seek(al, "مدة الصوت", "soundSec", 5, 120, 20) { "$it ثانية" }
        toneText = tv("", 13f, SUB)
        al.addView(toneText)
        al.addView(btn("🎵 اختيار ملف أذان/نغمة من الجوال") {
            val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
            i.addCategory(Intent.CATEGORY_OPENABLE)
            i.type = "audio/*"
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            try { startActivityForResult(i, 11) } catch (e: Exception) { toast("تعذر فتح المحدد") }
        })
        al.addView(btn("🔔 نغمة من نغمات النظام") {
            val i = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
            i.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL)
            i.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            try { startActivityForResult(i, 12) } catch (e: Exception) { toast("تعذر فتح المحدد") }
        })
        al.addView(btn("↩ استعادة النغمة الافتراضية") {
            p.sp.edit().putString("soundUri", "").putString("soundName", "").apply()
        })
        al.addView(btn("▶ تجربة المنبّه الآن") {
            AlertService.start(this, 1, 0, System.currentTimeMillis())
        })
        al.addView(btn("⏹ إيقاف المنبّه") { AlertService.stop(this) })
        al.addView(tv("ملاحظة: مستوى الصوت يتبع صوت «المنبّه» في الجوال.", 12f, SUB))

        // --- النظام ---
        val sys = card("⚙ استقرار التشغيل")
        sys.addView(tv("لضمان بقاء الساعة والمنبّه يعملان في الخلفية، استثنِ التطبيق من توفير البطارية.", 13f, SUB))
        sys.addView(btn("استثناء من توفير البطارية") {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (pm.isIgnoringBatteryOptimizations(packageName)) toast("التطبيق مستثنى بالفعل ✓")
            else try {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
            } catch (e: Exception) { toast("غير متاح على هذا الجهاز") }
        })

        // --- المطور ---
        val dev = card("👨‍💻 المطوّر")
        dev.addView(tv("تطوير: خضر أبو صالحه", 16f, TXT, true))
        dev.addView(tv("Khader Abo Salha", 13f, SUB))
        val mail = tv("✉ mankhader@gmail.com", 14f, GOLD, true)
        mail.setOnClickListener {
            val i = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:mankhader@gmail.com"))
            try { startActivity(i) } catch (e: Exception) { toast("mankhader@gmail.com") }
        }
        dev.addView(mail)
        dev.addView(tv("الإصدار 1.0.0", 12f, SUB))
    }

    private fun coordField(hint: String): EditText {
        val e = EditText(this)
        e.hint = hint
        e.setTextColor(TXT)
        e.setHintTextColor(SUB)
        e.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
        e.layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
        return e
    }

    private fun saveLoc(lat: Double, lng: Double) {
        p.sp.edit().putString("lat", lat.toString()).putString("lng", lng.toString()).apply()
        etLat.setText(String.format(java.util.Locale.US, "%.4f", lat))
        etLng.setText(String.format(java.util.Locale.US, "%.4f", lng))
        Scheduler.scheduleNext(this)
    }

    private fun refreshInfo() {
        if (!::locText.isInitialized) return
        locText.text = String.format(java.util.Locale.US, "الموقع الحالي: %.4f , %.4f", p.lat, p.lng)
        if (etLat.text.isNullOrEmpty()) {
            etLat.setText(String.format(java.util.Locale.US, "%.4f", p.lat))
            etLng.setText(String.format(java.util.Locale.US, "%.4f", p.lng))
        }
        toneText.text = "النغمة: " + (if (p.soundName.isEmpty()) "الافتراضية (نغمة المنبّه)" else p.soundName)
        toggleBtn.text = if (FloatingService.running) "⏹  إيقاف الساعة العائمة" else "▶  تشغيل الساعة العائمة"

        timesBox.removeAllViews()
        val a = PrayerCalc.day(p, System.currentTimeMillis(), 0)
        val labels = arrayOf("الفجر", "الشروق", "الظهر", "العصر", "المغرب", "العشاء")
        for (i in 0..5) {
            val r = LinearLayout(this)
            r.orientation = LinearLayout.HORIZONTAL
            val n = tv(labels[i], 15f, if (i == 1) SUB else TXT, i != 1)
            n.layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
            val t = tv(PrayerCalc.fmt(a[i], p.is24), 15f, GOLD, true)
            r.addView(n)
            r.addView(t)
            timesBox.addView(r)
        }
    }

    // ---------- actions ----------
    private fun toggle() {
        if (FloatingService.running) {
            p.sp.edit().putBoolean("running", false).apply()
            stopService(Intent(this, FloatingService::class.java))
            ui.postDelayed({ refreshInfo() }, 400)
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            toast("فعّل «العرض فوق التطبيقات الأخرى» ثم ارجع واضغط تشغيل")
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        p.sp.edit().putBoolean("running", true).apply()
        ContextCompat.startForegroundService(this, Intent(this, FloatingService::class.java))
        ui.postDelayed({ refreshInfo() }, 600)
    }

    private fun fetchLocation() {
        val fine = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) {
            requestPermissions(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 5
            )
            return
        }
        try {
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            var best: Location? = null
            for (pr in lm.getProviders(true)) {
                val l = lm.getLastKnownLocation(pr)
                val b = best
                if (l != null && (b == null || l.time > b.time)) best = l
            }
            val found = best
            if (found != null) {
                saveLoc(found.latitude, found.longitude)
                toast("تم تحديد موقعك ✓")
                return
            }
            val provider = when {
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
                lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
                else -> null
            }
            if (provider == null) {
                toast("فعّل خدمة الموقع في الجوال أولاً")
                return
            }
            toast("جارٍ تحديد الموقع…")
            LocationManagerCompat.getCurrentLocation(lm, provider, null, ContextCompat.getMainExecutor(this)) { loc ->
                if (loc != null) {
                    saveLoc(loc.latitude, loc.longitude)
                    toast("تم تحديد موقعك ✓")
                } else toast("تعذر تحديد الموقع، اختر مدينة يدوياً")
            }
        } catch (e: Exception) {
            toast("تعذر تحديد الموقع، اختر مدينة يدوياً")
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 5 && grantResults.any { it == PackageManager.PERMISSION_GRANTED }) fetchLocation()
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        if (requestCode == 11) {
            val uri = data.data ?: return
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: Exception) { }
            var name = "ملف صوتي"
            try {
                contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0 && c.moveToFirst()) name = c.getString(idx) ?: name
                }
            } catch (e: Exception) { }
            p.sp.edit().putString("soundUri", uri.toString()).putString("soundName", name).apply()
        } else if (requestCode == 12) {
            val uri = data.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            if (uri == null) {
                p.sp.edit().putString("soundUri", "").putString("soundName", "").apply()
            } else {
                var name = "نغمة النظام"
                try { name = RingtoneManager.getRingtone(this, uri).getTitle(this) } catch (e: Exception) { }
                p.sp.edit().putString("soundUri", uri.toString()).putString("soundName", name).apply()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        p.sp.registerOnSharedPreferenceChangeListener(prefListener)
        refreshInfo()
    }

    override fun onPause() {
        p.sp.unregisterOnSharedPreferenceChangeListener(prefListener)
        Scheduler.scheduleNext(this)
        super.onPause()
    }
}
