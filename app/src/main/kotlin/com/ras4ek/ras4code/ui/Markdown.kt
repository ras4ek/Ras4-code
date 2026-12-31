package com.ras4ek.ras4code.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.ras4ek.ras4code.tr

private sealed interface MdBlock {
    class Paragraph(val text: String) : MdBlock
    class Heading(val level: Int, val text: String) : MdBlock
    class Code(val lang: String, val source: String) : MdBlock
    class Quote(val text: String) : MdBlock
    class ListItem(val depth: Int, val marker: String, val text: String) : MdBlock
    class Table(val rows: List<List<String>>) : MdBlock
    data object Rule : MdBlock
}

private val HEADING_LINE = Regex("^(#{1,6})\\s+(.*)$")
private val BULLET_LINE = Regex("^(\\s*)[-*+]\\s+(.*)$")
private val NUMBER_LINE = Regex("^(\\s*)(\\d+)[.)]\\s+(.*)$")
private val RULE_LINE = Regex("^(-{3,}|\\*{3,}|_{3,})$")
private val TABLE_SEPARATOR = Regex("^\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)*\\|?$")

private fun splitRow(line: String): List<String> =
    line.trim().removePrefix("|").removeSuffix("|").split('|').map { it.trim() }

/** Splits markdown into blocks; tolerates an unfinished code fence while an answer is streaming. */
private fun parseBlocks(source: String): List<MdBlock> {
    val lines = source.replace("\r\n", "\n").split('\n')
    val blocks = mutableListOf<MdBlock>()
    val paragraph = mutableListOf<String>()

    fun flushParagraph() {
        if (paragraph.isNotEmpty()) blocks += MdBlock.Paragraph(paragraph.joinToString("\n"))
        paragraph.clear()
    }

    var index = 0
    while (index < lines.size) {
        val line = lines[index]
        val trimmed = line.trim()
        when {
            trimmed.startsWith("```") || trimmed.startsWith("~~~") -> {
                flushParagraph()
                val fence = trimmed.take(3)
                val lang = trimmed.drop(3).trim()
                val code = mutableListOf<String>()
                index++
                while (index < lines.size && !lines[index].trim().startsWith(fence)) code += lines[index++]
                blocks += MdBlock.Code(lang, code.joinToString("\n"))
            }
            trimmed.isEmpty() -> flushParagraph()
            HEADING_LINE.matches(trimmed) -> {
                flushParagraph()
                val match = HEADING_LINE.find(trimmed)!!
                blocks += MdBlock.Heading(match.groupValues[1].length, match.groupValues[2])
            }
            RULE_LINE.matches(trimmed) -> {
                flushParagraph()
                blocks += MdBlock.Rule
            }
            trimmed.startsWith(">") -> {
                flushParagraph()
                val quote = mutableListOf<String>()
                while (index < lines.size && lines[index].trim().startsWith(">")) {
                    quote += lines[index++].trim().removePrefix(">").removePrefix(" ")
                }
                blocks += MdBlock.Quote(quote.joinToString("\n"))
                continue
            }
            trimmed.startsWith("|") && index + 1 < lines.size && TABLE_SEPARATOR.matches(lines[index + 1].trim()) -> {
                flushParagraph()
                val rows = mutableListOf(splitRow(trimmed))
                index += 2
                while (index < lines.size && lines[index].trim().startsWith("|")) rows += splitRow(lines[index++])
                blocks += MdBlock.Table(rows)
                continue
            }
            BULLET_LINE.matches(line) -> {
                flushParagraph()
                val match = BULLET_LINE.find(line)!!
                blocks += MdBlock.ListItem(match.groupValues[1].length / 2, "•", match.groupValues[2])
            }
            NUMBER_LINE.matches(line) -> {
                flushParagraph()
                val match = NUMBER_LINE.find(line)!!
                blocks += MdBlock.ListItem(match.groupValues[1].length / 2, match.groupValues[2] + ".", match.groupValues[3])
            }
            else -> paragraph += line.trimEnd()
        }
        index++
    }
    flushParagraph()
    return blocks
}

private val INLINE_MARKUP = Regex(
    """\*\*(.+?)\*\*|__(.+?)__|~~(.+?)~~|`([^`]+)`|\[([^\]]+)]\(([^)\s]+)\)|(?<![\w*])\*(?!\s)(.+?)(?<!\s)\*|(?<![\w_])_(?!\s)(.+?)(?<!\s)_|(https?://[^\s)>\]]+)""",
)

private fun styledInline(source: String, linkColour: Color, codeShade: Color): AnnotatedString = buildAnnotatedString {
    val linkStyle = TextLinkStyles(SpanStyle(color = linkColour, textDecoration = TextDecoration.Underline))
    val codeStyle = SpanStyle(fontFamily = FontFamily.Monospace, background = codeShade, fontSize = 0.92.em)

    fun render(text: String) {
        var last = 0
        for (match in INLINE_MARKUP.findAll(text)) {
            append(text.substring(last, match.range.first))
            val groups = match.groupValues
            when {
                groups[1].isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { render(groups[1]) }
                groups[2].isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { render(groups[2]) }
                groups[3].isNotEmpty() -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { render(groups[3]) }
                groups[4].isNotEmpty() -> withStyle(codeStyle) { append(groups[4]) }
                groups[5].isNotEmpty() -> withLink(LinkAnnotation.Url(groups[6], linkStyle)) { append(groups[5]) }
                groups[7].isNotEmpty() -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { render(groups[7]) }
                groups[8].isNotEmpty() -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { render(groups[8]) }
                groups[9].isNotEmpty() -> withLink(LinkAnnotation.Url(groups[9], linkStyle)) { append(groups[9]) }
            }
            last = match.range.last + 1
        }
        append(text.substring(last))
    }

    render(source)
}

