package pk.waqas.gpscamera

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.StateListDrawable
import android.location.Location
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import java.util.Date
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private const val ORANGE = 0xFFFF8A00.toInt()

// Buttons under the preview. Choices last until the app is closed.
internal fun MainActivity.pickRow(): View {
    val row = LinearLayout(this).apply {
        setPadding(dp(10), dp(6), dp(10), dp(6))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
            val m = dp(12); setMargins(m, dp(4), m, dp(4))
        }
    }.also {
        it.background = GradientDrawable().apply {
            setColor(ContextCompat.getColor(this@pickRow, R.color.chrome_strong))
            cornerRadius = dp(20).toFloat()
        }
    }
    fun chip() = Button(this).apply {
        isAllCaps = false; textSize = 13f
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply {
            setColor(withAlpha(Color.WHITE, 20)); cornerRadius = dp(12).toFloat()
        }
        setPadding(dp(12), dp(12), dp(12), dp(12))
        minimumHeight = dp(44)
        row.addView(this, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(4), 0, dp(4), 0) })
    }
    val place = chip(); val time = chip(); val photo = chip()
    fun refresh() {
        place.text = if (pickedPlace == null) t("Live location", "موجودہ مقام") else t("Chosen place", "منتخب مقام")
        place.setTextColor(if (pickedPlace == null) Color.WHITE else ORANGE)
        time.text = pickedTime?.let { SimpleDateFormat("dd MMM, HH:mm", Locale.US).format(it) } ?: t("Time now", "موجودہ وقت")
        time.setTextColor(if (pickedTime == null) Color.WHITE else ORANGE)
    }
    refresh()
    place.setOnClickListener { stampScreen { refresh() } }
    time.setOnClickListener { stampScreen { refresh() } }
    photo.text = t("Stamp photo", "تصویر پر مہر"); photo.setTextColor(Color.WHITE)
    photo.setOnClickListener { pickOld.launch(arrayOf("image/*")) }
    return row
}

