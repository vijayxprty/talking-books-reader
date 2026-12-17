package app.talkingbooks

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch

// Warm paper + maroon + gold: a book, not a dashboard.
val Cream = Color(0xFFFBF6EC)
val Paper = Color(0xFFFFFDF7)
val Ink = Color(0xFF2B2118)
val Maroon = Color(0xFF7B2D3B)
val Gold = Color(0xFFC98A2D)
val SoftLine = Color(0xFFE8DCC8)
val Highlight = Color(0xFFF6E3C5)

class MainActivity : ComponentActivity() {

    private lateinit var controller: Controller

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        controller = Controller(this)
        handleViewIntent(intent)
        setContent { TalkingBooksApp(controller) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleViewIntent(intent)
    }

    private fun handleViewIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            intent.data?.let { controller.importPdf(it) }
        }
    }

    override fun onStop() {
        super.onStop()
        controller.save()   // exact pause point survives anything
    }

    override fun onDestroy() {
        controller.shutdown()
        super.onDestroy()
    }
}

@Composable
fun TalkingBooksApp(controller: Controller) {
    val scheme = lightColorScheme(
        primary = Maroon, onPrimary = Color.White,
        secondary = Gold, background = Cream, surface = Paper,
        onBackground = Ink, onSurface = Ink, outline = SoftLine
    )
    MaterialTheme(colorScheme = scheme) {
        Surface(modifier = Modifier.fillMaxSize(), color = Cream) {
            Box(Modifier.fillMaxSize()) {
                if (controller.openMeta == null) LibraryScreen(controller)
                else ReaderScreen(controller)

                controller.importing?.let { msg ->
                    AlertDialog(
                        onDismissRequest = {},
                        confirmButton = {},
                        title = { Text("Absorbing your book") },
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(color = Maroon)
                                Spacer(Modifier.width(16.dp))
                                Text(msg)
                            }
                        }
                    )
                }

                controller.toast?.let { msg ->
                    LaunchedEffect(msg) {
                        kotlinx.coroutines.delay(4200)
                        controller.toast = null
                    }
                    Box(
                        Modifier.fillMaxSize().padding(20.dp),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Surface(
                            color = Ink, shape = RoundedCornerShape(14.dp),
                            shadowElevation = 8.dp
                        ) {
                            Text(
                                msg, color = Cream, fontSize = 14.sp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

// ======================================================================
// Library
// ======================================================================

@Composable
fun LibraryScreen(controller: Controller) {
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? -> uri?.let { controller.importPdf(it) } }

    Column(
        Modifier.fillMaxSize().padding(horizontal = 20.dp)
            .statusBarsPadding().navigationBarsPadding()
    ) {
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(Maroon),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.MenuBook, contentDescription = null, tint = Cream, modifier = Modifier.size(30.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text("Talking Books", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text("आपकी किताब, आपकी आवाज़ में", fontSize = 14.sp, color = Maroon)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Add a PDF book. I will absorb it, read it aloud in Hindi or English, " +
                "answer your questions from its pages, and always resume exactly where you paused. " +
                "100% free, fully offline — your books never leave this phone.",
            fontSize = 14.sp, lineHeight = 20.sp, color = Ink.copy(alpha = 0.75f)
        )
        Spacer(Modifier.height(16.dp))

        Button(
            onClick = { picker.launch(arrayOf("application/pdf")) },
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Maroon)
        ) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Add a PDF book", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = { controller.openSample() },
            modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = RoundedCornerShape(16.dp)
        ) {
            Icon(Icons.Filled.AutoStories, contentDescription = null, tint = Maroon)
            Spacer(Modifier.width(8.dp))
            Text("Try the sample book first", color = Maroon, fontSize = 15.sp)
        }

        if (controller.ttsReady && !controller.hindiVoiceOk) {
            Spacer(Modifier.height(12.dp))
            Surface(color = Highlight, shape = RoundedCornerShape(14.dp)) {
                Text(
                    "Hindi voice is not installed on this phone yet. It is free: " +
                        "Settings → Languages → Text-to-speech output → install Hindi voice data.",
                    fontSize = 13.sp, lineHeight = 18.sp, color = Ink,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }

        Spacer(Modifier.height(20.dp))
        Text("My books", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Ink)
        Spacer(Modifier.height(10.dp))

        if (controller.docs.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Filled.LibraryBooks, contentDescription = null,
                        tint = Gold, modifier = Modifier.size(56.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "No books yet.\nAdd your first PDF above.",
                        fontSize = 15.sp, color = Ink.copy(alpha = 0.6f),
                        lineHeight = 21.sp
                    )
                }
            }
        } else {
            LazyColumn(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 20.dp)
            ) {
                items(controller.docs, key = { it.id }) { meta ->
                    BookCard(
                        meta = meta,
                        onOpen = { controller.openFromLibrary(meta) },
                        onDelete = { controller.deleteDoc(meta) }
                    )
                }
            }
        }
    }
}

@Composable
fun BookCard(meta: DocMeta, onOpen: () -> Unit, onDelete: () -> Unit) {
    var confirmDelete by remember { mutableStateOf(false) }
    Surface(
        color = Paper, shape = RoundedCornerShape(18.dp),
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth().clickable { onOpen() }
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
                        .background(Maroon.copy(alpha = 0.1f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.MenuBook, contentDescription = null, tint = Maroon)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        meta.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                        color = Ink, maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${meta.pageCount} pages · ${meta.lang.label}",
                        fontSize = 13.sp, color = Ink.copy(alpha = 0.6f)
                    )
                }
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Filled.Delete, contentDescription = "Delete", tint = Ink.copy(alpha = 0.45f))
                }
            }
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { meta.progressPercent / 100f },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                color = Gold, trackColor = SoftLine
            )
            Spacer(Modifier.height(6.dp))
            Text(
                if (meta.sentenceIndex == 0) "Not started — tap to begin"
                else "${meta.progressPercent}% read — tap to resume exactly where you paused",
                fontSize = 13.sp, color = Maroon
            )
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this book?") },
            text = { Text("“${meta.title}”, its reading position and our conversation will be removed from this phone.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) {
                    Text("Delete", color = Maroon)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Keep") }
            }
        )
    }
}

