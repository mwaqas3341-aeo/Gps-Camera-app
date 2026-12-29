package pk.waqas.gpscamera

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout

// Gallery grows, the map pin drops, the gear turns; then the screen opens
internal fun MainActivity.tabFx(tab: ViewGroup, image: Int, action: () -> Unit) {
    val icon = tab.getChildAt(0)
    if (!animationsOn() || image == R.drawable.ic_camera) { action(); return }
    tab.isEnabled = false
    val dp = resources.displayMetrics.density
    when (image) {
        R.drawable.ic_gallery -> { icon.scaleX = 0.6f; icon.scaleY = 0.6f }
        R.drawable.ic_map -> icon.translationY = -10 * dp
        else -> icon.rotation = -90f
    }
    icon.animate().scaleX(1f).scaleY(1f).translationY(0f).rotation(0f).setDuration(160)
        .withEndAction { tab.isEnabled = true; action() }.start()
}

// Six-sided shutter that closes and opens over the preview; capture does not wait for it
private class Iris(context: Context) : View(context) {
    var open = 1f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val path = Path()
    override fun onDraw(c: Canvas) {
        val x = width / 2f; val y = height / 2f
        val r = Math.hypot(x.toDouble(), y.toDouble()).toFloat() * 1.2f * open
        path.reset()
        path.fillType = Path.FillType.EVEN_ODD
        path.addRect(0f, 0f, width.toFloat(), height.toFloat(), Path.Direction.CW)
        for (i in 0 until 6) {
            val a = i * Math.PI / 3 + open
            val px = x + r * Math.cos(a).toFloat(); val py = y + r * Math.sin(a).toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        c.drawPath(path, paint)
    }
}

internal fun MainActivity.irisFx() = runOnUiThread {
    if (!animationsOn()) return@runOnUiThread
    val iris = Iris(this)
    previewArea.addView(iris, FrameLayout.LayoutParams(-1, -1))
    ValueAnimator.ofFloat(1f, 0f, 1f).apply {
        duration = 260
        addUpdateListener { iris.open = it.animatedValue as Float; iris.invalidate() }
        addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) { previewArea.removeView(iris) }
        })
    }.start()
}
