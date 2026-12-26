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
    private val visits by lazy { File(filesDir, "visits.csv") }
    private lateinit var visitButton: ImageButton
    private var exportVisits = false
    private val prefs by lazy { getSharedPreferences("visit", MODE_PRIVATE) }
    private val records by lazy { File(filesDir, "records.csv") }
    private val fields = listOf("Officer name" to "", "Designation" to "Assistant Education Officer",
        "Markaz" to "Fateh Pur", "Tehsil" to "", "District" to "Layyah", "School name" to "",
        "EMIS code" to "", "Visit type" to "")
    private val export = registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) try {
            contentResolver.openOutputStream(uri)!!.use { it.write((if (exportVisits) visits else records).readBytes()) }
            toast("Records exported")
        } catch (e: Exception) { toast("Export failed: ${e.message}") }
    }

    private val ask = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { start() }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        camera = LifecycleCameraController(this)
        val preview = PreviewView(this)
        preview.scaleType = PreviewView.ScaleType.FIT_CENTER
        preview.controller = camera
        val dp = resources.displayMetrics.density
        fun icon(image: Int, label: String, size: Int, action: (ImageButton) -> Unit): Pair<LinearLayout, ImageButton> {
            val button = ImageButton(this).apply {
                setImageResource(image)
                setBackgroundColor(Color.TRANSPARENT)
                scaleType = ImageView.ScaleType.FIT_CENTER
                val pad = if (size > 50) 0 else (10 * dp).toInt()
                setPadding(pad, pad, pad, pad)
                contentDescription = label
                setOnClickListener { action(this) }
            }
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                addView(button, LinearLayout.LayoutParams((size * dp).toInt(), (size * dp).toInt()))
                addView(TextView(this@MainActivity).apply { text = label; setTextColor(Color.WHITE); textSize = 11f; gravity = Gravity.CENTER })
            }
            return cell to button
        }
        fun bar(vararg cells: Pair<LinearLayout, ImageButton>) = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(0xFF121212.toInt())
            setPadding(0, (8 * dp).toInt(), 0, (8 * dp).toInt())
            cells.forEach { addView(it.first, LinearLayout.LayoutParams(0, -2, 1f)) }
        }
        val top = bar(
            icon(R.drawable.ic_settings, "Settings", 44) { settings() },
            icon(R.drawable.ic_torch, "Torch", 44) {
                torch = !torch; camera.enableTorch(torch)
                if (torch) it.setColorFilter(orange) else it.clearColorFilter()
                torchButton = it
            },
            icon(R.drawable.ic_export, "Export", 44) { exportCsv(false) })
        val visit = icon(R.drawable.ic_visit, "Visit", 48) { visitMenu() }
        visitButton = visit.second
        if (activeVisit() != null) visitButton.setColorFilter(orange)
        val video = icon(R.drawable.btn_record, "Video", 60) { toggleVideo() }
        videoButton = video.second
        val bottom = bar(visit, video,
            icon(R.drawable.btn_shutter, "Photo", 76) { takePhoto() },
            icon(R.drawable.ic_flip, "Switch", 48) { flip() })
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(Color.BLACK)
            addView(top)
            addView(preview, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(bottom)
        })
        val wanted = mutableListOf(CAMERA, RECORD_AUDIO, ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT <= 28) wanted += WRITE_EXTERNAL_STORAGE
        ask.launch(wanted.toTypedArray())
        checkUpdate()
    }

    private fun checkUpdate() {
        val repo = "mwaqas3341-aeo/Gps-Camera-app"
        @Suppress("DEPRECATION") val installed = packageManager.getPackageInfo(packageName, 0).versionCode
        kotlin.concurrent.thread {
            try {
                val c = java.net.URL("https://api.github.com/repos/$repo/releases/latest").openConnection()
                c.connectTimeout = 8000; c.readTimeout = 8000
                val release = org.json.JSONObject(c.getInputStream().bufferedReader().use { it.readText() })
                val latest = release.getString("tag_name").removePrefix("v").toInt()
                if (latest > installed) runOnUiThread {
                    if (!isFinishing) android.app.AlertDialog.Builder(this)
                        .setTitle("Update available")
                        .setMessage(release.optString("body").ifEmpty { "A new version of GeoProof Pro is ready." })
                        .setPositiveButton("Update") { _, _ ->
                            try {
                                startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(
                                    "https://github.com/$repo/releases/latest/download/GeoProofPro.apk")))
                            } catch (e: Exception) { toast("No browser found") }
                        }.setNegativeButton("Later", null).show()
                }
            } catch (_: Exception) { } // offline or no release yet
        }
    }

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private fun start() {
        if (!granted(CAMERA)) return toast("Camera permission is needed")
        camera.setEnabledUseCases(CameraController.IMAGE_CAPTURE or CameraController.VIDEO_CAPTURE)
        camera.videoCaptureQualitySelector = QualitySelector.from(
            Quality.HD, FallbackStrategy.lowerQualityOrHigherThan(Quality.HD))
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
                    stamp(c, w.toFloat(), h.toFloat())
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
        "Visit type", "Coordinates", "Accuracy", "Altitude", "Date and time", "Dark background")

    private fun on(item: String) = prefs.getBoolean("show_$item", true)

    private fun detail(i: Int) = prefs.getString(fields[i].first, fields[i].second).orEmpty().trim()

    private fun stamp(c: Canvas, w: Float, h: Float, l: Location? = fix, at: Date = Date()) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val lines = mutableListOf<String>()
        fun add(vararg parts: String) {
            val t = parts.filter { it.isNotEmpty() }.joinToString("  |  ")
            if (t.isNotEmpty()) lines += t
        }
        if (on(items[0])) add(detail(0), detail(1))
        if (on(items[1])) add(detail(5), if (detail(6).isEmpty()) "" else "EMIS " + detail(6))
        if (on(items[2])) add(if (detail(2).isEmpty()) "" else "Markaz " + detail(2), detail(3), detail(4))
        if (on(items[3])) add(detail(7))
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
            if (on(items[4])) lines += String.format(Locale.US, "%.6f, %.6f", l.latitude, l.longitude)
            add(if (on(items[5])) String.format(Locale.US, "Accuracy %.0f m", l.accuracy) else "",
                if (on(items[6]) && l.hasAltitude()) String.format(Locale.US, "Altitude %.0f m", l.altitude) else "",
                flag)
        }
        if (on(items[7])) lines += SimpleDateFormat("dd-MM-yyyy HH:mm:ss z", Locale.US).format(at)
        if (lines.isEmpty()) return
        var size = minOf(w, h) / listOf(44f, 34f, 26f)[prefs.getInt("size", 1)]
        paint.textSize = size
        val widest = lines.maxOf { paint.measureText(it) }
        if (widest > w - 2 * size) size *= (w - 2 * size) / widest
        paint.textSize = size
        val height = size * (lines.size * 1.4f + 0.8f)
        val y = if (prefs.getBoolean("top", false)) 0f else h - height
        if (on(items[8])) {
            paint.color = 0x99000000.toInt()
            c.drawRect(0f, y, w, y + height, paint)
        } else paint.setShadowLayer(size / 8, 0f, 0f, Color.BLACK)
        paint.color = Color.WHITE
        lines.forEachIndexed { i, t -> c.drawText(t, size, y + size * (i * 1.4f + 1.4f), paint) }
    }

    private fun settings() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 10, 40, 10) }
        fun check(label: String, value: Boolean) =
            CheckBox(this).apply { text = label; isChecked = value; box.addView(this) }
        val shows = items.map { check(it, on(it)) }
        val top = check("Stamp at top", prefs.getBoolean("top", false))
        val size = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("Small text", "Medium text", "Large text"))
            setSelection(prefs.getInt("size", 1))
            box.addView(this)
        }
        val inputs = fields.mapIndexed { i, f ->
            EditText(this).apply { hint = f.first; setText(detail(i)); setSingleLine(); box.addView(this) }
        }
        android.app.AlertDialog.Builder(this).setTitle("Settings")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Save") { _, _ ->
                prefs.edit().apply {
                    items.forEachIndexed { i, n -> putBoolean("show_$n", shows[i].isChecked) }
                    putBoolean("top", top.isChecked)
                    putInt("size", size.selectedItemPosition)
                    fields.forEachIndexed { i, f -> putString(f.first, inputs[i].text.toString()) }
                }.apply()
            }.setNegativeButton("Cancel", null).show()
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
        val items = if (id == null) arrayOf("Start visit", "Export visit log")
            else arrayOf("Add observation", "Add finding", "Add follow-up", "Complete visit", "Export visit log")
        android.app.AlertDialog.Builder(this).setTitle(id ?: "Inspection visit").setItems(items) { _, i ->
            when (val item = items[i]) {
                "Export visit log" -> exportCsv(true)
                "Start visit" -> ask("Visit title and purpose") { title ->
                    val new = "V_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                    prefs.edit().putString("active", new).apply()
                    log(new, "started", title)
                    fields.indices.forEach { if (detail(it).isNotEmpty()) log(new, fields[it].first, detail(it)) }
                    visitButton.setColorFilter(orange)
                }
                "Complete visit" -> {
                    log(id, "completed", "")
                    prefs.edit().remove("active").apply()
                    visitButton.clearColorFilter()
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

    private fun canSave() = Build.VERSION.SDK_INT >= 29 || granted(WRITE_EXTERNAL_STORAGE)

    private fun takePhoto() {
        if (effect == null || !canSave()) return toast("Camera or storage is not ready")
        val l = fix?.let { Location(it) }
        val at = Date()
        val visit = activeVisit()
        camera.takePicture(worker, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                try { save(image, l, at, visit) }
                catch (e: Exception) { toast("Photo failed: ${e.message}") }
                catch (e: OutOfMemoryError) { toast("Not enough memory to stamp the photo") }
                finally { image.close() }
            }
            override fun onError(e: ImageCaptureException) = toast("Photo failed: ${e.message}")
        })
    }

    private fun write(name: String, folder: String, bytes: ByteArray) {
        val v = values("image/jpeg", folder).apply { put(MediaStore.MediaColumns.DISPLAY_NAME, name) }
        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)!!
        contentResolver.openOutputStream(uri)!!.use { it.write(bytes) }
    }

    private fun hash(b: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    private fun save(image: ImageProxy, l: Location?, at: Date, visit: String?) {
        val buffer = image.planes[0].buffer
        val original = ByteArray(buffer.remaining()).also { buffer.get(it) }
        val id = "GP_" + SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(at)
        write("${id}_original.jpg", "Pictures", original)

        var full = BitmapFactory.decodeByteArray(original, 0, original.size)!!
        val r = image.cropRect
        full = Bitmap.createBitmap(full, r.left, r.top, r.width(), r.height(),
            Matrix().apply { postRotate(image.imageInfo.rotationDegrees.toFloat()) }, true)
        val copy = full.copy(Bitmap.Config.ARGB_8888, true)
        stamp(Canvas(copy), copy.width.toFloat(), copy.height.toFloat(), l, at)
        val out = java.io.ByteArrayOutputStream()
        copy.compress(Bitmap.CompressFormat.JPEG, 92, out)
        val stamped = out.toByteArray()
        write("${id}_stamped.jpg", "Pictures", stamped)

        if (!records.exists()) records.writeText("id,time,latitude,longitude,accuracy_m,provider," +
            fields.joinToString(",") { it.first } + ",original_sha256,stamped_sha256\n")
        val row = listOf(id, at.toString(), l?.latitude, l?.longitude, l?.accuracy, l?.provider) +
            fields.indices.map { detail(it) } + listOf(hash(original), hash(stamped))
        records.appendText(row.joinToString(",") { "\"" + (it?.toString() ?: "").replace("\"", "\"\"") + "\"" } + "\n")
        log(visit, "photo", id)
        toast("Photo and original saved")
    }

    @SuppressLint("MissingPermission")
    private fun toggleVideo() {
        recording?.let { it.stop(); return }
        if (effect == null || !canSave()) return toast("Camera or storage is not ready")
        val v = values("video/mp4", "Movies")
        val out = MediaStoreOutputOptions.Builder(contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            .setContentValues(v).build()
        val visit = activeVisit()
        try {
            recording = camera.startRecording(out, AudioConfig.create(granted(RECORD_AUDIO)),
                ContextCompat.getMainExecutor(this)) { event ->
                if (event is VideoRecordEvent.Finalize) {
                    recording = null
                    videoButton.setImageResource(R.drawable.btn_record)
                    if (!event.hasError()) log(visit, "video", v.getAsString(MediaStore.MediaColumns.DISPLAY_NAME))
                    toast(if (event.hasError()) "Video ended with error ${event.error}" else "Video saved")
                }
            }
            videoButton.setImageResource(R.drawable.btn_stop)
        } catch (e: Exception) { toast("Recording failed: ${e.message}") }
    }

    @SuppressLint("MissingPermission")
    override fun onResume() {
        super.onResume()
        val manager = (getSystemService(LOCATION_SERVICE) as LocationManager)
        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            try { if (p in manager.allProviders) manager.requestLocationUpdates(p, 1000L, 0f, this) }
            catch (_: SecurityException) { }
        }
    }

    override fun onPause() {
        (getSystemService(LOCATION_SERVICE) as LocationManager).removeUpdates(this)
        super.onPause()
    }

    override fun onDestroy() {
        effect?.close()
        drawThread.quitSafely()
        worker.shutdown()
        super.onDestroy()
    }

    override fun onLocationChanged(l: Location) {
        val old = fix
        if (old == null || l.provider == LocationManager.GPS_PROVIDER || l.accuracy <= old.accuracy ||
            l.elapsedRealtimeNanos - old.elapsedRealtimeNanos > 10_000_000_000L) fix = l
    }
    // Android 10 and older call these, so they must exist
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}
    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

    private fun toast(s: String) = runOnUiThread { Toast.makeText(this, s, Toast.LENGTH_SHORT).show() }
}
