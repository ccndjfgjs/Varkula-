package com.varkula.app.net

/**
 * Делит потоковый текст ответа на видимый ответ и размышления внутри ... .
 * Теги могут прийти разрезанными между порциями, поэтому хвост, похожий на начало тега,
 * придерживается до следующей порции. Регистр тегов не важен.
 */
internal class ThinkSplitter(
    private val onAnswer: (String) -> Unit,
    private val onThinking: (String) -> Unit,
) {
    private val buffer = StringBuilder()
    private var inside = false

    fun feed(chunk: String) {
        if (chunk.isEmpty()) return
        buffer.append(chunk)
        process(eof = false)
    }

    fun finish() {
        process(eof = true)
    }

    private fun process(eof: Boolean) {
        while (true) {
            val text = buffer.toString()
            val lower = text.lowercase()
            if (!inside) {
                val idx = lower.indexOf(OPEN)
                if (idx >= 0) {
                    if (idx > 0) onAnswer(text.substring(0, idx))
                    buffer.delete(0, idx + OPEN.length)
                    inside = true
                    continue
                }
                if (eof) {
                    if (text.isNotEmpty()) onAnswer(text)
                    buffer.setLength(0)
                    return
                }
                val keep = partialTagSuffix(text, OPEN)
                val emitLen = text.length - keep
                if (emitLen > 0) {
                    onAnswer(text.substring(0, emitLen))
                    buffer.delete(0, emitLen)
                }
                return
            } else {
                val idx = lower.indexOf(CLOSE)
                if (idx >= 0) {
                    if (idx > 0) onThinking(text.substring(0, idx))
                    buffer.delete(0, idx + CLOSE.length)
                    inside = false
                    continue
                }
                if (eof) {
                    if (text.isNotEmpty()) onThinking(text)
                    buffer.setLength(0)
                    return
                }
                val keep = partialTagSuffix(text, CLOSE)
                val emitLen = text.length - keep
                if (emitLen > 0) {
                    onThinking(text.substring(0, emitLen))
                    buffer.delete(0, emitLen)
                }
                return
            }
        }
    }

    /** Длина хвоста [text], который может быть началом [tag] (без учёта регистра). */
    private fun partialTagSuffix(text: String, tag: String): Int {
        val max = minOf(text.length, tag.length - 1)
        for (len in max downTo 1) {
            if (text.substring(text.length - len).lowercase() == tag.substring(0, len)) return len
        }
        return 0
    }

    private companion object {
        const val OPEN = "<think>"
        const val CLOSE = "</think>"
    }
}
