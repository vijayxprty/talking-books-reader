package app.talkingbooks

import kotlin.math.ln

/**
 * Pure-Kotlin document brain: sentence segmentation (Hindi danda aware),
 * BM25 retrieval for grounded Q&A, extractive summary, and the
 * Hindi/English voice+text command parser. No Android dependencies,
 * so every piece is unit-testable on the JVM.
 */
object TextEngine {

    // ------------------------------------------------------------------
    // Sentence segmentation
    // ------------------------------------------------------------------

    private val WHITESPACE = Regex("\\s+")

    private val ABBREVIATIONS = setOf(
        "dr", "mr", "mrs", "ms", "prof", "sr", "jr", "st", "vs", "etc", "fig",
        "no", "vol", "pp", "approx", "dept", "govt", "shri", "smt", "kum"
    )

    /**
     * Split one page of extracted text into speakable sentences.
     * Handles Hindi danda (।), English . ! ? and paragraph breaks.
     * Very long sentences are split at commas/semicolons so TTS stays natural.
     */
    fun splitSentences(pageText: String): List<String> {
        val clean = pageText.replace('\u00A0', ' ').trim()
        if (clean.isEmpty()) return emptyList()
        val out = mutableListOf<String>()
        // Paragraphs first, then sentence terminators kept with the sentence.
        for (para in clean.split(Regex("\\n\\s*\\n"))) {
            val flat = para.replace(WHITESPACE, " ").trim()
            if (flat.isEmpty()) continue
            var start = 0
            var i = 0
            while (i < flat.length) {
                val c = flat[i]
                val isTerminator = c == '।' || c == '!' || c == '?' ||
                    (c == '.' && isSentenceDot(flat, i))
                if (isTerminator) {
                    val end = i + 1
                    addChunk(out, flat.substring(start, end).trim())
                    start = end
                }
                i++
            }
            if (start < flat.length) addChunk(out, flat.substring(start).trim())
        }
        return out.filter { it.any { ch -> ch.isLetterOrDigit() } }
    }

    /** A '.' ends a sentence unless it is a decimal (3.5) or abbreviation-ish (e.g. U.S.A). */
    private fun isSentenceDot(s: String, i: Int): Boolean {
        val prev = s.getOrNull(i - 1)
        val next = s.getOrNull(i + 1)
        if (prev != null && next != null && prev.isDigit() && next.isDigit()) return false
        if (next != null && !next.isWhitespace()) return false
        // Single capital letter before the dot = initial/abbreviation, keep going.
        if (prev != null && prev.isUpperCase() &&
            (i < 2 || s[i - 2].isWhitespace() || s[i - 2] == '.')
        ) return false
        // Common title abbreviations: Dr. Mr. Mrs. Prof. etc.
        val wordStart = s.lastIndexOf(' ', i - 1) + 1
        val word = s.substring(wordStart, i).lowercase()
        if (word in ABBREVIATIONS) return false
        return true
    }

    private fun addChunk(out: MutableList<String>, chunk: String) {
        if (chunk.isEmpty()) return
        if (chunk.length <= 320) { out.add(chunk); return }
        // Long sentence: split at clause boundaries for natural speech.
        var rest = chunk
        while (rest.length > 320) {
            val cut = listOf(", ", "; ", " — ", " - ")
                .map { rest.lastIndexOf(it, 320) }.max()
            if (cut < 80) break
            out.add(rest.substring(0, cut + 1).trim())
            rest = rest.substring(cut + 1).trim()
        }
        if (rest.isNotEmpty()) out.add(rest)
    }

    // ------------------------------------------------------------------
    // Tokenising (Hindi + English)
    // ------------------------------------------------------------------

