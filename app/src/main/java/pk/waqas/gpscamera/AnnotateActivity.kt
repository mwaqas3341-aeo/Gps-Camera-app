package pk.waqas.gpscamera

import android.app.AlertDialog
import android.content.ContentValues
import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

// Draws lines, arrows, measurements, circles and text on a copy of a photo
class AnnotateActivity : ComponentActivity() {
    private class Mark(val tool: Int, val points: MutableList<PointF>, var text: String = "")

    private var picture: Bitmap? = null
    private val marks = mutableListOf<Mark>()
    private var tool = 0
    private lateinit var board: View
    private val pick = registerForActivityResult(ActivityResultContracts.GetContent()) { open(it) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        board = Board(this)
        fun row(names: List<String>, action: (Int) -> Unit) = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = GradientDrawable().apply {
                setColor(withAlpha(Color.BLACK, 200)); cornerRadius = dp(16).toFloat()
            }
            names.forEachIndexed { i, n ->
                addView(Button(this@AnnotateActivity).apply {
                    text = n; textSize = 12f; isAllCaps = false
                    setTextColor(Color.WHITE)
                    background = GradientDrawable().apply {
                        setColor(withAlpha(Color.WHITE, 24)); cornerRadius = dp(10).toFloat()
                    }
                    setPadding(dp(10), dp(10), dp(10), dp(10))
                    setOnClickListener { action(i) }
                }, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(4), 0, dp(4), 0) })
            }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(Color.BLACK)
            addView(board, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(row(listOf("Pen", "Arrow", "Measure", "Circle", "Text")) { tool = it })
            addView(row(listOf("Open", "Undo", "Save copy")) {
                when (it) {
                    0 -> pick.launch("image/*")
                    1 -> { if (marks.isNotEmpty()) marks.removeAt(marks.lastIndex); board.invalidate() }
                    else -> save()
                }
            })
        })
        if (state == null) pick.launch("image/*")
    }

    private fun open(uri: Uri?) {
        if (uri == null) return
        try {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, o) }
            o.inSampleSize = 1
            while (maxOf(o.outWidth, o.outHeight) / o.inSampleSize > 2600) o.inSampleSize *= 2
            o.inJustDecodeBounds = false
            var b = contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, o) }!!
            var turn = 0
            if (Build.VERSION.SDK_INT >= 24) contentResolver.openInputStream(uri)!!.use {
                turn = when (android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) {
                    6 -> 90; 3 -> 180; 8 -> 270; else -> 0
                }
            }
            if (turn != 0) b = Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(turn.toFloat()) }, true)
            picture = b; marks.clear(); board.invalidate()
        } catch (e: Throwable) { toast(tr("Cannot open this picture")) }
    }

    private fun draw(c: Canvas, size: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFF5722.toInt(); strokeWidth = size / 180; style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND; textSize = size / 25
        }
        val fill = Paint(p).apply { style = Paint.Style.FILL; setShadowLayer(size / 200, 0f, 0f, Color.BLACK) }
        fun head(from: PointF, to: PointF) {
            val angle = atan2(to.y - from.y, to.x - from.x)
            for (side in listOf(2.6f, -2.6f))
                c.drawLine(to.x, to.y, to.x + size / 30 * cos(angle + side), to.y + size / 30 * sin(angle + side), p)
        }
        for (m in marks) {
            val a = m.points.first(); val b = m.points.last()
            when (m.tool) {
                0 -> m.points.zipWithNext().forEach { c.drawLine(it.first.x, it.first.y, it.second.x, it.second.y, p) }
                1, 2 -> {
                    c.drawLine(a.x, a.y, b.x, b.y, p); head(a, b)
                    if (m.tool == 2) { head(b, a); c.drawText(m.text, (a.x + b.x) / 2 + p.strokeWidth * 2, (a.y + b.y) / 2, fill) }
                }
                3 -> c.drawCircle(a.x, a.y, hypot(b.x - a.x, b.y - a.y), p)
                else -> c.drawText(m.text, a.x, a.y, fill)
            }
        }
    }

    private fun ask(title: String, done: (String) -> Unit) {
        val input = EditText(this)
        AlertDialog.Builder(this).setTitle(title).setView(input)
            .setPositiveButton("OK") { _, _ -> done(input.text.toString()); board.invalidate() }.show()
    }

    private inner class Board(context: Context) : View(context) {
        private val fit = Matrix()
        override fun onDraw(c: Canvas) {
            val b = picture ?: return
            fit.setRectToRect(RectF(0f, 0f, b.width.toFloat(), b.height.toFloat()),
                RectF(0f, 0f, width.toFloat(), height.toFloat()), Matrix.ScaleToFit.CENTER)
            c.concat(fit)
            c.drawBitmap(b, 0f, 0f, null)
            draw(c, minOf(b.width, b.height).toFloat())
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (picture == null) return false
            val back = Matrix().also { fit.invert(it) }
            val xy = floatArrayOf(e.x, e.y).also { back.mapPoints(it) }
            val at = PointF(xy[0], xy[1])
            when (e.action) {
                MotionEvent.ACTION_DOWN -> marks.add(Mark(tool, mutableListOf(at)))
                MotionEvent.ACTION_MOVE -> marks.lastOrNull()?.points?.add(at)
                MotionEvent.ACTION_UP -> marks.lastOrNull()?.let { m ->
                    if (m.tool == 2) ask("Measurement (e.g. 115 cm)") { m.text = it }
                    if (m.tool == 4) ask("Text") { m.text = it }
                }
            }
            invalidate()
            return true
        }
    }

    private fun save() {
        val b = picture ?: return toast(tr("Open a photo first"))
        try {
            val copy = b.copy(Bitmap.Config.ARGB_8888, true)
            draw(Canvas(copy), minOf(b.width, b.height).toFloat())
            val v = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "GP_${System.currentTimeMillis()}-annotated.jpg")
                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                if (Build.VERSION.SDK_INT >= 29) put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/GPS Camera")
                else {
                    val dir = java.io.File(android.os.Environment.getExternalStoragePublicDirectory("Pictures"), "GPS Camera").apply { mkdirs() }
                    @Suppress("DEPRECATION")
                    put(MediaStore.MediaColumns.DATA, java.io.File(dir, getAsString(MediaStore.MediaColumns.DISPLAY_NAME)).absolutePath)
                }
            }
            val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)!!
            contentResolver.openOutputStream(uri)!!.use { copy.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            toast(tr("Saved as a new copy"))
        } catch (e: Throwable) { toast("Save failed: ${e.message}") }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}
