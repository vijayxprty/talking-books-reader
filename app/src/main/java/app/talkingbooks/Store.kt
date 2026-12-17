package app.talkingbooks

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * On-device persistence. Layout inside filesDir:
 *   docs/<id>.pdf    - the imported PDF, copied in (deleting the original is safe)
 *   docs/<id>.json   - metadata + exact pause point + chat history
 *   docs/<id>.txt    - extracted sentences, one per line as "page\ttext"
 * Nothing ever leaves the phone.
 */
class Store(context: Context) {

    private val dir: File = File(context.filesDir, "docs").apply { mkdirs() }

    fun pdfFile(id: String) = File(dir, "$id.pdf")
    private fun metaFile(id: String) = File(dir, "$id.json")
    private fun textFile(id: String) = File(dir, "$id.txt")

    fun listDocs(): List<DocMeta> =
        (dir.listFiles { f -> f.name.endsWith(".json") } ?: emptyArray())
            .mapNotNull { runCatching { readMeta(it) }.getOrNull() }
            .sortedByDescending { it.lastOpened }

    fun loadMeta(id: String): DocMeta? =
        metaFile(id).takeIf { it.exists() }
            ?.let { runCatching { readMeta(it) }.getOrNull() }

    fun saveMeta(meta: DocMeta) {
        val o = JSONObject()
        o.put("id", meta.id)
        o.put("title", meta.title)
        o.put("pageCount", meta.pageCount)
        o.put("sentenceCount", meta.sentenceCount)
        o.put("sentenceIndex", meta.sentenceIndex)
        o.put("charOffset", meta.charOffset)
        o.put("lang", meta.lang.name)
        o.put("speed", meta.speed.toDouble())
        o.put("pitch", meta.pitch.toDouble())
        o.put("voiceName", meta.voiceName ?: JSONObject.NULL)
        o.put("lastOpened", meta.lastOpened)
        val chat = JSONArray()
        for (m in meta.chat.takeLast(200)) {
            chat.put(JSONObject().put("u", m.fromUser).put("t", m.text).put("ts", m.ts))
        }
        o.put("chat", chat)
        // Write-then-rename so a crash mid-save can never corrupt the pause point.
        val tmp = File(dir, "${meta.id}.json.tmp")
        tmp.writeText(o.toString())
        tmp.renameTo(metaFile(meta.id))
    }

    private fun readMeta(f: File): DocMeta {
        val o = JSONObject(f.readText())
        val meta = DocMeta(
            id = o.getString("id"),
            title = o.optString("title", "Document"),
            pageCount = o.optInt("pageCount"),
            sentenceCount = o.optInt("sentenceCount"),
            sentenceIndex = o.optInt("sentenceIndex"),
            charOffset = o.optInt("charOffset"),
            lang = runCatching { Lang.valueOf(o.optString("lang")) }.getOrDefault(Lang.HINDI),
            speed = o.optDouble("speed", 1.0).toFloat(),
            pitch = o.optDouble("pitch", 1.0).toFloat(),
            voiceName = if (o.isNull("voiceName")) null else o.optString("voiceName"),
            lastOpened = o.optLong("lastOpened")
        )
        val chat = o.optJSONArray("chat") ?: JSONArray()
        for (i in 0 until chat.length()) {
            val c = chat.getJSONObject(i)
            meta.chat.add(ChatMsg(c.optBoolean("u"), c.optString("t"), c.optLong("ts")))
        }
        return meta
    }

    fun saveSentences(id: String, sentences: List<Sentence>) {
        textFile(id).bufferedWriter().use { w ->
            for (s in sentences) {
                w.write(s.page.toString())
                w.write("\t")
                w.write(s.text.replace("\n", " ").replace("\t", " "))
                w.newLine()
            }
        }
    }

    fun loadSentences(id: String): List<Sentence> {
        val f = textFile(id)
        if (!f.exists()) return emptyList()
        return f.readLines().mapNotNull { line ->
            val tab = line.indexOf('\t')
            if (tab <= 0) null
            else Sentence(line.substring(0, tab).toIntOrNull() ?: 1, line.substring(tab + 1))
        }
    }

    fun deleteDoc(id: String) {
        pdfFile(id).delete(); metaFile(id).delete(); textFile(id).delete()
    }
}
