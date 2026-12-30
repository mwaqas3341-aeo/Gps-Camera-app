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

    internal lateinit var camera: LifecycleCameraController
    internal lateinit var videoButton: ImageButton
    private var lastUpdateCheck = 0L
    internal var torchButton: ImageButton? = null
    internal val orange = 0xFFFF8A00.toInt()
    internal var recording: Recording? = null
    internal var effect: OverlayEffect? = null
    @Volatile internal var fix: Location? = null
    internal val drawThread = HandlerThread("stamp").apply { start() }
    internal val worker = Executors.newSingleThreadExecutor()
    internal var torch = false
    internal var live = false // true only after CameraX reports that recording started
    @Volatile internal var capturing = false
    @Volatile internal var burstLeft = 0
    @Volatile internal var inBurst = false
    internal val shutter by lazy { android.media.MediaActionSound() }
    internal var trackId: String? = null
    internal var exportSource: File? = null
    internal var tag: String? = null
    @Volatile internal var cleanVideo = false
    internal val backup = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) writeBackup(uri)
    }
    internal val restore = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) confirmRestore(uri)
    }
    internal val askRouteNotice = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { beginRoute() }
    internal val pickOld = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) stampOld(uri)
    }
    @Volatile internal var pickedPlace: Location? = null
    @Volatile internal var pickedName = ""
    @Volatile internal var pickedTime: java.util.Date? = null
    internal val visits by lazy { File(filesDir, "visits.csv") }
    internal var exportVisits = false
    internal val prefs by lazy { getSharedPreferences("visit", MODE_PRIVATE) }
    internal val records by lazy { File(filesDir, "records.csv") }
    internal val fields = listOf("Officer name" to "", "Designation" to "",
        "Markaz" to "", "Tehsil" to "", "District" to "", "School name" to "",
        "EMIS code" to "", "Visit type" to "")
    internal val export = registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) try {
            contentResolver.openOutputStream(uri)!!.use { it.write((exportSource ?: if (exportVisits) visits else records).readBytes())
                val videos = File(filesDir, "video_hashes.csv")
                if (exportSource == null && !exportVisits && videos.exists()) it.write(("\nvideo,time,sha256\n" + videos.readText()).toByteArray()) }
            toast(tr("File saved"))
            openFile(uri)
        } catch (e: Exception) { toast("Export failed: ${e.message}") }
    }

    internal val ask = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { start() }

    override fun onCreate(state: Bundle?) {
        setTheme(R.style.App) // replaces the dark start screen
        super.onCreate(state)
        if (state == null) prefs.edit().remove("project").remove("notes")
            .remove("notes_on_picture").remove("notes_on_stamp").apply()
        camera = LifecycleCameraController(this)
        val preview = PreviewView(this)
        preview.scaleType = PreviewView.ScaleType.FIT_CENTER
        preview.controller = camera
        previewTouches(preview)
        val dp = resources.displayMetrics.density
        fun icon(image: Int, label: String, size: Int, action: (ImageButton) -> Unit): Pair<LinearLayout, ImageButton> {
            val button = ImageButton(this).apply {
                setImageResource(image)
                scaleType = ImageView.ScaleType.FIT_CENTER
                val pad = if (size >= 68) 0 else (6 * dp).toInt()
                setPadding(pad, pad, pad, pad)
                contentDescription = label
                // Circular translucent surface so tools read as a consistent, tap-friendly set
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(withAlpha(ContextCompat.getColor(this@MainActivity, R.color.chrome_strong), 200))
                    setStroke((1 * dp).toInt(), ContextCompat.getColor(this@MainActivity, R.color.outline).let { withAlpha(it, 60) })
                }
                setOnClickListener { action(this) }
                pressFx(this)
            }
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                addView(button, LinearLayout.LayoutParams((size * dp).toInt(), (size * dp).toInt()))
                addView(TextView(this@MainActivity).apply {
                    text = label
                    setTextColor(Color.WHITE)
                    textSize = 11f; gravity = Gravity.CENTER
                })
            }
            return cell to button
        }
        fun bar(vararg cells: Pair<LinearLayout, ImageButton>) = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(ContextCompat.getColor(this@MainActivity, R.color.chrome_strong))
                cornerRadius = (24 * dp).toFloat()
            }
            setPadding((10 * dp).toInt(), (6 * dp).toInt(), (10 * dp).toInt(), (6 * dp).toInt())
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
        flashCell = icon(R.drawable.ic_torch, t("Flash", "فلیش") + " Off", 46) { anchor ->
            if (camera.cameraInfo?.hasFlashUnit() != true) {
                toast(t("This camera has no flash", "اس کیمرے میں فلیش نہیں"))
                return@icon
            }
            PopupMenu(this, anchor).apply {
                modes.forEachIndexed { i, mode -> menu.add(0, i, i, mode.second) }
                setOnMenuItemClickListener {
                    flashAt = it.itemId
                    camera.imageCaptureFlashMode = modes[flashAt].first
                    label(flashCell, t("Flash", "فلیش") + " " + modes[flashAt].second)
                    true
                }
            }.show()
        }
        lateinit var timerCell: Pair<LinearLayout, ImageButton>
        timerCell = icon(R.drawable.ic_timer, t("Timer", "ٹائمر") + " Off", 46) { anchor ->
            val choices = listOf(0, 3, 5, 8, 10)
            PopupMenu(this, anchor).apply {
                choices.forEachIndexed { i, c -> menu.add(0, i, i, if (c == 0) t("Off", "بند") else t("$c seconds", "$c سیکنڈ")) }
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
        val switchCell = icon(R.drawable.ic_flip, t("Switch", "کیمرہ بدلیں"), 46) { flip(); spinFx(it) }
        val level = LevelView(this).apply { visibility = android.view.View.GONE }
        val exposureCell = icon(R.drawable.ic_exposure, t("Exposure", "روشنی"), 46) { anchor ->
            val state = camera.cameraInfo?.exposureState
            if (state == null || !state.isExposureCompensationSupported) {
                toast(t("This camera cannot change exposure", "اس کیمرے میں روشنی نہیں بدلتی"))
                return@icon
            }
            val low = state.exposureCompensationRange.lower
            val high = state.exposureCompensationRange.upper
            val choices = listOf(low, low / 2, 0, high / 2, high).distinct()
            val names = mapOf(low to t("Darkest", "بہت گہرا"), low / 2 to t("Darker", "گہرا"), 0 to t("Normal", "معمول"), high / 2 to t("Brighter", "روشن"), high to t("Brightest", "بہت روشن"))
            PopupMenu(this, anchor).apply {
                choices.forEachIndexed { i, c -> menu.add(0, i, i, names[c]) }
                setOnMenuItemClickListener {
                    camera.cameraControl?.setExposureCompensationIndex(choices[it.itemId])
                    true
                }
            }.show()
        }
        val levelCell = icon(R.drawable.ic_level, t("Level", "لیول"), 46) {
            val show = level.visibility != android.view.View.VISIBLE
            level.visibility = if (show) android.view.View.VISIBLE else android.view.View.GONE
            if (show) it.setColorFilter(orange) else it.clearColorFilter()
        }
        val burstCell = icon(R.drawable.ic_camera, t("Burst 5", "۵ تصاویر"), 46) {
            if (!capturing && countdown == null) { burstLeft = 4; inBurst = true; takePhoto() }
        }
        val torchCell = icon(R.drawable.ic_bulb, t("Torch", "ٹارچ"), 46) {
                if (camera.cameraInfo?.hasFlashUnit() != true) {
                    toast(t("This camera has no flash", "اس کیمرے میں فلیش نہیں"))
                    return@icon
                }
                torch = !torch; camera.enableTorch(torch)
                if (torch) it.setColorFilter(orange) else it.clearColorFilter()
                torchButton = it
            }
        val tools = listOf(burstCell, exposureCell, levelCell,
            timerCell,
            icon(R.drawable.ic_grid, t("Grid", "گرڈ"), 46) {
                val show = grid.visibility != android.view.View.VISIBLE
                grid.visibility = if (show) android.view.View.VISIBLE else android.view.View.GONE
                if (show) it.setColorFilter(orange) else it.clearColorFilter()
            },
            detailsCell,
            icon(R.drawable.ic_map, t("Route mapping", "راستہ میپنگ"), 46) { routeMenu(it) },
            icon(R.drawable.ic_export, t("Files", "فائلیں"), 46) { anchor ->
                PopupMenu(this, anchor).apply {
                    listOf(t("Export CSV", "CSV برآمد کریں"), t("PDF report", "PDF رپورٹ"), t("KMZ (Google Earth)", "KMZ (گوگل ارتھ)"), t("Draw on a photo", "تصویر پر لکیریں"), t("Visits", "دورے"), t("Offline map", "آف لائن نقشہ"), t("Video GPS tracks", "ویڈیو کے GPS راستے"), t("Backup (ZIP)", "بیک اپ (ZIP)"), t("Restore backup", "بیک اپ بحال کریں"))
                        .forEachIndexed { i, n -> menu.add(0, i, i, n) }
                    setOnMenuItemClickListener {
                        when (it.itemId) {
                            0 -> exportCsv(false)
                            6 -> {
                                val tracks = File(filesDir, "video_tracks.csv")
                                if (!tracks.exists()) toast(tr("No video tracks yet"))
                                else { exportSource = tracks; export.launch("gps_video_tracks.csv") }
                            }
                            4 -> visitMenu()
                            7 -> backup.launch("gps_camera_backup.zip")
                            9 -> pickOld.launch(arrayOf("image/*"))
                            8 -> restore.launch(arrayOf("application/zip", "application/octet-stream"))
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
        // The first tools sit beside the preview; "More" opens the rest in a panel on screen
        fun named(c: Pair<LinearLayout, ImageButton>) = c.second.contentDescription.toString()
        val side = listOf(timerCell, tools.first { named(it) == t("Grid", "گرڈ") }, exposureCell, levelCell)
        val rest = tools - side.toSet()
        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; visibility = android.view.View.GONE; isClickable = true
            setBackgroundColor(0xE6121212.toInt())
            setPadding(0, (12 * dp).toInt(), 0, (12 * dp).toInt())
            rest.chunked(4).forEach { row ->
                addView(LinearLayout(this@MainActivity).apply {
                    row.forEach { addView(it.first, LinearLayout.LayoutParams(0, -2, 1f)) }
                    repeat(4 - row.size) { addView(android.view.View(this@MainActivity), LinearLayout.LayoutParams(0, 1, 1f)) }
                }, LinearLayout.LayoutParams(-1, -2))
            }
        }
        val more = icon(R.drawable.ic_export, t("More", "مزید"), 46) {
            sheet.visibility = if (sheet.visibility == android.view.View.VISIBLE) android.view.View.GONE else android.view.View.VISIBLE
        }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; visibility = android.view.View.GONE
            setBackgroundColor(0xB0000000.toInt())
            (side + more).forEach { addView(it.first, LinearLayout.LayoutParams((72 * dp).toInt(), -2).apply { topMargin = (4 * dp).toInt() }) }
        }
        val lights = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            listOf(flashCell, torchCell).forEach {
                it.first.setBackgroundColor(0x80000000.toInt())
                addView(it.first, LinearLayout.LayoutParams((66 * dp).toInt(), -2).apply { bottomMargin = (4 * dp).toInt() })
            }
        }
        val view = FrameLayout(this).apply {
            addView(preview)
            addView(grid)
            addView(level)
            addView(zoom, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                bottomMargin = (12 * dp).toInt()
            })
            addView(pauseButton, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
            addView(lights, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END))
            addView(panel, FrameLayout.LayoutParams(-2, -2, Gravity.START))
            addView(sheet, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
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
            switchCell)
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
            if (!show) sheet.visibility = android.view.View.GONE
            if (show) it.setColorFilter(orange) else it.clearColorFilter()
        }
        val top = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(ContextCompat.getColor(this@MainActivity, R.color.chrome_strong))
                cornerRadius = (20 * dp).toFloat()
            }
            val side = (8 * dp).toInt()
            setPadding(side, (6 * dp).toInt(), side, (6 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                val m = (8 * dp).toInt()
                setMargins(m, (8 * dp).toInt(), m, 0)
            }
            addView(options.first, LinearLayout.LayoutParams((72 * dp).toInt(), -2))
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(gpsDot, -1, -2)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            val help = icon(R.drawable.ic_feedback, t("Report an issue", "مسئلہ بتائیں"), 40) { feedback() }
            addView(help.first, LinearLayout.LayoutParams((66 * dp).toInt(), -2))
        }
        val nav = LinearLayout(this).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(ContextCompat.getColor(this@MainActivity, R.color.card))
                setStroke((1 * dp).toInt(), outlineColor())
                cornerRadius = (22 * dp).toFloat()
            }
            elevation = (6 * dp).toFloat()
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                val m = (12 * dp).toInt()
                setMargins(m, 0, m, (10 * dp).toInt())
            }
            setPadding((6 * dp).toInt(), (8 * dp).toInt(), (6 * dp).toInt(), (8 * dp).toInt())
            fun tab(image: Int, name: String, active: Boolean, action: () -> Unit) {
                val color = if (active) brandColor() else mutedColor()
                addView(LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                    minimumHeight = (52 * dp).toInt(); isClickable = true; contentDescription = name
                    setBackgroundResource(selectableBackground())
                    addView(ImageView(this@MainActivity).apply {
                        setImageResource(image); imageTintList = android.content.res.ColorStateList.valueOf(color)
                    }, (24 * dp).toInt(), (24 * dp).toInt())
                    addView(TextView(this@MainActivity).apply {
                        text = name; textSize = 12f; setTextColor(color)
                        if (active) setTypeface(typeface, android.graphics.Typeface.BOLD)
                    }, -2, -2)
                    setOnClickListener { tabFx(this, image, action) }
                }, LinearLayout.LayoutParams(0, -2, 1f))
            }
            tab(R.drawable.ic_camera, t("Camera", "کیمرہ"), true) {}
            tab(R.drawable.ic_gallery, t("Gallery", "گیلری"), false) { openGallery() }
            tab(R.drawable.ic_map, t("Map", "نقشہ"), false) { openMap() }
            tab(R.drawable.ic_gear, t("Settings", "ترتیبات"), false) { settings() }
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
            addView(pickRow())
            addView(capture)
            addView(nav)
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
        if (!prefs.getBoolean("setup_done", false) && org().isEmpty() && detail(0).isEmpty()) firstStart()
    }

    internal lateinit var status: TextView
    internal lateinit var bigCount: TextView
    internal lateinit var detailsButton: ImageButton
    internal lateinit var gpsDot: TextView

    @Volatile internal var heading: Float? = null
    internal val compass = object : android.hardware.SensorEventListener {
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

    // Chosen details added to the end of the file name
    internal fun suffix(): String = listOf("name_project" to prefs.getString("project", ""),
        "name_ref" to detail(6), "name_notes" to prefs.getString("notes", ""))
        .filter { prefs.getBoolean(it.first, false) }
        .map { it.second.orEmpty().replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-').take(30) }
        .filter { it.isNotEmpty() }.joinToString("") { "-$it" }

    @Volatile internal var logo: Bitmap? = null
    internal lateinit var pauseButton: Button
    internal var paused = false
    internal var seconds = 0
    internal var elapsed = 0L
    internal var countdown: Runnable? = null
    @Volatile internal var address: Pair<Location, String>? = null
    internal var lookedUp = 0L
    internal var looking = false

    internal val urdu get() = prefs.getBoolean("urdu", false)
    internal fun t(en: String, ur: String) = if (urdu) ur else en

    internal val ticker = object : Runnable {
        override fun run() {
            val l = fix
            val age = if (l == null) 0L else (SystemClock.elapsedRealtimeNanos() - l.elapsedRealtimeNanos) / 1_000_000_000
            val lm = getSystemService(LOCATION_SERVICE) as LocationManager
            val off = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                .none { it in lm.allProviders && lm.isProviderEnabled(it) }
            gpsDot.text = if (off) t("● Location off", "● مقام بند ہے") else "● GPS"
            val (_, color) = when {
                off -> "" to dotColor(R.color.dot_red)
                !granted(ACCESS_FINE_LOCATION) && !granted(ACCESS_COARSE_LOCATION) ->
                    t("Location Unavailable", "مقام دستیاب نہیں") to dotColor(R.color.dot_red)
                l == null || age > 15 -> t("Getting Location", "مقام تلاش ہو رہا ہے") to dotColor(R.color.dot_amber)
                !l.hasAccuracy() || l.accuracy > 30 -> t("Poor Accuracy", "کم درستگی") to brandColor()
                else -> t("GPS Ready", "جی پی ایس تیار") to dotColor(R.color.dot_green)
            }
            gpsDot.setTextColor(color)
            blinkFx(gpsDot, color == dotColor(R.color.dot_amber)) // blinks only while searching
            status.visibility = if (!live) android.view.View.GONE else android.view.View.VISIBLE
            status.setTextColor(Color.RED)
            blinkFx(status, live && !paused)
            status.text = String.format(Locale.US, "%s %02d:%02d", if (paused) "❚❚" else "● REC", elapsed / 60, elapsed % 60)
            status.postDelayed(this, 1000)
        }
    }

    internal val pickLogo = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) try {
            contentResolver.openInputStream(uri)!!.use { input ->
                File(filesDir, "logo").outputStream().use { input.copyTo(it) }
            }
            logo = loadLogo()
            toast(if (logo == null) "That file is not a picture" else "Logo saved")
        } catch (e: Exception) { toast("Logo failed: ${e.message}") }
    }

    internal fun loadLogo(): Bitmap? {
        val path = File(filesDir, "logo").path
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, o)
        if (o.outWidth <= 0) {
            // Default logo until the user chooses their own
            val art = androidx.core.content.ContextCompat.getDrawable(this, R.drawable.logo_default) ?: return null
            val picture = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
            art.setBounds(0, 0, 512, 512); art.draw(Canvas(picture))
            return picture
        }
        o.inSampleSize = maxOf(1, maxOf(o.outWidth, o.outHeight) / 512)
        o.inJustDecodeBounds = false
        return BitmapFactory.decodeFile(path, o)
    }

    internal fun open(intent: android.content.Intent) {
        try { startActivity(intent) } catch (e: Exception) { toast(tr("No app can open this")) }
    }

    internal lateinit var galleryButton: ImageButton

    // Round thumbnail of the latest photo or video on the Gallery button
    internal fun showLast() {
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
    internal fun openGallery() {
        val saved = prefs.getString("gallery_app", null)
        val intent = saved?.let { packageManager.getLaunchIntentForPackage(it) }
        if (intent == null) chooseGallery() else open(intent)
    }

    internal fun chooseGallery() {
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

    internal fun openMap() {
        val l = fix
        val place = if (l == null) "geo:0,0" else "geo:${l.latitude},${l.longitude}?q=${l.latitude},${l.longitude}"
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(place))
        try { startActivity(android.content.Intent(intent).setPackage("com.google.android.apps.maps")) }
        catch (e: android.content.ActivityNotFoundException) { open(intent) }
    }

    internal fun warnLowStorage() {
        val free = Environment.getExternalStorageDirectory().usableSpace / 1_000_000
        if (free < 300) toast(t("Low storage: $free MB left", "جگہ کم ہے: $free MB"))
    }

    // Reads the newest version from the release page's redirect, which has no hourly API limit
    internal fun checkUpdate(asked: Boolean = false) {
        lastUpdateCheck = System.currentTimeMillis()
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
                if (latest == null) { if (asked) toast(tr("Could not check. Check your internet.")) }
                else if (latest <= installed) { if (asked) toast("You have the newest version ($installed)") }
                else android.app.AlertDialog.Builder(this)
                    .setTitle("Update available")
                    .setMessage("Version $latest is ready. You have version $installed.")
                    .setPositiveButton("Update") { _, _ ->
                        try {
                            startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse("$repo/download/GPSCamera.apk")))
                        } catch (e: Exception) { toast(tr("No browser found")) }
                    }.setNegativeButton("Later", null).show()
            }
        }
    }

    internal fun openFile(uri: android.net.Uri) {
        for (type in listOf("text/csv", "text/comma-separated-values", "text/plain")) {
            try {
                startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW)
                    .setDataAndType(uri, type)
                    .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION))
                return
            } catch (e: android.content.ActivityNotFoundException) { }
        }
        toast(tr("File saved, but no app can open CSV"))
    }

    internal fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    internal val items = listOf("Name and designation", "School and EMIS", "Markaz, Tehsil, District",
        "Visit type", "Coordinates", "Accuracy", "Altitude", "Date and time", "Dark background", "Address", "Compass direction")

    internal val fieldLabels = listOf("Your name", "Role or job title", "Area", "City or town", "District",
        "Site or project name", "Reference number", "Category")
    internal val itemLabels = listOf("Name and role", "Site and reference", "Area, city, district",
        "Category", "Coordinates", "Accuracy", "Altitude", "Date and time", "Dark background", "Address", "Compass direction")

    internal val groupNames = linkedMapOf("org" to "Organisation", "name" to "Name and role", "site" to "Site and reference",
        "area" to "Area, city, district", "category" to "Category", "notes" to "Project and notes", "address" to "Address",
        "coords" to "Coordinates", "direction" to "Compass direction", "accuracy" to "Accuracy and altitude", "date" to "Date and time")

    internal fun editOrder() {
        val keys = order().toMutableList()
        android.app.AlertDialog.Builder(this).setTitle("Tap a line to move it up")
            .setItems(keys.map { groupNames.getValue(it) }.toTypedArray()) { _, i ->
                if (i > 0) java.util.Collections.swap(keys, i, i - 1)
                prefs.edit().putString("order", keys.joinToString(",")).apply()
                editOrder()
            }.setPositiveButton("Done", null)
            .setNeutralButton("Reset") { _, _ -> prefs.edit().remove("order").apply() }.show()
    }

    internal var lockShown = false

    internal fun lockIfNeeded() {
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
        urduFont(lock.window!!.decorView)
        if (android.os.Build.VERSION.SDK_INT >= 28) addFingerprint(input.parent as LinearLayout) {
            unlocked = true; leftAt = 0; lockShown = false; lock.dismiss()
        }
    }

    override fun onStop() {
        if (!isChangingConfigurations) leftAt = SystemClock.elapsedRealtime()
        super.onStop()
    }

    internal fun guide() {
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

    internal fun firstStart() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 16, 48, 0) }
        fun input(hintText: String, value: String) = EditText(this).apply {
            hint = hintText; setText(value); setSingleLine(); box.addView(this)
        }
        val name = input("Your name", detail(0))
        val company = input("Organisation or company", org())
        box.addView(Button(this).apply { text = tr("Add logo"); setOnClickListener { pickLogo.launch("image/*") } })
        android.app.AlertDialog.Builder(this).setTitle("Set up GPS Camera (all optional)")
            .setView(ScrollView(this).apply { addView(box) }).setCancelable(false)
            .setPositiveButton("Start") { _, _ ->
                prefs.edit().putBoolean("setup_done", true).putString(fields[0].first, name.text.toString().trim())
                    .putString("org", company.text.toString().trim()).apply()
                recreate()
            }.show()
    }


    @Volatile internal var noteBox: RectF? = null
    @Volatile internal var stampBox: RectF? = null
    @Volatile internal var frameShape = 0.75f
    internal var held: RectF? = null
    internal var holdingNote = false
    internal var downX = 0f
    internal var downY = 0f
    internal var dragged = false

    // Tap the note or the stamp on the preview to adjust it; drag the note to move it


    internal val fonts = listOf("Sans" to "sans-serif", "Condensed" to "sans-serif-condensed", "Light" to "sans-serif-light",
        "Medium" to "sans-serif-medium", "Heavy" to "sans-serif-black", "Serif" to "serif", "Mono" to "monospace",
        "Casual" to "casual", "Script" to "cursive", "Small caps" to "sans-serif-smallcaps")
    internal val palette = listOf(Color.WHITE, Color.YELLOW, 0xFFFF8A00.toInt(), 0xFFE53935.toInt(), 0xFFEC407A.toInt(),
        0xFF43A047.toInt(), Color.CYAN, 0xFF1E88E5.toInt(), 0xFF8E24AA.toInt(), Color.BLACK)
    internal lateinit var previewArea: FrameLayout
    internal var selector: android.view.View? = null
    internal var toolPanel: android.view.View? = null

    internal fun rounded(colour: Int, radius: Float) = android.graphics.drawable.GradientDrawable().apply {
        setColor(colour); cornerRadius = radius
    }

    // A scrolling row of colour circles; the chosen one has an orange ring
    internal fun colourRow(start: Int, pick: (Int) -> Unit): android.view.View {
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
    internal fun fontRow(start: Int, pick: (Int) -> Unit): android.view.View {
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

    @Volatile internal var stampTextShare = 0.6f

    // Where the picture sits inside the preview, in pixels
    internal fun onScreen(box: RectF, v: android.view.View): RectF {
        val wide = minOf(v.width.toFloat(), v.height * frameShape)
        val tall = wide / frameShape
        val left = (v.width - wide) / 2; val top = (v.height - tall) / 2
        return RectF(left + box.left * wide, top + box.top * tall, left + box.right * wide, top + box.bottom * tall)
    }

    internal fun touchText(v: android.view.View, e: android.view.MotionEvent): Boolean {
        val note = noteBox?.let { onScreen(it, v) }?.contains(e.x, e.y) == true
        val stamp = stampBox?.let { onScreen(it, v) }?.contains(e.x, e.y) == true
        if (e.actionMasked == android.view.MotionEvent.ACTION_DOWN) { holdingNote = note; if (note || stamp) return true; return false }
        if (e.actionMasked == android.view.MotionEvent.ACTION_UP && (note || stamp)) edit(holdingNote)
        return note || stamp
    }

    internal fun closeEditor() {
        selector?.let { previewArea.removeView(it) }; toolPanel?.let { previewArea.removeView(it) }
        selector = null; toolPanel = null
    }

    // Selection box with a resize handle, plus fonts and colours
    internal fun edit(note: Boolean) {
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

    internal fun adjustNote() { previewArea.post { edit(true) } }

    internal fun additionalNotes() {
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

    internal fun settings() {
        val dp = resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(12), px(4), px(12), px(24)) }
        fun section(title: String): LinearLayout {
            page.addView(sectionHeader(title))
            return LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(px(16), px(6), px(16), px(6))
                background = cardBackground(14)
                page.addView(this)
            }
        }
        fun LinearLayout.caption(label: String) = addView(TextView(this@MainActivity).apply {
            text = label; setTextColor(mutedColor()); textSize = 12f; setPadding(px(4), px(10), 0, 0)
        })
        fun LinearLayout.toggle(label: String, value: Boolean) = Switch(this@MainActivity).apply {
            text = label; isChecked = value; textSize = 15f; setTextColor(inkColor())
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
                setText(value); setSingleLine(); textSize = 15f
                setPadding(px(4), px(8), 0, px(4)); this@input.addView(this, -1, -2)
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
        mark.caption(t("Stamp preview", "مہر کی پیش کش"))
        val sample = ImageView(this).apply { adjustViewBounds = true; mark.addView(this, -1, -2) }
        mark.caption(t("Text size", "حروف کا سائز"))
        val sizeBar = SeekBar(this).apply { max = 120; progress = stampPercent() - 50; mark.addView(this, -1, px(48)) }
        var pickedFont = prefs.getInt("stamp_font", 0)
        var pickedColour = prefs.getInt("stamp_rgb", Color.WHITE)
        var renderPreview: () -> Unit = {}
        mark.caption(t("Font", "فونٹ"))
        mark.addView(fontRow(pickedFont) { pickedFont = it; renderPreview() })
        mark.caption(t("Text colour", "حروف کا رنگ"))
        mark.addView(colourRow(pickedColour) { pickedColour = it; renderPreview() })
        val cornerBox = mark.choice(t("Position", "مقام"),
            listOf(t("Bottom left", "نیچے بائیں"), t("Bottom right", "نیچے دائیں"), t("Top left", "اوپر بائیں"), t("Top right", "اوپر دائیں")),
            prefs.getInt("corner", if (prefs.getBoolean("top", false)) 2 else 0))
        val logoBox = mark.choice(t("Logo size", "لوگو کا سائز"),
            listOf(t("Small", "چھوٹا"), t("Medium", "درمیانہ"), t("Large", "بڑا")), prefs.getInt("logo_size", 1))
        mark.caption(t("Background darkness", "پس منظر کی گہرائی"))
        val dimBar = SeekBar(this).apply { max = 100; progress = prefs.getInt("dim", 60); mark.addView(this, -1, px(48)) }
        mark.addView(Button(this).apply {
            text = t("Choose logo", "لوگو منتخب کریں"); setOnClickListener { pickLogo.launch("image/*") }
        })
        mark.caption(t("Best logo: square PNG, 512 × 512 pixels, transparent background", "بہترین لوگو: مربع PNG، ‏512 × 512، شفاف پس منظر"))
        mark.addView(Button(this).apply {
            text = t("Use default logo", "اصل لوگو استعمال کریں")
            setOnClickListener { File(filesDir, "logo").delete(); logo = loadLogo(); toast(t("Default logo set", "اصل لوگو لگ گیا")); renderPreview() }
        })
        val logoPlace = mark.choice(t("Logo position", "لوگو کی جگہ"),
            listOf(t("In stamp, left of text", "مہر میں، تحریر کے بائیں"), t("In stamp, right of text", "مہر میں، تحریر کے دائیں"),
                t("Top left corner", "اوپر بائیں کونا"), t("Top right corner", "اوپر دائیں کونا"),
                t("Bottom left corner", "نیچے بائیں کونا"), t("Bottom right corner", "نیچے دائیں کونا"),
                t("No logo", "کوئی لوگو نہیں")), prefs.getInt("logo_pos", 0))
        val captionBox = mark.toggle(t("Show captions", "عنوان دکھائیں"), prefs.getBoolean("captions", false))
        mark.addView(Button(this).apply { text = t("Stamp line order", "سطروں کی ترتیب"); setOnClickListener { editOrder() } })
        val custom = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; mark.addView(this) }
        custom.caption(t("Show on stamp", "مہر پر دکھائیں"))
        val shows = items.map { custom.toggle(itemLabels[items.indexOf(it)], prefs.getBoolean("show_$it", true)) }
        // Live preview: draws the stamp with the current controls, using a sample
        // location and time so it always looks complete. Settings are written to
        // prefs only for the render, then restored.
        renderPreview = fun() {
            val orig = linkedMapOf<String, Any?>(
                "template" to prefs.getInt("template", 0),
                "stamp_pct" to prefs.getInt("stamp_pct", 77),
                "stamp_font" to prefs.getInt("stamp_font", 0),
                "stamp_rgb" to prefs.getInt("stamp_rgb", Color.WHITE),
                "corner" to prefs.getInt("corner", 0),
                "logo_size" to prefs.getInt("logo_size", 1),
                "dim" to prefs.getInt("dim", 60),
                "logo_pos" to prefs.getInt("logo_pos", 0),
                "captions" to prefs.getBoolean("captions", false),
                "project" to prefs.getString("project", ""),
                "notes" to prefs.getString("notes", ""),
                "dept" to prefs.getString("dept", ""),
                "org" to prefs.getString("org", "")
            )
            items.forEach { orig["show_$it"] = prefs.getBoolean("show_$it", true) }
            val e = prefs.edit()
            e.putInt("template", template.selectedItemPosition)
            e.putInt("stamp_pct", sizeBar.progress + 50)
            e.putInt("stamp_font", pickedFont)
            e.putInt("stamp_rgb", pickedColour)
            e.putInt("corner", cornerBox.selectedItemPosition)
            e.putInt("logo_size", logoBox.selectedItemPosition)
            e.putInt("dim", dimBar.progress)
            e.putInt("logo_pos", logoPlace.selectedItemPosition)
            e.putBoolean("captions", captionBox.isChecked)
            items.forEachIndexed { i, n -> e.putBoolean("show_$n", shows[i].isChecked) }
            fields.forEachIndexed { i, f -> e.putString(f.first, personInputs[i].text.toString().trim()) }
            e.putString("dept", deptInput.text.toString().trim())
            e.putString("org", orgInput.text.toString().trim())
            e.apply()
            val picture = Bitmap.createBitmap(720, 540, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(picture)
            canvas.drawColor(0xFF455A64.toInt())
            val sampleLoc = Location("sample").apply {
                latitude = 30.16; longitude = 71.58; accuracy = 8f
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            }
            try { stamp(canvas, 720f, 540f, sampleLoc, Date(), "preview") } catch (_: Exception) { }
            sample.setImageBitmap(picture)
            val re = prefs.edit()
            orig.forEach { (k, v) -> when (v) {
                is Boolean -> re.putBoolean(k, v)
                is Int -> re.putInt(k, v)
                is String -> re.putString(k, v)
            } }
            re.apply()
        }
        template.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: android.view.View?, position: Int, id: Long) {
                custom.visibility = if (position == 3) android.view.View.VISIBLE else android.view.View.GONE
                renderPreview()
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        sizeBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, progress: Int, fromUser: Boolean) { if (fromUser) renderPreview() }
            override fun onStartTrackingTouch(s: SeekBar?) { }
            override fun onStopTrackingTouch(s: SeekBar?) { }
        })
        dimBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, progress: Int, fromUser: Boolean) { if (fromUser) renderPreview() }
            override fun onStartTrackingTouch(s: SeekBar?) { }
            override fun onStopTrackingTouch(s: SeekBar?) { }
        })
        cornerBox.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: android.view.View?, position: Int, id: Long) { renderPreview() }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        logoBox.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: android.view.View?, position: Int, id: Long) { renderPreview() }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        logoPlace.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: android.view.View?, position: Int, id: Long) { renderPreview() }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        captionBox.setOnCheckedChangeListener { _, _ -> renderPreview() }
        shows.forEach { sw -> sw.setOnCheckedChangeListener { _, _ -> renderPreview() } }
        renderPreview()

        val media = section(t("PHOTO AND VIDEO", "تصویر اور ویڈیو"))
        val soundBox = media.toggle(t("Shutter sound", "کیمرے کی آواز"), prefs.getBoolean("sound", true))
        val keepBox = media.toggle(t("Also save original photo", "اصل تصویر بھی محفوظ کریں"),
            prefs.getBoolean("keep_original", true))
        media.addView(Button(this).apply {
            text = t("Choose gallery app", "گیلری ایپ منتخب کریں"); setOnClickListener { chooseGallery() }
        })
        val jpegBox = media.choice(t("Stamped photo quality", "مہر والی تصویر کا معیار"),
            listOf(t("100 (largest)", "100 (سب سے بڑی)"), t("95 (recommended)", "95 (بہتر)"), "85", t("70 (small files)", "70 (چھوٹی فائل)")), prefs.getInt("jpeg", 1))
        val ratioBox = media.choice(t("Photo shape", "تصویر کی شکل"), listOf("4:3", "16:9"), prefs.getInt("ratio", 0))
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
        val animBox = general.toggle(t("Animations", "حرکت"), prefs.getBoolean("animations", true))
        val pinOff = security.toggle("Remove PIN", false)
        security.caption("A forgotten PIN cannot be recovered. The PIN locks this app only, not your phone gallery.")

        val about = section(t("ABOUT", "ایپ کے بارے میں"))
        @Suppress("DEPRECATION") val version = packageManager.getPackageInfo(packageName, 0).versionCode
        about.caption("GPS Camera, version $version")
        about.addView(ghostButton(t("Report an issue", "مسئلہ بتائیں")) { feedback() })
        about.addView(ghostButton(t("Check for update", "اپ ڈیٹ دیکھیں")) { checkUpdate(true) })
        about.addView(ghostButton(t("User guide", "رہنمائی")) { guide() })
        about.caption("Photos, videos and records stay on this phone. Nothing is uploaded automatically.")

        val dialog = android.app.Dialog(this, R.style.App)
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = cardBackground(0)
            setPadding(px(16), px(12), px(16), px(12))
            addView(textButton(t("Cancel", "منسوخ"), color = R.color.muted) { dialog.dismiss() })
            addView(TextView(this@MainActivity).apply {
                text = t("Settings", "ترتیبات"); setTextColor(androidx.core.content.ContextCompat.getColor(this@MainActivity, R.color.ink)); textSize = 19f; gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(textButton(t("Save", "محفوظ")) {
                prefs.edit().putBoolean("animations", animBox.isChecked).apply()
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
                    else if (newPin.isNotEmpty()) toast(tr("PIN not saved: use 4 or more digits"))
                    putInt("format", formatBox.selectedItemPosition)
                    putBoolean("name_project", nameProject.isChecked)
                    putBoolean("name_ref", nameRef.isChecked)
                    putBoolean("name_notes", nameNotes.isChecked)
                    putInt("template", template.selectedItemPosition)
                    putInt("logo_pos", logoPlace.selectedItemPosition)
                }.apply()
                dialog.dismiss()
                if (recording == null) recreate()
            })
        }
        dialog.setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(androidx.core.content.ContextCompat.getColor(this@MainActivity, R.color.page))
            layoutDirection = if (urdu) android.view.View.LAYOUT_DIRECTION_RTL else android.view.View.LAYOUT_DIRECTION_LTR
            addView(header)
            addView(ScrollView(this@MainActivity).apply { addView(page) }, LinearLayout.LayoutParams(-1, 0, 1f))
        })
        dialog.show()
        urduFont(dialog.window!!.decorView)
    }

    internal fun activeVisit(): String? = prefs.getString("active", null)

    internal fun csvRow(values: List<Any?>) =
        values.joinToString(",") { "\"" + (it?.toString() ?: "").replace("\"", "\"\"") + "\"" } + "\n"

    @Synchronized
    internal fun log(visit: String?, event: String, value: String) {
        if (visit == null) return
        if (!visits.exists()) visits.writeText("visit_id,time,event,value,latitude,longitude,accuracy_m\n")
        val l = fix
        visits.appendText(csvRow(listOf(visit, Date(), event, value, l?.latitude, l?.longitude, l?.accuracy)))
    }

    internal fun exportCsv(visitLog: Boolean) {
        audit(if (visitLog) "export visits" else "export records")
        exportVisits = visitLog
        exportSource = null
        if (!(if (visitLog) visits else records).exists()) return toast(tr("Nothing to export yet"))
        export.launch(if (visitLog) "geoproof_visits.csv" else "geoproof_records.csv")
    }

    internal fun ask(title: String, save: (String) -> Unit) {
        val input = EditText(this)
        android.app.AlertDialog.Builder(this).setTitle(title).setView(input)
            .setPositiveButton("Save") { _, _ -> input.text.toString().trim().let { if (it.isNotEmpty()) save(it) } }
            .setNegativeButton("Cancel", null).show()
    }

    internal fun visitMenu() {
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

    @SuppressLint("MissingPermission")
    override fun onResume() {
        super.onResume()
        // Re-check for a newer release when the app comes back to the foreground, at most hourly
        if (System.currentTimeMillis() - lastUpdateCheck > 3_600_000) checkUpdate()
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

    internal fun toast(s: String) = runOnUiThread { Toast.makeText(this, s, Toast.LENGTH_SHORT).show() }
}
