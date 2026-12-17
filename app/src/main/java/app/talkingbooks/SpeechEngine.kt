package app.talkingbooks

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.util.Locale

/**
 * Voice layer built only on the phone's built-in, free speech engines:
 *  - Reading: Android TextToSpeech (Google TTS Hindi/English voices are
 *    free and downloadable for offline use in phone Settings).
 *  - Listening: Android SpeechRecognizer, on-device recognizer preferred.
 * No paid API, no credits, no account.
 */
class SpeechEngine(context: Context) {

    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    @Volatile var ttsReady = false
        private set
    var hindiAvailable = false
        private set
    var englishAvailable = false
        private set

    /** Fired on a TTS thread when an utterance finishes naturally. */
    var onUtteranceDone: ((String) -> Unit)? = null
    /** Fired as words are spoken: (utteranceId, charStart) — the exact pause offset. */
    var onRange: ((String, Int) -> Unit)? = null
    var onReady: (() -> Unit)? = null

    fun init() {
        if (tts != null) return
        tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                hindiAvailable = isLangAvailable(Locale("hi", "IN"))
                englishAvailable = isLangAvailable(Locale("en", "IN")) ||
                    isLangAvailable(Locale.US)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) { id?.let { onUtteranceDone?.invoke(it) } }
                    @Deprecated("deprecated in API 21")
                    override fun onError(id: String?) { id?.let { onUtteranceDone?.invoke(it) } }
                    override fun onError(id: String?, code: Int) {
                        id?.let { onUtteranceDone?.invoke(it) }
                    }
                    override fun onRangeStart(id: String?, start: Int, end: Int, frame: Int) {
                        if (id != null) onRange?.invoke(id, start)
                    }
                })
                onReady?.invoke()
            }
        }
    }

    private fun isLangAvailable(locale: Locale): Boolean {
        val r = tts?.isLanguageAvailable(locale) ?: TextToSpeech.LANG_NOT_SUPPORTED
        return r >= TextToSpeech.LANG_AVAILABLE
    }

    /** Apply language/voice/speed/pitch. Returns false if that language has no voice installed. */
    fun configure(lang: Lang, voiceName: String?, speed: Float, pitch: Float): Boolean {
        val engine = tts ?: return false
        if (!ttsReady) return false
        val locale = when (lang) {
            Lang.HINDI -> Locale("hi", "IN")
            Lang.ENGLISH -> if (isLangAvailable(Locale("en", "IN"))) Locale("en", "IN") else Locale.US
        }
        val result = engine.setLanguage(locale)
        if (result == TextToSpeech.LANG_MISSING_DATA ||
            result == TextToSpeech.LANG_NOT_SUPPORTED
        ) return false
        if (voiceName != null) {
            engine.voices?.firstOrNull { it.name == voiceName }?.let { engine.voice = it }
        }
        engine.setSpeechRate(speed.coerceIn(0.5f, 2.0f))
        engine.setPitch(pitch.coerceIn(0.5f, 2.0f))
        return true
    }

    fun voicesFor(lang: Lang): List<Voice> {
        val engine = tts ?: return emptyList()
        if (!ttsReady) return emptyList()
        val code = if (lang == Lang.HINDI) "hi" else "en"
        return engine.voices
            ?.filter { it.locale.language == code }
            ?.sortedWith(compareByDescending<Voice> { it.quality }.thenBy { it.name })
            ?: emptyList()
    }

    fun speak(text: String, utteranceId: String) {
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }

    fun stopSpeaking() { tts?.stop() }
    val isSpeaking: Boolean get() = tts?.isSpeaking == true

    fun shutdown() {
        tts?.stop(); tts?.shutdown(); tts = null; ttsReady = false
        recognizer?.destroy(); recognizer = null
    }

    // ------------------------------------------------------------------
    // Speech recognition (talking mode)
    // ------------------------------------------------------------------

    private var recognizer: SpeechRecognizer? = null
    var onHeard: ((String) -> Unit)? = null
    var onPartial: ((String) -> Unit)? = null
    var onListenError: ((Int) -> Unit)? = null
    var onListeningChanged: ((Boolean) -> Unit)? = null

    val recognitionAvailable: Boolean
        get() = SpeechRecognizer.isRecognitionAvailable(appContext)

    fun startListening(lang: Lang) {
        stopListening()
        val rec = if (Build.VERSION.SDK_INT >= 31 &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
        ) SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
        else SpeechRecognizer.createSpeechRecognizer(appContext)
        recognizer = rec
        rec.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { onListeningChanged?.invoke(true) }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { onListeningChanged?.invoke(false) }
            override fun onError(error: Int) {
                onListeningChanged?.invoke(false)
                onListenError?.invoke(error)
            }
            override fun onResults(results: Bundle?) {
                onListeningChanged?.invoke(false)
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()?.trim().orEmpty()
                if (text.isNotEmpty()) onHeard?.invoke(text)
                else onListenError?.invoke(SpeechRecognizer.ERROR_NO_MATCH)
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val text = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull().orEmpty()
                if (text.isNotEmpty()) onPartial?.invoke(text)
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang.tag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang.tag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            // Ask for on-device recognition where the phone supports it.
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
        runCatching { rec.startListening(intent) }
            .onFailure { onListenError?.invoke(SpeechRecognizer.ERROR_CLIENT) }
    }

    fun stopListening() {
        runCatching { recognizer?.stopListening() }
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
        onListeningChanged?.invoke(false)
    }
}
