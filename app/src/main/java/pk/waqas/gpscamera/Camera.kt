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

internal fun MainActivity.shoot() {
    if (countdown != null || capturing) return
    inBurst = false
    if (!poor(fix)) return count(seconds)
    android.app.AlertDialog.Builder(this)
        .setTitle(t("Poor or no GPS", "جی پی ایس کمزور ہے"))
        .setMessage(t("Wait for a better location, or take the photo now?", "بہتر مقام کا انتظار کریں یا ابھی تصویر لیں؟"))
        .setPositiveButton(t("Take anyway", "ابھی لیں")) { _, _ -> count(seconds) }
        .setNegativeButton(t("Wait", "انتظار")) { _, _ -> tag = null }.show()
}

internal fun MainActivity.count(left: Int) {
    if (left == 0) { countdown = null; bigCount.visibility = android.view.View.GONE; takePhoto(); return }
    val next = Runnable { count(left - 1) }
    countdown = next
    bigCount.text = "$left"
    bigCount.visibility = android.view.View.VISIBLE
    status.postDelayed(next, 1000)
}

internal fun MainActivity.start() {
    if (!granted(CAMERA)) return toast(tr("Camera permission is needed"))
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

internal fun MainActivity.flip() {
    if (effect == null || recording != null) return
    val next = if (camera.cameraSelector == CameraSelector.DEFAULT_BACK_CAMERA)
        CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
    if (camera.hasCamera(next)) { camera.cameraSelector = next; torch = false; torchButton?.clearColorFilter() }
}

internal fun MainActivity.values(mime: String, folder: String) = ContentValues().apply {
    put(MediaStore.MediaColumns.DISPLAY_NAME, "GPS_" + System.currentTimeMillis())
    put(MediaStore.MediaColumns.MIME_TYPE, mime)
    if (Build.VERSION.SDK_INT >= 29) put(MediaStore.MediaColumns.RELATIVE_PATH, "$folder/GPS Camera")
}

// Android 9 and older ignore RELATIVE_PATH, so give the full file path
internal fun MainActivity.place(v: ContentValues, folder: String) {
    if (Build.VERSION.SDK_INT >= 29) return
    val dir = File(Environment.getExternalStoragePublicDirectory(folder), "GPS Camera").apply { mkdirs() }
    @Suppress("DEPRECATION")
    v.put(MediaStore.MediaColumns.DATA, File(dir, v.getAsString(MediaStore.MediaColumns.DISPLAY_NAME)).absolutePath)
}

internal fun MainActivity.canSave() = Build.VERSION.SDK_INT >= 29 || granted(WRITE_EXTERNAL_STORAGE)

internal fun MainActivity.takePhoto() {
    if (effect == null || !canSave()) return toast(tr("Camera or storage is not ready"))
    val l = fix?.let { Location(it) }
    val at = Date()
    val visit = activeVisit()
    val mark = tag
    tag = null
    warnLowStorage()
    if (prefs.getBoolean("sound", true)) shutter.play(android.media.MediaActionSound.SHUTTER_CLICK)
    window.decorView.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
    capturing = true
    irisFx()
    camera.takePicture(worker, object : ImageCapture.OnImageCapturedCallback() {
        override fun onCaptureSuccess(image: ImageProxy) {
            flashFx()
            try { save(image, l, at, visit, mark) }
            catch (e: Exception) { toast("Photo failed: ${e.message}") }
            catch (e: OutOfMemoryError) { toast(tr("Not enough memory to stamp the photo")) }
            finally {
                image.close(); capturing = false
                runOnUiThread { if (burstLeft > 0 && !isFinishing) { burstLeft--; takePhoto() } }
            }
        }
        override fun onError(e: ImageCaptureException) { capturing = false; burstLeft = 0; toast("Photo failed: ${e.message}") }
    })
}

internal fun MainActivity.write(name: String, folder: String, bytes: ByteArray): android.net.Uri {
    val v = values("image/jpeg", folder).apply { put(MediaStore.MediaColumns.DISPLAY_NAME, name) }
    place(v, folder)
    val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)!!
    contentResolver.openOutputStream(uri)!!.use { it.write(bytes) }
    prefs.edit().putString("last", uri.toString()).putBoolean("last_video", false).apply()
    return uri
}

internal fun MainActivity.hash(b: ByteArray) =
    MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

