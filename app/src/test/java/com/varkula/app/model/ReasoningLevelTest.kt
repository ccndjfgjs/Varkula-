package com.varkula.app.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReasoningLevelTest {

    @Test
    fun exactlyFourLevels_inAgreedOrder() {
        assertEquals(
            listOf("OFF", "LOW", "MEDIUM", "HIGH"),
            ReasoningLevel.entries.map { it.name },
        )
        assertEquals(4, ReasoningLevel.entries.size)
    }

    @Test
    fun everyLevelHasItsOwnResolvedLabel() {
        val res = ReasoningLevel.entries.map { it.labelRes }
        assertEquals(4, res.toSet().size)
        assertTrue(res.all { it != 0 })
        // Русские подписи (для промптов/логов) тоже заданы и уникальны.
        assertEquals(listOf("Выкл", "Низкий", "Средний", "Высокий"), ReasoningLevel.entries.map { it.label })
    }

    @Test
    fun settingsDefaultReasoning_isOneOfFourLevels() {
        assertTrue(Settings().reasoning in ReasoningLevel.entries)
    }
}
