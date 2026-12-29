package pk.waqas.gpscamera

import android.graphics.Bitmap
import android.graphics.Canvas

// Draws the stamp as the chosen template would, using the other saved settings
internal fun MainActivity.templatePreview(position: Int): Bitmap {
    val saved = prefs.getInt("template", 1)
    val picture = Bitmap.createBitmap(720, 540, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(picture)
    canvas.drawColor(0xFF455A64.toInt())
    try {
        prefs.edit().putInt("template", position).apply()
        stamp(canvas, 720f, 540f)
    } finally { prefs.edit().putInt("template", saved).apply() }
    return picture
}
