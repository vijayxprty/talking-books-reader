package app.talkingbooks

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import java.security.MessageDigest

/**
 * PDF ingestion: copy the file into app storage, hash it (same PDF imported
 * twice = same document, resume point preserved), extract text page by page
 * with PDFBox, and segment into sentences for reading + Q&A indexing.
 */
object PdfImport {

    data class Result(val meta: DocMeta, val sentences: List<Sentence>, val alreadyExisted: Boolean)

    fun displayName(context: Context, uri: Uri): String {
        var name = "Document.pdf"
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) c.getString(idx)?.let { name = it }
        }
        return name.removeSuffix(".pdf").removeSuffix(".PDF")
    }

    /** Blocking; call from a background thread. [onProgress] gets (page, totalPages). */
    fun import(
        context: Context,
        store: Store,
        uri: Uri,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): Result {
        PDFBoxResourceLoader.init(context.applicationContext)

        // 1) Stream-copy to a temp file while hashing.
        val tmp = File(context.cacheDir, "import-${System.currentTimeMillis()}.pdf")
        val digest = MessageDigest.getInstance("SHA-256")
        context.contentResolver.openInputStream(uri)?.use { input ->
            tmp.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    digest.update(buf, 0, n)
                    out.write(buf, 0, n)
                }
            }
        } ?: throw IllegalStateException("Could not open the selected file.")
        val id = digest.digest().joinToString("") { "%02x".format(it) }.take(32)

        // 2) Same document already in the library? Resume it, don't duplicate.
        val existing = store.loadMeta(id)
        if (existing != null && store.pdfFile(id).exists()) {
            tmp.delete()
            existing.lastOpened = System.currentTimeMillis()
            store.saveMeta(existing)
            return Result(existing, store.loadSentences(id), alreadyExisted = true)
        }

        // 3) Move into permanent storage, then extract page by page.
        val dest = store.pdfFile(id)
        tmp.copyTo(dest, overwrite = true)
        tmp.delete()

        val sentences = mutableListOf<Sentence>()
        var pageCount = 0
        PDDocument.load(dest).use { doc ->
            pageCount = doc.numberOfPages
            val stripper = PDFTextStripper()
            for (page in 1..pageCount) {
                stripper.startPage = page
                stripper.endPage = page
                val text = runCatching { stripper.getText(doc) }.getOrDefault("")
                for (s in TextEngine.splitSentences(text)) sentences.add(Sentence(page, s))
                onProgress(page, pageCount)
            }
        }
        if (sentences.isEmpty()) {
            store.deleteDoc(id)
            throw IllegalStateException(
                "No readable text found in this PDF. It may be a scanned/image-only PDF — " +
                    "OCR support for scanned pages is planned for Phase 2."
            )
        }

        val meta = DocMeta(
            id = id,
            title = displayName(context, uri),
            pageCount = pageCount,
            sentenceCount = sentences.size,
            lastOpened = System.currentTimeMillis()
        )
        store.saveSentences(id, sentences)
        store.saveMeta(meta)
        return Result(meta, sentences, alreadyExisted = false)
    }
}
