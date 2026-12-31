package com.ras4ek.ras4code.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ras4ek.ras4code.Brain
import com.ras4ek.ras4code.tr
import kotlinx.coroutines.launch

private fun adapters() = listOf(
    "@opencode/ai/providers/openai-compatible" to tr("OpenAI-совместимый (Chat Completions)", "OpenAI-compatible (Chat Completions)"),
    "@opencode/ai/providers/openai-compatible-responses" to tr("OpenAI Responses API", "OpenAI Responses API"),
    "@opencode/ai/providers/anthropic-compatible" to tr("Anthropic-совместимый (Messages API)", "Anthropic-compatible (Messages API)"),
)

/** A short form that writes your own provider into opencode.json: URL, key, API type and models. */
@Composable
fun CustomProviderScreen(brain: Brain, back: () -> Unit) {
    val choices = remember { adapters() }
    var id by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var adapter by remember { mutableStateOf(choices.first().first) }
    var url by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var models by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val canSave = !working && id.isNotBlank() && url.isNotBlank()

    Page(tr("Свой API-провайдер", "Custom API provider"), back) { mod ->
        Column(
            mod.verticalScroll(rememberScrollState()).navigationBarsPadding().imePadding().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                tr(
                    "Провайдер сохраняется в opencode.json и сразу подключается. Подойдёт любой OpenAI- или Anthropic-совместимый сервер: прокси, LM Studio, Ollama, OpenRouter, свои модели.",
                    "The provider is saved into opencode.json and connected right away. Works with any OpenAI- or Anthropic-compatible server: a proxy, LM Studio, Ollama, OpenRouter, your own models.",
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                id, { id = it; result = null }, singleLine = true,
                label = { Text(tr("ID провайдера (латиницей)", "Provider ID (latin)")) },
                placeholder = { Text("my-api") }, modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                name, { name = it }, singleLine = true,
                label = { Text(tr("Название", "Display name")) },
                placeholder = { Text("My API") }, modifier = Modifier.fillMaxWidth(),
            )
            Text(tr("Тип API", "API type"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            for ((value, label) in choices) {
                Row(
                    Modifier.fillMaxWidth().clickable { adapter = value },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(adapter == value, { adapter = value })
                    Text(label, modifier = Modifier.padding(start = 4.dp))
                }
            }
            OutlinedTextField(
                url, { url = it; result = null }, singleLine = true,
                label = { Text("Base URL") }, placeholder = { Text("https://api.example.com/v1") },
                modifier = Modifier.fillMaxWidth(),
            )
            KeyField(key, { key = it }, tr("API-ключ", "API key"))
            OutlinedTextField(
                models, { models = it }, minLines = 3, maxLines = 8,
                label = { Text(tr("Модели (по одной на строку)", "Models (one per line)")) },
                placeholder = { Text("gpt-4o-mini\nmy-model") },
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                modifier = Modifier.fillMaxWidth(),
            )
            result?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium) }
            problem?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    {
                        working = true
                        result = null
                        problem = null
                        scope.launch {
                            runCatching { brain.saveCustomProvider(id, name, adapter, url, key, models) }
                                .onSuccess {
                                    result = tr(
                                        "Сохранено. Провайдер и его модели появятся в списке провайдеров.",
                                        "Saved. The provider and its models will appear in the providers list.",
                                    )
                                    key = ""
                                }
                                .onFailure { problem = it.message ?: it.toString() }
                            working = false
                        }
                    },
                    enabled = canSave,
                ) { Text(tr("Сохранить и подключить", "Save and connect")) }
                if (working) CircularProgressIndicator(Modifier.height(22.dp), strokeWidth = 2.dp)
            }
            Text(
                tr("Ключ хранится только на телефоне, в opencode.json внутри приложения.", "The key stays on the phone, in opencode.json inside the app."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(28.dp))
        }
    }
}
