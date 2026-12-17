package app.talkingbooks

/** Voice / interaction language. Hindi is Priority 1 per spec. */
enum class Lang(val tag: String, val label: String) {
    HINDI("hi-IN", "हिन्दी"),
    ENGLISH("en-IN", "English")
}

/** One sentence of a document, with its 1-based page number. */
data class Sentence(val page: Int, val text: String)

/** One chat turn, persisted per document so a session resumes exactly. */
data class ChatMsg(val fromUser: Boolean, val text: String, val ts: Long)

/**
 * Everything remembered about one imported document.
 * [sentenceIndex] + [charOffset] together are the exact pause point:
 * the sentence being read and the character inside it where speech stopped.
 */
data class DocMeta(
    val id: String,                 // SHA-256 of the PDF bytes
    var title: String,
    var pageCount: Int = 0,
    var sentenceCount: Int = 0,
    var sentenceIndex: Int = 0,     // exact resume sentence
    var charOffset: Int = 0,        // exact resume character inside it
    var lang: Lang = Lang.HINDI,
    var speed: Float = 1.0f,
    var pitch: Float = 1.0f,
    var voiceName: String? = null,
    var lastOpened: Long = 0L,
    var chat: MutableList<ChatMsg> = mutableListOf()
) {
    val progressPercent: Int
        get() = if (sentenceCount == 0) 0
        else ((sentenceIndex.toFloat() / sentenceCount) * 100).toInt().coerceIn(0, 100)
}
