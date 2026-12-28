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

class MainActivity : ComponentActivity(), LocationListener {
    private companion object { var unlocked = false; var leftAt = 0L }

    private lateinit var camera: LifecycleCameraController
    private lateinit var videoButton: ImageButton
    private var torchButton: ImageButton? = null
    private val orange = 0xFFFF8A00.toInt()
    private var recording: Recording? = null
    private var effect: OverlayEffect? = null
    @Volatile private var fix: Location? = null
    private val drawThread = HandlerThread("stamp").apply { start() }
    private val worker = Executors.newSingleThreadExecutor()
    private var torch = false
    private var live = false // true only after CameraX reports that recording started
    @Volatile private var capturing = false
    private val shutter by lazy { android.media.MediaActionSound() }
    private var trackId: String? = null
    private var exportSource: File? = null
    private var tag: String? = null
    @Volatile private var cleanVideo = false
    private val visits by lazy { File(filesDir, "visits.csv") }
    private var exportVisits = false
    private val prefs by lazy { getSharedPreferences("visit", MODE_PRIVATE) }
    private val records by lazy { File(filesDir, "records.csv") }
    private val fields = listOf("Officer name" to "", "Designation" to "",
        "Markaz" to "", "Tehsil" to "", "District" to "", "School name" to "",
        "EMIS code" to "", "Visit type" to "")
    private val export = registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) try {
            contentResolver.openOutputStream(uri)!!.use { it.write((exportSource ?: if (exportVisits) visits else records).readBytes()) }
            toast("File saved")
            openFile(uri)
        } catch (e: Exception) { toast("Export failed: ${e.message}") }
    }

    private val ask = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { start() }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (state == null) prefs.edit().remove("project").remove("notes")
            .remove("notes_on_picture").remove("notes_on_stamp").apply()
        camera = LifecycleCameraController(this)
        val preview = PreviewView(this)
        preview.scaleType = PreviewView.ScaleType.FIT_CENTER
        preview.controller = camera
        preview.setOnTouchListener { v, e -> touchText(v, e) }
        val dp = resources.displayMetrics.density
        fun icon(image: Int, label: String, size: Int, action: (ImageButton) -> Unit): Pair<LinearLayout, ImageButton> {
            val button = ImageButton(this).apply {
                setImageResource(image)
                setBackgroundColor(Color.TRANSPARENT)
                scaleType = ImageView.ScaleType.FIT_CENTER
                val pad = if (size >= 68) 0 else (6 * dp).toInt()
                setPadding(pad, pad, pad, pad)
                contentDescription = label
                setOnClickListener { action(this) }
            }
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                addView(button, LinearLayout.LayoutParams((size * dp).toInt(), (size * dp).toInt()))
                addView(TextView(this@MainActivity).apply { text = label; setTextColor(Color.WHITE); textSize = 12f; gravity = Gravity.CENTER })
            }
            return cell to button
        }
        fun bar(vararg cells: Pair<LinearLayout, ImageButton>) = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(0xFF121212.toInt())
            setPadding(0, (8 * dp).toInt(), 0, (8 * dp).toInt())
            cells.forEach { addView(it.first, LinearLayout.LayoutParams(0, -2, 1f)) }
        }
        fun label(c: Pair<LinearLayout, ImageButton>, text: String) { (c.first.getChildAt(1) as TextView).text = text }
        val grid = object : android.view.View(this) {
            val line = Paint().apply { color = 0x88FFFFFF.toInt(); strokeWidth = 2f }
            override fun onDraw(c: Canvas) {
                for (i in 1..2) {
                    c.drawLine(width * i / 3f, 0f, width * i / 3f, height.toFloat(), line)
                    c.drawLine(0f, height * i / 3f, width.toFloat(), height * i / 3f, line)
                }
            }
        }.apply { visibility = android.view.View.GONE }
        val modes = listOf(ImageCapture.FLASH_MODE_OFF to "Off", ImageCapture.FLASH_MODE_AUTO to "Auto",
            ImageCapture.FLASH_MODE_ON to "On")
        var flashAt = 0
        lateinit var flashCell: Pair<LinearLayout, ImageButton>
        flashCell = icon(R.drawable.ic_torch, t("Flash", "فلیش") + " Off", 46) {
            if (camera.cameraInfo?.hasFlashUnit() != true) {
                toast(t("This camera has no flash", "اس کیمرے میں فلیش نہیں"))
                return@icon
            }
            flashAt = (flashAt + 1) % 3
            camera.imageCaptureFlashMode = modes[flashAt].first
            label(flashCell, t("Flash", "فلیش") + " " + modes[flashAt].second)
        }
        lateinit var timerCell: Pair<LinearLayout, ImageButton>
        timerCell = icon(R.drawable.ic_timer, t("Timer", "ٹائمر") + " Off", 46) { anchor ->
            val choices = listOf(0, 3, 5, 8, 10)
            PopupMenu(this, anchor).apply {
                choices.forEachIndexed { i, c -> menu.add(0, i, i, if (c == 0) "Off" else "$c seconds") }
                setOnMenuItemClickListener {
                    seconds = choices[it.itemId]
                    label(timerCell, t("Timer", "ٹائمر") + if (seconds == 0) " Off" else " ${seconds}s")
                    if (seconds == 0) anchor.let { b -> (b as ImageButton).clearColorFilter() }
                    else (anchor as ImageButton).setColorFilter(orange)
                    true
                }
            }.show()
        }
        val detailsCell = icon(R.drawable.ic_visit, t("Additional notes", "اضافی نوٹس"), 46) { additionalNotes() }
        detailsButton = detailsCell.second
        val switchCell = icon(R.drawable.ic_flip, t("Switch", "کیمرہ بدلیں"), 46) { flip() }
        val tools = listOf(switchCell, flashCell,
            icon(R.drawable.ic_bulb, t("Torch", "ٹارچ"), 46) {
                if (camera.cameraInfo?.hasFlashUnit() != true) {
                    toast(t("This camera has no flash", "اس کیمرے میں فلیش نہیں"))
                    return@icon
                }
                torch = !torch; camera.enableTorch(torch)
                if (torch) it.setColorFilter(orange) else it.clearColorFilter()
                torchButton = it
            },
            timerCell,
            icon(R.drawable.ic_grid, t("Grid", "گرڈ"), 46) {
                val show = grid.visibility != android.view.View.VISIBLE
                grid.visibility = if (show) android.view.View.VISIBLE else android.view.View.GONE
                if (show) it.setColorFilter(orange) else it.clearColorFilter()
            },
            detailsCell,
            icon(R.drawable.ic_map, t("Route", "راستہ"), 46) { open(android.content.Intent(this, RouteActivity::class.java)) },
            icon(R.drawable.ic_export, t("More", "مزید"), 46) { anchor ->
                PopupMenu(this, anchor).apply {
                    listOf("Export CSV", "PDF report", "KMZ (Google Earth)", "Draw on a photo", "Visits", "Offline map", "Video GPS tracks")
                        .forEachIndexed { i, n -> menu.add(0, i, i, n) }
                    setOnMenuItemClickListener {
                        when (it.itemId) {
                            0 -> exportCsv(false)
                            6 -> {
                                val tracks = File(filesDir, "video_tracks.csv")
                                if (!tracks.exists()) toast("No video tracks yet")
                                else { exportSource = tracks; export.launch("gps_video_tracks.csv") }
                            }
                            4 -> visitMenu()
                            5 -> open(android.content.Intent(this@MainActivity, OfflineMapActivity::class.java))
                            3 -> open(android.content.Intent(this@MainActivity, AnnotateActivity::class.java))
                            else -> open(android.content.Intent(this@MainActivity, ReportActivity::class.java)
                                .putExtra("kind", if (it.itemId == 1) "pdf" else "kmz"))
                        }
                        true
                    }
                }.show()
            })
        pauseButton = Button(this).apply {
            text = t("Pause", "وقفہ"); visibility = android.view.View.GONE
            setOnClickListener {
                val r = recording ?: return@setOnClickListener
                paused = !paused
                if (paused) r.pause() else r.resume()
                text = if (paused) t("Resume", "جاری") else t("Pause", "وقفہ")
            }
        }
        preview.controller?.isPinchToZoomEnabled = true
        val zoom = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setPadding((4 * dp).toInt(), (4 * dp).toInt(), (4 * dp).toInt(), (4 * dp).toInt())
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(0x66000000); cornerRadius = 30 * dp
            }
        }
        camera.zoomState.observe(this) { state ->
            val levels = listOf(state.minZoomRatio, 1f, 2f, 5f)
                .filter { it >= state.minZoomRatio && it <= state.maxZoomRatio }.distinct().sorted()
            val now = state.zoomRatio
            val active = levels.lastOrNull { it <= now + 0.01f }
            fun name(r: Float) = String.format(Locale.US, "%.1f", r).removeSuffix(".0") + "x"
            if (zoom.childCount != levels.size) {
                zoom.removeAllViews()
                repeat(levels.size) {
                    zoom.addView(TextView(this).apply { gravity = Gravity.CENTER; textSize = 13f },
                        LinearLayout.LayoutParams((40 * dp).toInt(), (40 * dp).toInt()).apply {
                            setMargins((3 * dp).toInt(), 0, (3 * dp).toInt(), 0)
                        })
                }
            }
            levels.forEachIndexed { index, level ->
                val chip = zoom.getChildAt(index) as TextView
                val on = level == active
                chip.text = name(if (on) now else level)
                chip.setTextColor(if (on) Color.BLACK else Color.WHITE)
                chip.background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(if (on) orange else 0x88000000.toInt())
                }
                chip.setOnClickListener { camera.setZoomRatio(level) }
            }
        }
        val panel = ScrollView(this).apply {
            visibility = android.view.View.GONE
            setBackgroundColor(0xB0000000.toInt())
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                tools.forEach { addView(it.first, LinearLayout.LayoutParams((86 * dp).toInt(), -2).apply { topMargin = (6 * dp).toInt() }) }
            })
        }
        val view = FrameLayout(this).apply {
            addView(preview)
            addView(grid)
            addView(zoom, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                bottomMargin = (12 * dp).toInt()
            })
            addView(pauseButton, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END))
            addView(panel, FrameLayout.LayoutParams(-2, -1, Gravity.START))
        }
        status = TextView(this).apply {
            gravity = Gravity.CENTER; textSize = 13f; setBackgroundColor(0xFF121212.toInt())
        }
        val video = icon(R.drawable.btn_record, t("Video", "ویڈیو"), 68) { toggleVideo() }
        videoButton = video.second
        val gallery = icon(R.drawable.ic_gallery, t("Gallery", "گیلری"), 56) { openGallery() }
        galleryButton = gallery.second
        val capture = bar(gallery, video,
            icon(R.drawable.btn_shutter, t("Photo", "تصویر"), 88) { shoot() },
            icon(R.drawable.ic_map, t("Open Google Maps", "گوگل میپس کھولیں"), 56) { openMap() })
        gpsDot = TextView(this).apply {
            text = "● GPS"; textSize = 13f; gravity = Gravity.CENTER; minHeight = (44 * dp).toInt()
            setOnClickListener {
                android.app.AlertDialog.Builder(this@MainActivity).setTitle("GPS").setMessage(liveText())
                    .setPositiveButton("OK", null).show()
            }
        }
        val options = icon(R.drawable.ic_settings, t("Options", "اختیارات"), 40) {
            val show = panel.visibility != android.view.View.VISIBLE
            panel.visibility = if (show) android.view.View.VISIBLE else android.view.View.GONE
            if (show) it.setColorFilter(orange) else it.clearColorFilter()
        }
        val setup = icon(R.drawable.ic_gear, t("Settings", "ترتیبات"), 40) { settings() }
        val top = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(0xFF121212.toInt())
            setPadding(0, (6 * dp).toInt(), 0, (6 * dp).toInt())
            addView(options.first, LinearLayout.LayoutParams((72 * dp).toInt(), -2))
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(gpsDot, -1, -2)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            val help = icon(R.drawable.ic_feedback, t("Feedback", "رائے"), 40) { feedback() }
            addView(help.first, LinearLayout.LayoutParams((66 * dp).toInt(), -2))
            addView(setup.first, LinearLayout.LayoutParams((66 * dp).toInt(), -2))
        }
        window.decorView.layoutDirection =
            if (urdu) android.view.View.LAYOUT_DIRECTION_RTL else android.view.View.LAYOUT_DIRECTION_LTR
        logo = loadLogo()
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(Color.BLACK)
            addView(top)
            addView(status)
            previewArea = view
            addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(capture)
        })
        bigCount = TextView(this).apply {
            gravity = Gravity.CENTER; textSize = 200f; setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            setBackgroundColor(0x55000000); setShadowLayer(24f, 0f, 0f, Color.BLACK)
            visibility = android.view.View.GONE
        }
        addContentView(bigCount, FrameLayout.LayoutParams(-1, -1))
        val wanted = mutableListOf(CAMERA, RECORD_AUDIO, ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT <= 28) wanted += WRITE_EXTERNAL_STORAGE
        ask.launch(wanted.toTypedArray())
        checkUpdate()
        if (!prefs.getBoolean("setup_done", false) && org().isEmpty() && detail(0).isEmpty()) firstStart()
    }

    private lateinit var status: TextView
    private lateinit var bigCount: TextView
    private lateinit var detailsButton: ImageButton
    private lateinit var gpsDot: TextView

    private fun liveText(): String {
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


    @Volatile private var heading: Float? = null
    private val compass = object : android.hardware.SensorEventListener {
        override fun onSensorChanged(e: android.hardware.SensorEvent) {
            val raw = FloatArray(9); val upright = FloatArray(9); val angles = FloatArray(3)
            android.hardware.SensorManager.getRotationMatrixFromVector(raw, e.values.copyOf(minOf(e.values.size, 4)))
            android.hardware.SensorManager.remapCoordinateSystem(raw, android.hardware.SensorManager.AXIS_X,
                android.hardware.SensorManager.AXIS_Z, upright)
            android.hardware.SensorManager.getOrientation(upright, angles)
            var degrees = Math.toDegrees(angles[0].toDouble()).toFloat()
            fix?.let {
                degrees += android.hardware.GeomagneticField(it.latitude.toFloat(), it.longitude.toFloat(),
                    it.altitude.toFloat(), System.currentTimeMillis()).declination
            }
            if (effect != null && camera.cameraSelector == CameraSelector.DEFAULT_FRONT_CAMERA) degrees += 180
            heading = (degrees + 720) % 360
        }
        override fun onAccuracyChanged(sensor: android.hardware.Sensor?, accuracy: Int) {}
    }

    private fun coordinates(l: Location): String {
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

    private fun utm(lat: Double, lon: Double): String {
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

    // Chosen details added to the end of the file name
    private fun suffix(): String = listOf("name_project" to prefs.getString("project", ""),
        "name_ref" to detail(6), "name_notes" to prefs.getString("notes", ""))
        .filter { prefs.getBoolean(it.first, false) }
        .map { it.second.orEmpty().replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-').take(30) }
        .filter { it.isNotEmpty() }.joinToString("") { "-$it" }

    @Volatile private var logo: Bitmap? = null
    private lateinit var pauseButton: Button
    private var paused = false
    private var seconds = 0
    private var elapsed = 0L
    private var countdown: Runnable? = null
    @Volatile private var address: Pair<Location, String>? = null
    private var lookedUp = 0L
    private var looking = false

    private fun poor(l: Location?) = l == null || !l.hasAccuracy() || l.accuracy > 30 ||
        SystemClock.elapsedRealtimeNanos() - l.elapsedRealtimeNanos > 15_000_000_000L

    private fun shoot() {
        if (countdown != null || capturing) return
        if (!poor(fix)) return count(seconds)
        android.app.AlertDialog.Builder(this)
            .setTitle(t("Poor or no GPS", "جی پی ایس کمزور ہے"))
            .setMessage(t("Wait for a better location, or take the photo now?", "بہتر مقام کا انتظار کریں یا ابھی تصویر لیں؟"))
            .setPositiveButton(t("Take anyway", "ابھی لیں")) { _, _ -> count(seconds) }
            .setNegativeButton(t("Wait", "انتظار")) { _, _ -> tag = null }.show()
    }

    private fun count(left: Int) {
        if (left == 0) { countdown = null; bigCount.visibility = android.view.View.GONE; takePhoto(); return }
        val next = Runnable { count(left - 1) }
        countdown = next
        bigCount.text = "$left"
        bigCount.visibility = android.view.View.VISIBLE
        status.postDelayed(next, 1000)
    }

    private fun lookup(l: Location) {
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

    private val urdu get() = prefs.getBoolean("urdu", false)
    private fun t(en: String, ur: String) = if (urdu) ur else en

    private val ticker = object : Runnable {
        override fun run() {
            val l = fix
            val age = if (l == null) 0L else (SystemClock.elapsedRealtimeNanos() - l.elapsedRealtimeNanos) / 1_000_000_000
            val lm = getSystemService(LOCATION_SERVICE) as LocationManager
            val off = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                .none { it in lm.allProviders && lm.isProviderEnabled(it) }
            gpsDot.text = if (off) t("● Location off", "● مقام بند ہے") else "● GPS"
            val (_, color) = when {
                off -> "" to Color.RED
                !granted(ACCESS_FINE_LOCATION) && !granted(ACCESS_COARSE_LOCATION) ->
                    t("Location Unavailable", "مقام دستیاب نہیں") to Color.RED
                l == null || age > 15 -> t("Getting Location", "مقام تلاش ہو رہا ہے") to Color.YELLOW
                !l.hasAccuracy() || l.accuracy > 30 -> t("Poor Accuracy", "کم درستگی") to orange
                else -> t("GPS Ready", "جی پی ایس تیار") to Color.GREEN
            }
            gpsDot.setTextColor(color)
            status.visibility = if (!live) android.view.View.GONE else android.view.View.VISIBLE
            status.setTextColor(Color.RED)
            status.text = String.format(Locale.US, "%s %02d:%02d", if (paused) "❚❚" else "● REC", elapsed / 60, elapsed % 60)
            status.postDelayed(this, 1000)
        }
    }

    private val pickLogo = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) try {
            contentResolver.openInputStream(uri)!!.use { input ->
                File(filesDir, "logo").outputStream().use { input.copyTo(it) }
            }
            logo = loadLogo()
            toast(if (logo == null) "That file is not a picture" else "Logo saved")
        } catch (e: Exception) { toast("Logo failed: ${e.message}") }
    }

    private fun loadLogo(): Bitmap? {
        val path = File(filesDir, "logo").path
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, o)
        if (o.outWidth <= 0) return null
        o.inSampleSize = maxOf(1, maxOf(o.outWidth, o.outHeight) / 512)
        o.inJustDecodeBounds = false
        return BitmapFactory.decodeFile(path, o)
    }

    private fun open(intent: android.content.Intent) {
        try { startActivity(intent) } catch (e: Exception) { toast("No app can open this") }
    }

    private lateinit var galleryButton: ImageButton

    // Round thumbnail of the latest photo or video on the Gallery button
    private fun showLast() {
        val saved = prefs.getString("last", null) ?: return
        kotlin.concurrent.thread {
            val picture = try {
                val uri = android.net.Uri.parse(saved)
                val source = if (prefs.getBoolean("last_video", false)) {
                    val reader = android.media.MediaMetadataRetriever()
                    try { reader.setDataSource(this, uri); reader.frameAtTime } finally { reader.release() }
                } else contentResolver.openInputStream(uri)!!.use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 8 })
                }
                source?.let {
                    val side = minOf(it.width, it.height)
                    val round = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                    paint.shader = BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                        setLocalMatrix(Matrix().apply { setTranslate((side - it.width) / 2f, (side - it.height) / 2f) })
                    }
                    val canvas = Canvas(round)
                    canvas.drawCircle(side / 2f, side / 2f, side / 2f, paint)
                    paint.shader = null; paint.style = Paint.Style.STROKE
                    paint.color = Color.WHITE; paint.strokeWidth = side / 20f
                    canvas.drawCircle(side / 2f, side / 2f, side / 2f - side / 40f, paint)
                    round
                }
            } catch (e: Throwable) { null } // deleted file: keep the plain icon
            runOnUiThread {
                if (picture != null) galleryButton.setImageBitmap(picture)
                else galleryButton.setImageResource(R.drawable.ic_gallery)
            }
        }
    }

    // Opens the gallery app the person picked; Google Photos is never chosen for them
    private fun openGallery() {
        val saved = prefs.getString("gallery_app", null)
        val intent = saved?.let { packageManager.getLaunchIntentForPackage(it) }
        if (intent == null) chooseGallery() else open(intent)
    }

    private fun chooseGallery() {
        val view = android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(
            android.net.Uri.parse("content://media/external/images/media/1"), "image/*")
        val gallery = android.content.Intent(android.content.Intent.ACTION_MAIN)
            .addCategory(android.content.Intent.CATEGORY_APP_GALLERY)
        val known = listOf("com.vivo.gallery", "com.sec.android.gallery3d", "com.miui.gallery",
            "com.coloros.gallery3d", "com.android.gallery3d", "com.huawei.photos", "com.transsion.gallery", "com.gallery20")
        val found = (known + (packageManager.queryIntentActivities(gallery, 0) +
            packageManager.queryIntentActivities(view, 0)).map { it.activityInfo.packageName })
            .distinct()
            .filter { it != packageName && it != "com.google.android.apps.photos" &&
                packageManager.getLaunchIntentForPackage(it) != null }
        if (found.isEmpty()) return open(android.content.Intent(this, GalleryActivity::class.java))
        val names = found.map {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(it, 0)).toString()
        } + "GPS Camera gallery"
        android.app.AlertDialog.Builder(this).setTitle(t("Open photos with", "تصاویر کس ایپ میں کھولیں"))
            .setItems(names.toTypedArray()) { _, i ->
                if (i == found.size) open(android.content.Intent(this, GalleryActivity::class.java))
                else {
                    prefs.edit().putString("gallery_app", found[i]).apply()
                    openGallery()
                }
            }.show()
    }

    private fun openMap() {
        val l = fix
        val place = if (l == null) "geo:0,0" else "geo:${l.latitude},${l.longitude}?q=${l.latitude},${l.longitude}"
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(place))
        try { startActivity(android.content.Intent(intent).setPackage("com.google.android.apps.maps")) }
        catch (e: android.content.ActivityNotFoundException) { open(intent) }
    }

    // One line per GPS fix while a video is recording
    private fun track(l: Location) {
        val id = trackId ?: return
        val file = File(filesDir, "video_tracks.csv")
        if (!file.exists()) file.writeText("video_id,time,latitude,longitude,accuracy_m\n")
        file.appendText(csvRow(listOf(id, Date(), l.latitude, l.longitude, l.accuracy)))
    }

    private fun warnLowStorage() {
        val free = Environment.getExternalStorageDirectory().usableSpace / 1_000_000
        if (free < 300) toast(t("Low storage: $free MB left", "جگہ کم ہے: $free MB"))
    }

    // Opens the feedback form on GitHub with the version and phone already filled in
    private fun feedback() {
        @Suppress("DEPRECATION") val version = packageManager.getPackageInfo(packageName, 0).versionCode
        open(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(
            "https://github.com/mwaqas3341-aeo/Gps-Camera-app/issues/new?template=feedback.yml&version=$version&phone=" +
                android.net.Uri.encode("${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}"))))
    }

    // Reads the newest version from the release page's redirect, which has no hourly API limit
    private fun checkUpdate(asked: Boolean = false) {
        val repo = "https://github.com/mwaqas3341-aeo/Gps-Camera-app/releases/latest"
        @Suppress("DEPRECATION") val installed = packageManager.getPackageInfo(packageName, 0).versionCode
        kotlin.concurrent.thread {
            val latest = try {
                val c = java.net.URL(repo).openConnection() as java.net.HttpURLConnection
                c.instanceFollowRedirects = false; c.connectTimeout = 8000; c.readTimeout = 8000
                val target = c.getHeaderField("Location")
                c.disconnect()
                target?.substringAfterLast("/tag/v", "")?.toIntOrNull()
            } catch (e: Exception) { null }
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                if (latest == null) { if (asked) toast("Could not check. Check your internet.") }
                else if (latest <= installed) { if (asked) toast("You have the newest version ($installed)") }
                else android.app.AlertDialog.Builder(this)
                    .setTitle("Update available")
                    .setMessage("Version $latest is ready. You have version $installed.")
                    .setPositiveButton("Update") { _, _ ->
                        try {
                            startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse("$repo/download/GeoProofPro.apk")))
                        } catch (e: Exception) { toast("No browser found") }
                    }.setNegativeButton("Later", null).show()
            }
        }
    }

    private fun openFile(uri: android.net.Uri) {
        for (type in listOf("text/csv", "text/comma-separated-values", "text/plain")) {
            try {
                startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW)
                    .setDataAndType(uri, type)
                    .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION))
                return
            } catch (e: android.content.ActivityNotFoundException) { }
        }
        toast("File saved, but no app can open CSV")
    }

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private fun start() {
        if (!granted(CAMERA)) return toast("Camera permission is needed")
        camera.setEnabledUseCases(CameraController.IMAGE_CAPTURE or CameraController.VIDEO_CAPTURE)
        camera.imageCaptureMode = if (prefs.getInt("speed", 0) == 1) ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
            else ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
        val shape = androidx.camera.core.resolutionselector.ResolutionSelector.Builder().setAspectRatioStrategy(
            if (prefs.getInt("ratio", 0) == 1) androidx.camera.core.resolutionselector.AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY
            else androidx.camera.core.resolutionselector.AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).build()
        camera.previewResolutionSelector = shape
        camera.imageCaptureResolutionSelector = shape
        val quality = listOf(Quality.SD, Quality.HD, Quality.FHD)[prefs.getInt("quality", 1)]
        camera.videoCaptureQualitySelector = QualitySelector.from(
            quality, FallbackStrategy.lowerQualityOrHigherThan(quality))
        camera.initializationFuture.addListener({
            try {
                camera.cameraSelector = when {
                    camera.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
                    else -> CameraSelector.DEFAULT_FRONT_CAMERA
                }
                val overlay = OverlayEffect(
                    CameraEffect.PREVIEW or CameraEffect.VIDEO_CAPTURE,
                    0, Handler(drawThread.looper)) { toast("Stamp error: ${it.message}") }
                overlay.setOnDrawListener { frame ->
                    val c = frame.overlayCanvas
                    c.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                    val crop = frame.cropRect
                    val turn = frame.rotationDegrees
                    val w = if (turn % 180 == 0) crop.width() else crop.height()
                    val h = if (turn % 180 == 0) crop.height() else crop.width()
                    c.save()
                    c.translate(crop.exactCenterX(), crop.exactCenterY())
                    c.rotate(-turn.toFloat())
                    if (frame.isMirroring) c.scale(-1f, 1f)
                    c.translate(-w / 2f, -h / 2f)
                    if (!cleanVideo) stamp(c, w.toFloat(), h.toFloat())
                    c.restore()
                    true
                }
                effect = overlay
                camera.setEffects(setOf(overlay))
                camera.bindToLifecycle(this)
            } catch (e: Exception) { toast("Camera not available: ${e.message}") }
        }, ContextCompat.getMainExecutor(this))
    }

    private val items = listOf("Name and designation", "School and EMIS", "Markaz, Tehsil, District",
        "Visit type", "Coordinates", "Accuracy", "Altitude", "Date and time", "Dark background", "Address", "Compass direction")

    private fun on(item: String): Boolean {
        val i = items.indexOf(item)
        return when (prefs.getInt("template", 1)) {
            0 -> i == 4 || i == 7 || i == 8
            1 -> i != 6
            2 -> true
            else -> prefs.getBoolean("show_$item", true)
        }
    }

    private fun org() = prefs.getString("org", "").orEmpty()

    private val fieldLabels = listOf("Your name", "Role or job title", "Area", "City or town", "District",
        "Site or project name", "Reference number", "Category")
    private val itemLabels = listOf("Name and role", "Site and reference", "Area, city, district",
        "Category", "Coordinates", "Accuracy", "Altitude", "Date and time", "Dark background", "Address", "Compass direction")

    private fun detail(i: Int) = prefs.getString(fields[i].first, fields[i].second).orEmpty().trim()

    private val groupNames = linkedMapOf("org" to "Organisation", "name" to "Name and role", "site" to "Site and reference",
        "area" to "Area, city, district", "category" to "Category", "notes" to "Project and notes", "address" to "Address",
        "coords" to "Coordinates", "direction" to "Compass direction", "accuracy" to "Accuracy and altitude", "date" to "Date and time")

    private fun order(): List<String> {
        val saved = prefs.getString("order", "").orEmpty().split(",").filter { it in groupNames }
        return saved + groupNames.keys.filter { it !in saved }
    }

    private fun editOrder() {
        val keys = order().toMutableList()
        android.app.AlertDialog.Builder(this).setTitle("Tap a line to move it up")
            .setItems(keys.map { groupNames.getValue(it) }.toTypedArray()) { _, i ->
                if (i > 0) java.util.Collections.swap(keys, i, i - 1)
                prefs.edit().putString("order", keys.joinToString(",")).apply()
                editOrder()
            }.setPositiveButton("Done", null)
            .setNeutralButton("Reset") { _, _ -> prefs.edit().remove("order").apply() }.show()
    }

    private var lockShown = false

    private fun lockIfNeeded() {
        val pin = prefs.getString("pin", null) ?: return
        val away = leftAt > 0 && SystemClock.elapsedRealtime() - leftAt > 60_000
        if (lockShown || (unlocked && !away)) return
        unlocked = false; lockShown = true
        val lock = android.app.Dialog(this, R.style.App)
        val input = EditText(this).apply {
            hint = t("Enter PIN", "پن درج کریں"); gravity = Gravity.CENTER
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        lock.setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(80, 80, 80, 80)
            setBackgroundColor(0xFF121212.toInt())
            addView(input, -1, -2)
            addView(Button(this@MainActivity).apply {
                text = t("Unlock", "کھولیں")
                setOnClickListener {
                    if (hash(input.text.toString().toByteArray()) == pin) {
                        unlocked = true; leftAt = 0; lockShown = false; lock.dismiss()
                    } else { input.setText(""); toast(t("Wrong PIN", "غلط پن")) }
                }
            })
        })
        lock.setCancelable(false)
        lock.show()
    }

    override fun onStop() {
        if (!isChangingConfigurations) leftAt = SystemClock.elapsedRealtime()
        super.onStop()
    }

    private fun guide() {
        val text = t("""1. Allow camera, microphone and location.
2. Wait until the GPS dot turns green.
3. Tap the shutter for a photo, or the red button for video.
4. Add project name: tap the bar at the top.
5. Options: camera switch, flash, torch, timer, grid, details and more.
6. More: CSV, PDF and KMZ reports, drawing on photos, visits, offline map.
7. Settings: your details, stamp style, photo and video quality.
Coordinates work without internet. Address and online map need internet.""",
            """۱۔ کیمرہ، مائیکروفون اور مقام کی اجازت دیں۔
۲۔ جی پی ایس کا نشان سبز ہونے تک انتظار کریں۔
۳۔ تصویر کے لیے شٹر اور ویڈیو کے لیے سرخ بٹن دبائیں۔
۴۔ منصوبے کا نام لکھنے کے لیے اوپر والی پٹی دبائیں۔
۵۔ اختیارات: کیمرہ بدلنا، فلیش، ٹارچ، ٹائمر، گرڈ اور تفصیل۔
۶۔ مزید: رپورٹس، تصویر پر لکھنا، دورے اور آف لائن نقشہ۔
۷۔ ترتیبات: آپ کی تفصیل، مہر کا انداز اور معیار۔
مقام انٹرنیٹ کے بغیر بھی محفوظ ہوتا ہے۔ پتہ اور آن لائن نقشے کے لیے انٹرنیٹ چاہیے۔""")
        android.app.AlertDialog.Builder(this).setTitle(t("User guide", "رہنمائی")).setMessage(text)
            .setPositiveButton("OK", null).show()
    }

    private fun firstStart() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 16, 48, 0) }
        fun input(hintText: String, value: String) = EditText(this).apply {
            hint = hintText; setText(value); setSingleLine(); box.addView(this)
        }
        val name = input("Your name", detail(0))
        val company = input("Organisation or company", org())
        box.addView(Button(this).apply { text = "Add logo"; setOnClickListener { pickLogo.launch("image/*") } })
        android.app.AlertDialog.Builder(this).setTitle("Set up GPS Camera (all optional)")
            .setView(ScrollView(this).apply { addView(box) }).setCancelable(false)
            .setPositiveButton("Start") { _, _ ->
                prefs.edit().putBoolean("setup_done", true).putString(fields[0].first, name.text.toString().trim())
                    .putString("org", company.text.toString().trim()).apply()
                recreate()
            }.show()
    }


    // Free text placed on the picture at the chosen spot
    private fun drawNote(c: Canvas, w: Float, h: Float) {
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

    @Volatile private var noteBox: RectF? = null
    @Volatile private var stampBox: RectF? = null
    @Volatile private var frameShape = 0.75f
    private var held: RectF? = null
    private var holdingNote = false
    private var downX = 0f
    private var downY = 0f
    private var dragged = false

    // Tap the note or the stamp on the preview to adjust it; drag the note to move it


    private val fonts = listOf("Sans" to "sans-serif", "Condensed" to "sans-serif-condensed", "Light" to "sans-serif-light",
        "Medium" to "sans-serif-medium", "Heavy" to "sans-serif-black", "Serif" to "serif", "Mono" to "monospace",
        "Casual" to "casual", "Script" to "cursive", "Small caps" to "sans-serif-smallcaps")
    private val palette = listOf(Color.WHITE, Color.YELLOW, 0xFFFF8A00.toInt(), 0xFFE53935.toInt(), 0xFFEC407A.toInt(),
        0xFF43A047.toInt(), Color.CYAN, 0xFF1E88E5.toInt(), 0xFF8E24AA.toInt(), Color.BLACK)
    private lateinit var previewArea: FrameLayout
    private var selector: android.view.View? = null
    private var toolPanel: android.view.View? = null

    private fun font(key: String, bold: Boolean): Typeface =
        Typeface.create(fonts[prefs.getInt(key, 0).coerceIn(0, fonts.size - 1)].second, if (bold) Typeface.BOLD else Typeface.NORMAL)

    private fun stampPercent() = prefs.getInt("stamp_pct", listOf(77, 100, 131)[prefs.getInt("size", 1)])

    private fun rounded(colour: Int, radius: Float) = android.graphics.drawable.GradientDrawable().apply {
        setColor(colour); cornerRadius = radius
    }

    // A scrolling row of colour circles; the chosen one has an orange ring
    private fun colourRow(start: Int, pick: (Int) -> Unit): android.view.View {
        val dp = resources.displayMetrics.density
        val row = LinearLayout(this)
        fun paintAll(chosen: Int) = palette.forEachIndexed { i, colour ->
            row.getChildAt(i).background = rounded(colour, 40 * dp).apply {
                setStroke(((if (colour == chosen) 4 else 1) * dp).toInt(), if (colour == chosen) orange else Color.GRAY)
            }
        }
        palette.forEach { colour ->
            row.addView(android.view.View(this).apply { setOnClickListener { paintAll(colour); pick(colour) } },
                LinearLayout.LayoutParams((36 * dp).toInt(), (36 * dp).toInt()).apply { setMargins((6 * dp).toInt(), (6 * dp).toInt(), (6 * dp).toInt(), (6 * dp).toInt()) })
        }
        paintAll(start)
        return HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) }
    }

    // A scrolling row of font samples, each written in its own font
    private fun fontRow(start: Int, pick: (Int) -> Unit): android.view.View {
        val dp = resources.displayMetrics.density
        val row = LinearLayout(this)
        fun mark(chosen: Int) = fonts.indices.forEach {
            row.getChildAt(it).background = rounded(if (it == chosen) orange else 0xFF333333.toInt(), 18 * dp)
        }
        fonts.forEachIndexed { i, f ->
            row.addView(TextView(this).apply {
                text = f.first; typeface = Typeface.create(f.second, Typeface.NORMAL); textSize = 16f
                setTextColor(Color.WHITE); gravity = Gravity.CENTER
                setPadding((14 * dp).toInt(), (8 * dp).toInt(), (14 * dp).toInt(), (8 * dp).toInt())
                setOnClickListener { mark(i); pick(i) }
            }, LinearLayout.LayoutParams(-2, -2).apply { setMargins((4 * dp).toInt(), (4 * dp).toInt(), (4 * dp).toInt(), (4 * dp).toInt()) })
        }
        mark(start)
        return HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) }
    }

    @Volatile private var stampTextShare = 0.6f

    private fun wrap(paint: Paint, text: String, room: Float): List<String> {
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

    // Where the picture sits inside the preview, in pixels
    private fun onScreen(box: RectF, v: android.view.View): RectF {
        val wide = minOf(v.width.toFloat(), v.height * frameShape)
        val tall = wide / frameShape
        val left = (v.width - wide) / 2; val top = (v.height - tall) / 2
        return RectF(left + box.left * wide, top + box.top * tall, left + box.right * wide, top + box.bottom * tall)
    }

    private fun touchText(v: android.view.View, e: android.view.MotionEvent): Boolean {
        val note = noteBox?.let { onScreen(it, v) }?.contains(e.x, e.y) == true
        val stamp = stampBox?.let { onScreen(it, v) }?.contains(e.x, e.y) == true
        if (e.actionMasked == android.view.MotionEvent.ACTION_DOWN) { holdingNote = note; if (note || stamp) return true; return false }
        if (e.actionMasked == android.view.MotionEvent.ACTION_UP && (note || stamp)) edit(holdingNote)
        return note || stamp
    }

    private fun closeEditor() {
        selector?.let { previewArea.removeView(it) }; toolPanel?.let { previewArea.removeView(it) }
        selector = null; toolPanel = null
    }

    // Selection box with a resize handle, plus fonts and colours
    private fun edit(note: Boolean) {
        closeEditor()
        val dp = resources.displayMetrics.density
        fun box() = if (note) noteBox else stampBox
        val sizeKey = if (note) "note_size" else "stamp_pct"
        fun size() = if (note) prefs.getInt("note_size", 30) else stampPercent()
        val frame = object : android.view.View(this) {
            val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; color = Color.WHITE; strokeWidth = 2 * dp
                pathEffect = DashPathEffect(floatArrayOf(8 * dp, 6 * dp), 0f)
            }
            val knob = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF8A00.toInt() }
            val arrow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; strokeWidth = 2.5f * dp }
            var resizing = false
            var widening = false
            var startWidth = 0f
            var startX = 0f
            var startLeft = 0f
            val widthKey = if (note) "note_w" else "stamp_w"

            // The side handle sits on the free edge: the left one when the stamp is in a right corner
            fun leftSide() = !note && prefs.getInt("corner", if (prefs.getBoolean("top", false)) 2 else 0) % 2 == 1
            fun side(r: RectF) = PointF((if (leftSide()) r.left else r.right).coerceIn(14 * dp, width - 14 * dp), r.centerY())
            var moving = false
            var startDistance = 1f
            var startSize = 0
            var lastX = 0f
            var lastY = 0f

            fun handle(r: RectF) = PointF(r.right.coerceIn(18 * dp, width - 18 * dp), r.bottom.coerceIn(18 * dp, height - 18 * dp))

            override fun onDraw(c: Canvas) {
                postInvalidateDelayed(60)
                val r = onScreen(box() ?: return, this)
                c.drawRect(r, line)
                val sh = side(r)
                c.drawRoundRect(RectF(sh.x - 7 * dp, sh.y - 18 * dp, sh.x + 7 * dp, sh.y + 18 * dp), 7 * dp, 7 * dp, knob)
                c.drawLine(sh.x, sh.y - 9 * dp, sh.x, sh.y + 9 * dp, arrow)
                val h = handle(r)
                c.drawCircle(h.x, h.y, 16 * dp, knob)
                val a = 7 * dp
                c.drawLine(h.x - a, h.y - a, h.x + a, h.y + a, arrow)
                for (side in listOf(-1, 1)) {
                    c.drawLine(h.x + side * a, h.y + side * a, h.x + side * a - side * 7 * dp, h.y + side * a, arrow)
                    c.drawLine(h.x + side * a, h.y + side * a, h.x + side * a, h.y + side * a - side * 7 * dp, arrow)
                }
            }

            override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
                val r = onScreen(box() ?: return false, this)
                val distance = Math.hypot((e.x - r.centerX()).toDouble(), (e.y - r.centerY()).toDouble()).toFloat()
                when (e.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN -> {
                        val h = handle(r)
                        resizing = Math.hypot((e.x - h.x).toDouble(), (e.y - h.y).toDouble()) < 36 * dp
                        val sh = side(r)
                        val toSide = Math.hypot((e.x - sh.x).toDouble(), (e.y - sh.y).toDouble())
                        widening = toSide < 32 * dp && toSide < Math.hypot((e.x - h.x).toDouble(), (e.y - h.y).toDouble())
                        if (widening) resizing = false
                        moving = !resizing && !widening && r.contains(e.x, e.y)
                        if (!resizing && !widening && !moving) { closeEditor(); return true }
                        startWidth = (if (note) box()!!.width() else stampTextShare) * 100
                        startX = e.x; startLeft = box()!!.left
                        startDistance = distance.coerceAtLeast(1f); startSize = size(); lastX = e.x; lastY = e.y
                    }
                    android.view.MotionEvent.ACTION_MOVE -> if (widening) {
                        val wide = minOf(width.toFloat(), height * frameShape)
                        val delta = (e.x - startX) / wide * 100 * (if (leftSide()) -1 else 1)
                        val value = (startWidth + delta).toInt().coerceIn(if (note) 15 else 25, 95)
                        prefs.edit().putInt(widthKey, value).apply()
                        if (note) box()?.let {
                            val x = startLeft / (1 - it.width()).coerceAtLeast(0.01f) * 100
                            prefs.edit().putInt("note_x", x.toInt().coerceIn(0, 100)).apply()
                        }
                    } else if (resizing) {
                        val value = if (note) ((20 + startSize) * distance / startDistance - 20).toInt().coerceIn(0, 150)
                            else (startSize * distance / startDistance).toInt().coerceIn(50, 170)
                        prefs.edit().putInt(sizeKey, value).apply()
                    } else if (moving && note) {
                        val wide = minOf(width.toFloat(), height * frameShape); val tall = wide / frameShape
                        val free = box()!!
                        val x = (prefs.getInt("note_x", 50) + (e.x - lastX) / (wide * (1 - free.width()).coerceAtLeast(0.01f)) * 100).toInt()
                        val y = (prefs.getInt("note_y", 10) + (e.y - lastY) / (tall * (1 - free.height()).coerceAtLeast(0.01f)) * 100).toInt()
                        prefs.edit().putInt("note_x", x.coerceIn(0, 100)).putInt("note_y", y.coerceIn(0, 100)).apply()
                        lastX = e.x; lastY = e.y
                    }
                }
                return true
            }
        }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = rounded(0xE0121212.toInt(), 16 * dp)
            setPadding((6 * dp).toInt(), (6 * dp).toInt(), (6 * dp).toInt(), (6 * dp).toInt())
        }
        val fontKey = if (note) "note_font" else "stamp_font"
        val colourKey = if (note) "note_rgb" else "stamp_rgb"
        panel.addView(fontRow(prefs.getInt(fontKey, 0)) { prefs.edit().putInt(fontKey, it).apply() })
        panel.addView(colourRow(prefs.getInt(colourKey, if (note) Color.YELLOW else Color.WHITE)) { prefs.edit().putInt(colourKey, it).apply() })
        val buttons = LinearLayout(this)
        fun action(label: String, run: () -> Unit) = buttons.addView(TextView(this).apply {
            text = label; setTextColor(Color.WHITE); textSize = 14f; gravity = Gravity.CENTER; minHeight = (44 * dp).toInt()
            setOnClickListener { run() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        fun flip(key: String) = prefs.edit().putBoolean(key, !prefs.getBoolean(key, false)).apply()
        if (note) {
            action("Bold") { flip("note_bold") }
            action("Background") { flip("note_back") }
            action("Edit text") { closeEditor(); additionalNotes() }
        } else {
            action("Corner") {
                val now = prefs.getInt("corner", if (prefs.getBoolean("top", false)) 2 else 0)
                prefs.edit().putInt("corner", listOf(1, 3, 0, 2)[now]).apply()
            }
            action("Background") { val d = prefs.getInt("dim", 60); prefs.edit().putInt("dim", if (d == 0) 60 else if (d < 80) 90 else 0).apply() }
            action("Logo size") { prefs.edit().putInt("logo_size", (prefs.getInt("logo_size", 1) + 1) % 3).apply() }
        }
        action("✓ Done") { closeEditor() }
        panel.addView(buttons)
        val low = (box()?.centerY() ?: 0f) > 0.5f
        selector = frame; toolPanel = panel
        previewArea.addView(frame)
        previewArea.addView(panel, FrameLayout.LayoutParams(-1, -2, if (low) Gravity.TOP else Gravity.BOTTOM).apply {
            setMargins((8 * dp).toInt(), (8 * dp).toInt(), (8 * dp).toInt(), (8 * dp).toInt())
        })
    }

    private fun adjustNote() { previewArea.post { edit(true) } }

    private fun additionalNotes() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 16, 48, 0) }
        fun input(key: String, hintText: String) = EditText(this).apply {
            hint = hintText; setText(prefs.getString(key, "")); box.addView(this)
        }
        val project = input("project", "Project details")
        val notes = input("notes", "Notes")
        fun store(a: String, b: String) = prefs.edit().putString("project", a).putString("notes", b).apply()
        android.app.AlertDialog.Builder(this).setTitle("Additional notes").setView(box)
            .setPositiveButton("Save") { _, _ ->
                val a = project.text.toString().trim(); val b = notes.text.toString().trim()
                store(a, b)
                if (a.isNotEmpty() || b.isNotEmpty()) android.app.AlertDialog.Builder(this)
                    .setTitle("Where should it appear?")
                    .setItems(arrayOf("In the stamp", "As text on the picture")) { _, i ->
                        prefs.edit().putBoolean("notes_on_stamp", i == 0).putBoolean("notes_on_picture", i == 1).apply()
                        if (i == 1) adjustNote()
                    }.show()
            }
            .setNeutralButton("Clear") { _, _ -> store("", "") }
            .setNegativeButton("Cancel", null).show()
    }

    // Changes show on the live preview while the sliders move

    private fun stamp(c: Canvas, w: Float, h: Float, l: Location? = fix, at: Date = Date()) {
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
        if (l == null) lines += "NO GPS FIX" else {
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
        if (lines.isEmpty()) return
        var size = minOf(w, h) / 34f * stampPercent() / 100f
        val mark = logo
        val box = if (mark == null) 0f else minOf(w, h) * listOf(0.10f, 0.16f, 0.24f)[prefs.getInt("logo_size", 1)]
        var rows: List<String>
        while (true) {
            paint.textSize = size
            val room = minOf(w - 4 * size - box, w * prefs.getInt("stamp_w", 80) / 100f).coerceAtLeast(size * 4)
            rows = lines.flatMap { wrap(paint, it, room) }
            if (rows.size * size * 1.4f <= h * 0.85f || size < 8f) break
            size *= 0.9f
        }
        lines.clear(); lines.addAll(rows)
        val widest = lines.maxOf { paint.measureText(it) }
        stampTextShare = widest / w
        val pad = size * 0.6f
        val height = maxOf(size * (lines.size * 1.4f) + pad * 1.4f, box + pad * 2)
        val boxWidth = widest + pad * 2 + if (mark == null) 0f else box + pad
        val corner = prefs.getInt("corner", if (prefs.getBoolean("top", false)) 2 else 0)
        val x = if (corner % 2 == 0) pad else w - pad - boxWidth
        val y = if (corner < 2) h - pad - height else pad
        stampBox = RectF(x / w, y / h, (x + boxWidth) / w, (y + height) / h)
        frameShape = w / h
        val dim = prefs.getInt("dim", 60)
        if (on(items[8]) && dim > 0) {
            paint.color = Color.argb(dim * 255 / 100, 0, 0, 0)
            c.drawRoundRect(RectF(x, y, x + boxWidth, y + height), pad, pad, paint)
        } else paint.setShadowLayer(size / 8, 0f, 0f, Color.BLACK)
        paint.color = prefs.getInt("stamp_rgb", Color.WHITE)
        var textX = x + pad
        if (mark != null) {
            val scale = box / maxOf(mark.width, mark.height)
            val up = y + (height - mark.height * scale) / 2
            c.drawBitmap(mark, null, RectF(textX, up, textX + mark.width * scale, up + mark.height * scale), paint)
            textX += box + pad
        }
        lines.forEachIndexed { i, t -> c.drawText(t, textX, y + pad * 0.4f + size * (i * 1.4f + 1.2f), paint) }
    }

    private fun settings() {
        val dp = resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(12), px(4), px(12), px(24)) }
        fun section(title: String): LinearLayout {
            page.addView(TextView(this).apply {
                text = title; setTextColor(orange); textSize = 13f
                setTypeface(typeface, Typeface.BOLD); setPadding(px(8), px(16), px(8), px(6))
            })
            return LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(px(14), px(6), px(14), px(6))
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(0xFF1E1E1E.toInt()); cornerRadius = 12 * dp
                }
                page.addView(this)
            }
        }
        fun LinearLayout.caption(label: String) = addView(TextView(this@MainActivity).apply {
            text = label; setTextColor(Color.LTGRAY); textSize = 12f; setPadding(px(4), px(8), 0, 0)
        })
        fun LinearLayout.toggle(label: String, value: Boolean) = Switch(this@MainActivity).apply {
            text = label; isChecked = value; textSize = 15f; setTextColor(Color.WHITE)
            minHeight = px(48); this@toggle.addView(this, -1, -2)
        }
        fun LinearLayout.choice(label: String, options: List<String>, selected: Int): Spinner {
            caption(label)
            return Spinner(this@MainActivity).apply {
                adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, options)
                setSelection(selected); minimumHeight = px(48); this@choice.addView(this, -1, -2)
            }
        }
        fun LinearLayout.input(label: String, value: String): EditText {
            caption(label)
            return EditText(this@MainActivity).apply {
                setText(value); setSingleLine(); textSize = 15f; this@input.addView(this, -1, -2)
            }
        }

        val person = section(t("YOUR DETAILS (OPTIONAL)", "آپ کی تفصیل (اختیاری)"))
        val personHints = listOf("Your name", "Designation", "Area (e.g. Markaz)", "City or town", "District",
            "Site or project (e.g. school)", "Reference number (e.g. EMIS)", "Category")
        val personInputs = fields.indices.map { person.input(personHints[it], detail(it)) }
        val deptInput = person.input("Department", prefs.getString("dept", "").orEmpty())
        val orgInput = person.input("Organisation or company", org())

        val job = section(t("FORMAT AND FILE NAME", "فارمیٹ اور فائل کا نام"))

        val formatBox = job.choice(t("Coordinate format", "کوآرڈینیٹ کی شکل"),
            listOf("31.183992, 71.215608", "31.183992°N 71.215608°E", "Degrees, minutes, seconds", "UTM"),
            prefs.getInt("format", 0))
        job.caption("Add to file name")
        val nameProject = job.toggle("Project name", prefs.getBoolean("name_project", false))
        val nameRef = job.toggle("Reference number", prefs.getBoolean("name_ref", false))
        val nameNotes = job.toggle("Notes", prefs.getBoolean("name_notes", false))

        val mark = section(t("WATERMARK", "واٹر مارک"))
        val template = mark.choice(t("Template", "سانچہ"),
            listOf(t("Standard", "سادہ"), t("Professional", "پیشہ ورانہ"),
                t("Detailed", "تفصیلی"), t("Custom", "اپنی پسند")), prefs.getInt("template", 1))
        mark.caption(t("Text size", "حروف کا سائز"))
        val sizeBar = SeekBar(this).apply { max = 120; progress = stampPercent() - 50; mark.addView(this, -1, px(48)) }
        var pickedFont = prefs.getInt("stamp_font", 0)
        var pickedColour = prefs.getInt("stamp_rgb", Color.WHITE)
        mark.caption(t("Font", "فونٹ"))
        mark.addView(fontRow(pickedFont) { pickedFont = it })
        mark.caption(t("Text colour", "حروف کا رنگ"))
        mark.addView(colourRow(pickedColour) { pickedColour = it })
        val cornerBox = mark.choice(t("Position", "مقام"),
            listOf("Bottom left", "Bottom right", "Top left", "Top right"),
            prefs.getInt("corner", if (prefs.getBoolean("top", false)) 2 else 0))
        val logoBox = mark.choice(t("Logo size", "لوگو کا سائز"),
            listOf("Small", "Medium", "Large"), prefs.getInt("logo_size", 1))
        mark.caption(t("Background darkness", "پس منظر کی گہرائی"))
        val dimBar = SeekBar(this).apply { max = 100; progress = prefs.getInt("dim", 60); mark.addView(this, -1, px(48)) }
        mark.addView(Button(this).apply {
            text = t("Choose logo", "لوگو منتخب کریں"); setOnClickListener { pickLogo.launch("image/*") }
        })
        val captionBox = mark.toggle(t("Show captions", "عنوان دکھائیں"), prefs.getBoolean("captions", false))
        mark.addView(Button(this).apply { text = t("Stamp line order", "سطروں کی ترتیب"); setOnClickListener { editOrder() } })
        val custom = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; mark.addView(this) }
        custom.caption(t("Show on stamp", "مہر پر دکھائیں"))
        val shows = items.map { custom.toggle(itemLabels[items.indexOf(it)], prefs.getBoolean("show_$it", true)) }
        template.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: android.view.View?, position: Int, id: Long) {
                custom.visibility = if (position == 3) android.view.View.VISIBLE else android.view.View.GONE
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        val media = section(t("PHOTO AND VIDEO", "تصویر اور ویڈیو"))
        val soundBox = media.toggle(t("Shutter sound", "کیمرے کی آواز"), prefs.getBoolean("sound", true))
        val keepBox = media.toggle(t("Also save original photo", "اصل تصویر بھی محفوظ کریں"),
            prefs.getBoolean("keep_original", true))
        media.addView(Button(this).apply {
            text = t("Choose gallery app", "گیلری ایپ منتخب کریں"); setOnClickListener { chooseGallery() }
        })
        val jpegBox = media.choice("Stamped photo quality",
            listOf("100 (largest)", "95 (recommended)", "85", "70 (small files)"), prefs.getInt("jpeg", 1))
        val ratioBox = media.choice("Photo shape", listOf("4:3", "16:9"), prefs.getInt("ratio", 0))
        val speedBox = media.choice("Capture mode", listOf("Best quality", "Fast"), prefs.getInt("speed", 0))
        val qualityBox = media.choice(t("Video quality", "ویڈیو کا معیار"),
            listOf("480p (small files)", "720p", "1080p (large files)"), prefs.getInt("quality", 1))
        val videoBox = media.toggle(t("Stamp on videos", "ویڈیو پر مہر"), prefs.getBoolean("stamp_video", true))

        val general = section(t("LANGUAGE", "زبان"))
        val urduBox = general.toggle("اردو / Urdu", urdu)

        val security = section(t("APP PIN", "ایپ پن"))
        val pinInput = security.input("New PIN, 4 or more digits (blank keeps current)", "").apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        val pinOff = security.toggle("Remove PIN", false)
        security.caption("A forgotten PIN cannot be recovered. The PIN locks this app only, not your phone gallery.")

        val about = section(t("ABOUT", "ایپ کے بارے میں"))
        @Suppress("DEPRECATION") val version = packageManager.getPackageInfo(packageName, 0).versionCode
        about.caption("GPS Camera, version $version")
        about.addView(Button(this).apply { text = t("Send feedback", "رائے بھیجیں"); setOnClickListener { feedback() } })
        about.addView(Button(this).apply { text = t("Check for update", "اپ ڈیٹ دیکھیں"); setOnClickListener { checkUpdate(true) } })
        about.addView(Button(this).apply { text = t("User guide", "رہنمائی"); setOnClickListener { guide() } })
        about.caption("Photos, videos and records stay on this phone. Nothing is uploaded automatically.")

        val dialog = android.app.Dialog(this, R.style.App)
        fun barButton(label: String, action: () -> Unit) = Button(this, null, android.R.attr.borderlessButtonStyle).apply {
            text = label; setTextColor(orange); setOnClickListener { action() }
        }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(0xFF1E1E1E.toInt())
            addView(barButton(t("Cancel", "منسوخ")) { dialog.dismiss() })
            addView(TextView(this@MainActivity).apply {
                text = t("Settings", "ترتیبات"); setTextColor(Color.WHITE); textSize = 19f; gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(barButton(t("Save", "محفوظ")) {
                prefs.edit().apply {
                    items.forEachIndexed { i, n -> putBoolean("show_$n", shows[i].isChecked) }
                    fields.forEachIndexed { i, f -> putString(f.first, personInputs[i].text.toString().trim()) }
                    putString("dept", deptInput.text.toString().trim())
                    putString("org", orgInput.text.toString().trim())
                    putInt("corner", cornerBox.selectedItemPosition)
                    putInt("logo_size", logoBox.selectedItemPosition)
                    putInt("dim", dimBar.progress)
                    putInt("stamp_pct", sizeBar.progress + 50)
                    putInt("stamp_font", pickedFont)
                    putInt("stamp_rgb", pickedColour)
                    putBoolean("urdu", urduBox.isChecked)
                    putBoolean("keep_original", keepBox.isChecked)
                    putBoolean("sound", soundBox.isChecked)
                    putBoolean("stamp_video", videoBox.isChecked)
                    putInt("quality", qualityBox.selectedItemPosition)
                    putBoolean("captions", captionBox.isChecked)
                    putInt("jpeg", jpegBox.selectedItemPosition)
                    putInt("ratio", ratioBox.selectedItemPosition)
                    putInt("speed", speedBox.selectedItemPosition)
                    val newPin = pinInput.text.toString()
                    if (pinOff.isChecked) remove("pin")
                    else if (newPin.length >= 4) { putString("pin", hash(newPin.toByteArray())); unlocked = true }
                    else if (newPin.isNotEmpty()) toast("PIN not saved: use 4 or more digits")
                    putInt("format", formatBox.selectedItemPosition)
                    putBoolean("name_project", nameProject.isChecked)
                    putBoolean("name_ref", nameRef.isChecked)
                    putBoolean("name_notes", nameNotes.isChecked)
                    putInt("template", template.selectedItemPosition)
                }.apply()
                dialog.dismiss()
                if (recording == null) recreate()
            })
        }
        dialog.setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(0xFF121212.toInt())
            layoutDirection = if (urdu) android.view.View.LAYOUT_DIRECTION_RTL else android.view.View.LAYOUT_DIRECTION_LTR
            addView(header)
            addView(ScrollView(this@MainActivity).apply { addView(page) }, LinearLayout.LayoutParams(-1, 0, 1f))
        })
        dialog.show()
    }

    private fun activeVisit(): String? = prefs.getString("active", null)

    private fun csvRow(values: List<Any?>) =
        values.joinToString(",") { "\"" + (it?.toString() ?: "").replace("\"", "\"\"") + "\"" } + "\n"

    @Synchronized
    private fun log(visit: String?, event: String, value: String) {
        if (visit == null) return
        if (!visits.exists()) visits.writeText("visit_id,time,event,value,latitude,longitude,accuracy_m\n")
        val l = fix
        visits.appendText(csvRow(listOf(visit, Date(), event, value, l?.latitude, l?.longitude, l?.accuracy)))
    }

    private fun exportCsv(visitLog: Boolean) {
        exportVisits = visitLog
        exportSource = null
        if (!(if (visitLog) visits else records).exists()) return toast("Nothing to export yet")
        export.launch(if (visitLog) "geoproof_visits.csv" else "geoproof_records.csv")
    }

    private fun ask(title: String, save: (String) -> Unit) {
        val input = EditText(this)
        android.app.AlertDialog.Builder(this).setTitle(title).setView(input)
            .setPositiveButton("Save") { _, _ -> input.text.toString().trim().let { if (it.isNotEmpty()) save(it) } }
            .setNegativeButton("Cancel", null).show()
    }

    private fun visitMenu() {
        val id = activeVisit()
        val items = if (id == null) arrayOf("Start visit", "Past visits", "Export visit log")
            else arrayOf("Take BEFORE photo", "Take AFTER photo", "Add observation", "Add finding", "Add follow-up",
                "Complete visit", "Past visits", "Export visit log")
        android.app.AlertDialog.Builder(this).setTitle(id ?: "Visit").setItems(items) { _, i ->
            when (val item = items[i]) {
                "Export visit log" -> exportCsv(true)
                "Past visits" -> open(android.content.Intent(this, VisitsActivity::class.java))
                "Take BEFORE photo" -> { tag = "before"; shoot() }
                "Take AFTER photo" -> { tag = "after"; shoot() }
                "Start visit" -> ask("Visit title and purpose") { title ->
                    val new = "V_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                    prefs.edit().putString("active", new).apply()
                    log(new, "started", title)
                    fields.indices.forEach { if (detail(it).isNotEmpty()) log(new, fields[it].first, detail(it)) }
                }
                "Complete visit" -> {
                    log(id, "completed", "")
                    prefs.edit().remove("active").apply()
                }
                else -> ask(item) { log(id, item.removePrefix("Add "), it) }
            }
        }.show()
    }

    private fun flip() {
        if (effect == null || recording != null) return
        val next = if (camera.cameraSelector == CameraSelector.DEFAULT_BACK_CAMERA)
            CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        if (camera.hasCamera(next)) { camera.cameraSelector = next; torch = false; torchButton?.clearColorFilter() }
    }

    private fun values(mime: String, folder: String) = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, "GPS_" + System.currentTimeMillis())
        put(MediaStore.MediaColumns.MIME_TYPE, mime)
        if (Build.VERSION.SDK_INT >= 29) put(MediaStore.MediaColumns.RELATIVE_PATH, "$folder/GeoProof")
    }

    // Android 9 and older ignore RELATIVE_PATH, so give the full file path
    private fun place(v: ContentValues, folder: String) {
        if (Build.VERSION.SDK_INT >= 29) return
        val dir = File(Environment.getExternalStoragePublicDirectory(folder), "GeoProof").apply { mkdirs() }
        @Suppress("DEPRECATION")
        v.put(MediaStore.MediaColumns.DATA, File(dir, v.getAsString(MediaStore.MediaColumns.DISPLAY_NAME)).absolutePath)
    }

    private fun canSave() = Build.VERSION.SDK_INT >= 29 || granted(WRITE_EXTERNAL_STORAGE)

    private fun takePhoto() {
        if (effect == null || !canSave()) return toast("Camera or storage is not ready")
        val l = fix?.let { Location(it) }
        val at = Date()
        val visit = activeVisit()
        val mark = tag
        tag = null
        warnLowStorage()
        if (prefs.getBoolean("sound", true)) shutter.play(android.media.MediaActionSound.SHUTTER_CLICK)
        window.decorView.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        capturing = true
        camera.takePicture(worker, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                try { save(image, l, at, visit, mark) }
                catch (e: Exception) { toast("Photo failed: ${e.message}") }
                catch (e: OutOfMemoryError) { toast("Not enough memory to stamp the photo") }
                finally { image.close(); capturing = false }
            }
            override fun onError(e: ImageCaptureException) { capturing = false; toast("Photo failed: ${e.message}") }
        })
    }

    private fun write(name: String, folder: String, bytes: ByteArray) {
        val v = values("image/jpeg", folder).apply { put(MediaStore.MediaColumns.DISPLAY_NAME, name) }
        place(v, folder)
        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)!!
        contentResolver.openOutputStream(uri)!!.use { it.write(bytes) }
        prefs.edit().putString("last", uri.toString()).putBoolean("last_video", false).apply()
    }

    private fun hash(b: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    @Synchronized
    private fun record(id: String, at: Date, l: Location?, originalHash: String, stampedHash: String) {
        if (!records.exists()) records.writeText("id,time,latitude,longitude,accuracy_m,provider," +
            fieldLabels.joinToString(",") + ",original_sha256,stamped_sha256,project,notes\n")
        else if (!records.useLines { it.first() }.endsWith(",project,notes")) {
            val all = records.readText()
            records.writeText(all.substringBefore("\n") + ",project,notes\n" + all.substringAfter("\n"))
        }
        records.appendText(csvRow(listOf(id, at.toString(), l?.latitude, l?.longitude, l?.accuracy, l?.provider) +
            fields.indices.map { detail(it) } + listOf(originalHash, stampedHash, prefs.getString("project", ""), prefs.getString("notes", ""))))
    }

    private fun save(image: ImageProxy, l: Location?, at: Date, visit: String?, mark: String?) {
        val buffer = image.planes[0].buffer
        val original = ByteArray(buffer.remaining()).also { buffer.get(it) }
        val id = "GP_" + SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(at)
        val keep = prefs.getBoolean("keep_original", true)
        if (keep) write("${id}_original${suffix()}.jpg", "Pictures", original)

        var full = BitmapFactory.decodeByteArray(original, 0, original.size)!!
        val r = image.cropRect
        full = Bitmap.createBitmap(full, r.left, r.top, r.width(), r.height(),
            Matrix().apply { postRotate(image.imageInfo.rotationDegrees.toFloat()) }, true)
        val copy = full.copy(Bitmap.Config.ARGB_8888, true)
        stamp(Canvas(copy), copy.width.toFloat(), copy.height.toFloat(), l, at)
        val out = java.io.ByteArrayOutputStream()
        copy.compress(Bitmap.CompressFormat.JPEG, listOf(100, 95, 85, 70)[prefs.getInt("jpeg", 1)], out)
        val stamped = out.toByteArray()
        write("${id}_stamped${suffix()}.jpg", "Pictures", stamped)

        record(id, at, l, if (keep) hash(original) else "", hash(stamped))
        log(visit, "photo", id)
        showLast()
        if (mark != null) log(visit, mark, id)
        toast(if (keep) "Photo and original saved" else "Photo saved")
    }

    @SuppressLint("MissingPermission")
    private fun toggleVideo() {
        recording?.let { it.stop(); return }
        if (effect == null || !canSave()) return toast("Camera or storage is not ready")
        val v = values("video/mp4", "Movies")
        val started = Date()
        val startFix = fix?.let { Location(it) }
        val videoId = "GP_" + SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(started)
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, "${videoId}_video${suffix()}.mp4")
        place(v, "Movies")
        warnLowStorage()
        val out = MediaStoreOutputOptions.Builder(contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            .setContentValues(v).build()
        val visit = activeVisit()
        cleanVideo = !prefs.getBoolean("stamp_video", true)
        try {
            recording = camera.startRecording(out, AudioConfig.create(granted(RECORD_AUDIO)),
                ContextCompat.getMainExecutor(this)) { event ->
                if (event is VideoRecordEvent.Start) {
                    live = true
                    videoButton.setImageResource(R.drawable.btn_stop)
                    pauseButton.text = t("Pause", "وقفہ")
                    pauseButton.visibility = android.view.View.VISIBLE
                }
                if (event is VideoRecordEvent.Status) elapsed = event.recordingStats.recordedDurationNanos / 1_000_000_000
                if (event is VideoRecordEvent.Finalize) {
                    pauseButton.visibility = android.view.View.GONE
                    paused = false
                    recording = null
                    live = false
                    trackId = null
                    cleanVideo = false
                    videoButton.setImageResource(R.drawable.btn_record)
                    if (!event.hasError()) {
                        prefs.edit().putString("last", event.outputResults.outputUri.toString())
                            .putBoolean("last_video", true).apply()
                        showLast()
                    }
                    if (!event.hasError()) record(videoId, started, startFix, "", "")
                    if (!event.hasError()) log(visit, "video", v.getAsString(MediaStore.MediaColumns.DISPLAY_NAME))
                    toast(if (event.hasError()) "Video ended with error ${event.error}" else "Video saved")
                }
            }
            trackId = videoId
            fix?.let { track(it) }
            elapsed = 0; paused = false
        } catch (e: Exception) { cleanVideo = false; toast("Recording failed: ${e.message}") }
    }

    @SuppressLint("MissingPermission")
    override fun onResume() {
        super.onResume()
        lockIfNeeded()
        status.post(ticker)
        showLast()
        val sensors = getSystemService(SENSOR_SERVICE) as android.hardware.SensorManager
        sensors.getDefaultSensor(android.hardware.Sensor.TYPE_ROTATION_VECTOR)?.let {
            sensors.registerListener(compass, it, android.hardware.SensorManager.SENSOR_DELAY_UI)
        }
        val manager = (getSystemService(LOCATION_SERVICE) as LocationManager)
        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            try { if (p in manager.allProviders) manager.requestLocationUpdates(p, 1000L, 0f, this) }
            catch (_: SecurityException) { }
        }
    }

    override fun onPause() {
        status.removeCallbacks(ticker)
        (getSystemService(SENSOR_SERVICE) as android.hardware.SensorManager).unregisterListener(compass)
        countdown?.let { status.removeCallbacks(it) }
        countdown = null
        bigCount.visibility = android.view.View.GONE
        tag = null
        (getSystemService(LOCATION_SERVICE) as LocationManager).removeUpdates(this)
        super.onPause()
    }

    override fun onDestroy() {
        effect?.close()
        drawThread.quitSafely()
        worker.shutdown()
        shutter.release()
        super.onDestroy()
    }

    override fun onLocationChanged(l: Location) {
        val old = fix
        if (old == null || l.provider == LocationManager.GPS_PROVIDER || l.accuracy <= old.accuracy ||
            l.elapsedRealtimeNanos - old.elapsedRealtimeNanos > 10_000_000_000L) fix = l
        fix?.let { lookup(it) }
        if (fix === l) track(l)
    }
    // Android 10 and older call these, so they must exist
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}
    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

    private fun toast(s: String) = runOnUiThread { Toast.makeText(this, s, Toast.LENGTH_SHORT).show() }
}
