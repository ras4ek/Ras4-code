package com.ras4ek.ras4code.ui

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Done
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.ras4ek.ras4code.data.ChatFile
import com.ras4ek.ras4code.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Red copy icon button used everywhere a copy action exists. */
@Composable
fun CopyIconButton(
    text: String,
    modifier: Modifier = Modifier,
    iconSize: Dp = 18.dp,
    tint: Color = Ras4Copy,
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1600); copied = false } }
    IconButton(onClick = { clipboard.setText(AnnotatedString(text)); copied = true }, modifier = modifier) {
        Icon(
            if (copied) Icons.Outlined.Done else Icons.Outlined.ContentCopy,
            if (copied) tr("Скопировано", "Copied") else tr("Копировать", "Copy"),
            Modifier.size(iconSize),
            tint = if (copied) Color(0xFF34D399) else tint,
        )
    }
}

@Composable
fun FileBadge(file: ChatFile, size: Int = 42) {
    val accent = when {
        file.isPdf -> Color(0xFFEF4444)
        file.isImage -> Color(0xFFF59E0B)
        file.ext in setOf("zip", "rar", "7z", "tar", "gz", "apk") -> Color(0xFF8B5CF6)
        file.isText -> Color(0xFF38BDF8)
        else -> Color(0xFF22C55E)
    }
    val label = when {
        file.isPdf -> "PDF"
        file.ext.isEmpty() -> "FILE"
        else -> file.ext.take(4).uppercase()
    }
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape((size * 0.28f).dp)).background(accent.copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center,
    ) {
        if (file.isImage) Icon(Icons.Outlined.Image, null, Modifier.size((size * 0.55f).dp), tint = accent)
        else Text(
            label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Black, fontSize = (size * 0.27f).sp),
            color = accent, maxLines = 1,
        )
    }
}

@Composable
fun FileCard(
    file: ChatFile,
    caption: String? = null,
    agent: Boolean = false,
    user: Boolean = false,
    dense: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    val bg = if (user) scheme.secondaryContainer else scheme.surfaceContainerHigh
    val border = if (agent) BorderStroke(1.dp, scheme.primary.copy(alpha = 0.7f)) else null
    val content = if (user) scheme.onSecondaryContainer else scheme.onSurface
    val sub = if (user) scheme.onSecondaryContainer.copy(alpha = 0.75f) else scheme.onSurfaceVariant
    Surface(
        color = bg, shape = shape, border = border,
        modifier = Modifier.widthIn(max = if (dense) 240.dp else 310.dp).clip(shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            FileBadge(file, if (dense) 36 else 42)
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                Text(file.name, style = MaterialTheme.typography.titleSmall, color = content, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    file.sizeText,
                    style = MaterialTheme.typography.labelSmall, color = sub,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (!caption.isNullOrBlank()) Text(
                    caption, style = MaterialTheme.typography.bodySmall, color = sub,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (trailing != null) Box(Modifier.padding(start = 2.dp)) { trailing() }
            else if (onClick != null) Icon(Icons.Outlined.ChevronRight, null, Modifier.padding(start = 2.dp).size(18.dp), tint = sub)
        }
    }
}

/** Full-screen file viewer with three modes: preview, code and download/copy/share. */
@Composable
fun FileViewerDialog(file: ChatFile, onClose: () -> Unit) {
    var tab by remember(file.path) { mutableIntStateOf(0) }
    val exists = remember(file.path) { File(file.path).isFile }
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).padding(start = 6.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClose) { Icon(Icons.Outlined.Close, tr("Закрыть", "Close")) }
                    FileBadge(file, 36)
                    Column(Modifier.padding(start = 8.dp).weight(1f)) {
                        Text(file.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${file.sizeText} · ${file.mime}",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ViewerTab(tr("Просмотр", "Preview"), Icons.Outlined.Visibility, tab == 0, Modifier.weight(1f)) { tab = 0 }
                    ViewerTab(tr("Код", "Code"), Icons.Outlined.Code, tab == 1, Modifier.weight(1f)) { tab = 1 }
                    ViewerTab(tr("Скачать", "Download"), Icons.Outlined.Download, tab == 2, Modifier.weight(1f)) { tab = 2 }
                }
                Box(Modifier.fillMaxWidth().weight(1f).navigationBarsPadding()) {
                    when {
                        !exists -> CenterNote(tr("Файл не найден на телефоне", "The file isn't on the phone anymore"), null)
                        tab == 0 -> PreviewTab(file)
                        tab == 1 -> CodeTab(file)
                        else -> DownloadTab(file)
                    }
                }
            }
        }
    }
}

