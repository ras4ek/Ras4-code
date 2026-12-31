package com.ras4ek.ras4code.ui

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ras4ek.ras4code.Brain
import com.ras4ek.ras4code.data.ChatFile
import com.ras4ek.ras4code.data.Message
import com.ras4ek.ras4code.data.Part
import com.ras4ek.ras4code.data.str
import com.ras4ek.ras4code.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

fun thinkingLabel(v: String) = when (v) {
    "" -> tr("Авто", "Auto")
    "none" -> tr("Выкл", "Off")
    "minimal" -> tr("Минимум", "Minimal")
    "low" -> tr("Мало", "Low")
    "medium" -> tr("Средне", "Medium")
    "high" -> tr("Много", "High")
    "xhigh" -> tr("Очень много", "Extra high")
    "max" -> tr("Максимум", "Max")
    else -> v
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(brain: Brain, openDrawer: () -> Unit) {
    val id = brain.open
    val model = brain.currentModel()
    val running = id != null && brain.busy[id] == true
    var picker by remember { mutableStateOf(false) }
    var text by remember(id) { mutableStateOf(brain.draftText(id)) }
    val attachments = remember(id) {
        mutableStateListOf<String>().apply {
            addAll(brain.draftFiles(id).filter { File(it).isFile })
        }
    }
    var importing by remember(id) { mutableIntStateOf(0) }
    var viewing by remember { mutableStateOf<ChatFile?>(null) }
    var editing by remember(id) { mutableStateOf<Message?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val list = rememberLazyListState()
    val away by remember { derivedStateOf { list.firstVisibleItemIndex > 2 } }

    LaunchedEffect(brain.shared) {
        val s = brain.shared ?: return@LaunchedEffect
        text = s.first
        attachments.clear()
        attachments.addAll(s.second)
        brain.shared = null
    }
    LaunchedEffect(id) { if (id != null) list.scrollToItem(0) }
    LaunchedEffect(id, text, attachments.toList(), editing) {
        if (editing == null) brain.saveDraft(id, text, attachments.toList())
    }

    fun addUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch {
            importing++
            try {
                for (u in uris) {
                    val mime = runCatching { context.contentResolver.getType(u) }.getOrNull().orEmpty()
                    val path = if (mime.startsWith("image/")) (brain.importPicture(u) ?: brain.importFile(u)) else brain.importFile(u)
                    if (path != null && path !in attachments) attachments += path
                }
            } finally {
                importing--
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        CenterAlignedTopAppBar(
            navigationIcon = { IconButton(openDrawer) { Icon(Icons.Outlined.Menu, tr("Меню", "Menu")) } },
            title = {
                Column(
                    Modifier.clip(RoundedCornerShape(14.dp)).clickable(enabled = brain.ready) { picker = true }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(model?.name ?: if (brain.ready) tr("Выберите модель", "Pick a model") else "Ras4.Code",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 220.dp))
                        if (brain.ready) Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(20.dp))
                    }
                    model?.let { m ->
                        Text(brain.providerName(m.provider), style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            actions = {
                IconButton({ brain.openSession(null) }, enabled = id != null) { Icon(Icons.Outlined.EditNote, tr("Новый чат", "New chat")) }
            },
            colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
        )

        Box(Modifier.weight(1f).fillMaxWidth()) {
            val shown = brain.shown()
            when {
                !brain.ready -> Starting(brain)
                id == null || shown.isEmpty() -> Welcome(brain, onSuggestion = { text = it })
                else -> {
                    LaunchedEffect(shown.size) { list.animateScrollToItem(0) }
                    val lastAnswer = shown.lastOrNull { it.role == "assistant" }?.id
                    // a failed turn ends with the error twice: on the answer and on the turn's end
                    val repeated = shown.indices.filter { i ->
                        shown[i].role == "idle" && shown[i].error != null && shown.getOrNull(i - 1)?.error != null
                    }.map { shown[it].id }.toSet()
                    val reversed = shown.filter { it.id !in repeated }.asReversed()
                    LazyColumn(state = list, reverseLayout = true, modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (running && shown.last().role != "assistant") item(key = "dots") { Dots() }
                        items(reversed, key = { it.id }) { m ->
                            when (m.role) {
                                "user" -> UserBubble(m, onOpen = { viewing = it },
                                    onEdit = { editing = m; text = m.text; attachments.clear() })
                                "assistant" -> Answer(m, live = running && !m.done,
                                    last = !running && m.id == lastAnswer, again = { brain.again() },
                                    onOpen = { viewing = it })
                                "idle" -> if (m.error != null) ErrorCard(m.error) else if (m.outcome == "interrupted")
                                    Text(tr("Остановлено", "Stopped"), style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.outline)
                            }
                        }
                    }
                }
            }
            if (brain.ready && id != null && shown.isNotEmpty() && away) {
                FilledIconButton(
                    onClick = { scope.launch { list.animateScrollToItem(0) } },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp).size(40.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                ) { Icon(Icons.Outlined.KeyboardArrowDown, tr("К последнему сообщению", "Jump to latest"), Modifier.size(20.dp)) }
            }
        }

        Composer(
            brain = brain,
            text = text,
            onText = { text = it },
            attachments = attachments,
            importing = importing,
            editing = editing,
            cancelEdit = {
                editing = null
                text = brain.draftText(id)
                attachments.clear()
                attachments.addAll(brain.draftFiles(id).filter { File(it).isFile })
            },
            running = running,
            onPickPictures = { addUris(it) },
            onPickFiles = { addUris(it) },
            onOpenFile = { viewing = it },
            send = {
                val e = editing
                if (e != null) brain.resend(e, text) else brain.send(text, attachments.toList())
                brain.clearDraft(id)
                text = ""
                attachments.clear()
                editing = null
            },
            stop = { brain.stop() },
        )
    }

    if (picker) ModelSheet(brain) { picker = false }
    viewing?.let { FileViewerDialog(it) { viewing = null } }
    Asks(brain)
    brain.notice?.let { n ->
        AlertDialog(
            onDismissRequest = { brain.notice = null },
            title = { Text(tr("Не получилось", "That didn't work")) },
            text = { Text(n) },
            confirmButton = { TextButton({ brain.notice = null }) { Text("OK") } },
        )
    }
}

@Composable
private fun Starting(brain: Brain) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally) {
        Logo(72)
        Spacer(Modifier.height(24.dp))
        val err = brain.engineError
        if (err == null) {
            CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
            Text(tr("Запускаю opencode…", "Starting opencode…"), color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 14.dp))
        } else {
            Text(tr("opencode не запустился", "opencode didn't start"), style = MaterialTheme.typography.titleMedium)
            SelectionContainer {
                Text(err, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp))
            }
            Button({ brain.restart() }) { Text(tr("Ещё раз", "Try again")) }
        }
    }
}

