package pk.waqas.gpscamera

import android.graphics.Color
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView

// Animations only decorate events that already happened; nothing waits for them.

internal fun MainActivity.animationsOn() = prefs.getBoolean("animations", true) &&
    Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f

internal fun MainActivity.pressFx(view: View) {
    view.setOnTouchListener { v, e ->
        val scale = when (e.action) {
            MotionEvent.ACTION_DOWN -> if (animationsOn()) 0.88f else 1f
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> 1f
            else -> null
        }
        if (scale != null) v.animate().scaleX(scale).scaleY(scale).setDuration(90).start()
        false
    }
}

internal fun MainActivity.spinFx(view: View) {
    if (animationsOn()) view.animate().rotationBy(180f).setDuration(300).start()
}

// One blink per GPS/recording tick, so nothing keeps running in the background
internal fun MainActivity.blinkFx(view: View, on: Boolean) {
    view.animate().cancel()
    view.alpha = 1f
    if (on && animationsOn()) view.animate().alpha(0.25f).setDuration(450)
        .withEndAction { view.animate().alpha(1f).setDuration(450).start() }.start()
}

private fun MainActivity.overlay(view: View, size: Int, hold: Long) {
    val root = findViewById<ViewGroup>(android.R.id.content)
    root.addView(view, FrameLayout.LayoutParams(size, size, Gravity.CENTER))
    view.animate().alpha(0f).setStartDelay(hold).setDuration(220)
        .withEndAction { root.removeView(view) }.start()
}

internal fun MainActivity.flashFx() = runOnUiThread {
    if (animationsOn()) overlay(View(this).apply { setBackgroundColor(Color.WHITE); alpha = 0.8f }, -1, 40)
}

internal fun MainActivity.savedFx() = runOnUiThread {
    if (animationsOn()) overlay(TextView(this).apply {
        text = "✓"; textSize = 72f; gravity = Gravity.CENTER; setTextColor(Color.GREEN)
        setShadowLayer(12f, 0f, 0f, Color.BLACK)
        scaleX = 0.4f; scaleY = 0.4f; animate().scaleX(1f).scaleY(1f)
    }, -2, 450)
}
