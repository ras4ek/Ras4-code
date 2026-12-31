package com.ras4ek.ras4code.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ras4ek.ras4code.Brain
import com.ras4ek.ras4code.data.objects
import com.ras4ek.ras4code.data.str
import com.ras4ek.ras4code.tr
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONObject
import java.text.DateFormat
import java.time.Instant
import java.util.Date

/** A reset time in plain words: in 3 h 20 min, or a date when it is days away. */
private fun resetText(at: Long?): String? {
    if (at == null || at <= 0) return null
    val left = at - System.currentTimeMillis()
    if (left <= 0) return tr("сбросился", "has reset")
    val minutes = left / 60_000
    return when {
        minutes < 60 -> tr("сброс через $minutes мин", "resets in $minutes min")
        minutes < 24 * 60 -> tr("сброс через ${minutes / 60} ч ${minutes % 60} мин", "resets in ${minutes / 60} h ${minutes % 60} min")
        else -> tr("сброс ", "resets ") + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(at))
    }
}

private fun instantOrNull(raw: String?): Long? =
    raw?.let { text -> runCatching { Instant.parse(text).toEpochMilli() }.getOrNull() }

private data class LimitWindow(val title: String, val percent: Double?, val resetAt: Long?)

@Composable
private fun UsageMeter(title: String, percent: Double?, resetAt: Long?, reached: Boolean = false) {
    val value = (percent ?: 0.0).coerceIn(0.0, 100.0)
    val colour = when {
        reached || value >= 95 -> MaterialTheme.colorScheme.error
        value >= 75 -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(
                if (percent == null) "—" else "${value.toInt()}%",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = colour,
            )
        }
        LinearProgressIndicator(
            { (value / 100).toFloat() },
            Modifier.fillMaxWidth().height(8.dp),
            color = colour,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            drawStopIndicator = {},
        )
        val notes = listOfNotNull(
            if (reached) tr("лимит исчерпан", "limit reached") else null,
            resetText(resetAt),
        ).joinToString(" · ")
        if (notes.isNotEmpty()) {
            Text(notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun LimitCard(title: String, body: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Column(Modifier.padding(18.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            body()
        }
    }
}

private fun dollars(v: Double) = "$" + "%.2f".format(v)

@Composable
fun LimitsScreen(brain: Brain, back: () -> Unit) {
    var round by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var claudeResult by remember { mutableStateOf<Result<JSONObject?>?>(null) }
    var opencodeResult by remember { mutableStateOf<Result<JSONObject?>?>(null) }
    val uri = LocalUriHandler.current
    val hasClaude = brain.integrations.firstOrNull { it.id == CLAUDE }?.connected == true && brain.claude.installed
    val hasOpencode = brain.integrations.any { (it.id == GO || it.id == ZEN) && it.connected }

    LaunchedEffect(round) {
        loading = true
        coroutineScope {
            val claudeTask = async { if (hasClaude) runCatching { brain.claude.usage() } else null }
            val opencodeTask = async { if (hasOpencode) runCatching { brain.opencodeLimits() } else null }
            claudeResult = claudeTask.await()
            opencodeResult = opencodeTask.await()
        }
        loading = false
    }

    Page(tr("Лимиты", "Limits"), back, actions = {
        if (loading) {
            CircularProgressIndicator(Modifier.padding(12.dp).size(22.dp), strokeWidth = 2.dp)
        } else {
            IconButton({ round++ }) { Icon(Icons.Outlined.Refresh, tr("Обновить", "Refresh")) }
        }
    }) { mod ->
        Column(mod.verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            if (!hasClaude && !hasOpencode) {
                Text(
                    tr(
                        "Лимиты показываются для подписки Claude и для OpenCode Go или Zen. Подключите их в провайдерах.",
                        "Limits are shown for a Claude plan and for OpenCode Go or Zen. Connect them in Providers.",
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            }

            if (hasClaude) {
                LimitCard("Claude") {
                    val result = claudeResult
                    when {
                        result == null -> Text(
                            tr("Спрашиваю Claude Code…", "Asking Claude Code…"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        result.isFailure -> Text(
                            result.exceptionOrNull()?.message ?: "?",
                            color = MaterialTheme.colorScheme.error,
                        )
                        else -> ClaudeLimits(result.getOrNull())
                    }
                }
            }

            if (hasOpencode) {
                LimitCard("OpenCode") {
                    val result = opencodeResult
                    when {
                        result == null -> Text(
                            tr("Спрашиваю opencode…", "Asking opencode…"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        result.isFailure -> Text(
                            result.exceptionOrNull()?.message ?: "?",
                            color = MaterialTheme.colorScheme.error,
                        )
                        result.getOrNull() == null -> {
                            Text(
                                tr(
                                    "opencode показывает лимиты Go и бюджеты Zen только при входе через аккаунт OpenCode, по одному ключу их не видно.",
                                    "opencode shows the Go allowance and Zen budgets only when signed in with an OpenCode account; a key alone doesn't show them.",
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton({ brain.screens.add("provider:$ZEN") }) {
                                Text(tr("Войти в аккаунт OpenCode", "Sign in to OpenCode"))
                            }
                        }
                        else -> OpenCodeLimits(result.getOrNull()!!) { uri.openUri(it) }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ClaudeLimits(info: JSONObject?) {
    val limits = info?.optJSONObject("rate_limits")
    if (info == null || limits == null) {
        Text(
            tr(
                "Claude Code не вернул лимиты. Они есть только у подписки Claude (Pro, Max, Team), не у ключа API.",
                "Claude Code returned no limits. Only a Claude plan (Pro, Max, Team) has them, not an API key.",
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    info.str("subscription_type")?.let {
        Text(
            tr("Подписка: ", "Plan: ") + it.replaceFirstChar { c -> c.uppercase() },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    val rows = buildList {
        fun addWindow(key: String, title: String) {
            val w = limits.optJSONObject(key) ?: return
            add(LimitWindow(title, if (w.isNull("utilization")) null else w.optDouble("utilization"), instantOrNull(w.str("resets_at"))))
        }
        addWindow("five_hour", tr("Сессия (5 часов)", "Session (5 hours)"))
        addWindow("seven_day", tr("Неделя, все модели", "Week, all models"))
        addWindow("seven_day_opus", tr("Неделя, Opus", "Week, Opus"))
        addWindow("seven_day_sonnet", tr("Неделя, Sonnet", "Week, Sonnet"))
        for (m in limits.optJSONArray("model_scoped").objects()) {
            add(
                LimitWindow(
                    tr("Неделя, ", "Week, ") + (m.str("display_name") ?: "?"),
                    if (m.isNull("utilization")) null else m.optDouble("utilization"),
                    instantOrNull(m.str("resets_at")),
                ),
            )
        }
    }
    for (w in rows) UsageMeter(w.title, w.percent, w.resetAt)
    limits.optJSONObject("extra_usage")?.takeIf { it.optBoolean("is_enabled") }?.let { extra ->
        val used = if (extra.isNull("used_credits")) null else extra.optDouble("used_credits")
        val limit = if (extra.isNull("monthly_limit")) null else extra.optDouble("monthly_limit")
        val suffix = if (used != null && limit != null) " (${dollars(used / 100)} / ${dollars(limit / 100)})" else ""
        UsageMeter(
            tr("Доп. использование", "Extra usage") + suffix,
            if (extra.isNull("utilization")) null else extra.optDouble("utilization"),
            null,
        )
    }
}

@Composable
private fun OpenCodeLimits(info: JSONObject, open: (String) -> Unit) {
    info.optJSONObject("workspace")?.str("name")?.let {
        Text(
            tr("Рабочее пространство: ", "Workspace: ") + it,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    info.optJSONObject("go")?.let { go ->
        Text(
            "Go",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 8.dp),
        )
        for ((key, title) in listOf(
            "rolling" to tr("Скользящее окно", "Rolling window"),
            "weekly" to tr("Неделя", "Week"),
            "monthly" to tr("Месяц", "Month"),
        )) {
            val meter = go.optJSONObject(key) ?: continue
            UsageMeter(title, meter.optDouble("percent"), meter.optLong("resetsAt"), meter.optBoolean("limited"))
        }
    }
    val budgets = info.optJSONArray("budgets").objects()
    if (budgets.isNotEmpty()) {
        Text(
            tr("Бюджеты", "Budgets"),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 8.dp),
        )
        for (budget in budgets) {
            val limit = budget.optDouble("limit")
            val spent = budget.optDouble("spent")
            val what = if (budget.str("coverage") == "all") {
                tr("все модели", "every model")
            } else {
                budget.optJSONArray("models").objects().mapNotNull { it.str("name") }.take(3).joinToString(", ")
            }
            UsageMeter(
                "${dollars(spent)} / ${dollars(limit)} · $what",
                if (limit > 0) spent / limit * 100 else null,
                budget.optLong("resetsAt"),
            )
        }
    }
    info.optJSONObject("workspace")?.str("usageURL")?.let { url ->
        TextButton({ open(url) }) { Text(tr("Подробно в консоли OpenCode", "Details in the OpenCode console")) }
    }
}