@Composable
private fun ViewerTab(label: String, icon: ImageVector, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        color = if (selected) scheme.primaryContainer else scheme.surfaceContainerLow,
        contentColor = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick),
    ) {
        Row(Modifier.padding(horizontal = 6.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Icon(icon, null, Modifier.size(17.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 5.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun CenterNote(text: String, sub: String?) {
    Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun LoadingNote() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
    }
}

// ---- preview ----

@Composable
private fun PreviewTab(file: ChatFile) {
    when {
        file.isImage && !file.isSvg -> ImagePreview(file)
        file.isPdf -> PdfPreview(file)
        file.isHtml || file.isSvg -> WebFilePreview(file)
        file.isMarkdown -> MarkdownPreview(file)
        file.isText -> TextFilePreview(file)
        else -> {
            Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                FileBadge(file, 72)
                Text(
                    tr("Такой файл нельзя показать здесь", "This file can't be previewed here"),
                    style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 16.dp),
                )
                Text(
                    tr("Откройте вкладку «Скачать», чтобы сохранить его, поделиться им или открыть в другом приложении.",
                        "Open the Download tab to save it, share it or open it in another app."),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun ImagePreview(file: ChatFile) {
    val bitmap by produceState<ImageBitmap?>(null, file.path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, bounds)
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 2048) sample *= 2
                BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
            }.getOrNull()
        }
    }
    val b = bitmap
    if (b == null) LoadingNote()
    else Box(
        Modifier.fillMaxSize().padding(10.dp).clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.Image(b, contentDescription = file.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
    }
}

private class PdfPage(val page: ImageBitmap?, val pages: Int, val error: String?)

@Composable
private fun PdfPreview(file: ChatFile) {
    var page by remember(file.path) { mutableIntStateOf(0) }
    var count by remember(file.path) { mutableIntStateOf(1) }
    val result by produceState<PdfPage?>(null, file.path, page) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                var fd: ParcelFileDescriptor? = null
                var renderer: PdfRenderer? = null
                try {
                    fd = ParcelFileDescriptor.open(File(file.path), ParcelFileDescriptor.MODE_READ_ONLY)
                    renderer = PdfRenderer(fd)
                    val n = renderer.pageCount
                    if (n <= 0) {
                        PdfPage(null, 0, tr("Пустой PDF", "Empty PDF"))
                    } else {
                        val idx = page.coerceIn(0, n - 1)
                        val p = renderer.openPage(idx)
                        try {
                            val scale = 1400f / p.width.coerceAtLeast(1)
                            val w = (p.width * scale).toInt().coerceAtLeast(1)
                            val h = (p.height * scale).toInt().coerceAtLeast(1)
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(android.graphics.Color.WHITE)
                            p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            PdfPage(bmp.asImageBitmap(), n, null)
                        } finally {
                            runCatching { p.close() }
                        }
                    }
                } finally {
                    runCatching { renderer?.close() }
                    runCatching { fd?.close() }
                }
            }.getOrElse { PdfPage(null, 0, it.message ?: tr("Не удалось открыть PDF", "Couldn't open the PDF")) }
        }
    }
    val r = result
    if (r == null) { LoadingNote(); return }
    LaunchedEffect(r.pages) { if (r.pages > 0) count = r.pages }
    val bmp = r.page
    if (bmp == null) { CenterNote(r.error ?: tr("Не удалось открыть PDF", "Couldn't open the PDF"), null); return }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(8.dp)) {
            androidx.compose.foundation.Image(bmp, contentDescription = file.name, contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth())
        }
        if (count > 1) Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = { if (page > 0) page-- }, enabled = page > 0) { Text(tr("Назад", "Previous")) }
            Text("${page + 1} / $count", Modifier.padding(horizontal = 10.dp), style = MaterialTheme.typography.labelLarge)
            TextButton(onClick = { if (page < count - 1) page++ }, enabled = page < count - 1) { Text(tr("Вперёд", "Next")) }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebFilePreview(file: ChatFile) {
    val content by produceState<String?>(null, file.path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val text = readTextCapped(File(file.path), 2_000_000) ?: ""
                if (file.isSvg) {
                    "<!doctype html><html><head><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
                        "<style>html,body{margin:0;padding:0;background:#fff;display:flex;justify-content:center;align-items:center;min-height:100vh}img{max-width:100%;height:auto}</style>" +
                        "</head><body><img src=\"data:image/svg+xml;base64," +
                        android.util.Base64.encodeToString(text.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP) + "\"></body></html>"
                } else text
            }.getOrNull()
        }
    }
    val html = content
    if (html == null) { LoadingNote(); return }
    var web by remember { mutableStateOf<WebView?>(null) }
    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true
                settings.builtInZoomControls = true
                settings.displayZoomControls = false
                setBackgroundColor(android.graphics.Color.WHITE)
                webViewClient = WebViewClient()
                loadDataWithBaseURL("https://localhost/", html, "text/html", "utf-8", null)
                web = this
            }
        },
        modifier = Modifier.fillMaxSize(),
    )
    DisposableEffect(Unit) {
        onDispose {
            runCatching { web?.stopLoading() }
            runCatching { web?.destroy() }
        }
    }
}

