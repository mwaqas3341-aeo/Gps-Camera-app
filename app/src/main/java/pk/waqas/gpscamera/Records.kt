package pk.waqas.gpscamera

import android.content.Context
import java.io.File

class Shot(val id: String, val lat: Double?, val lon: Double?, val accuracy: String,
           val school: String, val emis: String, val type: String, val hash: String, var visit: String = "",
           val project: String = "", val notes: String = "")

object Records {
    fun csv(f: File): List<List<String>> {
        if (!f.exists()) return emptyList()
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        val text = f.readText()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                c == '"' -> quoted = !quoted
                !quoted && c == ',' -> { row.add(cell.toString()); cell.setLength(0) }
                !quoted && c == '\n' -> { row.add(cell.toString()); cell.setLength(0); rows.add(row); row = mutableListOf() }
                else -> cell.append(c)
            }
            i++
        }
        return rows.drop(1)
    }

    fun load(context: Context): Map<String, Shot> {
        val shots = csv(File(context.filesDir, "records.csv")).filter { it.size >= 16 }.associate {
            it[0] to Shot(it[0], it[2].toDoubleOrNull(), it[3].toDoubleOrNull(), it[4], it[11], it[12], it[13], it[15],
                project = it.getOrNull(16).orEmpty(), notes = it.getOrNull(17).orEmpty())
        }
        val log = csv(File(context.filesDir, "visits.csv")).filter { it.size >= 4 }
        val titles = log.filter { it[2] == "started" }.associate { it[0] to it[3] }
        log.filter { it[2] == "photo" || it[2] == "video" }.forEach { shots[it[3].substringBefore("_video")]?.visit = titles[it[0]].orEmpty() }
        return shots
    }
}
