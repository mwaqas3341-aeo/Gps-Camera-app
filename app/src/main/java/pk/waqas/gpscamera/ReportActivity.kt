package pk.waqas.gpscamera

import android.content.ContentUris
import android.content.Intent
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.concurrent.thread

// Builds a PDF report or a KMZ file from the photo records, saves it where chosen, then opens it
class ReportActivity : ComponentActivity() {
    private val pdf get() = intent.getStringExtra("kind") == "pdf"
    private val mime get() = if (pdf) "application/pdf" else "application/vnd.google-earth.kmz"

    private val pdfSave = registerForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { save(it) }
    private val kmzSave = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.google-earth.kmz")) { save(it) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (Records.load(this).isEmpty()) { toast(tr("No photo records yet")); finish(); return }
        if (state == null) if (pdf) pdfSave.launch("gps_camera_report.pdf") else kmzSave.launch("gps_camera_places.kmz")
    }

    private fun save(uri: Uri?) {
        if (uri == null) return finish()
        toast(tr("Creating file…"))
        thread {
            var ok = false
            try {
                contentResolver.openOutputStream(uri)!!.use { if (pdf) report(it) else kmz(it) }
                ok = true
            } catch (e: Throwable) { runOnUiThread { toast("Failed: ${e.message}") } }
            runOnUiThread {
                if (ok) try {
                    startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                } catch (e: Exception) { toast(tr("Saved, but no app can open it")) }
                finish()
            }
        }
    }

    private fun photo(id: String): Bitmap? = try {
        val base = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        contentResolver.query(base, arrayOf("_id"), "_display_name LIKE ?", arrayOf("${id}_stamped%"), null)?.use {
            if (!it.moveToFirst()) null else contentResolver
                .openInputStream(ContentUris.withAppendedId(base, it.getLong(0)))?.use { input ->
                    BitmapFactory.decodeStream(input, null, BitmapFactory.Options().apply {
                        inSampleSize = 4; inPreferredConfig = Bitmap.Config.RGB_565 })
                }
        }
    } catch (e: Exception) { null }

    private fun report(out: OutputStream) {
        val doc = PdfDocument()
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10f; color = Color.BLACK }
        val shots = Records.load(this).values.sortedByDescending { it.id }
            .asSequence().mapNotNull { s -> photo(s.id)?.let { s to it } }.take(60).iterator()
        var number = 0
        do {
            val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, ++number).create())
            val c = page.canvas
            text.textSize = 15f; c.drawText("GPS Camera report", 40f, 40f, text); text.textSize = 10f
            var slot = 0
            while (slot < 3 && shots.hasNext()) {
                val (s, b) = shots.next()
                val top = 60f + slot * 255
                val scale = minOf(250f / b.width, 240f / b.height)
                c.drawBitmap(b, null, RectF(40f, top, 40f + b.width * scale, top + b.height * scale), null)
                val time = s.id.drop(3).let {
                    if (it.length < 15) it else "${it.substring(6, 8)}-${it.substring(4, 6)}-${it.take(4)} ${it.substring(9, 11)}:${it.substring(11, 13)}"
                }
                val lines = listOf("Date" to time, "Project" to s.project, "Notes" to s.notes,
                    "Site" to s.school, "Reference" to s.emis, "Latitude" to s.lat?.toString().orEmpty(),
                    "Longitude" to s.lon?.toString().orEmpty(), "Accuracy (m)" to s.accuracy, "Visit" to s.visit)
                    .filter { it.second.isNotEmpty() }.flatMap { "${it.first}: ${it.second}".chunked(45) }
                lines.take(17).forEachIndexed { i, l -> c.drawText(l, 305f, top + 12 + i * 14, text) }
                b.recycle()
                slot++
            }
            if (number == 1 && slot == 0) c.drawText("No photos found on this phone.", 40f, 80f, text)
            doc.finishPage(page)
        } while (shots.hasNext())
        try { doc.writeTo(out) } finally { doc.close() }
    }

    private fun kmz(out: OutputStream) {
        fun x(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        val places = Records.load(this).values.filter { it.lat != null && it.lon != null }.joinToString("") {
            val about = listOf(it.project, it.notes, it.school, "Accuracy ${it.accuracy} m")
                .filter { t -> t.isNotEmpty() }.joinToString("\n")
            "<Placemark><name>${x(it.id)}</name><description>${x(about)}</description>" +
                "<Point><coordinates>${it.lon},${it.lat}</coordinates></Point></Placemark>\n"
        }
        ZipOutputStream(out).use {
            it.putNextEntry(ZipEntry("doc.kml"))
            it.write("""<?xml version="1.0" encoding="UTF-8"?><kml xmlns="http://www.opengis.net/kml/2.2"><Document>$places</Document></kml>""".toByteArray())
            it.closeEntry()
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}
