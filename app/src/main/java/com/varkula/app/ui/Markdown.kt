package com.varkula.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.unit.dp

// ---------------------------------------------------------------------------
// Модель разметки ответа. Парсер — обычный Kotlin без Android, поэтому
// проверяется юнит-тестами (MarkdownTest).
// ---------------------------------------------------------------------------

/** Блок ответа: заголовок, абзац, список или блок кода. */
sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Bullets(val items: List<String>) : MdBlock
    data class Numbers(val items: List<String>) : MdBlock
    data class Code(val language: String, val code: String) : MdBlock
}

/** Кусок строки с оформлением. */
sealed interface MdInline {
    data class Text(val text: String) : MdInline
    data class Bold(val children: List<MdInline>) : MdInline
    data class Italic(val children: List<MdInline>) : MdInline
    data class Code(val text: String) : MdInline
    data class Link(val text: String, val url: String) : MdInline
}

private val HEADING = Regex("^(#{1,6})\\s+(.+)$")
private val BULLET = Regex("^[-*+]\\s+(.+)$")
private val NUMBERED = Regex("^\\d+[.)]\\s+(.+)$")
private val TRAILING_HASHES = Regex("\\s+#+\\s*$")

/**
 * Разбирает ответ на блоки: блоки кода (```), заголовки (#), списки (-, *, + / 1., 1))
 * и абзацы (строки подряд до пустой строки). Незакрытый блок кода остаётся кодом
 * до конца текста — так ответ выглядит правильно прямо во время потоковой печати.
 */
fun parseMarkdown(text: String): List<MdBlock> {
    val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
    val blocks = mutableListOf<MdBlock>()
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()
        if (trimmed.isEmpty()) {
            i++
            continue
        }
        // Блок кода: всё до закрывающего ``` (или до конца текста) показывается как есть.
        if (trimmed.startsWith("```")) {
            val language = trimmed.removePrefix("```").trim()
            i++
            val code = mutableListOf<String>()
            while (i < lines.size && !lines[i].trim().startsWith("```")) {
                code += lines[i]
                i++
            }
            if (i < lines.size) i++ // закрывающая черта
            blocks += MdBlock.Code(language, code.joinToString("\n"))
            continue
        }
        val heading = HEADING.matchEntire(trimmed)
        if (heading != null) {
            val level = heading.groupValues[1].length
            val title = TRAILING_HASHES.replace(heading.groupValues[2], "").trim()
            blocks += MdBlock.Heading(level, title)
            i++
            continue
        }
        if (BULLET.matches(trimmed)) {
            val items = mutableListOf<String>()
            while (i < lines.size) {
                val m = BULLET.matchEntire(lines[i].trim()) ?: break
                items += m.groupValues[1].trim()
                i++
            }
            blocks += MdBlock.Bullets(items)
            continue
        }
        if (NUMBERED.matches(trimmed)) {
            val items = mutableListOf<String>()
            while (i < lines.size) {
                val m = NUMBERED.matchEntire(lines[i].trim()) ?: break
                items += m.groupValues[1].trim()
                i++
            }
            blocks += MdBlock.Numbers(items)
            continue
        }
        // Абзац: строки подряд, пока не пустая строка и не начало другого блока.
        val paragraph = mutableListOf<String>()
        while (i < lines.size) {
            val cur = lines[i].trim()
            if (cur.isEmpty() || isBlockStart(cur)) break
            paragraph += cur
            i++
        }
        blocks += MdBlock.Paragraph(paragraph.joinToString("\n"))
    }
    return blocks
}

private fun isBlockStart(trimmed: String): Boolean =
    trimmed.startsWith("```") ||
        HEADING.matches(trimmed) ||
        BULLET.matches(trimmed) ||
        NUMBERED.matches(trimmed)

/**
 * Разбирает оформление внутри строки: **жирный**, *курсив*, `код`, [текст](http…).
 * Недописанные маркеры (например, во время печати) остаются обычным текстом.
 * Подчёркивания внутри слов (snake_case) курсивом не считаются.
 */
