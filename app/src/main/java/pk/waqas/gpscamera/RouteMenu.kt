package pk.waqas.gpscamera

import android.Manifest
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.text.InputFilter
import android.view.View
import android.widget.EditText
import android.widget.PopupMenu
import androidx.core.content.ContextCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun MainActivity.routes() = getSharedPreferences("route", Context.MODE_PRIVATE)

internal fun MainActivity.routeMenu(anchor: View) {
    val running = routes().getString("active", null) != null
    PopupMenu(this, anchor).apply {
        menu.add(0, 1, 0, t("Start", "شروع کریں")).isEnabled = !running
        menu.add(0, 2, 1, t("Stop", "روکیں")).isEnabled = running
        menu.add(0, 3, 2, t("Add place name", "جگہ کا نام لکھیں"))
        menu.add(0, 4, 3, t("Saved routes", "محفوظ راستے"))
        setOnMenuItemClickListener {
            when (it.itemId) {
                1 -> startRoute()
                2 -> {
                    routes().edit().remove("active").apply()
                    stopService(Intent(this@routeMenu, RouteService::class.java))
                    toast(t("Route saved", "راستہ محفوظ ہو گیا"))
                }
                3 -> namePlace()
                4 -> open(Intent(this@routeMenu, RouteActivity::class.java))
            }
            true
        }
    }.show()
}

private fun MainActivity.startRoute() {
    if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
        return toast(t("Allow precise location first", "پہلے درست مقام کی اجازت دیں"))
    if (Build.VERSION.SDK_INT >= 33) askRouteNotice.launch(Manifest.permission.POST_NOTIFICATIONS) else beginRoute()
}

internal fun MainActivity.beginRoute() {
    val id = "R_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    val edit = routes().edit().putString("active", id)
    // A name typed before starting belongs to this route
    routes().getString("next_name", null)?.let { edit.putString("name_$id", it).remove("next_name") }
    edit.apply()
    Routes.file(this, id).createNewFile()
    try {
        ContextCompat.startForegroundService(this, Intent(this, RouteService::class.java))
        toast(t("Route recording started", "راستہ ریکارڈ ہو رہا ہے"))
    } catch (e: Exception) {
        routes().edit().remove("active").apply()
        toast("Cannot start: ${e.message}")
    }
}

private fun MainActivity.namePlace() {
    val active = routes().getString("active", null)
    val key = if (active == null) "next_name" else "name_$active"
    val box = EditText(this).apply {
        setSingleLine(); filters = arrayOf(InputFilter.LengthFilter(60))
        setText(routes().getString(key, ""))
    }
    val dialog = AlertDialog.Builder(this).setTitle(t("Name of place", "جگہ کا نام")).setView(box)
        .setPositiveButton(t("Save", "محفوظ")) { _, _ ->
            val value = box.text.toString().trim()
            routes().edit().apply { if (value.isEmpty()) remove(key) else putString(key, value) }.apply()
        }
        .setNegativeButton(t("Cancel", "منسوخ"), null).show()
    urduFont(dialog.window!!.decorView)
}
