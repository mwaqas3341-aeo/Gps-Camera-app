package pk.waqas.gpscamera

import android.app.AlertDialog
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.location.Location
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun format(pattern: String) = SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }

// Stamps a photo already on the phone. The original file is not changed.
internal fun MainActivity.stampOld(uri: Uri) {
    var lat = ""; var lon = ""; var time = ""; var turn = 0f
    if (Build.VERSION.SDK_INT >= 24) try {
        contentResolver.openInputStream(uri)?.use {
            val exif = ExifInterface(it)
            val at = FloatArray(2)
            if (exif.getLatLong(at)) { lat = "%.6f".format(Locale.US, at[0]); lon = "%.6f".format(Locale.US, at[1]) }
            exif.getAttribute(ExifInterface.TAG_DATETIME)?.let { s ->
                time = format("dd-MM-yyyy HH:mm").format(format("yyyy:MM:dd HH:mm:ss").parse(s)!!)
            }
            turn = when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f }
        }
    } catch (e: Exception) { android.util.Log.w("GpsCamera", "No photo data", e) }
    val pad = (20 * resources.displayMetrics.density).toInt()
    val form = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad / 2, pad, 0) }
    fun field(label: String, value: String) = EditText(this).apply {
        setSingleLine(); setText(value)
        form.addView(TextView(context).apply { text = label }); form.addView(this)
    }
    val latBox = field(t("Latitude", "عرض بلد"), lat)
    val lonBox = field(t("Longitude", "طول بلد"), lon)
    val timeBox = field(t("Date and time (dd-mm-yyyy hh:mm)", "تاریخ اور وقت (dd-mm-yyyy hh:mm)"), time)
    form.addView(TextView(this).apply {
        text = t("If you change these, the stamp will say they were set by you.",
            "اگر آپ اندراج بدلیں گے تو مہر پر لکھا ہوگا۔")
    })
    val dialog = AlertDialog.Builder(this).setTitle(t("Stamp a gallery photo", "گیلری کی تصویر پر مہر"))
        .setView(android.widget.ScrollView(this).apply { addView(form) })
        .setPositiveButton(t("Save", "محفوظ"), null).setNegativeButton(t("Cancel", "منسوخ"), null).show()
    urduFont(dialog.window!!.decorView)
    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
        val a = latBox.text.toString().trim(); val b = lonBox.text.toString().trim()
        val y = a.toDoubleOrNull(); val x = b.toDoubleOrNull()
        val place = if (y != null && x != null && y in -90.0..90.0 && x in -180.0..180.0)
            Location("manual").apply { latitude = y; longitude = x } else null
        val typed = timeBox.text.toString().trim()
        val at = try { format("dd-MM-yyyy HH:mm").parse(typed) } catch (e: Exception) { null }
        if (at == null || (place == null && (a.isNotEmpty() || b.isNotEmpty()))) {
            toast(t("Check the location and time", "مقام اور وقت چیک کریں")); return@setOnClickListener
        }
        val edited = a != lat || b != lon || typed != time
        val note = if (edited) "Location/time set by user" else "" // unchanged data from the photo itself needs no mark
        dialog.dismiss()
        Thread { saveStamped(uri, turn, place, at, note) }.start()
    }
}

private fun MainActivity.saveStamped(uri: Uri, turn: Float, place: Location?, at: Date, note: String) {
    try {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, size) }
        val options = BitmapFactory.Options()
        options.inSampleSize = 1
        while (maxOf(size.outWidth, size.outHeight) / options.inSampleSize > 4096) options.inSampleSize *= 2
        var picture = contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, options) }!!
        if (turn != 0f) picture = Bitmap.createBitmap(picture, 0, 0, picture.width, picture.height, Matrix().apply { postRotate(turn) }, true)
        val copy = picture.copy(Bitmap.Config.ARGB_8888, true)
        stamp(Canvas(copy), copy.width.toFloat(), copy.height.toFloat(), place, at, note)
        val out = ByteArrayOutputStream()
        copy.compress(Bitmap.CompressFormat.JPEG, 92, out)
        write("GP_${System.currentTimeMillis()}_stamped.jpg", "Pictures", out.toByteArray())
        audit(if (note.isEmpty()) "stamped a gallery photo" else "stamped a gallery photo, values entered by user")
        toast(t("Stamped copy saved", "مہر والی نقل محفوظ ہو گئی"))
    } catch (e: Throwable) { toast("Could not stamp: ${e.message}") }
}
