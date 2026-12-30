package pk.waqas.gpscamera

import android.app.AlertDialog
import android.content.ContentUris
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.provider.MediaStore
import android.widget.*
import androidx.activity.ComponentActivity
import java.io.File

class VisitsActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val log = Records.csv(File(filesDir, "visits.csv")).filter { it.size >= 4 }
        val started = log.filter { it[2] == "started" }.reversed()
        val list = ListView(this)
        list.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1,
            if (started.isEmpty()) listOf("No visits yet") else started.map { "${it[3]}\n${it[1]}" })
        list.setOnItemClickListener { _, _, i, _ ->
            if (started.isNotEmpty()) show(started[i][3], log.filter { it[0] == started[i][0] })
        }
        setContentView(LinearLayout(this).apply {
            fitsSystemWindows = true
            setBackgroundColor(pageColor())
            setPadding(dp(12), dp(12), dp(12), dp(12))
            addView(list, -1, -1)
        })
    }

    private fun show(title: String, rows: List<List<String>>) {
        val before = rows.lastOrNull { it[2] == "before" }?.get(3)
        val after = rows.lastOrNull { it[2] == "after" }?.get(3)
        val dialog = AlertDialog.Builder(this).setTitle(title)
            .setMessage(rows.joinToString("\n") { "${it[2]}: ${it[3]}" })
            .setPositiveButton("Close", null)
        if (before != null && after != null)
            dialog.setNeutralButton("Compare before / after") { _, _ -> compare(rows, before, after) }
        dialog.show()
    }

    private fun compare(rows: List<List<String>>, before: String, after: String) {
        val row = LinearLayout(this)
        for ((label, id) in listOf("BEFORE" to before, "AFTER" to after)) {
            val entry = rows.lastOrNull { it[2] == label.lowercase() }
            val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(6, 6, 6, 6) }
            column.addView(TextView(this).apply {
                text = "$label\n${entry?.get(1)}\n${entry?.getOrNull(4)}, ${entry?.getOrNull(5)}"; textSize = 11f
            })
            val picture = photo("${id}_stamped")
            column.addView(if (picture == null) TextView(this).apply { text = tr("Photo not found") }
                else ImageView(this).apply { setImageBitmap(picture); adjustViewBounds = true })
            row.addView(column, LinearLayout.LayoutParams(0, -2, 1f))
        }
        AlertDialog.Builder(this).setView(ScrollView(this).apply { addView(row) })
            .setPositiveButton("Close", null).show()
    }

    private fun photo(name: String): Bitmap? = try {
        val base = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        contentResolver.query(base, arrayOf("_id"), "_display_name LIKE ?", arrayOf("$name%"), null)?.use {
            if (!it.moveToFirst()) null else contentResolver
                .openInputStream(ContentUris.withAppendedId(base, it.getLong(0)))?.use { input ->
                    BitmapFactory.decodeStream(input, null, BitmapFactory.Options().apply { inSampleSize = 4 })
                }
        }
    } catch (e: Exception) { null }
}
