package com.ras4ek.ras4code.ui

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ras4ek.ras4code.BuildConfig
import com.ras4ek.ras4code.Brain
import com.ras4ek.ras4code.tr

@Composable
fun SettingsScreen(brain: Brain, back: () -> Unit) {
    var rules by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { rules = withContext(Dispatchers.IO) { brain.rulesFile.takeIf { it.exists() }?.readText().orEmpty() } }
    var wipe by remember { mutableStateOf(false) }
    val uri = LocalUriHandler.current
    val context = LocalContext.current
    val pairLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        brain.onMargytPaired(res.resultCode, res.data)
    }
    Page(tr("Настройки", "Settings"), back) { mod ->
        Column(mod.verticalScroll(rememberScrollState()).navigationBarsPadding().imePadding()) {
            Section(tr("Оформление", "Look"))
            val themes = listOf(
                Triple("amoled", "AMOLED", tr("Чёрный фон, экономит батарею", "True black, saves battery")),
                Triple("dark", tr("Тёмная", "Dark"), tr("Глубокий графит и мятный акцент", "Deep graphite and mint accent")),
                Triple("light", tr("Светлая", "Light"), tr("Светлый фон и бирюзовый акцент", "Light background and teal accent")),
                Triple("system", tr("Как в системе", "As the system"), tr("Следует настройке телефона", "Follows the phone's setting")),
                Triple("newyear", tr("Новый год", "New Year"), tr("Сапфировая ночь, золото и огни", "Sapphire night, gold and lights")),
                Triple("neon", tr("Неон", "Neon"), tr("Розовый и бирюзовый киберпанк", "Pink and cyan cyberpunk")),
            )
            ChoiceGrid(themes.chunked(2)) { v, label, sub ->
                ChoiceCard(label, sub, swatchForTheme(v), brain.prefs.theme == v) { brain.update { it.copy(theme = v) } }
            }
            if (Build.VERSION.SDK_INT >= 31) Row(
                Modifier.fillMaxWidth().clickable { brain.update { it.copy(dynamic = !it.dynamic) } }.padding(horizontal = 24.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Цвета обоев", "Wallpaper colours"))
                    Text(tr("Акцент из обоев (кроме AMOLED, «Новый год» и «Неон»)", "Accent from wallpaper (except AMOLED, New Year and Neon)"),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(brain.prefs.dynamic, { v -> brain.update { it.copy(dynamic = v) } })
            }

            Section(tr("Живые обои", "Live backgrounds"))
            Text(tr("Рисуются прямо на телефоне и оживляют чат. Если телефон греется, выберите «Без обоев».",
                "Drawn right on the phone to bring the chat to life. If the phone gets hot, pick “No background”."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp))
            val backgrounds = listOf(
                Triple("auto", tr("Авто", "Auto"), tr("По теме: у «Новый год» и «Неон» свои", "Follows the theme: New Year and Neon bring their own")),
                Triple("none", tr("Без обоев", "No background"), tr("Спокойный однотонный фон", "Calm solid background")),
                Triple("aurora", tr("Аврора", "Aurora"), tr("Плавные волны света", "Slow waves of light")),
                Triple("neon", tr("Неоновая сетка", "Neon grid"), tr("Синтвейв-горизонт", "Synthwave horizon")),
                Triple("newyear", tr("Новый год", "New Year"), tr("Снег, гирлянда и салют", "Snow, garland and fireworks")),
                Triple("stars", tr("Звёзды", "Stars"), tr("Звёздное небо и падающая звезда", "Starry sky and a shooting star")),
            )
            ChoiceGrid(backgrounds.chunked(2)) { v, label, sub ->
                ChoiceCard(label, sub, swatchForBackground(v), brain.prefs.background == v) { brain.update { it.copy(background = v) } }
            }

            Section(tr("Правила для модели", "Rules for the model"))
            Text(tr("Общий AGENTS.md opencode: что модель должна помнить в каждом чате.",
                "opencode's global AGENTS.md: what the model keeps in mind in every chat."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
            rules?.let { r ->
                OutlinedTextField(r, { rules = it }, minLines = 3, maxLines = 12,
                    placeholder = { Text(tr("Например: отвечай кратко и по-русски", "For example: answer briefly")) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp))
                TextButton({ scope.launch { runCatching { brain.saveRules(r) } } }, Modifier.padding(start = 12.dp)) {
                    Text(tr("Сохранить правила", "Save the rules"))
                }
            }

            Section(tr("Файлы", "Files"))
            var folders by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth().clickable { folders = true }.padding(horizontal = 24.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Папка для новых чатов", "Folder for new chats"))
                    Text(brain.folderLabel(brain.folder().absolutePath), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (folders) FolderDialog(brain) { folders = false }
            Row(Modifier.fillMaxWidth().clickable { brain.screens.add("linux") }.padding(horizontal = 24.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Linux для модели", "Linux for the model"))
                    Text(when {
                        !brain.linux.installed -> tr("Не установлен: команды идут в оболочку Android", "Not installed: commands go to Android's shell")
                        brain.prefs.linux -> "Alpine ${brain.linux.version.orEmpty()}"
                        else -> tr("Установлен, выключен", "Installed, off")
                    }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Section(tr("Управление телефоном", "Control of the phone"))
            Row(Modifier.fillMaxWidth().clickable { brain.setPhoneControl(!brain.prefs.phoneControl) }.padding(horizontal = 24.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Разрешить агенту управлять телефоном", "Let the agent control the phone"))
                    Text(
                        when {
                            !brain.prefs.phoneControl -> tr("Выключено: инструментов phone_* нет", "Off: no phone_* tools")
                            !brain.phoneConnected -> tr("Включено, но служба специальных возможностей выключена", "On, but the accessibility service is off")
                            else -> tr("Служба подключена: первый вызов спросит разрешение на 30 минут", "Service connected: the first call asks for 30 minutes")
                        },
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(brain.prefs.phoneControl, { brain.setPhoneControl(it) })
            }
            if (brain.prefs.phoneControl) {
                Text(tr("Включите Ras4.Code в специальных возможностях. Если система не даёт: «О приложении» → три точки → «Разрешить ограниченные настройки».",
                    "Turn on Ras4.Code in Accessibility. If the system won't allow it: App info → three dots → \"Allow restricted settings\"."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
                Column(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({
                        runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }) { Text(tr("Специальные возможности", "Accessibility")) }
                    if (brain.phoneConnected) OutlinedButton({ brain.revokePhoneControl() }) { Text(tr("Забрать управление", "Take control back")) }
                }
            }

            Section(tr("Плагины для MargyT", "Plugins for MargyT"))
            Text(tr("Плагины .mtp собираются на телефоне и без подключения. Живое подключение к официальному MargyT не работает: он принимает только подпись MargyCode, а у Ras4.Code своя подпись и пакет. Сборка .mtp и установка вручную в TikTok → Настройки → MargyT → Плагины работают.",
                "Plugins (.mtp) are built on the phone without a connection. Live pairing with official MargyT won't work: it only accepts MargyCode's signature, while Ras4.Code has its own package and signing key. Building .mtp and installing it by hand in TikTok → Settings → MargyT → Plugins works."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
            Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (brain.margytLinked) tr("Подключён", "Connected") else tr("Не подключён", "Not connected"), style = MaterialTheme.typography.bodyMedium)
                if (brain.margytLinked) OutlinedButton({ brain.disconnectMargyt() }) { Text(tr("Отключить", "Disconnect")) }
                else OutlinedButton({
                    runCatching { pairLauncher.launch(brain.margytPairIntent()) }
                        .onFailure { brain.margytPairFailed() }
                }) { Text(tr("Подключить MargyT", "Connect MargyT")) }
            }

            Section(tr("Данные", "Data"))
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ brain.screens.add("config") }) { Text(tr("Настройки opencode (opencode.json)", "opencode settings (opencode.json)")) }
                OutlinedButton({ brain.restart() }) { Text(tr("Перезапустить opencode", "Restart opencode")) }
                OutlinedButton({ wipe = true }, enabled = brain.sessions.isNotEmpty()) { Text(tr("Удалить все чаты", "Delete every chat")) }
            }

            Section(tr("О приложении", "About"))
            Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Logo(44)
                    Column(Modifier.padding(start = 14.dp)) {
                        Text("Ras4.Code ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(tr("Форк MargyCode (MIT) · Narezany · ras4ek", "A fork of MargyCode (MIT) · Narezany · ras4ek"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text(tr("Внутри работает настоящий opencode 2.2.5 (MIT), собранный под Android на официальном Bun. Ключи и чаты хранятся только на телефоне.",
                    "Inside runs real opencode 2.2.5 (MIT), built for Android on the official Bun. Keys and chats stay on the phone."),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(tr("Шрифт Rubik (OFL) · Исходники: github.com/ras4ek/Ras4-code", "Rubik font (OFL) · Sources: github.com/ras4ek/Ras4-code"),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton({ uri.openUri("https://github.com/ras4ek/Ras4-code") }) { Text("GitHub") }
                    TextButton({ uri.openUri("https://opencode.ai") }) { Text("opencode.ai") }
                    TextButton({ uri.openUri("https://models.dev") }) { Text("models.dev") }
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }

    if (wipe) AlertDialog(
        onDismissRequest = { wipe = false },
        title = { Text(tr("Удалить все чаты?", "Delete every chat?")) },
        text = { Text(tr("Вернуть их будет нельзя.", "They can't be brought back.")) },
        confirmButton = { TextButton({ brain.sessions.toList().forEach { brain.delete(it) }; wipe = false }) { Text(tr("Удалить", "Delete")) } },
        dismissButton = { TextButton({ wipe = false }) { Text(tr("Отмена", "Cancel")) } },
    )
}

@Composable
private fun ChoiceGrid(
    rows: List<List<Triple<String, String, String>>>,
    card: @Composable (String, String, String) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (row in rows) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((v, label, sub) in row) Box(Modifier.weight(1f)) { card(v, label, sub) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ChoiceCard(label: String, sub: String, swatch: List<Color>, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Surface(
        color = if (selected) scheme.primaryContainer.copy(alpha = 0.55f) else scheme.surfaceContainerLow,
        shape = shape,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) scheme.primary else scheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth().clip(shape).clickable(onClick = onClick),
    ) {
        Column(Modifier.padding(8.dp)) {
            Box(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(10.dp)).background(Brush.linearGradient(swatch)))
            Text(
                label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                color = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
                modifier = Modifier.padding(top = 7.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                sub, style = MaterialTheme.typography.labelSmall,
                color = if (selected) scheme.onPrimaryContainer.copy(alpha = 0.8f) else scheme.onSurfaceVariant,
                minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

private fun swatchForTheme(v: String): List<Color> = when (v) {
    "amoled" -> listOf(Color(0xFF000000), Color(0xFF11302C), Color(0xFF5EEAD4))
    "dark" -> listOf(Color(0xFF0B0F0E), Color(0xFF202725), Color(0xFF5EEAD4))
    "light" -> listOf(Color(0xFFF7FAF9), Color(0xFFDFE5E3), Color(0xFF0F766E))
    "system" -> listOf(Color(0xFF0B0F0E), Color(0xFF6B7280), Color(0xFFF7FAF9))
    "newyear" -> listOf(Color(0xFF070A18), Color(0xFF5A1A2E), Color(0xFFFFD166))
    "neon" -> listOf(Color(0xFF08020F), Color(0xFF4A0B45), Color(0xFF00F0FF))
    else -> listOf(Color.Gray, Color.DarkGray, Color.White)
}

private fun swatchForBackground(v: String): List<Color> = when (v) {
    "auto" -> listOf(Color(0xFF070A18), Color(0xFFFFD166), Color(0xFF00F0FF))
    "none" -> listOf(Color(0xFF0B0F0E), Color(0xFF202725), Color(0xFF3F4946))
    "aurora" -> listOf(Color(0xFF04121A), Color(0xFF34D399), Color(0xFF8B5CF6))
    "neon" -> listOf(Color(0xFF0B0220), Color(0xFFFF2D95), Color(0xFF00F0FF))
    "newyear" -> listOf(Color(0xFF070A18), Color(0xFFFF3D5A), Color(0xFFFFD166))
    "stars" -> listOf(Color(0xFF03050C), Color(0xFF3B82F6), Color(0xFFE0E7FF))
    else -> listOf(Color.Gray, Color.DarkGray, Color.White)
}
