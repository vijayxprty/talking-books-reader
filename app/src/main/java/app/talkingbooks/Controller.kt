package app.talkingbooks

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.speech.SpeechRecognizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * App controller: owns the library, the open document, the reading engine
 * (sentence-by-sentence TTS with exact pause/resume), Q&A and talking mode.
 */
class Controller(private val context: Context) {

    val store = Store(context)
    val speech = SpeechEngine(context)
    private val main = Handler(Looper.getMainLooper())

    // Library / navigation
    var docs by mutableStateOf<List<DocMeta>>(emptyList())
    var openMeta by mutableStateOf<DocMeta?>(null)
    var sentences by mutableStateOf<List<Sentence>>(emptyList())
    var importing by mutableStateOf<String?>(null)   // progress text while importing
    var toast by mutableStateOf<String?>(null)

    // Reading state
    var playing by mutableStateOf(false)
    var currentIndex by mutableStateOf(0)
    var listening by mutableStateOf(false)
    var partialHeard by mutableStateOf("")
    var talkingMode by mutableStateOf(false)
    var ttsReady by mutableStateOf(false)
    var hindiVoiceOk by mutableStateOf(true)

    val chat = mutableStateListOf<ChatMsg>()

    private var charOffset = 0          // exact character inside current sentence
    private var speakingAnswer = false

    val currentPage: Int
        get() = sentences.getOrNull(currentIndex)?.page ?: 1
    val pageCount: Int get() = openMeta?.pageCount ?: 1

    init {
        speech.onReady = {
            main.post {
                ttsReady = true
                hindiVoiceOk = speech.hindiAvailable
            }
        }
        speech.onRange = { id, start ->
            // Track the exact spoken character so Pause resumes mid-sentence.
            if (id.startsWith("read-")) charOffset = start
        }
        speech.onUtteranceDone = { id -> main.post { onUtteranceDone(id) } }
        speech.onListeningChanged = { on -> main.post { listening = on; if (!on) partialHeard = "" } }
        speech.onPartial = { text -> main.post { partialHeard = text } }
        speech.onHeard = { text -> main.post { handleInput(text, spoken = true) } }
        speech.onListenError = { code -> main.post { onListenError(code) } }
        speech.init()
        refreshLibrary()
    }

    fun refreshLibrary() { docs = store.listDocs() }

    private fun showToast(msg: String) { toast = msg }

    // ------------------------------------------------------------------
    // Import / open / delete
    // ------------------------------------------------------------------

    fun importPdf(uri: Uri) {
        importing = "Reading your PDF…"
        Thread {
            try {
                val result = PdfImport.import(context, store, uri) { page, total ->
                    main.post { importing = "Absorbing page $page of $total…" }
                }
                main.post {
                    importing = null
                    refreshLibrary()
                    openDoc(result.meta, result.sentences)
                    showToast(
                        if (result.alreadyExisted) "Welcome back — resumed where you left off."
                        else "Book absorbed: ${result.meta.pageCount} pages. Press play or ask me anything."
                    )
                }
            } catch (e: Exception) {
                main.post {
                    importing = null
                    showToast(e.message ?: "Could not import this PDF.")
                }
            }
        }.start()
    }

    fun openDoc(meta: DocMeta, docSentences: List<Sentence>) {
        stopReading(save = true)
        openMeta = meta
        sentences = docSentences
        currentIndex = meta.sentenceIndex.coerceIn(0, maxOf(0, docSentences.lastIndex))
        charOffset = meta.charOffset
        chat.clear(); chat.addAll(meta.chat)
        meta.lastOpened = System.currentTimeMillis()
        save()
    }

    fun openFromLibrary(meta: DocMeta) {
        val loaded = store.loadSentences(meta.id)
        if (loaded.isEmpty()) { showToast("This book's text could not be loaded."); return }
        openDoc(meta, loaded)
        if (meta.sentenceIndex > 0) {
            showToast("Resumed at page ${currentPage} — exactly where you paused.")
        }
    }

    fun closeDoc() {
        stopReading(save = true)
        speech.stopListening()
        talkingMode = false
        openMeta = null
        sentences = emptyList()
        refreshLibrary()
    }

