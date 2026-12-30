package pk.waqas.gpscamera

import android.Manifest.permission.*
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.*
import android.location.*
import android.os.*
import android.provider.MediaStore
import android.view.Gravity
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.effects.OverlayEffect
import androidx.camera.video.*
import androidx.camera.view.*
import androidx.camera.view.video.AudioConfig
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.*
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors

internal fun MainActivity.on(item: String): Boolean {
    val i = items.indexOf(item)
    return when (prefs.getInt("template", 1)) {
        0 -> i == 4 || i == 7 || i == 8
        1 -> i != 6
        2 -> true
        else -> prefs.getBoolean("show_$item", true)
    }
}

internal fun MainActivity.org() = prefs.getString("org", "").orEmpty()

internal fun MainActivity.detail(i: Int) = prefs.getString(fields[i].first, fields[i].second).orEmpty().trim()

internal fun MainActivity.order(): List<String> {
    val saved = prefs.getString("order", "").orEmpty().split(",").filter { it in groupNames }
    return saved + groupNames.keys.filter { it !in saved }
}

// Free text placed on the picture at the chosen spot
internal fun MainActivity.drawNote(c: Canvas, w: Float, h: Float) {
    noteBox = null
    if (!prefs.getBoolean("notes_on_picture", false)) return
    val words = listOf("project", "notes").map { prefs.getString(it, "").orEmpty() }.filter { it.isNotEmpty() }
    if (words.isEmpty()) return
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.textSize = minOf(w, h) * (20 + prefs.getInt("note_size", 30)) / 1000f
    paint.color = prefs.getInt("note_rgb", Color.YELLOW)
    paint.typeface = font("note_font", prefs.getBoolean("note_bold", false))
    paint.setShadowLayer(paint.textSize / 8, 0f, 0f, if (paint.color == Color.BLACK) Color.WHITE else Color.BLACK)
    val rows = words.flatMap { wrap(paint, it, w * prefs.getInt("note_w", 90) / 100f) }
    val x = (w - rows.maxOf { paint.measureText(it) }) * prefs.getInt("note_x", 50) / 100f
    val y = (h - rows.size * paint.textSize * 1.3f) * prefs.getInt("note_y", 10) / 100f
    val wide = rows.maxOf { paint.measureText(it) }
    val tall = rows.size * paint.textSize * 1.3f
    noteBox = RectF(x / w, y / h, (x + wide) / w, (y + tall) / h)
    frameShape = w / h
    if (prefs.getBoolean("note_back", false)) {
        val back = Paint().apply { color = 0x99000000.toInt() }
        c.drawRect(x - paint.textSize / 3, y, x + wide + paint.textSize / 3, y + tall + paint.textSize / 4, back)
    }
    rows.forEachIndexed { i, row -> c.drawText(row, x, y + paint.textSize * (1 + i * 1.3f), paint) }
}

internal fun MainActivity.font(key: String, bold: Boolean): Typeface =
    Typeface.create(fonts[prefs.getInt(key, 0).coerceIn(0, fonts.size - 1)].second, if (bold) Typeface.BOLD else Typeface.NORMAL)

internal fun MainActivity.stampPercent() = prefs.getInt("stamp_pct", listOf(77, 100, 131)[prefs.getInt("size", 1)])

internal fun MainActivity.wrap(paint: Paint, text: String, room: Float): List<String> {
    val rows = mutableListOf<String>()
    for (part in text.split("\n")) {
        var rest = part.trim()
        while (rest.isNotEmpty()) {
            var n = paint.breakText(rest, true, room, null).coerceAtLeast(1)
            if (n < rest.length) rest.lastIndexOf(' ', n).let { if (it > 0) n = it }
            rows += rest.take(n).trim(); rest = rest.drop(n).trim()
        }
    }
    return rows
}

// Changes show on the live preview while the sliders move

