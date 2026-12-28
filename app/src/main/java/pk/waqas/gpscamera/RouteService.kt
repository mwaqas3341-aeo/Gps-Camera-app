package pk.waqas.gpscamera

import android.annotation.SuppressLint
import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import java.io.File

// Records the route while a trip is running; a notification stays visible the whole time
class RouteService : Service(), LocationListener {
    private val manager by lazy { getSystemService(LOCATION_SERVICE) as LocationManager }

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            if (Build.VERSION.SDK_INT >= 26) (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(NotificationChannel("route", "Route tracking", NotificationManager.IMPORTANCE_LOW))
            @Suppress("DEPRECATION")
            val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, "route") else Notification.Builder(this)
            val note = builder.setSmallIcon(R.drawable.ic_map).setContentTitle("GPS Camera is recording your route")
                .setContentText("Tap to stop").setOngoing(true)
                .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, RouteActivity::class.java),
                    if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)).build()
            if (Build.VERSION.SDK_INT >= 29) startForeground(1, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            else startForeground(1, note)
            manager.removeUpdates(this)
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 10_000L, 0f, this)
        } catch (e: Exception) { stopSelf() }
        return START_STICKY
    }

    override fun onLocationChanged(l: Location) {
        val name = getSharedPreferences("route", MODE_PRIVATE).getString("active", null) ?: return stopSelf()
        if (l.accuracy > 50) return
        Routes.file(this, name).appendText("${l.time},${l.latitude},${l.longitude},${l.accuracy}\n")
    }

    override fun onDestroy() { manager.removeUpdates(this); super.onDestroy() }
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}
    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
}

class Point(val time: Long, val lat: Double, val lon: Double)
class Stop(val from: Long, val to: Long, val lat: Double, val lon: Double)

object Routes {
    private fun folder(c: android.content.Context) = File(c.filesDir, "routes").apply { mkdirs() }
    fun file(c: android.content.Context, name: String) = File(folder(c), "$name.csv")
    fun all(c: android.content.Context) = folder(c).listFiles()?.map { it.name.removeSuffix(".csv") }?.sortedDescending().orEmpty()

    fun points(c: android.content.Context, name: String) = file(c, name).let { f ->
        if (!f.exists()) emptyList() else f.readLines().mapNotNull {
            val p = it.split(",")
            val t = p.getOrNull(0)?.toLongOrNull(); val a = p.getOrNull(1)?.toDoubleOrNull(); val o = p.getOrNull(2)?.toDoubleOrNull()
            if (t == null || a == null || o == null) null else Point(t, a, o)
        }
    }

    private fun metres(a: Point, b: Point) = FloatArray(1).also { Location.distanceBetween(a.lat, a.lon, b.lat, b.lon, it) }[0]

    // A stop is 3 minutes or more spent within 50 metres
    fun stops(points: List<Point>): List<Stop> {
        val found = mutableListOf<Stop>()
        var i = 0
        while (i < points.size) {
            var j = i
            while (j + 1 < points.size && metres(points[i], points[j + 1]) <= 50) j++
            if (points[j].time - points[i].time >= 180_000) {
                found += Stop(points[i].time, points[j].time, points[i].lat, points[i].lon); i = j + 1
            } else i++
        }
        return found
    }

    fun distanceKm(points: List<Point>): Double {
        var total = 0.0
        var last = points.firstOrNull() ?: return 0.0
        for (p in points) { val d = metres(last, p); if (d > 20) { total += d; last = p } }
        return total / 1000
    }
}