@Composable
private fun Welcome(brain: Brain, onSuggestion: (String) -> Unit) {
    Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally) {
        Logo(72)
        Spacer(Modifier.height(16.dp))
        Text(tr("Чем помочь?", "How can I help?"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        if (brain.integrations.none { it.connected }) {
            Spacer(Modifier.height(8.dp))
            Text(tr("Бесплатные модели opencode работают сразу. Для остальных подключите OpenCode Go, Zen или другого провайдера.",
                "opencode's free models work right away. For the rest, connect OpenCode Go, Zen or another provider."),
                textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            OutlinedButton({ brain.screens.add("providers") }) { Text(tr("Провайдеры", "Providers")) }
        }
        Spacer(Modifier.height(16.dp))
        val tips = listOf(
            tr("Что ты умеешь?", "What can you do?"),
            tr("Прикрепи файл и разбери его", "Attach a file and look at it"),
            tr("Напиши пример на Kotlin", "Write a Kotlin example"),
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            for (t in tips) AssistChip(onClick = { onSuggestion(t) }, label = { Text(t) })
        }
    }
}

@Composable
fun Thumb(path: String, size: Int, modifier: Modifier = Modifier) {
    val bitmap by produceState<ImageBitmap?>(null, path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= size * 3) sample *= 2
                BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
            }.getOrNull()
        }
    }
    Box(modifier.size(size.dp).clip(RoundedCornerShape(14.dp))) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = Modifier.fillMaxSize()) {}
        bitmap?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun UserBubble(m: Message, onOpen: (ChatFile) -> Unit, onEdit: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        if (m.files.isNotEmpty()) FlowRow(
            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (f in m.files) {
                if (f.isImage && !f.isSvg) Thumb(f.path, 132, Modifier.clip(RoundedCornerShape(14.dp)).clickable { onOpen(f) })
                else FileCard(f, user = true, onClick = { onOpen(f) })
            }
        }
        if (m.text.isNotEmpty()) Box {
            val shape = RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp)
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer, shape = shape,
                modifier = Modifier.widthIn(max = 320.dp).clip(shape).combinedClickable(onClick = {}, onLongClick = { menu = true }),
            ) {
                Text(m.text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp))
            }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem(text = { Text(tr("Копировать", "Copy")) },
                    leadingIcon = { Icon(Icons.Outlined.ContentCopy, null, tint = Ras4Copy) },
                    onClick = { clipboard.setText(AnnotatedString(m.text)); menu = false })
                DropdownMenuItem(text = { Text(tr("Изменить", "Edit")) }, leadingIcon = { Icon(Icons.Outlined.Edit, null) },
                    onClick = { menu = false; onEdit() })
            }
        }
    }
}

