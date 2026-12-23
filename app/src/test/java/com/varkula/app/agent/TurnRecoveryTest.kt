package com.varkula.app.agent

import com.varkula.app.model.AnswerStatus
import com.varkula.app.model.ChatMessage
import com.varkula.app.model.Role
import com.varkula.app.model.ToolCall
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TurnRecoveryTest {

    private val call1 = ToolCall("c1", "browser_open", "{\"url\":\"https://example.com\"}")
    private val call2 = ToolCall("c2", "browser_click", "{\"selector\":\"a\"}")
    private val call3 = ToolCall("c3", "browser_read", "{}")

    @Test
    fun lastCompleteAnswer_isNotRetryable() {
        val msgs = listOf(
            ChatMessage(role = Role.USER, text = "Привет"),
            ChatMessage(role = Role.ASSISTANT, text = "Готово"),
        )
        assertFalse(canRetry(msgs))
        assertEquals(msgs, dropLastInterrupted(msgs))
    }

    @Test
    fun interruptedOrStoppedAnswer_isRetryable() {
        val user = ChatMessage(role = Role.USER, text = "Открой сайт")
        for (status in listOf(AnswerStatus.INTERRUPTED, AnswerStatus.STOPPED)) {
            val partial = ChatMessage(role = Role.ASSISTANT, text = "Сейчас", status = status)
            val msgs = listOf(user, partial)
            assertTrue(canRetry(msgs))
            // Прерванный пузырь убирается, вопрос пользователя остаётся ровно один.
            assertEquals(listOf(user), dropLastInterrupted(msgs))
        }
    }

    @Test
    fun retryKeepsCompletedToolResultsAndDoesNotTouchUserMessage() {
        val user = ChatMessage(role = Role.USER, text = "Открой сайт")
        val assistant = ChatMessage(role = Role.ASSISTANT, text = "Открываю", toolCalls = listOf(call1, call2))
        val done = ChatMessage(role = Role.TOOL, text = "Открыто: example.com", toolCallId = "c1", toolName = "browser_open")
        val stopped = ChatMessage(role = Role.ASSISTANT, text = "", status = AnswerStatus.INTERRUPTED, errorText = "Обрыв")
        val msgs = listOf(user, assistant, done, stopped)

        val next = dropLastInterrupted(msgs)

        assertEquals(listOf(user, assistant, done), next)
        assertEquals(1, next.count { it.role == Role.USER })
        assertTrue(next.any { it.toolCallId == "c1" && it.text == "Открыто: example.com" })
    }

    @Test
    fun unfinishedTools_getHonestResultsAndAreNotReplayed() {
        val filler = unfinishedToolResults(
            listOf(call1, call2, call3),
            firstUnfinished = 1,
            interruptedText = "Выполнение прервано, результат неизвестен",
            notExecutedText = "Не выполнено: выполнение остановлено",
        )

        assertEquals(2, filler.size)
        // call1 уже выполнен — его результат остаётся настоящим.
        assertTrue(filler.none { it.toolCallId == "c1" })
        // call2 мог начаться — результат неизвестен.
        val c2 = filler.first { it.toolCallId == "c2" }
        assertEquals("Выполнение прервано, результат неизвестен", c2.text)
        assertTrue(c2.isError)
        assertEquals(Role.TOOL, c2.role)
        assertEquals("browser_click", c2.toolName)
        // call3 не начинался — честно помечено как невыполненное.
        val c3 = filler.first { it.toolCallId == "c3" }
        assertEquals("Не выполнено: выполнение остановлено", c3.text)
        assertTrue(c3.isError)
    }

    @Test
    fun firstUnfinished_callIsMarkedUnknown_andAllDoneGivesNothing() {
        val filler = unfinishedToolResults(listOf(call1, call2), 0, "прервано", "не выполнено")
        assertEquals(2, filler.size)
        assertEquals("прервано", filler[0].text)
        assertEquals("не выполнено", filler[1].text)
        assertTrue(unfinishedToolResults(listOf(call1), 1, "прервано", "не выполнено").isEmpty())
    }

    @Test
    fun oldMessageWithoutStatus_readsAsComplete() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val old = json.decodeFromString(ChatMessage.serializer(), """{"id":"m1","role":"ASSISTANT","text":"Привет"}""")
        assertEquals(AnswerStatus.COMPLETE, old.status)
        assertNull(old.errorText)
    }

    @Test
    fun stoppedMessage_roundTripsWithPartialText() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val msg = ChatMessage(role = Role.ASSISTANT, text = "Половина отве", status = AnswerStatus.STOPPED)
        val decoded = json.decodeFromString(ChatMessage.serializer(), json.encodeToString(ChatMessage.serializer(), msg))
        assertEquals("Половина отве", decoded.text)
        assertEquals(AnswerStatus.STOPPED, decoded.status)
    }
}
