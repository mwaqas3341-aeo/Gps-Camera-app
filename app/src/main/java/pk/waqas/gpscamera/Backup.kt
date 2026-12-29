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

// Puts back records and logs only. Settings and the PIN are left as they are.
internal fun MainActivity.confirmRestore(uri: android.net.Uri) {
    android.app.AlertDialog.Builder(this)
        .setTitle(t("Restore backup?", "بیک اپ بحال کریں؟"))
        .setMessage(t("Records on this phone will be replaced by those in the backup.", "فون کا ریکارڈ بیک اپ سے بدل دیا جائے گا۔"))
        .setNegativeButton(t("Cancel", "منسوخ"), null)
        .setPositiveButton(t("Restore", "بحال کریں")) { _, _ ->
            val allowed = setOf("records.csv", "visits.csv", "video_hashes.csv", "video_tracks.csv", "audit.csv")
            try {
                // Read everything first, so a damaged ZIP changes nothing
                val found = mutableMapOf<String, ByteArray>()
                java.util.zip.ZipInputStream(contentResolver.openInputStream(uri)!!).use { zip ->
                    while (true) {
                        val e = zip.nextEntry ?: break
                        if (e.name in allowed) found[e.name] = zip.readBytes()
                    }
                }
                if (found.isEmpty()) toast(t("Not a GPS Camera backup", "یہ بیک اپ فائل نہیں"))
                else {
                    found.forEach { (name, bytes) ->
                        val file = File(filesDir, name)
                        if (file.exists()) file.copyTo(File(filesDir, "$name.bak"), overwrite = true)
                        file.writeBytes(bytes)
                    }
                    audit("restored backup")
                    toast(t("Backup restored", "بیک اپ بحال ہو گیا"))
                }
            } catch (e: Exception) { toast("Restore failed: ${e.message}") }
        }.show()
}
