# Talking Books 📖

**आपकी किताब, आपकी आवाज़ में** — a free, fully offline Android companion that
absorbs your PDF books and talks about them with you.

- **Add any PDF** — it is copied into the app and indexed page by page.
  Deleting the original file never loses your book.
- **Read aloud** in **Hindi (Priority 1)** or English, using your phone's
  built-in voices. Tap any sentence to start from there, jump to any page,
  change speed, pick a voice.
- **Ask questions** by typing or talking. Answers come from the book itself,
  with page numbers — the app never invents facts.
- **Talking mode** — tap the mic and speak: *"पेज 12 पढ़ो"*, *"रुको"*,
  *"आगे पढ़ो"*, *"इस पेज का सार बताओ"*, or any question about the book.
- **Exact pause & resume** — pause remembers the exact sentence *and word*,
  plus your whole conversation, separately for every book. Reopen and you
  continue exactly there. **Start over** is always one tap away.
- **100% free, 100% offline.** No account, no paid APIs, no credits.
  The app does not even request internet permission; your books never
  leave your phone.

## How it works

| Piece | Choice | Why |
|---|---|---|
| App | Kotlin + Jetpack Compose | Native Android, fast, small |
| PDF parsing | PDFBox-Android (Apache 2.0) | Free, on-device, page-accurate |
| Q&A | BM25 retrieval over every sentence | Instant, offline, exact quotes + page citations, zero hallucination |
| Reading voice | Android TextToSpeech (hi-IN / en-IN) | Built into the phone; Google Hindi voice is free and downloadable for offline use |
| Listening | Android SpeechRecognizer (on-device preferred) | Built into the phone, free |
| Memory | Per-book JSON + sentence index on-device | Exact resume of position + conversation |

**Why no on-device LLM in v1?** A local LLM means a 1–4 GB model download,
slow answers on mid-range phones, and weak Hindi from small models.
Extractive retrieval answers instantly, in Hindi or English, with the
book's own words. The architecture keeps a clean slot for an optional
on-device LLM (llama.cpp / MediaPipe) in Phase 2.

**Honest limits (v1):** scanned/image-only PDFs have no text to absorb
(OCR is Phase 2); voice quality depends on the voices installed on the
phone; speech recognition quality depends on the phone's recognizer and
its offline Hindi pack.

## Phase 2 roadmap

- Word documents (.docx), images & screenshots via on-device OCR
- Optional on-device LLM for conversational answers over retrieved passages
- Bundled Piper Hindi voice for identical quality on every phone
- More languages, then cross-platform

## Build

```bash
./gradlew testDebugUnitTest assembleRelease
```

Release signing reads `KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`,
`KEY_PASSWORD` from the environment. This is a public repo, so no signing
key lives here: CI publishes an unsigned release APK and the maintainer
signs it locally with the private key before distribution.
