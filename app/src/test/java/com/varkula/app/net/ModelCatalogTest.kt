package com.varkula.app.net

import org.junit.Assert.assertEquals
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
}
