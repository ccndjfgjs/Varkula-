package com.varkula.app.agent

import com.varkula.app.model.AppState
import com.varkula.app.model.Attachment
import com.varkula.app.model.Chat
import com.varkula.app.model.ChatMessage
import com.varkula.app.model.Protocol
import com.varkula.app.model.ProviderConfig
import com.varkula.app.model.Role
import com.varkula.app.model.Settings
import com.varkula.app.net.ToolSpec
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextUsageTest {

    @Test
    fun estimateTokens_emptyAndLatinAndCyrillic() {
        assertEquals(0, estimateTokens(""))
        assertEquals(1, estimateTokens("abcd"))
        assertEquals(2, estimateTokens("абвг"))
        // 4 латинских символа = 1 токен, 4 кириллических = 2 токена.
        assertEquals(3, estimateTokens("abcdабвг"))
    }

    @Test
    fun estimateToolsTokens_sumsNameDescriptionAndSchema() {
        val tool = ToolSpec("web_search", "Поиск в интернете", buildJsonObject { put("type", "object") })
        val one = estimateToolsTokens(listOf(tool))
        assertTrue(one > 0)
        assertEquals(one * 2, estimateToolsTokens(listOf(tool, tool)))
        assertEquals(0, estimateToolsTokens(emptyList()))
    }

    @Test
    fun defaultContextLimit_knowsModelFamilies() {
        assertEquals(1_000_000, defaultContextLimit("gemini-3.8-flash"))
        assertEquals(2_000_000, defaultContextLimit("gemini-1.5-pro-latest"))
        assertEquals(200_000, defaultContextLimit("claude-sonnet-5-5"))
        assertEquals(1_000_000, defaultContextLimit("claude-sonnet-4-5[1m]"))
        assertEquals(400_000, defaultContextLimit("deepseek-ai/DeepSeek-V4-Flash-0731"))
        assertEquals(131_072, defaultContextLimit("qwen3.8-max"))
        assertEquals(1_000_000, defaultContextLimit("gpt-4.1"))
        assertEquals(400_000, defaultContextLimit("gpt-5.6-sol"))
        assertEquals(400_000, defaultContextLimit("gpt-6-astra"))
        assertEquals(128_000, defaultContextLimit("gpt-4o-mini"))
        assertEquals(200_000, defaultContextLimit("o3-mini"))
        assertEquals(131_072, defaultContextLimit("grok-4.7"))
        assertEquals(256_000, defaultContextLimit("kimi-k3"))
        assertEquals(200_000, defaultContextLimit("glm-5.3-flash"))
        assertEquals(128_000, defaultContextLimit("glm-4-flash"))
        assertEquals(131_072, defaultContextLimit("meta-llama/Llama-3.3-70B-Instruct"))
        assertEquals(4_096, defaultContextLimit("llama-2-13b"))
        assertEquals(8_192, defaultContextLimit("gemma-2-9b"))
        assertEquals(128_000, defaultContextLimit("gemma-3-27b"))
        assertEquals(32_768, defaultContextLimit("mixtral-8x7b"))
        assertEquals(256_000, defaultContextLimit("command-a-03-2025"))
        assertEquals(1_000_000, defaultContextLimit("nvidia/nemotron-3.5-super-vl:free"))
        assertEquals(128_000, defaultContextLimit("unknown-model"))
        assertEquals(128_000, defaultContextLimit(""))
    }

    @Test
    fun resolveContextLimit_manualOverrideWins() {
        assertEquals(200_000, resolveContextLimit("claude-sonnet-5-5", 0))
        assertEquals(50_000, resolveContextLimit("claude-sonnet-5-5", 50_000))
        assertEquals(128_000, resolveContextLimit(null, 0))
    }

    @Test
    fun resolveContextLimit_learnedLimitWinsOverDictionaryAndSupportsAliases() {
        val learned = mapOf(
            "openai/gpt-4o" to 64_000,
            "deepseek-v4.1-flash" to 500_000,
            "models/gemini-3.8-flash" to 900_000,
        )
        // Провайдер сообщил лимит меньше справочного — верим провайдеру.
        assertEquals(64_000, resolveContextLimit("openai/gpt-4o", 0, learned))
        // Точное имя и без двоеточия-суффикса.
        assertEquals(500_000, resolveContextLimit("deepseek-v4.1-flash:free", 0, learned))
        // Регистр и префикс models/ не важны.
        assertEquals(900_000, resolveContextLimit("Gemini-3.8-Flash", 0, learned))
        // Ручная правка всё равно главнее провайдера.
        assertEquals(12_000, resolveContextLimit("openai/gpt-4o", 12_000, learned))
        // Без лимита провайдера — справочник.
        assertEquals(1_000_000, resolveContextLimit("gemini-3.8-flash", 0, emptyMap()))
    }

    @Test
    fun resolveContextLimit_anthropicProtocolFallback() {
        assertEquals(200_000, resolveContextLimit("my-custom-claude-endpoint", 0, emptyMap(), Protocol.ANTHROPIC))
        assertEquals(128_000, resolveContextLimit("my-custom-endpoint", 0, emptyMap(), Protocol.OPENAI_COMPATIBLE))
        // Справочник всё равно важнее протокольной подстраховки.
        assertEquals(1_000_000, resolveContextLimit("gpt-4.1", 0, emptyMap(), Protocol.ANTHROPIC))
    }

    @Test
    fun formatTokenCount_shortAndThousandsAndMillions() {
        assertEquals("950", formatTokenCount(950))
        assertEquals("0", formatTokenCount(0))
        assertEquals("189k", formatTokenCount(189_400))
        assertEquals("1M", formatTokenCount(1_000_000))
        assertEquals("1.2M", formatTokenCount(1_200_000))
    }

    @Test
    fun formatExactTokens_groupsDigits() {
        assertEquals("0", formatExactTokens(0))
        assertEquals("999", formatExactTokens(999))
        assertEquals("1 000", formatExactTokens(1000))
        assertEquals("189 400", formatExactTokens(189_400))
        assertEquals("1 234 567", formatExactTokens(1_234_567))
    }

    @Test
    fun contextGrowth_returnsLastPointsAndPeakIncrease() {
        assertTrue(contextGrowth(emptyList()).points.isEmpty())
        assertEquals(0, contextGrowth(emptyList()).peakDelta)

        val g = contextGrowth(listOf(100, 150, 120, 300), limit = 3)
        assertEquals(listOf(150, 120, 300), g.points)
        // Первая точка считается от нуля: 150, затем -30 и +180.
        assertEquals(180, g.peakDelta)

        val capped = contextGrowth((1..100).toList())
        assertEquals(40, capped.points.size)
        assertEquals(61, capped.points.first())
        assertEquals(100, capped.points.last())
    }

    private fun tool() = ToolSpec("web_search", "Поиск", buildJsonObject { put("type", "object") })

    private fun provider(model: String, protocol: Protocol = Protocol.OPENAI_COMPATIBLE) = ProviderConfig(
        id = "p1",
        name = "Test",
        protocol = protocol,
        baseUrl = "https://example.test/v1",
        apiKey = "k",
        model = model,
    )

    @Test
    fun buildContextSnapshot_splitsCategoriesAndSkipsOldMessages() {
        val state = AppState(
            providers = listOf(provider("deepseek-v4-flash-0731")),
            settings = Settings(activeProviderId = "p1"),
        )
        val chat = Chat(
            messages = listOf(
                ChatMessage(role = Role.USER, text = "старое сообщение до очистки"),
                ChatMessage(
                    role = Role.USER,
                    text = "Привет",
                    attachments = listOf(Attachment("/tmp/photo.jpg", "image/jpeg")),
                ),
                ChatMessage(role = Role.ASSISTANT, text = "Ответ", thinking = "скрытые размышления"),
                ChatMessage(role = Role.TOOL, text = "результат инструмента", toolCallId = "c1"),
            ),
            contextFromIndex = 1,
        )

        val snap = buildContextSnapshot(state, chat, listOf(tool()))
        val byKind = snap.slices.associate { it.kind to it.tokens }

        assertTrue(byKind.getValue(ContextKind.SYSTEM) > 0)
        assertTrue(byKind.getValue(ContextKind.TOOLS) > 0)
        assertEquals(estimateTokens("Привет"), byKind.getValue(ContextKind.USER))
        assertEquals(estimateTokens("Ответ"), byKind.getValue(ContextKind.ASSISTANT))
        assertEquals(estimateTokens("результат инструмента"), byKind.getValue(ContextKind.TOOL_RESULTS))
        // Для OpenAI-совместимых размышления в историю запроса не уходят.
        assertEquals(0, byKind.getValue(ContextKind.THINKING))
        assertEquals(IMAGE_TOKENS, byKind.getValue(ContextKind.ATTACHMENTS))
        assertEquals(snap.slices.sumOf { it.tokens }, snap.total)
        assertEquals(400_000, snap.limit)
        assertEquals(snap.total * 100 / 400_000, snap.percent)
    }

    @Test
    fun buildContextSnapshot_anthropicCountsThinking_andManualLimitApplies() {
        val state = AppState(
            providers = listOf(provider("claude-sonnet-5-5", Protocol.ANTHROPIC)),
            settings = Settings(activeProviderId = "p1", contextLimitOverride = 50_000),
        )
        val chat = Chat(
            messages = listOf(
                ChatMessage(role = Role.USER, text = "Вопрос"),
                ChatMessage(role = Role.ASSISTANT, text = "Ответ", thinking = "размышление над ответом"),
            ),
        )
        val snap = buildContextSnapshot(state, chat, emptyList())
        val thinking = snap.slices.first { it.kind == ContextKind.THINKING }.tokens
        assertEquals(estimateTokens("размышление над ответом"), thinking)
        assertEquals(50_000, snap.limit)
    }

    @Test
    fun buildContextSnapshot_usesLearnedLimitFromProviderAndManualOverride() {
        val base = provider("custom-model")
        val state = AppState(
            providers = listOf(base.copy(modelLimits = mapOf("custom-model" to 222_000))),
            settings = Settings(activeProviderId = "p1"),
        )
        assertEquals(222_000, buildContextSnapshot(state, Chat(), emptyList()).limit)

        val manual = state.copy(settings = state.settings.copy(contextLimitOverride = 50_000))
        assertEquals(50_000, buildContextSnapshot(manual, Chat(), emptyList()).limit)
    }

    @Test
    fun buildContextSnapshot_withoutChatStillReturnsSystemAndTools() {
        val state = AppState(settings = Settings())
        val snap = buildContextSnapshot(state, null, listOf(tool()))
        val byKind = snap.slices.associate { it.kind to it.tokens }
        assertTrue(byKind.getValue(ContextKind.SYSTEM) > 0)
        assertTrue(byKind.getValue(ContextKind.TOOLS) > 0)
        assertEquals(0, byKind.getValue(ContextKind.USER))
        assertEquals(128_000, snap.limit)
    }

    @Test
    fun providerConfig_oldJsonWithoutModelLimitsReads_andLimitsSurviveRoundTrip() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val old = """{"id":"p1","name":"Old","protocol":"OPENAI_COMPATIBLE","baseUrl":"https://x/v1","apiKey":"k","model":"gpt-4o"}"""
        val decoded = json.decodeFromString(ProviderConfig.serializer(), old)
        assertTrue(decoded.modelLimits.isEmpty())

        val withLimits = decoded.copy(modelLimits = mapOf("gpt-4o" to 64_000))
        val again = json.decodeFromString(ProviderConfig.serializer(), json.encodeToString(ProviderConfig.serializer(), withLimits))
        assertEquals(mapOf("gpt-4o" to 64_000), again.modelLimits)
    }

    @Test
    fun buildSystemPrompt_mentionsBrowserSearchOnlyWhenEnabled() {
        val off = buildSystemPrompt(AppState(settings = Settings(searchViaBrowser = false)), null, Chat())
        val on = buildSystemPrompt(AppState(settings = Settings(searchViaBrowser = true)), null, Chat())
        assertTrue(!off.contains("через встроенный браузер Firefox"))
        assertTrue(on.contains("через встроенный браузер Firefox"))
    }
}
