package pk.waqas.gpscamera

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.View

// Horizon line. The sensor runs only while the line is on screen.
class LevelView(context: Context) : View(context), SensorEventListener {
    private val sensors = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 3 * resources.displayMetrics.density }
    private var angle = 0f
    private var flat = true

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        listen(isVisible)
    }

    // Android 6 and older do not call onVisibilityAggregated
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        listen(visibility == VISIBLE && isShown)
    }

    override fun onVisibilityChanged(changed: View, visibility: Int) {
        super.onVisibilityChanged(changed, visibility)
        if (isAttachedToWindow) listen(isShown)
    }

    override fun onDetachedFromWindow() { listen(false); super.onDetachedFromWindow() }

    private fun listen(on: Boolean) {
        sensors.unregisterListener(this)
        if (on) sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
            sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
    }

    override fun onSensorChanged(e: SensorEvent) {
        val x = e.values[0]; val y = e.values[1]
        flat = Math.hypot(x.toDouble(), y.toDouble()) < 3
        angle = Math.toDegrees(Math.atan2(x.toDouble(), y.toDouble())).toFloat()
        invalidate()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    override fun onDraw(c: Canvas) {
        if (flat) return
        paint.color = if (Math.abs(angle) < 1.5f) Color.GREEN else Color.WHITE
        c.rotate(angle, width / 2f, height / 2f)
        c.drawLine(width * 0.3f, height / 2f, width * 0.7f, height / 2f, paint)
    }
}
