package pk.waqas.gpscamera

import android.app.AlertDialog
import android.os.Build
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private const val REPORTS_URL = "https://bnvrblekeppkpvcjjpli.supabase.co/rest/v1/gpscamera_reports"
// Publishable key: safe to ship, the table only allows adding and reading reports
private const val REPORTS_KEY = "sb_publishable_OJPHosoaMB-AaNQZqOR_uQ_ugOVnEgy"

internal fun MainActivity.feedback() {
    val kinds = listOf("Problem", "New feature", "Other")
    val kind = Spinner(this).apply {
        adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item,
            listOf(t("Problem", "مسئلہ"), t("New feature", "نئی سہولت"), t("Other", "دیگر")))
    }
    fun field(label: String, max: Int) = EditText(this).apply {
        hint = label; filters = arrayOf(InputFilter.LengthFilter(max))
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    }
    val title = field(t("Short title", "مختصر عنوان"), 80)
    val details = field(t("Details", "تفصیل"), 2000).apply {
        inputType = inputType or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        minLines = 4; gravity = Gravity.TOP
    }
    val pad = (20 * resources.displayMetrics.density).toInt()
    val form = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(pad, pad / 2, pad, 0)
        addView(TextView(context).apply {
            text = t("Your report will be public. Do not add personal details.", "آپ کی رپورٹ عوامی ہوگی۔ ذاتی معلومات نہ لکھیں۔")
        })
        addView(kind); addView(title); addView(details)
    }
    val dialog = AlertDialog.Builder(this)
        .setTitle(t("Report an issue", "مسئلہ بتائیں"))
        .setView(ScrollView(this).apply { addView(form) })
        .setPositiveButton(t("Submit", "بھیجیں"), null)
        .setNegativeButton(t("Cancel", "منسوخ"), null)
        .create()
    dialog.setCanceledOnTouchOutside(false)
    dialog.show()
    urduFont(dialog.window!!.decorView)
    val send = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
    // Set after show() so the form stays open, with its text, if sending fails
    send.setOnClickListener {
        if (title.text.isBlank() || details.text.isBlank()) {
            toast(t("Write a title and details", "عنوان اور تفصیل لکھیں")); return@setOnClickListener
        }
        send.isEnabled = false
        @Suppress("DEPRECATION") val version = packageManager.getPackageInfo(packageName, 0).versionCode
        val body = JSONObject()
            .put("kind", kinds[kind.selectedItemPosition])
            .put("title", title.text.toString().trim())
            .put("details", details.text.toString().trim())
            .put("version", version.toString())
            .put("phone", "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}".take(100))
            .toString()
        Thread {
            val sent = try {
                val c = URL(REPORTS_URL).openConnection() as HttpURLConnection
                try {
                    c.requestMethod = "POST"; c.doOutput = true
                    c.connectTimeout = 15000; c.readTimeout = 15000
                    c.setRequestProperty("apikey", REPORTS_KEY)
                    c.setRequestProperty("Content-Type", "application/json")
                    c.setRequestProperty("Prefer", "return=minimal")
                    c.outputStream.use { it.write(body.toByteArray()) }
                    c.responseCode == 201
                } finally { c.disconnect() }
            } catch (e: Exception) { false }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (sent) { dialog.dismiss(); toast(t("Report sent. Thank you.", "رپورٹ بھیج دی گئی۔ شکریہ۔")) }
                else { send.isEnabled = true; toast(t("Not sent. Check your internet.", "نہیں بھیجی گئی۔ انٹرنیٹ چیک کریں۔")) }
            }
        }.start()
    }
}