internal fun MainActivity.stamp(c: Canvas, w: Float, h: Float, live: Location? = fix, now: Date = Date(), given: String? = null) {
    // A place or time chosen on the camera screen replaces the live one, and the stamp says so
    val own = given == null
    val l = if (own) pickedPlace ?: live else live
    val at = if (own) pickedTime ?: now else now
    val manual = given ?: if (pickedPlace != null || pickedTime != null) "Location/time set by user" else null
    drawNote(c, w, h)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.typeface = font("stamp_font", false)
    val lines = mutableListOf<String>()
    val groups = mutableMapOf<String, List<String>>()
    val captions = prefs.getBoolean("captions", false)
    fun flush(key: String, caption: String = "") {
        if (lines.isNotEmpty()) {
            if (captions && caption.isNotEmpty()) lines[0] = "$caption: ${lines[0]}"
            groups[key] = lines.toList(); lines.clear()
        }
    }
    fun add(vararg parts: String) {
        val t = parts.filter { it.isNotEmpty() }.joinToString("  |  ")
        if (t.isNotEmpty()) lines += t
    }
    if (prefs.getInt("template", 1) != 0) add(prefs.getString("dept", "").orEmpty(), org())
    flush("org", "Organisation")
    if (on(items[0])) add(detail(0), detail(1))
    flush("name", "Name")
    if (on(items[1])) add(detail(5), if (detail(6).isEmpty()) "" else "Ref " + detail(6))
    flush("site", "Site")
    if (on(items[2])) add(detail(2), detail(3), detail(4))
    flush("area", "Area")
    if (on(items[3])) add(detail(7))
    flush("category", "Category")
    for ((key, title) in listOf("project" to "Project", "notes" to "Notes")) {
        val value = prefs.getString(key, "").orEmpty()
        if (value.isEmpty() || !prefs.getBoolean("notes_on_stamp", true)) continue
        lines += "$title: $value"
    }
    flush("notes")
    if (!own || pickedPlace != null) {
        // Added afterwards: no live accuracy, direction or GPS warnings to show
        if (own && on(items[9]) && pickedName.isNotEmpty()) lines += pickedName
        flush("address", "Address")
        if (l != null) lines += coordinates(l)
        flush("coords", "Location")
    } else if (l == null) lines += "NO GPS FIX" else {
        val age = (SystemClock.elapsedRealtimeNanos() - l.elapsedRealtimeNanos) / 1_000_000_000
        @Suppress("DEPRECATION") val mock = l.isFromMockProvider
        // warnings stay on even when the GPS items are switched off
        val flag = when {
            mock -> "MOCK LOCATION"
            age > 15 -> "OLD FIX ${age}s"
            !l.hasAccuracy() || l.accuracy > 30 -> "WEAK GPS"
            else -> ""
        }
        val place = address
        if (on(items[9]) && place != null && place.first.distanceTo(l) < 50) {
            lines += place.second
        }
        flush("address", "Address")
        if (on(items[4])) lines += coordinates(l)
        flush("coords", "Location")
        val h = heading
        if (on(items[10]) && h != null) lines += "Direction " +
            listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")[((h + 22.5f) / 45).toInt() % 8] + " (${h.toInt()}°)"
        flush("direction")
        add(if (on(items[5])) String.format(Locale.US, "Accuracy %.0f m", l.accuracy) else "",
            if (on(items[6]) && l.hasAltitude()) String.format(Locale.US, "Altitude %.0f m", l.altitude) else "",
            flag)
    }
    flush(if (l == null) "coords" else "accuracy")
    if (on(items[7])) lines += SimpleDateFormat("dd-MM-yyyy HH:mm:ss z", Locale.US).format(at)
    flush("date", "Date")
    order().forEach { key -> groups[key]?.let { lines += it } }
    if (!manual.isNullOrEmpty()) lines += manual // shown whenever a person set the place or time
    if (lines.isEmpty()) return
    var size = minOf(w, h) / 34f * stampPercent() / 100f
    val place = prefs.getInt("logo_pos", 0)
    val mark = if (place == 6) null else logo
    val inside = mark != null && place < 2
    val shape = if (mark == null) 1f else mark.width.toFloat() / mark.height
    val smallest = minOf(w, h) * listOf(0.10f, 0.16f, 0.24f)[prefs.getInt("logo_size", 1)]
    var rows: List<String>
    var height: Float
    var logoWidth: Float
    while (true) {
        paint.textSize = size
        // Inside the stamp the logo is as tall as the stamp itself, so its width follows the number of lines
        logoWidth = if (inside) maxOf(lines.size * size * 1.4f + size, smallest) * shape else 0f
        var room = minOf(w - 4 * size - logoWidth, w * prefs.getInt("stamp_w", 80) / 100f).coerceAtLeast(size * 4)
        rows = lines.flatMap { wrap(paint, it, room) }
        height = rows.size * size * 1.4f + size
        if (inside) {
            height = maxOf(height, smallest)
            logoWidth = height * shape
        }
        val fits = height <= h * 0.85f && (!inside || logoWidth + rows.maxOf { paint.measureText(it) } + 4 * size <= w)
        if (fits || size < 8f) break
        size *= 0.9f
    }
    lines.clear(); lines.addAll(rows)
    val widest = lines.maxOf { paint.measureText(it) }
    stampTextShare = widest / w
    val pad = size * 0.6f
    val boxWidth = widest + pad * 2 + logoWidth
    val corner = prefs.getInt("corner", if (prefs.getBoolean("top", false)) 2 else 0)
    val x = if (corner % 2 == 0) pad else w - pad - boxWidth
    val y = if (corner < 2) h - pad - height else pad
    stampBox = RectF(x / w, y / h, (x + boxWidth) / w, (y + height) / h)
    frameShape = w / h
    val box = RectF(x, y, x + boxWidth, y + height)
    val dim = prefs.getInt("dim", 60)
    if (on(items[8]) && dim > 0) {
        paint.color = Color.argb(dim * 255 / 100, 0, 0, 0)
        c.drawRoundRect(box, pad, pad, paint)
    } else paint.setShadowLayer(size / 8, 0f, 0f, Color.BLACK)
    paint.color = prefs.getInt("stamp_rgb", Color.WHITE)
    var textX = x + pad
    if (mark != null) {
        if (inside) {
            val left = if (place == 0) x else x + boxWidth - logoWidth
            c.drawBitmap(mark, null, RectF(left, y, left + logoWidth, y + height), paint)
            if (place == 0) textX += logoWidth
        } else {
            val tall = smallest / maxOf(1f, shape)
            val wide = tall * shape
            val left = if (place % 2 == 0) pad else w - pad - wide
            var top = if (place < 4) pad else h - pad - tall
            // Never cover the stamp: move just above or below it
            if (RectF.intersects(RectF(left, top, left + wide, top + tall), box))
                top = if (place < 4) box.bottom + pad else box.top - pad - tall
            c.drawBitmap(mark, null, RectF(left, top, left + wide, top + tall), paint)
        }
    }
    lines.forEachIndexed { i, t -> c.drawText(t, textX, y + pad * 0.4f + size * (i * 1.4f + 1.2f), paint) }
}