@Composable
private fun MarkdownPreview(file: ChatFile) {
    val text by produceState<String?>(null, file.path) {
        value = withContext(Dispatchers.IO) { runCatching { readTextCapped(File(file.path), 600_000) }.getOrNull() }
    }
    val t = text
    if (t == null) LoadingNote()
    else SelectionContainer {
        Markdown(t, modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp))
    }
}

@Composable
private fun TextFilePreview(file: ChatFile) {
    val text by produceState<String?>(null, file.path) {
        value = withContext(Dispatchers.IO) { runCatching { readTextCapped(File(file.path), 400_000) }.getOrNull() }
    }
    val t = text
    if (t == null) LoadingNote()
    else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp)) {
        SelectionContainer {
            Text(t, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace, lineHeight = 20.sp)
        }
        if (File(file.path).length() > 400_000) Text(
            tr("Показано начало файла (400 КБ).", "Showing the start of the file (400 KB)."),
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}

// ---- code ----

@Composable
private fun CodeTab(file: ChatFile) {
    val loaded by produceState<Pair<String?, Boolean>?>(null, file.path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val f = File(file.path)
                if (file.isText) {
                    val text = readTextCapped(f, 300_000)
                    if (text != null) text to true else hexDump(f) to false
                } else hexDump(f) to false
            }.getOrNull()
        }
    }
    val data = loaded
    if (data == null) { LoadingNote(); return }
    val raw = data.first ?: ""
    val isCode = data.second
    val highlighted = if (isCode) rememberHighlighted(raw, file.ext) else null
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = RoundedCornerShape(8.dp)) {
                Text(
                    if (isCode) file.ext.ifEmpty { "text" } else "hex",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            Text(
                if (isCode) tr("Подсветка синтаксиса", "Syntax highlighted") else tr("Двоичный файл", "Binary file"),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp).weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            CopyIconButton(raw, iconSize = 19.dp)
        }
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 16.dp)) {
            SelectionContainer {
                if (highlighted != null) Text(
                    highlighted, fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 19.sp,
                    softWrap = false, color = MaterialTheme.colorScheme.onSurface,
                ) else Text(
                    raw, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 17.sp,
                    softWrap = false, color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

// ---- download / copy / share ----

@Composable
private fun DownloadTab(file: ChatFile) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val text by produceState<String?>(null, file.path) {
        value = withContext(Dispatchers.IO) {
            if (file.isText) runCatching { readTextCapped(File(file.path), 2_000_000) }.getOrNull() else null
        }
    }
    var status by remember(file.path) { mutableStateOf<String?>(null) }
    var working by remember(file.path) { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FileBadge(file, 54)
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(file.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${file.sizeText} · ${file.mime}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val content = text
        if (content != null) Button(
            onClick = { clipboard.setText(AnnotatedString(content)); status = tr("Текст скопирован", "Text copied") },
            colors = ButtonDefaults.buttonColors(containerColor = Ras4Copy),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Outlined.ContentCopy, null, Modifier.size(18.dp))
            Text(tr("Копировать текст", "Copy text"), Modifier.padding(start = 8.dp))
        }
        OutlinedButton(
            onClick = { clipboard.setText(AnnotatedString(file.path)); status = tr("Путь скопирован", "Path copied") },
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Ras4Copy),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Outlined.ContentCopy, null, Modifier.size(18.dp))
            Text(tr("Копировать путь", "Copy path"), Modifier.padding(start = 8.dp))
        }
        Button(
            onClick = {
                working = true
                scope.launch {
                    val res = withContext(Dispatchers.IO) { saveToDownloads(context, file) }
                    status = res.fold(
                        { tr("Сохранено в Downloads/$it", "Saved to Downloads/$it") },
                        { tr("Не получилось сохранить: ${it.message ?: "ошибка"}", "Couldn't save: ${it.message ?: "error"}") },
                    )
                    working = false
                }
            },
            enabled = !working,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (working) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else Icon(Icons.Outlined.Download, null, Modifier.size(18.dp))
            Text(tr("Скачать в Downloads", "Save to Downloads"), Modifier.padding(start = 8.dp))
        }
        OutlinedButton(
            onClick = { openFile(context, file, share = true) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Outlined.Share, null, Modifier.size(18.dp))
            Text(tr("Поделиться", "Share"), Modifier.padding(start = 8.dp))
        }
        OutlinedButton(
            onClick = { openFile(context, file, share = false) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Outlined.OpenInNew, null, Modifier.size(18.dp))
            Text(tr("Открыть в другом приложении", "Open in another app"), Modifier.padding(start = 8.dp))
        }
        status?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp))
        }
        Spacer(Modifier.height(16.dp))
    }
}

