package pk.waqas.gpscamera

import android.app.AlertDialog
import android.app.Dialog
import android.content.ContentUris
import android.content.Intent
import android.graphics.*
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.*
import android.widget.*
import androidx.activity.ComponentActivity
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.Executors

class GalleryActivity : ComponentActivity() {
    private class Item(val uri: Uri, val name: String, val added: Long, val video: Boolean, val turn: Int)

    private var all = listOf<Item>()
    private var shown = listOf<Item>()
    private var filter = 0
    private val worker = Executors.newFixedThreadPool(2)
    private lateinit var grid: GridView
    private lateinit var empty: TextView

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val spinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@GalleryActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("Stamped photos and videos", "Photos", "Videos", "Original photos"))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, position: Int, id: Long) {
                    filter = position; show()
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }
        empty = TextView(this).apply { text = "Nothing here yet"; gravity = Gravity.CENTER; setPadding(0, 40, 0, 0) }
        grid = GridView(this).apply {
            numColumns = 3; horizontalSpacing = 4; verticalSpacing = 4
            setOnItemClickListener { _, _, i, _ -> view(shown[i]) }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(spinner)
            addView(empty)
            addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))
        })
        load()
    }

    private fun load() {
        val found = mutableListOf<Item>()
        for (video in listOf(false, true)) {
            val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val columns = mutableListOf("_id", "_display_name", "date_added")
            if (!video) columns += "orientation"
            try {
                contentResolver.query(base, columns.toTypedArray(),
                    "_display_name LIKE 'GP_%' OR _display_name LIKE 'GPS_%'", null, null)?.use {
                    while (it.moveToNext()) found += Item(ContentUris.withAppendedId(base, it.getLong(0)),
                        it.getString(1), it.getLong(2), video, if (video) 0 else it.getInt(3))
                }
            } catch (e: Exception) { toast("Cannot read media: ${e.message}") }
        }
        all = found.sortedByDescending { it.added }
        show()
    }

    private fun show() {
        shown = all.filter {
            val original = it.name.contains("_original")
            when (filter) {
                1 -> !it.video && !original
                2 -> it.video
                3 -> original
                else -> !original
            }
        }
        empty.visibility = if (shown.isEmpty()) View.VISIBLE else View.GONE
        grid.adapter = object : BaseAdapter() {
            override fun getCount() = shown.size
            override fun getItem(i: Int) = shown[i]
            override fun getItemId(i: Int) = i.toLong()
            override fun getView(i: Int, old: View?, parent: ViewGroup): View {
                val side = resources.displayMetrics.widthPixels / 3
                val image = (old as? ImageView) ?: ImageView(this@GalleryActivity).apply {
                    layoutParams = AbsListView.LayoutParams(-1, side)
                    scaleType = ImageView.ScaleType.CENTER_CROP
                }
                val item = shown[i]
                image.tag = item.uri
                image.setImageResource(if (item.video) R.drawable.btn_record else R.drawable.ic_gallery)
                load(item, side, image)
                return image
            }
        }
    }

    private fun load(item: Item, size: Int, into: ImageView) = worker.execute {
        val picture = try { bitmap(item, size) } catch (e: Throwable) { null }
        if (picture != null) into.post { if (into.tag == item.uri) into.setImageBitmap(picture) }
    }

    private fun bitmap(item: Item, size: Int): Bitmap? {
        if (item.video) {
            val reader = MediaMetadataRetriever()
            return try { reader.setDataSource(this, item.uri); reader.frameAtTime } finally { reader.release() }
        }
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(item.uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        o.inSampleSize = 1
        while (maxOf(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= size) o.inSampleSize *= 2
        o.inJustDecodeBounds = false
        val b = contentResolver.openInputStream(item.uri)?.use { BitmapFactory.decodeStream(it, null, o) } ?: return null
        return if (item.turn == 0) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height,
            Matrix().apply { postRotate(item.turn.toFloat()) }, true)
    }

    private fun view(item: Item) {
        val dialog = Dialog(this, android.R.style.Theme_Material_NoActionBar)
        val media: View = if (item.video) VideoView(this).apply {
            setVideoURI(item.uri)
            setMediaController(MediaController(this@GalleryActivity).also { it.setAnchorView(this) })
            setOnPreparedListener { start() }
        } else ImageView(this).apply { tag = item.uri; load(item, 1600, this) }
        fun button(label: String, action: () -> Unit) = Button(this).apply {
            text = label; setOnClickListener { action() }
        }
        val bar = LinearLayout(this).apply {
            listOf(button("Share") { share(item) }, button("Details") { details(item) },
                button("Delete") { delete(item, dialog) }, button("Close") { dialog.dismiss() })
                .forEach { addView(it, LinearLayout.LayoutParams(0, -2, 1f)) }
        }
        dialog.setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
            addView(media, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(bar)
        })
        dialog.show()
    }

    private fun share(item: Item) {
        val send = Intent(Intent.ACTION_SEND)
            .setType(if (item.video) "video/mp4" else "image/jpeg")
            .putExtra(Intent.EXTRA_STREAM, item.uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(send, "Share"))
    }

    private fun details(item: Item) {
        val date = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.US).format(Date(item.added * 1000))
        AlertDialog.Builder(this).setTitle(item.name).setMessage("Saved $date").setPositiveButton("OK", null).show()
    }

    private fun delete(item: Item, viewer: Dialog) {
        AlertDialog.Builder(this).setTitle("Delete this file?").setMessage(item.name)
            .setPositiveButton("Delete") { _, _ ->
                try { contentResolver.delete(item.uri, null, null); viewer.dismiss(); load() }
                catch (e: Exception) { toast("Delete failed: ${e.message}") }
            }.setNegativeButton("Cancel", null).show()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    override fun onDestroy() { worker.shutdown(); super.onDestroy() }
}