// One screen for place, date and time, and how coordinates are shown. Nothing changes until the tick.
internal fun MainActivity.stampScreen(done: () -> Unit) {
    val dp = resources.displayMetrics.density
    fun px(v: Int) = (v * dp).toInt()
    val dialog = android.app.Dialog(this, android.R.style.Theme_Material_NoActionBar)
    val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(18), px(12), px(18), px(24)) }
    fun label(text: String) = page.addView(TextView(this).apply { this.text = text; setPadding(0, px(18), 0, px(6)) })
    fun line(vararg views: View) = LinearLayout(this).also { l ->
        views.forEach { l.addView(it, LinearLayout.LayoutParams(0, -2, 1f)) }
    }
    fun button(text: String, action: () -> Unit) = Button(this).apply {
        this.text = text; isAllCaps = false; setOnClickListener { action() }
    }
    // Two-way switch; the chosen side is orange with a tick
    fun pair(a: String, b: String, second: Boolean, changed: (Boolean) -> Unit) {
        val left = button(a) {}; val right = button(b) {}
        fun pick(s: Boolean) {
            left.text = if (s) a else "✓ $a"; right.text = if (s) "✓ $b" else b
            left.isSelected = !s; right.isSelected = s
            changed(s)
        }
        left.setOnClickListener { pick(false) }; right.setOnClickListener { pick(true) }
        page.addView(line(left, right)); pick(second)
    }
    var chosenPlace = pickedPlace != null
    var chosenTime = pickedTime != null
    var degrees = prefs.getInt("format", 0) == 2
    val when_ = Calendar.getInstance().apply { pickedTime?.let { time = it } }

    val back = button("←") { dialog.dismiss() }
    val tick = button("✓") {}
    page.addView(LinearLayout(this).apply {
        gravity = android.view.Gravity.CENTER_VERTICAL
        addView(back, px(56), -2)
        addView(TextView(context).apply { text = t("Stamp", "مہر"); textSize = 22f; setPadding(px(12), 0, 0, 0) },
            LinearLayout.LayoutParams(0, -2, 1f))
        addView(tick, px(56), -2)
    })

    fun field(hintText: String, value: String, number: Boolean) = EditText(this).apply {
        hint = hintText; setSingleLine(); setText(value)
        if (number) inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
    }
    fun number(v: Double?) = v?.let { "%.6f".format(Locale.US, it) }.orEmpty()
    val start = pickedPlace ?: fix
    val lat = field(t("Latitude", "عرض بلد"), number(start?.latitude), true)
    val lon = field(t("Longitude", "طول بلد"), number(start?.longitude), true)
    fun here() = address?.takeIf { a -> fix?.let { a.first.distanceTo(it) < 50 } == true }?.second.orEmpty()
    val name = field(t("Place name or address", "جگہ کا نام یا پتہ"), if (pickedPlace != null) pickedName else here(), false)
    val placeBox = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(line(lat, lon)); addView(name)
        addView(button(t("Use where I am now", "جہاں ہوں وہی لیں")) {
            val f = fix
            if (f == null) toast(t("No location yet", "ابھی مقام نہیں ملا"))
            else { lat.setText(number(f.latitude)); lon.setText(number(f.longitude)); name.setText(here()) }
        })
    }
    label(t("Location", "مقام"))
    pair(t("Live", "موجودہ"), t("Chosen", "منتخب"), chosenPlace) {
        chosenPlace = it; placeBox.visibility = if (it) View.VISIBLE else View.GONE
    }
    page.addView(placeBox)

    val date = button("") {}; val clock = button("") {}
    fun showWhen() {
        date.text = SimpleDateFormat("dd MMM yyyy", Locale.US).format(when_.time)
        clock.text = SimpleDateFormat("h:mm a", Locale.US).format(when_.time)
    }
    showWhen()
    date.setOnClickListener {
        DatePickerDialog(this, { _, y, m, d -> when_.set(y, m, d); showWhen() },
            when_.get(Calendar.YEAR), when_.get(Calendar.MONTH), when_.get(Calendar.DAY_OF_MONTH)).show()
    }
    clock.setOnClickListener {
        TimePickerDialog(this, { _, h, m -> when_.set(Calendar.HOUR_OF_DAY, h); when_.set(Calendar.MINUTE, m); showWhen() },
            when_.get(Calendar.HOUR_OF_DAY), when_.get(Calendar.MINUTE), false).show()
    }
    val timeBox = line(date, clock)
    label(t("Date and time", "تاریخ اور وقت"))
    pair(t("Now", "ابھی"), t("Chosen", "منتخب"), chosenTime) {
        chosenTime = it; timeBox.visibility = if (it) View.VISIBLE else View.GONE
    }
    page.addView(timeBox)

    label(t("Coordinates shown as", "نقاط دکھانے کا طریقہ"))
    pair(t("Decimal", "اعشاری"), t("Degrees, minutes", "ڈگری، منٹ"), degrees) { degrees = it }
    label(t("A chosen place or time is marked on the stamp as set by the user.", "منتخب مقام یا وقت مہر پر درج ہوگا۔"))

    tick.setOnClickListener {
        val y = lat.text.toString().toDoubleOrNull(); val x = lon.text.toString().toDoubleOrNull()
        if (chosenPlace && (y == null || x == null || y !in -90.0..90.0 || x !in -180.0..180.0)) {
            toast(t("Check the location", "مقام چیک کریں")); return@setOnClickListener
        }
        pickedPlace = if (chosenPlace) Location("manual").apply { latitude = y!!; longitude = x!! } else null
        pickedName = if (chosenPlace) name.text.toString().trim() else ""
        pickedTime = if (chosenTime) Date(when_.timeInMillis) else null
        // Keep a saved UTM or degree-sign format unless the user switched
        if (degrees != (prefs.getInt("format", 0) == 2)) prefs.edit().putInt("format", if (degrees) 2 else 0).apply()
        if (chosenPlace || chosenTime) audit("chose place or time for stamps")
        dialog.dismiss(); done()
    }
    lightControls(page)
    dialog.setContentView(ScrollView(this).apply { addView(page) })
    dialog.show()
    urduFont(dialog.window!!.decorView)
}

// Boxes and buttons share one light look, whatever the phone's theme; headings are white on the dark screen
internal fun lightControls(view: View) {
    val ctx = view.context
    val dp = ctx.resources.displayMetrics.density
    if (view is Button || view is EditText) {
        fun shape(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = (12 * dp).toFloat() }
        view.background = InsetDrawable(StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_selected), shape(ctx.brandColor()))
            addState(intArrayOf(), shape(ctx.cardColor()))
        }, (3 * dp).toInt())
        view.minimumHeight = (52 * dp).toInt()
        val side = (12 * dp).toInt()
        view.setPadding(side, side, side, side)
        if (view is Button) view.isAllCaps = false
    }
    if (view is TextView) {
        view.setTextColor(if (view is Button || view is EditText) ctx.inkColor() else Color.WHITE)
        if (view is EditText) view.setHintTextColor(ctx.mutedColor())
    }
    if (view is android.view.ViewGroup) for (i in 0 until view.childCount) lightControls(view.getChildAt(i))
}
