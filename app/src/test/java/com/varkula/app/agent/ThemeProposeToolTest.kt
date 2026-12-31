package com.varkula.app.agent

import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeProposeToolTest {

    private val tools = buildTools()
    private val themeTool = tools.firstOrNull { it.spec.name == "theme_propose" }

    @Test
    fun themePropose_exists_doesNotNeedApproval_andDoesNotClaimToApply() {
        assertNotNull("theme_propose must be registered", themeTool)
        val tool = themeTool!!
        // Инструмент только показывает карточку: подтверждение агента не нужно, тема не применяется сама.
        assertEquals(Risk.READ, tool.risk)
        assertTrue(tool.spec.description.contains("НЕ применяется"))
        assertTrue(tool.spec.description.contains("Применить"))
        assertTrue(tool.spec.description.contains("Отклонить"))
    }

    @Test
    fun themePropose_schemaListsColorsTypeAndRequiredFields() {
        val params = themeTool!!.spec.parameters
        val props = params.jsonObject["properties"]!!.jsonObject
        listOf("name", "description", "type", "background", "card", "accent", "text", "muted").forEach { key ->
            assertTrue("schema missing property $key", props.containsKey(key))
        }
        val required = params.jsonObject["required"]!!.jsonArray.map { it.jsonPrimitive.content }.toSet()
        assertEquals(setOf("name", "background", "card", "accent", "text"), required)
        assertTrue("muted must be optional", "muted" !in required)
    }

    @Test
    fun systemPrompt_tellsAgentAboutThemeProposalWithoutAutoApply() {
        val prompt = buildSystemPrompt(com.varkula.app.model.AppState(), null, com.varkula.app.model.Chat())
        assertTrue(prompt.contains("theme_propose"))
        assertTrue(prompt.contains("не применяется"))
        assertTrue(prompt.contains("4.5:1"))
    }

    @Test
    fun allToolsHaveUniqueNames() {
        assertEquals(tools.size, tools.map { it.spec.name }.toSet().size)
    }
}
