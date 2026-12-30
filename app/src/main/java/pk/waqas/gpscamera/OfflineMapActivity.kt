package pk.waqas.gpscamera

import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import org.mapsforge.core.model.LatLong
import org.mapsforge.core.model.Point
import org.mapsforge.map.android.graphics.AndroidGraphicFactory
import org.mapsforge.map.android.util.AndroidUtil
import org.mapsforge.map.android.view.MapView
import org.mapsforge.map.layer.overlay.Marker
import org.mapsforge.map.layer.renderer.TileRendererLayer
import org.mapsforge.map.reader.MapFile
import org.mapsforge.map.rendertheme.InternalRenderTheme
import java.io.File

class OfflineMapActivity : ComponentActivity() {
    private val prefs by lazy { getSharedPreferences("map", MODE_PRIVATE) }
    private val manager by lazy { getSystemService(DOWNLOAD_SERVICE) as DownloadManager }
    private val file by lazy { File(getExternalFilesDir(null), "pakistan.map") }
    private lateinit var root: LinearLayout
    private var map: MapView? = null
    private var poll: Runnable? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        AndroidGraphicFactory.createInstance(application)
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true; setBackgroundColor(pageColor()) }
        setContentView(root)
        render()
    }

    private fun text(s: String) = TextView(this).apply {
        text = s; textSize = 14f; setTextColor(inkColor())
        setPadding(dp(30), dp(20), dp(30), dp(20)); root.addView(this)
    }
    private fun button(s: String, action: () -> Unit) =
        ghostButton(s) { action() }.also { root.addView(it, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }) }

    // Status of the saved download id, with bytes so far and total
    private fun progress(): Triple<Int, Long, Long>? {
        val id = prefs.getLong("download", -1)
        if (id < 0) return null
        manager.query(DownloadManager.Query().setFilterById(id))?.use {
            if (it.moveToFirst()) return Triple(
                it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)))
        }
        return null
    }

    private fun render() {
        poll?.let { root.removeCallbacks(it) }
        map?.destroyAll(); map = null
        root.removeAllViews()
        val p = progress()
        val done = file.exists() && (p == null || p.first == DownloadManager.STATUS_SUCCESSFUL)
        if (done) return showMap()
        if (p != null && p.first != DownloadManager.STATUS_FAILED) {
            val info = text(tr("Downloading…"))
            button(tr("Cancel download")) { remove(); render() }
            val next = object : Runnable {
                override fun run() {
                    val now = progress()
                    if (now == null || now.first == DownloadManager.STATUS_SUCCESSFUL ||
                        now.first == DownloadManager.STATUS_FAILED) return render()
                    info.text = "Downloading ${now.second / 1_000_000} of " +
                        (if (now.third > 0) "${now.third / 1_000_000} MB" else "about 190 MB")
                    root.postDelayed(this, 1000)
                }
            }
            poll = next
            next.run()
            return
        }
        text((if (p != null) "The download failed. Check internet and free storage.\n\n" else "") +
            "Download the Pakistan map once (about 190 MB). After that it works without internet.\n\n" +
            "Map data © OpenStreetMap contributors, file from mapsforge.org.")
        button(tr("Download offline map")) { download() }
        button(tr("Online map")) { startActivity(Intent(this, MapActivity::class.java)) }
    }

    private fun download() {
        try {
            remove()
            val request = DownloadManager.Request(Uri.parse("https://download.mapsforge.org/maps/v5/asia/pakistan.map"))
                .setTitle("Pakistan offline map")
                .setDestinationInExternalFilesDir(this, null, "pakistan.map")
            prefs.edit().putLong("download", manager.enqueue(request)).apply()
        } catch (e: Exception) { Toast.makeText(this, "Download failed: ${e.message}", Toast.LENGTH_LONG).show() }
        render()
    }

    private fun remove() {
        val id = prefs.getLong("download", -1)
        if (id >= 0) manager.remove(id)
        file.delete()
        prefs.edit().remove("download").apply()
    }

    private fun showMap() {
        button(tr("Online map")) { startActivity(Intent(this, MapActivity::class.java)) }
        button(tr("Delete offline map")) {
            AlertDialog.Builder(this).setTitle(tr("Delete the offline map?"))
                .setPositiveButton(tr("Delete")) { _, _ -> remove(); render() }
                .setNegativeButton(tr("Cancel"), null).show()
        }
        text("Tap a pin for details. Orange: photos, blue: videos. © OpenStreetMap contributors")
        try {
            val view = MapView(this)
            val size = view.model.displayModel.tileSize
            val cache = AndroidUtil.createTileCache(this, "offline", size, 1f,
                view.model.frameBufferModel.overdrawFactor)
            val layer = TileRendererLayer(cache, MapFile(file), view.model.mapViewPosition,
                AndroidGraphicFactory.INSTANCE)
            layer.setXmlRenderTheme(InternalRenderTheme.DEFAULT)
            view.layerManager.layers.add(layer)
            view.isClickable = true
            view.setBuiltInZoomControls(true)
            val shots = Records.load(this).values.filter { it.lat != null && it.lon != null }.sortedBy { it.id }
            val dot = GradientDrawable().apply {
                shape = GradientDrawable.OVAL; setColor(0xFFFF8A00.toInt()); setStroke(4, -1); setSize(40, 40)
            }
            for (s in shots) {
                val bitmap = AndroidGraphicFactory.convertToBitmap(dot)
                view.layerManager.layers.add(object : Marker(LatLong(s.lat!!, s.lon!!), bitmap, 0, 0) {
                    override fun onTap(tapLatLong: LatLong, layerXY: Point, tapXY: Point): Boolean {
                        if (!contains(layerXY, tapXY)) return false
                        AlertDialog.Builder(this@OfflineMapActivity).setTitle(s.id)
                            .setMessage("${s.school}\n${s.lat}, ${s.lon}\nAccuracy ${s.accuracy} m")
                            .setPositiveButton(tr("OK"), null).show()
                        return true
                    }
                })
            }
            // One blue pin where each recorded video started
            val blue = GradientDrawable().apply {
                shape = GradientDrawable.OVAL; setColor(0xFF1E88E5.toInt()); setStroke(4, -1); setSize(40, 40)
            }
            Records.csv(File(filesDir, "video_tracks.csv")).drop(1).distinctBy { it.firstOrNull() }.forEach { row ->
                val lat = row.getOrNull(2)?.toDoubleOrNull() ?: return@forEach
                val lon = row.getOrNull(3)?.toDoubleOrNull() ?: return@forEach
                view.layerManager.layers.add(object : Marker(LatLong(lat, lon), AndroidGraphicFactory.convertToBitmap(blue), 0, 0) {
                    override fun onTap(tapLatLong: LatLong, layerXY: Point, tapXY: Point): Boolean {
                        if (!contains(layerXY, tapXY)) return false
                        AlertDialog.Builder(this@OfflineMapActivity).setTitle("Video")
                            .setMessage("${row[1]}\n$lat, $lon").setPositiveButton(tr("OK"), null).show()
                        return true
                    }
                })
            }
            val last = shots.lastOrNull()
            view.setCenter(if (last == null) LatLong(30.4, 69.3) else LatLong(last.lat!!, last.lon!!))
            view.setZoomLevel((if (last == null) 6 else 14).toByte())
            map = view
            root.addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
        } catch (e: Exception) {
            text(tr("The map file could not be read. Delete it and download again."))
        }
    }

    override fun onDestroy() {
        poll?.let { root.removeCallbacks(it) }
        map?.destroyAll()
        AndroidGraphicFactory.clearResourceMemoryCache()
        super.onDestroy()
    }
}
