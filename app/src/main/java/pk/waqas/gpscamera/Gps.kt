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

internal fun MainActivity.liveText(): String {
    val l = fix ?: return t("Getting Location", "مقام تلاش ہو رہا ہے")
    val age = (SystemClock.elapsedRealtimeNanos() - l.elapsedRealtimeNanos) / 1_000_000_000
    val place = address
    return listOfNotNull(
        if (poor(l)) t("Poor Accuracy", "کم درستگی") else t("GPS Ready", "جی پی ایس تیار"),
        String.format(Locale.US, "Latitude: %.6f\nLongitude: %.6f", l.latitude, l.longitude),
        if (l.hasAccuracy()) "Accuracy: ${l.accuracy.toInt()} m" else null,
        if (l.hasAltitude()) "Altitude: ${l.altitude.toInt()} m" else null,
        "Source: ${l.provider}, ${age}s ago",
        if (place != null && place.first.distanceTo(l) < 50) "Address: ${place.second}" else null,
        SimpleDateFormat("dd-MM-yyyy HH:mm:ss z", Locale.US).format(Date())
    ).joinToString("\n")
}

internal fun MainActivity.coordinates(l: Location): String {
    val lat = l.latitude; val lon = l.longitude
    val ns = if (lat >= 0) "N" else "S"; val ew = if (lon >= 0) "E" else "W"
    fun dms(v: Double): String {
        val total = Math.round(Math.abs(v) * 360000)
        return String.format(Locale.US, "%d°%02d'%05.2f\"", total / 360000, total / 6000 % 60, total % 6000 / 100.0)
    }
    return when (prefs.getInt("format", 0)) {
        1 -> String.format(Locale.US, "%.6f°%s %.6f°%s", Math.abs(lat), ns, Math.abs(lon), ew)
        2 -> "${dms(lat)}$ns ${dms(lon)}$ew"
        3 -> utm(lat, lon)
        else -> String.format(Locale.US, "%.6f, %.6f", lat, lon)
    }
}

internal fun MainActivity.utm(lat: Double, lon: Double): String {
    val a = 6378137.0; val f = 1 / 298.257223563; val k = 0.9996
    val e2 = f * (2 - f); val ep = e2 / (1 - e2)
    val zone = (((lon + 180) / 6).toInt() + 1).coerceAtMost(60)
    val p = Math.toRadians(lat)
    val n = a / Math.sqrt(1 - e2 * Math.sin(p) * Math.sin(p))
    val t = Math.tan(p) * Math.tan(p)
    val c = ep * Math.cos(p) * Math.cos(p)
    val d = Math.cos(p) * Math.toRadians(lon - ((zone - 1) * 6 - 177))
    val m = a * ((1 - e2 / 4 - 3 * e2 * e2 / 64 - 5 * e2 * e2 * e2 / 256) * p -
        (3 * e2 / 8 + 3 * e2 * e2 / 32 + 45 * e2 * e2 * e2 / 1024) * Math.sin(2 * p) +
        (15 * e2 * e2 / 256 + 45 * e2 * e2 * e2 / 1024) * Math.sin(4 * p) -
        (35 * e2 * e2 * e2 / 3072) * Math.sin(6 * p))
    val east = k * n * (d + (1 - t + c) * Math.pow(d, 3.0) / 6 +
        (5 - 18 * t + t * t + 72 * c - 58 * ep) * Math.pow(d, 5.0) / 120) + 500000
    var north = k * (m + n * Math.tan(p) * (d * d / 2 + (5 - t + 9 * c + 4 * c * c) * Math.pow(d, 4.0) / 24 +
        (61 - 58 * t + t * t + 600 * c - 330 * ep) * Math.pow(d, 6.0) / 720))
    if (lat < 0) north += 10000000
    return "UTM $zone${if (lat >= 0) "N" else "S"} ${Math.round(east)}E ${Math.round(north)}N"
}

internal fun MainActivity.poor(l: Location?) = l == null || !l.hasAccuracy() || l.accuracy > 30 ||
    SystemClock.elapsedRealtimeNanos() - l.elapsedRealtimeNanos > 15_000_000_000L

internal fun MainActivity.lookup(l: Location) {
    val old = address
    val now = SystemClock.elapsedRealtime()
    if (looking || now - lookedUp < 10_000 || (old != null && old.first.distanceTo(l) < 30) || !Geocoder.isPresent()) return
    looking = true; lookedUp = now
    val at = Location(l)
    kotlin.concurrent.thread {
        try {
            @Suppress("DEPRECATION")
            val found = Geocoder(this, Locale.ENGLISH).getFromLocation(at.latitude, at.longitude, 1)
            found?.firstOrNull()?.getAddressLine(0)?.let { address = at to it }
        } catch (_: Exception) { } // offline: coordinates are still saved
        finally { looking = false }
    }
}

// One line per GPS fix while a video is recording
internal fun MainActivity.track(l: Location) {
    val id = trackId ?: return
    val file = File(filesDir, "video_tracks.csv")
    if (!file.exists()) file.writeText("video_id,time,latitude,longitude,accuracy_m\n")
    file.appendText(csvRow(listOf(id, Date(), l.latitude, l.longitude, l.accuracy)))
}
