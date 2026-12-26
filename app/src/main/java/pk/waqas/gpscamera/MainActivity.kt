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

class MainActivity : ComponentActivity(), LocationListener {
    private lateinit var camera: LifecycleCameraController
    private lateinit var videoButton: Button
    private var recording: Recording? = null
    private var effect: OverlayEffect? = null
    @Volatile private var fix: Location? = null
    private val drawThread = HandlerThread("stamp").apply { start() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val ask = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { start() }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        camera = LifecycleCameraController(this)
        val preview = PreviewView(this)
        preview.scaleType = PreviewView.ScaleType.FIT_CENTER
        preview.controller = camera
        val photoButton = Button(this).apply { text = "Photo"; setOnClickListener { takePhoto() } }
        videoButton = Button(this).apply { text = "Record"; setOnClickListener { toggleVideo() } }
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER; addView(photoButton); addView(videoButton) }
        setContentView(FrameLayout(this).apply {
            fitsSystemWindows = true
            setBackgroundColor(Color.BLACK)
            addView(preview)
            addView(bar, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        })
        val wanted = mutableListOf(CAMERA, RECORD_AUDIO, ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT <= 28) wanted += WRITE_EXTERNAL_STORAGE
        ask.launch(wanted.toTypedArray())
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
                    CameraEffect.PREVIEW or CameraEffect.VIDEO_CAPTURE or CameraEffect.IMAGE_CAPTURE,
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

    private fun stamp(c: Canvas, w: Float, h: Float) {
        val size = minOf(w, h) / 30f
        val time = SimpleDateFormat("dd-MM-yyyy HH:mm:ss", Locale.US).format(Date())
        val l = fix
        val lines = if (l == null) listOf("NO GPS FIX", time) else {
            val age = (SystemClock.elapsedRealtimeNanos() - l.elapsedRealtimeNanos) / 1_000_000_000
            @Suppress("DEPRECATION") val mock = l.isFromMockProvider
            val flag = when {
                mock -> "  MOCK LOCATION"
                age > 15 -> "  OLD FIX ${age}s"
                !l.hasAccuracy() || l.accuracy > 30 -> "  WEAK"
                else -> ""
            }
            listOf(String.format(Locale.US, "%.6f, %.6f", l.latitude, l.longitude),
                String.format(Locale.US, "Accuracy %.0f m", l.accuracy) + flag, time)
        }
        paint.color = 0x99000000.toInt()
        c.drawRect(0f, h - size * (lines.size * 1.4f + 0.8f), w, h, paint)
        paint.color = Color.WHITE
        paint.textSize = size
        lines.forEachIndexed { i, s -> c.drawText(s, size, h - size * ((lines.size - 1 - i) * 1.4f + 0.8f), paint) }
    }

    private fun values(mime: String, folder: String) = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, "GPS_" + System.currentTimeMillis())
        put(MediaStore.MediaColumns.MIME_TYPE, mime)
        if (Build.VERSION.SDK_INT >= 29) put(MediaStore.MediaColumns.RELATIVE_PATH, "$folder/GpsCamera")
    }

    private fun canSave() = Build.VERSION.SDK_INT >= 29 || granted(WRITE_EXTERNAL_STORAGE)

    private fun takePhoto() {
        if (effect == null || !canSave()) return toast("Camera or storage is not ready")
        val out = ImageCapture.OutputFileOptions.Builder(contentResolver,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values("image/jpeg", "Pictures")).build()
        camera.takePicture(out, ContextCompat.getMainExecutor(this), object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(r: ImageCapture.OutputFileResults) = toast("Photo saved")
            override fun onError(e: ImageCaptureException) = toast("Photo failed: ${e.message}")
        })
    }

    @SuppressLint("MissingPermission")
    private fun toggleVideo() {
        recording?.let { it.stop(); return }
        if (effect == null || !canSave()) return toast("Camera or storage is not ready")
        val out = MediaStoreOutputOptions.Builder(contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            .setContentValues(values("video/mp4", "Movies")).build()
        try {
            recording = camera.startRecording(out, AudioConfig.create(granted(RECORD_AUDIO)),
                ContextCompat.getMainExecutor(this)) { event ->
                if (event is VideoRecordEvent.Finalize) {
                    recording = null
                    videoButton.text = "Record"
                    toast(if (event.hasError()) "Video ended with error ${event.error}" else "Video saved")
                }
            }
            videoButton.text = "Stop"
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