    private val STOP = setOf(
        // English
        "the", "a", "an", "is", "are", "was", "were", "what", "who", "whom", "when",
        "where", "why", "how", "which", "in", "on", "of", "to", "for", "and", "or",
        "it", "its", "this", "that", "these", "those", "with", "as", "at", "by",
        "from", "be", "been", "do", "does", "did", "can", "could", "please", "tell",
        "me", "about", "explain", "describe",
        // Hindi (Devanagari)
        "है", "हैं", "था", "थी", "थे", "क्या", "कौन", "कब", "कहाँ", "कहां", "क्यों",
        "कैसे", "कौनसा", "कौनसी", "में", "पर", "का", "की", "के", "को", "से", "और",
        "या", "यह", "वह", "ये", "वे", "इस", "उस", "एक", "भी", "ही", "तो", "बताओ",
        "बताइए", "समझाओ", "समझाइए",
        // Hindi (Roman)
        "hai", "hain", "tha", "thi", "kya", "kaun", "kab", "kahan", "kyon", "kyun",
        "kaise", "mein", "par", "ka", "ki", "ke", "ko", "se", "aur", "ya", "yeh",
        "woh", "batao", "bataiye", "samjhao"
    )

    fun tokenize(text: String): List<String> =
        text.lowercase()
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length > 1 && it !in STOP }

    // ------------------------------------------------------------------
    // BM25 retrieval -> grounded answer with page citations
    // ------------------------------------------------------------------

    data class Hit(val sentenceIndex: Int, val page: Int, val text: String, val score: Double)

    /**
     * Rank every sentence against the question with BM25.
     * Returns the best hits (score > 0), strongest first, de-duplicated by text.
     */
    fun search(sentences: List<Sentence>, question: String, topK: Int = 6): List<Hit> {
        val qTerms = tokenize(question).distinct()
        if (qTerms.isEmpty() || sentences.isEmpty()) return emptyList()

        val docs = sentences.map { tokenize(it.text) }
        val n = docs.size
        val avgLen = docs.sumOf { it.size }.toDouble() / n.coerceAtLeast(1)
        val df = HashMap<String, Int>()
        for (d in docs) for (t in d.toSet()) df[t] = (df[t] ?: 0) + 1

        val k1 = 1.5; val b = 0.75
        val scored = ArrayList<Hit>()
        for ((idx, doc) in docs.withIndex()) {
            if (doc.isEmpty()) continue
            val tf = HashMap<String, Int>()
            for (t in doc) tf[t] = (tf[t] ?: 0) + 1
            var score = 0.0
            for (term in qTerms) {
                val f = tf[term] ?: continue
                val idf = ln(1.0 + (n - (df[term] ?: 0) + 0.5) / ((df[term] ?: 0) + 0.5))
                val denom = f + k1 * (1 - b + b * doc.size / avgLen.coerceAtLeast(1.0))
                score += idf * (f * (k1 + 1)) / denom
            }
            // Small bonus when the question's exact phrase appears.
            if (score > 0 && sentences[idx].text.lowercase()
                    .contains(question.trim().lowercase().trim('?', '।'))
                && question.trim().length > 12
            ) score *= 1.5
            if (score > 0) scored.add(Hit(idx, sentences[idx].page, sentences[idx].text, score))
        }
        return scored.sortedByDescending { it.score }
            .distinctBy { it.text }
            .take(topK)
    }

    /**
     * Compose a spoken/written answer from retrieval hits.
     * Extractive by design: every word comes from the document itself,
     * so the answer can never invent facts. Returns null when nothing matches.
     */
    fun answer(sentences: List<Sentence>, question: String, lang: Lang): String? {
        val hits = search(sentences, question)
        if (hits.isEmpty()) return null
        val best = hits.first()
        // Context: the best sentence plus its neighbours when they are on the same page.
        val context = mutableListOf<String>()
        val from = maxOf(0, best.sentenceIndex - 1)
        val to = minOf(sentences.lastIndex, best.sentenceIndex + 1)
        for (i in from..to) {
            if (sentences[i].page == best.page) context.add(sentences[i].text)
        }
        val sb = StringBuilder()
        if (lang == Lang.HINDI) sb.append("पेज ${best.page} पर लिखा है: ")
        else sb.append("On page ${best.page} it says: ")
        sb.append(context.joinToString(" "))
        val others = hits.drop(1).filter { it.page != best.page }.take(2)
        for (h in others) {
            sb.append("\n\n")
            if (lang == Lang.HINDI) sb.append("पेज ${h.page} पर भी: ")
            else sb.append("Also on page ${h.page}: ")
            sb.append(h.text)
        }
        return sb.toString()
    }

    // ------------------------------------------------------------------
    // Extractive summary of a page range
    // ------------------------------------------------------------------

    fun summarize(sentences: List<Sentence>, maxSentences: Int = 5): String {
        if (sentences.isEmpty()) return ""
        if (sentences.size <= maxSentences) return sentences.joinToString(" ") { it.text }
        val freq = HashMap<String, Int>()
        val docs = sentences.map { tokenize(it.text) }
        for (d in docs) for (t in d) freq[t] = (freq[t] ?: 0) + 1
        val scored = sentences.indices.map { i ->
            val score = if (docs[i].isEmpty()) 0.0
            else docs[i].sumOf { (freq[it] ?: 0).toDouble() } / docs[i].size
            i to score
        }
        return scored.sortedByDescending { it.second }
            .take(maxSentences).map { it.first }.sorted()
            .joinToString(" ") { sentences[it].text }
    }

    // ------------------------------------------------------------------
    // Command parser (Hindi + English, typed or spoken)
    // ------------------------------------------------------------------

    sealed class Command {
        data class ReadPage(val page: Int) : Command()
        object ReadBook : Command()          // read from current position
        object ReadFromBeginning : Command()
        object Pause : Command()
        object Resume : Command()
        object Stop : Command()
        object NextPage : Command()
        object PrevPage : Command()
        object SummarizePage : Command()
        object Faster : Command()
        object Slower : Command()
        data class Question(val text: String) : Command()
    }

    private fun normalizeDigits(s: String): String = buildString {
        for (c in s) append(if (c in '०'..'९') ('0' + (c - '०')) else c)
    }

    fun parseCommand(raw: String): Command {
        val text = normalizeDigits(raw.trim())
        val lower = text.lowercase()
        if (lower.isEmpty()) return Command.Question(text)

        // Page number commands first: "read page 12", "page 12 padho", "पेज 12 पढ़ो"
        val pageNum = Regex("(\\d+)").find(lower)?.groupValues?.get(1)?.toIntOrNull()
        val mentionsPage = listOf("page", "पेज", "पृष्ठ", "panna", "पन्ना").any { lower.contains(it) }
        if (pageNum != null && mentionsPage) return Command.ReadPage(pageNum)

        fun has(vararg words: String) = words.any { lower.contains(it) }

        return when {
            has("start from beginning", "from the beginning", "from beginning",
                "शुरू से", "shuru se", "restart", "फिर से शुरू") -> Command.ReadFromBeginning
            has("next page", "अगला पेज", "अगला पृष्ठ", "agla page") -> Command.NextPage
            has("previous page", "prev page", "पिछला पेज", "पिछला पृष्ठ", "pichla page") -> Command.PrevPage
            has("summar", "सारांश", "सार बताओ", "सार सुनाओ", "summary") -> Command.SummarizePage
            has("pause", "रुको", "रोको", "ठहरो", "ruko", "roko", "wait") -> Command.Pause
            has("stop reading", "बंद करो", "band karo", "चुप") -> Command.Stop
            has("faster", "तेज़ पढ़ो", "तेज पढ़ो", "tez padho", "speed up") -> Command.Faster
            has("slower", "धीरे पढ़ो", "dheere padho", "slow down") -> Command.Slower
            has("resume", "continue", "आगे पढ़ो", "जारी रखो", "aage padho", "jaari rakho",
                "चलाओ", "फिर पढ़ो") -> Command.Resume
            has("read the book", "read book", "read for me", "read aloud", "start reading",
                "किताब पढ़ो", "पढ़ना शुरू", "पढ़कर सुनाओ", "पढ़ो", "padho", "sunao", "सुनाओ") -> Command.ReadBook
            else -> Command.Question(text)
        }
    }
}