// ======================================================================
// Reader
// ======================================================================

@Composable
fun ReaderScreen(controller: Controller) {
    val meta = controller.openMeta ?: return
    val context = LocalContext.current
    var input by remember { mutableStateOf("") }
    var showJump by remember { mutableStateOf(false) }
    var showVoices by remember { mutableStateOf(false) }
    var showChat by remember { mutableStateOf(true) }
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val micPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) pendingAction?.invoke()
        else controller.toast = "Microphone permission is needed to talk. You can still type."
        pendingAction = null
    }
    fun hasMic() = ContextCompat.checkSelfPermission(
        context, Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED
    fun requestMic(action: () -> Unit) {
        pendingAction = action
        micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
    ) {
        // Header
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { controller.closeDoc() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to library", tint = Ink)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    meta.title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Ink,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    "Page ${controller.currentPage} of ${controller.pageCount}",
                    fontSize = 13.sp, color = Maroon
                )
            }
            // Language toggle: Hindi first (Priority 1)
            Lang.entries.forEach { lang ->
                val selected = meta.lang == lang
                Surface(
                    color = if (selected) Maroon else Color.Transparent,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.clip(RoundedCornerShape(20.dp))
                        .clickable { controller.setLang(lang) }
                ) {
                    Text(
                        lang.label, fontSize = 14.sp,
                        color = if (selected) Cream else Maroon,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }

        // Current page text, live sentence highlight
        PageText(controller, Modifier.weight(1f))

        // Transport controls
        Column(Modifier.padding(horizontal = 16.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { controller.prevSentence() }) {
                    Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous sentence", tint = Ink, modifier = Modifier.size(30.dp))
                }
                Box(
                    Modifier.size(68.dp).clip(CircleShape).background(Maroon)
                        .clickable { if (controller.playing) controller.pause() else controller.play() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (controller.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (controller.playing) "Pause" else "Read aloud",
                        tint = Cream, modifier = Modifier.size(38.dp)
                    )
                }
                IconButton(onClick = { controller.nextSentence() }) {
                    Icon(Icons.Filled.SkipNext, contentDescription = "Next sentence", tint = Ink, modifier = Modifier.size(30.dp))
                }
            }
            Text(
                when {
                    controller.playing -> "Reading aloud… tap pause and I will remember the exact word."
                    controller.listening -> "Listening… ${controller.partialHeard}"
                    controller.talkingMode -> "Talking mode on — speak, I am listening."
                    else -> "Paused at page ${controller.currentPage}. Play resumes from the exact word."
                },
                fontSize = 13.sp, color = Ink.copy(alpha = 0.65f),
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp)
            )
            Spacer(Modifier.height(8.dp))

            // Secondary actions
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SmallAction(Icons.Filled.RestartAlt, "Start over", Modifier.weight(1f)) {
                    controller.startFromBeginning()
                }
                SmallAction(Icons.Filled.FindInPage, "Go to page", Modifier.weight(1f)) { showJump = true }
                SmallAction(Icons.Filled.Summarize, "Summary", Modifier.weight(1f)) {
                    controller.handleInput(
                        if (meta.lang == Lang.HINDI) "इस पेज का सार बताओ" else "summarize this page",
                        spoken = false
                    )
                    showChat = true
                }
                SmallAction(Icons.Filled.RecordVoiceOver, "Voice", Modifier.weight(1f)) { showVoices = true }
            }
            Spacer(Modifier.height(6.dp))

            // Speed
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Speed", fontSize = 13.sp, color = Ink.copy(alpha = 0.7f))
                Slider(
                    value = meta.speed,
                    onValueChange = { controller.setSpeed(it) },
                    valueRange = 0.6f..1.8f,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    colors = SliderDefaults.colors(thumbColor = Maroon, activeTrackColor = Gold)
                )
                Text("${"%.2f".format(meta.speed)}×", fontSize = 13.sp, color = Maroon)
            }
        }

        // Chat + input
        if (showChat) ChatPanel(controller, Modifier.height(190.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { showChat = !showChat }) {
                Icon(
                    Icons.Filled.Forum, contentDescription = "Show or hide conversation",
                    tint = if (showChat) Maroon else Ink.copy(alpha = 0.5f)
                )
            }
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = {
                    Text(
                        if (meta.lang == Lang.HINDI) "सवाल पूछिए या कहिए: पेज 12 पढ़ो"
                        else "Ask a question, or say: read page 12",
                        fontSize = 14.sp
                    )
                },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(24.dp),
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Maroon, unfocusedBorderColor = SoftLine,
                    focusedContainerColor = Paper, unfocusedContainerColor = Paper
                )
            )
            Spacer(Modifier.width(6.dp))
            // Talking mode toggle
            Box(
                Modifier.size(48.dp).clip(CircleShape)
                    .background(if (controller.talkingMode) Gold else Maroon.copy(alpha = 0.12f))
                    .clickable {
                        controller.toggleTalkingMode(hasMic()) {
                            requestMic { controller.toggleTalkingMode(true) {} }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (controller.listening) Icons.Filled.GraphicEq else Icons.Filled.Mic,
                    contentDescription = "Talking mode",
                    tint = if (controller.talkingMode) Ink else Maroon,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(Modifier.width(6.dp))
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(Maroon)
                    .clickable {
                        if (input.isNotBlank()) {
                            controller.handleInput(input, spoken = false)
                            input = ""
                            showChat = true
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = Cream, modifier = Modifier.size(22.dp))
            }
        }
    }

    if (showJump) {
        var pageText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showJump = false },
            title = { Text("Go to page") },
            text = {
                Column {
                    Text("This book has ${controller.pageCount} pages.", fontSize = 14.sp)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = pageText,
                        onValueChange = { pageText = it.filter { c -> c.isDigit() } },
                        label = { Text("Page number") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pageText.toIntOrNull()?.let { controller.jumpToPage(it, thenRead = true) }
                    showJump = false
                }) { Text("Read from there", color = Maroon) }
            },
            dismissButton = {
                TextButton(onClick = { showJump = false }) { Text("Cancel") }
            }
        )
    }

    if (showVoices) {
        val voices = remember(meta.lang, controller.ttsReady) {
            controller.speech.voicesFor(meta.lang)
        }
        AlertDialog(
            onDismissRequest = { showVoices = false },
            title = { Text(if (meta.lang == Lang.HINDI) "हिन्दी आवाज़ चुनिए" else "Choose a voice") },
            text = {
                if (voices.isEmpty()) {
                    Text(
                        "No ${meta.lang.label} voice is installed on this phone yet. " +
                            "Install it free from Settings → Languages → Text-to-speech output."
                    )
                } else {
                    LazyColumn(Modifier.heightIn(max = 340.dp)) {
                        item {
                            VoiceRow("Default voice", meta.voiceName == null) {
                                controller.setVoice(null); showVoices = false
                            }
                        }
                        items(voices, key = { it.name }) { voice ->
                            VoiceRow(
                                label = voice.name.substringAfterLast('-').ifEmpty { voice.name } +
                                    if (voice.isNetworkConnectionRequired) " (online)" else " (offline)",
                                selected = meta.voiceName == voice.name
                            ) {
                                controller.setVoice(voice.name); showVoices = false
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showVoices = false }) { Text("Done", color = Maroon) }
            }
        )
    }
}

@Composable
fun SmallAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        color = Paper, shape = RoundedCornerShape(14.dp), shadowElevation = 1.dp,
        modifier = modifier.clip(RoundedCornerShape(14.dp)).clickable { onClick() }
    ) {
        Column(
            Modifier.padding(vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, contentDescription = label, tint = Maroon, modifier = Modifier.size(21.dp))
            Spacer(Modifier.height(3.dp))
            Text(label, fontSize = 11.5.sp, color = Ink)
        }
    }
}

