package pk.waqas.gpscamera

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.GestureDetector
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout

// Vertical brightness line with a sun knob; hides 3 seconds after the last touch
private class ExposureBar(context: Context, val low: Int, val high: Int, start: Int, val set: (Int) -> Unit) : View(context) {
    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 3 * dp; strokeCap = Paint.Cap.ROUND; setShadowLayer(3 * dp, 0f, 0f, Color.BLACK)
    }
    private var value = start.toFloat()
    private var lastY = 0f
    private val hide = Runnable { (parent as? FrameLayout)?.removeView(this) }

    init { setLayerType(LAYER_TYPE_SOFTWARE, null); wait3() }

    fun wait3() { removeCallbacks(hide); postDelayed(hide, 3000) }
    fun hold() = removeCallbacks(hide)

    // Dragging up brightens
    fun drag(dy: Float) {
        val before = Math.round(value)
        value = (value - dy / (220 * dp) * (high - low)).coerceIn(low.toFloat(), high.toFloat())
        if (Math.round(value) != before) set(Math.round(value))
        invalidate()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> hold()
            MotionEvent.ACTION_MOVE -> drag(e.y - lastY)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> wait3()
        }
        lastY = e.y
        return true
    }

    override fun onDraw(c: Canvas) {
        val x = width / 2f; val top = 18 * dp; val bottom = height - 18 * dp
        val y = bottom - (value - low) / (high - low) * (bottom - top)
        paint.color = Color.WHITE; c.drawLine(x, top, x, bottom, paint)
        paint.color = 0xFFFF8A00.toInt(); c.drawCircle(x, y, 9 * dp, paint)
        for (i in 0 until 8) {
            val a = i * Math.PI / 4
            val cos = Math.cos(a).toFloat(); val sin = Math.sin(a).toFloat()
            c.drawLine(x + cos * 12 * dp, y + sin * 12 * dp, x + cos * 16 * dp, y + sin * 16 * dp, paint)
        }
    }
}

// Stamp taps go to the editor; holding anywhere else opens the brightness line
internal fun MainActivity.previewTouches(preview: View) {
    var bar: ExposureBar? = null
    var holding = false
    var lastY = 0f
    val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
        override fun onLongPress(e: MotionEvent) {
            val state = camera.cameraInfo?.exposureState
            if (state == null || !state.isExposureCompensationSupported) {
                toast(t("This camera cannot change exposure", "اس کیمرے میں روشنی نہیں بدلتی")); return
            }
            bar?.let { previewArea.removeView(it) }
            val range = state.exposureCompensationRange
            val made = ExposureBar(this@previewTouches, range.lower, range.upper, state.exposureCompensationIndex) {
                camera.cameraControl?.setExposureCompensationIndex(it)
            }
            val dp = resources.displayMetrics.density
            previewArea.addView(made, FrameLayout.LayoutParams((56 * dp).toInt(), (260 * dp).toInt(), Gravity.END or Gravity.CENTER_VERTICAL))
            made.hold(); bar = made; holding = true; lastY = e.y
            preview.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
    })
    preview.setOnTouchListener { v, e ->
        if (holding) {
            when (e.actionMasked) {
                MotionEvent.ACTION_MOVE -> { bar?.drag(e.y - lastY); lastY = e.y }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { holding = false; bar?.wait3() }
            }
            detector.onTouchEvent(e)
            true
        } else if (touchText(v, e)) true
        else { detector.onTouchEvent(e); false }
    }
}
