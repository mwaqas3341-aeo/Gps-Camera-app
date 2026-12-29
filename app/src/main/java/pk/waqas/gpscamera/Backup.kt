package pk.waqas.gpscamera

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Date
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

// Simple history of exports, backups and deletions, kept on this phone
internal fun MainActivity.audit(action: String) {
    try { File(filesDir, "audit.csv").appendText("${Date()},$action\n") }
    catch (e: Exception) { android.util.Log.w("GpsCamera", "Audit write failed", e) }
}

private fun json(f: File): String {
    val rows = Records.csv(f)
    val head = rows.firstOrNull() ?: return "[]"
    val all = JSONArray()
    rows.drop(1).forEach { row ->
        val item = JSONObject()
        head.forEachIndexed { i, name -> item.put(name, row.getOrElse(i) { "" }) }
        all.put(item)
    }
    return all.toString(2)
}

// Records, logs and settings in one ZIP. Photos and videos stay in the gallery.
internal fun MainActivity.writeBackup(uri: android.net.Uri) {
    audit("backup")
    try {
        ZipOutputStream(contentResolver.openOutputStream(uri)!!).use { zip ->
            fun add(name: String, bytes: ByteArray) { zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry() }
            listOf("records.csv", "visits.csv", "video_hashes.csv", "video_tracks.csv", "audit.csv")
                .map { File(filesDir, it) }.filter { it.exists() }.forEach { add(it.name, it.readBytes()) }
            add("records.json", json(records).toByteArray())
            // Never copy the PIN or anything derived from it
            val settings = JSONObject()
            prefs.all.filterKeys { k -> listOf("pin", "hash", "salt").none { k.contains(it, true) } }
                .forEach { (k, v) -> settings.put(k, v) }
            add("settings.json", settings.toString(2).toByteArray())
        }
        toast(t("Backup saved", "بیک اپ محفوظ ہو گیا"))
    } catch (e: Exception) { toast("Backup failed: ${e.message}") }
}
