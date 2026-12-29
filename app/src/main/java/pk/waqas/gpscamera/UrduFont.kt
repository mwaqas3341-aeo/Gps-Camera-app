package pk.waqas.gpscamera

import android.app.Activity
import android.app.Application
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.TextView

private var nastaliq: Typeface? = null

// Gives Noto Nastaliq to any text containing Urdu; other text keeps the system font
private fun apply(view: View, font: Typeface) {
    if (view is TextView) {
        val urdu = view.text.any { it in '\u0600'..'\u06FF' } ||
            view.hint?.any { it in '\u0600'..'\u06FF' } == true
        if (urdu && view.typeface != font) view.typeface = font
    }
    if (view is ViewGroup) for (i in 0 until view.childCount) apply(view.getChildAt(i), font)
}

// Call once for each window; it follows later text changes too
internal fun urduFont(root: View) {
    val font = nastaliq ?: try {
        Typeface.createFromAsset(root.context.assets, "fonts/noto_nastaliq_urdu.ttf").also { nastaliq = it }
    } catch (e: Exception) { return }
    if (root.getTag(R.id.urdu_font) != null) return
    root.setTag(R.id.urdu_font, true)
    root.viewTreeObserver.addOnGlobalLayoutListener { apply(root, font) }
    apply(root, font)
}

class CameraApp : Application() {
    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityResumed(a: Activity) = urduFont(a.window.decorView)
            override fun onActivityCreated(a: Activity, s: Bundle?) {}
            override fun onActivityStarted(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivityStopped(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, s: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })
    }
}
