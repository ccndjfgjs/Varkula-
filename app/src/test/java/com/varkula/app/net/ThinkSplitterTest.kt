package com.varkula.app.net

import org.junit.Assert.assertEquals
import org.junit.Test

class ThinkSplitterTest {

    private fun run(chunks: List<String>): Pair<String, String> {
        val answer = StringBuilder()
        val thinking = StringBuilder()
        val splitter = ThinkSplitter({ answer.append(it) }, { thinking.append(it) })
        chunks.forEach { splitter.feed(it) }
        splitter.finish()
        return answer.toString() to thinking.toString()
    }

    @Test
    fun simpleThinkingBlock_isSeparatedFromAnswer() {
        val (answer, thinking) = run(listOf("<think>Сначала подумаю</think>Готовый ответ"))
        assertEquals("Готовый ответ", answer)
        assertEquals("Сначала подумаю", thinking)
    }

    @Test
    fun tagsSplitAcrossChunks_areAssembledWithoutLeakingIntoAnswer() {
        val (answer, thinking) = run(listOf("До <thi", "nk>секрет</th", "ink> После"))
        assertEquals("До  После", answer)
        assertEquals("секрет", thinking)
    }

    @Test
    fun multipleThinkingBlocks_andCaseInsensitiveTags() {
        val (answer, thinking) = run(listOf("<THINK>раз</THINK>один <Think>два</think> два"))
        assertEquals("один  два", answer)
        assertEquals("раздва", thinking)
    }

    @Test
    fun unclosedThinking_atFinishGoesToThinking() {
        val (answer, thinking) = run(listOf("Ответ<think>не закрыли"))
        assertEquals("Ответ", answer)
        assertEquals("не закрыли", thinking)
    }

    @Test
    fun textWithoutTags_isAnswerOnly() {
        val (answer, thinking) = run(listOf("Просто текст без тегов"))
        assertEquals("Просто текст без тегов", answer)
        assertEquals("", thinking)
    }

    @Test
    fun loneAngleBrackets_areNotMistakenForTags() {
        val (answer, thinking) = run(listOf("1 < 2 и 3 > 2"))
        assertEquals("1 < 2 и 3 > 2", answer)
        assertEquals("", thinking)
    }

    @Test
    fun emptyChunks_doNotBreakSplitting() {
        val (answer, thinking) = run(listOf("", "<think>", "", "мысль", "</think>", "", "ответ", ""))
        assertEquals("ответ", answer)
        assertEquals("мысль", thinking)
    }
}