    fun deleteDoc(meta: DocMeta) {
        if (openMeta?.id == meta.id) closeDoc()
        store.deleteDoc(meta.id)
        refreshLibrary()
        showToast("Deleted “${meta.title}”.")
    }

    /** Built-in sample so the app can be tried instantly, no PDF needed. */
    fun openSample() {
        val existing = store.loadMeta(SAMPLE_ID)
        if (existing != null) { openFromLibrary(existing); return }
        val pages = listOf(
            "नमस्ते! मैं आपकी किताब दोस्त हूँ। आप मुझे कोई भी पीडीएफ किताब दे सकते हैं, और मैं उसे आपको पढ़कर सुनाऊँगी। " +
                "आप मुझसे किताब के बारे में सवाल भी पूछ सकते हैं, और मैं जवाब उसी किताब के पन्नों से ढूँढकर दूँगी। " +
                "जहाँ आप रोकेंगे, वहीं से मैं फिर शुरू करूँगी — एक शब्द भी नहीं छूटेगा।",
            "This is page two of the sample book. You can say read page one, or ask a question like: " +
                "what can this app do? You can also tap the microphone and simply talk to me. " +
                "Everything works offline, on your phone, and it is completely free.",
            "तीसरा पन्ना: पढ़ते समय आप कभी भी कह सकते हैं — रुको, आगे पढ़ो, अगला पेज, या शुरू से पढ़ो। " +
                "गति तेज़ या धीरे भी कर सकते हैं। आपकी पढ़ाई और हमारी बातचीत हर किताब के लिए अलग-अलग याद रहती है। " +
                "अब अपनी असली किताब जोड़िए और सुनना शुरू कीजिए।"
        )
        val sampleSentences = pages.flatMapIndexed { i, text ->
            TextEngine.splitSentences(text).map { Sentence(i + 1, it) }
        }
        val meta = DocMeta(
            id = SAMPLE_ID, title = "Sample Book — नमूना किताब",
            pageCount = pages.size, sentenceCount = sampleSentences.size,
            lastOpened = System.currentTimeMillis()
        )
        store.saveSentences(SAMPLE_ID, sampleSentences)
        store.saveMeta(meta)
        refreshLibrary()
        openDoc(meta, sampleSentences)
    }

    // ------------------------------------------------------------------
    // Persistence of the exact pause point + conversation
    // ------------------------------------------------------------------

    fun save() {
        val meta = openMeta ?: return
        meta.sentenceIndex = currentIndex
        meta.charOffset = charOffset
        meta.chat = chat.toMutableList()
        store.saveMeta(meta)
    }

    // ------------------------------------------------------------------
    // Reading engine
    // ------------------------------------------------------------------

    private fun configureSpeech(): Boolean {
        val meta = openMeta ?: return false
        val ok = speech.configure(meta.lang, meta.voiceName, meta.speed, meta.pitch)
        if (!ok) {
            showToast(
                if (meta.lang == Lang.HINDI)
                    "Hindi voice is not installed on this phone yet. Settings → Languages → " +
                        "Text-to-speech → install Hindi voice data (free), then come back."
                else "No English voice found on this phone's text-to-speech engine."
            )
        }
        return ok
    }

    fun play() {
        if (sentences.isEmpty()) return
        if (!speech.ttsReady) { showToast("Voice engine is still starting, one second…"); return }
        if (!configureSpeech()) return
        speech.stopListening()
        playing = true
        speakCurrent()
    }

    private fun speakCurrent() {
        val sentence = sentences.getOrNull(currentIndex)
        if (sentence == null) { finishBook(); return }
        val from = charOffset.coerceIn(0, sentence.text.length)
        val text = sentence.text.substring(from).trim()
        if (text.isEmpty()) { advance(); return }
        speech.speak(text, "read-$currentIndex")
    }

    private fun advance() {
        if (currentIndex >= sentences.lastIndex) { finishBook(); return }
        currentIndex++
        charOffset = 0
        save()
        if (playing) speakCurrent()
    }

    private fun onUtteranceDone(id: String) {
        when {
            id.startsWith("read-") && playing -> advance()
            id == "answer" -> {
                speakingAnswer = false
                if (talkingMode) startListening()
            }
        }
    }

