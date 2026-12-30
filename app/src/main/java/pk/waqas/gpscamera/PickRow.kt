package pk.waqas.gpscamera

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.graphics.Color
import android.location.Location
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private const val ORANGE = 0xFFFF8A00.toInt()

// Place, time and gallery buttons under the preview. Choices last until the app is closed.
internal fun MainActivity.pickRow(): View {
    val row = LinearLayout(this).apply { setBackgroundColor(0xFF121212.toInt()) }
    fun chip(label: String, action: (Button) -> Unit) = Button(this).apply {
        text = label; isAllCaps = false; textSize = 13f; setTextColor(Color.WHITE)
        setOnClickListener { action(this) }
        row.addView(this, LinearLayout.LayoutParams(0, -2, 1f))
    }
    fun show(b: Button, chosen: Boolean, label: String) { b.text = label; b.setTextColor(if (chosen) ORANGE else Color.WHITE) }
    fun livePlace() = t("Live location", "موجودہ مقام")
    fun timeNow() = t("Time now", "موجودہ وقت")
    chip(livePlace()) { button ->
        val start = pickedPlace ?: fix
        val pad = (20 * resources.displayMetrics.density).toInt()
        val form = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, 0, pad, 0) }
        fun box(label: String, value: Double?) = EditText(this).apply {
            hint = label; setText(value?.let { "%.6f".format(Locale.US, it) }.orEmpty())
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
            form.addView(this)
        }
        val lat = box(t("Latitude", "عرض بلد"), start?.latitude)
        val lon = box(t("Longitude", "طول بلد"), start?.longitude)
        val dialog = AlertDialog.Builder(this).setTitle(t("Choose place", "مقام منتخب کریں")).setView(form)
            .setPositiveButton(t("Use chosen", "منتخب لگائیں")) { _, _ ->
                val y = lat.text.toString().toDoubleOrNull(); val x = lon.text.toString().toDoubleOrNull()
                if (y == null || x == null || y !in -90.0..90.0 || x !in -180.0..180.0) toast(t("Check the location", "مقام چیک کریں"))
                else {
                    pickedPlace = Location("manual").apply { latitude = y; longitude = x }
                    show(button, true, t("Chosen place", "منتخب مقام"))
                    audit("chose a place for stamps")
                }
            }
            .setNegativeButton(t("Use live", "موجودہ")) { _, _ -> pickedPlace = null; show(button, false, livePlace()) }
            .show()
        urduFont(dialog.window!!.decorView)
    }
    chip(timeNow()) { button ->
        val c = Calendar.getInstance().apply { pickedTime?.let { time = it } }
        val date = DatePickerDialog(this, { _, year, month, day ->
            TimePickerDialog(this, { _, hour, minute ->
                c.set(year, month, day, hour, minute, 0)
                pickedTime = c.time
                show(button, true, SimpleDateFormat("dd MMM, HH:mm", Locale.US).format(c.time))
                audit("chose a time for stamps")
            }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), false).show()
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH))
        date.setButton(DatePickerDialog.BUTTON_NEUTRAL, t("Time now", "موجودہ وقت")) { _, _ ->
            pickedTime = null; show(button, false, timeNow())
        }
        date.show()
    }
    chip(t("Stamp photo", "تصویر پر مہر")) { pickOld.launch(arrayOf("image/*")) }
    return row
}