@Composable
fun VoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .background(if (selected) Highlight else Color.Transparent)
            .clickable { onClick() }.padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (selected) Icons.Filled.RadioButtonChecked else Icons.Filled.RadioButtonUnchecked,
            contentDescription = null, tint = Maroon, modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(10.dp))
        Text(label, fontSize = 14.sp, color = Ink)
    }
}

@Composable
fun PageText(controller: Controller, modifier: Modifier = Modifier) {
    val page = controller.currentPage
    val pageSentences = remember(controller.sentences, page) {
        controller.sentences.withIndex().filter { it.value.page == page }
    }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val localIndex = pageSentences.indexOfFirst { it.index == controller.currentIndex }

    LaunchedEffect(controller.currentIndex, page) {
        if (localIndex >= 0) {
            scope.launch { listState.animateScrollToItem(localIndex) }
        }
    }

    Surface(
        color = Paper, shape = RoundedCornerShape(20.dp), shadowElevation = 2.dp,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        if (pageSentences.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                Text(
                    "Page $page has no readable text (it may be an image). " +
                        "Press next to continue.",
                    fontSize = 14.sp, color = Ink.copy(alpha = 0.6f), lineHeight = 20.sp
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(18.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                itemsIndexed(pageSentences, key = { _, item -> item.index }) { _, item ->
                    val isCurrent = item.index == controller.currentIndex
                    Text(
                        item.value.text,
                        fontSize = 17.sp, lineHeight = 26.sp,
                        color = if (isCurrent) Ink else Ink.copy(alpha = 0.72f),
                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isCurrent) Highlight else Color.Transparent)
                            .clickable {
                                controller.jumpToSentence(item.index)
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun ChatPanel(controller: Controller, modifier: Modifier = Modifier) {
    val listState = rememberLazyListState()
    LaunchedEffect(controller.chat.size) {
        if (controller.chat.isNotEmpty()) {
            listState.animateScrollToItem(controller.chat.lastIndex)
        }
    }
    Surface(
        color = Paper, shape = RoundedCornerShape(20.dp), shadowElevation = 1.dp,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        if (controller.chat.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                Text(
                    "Ask me anything about this book — by typing or tapping the mic.\n" +
                        "Try: “पेज 2 पढ़ो”, “इस पेज का सार बताओ”, or a question from the book.",
                    fontSize = 13.5.sp, lineHeight = 19.sp, color = Ink.copy(alpha = 0.6f)
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(controller.chat) { msg ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = if (msg.fromUser) Arrangement.End else Arrangement.Start
                    ) {
                        Surface(
                            color = if (msg.fromUser) Maroon else Cream,
                            shape = RoundedCornerShape(
                                topStart = 16.dp, topEnd = 16.dp,
                                bottomStart = if (msg.fromUser) 16.dp else 4.dp,
                                bottomEnd = if (msg.fromUser) 4.dp else 16.dp
                            ),
                            modifier = Modifier.fillMaxWidth(0.86f)
                        ) {
                            Text(
                                msg.text, fontSize = 14.sp, lineHeight = 20.sp,
                                color = if (msg.fromUser) Cream else Ink,
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
