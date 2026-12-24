package com.varkula.app.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UserPresetTest {

    private val builtin = setOf("OpenAI", "Anthropic (Claude)", "Groq")

    @Test
    fun validPreset_passesValidation() {
        assertNull(
            validateUserPreset(
                name = "Sybil",
                baseUrl = "https://api.hub.sybil.com/v1",
                model = "deepseek-v4.1-flash",
                builtinNames = builtin,
                userPresets = emptyList(),
            )
        )
    }

    @Test
    fun emptyName_isRejected() {
        assertEquals(
            PresetError.EMPTY_NAME,
            validateUserPreset("  ", "https://api.example.com/v1", "m", builtin, emptyList()),
        )
    }

    @Test
    fun urlWithoutScheme_isRejected() {
        assertEquals(
            PresetError.BAD_URL,
            validateUserPreset("Test", "api.example.com/v1", "m", builtin, emptyList()),
        )
        assertEquals(
            PresetError.BAD_URL,
            validateUserPreset("Test", "ftp://example.com", "m", builtin, emptyList()),
        )
    }

    @Test
    fun emptyModel_isRejected() {
        assertEquals(
            PresetError.EMPTY_MODEL,
            validateUserPreset("Test", "https://api.example.com/v1", " ", builtin, emptyList()),
        )
    }

    @Test
    fun duplicateOfBuiltin_isRejected_caseInsensitive() {
        assertEquals(
            PresetError.DUPLICATE_NAME,
            validateUserPreset("openai", "https://api.openai.com/v1", "gpt-4o", builtin, emptyList()),
        )
    }

    @Test
    fun duplicateOfUserPreset_isRejected_caseInsensitive() {
        val existing = listOf(buildUserPreset("Sybil", "https://a.example/v1", "m", Protocol.OPENAI_COMPATIBLE))
        assertEquals(
            PresetError.DUPLICATE_NAME,
            validateUserPreset("SYBIL", "https://b.example/v1", "m2", builtin, existing),
        )
    }

    @Test
    fun buildTrimsAndKeepsProtocol() {
        val p = buildUserPreset("  Sybil  ", " https://api.hub.sybil.com/v1 ", " deepseek-v4.1-flash ", Protocol.ANTHROPIC)
        assertEquals("Sybil", p.name)
        assertEquals("https://api.hub.sybil.com/v1", p.baseUrl)
        assertEquals("deepseek-v4.1-flash", p.model)
        assertEquals(Protocol.ANTHROPIC, p.protocol)
        assertTrue(p.id.isNotBlank())
    }

    @Test
    fun removeById_andByName() {
        val a = buildUserPreset("Alpha", "https://a.example/v1", "m", Protocol.OPENAI_COMPATIBLE)
        val b = buildUserPreset("Beta", "https://b.example/v1", "m", Protocol.OPENAI_COMPATIBLE)
        val restById = removeUserPreset(listOf(a, b), a.id)
        assertEquals(listOf("Beta"), restById.map { it.name })
        val restByName = removeUserPreset(listOf(a, b), "beta")
        assertEquals(listOf("Alpha"), restByName.map { it.name })
        assertEquals(2, removeUserPreset(listOf(a, b), "missing").size)
    }

    @Test
    fun draftFromPreset_hasEmptyKeyAndSameFields() {
        val p = buildUserPreset("Sybil", "https://api.hub.sybil.com/v1", "deepseek-v4.1-flash", Protocol.OPENAI_COMPATIBLE)
        val draft = p.toProviderDraft()
        assertEquals("Sybil", draft.name)
        assertEquals("https://api.hub.sybil.com/v1", draft.baseUrl)
        assertEquals("deepseek-v4.1-flash", draft.model)
        assertEquals(Protocol.OPENAI_COMPATIBLE, draft.protocol)
        assertEquals("", draft.apiKey)
        assertNotNull(draft.id)
    }

    @Test
    fun settingsDefaultHasNoUserPresets() {
        assertTrue(Settings().userPresets.isEmpty())
    }
}