@Synchronized
internal fun MainActivity.record(id: String, at: Date, l: Location?, originalHash: String, stampedHash: String) {
    if (!records.exists()) records.writeText("id,time,latitude,longitude,accuracy_m,provider," +
        fieldLabels.joinToString(",") + ",original_sha256,stamped_sha256,project,notes\n")
    else if (!records.useLines { it.first() }.endsWith(",project,notes")) {
        val all = records.readText()
        records.writeText(all.substringBefore("\n") + ",project,notes\n" + all.substringAfter("\n"))
    }
    records.appendText(csvRow(listOf(id, at.toString(), l?.latitude, l?.longitude, l?.accuracy, l?.provider) +
        fields.indices.map { detail(it) } + listOf(originalHash, stampedHash, prefs.getString("project", ""), prefs.getString("notes", ""))))
}

internal fun MainActivity.save(image: ImageProxy, l: Location?, at: Date, visit: String?, mark: String?) {
    val buffer = image.planes[0].buffer
    val original = ByteArray(buffer.remaining()).also { buffer.get(it) }
    val id = "GP_" + SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(at)
    val keep = prefs.getBoolean("keep_original", true)
    val originalUri = if (keep) write("${id}_original${suffix()}.jpg", "Pictures", original) else null

    var full = BitmapFactory.decodeByteArray(original, 0, original.size)!!
    val r = image.cropRect
    full = Bitmap.createBitmap(full, r.left, r.top, r.width(), r.height(),
        Matrix().apply { postRotate(image.imageInfo.rotationDegrees.toFloat()) }, true)
    val copy = full.copy(Bitmap.Config.ARGB_8888, true)
    stamp(Canvas(copy), copy.width.toFloat(), copy.height.toFloat(), l, at)
    val out = java.io.ByteArrayOutputStream()
    copy.compress(Bitmap.CompressFormat.JPEG, listOf(100, 95, 85, 70)[prefs.getInt("jpeg", 1)], out)
    val stamped = out.toByteArray()
    val stampedUri = write("${id}_stamped${suffix()}.jpg", "Pictures", stamped)

    record(id, at, l, if (keep) hash(original) else "", hash(stamped))
    log(visit, "photo", id)
    showLast()
    if (mark != null) log(visit, mark, id)
    savedFx()
    toast(if (keep) "Photo and original saved" else "Photo saved")
    if (!inBurst) review(copy, listOfNotNull(stampedUri, originalUri))
}

// The photo is already saved; this lets the user share, keep or remove it straight away
internal fun MainActivity.review(photo: Bitmap, saved: List<android.net.Uri>) {
    val ctx = this
    val scale = 800f / maxOf(photo.width, photo.height)
    val small = Bitmap.createScaledBitmap(photo,
        (photo.width * scale).toInt().coerceAtLeast(1), (photo.height * scale).toInt().coerceAtLeast(1), true)
    runOnUiThread {
        if (ctx.isFinishing || ctx.isDestroyed) return@runOnUiThread
        val view = android.widget.ScrollView(ctx).apply {
            isFillViewport = true
            addView(android.widget.ImageView(ctx).apply {
                setImageBitmap(small)
                scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                background = cardBackground(8)
                setPadding(dp(12), dp(12), dp(12), dp(12))
            })
        }
        val stamped = saved.firstOrNull()
        val builder = android.app.AlertDialog.Builder(this).setView(view)
            .setPositiveButton(t("Keep", "رکھیں"), null)
            .setNegativeButton(t("Delete and retake", "حذف کر کے دوبارہ لیں")) { _, _ ->
                try {
                    saved.forEach { contentResolver.delete(it, null, null) }
                    audit("photo deleted after review")
                    prefs.edit().remove("last").apply()
                    showLast()
                } catch (e: Exception) { toast("Delete failed: ${e.message}") }
            }
        if (stamped != null) {
            builder.setNeutralButton(t("Share", "شیئر")) { _, _ ->
                try {
                    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "image/jpeg"
                        putExtra(android.content.Intent.EXTRA_STREAM, stamped)
                        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(android.content.Intent.createChooser(send, t("Share photo", "تصویر شیئر کریں")))
                } catch (e: Exception) { toast("Share failed: ${e.message}") }
            }
        }
        builder.show()
    }
}