fun parseInline(text: String): List<MdInline> {
    val out = mutableListOf<MdInline>()
    val buf = StringBuilder()
    fun flush() {
        if (buf.isNotEmpty()) {
            out += MdInline.Text(buf.toString())
            buf.clear()
        }
    }
    var i = 0
    while (i < text.length) {
        val c = text[i]
        when {
            c == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    flush()
                    out += MdInline.Code(text.substring(i + 1, end))
                    i = end + 1
                } else {
                    buf.append(c)
                    i++
                }
            }

            c == '*' || c == '_' -> {
                val double = i + 1 < text.length && text[i + 1] == c
                val markerLen = if (double) 2 else 1
                val prevOk = i == 0 || !text[i - 1].isLetterOrDigit()
                val afterOpenOk = i + markerLen < text.length && !text[i + markerLen].isWhitespace()
                val close = if (prevOk && afterOpenOk) findInlineClose(text, i + markerLen, c, markerLen) else -1
                if (close > i + markerLen) {
                    flush()
                    val inner = parseInline(text.substring(i + markerLen, close))
                    out += if (double) MdInline.Bold(inner) else MdInline.Italic(inner)
                    i = close + markerLen
                } else {
                    buf.append(c)
                    i++
                }
            }

            c == '[' -> {
                val closeText = text.indexOf(']', i + 1)
                val openUrl = if (closeText > i + 1 && closeText + 1 < text.length && text[closeText + 1] == '(') {
                    closeText + 1
                } else {
                    -1
                }
                val closeUrl = if (openUrl > 0) text.indexOf(')', openUrl + 1) else -1
                if (closeText > i + 1 && closeUrl > openUrl + 1) {
                    val label = text.substring(i + 1, closeText)
                    val url = text.substring(openUrl + 1, closeUrl).trim()
                    if (url.startsWith("http://") || url.startsWith("https://")) {
                        flush()
                        out += MdInline.Link(label, url)
                        i = closeUrl + 1
                        continue
                    }
                }
                buf.append(c)
                i++
            }

            else -> {
                buf.append(c)
                i++
            }
        }
    }
    flush()
    return out
}

/** Ищет закрывающий маркер того же вида (одинарный или двойной), не задевая слова. */
private fun findInlineClose(text: String, from: Int, c: Char, markerLen: Int): Int {
    var pos = from
    while (pos + markerLen <= text.length) {
        if (text[pos] == c && text.startsWith(if (markerLen == 2) "$c$c" else "$c", pos)) {
            // Одинарный маркер не должен быть частью двойного: *a **b** c*.
            val busy = if (markerLen == 1) {
                (pos + 1 < text.length && text[pos + 1] == c) || (pos > 0 && text[pos - 1] == c)
            } else {
                pos + 2 < text.length && text[pos + 2] == c
            }
            val spaceBefore = pos == from || text[pos - 1].isWhitespace()
            val after = pos + markerLen
            val wordAfter = after < text.length && text[after].isLetterOrDigit()
            if (!busy && !spaceBefore && !wordAfter) return pos
        }
        pos++
    }
    return -1
}

// ---------------------------------------------------------------------------
// Показ в интерфейсе
// ---------------------------------------------------------------------------

/** Рисует ответ с оформлением Markdown: заголовки, списки, код, жирный/курсив, ссылки. */
@Composable
fun MarkdownText(text: String, modifier: Modifier = Modifier) {
    val blocks = remember(text) { parseMarkdown(text) }
    val linkColor = MaterialTheme.colorScheme.primary
    val codeBg = MaterialTheme.colorScheme.surfaceVariant
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (block in blocks) {
            when (block) {
                is MdBlock.Heading -> Text(
                    text = inlineString(parseInline(block.text), linkColor, codeBg),
                    style = if (block.level <= 2) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )

                is MdBlock.Paragraph -> Text(inlineString(parseInline(block.text), linkColor, codeBg))

                is MdBlock.Bullets -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (item in block.items) ListRow("•", item, linkColor, codeBg)
                }

                is MdBlock.Numbers -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    block.items.forEachIndexed { index, item ->
                        ListRow("${index + 1}.", item, linkColor, codeBg)
                    }
                }

                is MdBlock.Code -> CodeBlock(block)
            }
        }
    }
}

@Composable
private fun ListRow(marker: String, item: String, linkColor: Color, codeBg: Color) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            marker,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            inlineString(parseInline(item), linkColor, codeBg),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun CodeBlock(block: MdBlock.Code) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (block.language.isNotBlank()) {
                Text(
                    block.language,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                Text(
                    block.code,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
    }
}

private fun inlineString(inlines: List<MdInline>, linkColor: Color, codeBg: Color): AnnotatedString {
    val linkStyles = TextLinkStyles(
        style = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline),
    )
    return buildAnnotatedString {
        fun emit(list: List<MdInline>) {
            for (el in list) {
                when (el) {
                    is MdInline.Text -> append(el.text)
                    is MdInline.Bold -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { emit(el.children) }
                    is MdInline.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { emit(el.children) }
                    is MdInline.Code -> withStyle(
                        SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg),
                    ) { append(el.text) }
                    is MdInline.Link -> withLink(LinkAnnotation.Url(el.url, linkStyles)) { append(el.text) }
                }
            }
        }
        emit(inlines)
    }
}