private fun openFile(context: Context, file: ChatFile, share: Boolean) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", File(file.path))
        val intent = if (share) {
            Intent(Intent.ACTION_SEND).apply {
                type = file.mime.ifBlank { "*/*" }
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, file.name)
            }
        } else {
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, file.mime.ifBlank { "*/*" })
            }
        }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(if (share) Intent.createChooser(intent, file.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) else intent)
    }.onFailure {
        Toast.makeText(context, it.message ?: "?", Toast.LENGTH_SHORT).show()
    }
}

private fun saveToDownloads(context: Context, file: ChatFile): Result<String> = runCatching {
    val src = File(file.path)
    if (!src.isFile) error(tr("Файл не найден", "The file isn't there"))
    val name = file.name.ifBlank { src.name }
    if (Build.VERSION.SDK_INT >= 29) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, file.mime.ifBlank { "application/octet-stream" })
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Ras4.Code")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error(tr("Хранилище недоступно", "Storage isn't available"))
        try {
            resolver.openOutputStream(uri)!!.use { out -> src.inputStream().use { it.copyTo(out) } }
            val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
        } catch (e: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
        "Ras4.Code/$name"
    } else {
        @Suppress("DEPRECATION")
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Ras4.Code")
        if (!dir.isDirectory && !dir.mkdirs()) error(tr("Нет доступа к Downloads", "No access to Downloads"))
        var out = File(dir, name)
        var n = 1
        while (out.exists()) {
            val base = name.substringBeforeLast('.', name)
            val ext = name.substringAfterLast('.', "")
            out = File(dir, if (ext.isNotEmpty() && ext != name) "$base (${n++}).$ext" else "$base (${n++})")
        }
        src.inputStream().use { ins -> out.outputStream().use { ins.copyTo(it) } }
        android.media.MediaScannerConnection.scanFile(context, arrayOf(out.absolutePath), null, null)
        "Ras4.Code/${out.name}"
    }
}

// ---- small helpers ----

private fun readTextCapped(file: File, maxBytes: Int): String? = runCatching {
    if (!file.isFile) return null
    val bytes = if (file.length() > maxBytes) {
        file.inputStream().use { ins ->
            val buf = ByteArray(maxBytes)
            var at = 0
            while (at < maxBytes) {
                val n = ins.read(buf, at, maxBytes - at)
                if (n < 0) break
                at += n
            }
            buf.copyOf(at)
        }
    } else file.readBytes()
    if (isBinary(bytes)) null else bytes.toString(Charsets.UTF_8)
}.getOrNull()

private fun isBinary(bytes: ByteArray): Boolean {
    val check = minOf(bytes.size, 4096)
    var strange = 0
    for (i in 0 until check) {
        val b = bytes[i].toInt() and 0xFF
        if (b == 0) return true
        if (b < 9 || (b in 14..31 && b != 27)) strange++
    }
    return check > 0 && strange > check / 12
}

private fun hexDump(file: File): String {
    val max = 8192
    val bytes = runCatching {
        file.inputStream().use { ins ->
            val b = ByteArray(max)
            var at = 0
            while (at < max) {
                val n = ins.read(b, at, max - at)
                if (n < 0) break
                at += n
            }
            b.copyOf(at)
        }
    }.getOrDefault(ByteArray(0))
    if (bytes.isEmpty()) return tr("Файл пустой", "The file is empty")
    val sb = StringBuilder()
    var i = 0
    while (i < bytes.size) {
        val end = minOf(i + 16, bytes.size)
        sb.append("%08x  ".format(i))
        for (j in i until i + 16) {
            if (j < end) sb.append("%02x ".format(bytes[j].toInt() and 0xFF)) else sb.append("   ")
            if (j == i + 7) sb.append(' ')
        }
        sb.append(" |")
        for (j in i until end) {
            val c = bytes[j].toInt() and 0xFF
            sb.append(if (c in 32..126) c.toChar() else '.')
        }
        sb.append("|\n")
        i += 16
    }
    if (file.length() > max) sb.append(tr("\n…показаны первые 8 КБ файла", "\n…showing the first 8 KB of the file"))
    return sb.toString()
}
