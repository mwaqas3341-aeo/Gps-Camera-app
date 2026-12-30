package pk.waqas.gpscamera

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.*

class RouteActivity : ComponentActivity() {
    private val prefs by lazy { getSharedPreferences("route", MODE_PRIVATE) }
    private var exporting: String? = null
    private lateinit var page: LinearLayout
    private val day = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.US)
    private val askNotify = registerForActivityResult(ActivityResultContracts.RequestPermission()) { begin() }
    private val export = registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { save(it) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        exporting = state?.getString("exporting")
        page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true; setBackgroundColor(pageColor()) }
        setContentView(page)
    }

    override fun onSaveInstanceState(out: Bundle) { out.putString("exporting", exporting); super.onSaveInstanceState(out) }
    override fun onResume() { super.onResume(); list() }

    private fun button(label: String, action: () -> Unit) =
        ghostButton(label) { action() }.also { page.addView(it, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }) }
    private fun text(value: String) = TextView(this).apply {
        text = value; textSize = 14f; setTextColor(inkColor())
        setPadding(dp(32), dp(14), dp(32), dp(14))
    }

    private fun list() {
        page.removeAllViews()
        val active = prefs.getString("active", null)
        if (active == null) button(tr("Start route")) { start() }
        else button(tr("Stop route")) {
            prefs.edit().remove("active").apply()
            stopService(Intent(this, RouteService::class.java))
            list()
        }
        page.addView(text(if (active == null) "Records your path and stops until you tap Stop."
            else "Recording. It continues with the screen off. Stops of 3 minutes or more are noted."))
        val names = Routes.all(this)
        val view = ListView(this)
        view.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, names.map {
            val p = Routes.points(this, it)
            val place = prefs.getString("name_$it", null)?.let { n -> "$n\n" } ?: ""
            place +             if (p.isEmpty()) "$it (no points yet)" else
                "${day.format(Date(p.first().time))}\n%.1f km, %d stops".format(Locale.US, Routes.distanceKm(p), Routes.stops(p).size)
        })
        view.setOnItemClickListener { _, _, i, _ -> show(names[i]) }
        page.addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
    }

    private fun start() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            return toast(tr("Allow precise location first"))
        if (Build.VERSION.SDK_INT >= 33) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS) else begin()
    }

    private fun begin() {
        val name = "R_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        prefs.edit().putString("active", name).apply()
        Routes.file(this, name).createNewFile()
        try { ContextCompat.startForegroundService(this, Intent(this, RouteService::class.java)) }
        catch (e: Exception) { prefs.edit().remove("active").apply(); toast("Cannot start: ${e.message}") }
        list()
    }

    private fun show(name: String) {
        val points = Routes.points(this, name)
        val stops = Routes.stops(points)
        val time = SimpleDateFormat("HH:mm", Locale.US)
        val notes = stops.mapIndexed { i, s ->
            "Stop ${i + 1}: ${time.format(Date(s.from))} to ${time.format(Date(s.to))} (${(s.to - s.from) / 60000} min)"
        }
        page.removeAllViews()
        button(tr("Back")) { list() }
        button(tr("Export CSV")) { exporting = name; export.launch("$name.csv") }
        button(tr("Delete route")) {
            if (name == prefs.getString("active", null)) toast(tr("Stop the route first"))
            else AlertDialog.Builder(this).setTitle("Delete this route?")
                .setPositiveButton("Delete") { _, _ -> Routes.file(this, name).delete(); list() }
                .setNegativeButton("Cancel", null).show()
        }
        val summary = "Distance %.1f km\n".format(Locale.US, Routes.distanceKm(points)) +
            (if (points.isEmpty()) "No points recorded" else "${day.format(Date(points.first().time))} to ${day.format(Date(points.last().time))}") +
            "\n" + if (notes.isEmpty()) "No stops" else notes.joinToString("\n")
        page.addView(ScrollView(this).apply { addView(text(summary)) }, LinearLayout.LayoutParams(-1, 0, 1f))
        if (points.isEmpty()) return
        val line = JSONArray(); points.forEach { line.put(JSONArray().put(it.lat).put(it.lon)) }
        val marks = JSONArray(); stops.forEachIndexed { i, s -> marks.put(JSONArray().put(s.lat).put(s.lon).put(notes[i])) }
        val web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.webViewClient = object : WebViewClient() {
            @Deprecated("Deprecated in Java")
            override fun shouldOverrideUrlLoading(view: WebView, url: String) = true
        }
        val html = """<!doctype html><meta name="viewport" content="width=device-width,initial-scale=1">
<link rel="stylesheet" href="https://cdnjs.cloudflare.com/ajax/libs/leaflet/1.9.4/leaflet.min.css">
<style>html,body,#m{height:100%;margin:0}</style><div id="m">Map needs internet.</div>
<script src="https://cdnjs.cloudflare.com/ajax/libs/leaflet/1.9.4/leaflet.min.js"></script><script>
var m=document.getElementById('m');m.textContent='';var map=L.map(m),line=$line;
L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png',{attribution:'&copy; OpenStreetMap contributors'}).addTo(map);
var path=L.polyline(line,{color:'#FF8A00',weight:5}).addTo(map);
$marks.forEach(function(s){L.circleMarker([s[0],s[1]],{radius:9,color:'#E53935',fillOpacity:.9}).addTo(map).bindPopup(s[2]);});
map.fitBounds(path.getBounds(),{maxZoom:17,padding:[20,20]});</script>"""
        web.loadDataWithBaseURL("https://github.com/mwaqas3341-aeo/Gps-Camera-app/", html, "text/html", "utf-8", null)
        page.addView(web, LinearLayout.LayoutParams(-1, 0, 2f))
    }

    private fun save(uri: Uri?) {
        val name = exporting ?: return
        if (uri == null) return
        try {
            val points = Routes.points(this, name)
            val full = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
            val rows = StringBuilder("type,from,to,minutes,latitude,longitude\n")
            Routes.stops(points).forEach {
                rows.append("stop,${full.format(Date(it.from))},${full.format(Date(it.to))},${(it.to - it.from) / 60000},${it.lat},${it.lon}\n")
            }
            points.forEach { rows.append("point,${full.format(Date(it.time))},,,${it.lat},${it.lon}\n") }
            contentResolver.openOutputStream(uri)!!.use { it.write(rows.toString().toByteArray()) }
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "text/csv").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (e: android.content.ActivityNotFoundException) { toast(tr("Saved, but no app can open CSV")) }
        catch (e: Exception) { toast("Export failed: ${e.message}") }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}
