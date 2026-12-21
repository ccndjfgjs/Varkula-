package com.varkula.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class MemoryIndexTest {

    @Test
    fun queryWords_lowercaseLettersAndDigits_onlyLongEnough_unique() {
        assertEquals(
            listOf("привет", "мир", "2026"),
            memoryQueryWords("Привет, МИР! я и 2026; привет?"),
        )
    }

    @Test
    fun queryWords_dropsSingleLetterAndPunctuation() {
        assertEquals(emptyList<String>(), memoryQueryWords("я и а, б! ??"))
    }

    @Test
    fun queryWords_emptyAndBlankGiveEmptyList() {
        assertEquals(emptyList<String>(), memoryQueryWords(""))
        assertEquals(emptyList<String>(), memoryQueryWords("   ...   "))
    }

    @Test
    fun queryWords_mixedAlphabetAndDigits() {
        assertEquals(
            listOf("gpt4", "модель", "v2"),
            memoryQueryWords("GPT4 модель V2 gpt4"),
        )
    }

    @Test
    fun queryWords_yoIsLetterAndLowercased() {
        assertEquals(listOf("ёжик", "ещё"), memoryQueryWords("ЁЖИК ещё"))
    }

    @Test
    fun matchExpression_prefixEachWordWithOr() {
        assertEquals("привет* OR мир*", memoryMatchExpression(listOf("привет", "мир")))
    }

    @Test
    fun matchExpression_singleWordAndEmpty() {
        assertEquals("слово*", memoryMatchExpression(listOf("слово")))
        assertEquals("", memoryMatchExpression(emptyList()))
    }

    @Test
    fun queryAndMatch_stableOnRepeatedQuery() {
        val words = memoryQueryWords("Ключ API ключ api")
        assertEquals(listOf("ключ", "api"), words)
        assertEquals("ключ* OR api*", memoryMatchExpression(words))
    }
}
