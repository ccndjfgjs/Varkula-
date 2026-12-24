package com.varkula.app.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelCatalogTest {

    @Test
    fun parsesOpenAiStyleList_sortedAndDeduplicated() {
        val json = """{"object":"list","data":[{"id":"gpt-4o"},{"id":"gpt-4o-mini"},{"id":"gpt-4o"}]}"""
        assertEquals(listOf("gpt-4o", "gpt-4o-mini"), parseModelIds(json))
    }

    @Test
    fun stripsModelsPrefixFromGemini() {
        val json = """{"data":[{"id":"models/gemini-3.8-flash"}]}"""
        assertEquals(listOf("gemini-3.8-flash"), parseModelIds(json))
    }

    @Test(expected = LlmException::class)
    fun unexpectedShapeIsError() {
        parseModelIds("""{"error":"no"}""")
    }

    @Test
    fun parsesContextLengthFromOpenRouterStyleResponse() {
        val json = """
            {"data":[
              {"id":"openai/gpt-4o","context_length":128000,
               "top_provider":{"context_length":128000,"max_completion_tokens":16384}},
              {"id":"anthropic/claude-sonnet-5-5","context_length":200000},
              {"id":"unknown/model"}
            ]}
        """.trimIndent()
        val catalog = parseModelCatalog(json)
        assertEquals(
            mapOf("openai/gpt-4o" to 128000, "anthropic/claude-sonnet-5-5" to 200000),
            catalog.limits,
        )
        assertEquals(listOf("anthropic/claude-sonnet-5-5", "openai/gpt-4o", "unknown/model"), catalog.models)
    }

    @Test
    fun parsesDifferentProviderFieldNames() {
        val json = """
            {"data":[
              {"id":"groq-model","context_window":131072},
              {"id":"mistral-model","max_context_length":262144},
              {"id":"vllm-model","max_model_len":32768},
              {"id":"api-claw-model","max_input":1000000,"max_output":128000},
              {"id":"gemini-model","inputTokenLimit":1048576},
              {"id":"nested-model","limits":{"context":200000,"max_output":8192}},
              {"id":"string-model","context_length":"64000"}
            ]}
        """.trimIndent()
        val limits = parseModelCatalog(json).limits
        assertEquals(131072, limits["groq-model"])
        assertEquals(262144, limits["mistral-model"])
        assertEquals(32768, limits["vllm-model"])
        assertEquals(1000000, limits["api-claw-model"])
        assertEquals(1048576, limits["gemini-model"])
        assertEquals(200000, limits["nested-model"])
        assertEquals(64000, limits["string-model"])
    }

    @Test
    fun ignoresOutputLimitsAndInvalidValues() {
        val json = """
            {"data":[
              {"id":"output-only","max_tokens":4096,"max_completion_tokens":8192,"max_output_tokens":16384},
              {"id":"zero","context_length":0},
              {"id":"negative","context_window":-1},
              {"id":"unlimited","context_length":"unlimited"},
              {"id":"too-small","context_length":512},
              {"id":"too-big","context_length":999999999},
              {"id":"float","context_length":128000.0}
            ]}
        """.trimIndent()
        val catalog = parseModelCatalog(json)
        assertNull(catalog.limits["output-only"])
        assertNull(catalog.limits["zero"])
        assertNull(catalog.limits["negative"])
        assertNull(catalog.limits["unlimited"])
        assertNull(catalog.limits["too-small"])
        assertNull(catalog.limits["too-big"])
        assertEquals(128000, catalog.limits["float"])
        // Модели без лимита всё равно остаются в списке.
        assertEquals(7, catalog.models.size)
    }

    @Test
    fun topLevelFieldWinsOverNestedAndOutput() {
        val json = """{"data":[{"id":"m","context_length":100000,"top_provider":{"context_length":64000}}]}"""
        val limits = parseModelCatalog(json).limits
        assertEquals(100000, limits["m"])
    }

    @Test
    fun geminiModelsPrefixStrippedFromLimitKeyToo() {
        val json = """{"data":[{"id":"models/gemini-3.8-flash","inputTokenLimit":1000000}]}"""
        val catalog = parseModelCatalog(json)
        assertEquals(1000000, catalog.limits["gemini-3.8-flash"])
    }
}
