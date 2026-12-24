package com.varkula.app.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SseAndStreamTest {

    @Test
    fun parseSse_joinsDataLinesAndKeepsEventNames() {
        val events = parseSse(sequenceOf("event: a", "data: 1", "data: 2", "", "data: 3", "")).toList()
        assertEquals(listOf(SseEvent("a", "1\n2"), SseEvent(null, "3")), events)
    }

    @Test
    fun openAi_streamsTextAndAssemblesToolCalls() {
        val lines = """
            data: {"choices":[{"delta":{"content":"При"}}]}

            data: {"choices":[{"delta":{"content":"вет"}}]}

            data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"c1","function":{"name":"web_search","arguments":"{\"query\":"}}]}}]}

            data: {"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"\"кофе\"}"}}]}}]}

            data: [DONE]

        """.trimIndent().lines().asSequence()
        val deltas = mutableListOf<String>()
        val reply = accumulateOpenAi(lines) { deltas += it }

        assertEquals("Привет", reply.text)
        assertEquals(listOf("При", "вет"), deltas)
        assertEquals(1, reply.toolCalls.size)
        assertEquals("c1", reply.toolCalls[0].id)
        assertEquals("web_search", reply.toolCalls[0].name)
        assertEquals("{\"query\":\"кофе\"}", reply.toolCalls[0].arguments)
    }

    @Test
    fun anthropic_streamsTextThinkingAndToolInput() {
        val lines = """
            event: content_block_start
            data: {"type":"content_block_start","index":0,"content_block":{"type":"thinking","thinking":""}}

            event: content_block_delta
            data: {"type":"content_block_delta","index":0,"delta":{"type":"thinking_delta","thinking":"Думаю"}}

            event: content_block_delta
            data: {"type":"content_block_delta","index":0,"delta":{"type":"signature_delta","signature":"SIG"}}

            event: content_block_start
            data: {"type":"content_block_start","index":1,"content_block":{"type":"text","text":""}}

            event: content_block_delta
            data: {"type":"content_block_delta","index":1,"delta":{"type":"text_delta","text":"Готово"}}

            event: content_block_start
            data: {"type":"content_block_start","index":2,"content_block":{"type":"tool_use","id":"t1","name":"read_file","input":{}}}

            event: content_block_delta
            data: {"type":"content_block_delta","index":2,"delta":{"type":"input_json_delta","partial_json":"{\"path\":"}}

            event: content_block_delta
            data: {"type":"content_block_delta","index":2,"delta":{"type":"input_json_delta","partial_json":"\"a.txt\"}"}}

        """.trimIndent().lines().asSequence()
        val reply = accumulateAnthropic(lines) {}

        assertEquals("Готово", reply.text)
        assertEquals("Думаю", reply.thinking)
        assertEquals("SIG", reply.thinkingSignature)
        assertEquals(1, reply.toolCalls.size)
        assertEquals("t1", reply.toolCalls[0].id)
        assertEquals("read_file", reply.toolCalls[0].name)
        assertEquals("{\"path\":\"a.txt\"}", reply.toolCalls[0].arguments)
    }

    @Test
    fun anthropic_errorEventBecomesException() {
        val lines = sequenceOf(
            "event: error",
            "data: {\"type\":\"error\",\"error\":{\"type\":\"overloaded_error\"}}",
            "",
        )
        try {
            accumulateAnthropic(lines) {}
            fail("ожидалась ошибка потока")
        } catch (e: LlmException) {
            assertTrue(e.message.orEmpty().contains("overloaded_error"))
        }
    }

    @Test
    fun openAi_emptyStreamGivesEmptyReply() {
        val reply = accumulateOpenAi(sequenceOf("data: [DONE]", "")) {}
        assertEquals("", reply.text)
        assertTrue(reply.toolCalls.isEmpty())
        assertNull(reply.thinking)
    }

    @Test
    fun openAi_reasoningContentGoesToThinkingNotToAnswer() {
        val lines = """
            data: {"choices":[{"delta":{"reasoning_content":"Ду"}}]}

            data: {"choices":[{"delta":{"reasoning_content":"маю"}}]}

            data: {"choices":[{"delta":{"content":"От"}}]}

            data: {"choices":[{"delta":{"content":"вет"}}]}

            data: [DONE]

        """.trimIndent().lines().asSequence()
        val deltas = mutableListOf<String>()
        val thoughts = mutableListOf<String>()
        val reply = accumulateOpenAi(lines, onThinking = { thoughts += it }) { deltas += it }

        assertEquals("Ответ", reply.text)
        assertEquals("Думаю", reply.thinking)
        assertEquals(listOf("От", "вет"), deltas)
        assertEquals(listOf("Ду", "маю"), thoughts)
    }

    @Test
    fun openAi_reasoningAliasIsAlsoCaptured() {
        val lines = """
            data: {"choices":[{"delta":{"reasoning":"мысль"}}]}

            data: {"choices":[{"delta":{"content":"Готово"}}]}

            data: [DONE]

        """.trimIndent().lines().asSequence()
        val reply = accumulateOpenAi(lines) {}
        assertEquals("Готово", reply.text)
        assertEquals("мысль", reply.thinking)
    }

    @Test
    fun openAi_thinkTagsInContentAreSplitWithoutLeakingIntoAnswer() {
        val lines = """
            data: {"choices":[{"delta":{"content":"<thi"}}]}

            data: {"choices":[{"delta":{"content":"nk>секрет</th"}}]}

            data: {"choices":[{"delta":{"content":"ink>Ответ"}}]}

            data: [DONE]

        """.trimIndent().lines().asSequence()
        val deltas = mutableListOf<String>()
        val thoughts = mutableListOf<String>()
        val reply = accumulateOpenAi(lines, onThinking = { thoughts += it }) { deltas += it }

        assertEquals("Ответ", reply.text)
        assertEquals(listOf("Ответ"), deltas)
        assertEquals("секрет", reply.thinking)
        assertEquals("секрет", thoughts.joinToString(""))
    }

    @Test
    fun anthropic_thinkingDeltasGoToOnThinking() {
        val lines = """
            data: {"type":"content_block_start","index":0,"content_block":{"type":"thinking","thinking":""}}

            data: {"type":"content_block_delta","index":0,"delta":{"type":"thinking_delta","thinking":"Ду"}}

            data: {"type":"content_block_delta","index":0,"delta":{"type":"thinking_delta","thinking":"маю"}}

            data: {"type":"content_block_start","index":1,"content_block":{"type":"text","text":""}}

            data: {"type":"content_block_delta","index":1,"delta":{"type":"text_delta","text":"Ответ"}}

        """.trimIndent().lines().asSequence()
        val deltas = mutableListOf<String>()
        val thoughts = mutableListOf<String>()
        val reply = accumulateAnthropic(lines, onThinking = { thoughts += it }) { deltas += it }

        assertEquals("Ответ", reply.text)
        assertEquals("Думаю", reply.thinking)
        assertEquals(listOf("Ответ"), deltas)
        assertEquals(listOf("Ду", "маю"), thoughts)
    }
}