    private fun finishBook() {
        playing = false
        charOffset = 0
        save()
        val msg = if (openMeta?.lang == Lang.HINDI) "किताब समाप्त हो गई। बहुत बढ़िया!"
        else "You have reached the end of the book. Well done!"
        addChat(fromUser = false, msg)
        speakText(msg)
    }

    /** Exact pause: remembers the sentence AND the character inside it. */
    fun pause() {
        if (!playing) return
        playing = false
        speech.stopSpeaking()
        save()
    }

    fun stopReading(save: Boolean) {
        playing = false
        speech.stopSpeaking()
        if (save) save()
    }

    fun startFromBeginning() {
        currentIndex = 0
        charOffset = 0
        save()
        showToast("Back to the beginning.")
        if (playing) speakCurrent()
    }

    fun jumpToPage(page: Int, thenRead: Boolean) {
        val target = page.coerceIn(1, pageCount)
        val idx = sentences.indexOfFirst { it.page >= target }
        if (idx < 0) { showToast("Page $target has no readable text."); return }
        currentIndex = idx
        charOffset = 0
        save()
        if (thenRead) play() else if (playing) speakCurrent()
    }

    /** Tap any sentence on the page to start reading from there. */
    fun jumpToSentence(index: Int) {
        if (index !in sentences.indices) return
        currentIndex = index
        charOffset = 0
        save()
        play()
    }

    fun nextSentence() {
        if (currentIndex < sentences.lastIndex) {
            currentIndex++; charOffset = 0; save()
            if (playing) speakCurrent()
        }
    }

    fun prevSentence() {
        if (currentIndex > 0) {
            currentIndex--; charOffset = 0; save()
            if (playing) speakCurrent()
        }
    }

    fun setLang(lang: Lang) {
        openMeta?.lang = lang
        save()
        if (playing) { configureSpeech(); speakCurrent() }
    }

    fun setSpeed(speed: Float) {
        openMeta?.speed = speed
        save()
        if (playing) { configureSpeech(); speakCurrent() }
    }

    fun setVoice(name: String?) {
        openMeta?.voiceName = name
        save()
        if (configureSpeech()) {
            speakText(
                if (openMeta?.lang == Lang.HINDI) "नमस्ते, मैं आपकी किताब पढ़कर सुनाऊँगी।"
                else "Hello, I will read your book for you."
            )
        }
    }

    // ------------------------------------------------------------------
    // Chat, Q&A and commands
    // ------------------------------------------------------------------

    private fun addChat(fromUser: Boolean, text: String) {
        chat.add(ChatMsg(fromUser, text, System.currentTimeMillis()))
        save()
    }

    private fun speakText(text: String) {
        if (!speech.ttsReady) return
        if (!configureSpeech()) return
        speakingAnswer = true
        // TTS has a per-utterance length limit; answers are short, but guard anyway.
        speech.speak(text.take(3500), "answer")
    }