@Composable
private fun Dots() {
    val t = rememberInfiniteTransition(label = "dots")
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.padding(vertical = 10.dp)) {
        for (i in 0 until 3) {
            val a by t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(600, delayMillis = i * 150), RepeatMode.Reverse), label = "d$i")
            Surface(color = MaterialTheme.colorScheme.primary, shape = CircleShape, modifier = Modifier.size(8.dp).alpha(a)) {}
        }
    }
}

private fun seconds(ms: Long) = ((ms + 500) / 1000).coerceAtLeast(1)

private fun tokens(n: Long) = when {
    n >= 1_000_000 -> "%.1fM".format(n / 1e6)
    n >= 10_000 -> "${n / 1000}k"
    n >= 1000 -> "%.1fk".format(n / 1e3)
    else -> n.toString()
}

@Composable
private fun ErrorCard(e: String) {
    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp)) {
            Icon(Icons.Outlined.ErrorOutline, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onErrorContainer)
            Text(e, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(start = 10.dp))
        }
    }
}

@Composable
private fun Thoughts(p: Part.Reasoning, live: Boolean) {
    var open by remember { mutableStateOf(false) }
    if (p.text.isBlank()) return
    Column {
        Row(
            Modifier.clip(RoundedCornerShape(12.dp)).clickable { open = !open }.padding(vertical = 6.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Psychology, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
            Text(
                if (live) tr("Думает…", "Thinking…")
                else if (p.ms > 0) tr("Думал ${seconds(p.ms)} с", "Thought for ${seconds(p.ms)} s")
                else tr("Размышления", "Thoughts"),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp),
            )
            Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AnimatedVisibility(open || live) {
            Row(Modifier.height(IntrinsicSize.Min).padding(start = 12.dp, top = 4.dp, bottom = 4.dp)) {
                Box(Modifier.padding(end = 12.dp).width(2.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
                Text(
                    if (live && !open) p.text.takeLast(600) else p.text.trim(),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (live && !open) 6 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** What a tool did, in one line; the details open on tap. */
private fun summary(t: Part.Tool): String {
    val i = t.input
    val arg = i.str("command") ?: i.str("filePath")?.substringAfterLast('/') ?: i.str("path")?.substringAfterLast('/')
        ?: i.str("pattern") ?: i.str("url") ?: i.str("query") ?: i.str("description")
    return if (arg != null) "${t.name}: $arg" else t.name
}

@Composable
private fun ToolCard(t: Part.Tool) {
    var open by remember { mutableStateOf(false) }
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { open = !open }) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                when (t.status) {
                    "completed" -> Icon(Icons.Outlined.TaskAlt, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                    "error" -> Icon(Icons.Outlined.ErrorOutline, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                    else -> CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                }
                Text(summary(t), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp).weight(1f))
                Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            AnimatedVisibility(open) {
                val body = listOfNotNull(t.input.toString(2).takeIf { t.input.length() > 0 }, t.error, t.output.ifBlank { null })
                    .joinToString("\n\n")
                Text(body.take(6000), fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()))
            }
        }
    }
}

/** A chat_send_file tool result, turned back into the file card the agent wanted to show. */
private fun sentFile(t: Part.Tool): Pair<ChatFile, String?>? {
    if (t.status != "completed") return null
    if (!t.name.contains("send_file", ignoreCase = true)) return null
    val out = t.output.trim()
    val start = out.indexOf('{')
    val end = out.lastIndexOf('}')
    if (start < 0 || end <= start) return null
    val json = runCatching { JSONObject(out.substring(start, end + 1)) }.getOrNull() ?: return null
    if (!json.optBoolean("ok")) return null
    val path = json.str("path")?.takeIf { it.isNotBlank() } ?: return null
    val file = File(path)
    if (!file.isFile) return null
    val name = json.str("name")?.takeIf { it.isNotBlank() } ?: file.name
    val mime = json.str("mime")?.takeIf { it.isNotBlank() } ?: ChatFile.mimeOf(name)
    val size = json.optLong("size", file.length()).takeIf { it > 0 } ?: file.length()
    val caption = json.str("caption")?.takeIf { it.isNotBlank() }
    return ChatFile(file.absolutePath, name, mime, size) to caption
}

@Composable
private fun Answer(m: Message, live: Boolean, last: Boolean, again: () -> Unit, onOpen: (ChatFile) -> Unit) {
    val clipboard = LocalClipboardManager.current
    val text = m.parts.filterIsInstance<Part.Text>().joinToString("\n\n") { it.text }.trim()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        m.parts.forEachIndexed { i, p ->
            when (p) {
                is Part.Reasoning -> Thoughts(p, live && i == m.parts.lastIndex)
                is Part.Text -> {
                    // some models write their thinking into the answer itself, between <think> tags
                    val t = p.text.trimStart()
                    if (t.startsWith("<think>")) {
                        val end = t.indexOf("</think>")
                        val thought = if (end < 0) t.removePrefix("<think>") else t.substring(7, end)
                        Thoughts(Part.Reasoning(thought, 0), live && end < 0)
                        val rest = if (end < 0) "" else t.substring(end + 8).trim()
                        if (rest.isNotEmpty()) SelectionContainer { Markdown(rest) }
                    } else if (p.text.isNotBlank()) SelectionContainer { Markdown(p.text.trim()) }
                }
                is Part.Tool -> {
                    val sent = sentFile(p)
                    if (sent != null) FileCard(sent.first, caption = sent.second, agent = true, onClick = { onOpen(sent.first) })
                    else ToolCard(p)
                }
            }
        }
        if (live && m.parts.isEmpty()) Dots()
        m.error?.let { ErrorCard(it) }
        if (!live && (text.isNotEmpty() || last)) Row(verticalAlignment = Alignment.CenterVertically) {
            val small = Modifier.size(36.dp)
            val tint = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
            if (text.isNotEmpty()) CopyIconButton(text, small, iconSize = 18.dp)
            if (last) IconButton(again, small, colors = tint) {
                Icon(Icons.Outlined.Refresh, tr("Ответить заново", "Answer again"), Modifier.size(19.dp))
            }
            val info = listOfNotNull(m.model, if (m.tokensOut > 0) "${tokens(m.tokensIn)} → ${tokens(m.tokensOut)}" else null)
                .joinToString(" · ")
            Text(info, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp))
        }
    }
}

@Composable
private fun Composer(
    brain: Brain,
    text: String,
    onText: (String) -> Unit,
    attachments: MutableList<String>,
    importing: Int,
    editing: Message?,
    cancelEdit: () -> Unit,
    running: Boolean,
    onPickPictures: (List<Uri>) -> Unit,
    onPickFiles: (List<Uri>) -> Unit,
    onOpenFile: (ChatFile) -> Unit,
    send: () -> Unit,
    stop: () -> Unit,
) {
    val model = brain.currentModel()
    val pickPictures = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(6)) { onPickPictures(it) }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { onPickFiles(it) }
    var attachMenu by remember { mutableStateOf(false) }
    val canSend = brain.ready && model != null && (text.isNotBlank() || attachments.isNotEmpty() || editing != null)
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
    ) {
        Column(Modifier.padding(6.dp)) {
            editing?.let {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 14.dp)) {
                    Icon(Icons.Outlined.Edit, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(tr("Изменение сообщения", "Editing a message"), style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 6.dp).weight(1f))
                    IconButton(cancelEdit, Modifier.size(32.dp)) { Icon(Icons.Outlined.Close, tr("Отмена", "Cancel"), Modifier.size(18.dp)) }
                }
            }
            if (editing == null && (attachments.isNotEmpty() || importing > 0)) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (p in attachments.toList()) {
                        val file = ChatFile.of(p)
                        if (file != null && !(file.isImage && !file.isSvg)) {
                            FileCard(
                                file, dense = true, onClick = { onOpenFile(file) },
                                trailing = {
                                    Surface(
                                        color = Color.Black.copy(alpha = 0.45f), shape = CircleShape,
                                        modifier = Modifier.size(24.dp).clip(CircleShape).clickable { attachments.remove(p) },
                                    ) { Icon(Icons.Outlined.Close, null, tint = Color.White, modifier = Modifier.padding(5.dp)) }
                                },
                            )
                        } else Box {
                            Thumb(p, 64)
                            Surface(
                                color = Color.Black.copy(alpha = 0.55f), shape = CircleShape,
                                modifier = Modifier.align(Alignment.TopEnd).padding(3.dp).size(20.dp).clip(CircleShape).clickable { attachments.remove(p) },
                            ) { Icon(Icons.Outlined.Close, null, tint = Color.White, modifier = Modifier.padding(3.dp)) }
                        }
                    }
                    if (importing > 0) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 6.dp)) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(
                            tr("Добавляю…", "Adding…"), style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp),
                        )
                    }
                }
            }
            TextField(
                value = text, onValueChange = onText,
                placeholder = { Text(tr("Сообщение", "Message")) },
                maxLines = 8,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (editing == null) Box {
                    IconButton({ attachMenu = true }) { Icon(Icons.Outlined.AttachFile, tr("Прикрепить", "Attach")) }
                    DropdownMenu(attachMenu, { attachMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(tr("Фото и картинки", "Photos and images")) },
                            leadingIcon = { Icon(Icons.Outlined.AddPhotoAlternate, null) },
                            onClick = {
                                attachMenu = false
                                pickPictures.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(tr("Любой файл", "Any file")) },
                            leadingIcon = { Icon(Icons.Outlined.AttachFile, null) },
                            onClick = { attachMenu = false; pickFiles.launch(arrayOf("*/*")) },
                        )
                    }
                }
                if (model != null && model.variants.isNotEmpty()) ThinkingChip(brain)
                if (model != null && brain.isLocal(model)) {
                    val tools = brain.prefs.localTools
                    Surface(
                        color = if (tools) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.clip(RoundedCornerShape(18.dp)).clickable { brain.setLocalTools(!tools) },
                    ) {
                        Row(Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Build, null, Modifier.size(16.dp))
                            Text(if (tools) tr("Агент", "Agent") else tr("Чат", "Chat"), style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                }
                if (editing == null) Box(Modifier.weight(1f)) { FolderChip(brain) } else Spacer(Modifier.weight(1f))
                if (running) FilledIconButton(stop) { Icon(Icons.Outlined.Stop, tr("Остановить", "Stop")) }
                else FilledIconButton(send, enabled = canSend) {
                    Icon(Icons.AutoMirrored.Outlined.Send, tr("Отправить", "Send"), Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun ThinkingChip(brain: Brain) {
    val model = brain.currentModel() ?: return
    var menu by remember { mutableStateOf(false) }
    val now = brain.variantOf(model)
    Box {
        Surface(
            color = if (now.isEmpty()) Color.Transparent else MaterialTheme.colorScheme.secondaryContainer,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.clip(RoundedCornerShape(18.dp)).clickable { menu = true },
        ) {
            Row(Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Psychology, null, Modifier.size(18.dp))
                Text(thinkingLabel(now), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 6.dp))
            }
        }
        DropdownMenu(menu, { menu = false }) {
            Text(tr("Размышления", "Thinking"), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            for (v in listOf("") + model.variants) DropdownMenuItem(
                text = { Text(thinkingLabel(v), fontWeight = if (v == now) FontWeight.Bold else FontWeight.Normal) },
                onClick = { brain.setVariant(model, v); menu = false },
            )
        }
    }
}

/** opencode asking before a tool runs, or a question the model put as a form. */
@Composable
private fun Asks(brain: Brain) {
    val ask = brain.asks.firstOrNull { it.session == brain.open }
    if (ask != null) {
        AlertDialog(
            onDismissRequest = {},
            icon = { Icon(Icons.Outlined.Build, null) },
            title = { Text(tr("Разрешить: ${ask.action}?", "Allow ${ask.action}?")) },
            text = {
                Column {
                    ask.message?.let { Text(it) }
                    for (r in ask.resources.take(6)) Text(r, fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                        modifier = Modifier.padding(top = 6.dp))
                }
            },
            confirmButton = {
                Row {
                    TextButton({ brain.reply(ask, "always") }) { Text(tr("Всегда", "Always")) }
                    TextButton({ brain.reply(ask, "once") }) { Text(tr("Разрешить", "Allow")) }
                }
            },
            dismissButton = { TextButton({ brain.reply(ask, "reject") }) { Text(tr("Запретить", "Deny")) } },
        )
        return
    }
    val form = brain.forms.firstOrNull() ?: return
    FormDialog(form, onAnswer = { brain.answer(form, it) }, onCancel = { brain.dismiss(form) })
}