/** Markdown the way models write it: headings, lists, quotes, tables, code and HTML previews. */
@Composable
fun Markdown(text: String, modifier: Modifier = Modifier, colour: Color = MaterialTheme.colorScheme.onSurface) {
    val parsed = remember(text) { parseBlocks(text) }
    val scheme = MaterialTheme.colorScheme
    val body = MaterialTheme.typography.bodyLarge.copy(color = colour)

    fun rich(source: String) = styledInline(source, scheme.primary, scheme.surfaceContainerHighest)

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (block in parsed) {
            when (block) {
                is MdBlock.Paragraph -> Text(rich(block.text), style = body)
                is MdBlock.Heading -> {
                    val base = when (block.level) {
                        1 -> MaterialTheme.typography.titleLarge
                        2 -> MaterialTheme.typography.titleMedium.copy(fontSize = 19.sp)
                        else -> MaterialTheme.typography.titleMedium
                    }
                    Text(
                        rich(block.text),
                        style = base.copy(fontWeight = FontWeight.Bold, color = colour),
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                is MdBlock.ListItem -> {
                    Row(Modifier.padding(start = (block.depth * 18).dp)) {
                        Text(
                            block.marker,
                            style = body,
                            modifier = Modifier.width(if (block.marker == "•") 18.dp else 26.dp),
                            color = if (block.marker == "•") scheme.primary else colour,
                        )
                        Text(rich(block.text), style = body)
                    }
                }
                is MdBlock.Quote -> {
                    Row(Modifier.height(IntrinsicSize.Min)) {
                        Box(Modifier.width(3.dp).fillMaxHeight().background(scheme.primary, RoundedCornerShape(2.dp)))
                        Text(
                            rich(block.text),
                            style = body.copy(color = scheme.onSurfaceVariant),
                            modifier = Modifier.padding(start = 10.dp),
                        )
                    }
                }
                is MdBlock.Code -> MarkdownCodeBlock(block.lang, block.source)
                is MdBlock.Table -> MarkdownTable(block.rows) { rich(it) }
                MdBlock.Rule -> HorizontalDivider(Modifier.padding(vertical = 4.dp))
            }
        }
    }
}

@Composable
private fun MarkdownCodeBlock(lang: String, code: String) {
    var showPreview by remember { mutableStateOf(false) }
    val highlighted = rememberHighlighted(code, lang)
    val html = lang.trim().lowercase() in setOf("html", "htm", "xhtml") ||
        (lang.isBlank() && Regex("(?i)^\\s*(<!doctype html|<html)").containsMatchIn(code))

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Row(Modifier.fillMaxWidth().padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = RoundedCornerShape(8.dp)) {
                    Text(
                        lang.ifEmpty { "code" },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                if (html) {
                    TextButton(onClick = { showPreview = true }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                        Icon(Icons.Outlined.PlayArrow, null, Modifier.size(18.dp))
                        Text(tr("Превью", "Preview"), Modifier.padding(start = 4.dp))
                    }
                }
                CopyIconButton(code, iconSize = 18.dp)
            }
            Text(
                highlighted,
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                softWrap = false,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.horizontalScroll(rememberScrollState())
                    .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
            )
        }
    }
    if (showPreview) HtmlPreviewDialog(code, onClose = { showPreview = false })
}

/** Table cells sized to their content (capped), scrolling sideways when wider than the screen. */
@Composable
private fun MarkdownTable(rows: List<List<String>>, rich: (String) -> AnnotatedString) {
    val scheme = MaterialTheme.colorScheme
    val columns = rows.maxOf { it.size }
    Surface(shape = RoundedCornerShape(12.dp), color = scheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Box(Modifier.horizontalScroll(rememberScrollState())) {
            Layout(content = {
                rows.forEachIndexed { rowIndex, row ->
                    for (column in 0 until columns) {
                        Text(
                            rich(row.getOrElse(column) { "" }),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (rowIndex == 0) FontWeight.Bold else FontWeight.Normal,
                                color = scheme.onSurface,
                            ),
                            modifier = Modifier
                                .background(if (rowIndex == 0) scheme.surfaceContainerHigh else Color.Transparent)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
            }) { measurables, _ ->
                val limit = 260.dp.roundToPx()
                val widths = IntArray(columns) { col ->
                    rows.indices.maxOf { row ->
                        measurables[row * columns + col].maxIntrinsicWidth(Constraints.Infinity).coerceAtMost(limit)
                    }
                }
                val heights = IntArray(rows.size) { row ->
                    (0 until columns).maxOf { col -> measurables[row * columns + col].minIntrinsicHeight(widths[col]) }
                }
                val placed = measurables.mapIndexed { index, item ->
                    item.measure(Constraints.fixed(widths[index % columns], heights[index / columns]))
                }
                layout(widths.sum(), heights.sum()) {
                    var y = 0
                    for (row in rows.indices) {
                        var x = 0
                        for (col in 0 until columns) {
                            placed[row * columns + col].place(x, y)
                            x += widths[col]
                        }
                        y += heights[row]
                    }
                }
            }
        }
    }
}