    fun handleInput(raw: String, spoken: Boolean) {
        val text = raw.trim()
        if (text.isEmpty() || openMeta == null) return
        addChat(fromUser = true, text)
        val hindi = openMeta?.lang == Lang.HINDI

        fun reply(msg: String, speak: Boolean = spoken || talkingMode) {
            addChat(fromUser = false, msg)
            if (speak) speakText(msg) else if (talkingMode) startListening()
        }

        when (val cmd = TextEngine.parseCommand(text)) {
            is TextEngine.Command.ReadPage -> {
                reply(
                    if (hindi) "ठीक है, पेज ${cmd.page} से पढ़ती हूँ।"
                    else "Okay, reading from page ${cmd.page}.",
                    speak = false
                )
                jumpToPage(cmd.page, thenRead = true)
            }
            TextEngine.Command.ReadBook, TextEngine.Command.Resume -> {
                reply(if (hindi) "सुनिए…" else "Here we go…", speak = false)
                play()
            }
            TextEngine.Command.ReadFromBeginning -> {
                reply(if (hindi) "शुरू से पढ़ती हूँ।" else "Starting from the beginning.", speak = false)
                currentIndex = 0; charOffset = 0; save(); play()
            }
            TextEngine.Command.Pause -> {
                pause()
                reply(
                    if (hindi) "रोक दिया। पेज $currentPage पर यहीं से फिर शुरू करेंगे।"
                    else "Paused. We will resume right here on page $currentPage."
                )
            }
            TextEngine.Command.Stop -> {
                stopReading(save = true)
                talkingMode = false
                reply(if (hindi) "ठीक है, बंद कर दिया।" else "Okay, stopped.")
            }
            TextEngine.Command.NextPage -> {
                reply(if (hindi) "अगला पेज।" else "Next page.", speak = false)
                jumpToPage(currentPage + 1, thenRead = playing || spoken)
            }
            TextEngine.Command.PrevPage -> {
                reply(if (hindi) "पिछला पेज।" else "Previous page.", speak = false)
                jumpToPage(currentPage - 1, thenRead = playing || spoken)
            }
            TextEngine.Command.SummarizePage -> {
                val pageSentences = sentences.filter { it.page == currentPage }
                val summary = TextEngine.summarize(pageSentences)
                reply(
                    (if (hindi) "पेज $currentPage का सार: " else "Summary of page $currentPage: ") +
                        summary.ifEmpty { if (hindi) "इस पेज पर सार के लिए पर्याप्त पाठ नहीं है।" else "Not enough text on this page to summarize." }
                )
            }
            TextEngine.Command.Faster -> {
                setSpeed(((openMeta?.speed ?: 1f) + 0.15f).coerceAtMost(1.8f))
                reply(if (hindi) "गति बढ़ा दी।" else "Speed increased.", speak = false)
                if (talkingMode && !playing) startListening()
            }
            TextEngine.Command.Slower -> {
                setSpeed(((openMeta?.speed ?: 1f) - 0.15f).coerceAtLeast(0.6f))
                reply(if (hindi) "गति धीमी कर दी।" else "Speed reduced.", speak = false)
                if (talkingMode && !playing) startListening()
            }
            is TextEngine.Command.Question -> {
                val answer = TextEngine.answer(sentences, cmd.text, openMeta?.lang ?: Lang.HINDI)
                if (answer != null) reply(answer)
                else reply(
                    if (hindi) "माफ़ कीजिए, इस किताब में इसका जवाब नहीं मिला। " +
                        "किताब के शब्दों से पूछकर देखिए।"
                    else "Sorry, I could not find that in this book. " +
                        "Try asking with words from the book itself."
                )
            }
        }
    }

    // ------------------------------------------------------------------
    // Talking mode
    // ------------------------------------------------------------------

    fun toggleTalkingMode(hasMicPermission: Boolean, requestPermission: () -> Unit) {
        if (talkingMode) {
            talkingMode = false
            speech.stopListening()
            return
        }
        if (!hasMicPermission) { requestPermission(); return }
        if (!speech.recognitionAvailable) {
            showToast("Speech recognition is not available on this phone.")
            return
        }
        talkingMode = true
        pause()
        startListening()
    }

    fun micOnce(hasMicPermission: Boolean, requestPermission: () -> Unit) {
        if (!hasMicPermission) { requestPermission(); return }
        if (!speech.recognitionAvailable) {
            showToast("Speech recognition is not available on this phone.")
            return
        }
        pause()
        speech.stopSpeaking()
        startListening()
    }

    private fun startListening() {
        val lang = openMeta?.lang ?: Lang.HINDI
        speech.startListening(lang)
    }

    private fun onListenError(code: Int) {
        if (!talkingMode) {
            if (code == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS)
                showToast("Microphone permission is needed for talking mode.")
            return
        }
        when (code) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                // Nothing heard: keep the conversation open, listen again.
                main.postDelayed({ if (talkingMode && !playing) startListening() }, 600)
            }
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                talkingMode = false
                showToast("Microphone permission is needed for talking mode.")
            }
            else -> {
                main.postDelayed({ if (talkingMode && !playing) startListening() }, 1200)
            }
        }
    }

    fun shutdown() {
        save()
        speech.shutdown()
    }

    companion object { const val SAMPLE_ID = "sample-book" }
}
