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

@SuppressLint("MissingPermission")
internal fun MainActivity.toggleVideo() {
    recording?.let { it.stop(); return }
    if (effect == null || !canSave()) return toast(tr("Camera or storage is not ready"))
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
                if (!event.hasError()) hashVideo(event.outputResults.outputUri)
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
                if (!event.hasError()) savedFx()
                toast(if (event.hasError()) "Video ended with error ${event.error}" else "Video saved")
            }
        }
        trackId = videoId
        fix?.let { track(it) }
        elapsed = 0; paused = false
    } catch (e: Exception) { cleanVideo = false; toast("Recording failed: ${e.message}") }
}

// Hashes the saved video in the background, for proof that it was not changed
internal fun MainActivity.hashVideo(uri: android.net.Uri) {
    val app = applicationContext
    Thread {
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            app.contentResolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(65536)
                while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
                val hex = digest.digest().joinToString("") { "%02x".format(it) }
                java.io.File(app.filesDir, "video_hashes.csv").appendText("${uri.lastPathSegment},${java.util.Date()},$hex\n")
            }
        } catch (e: Exception) { android.util.Log.w("GpsCamera", "Video hash failed", e) }
    }.start()
}
