package com.varkula.app.ui

import com.varkula.app.model.AnswerStatus
import com.varkula.app.model.ChatMessage
import com.varkula.app.model.Role
import com.varkula.app.model.ToolCall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatFeedTest {

    private val call = ToolCall("c1", "browser_open", "{\"url\":\"https://example.com\"}")

    @Test
    fun intermediateTextWithToolCalls_isNotShownAsAnswer() {
        val msgs = listOf(
            ChatMessage(role = Role.USER, text = "Открой сайт"),
            ChatMessage(role = Role.ASSISTANT, text = "Сейчас открою…", toolCalls = listOf(call)),
            ChatMessage(role = Role.TOOL, text = "Открыто: example.com", toolCallId = "c1", toolName = "browser_open"),
            ChatMessage(role = Role.ASSISTANT, text = "Готово, сайт открыт."),
        )

        val feed = buildFeed(msgs)

        assertEquals(3, feed.size)
        assertTrue(feed[0] is FeedItem.User)
        val actions = feed[1] as FeedItem.Actions
        assertEquals(1, actions.calls.size)
        assertEquals(ActionState.DONE, actions.calls[0].state)
        assertEquals("Открыто: example.com", actions.calls[0].result?.text)
        val answer = feed[2] as FeedItem.Answer
        assertEquals("Готово, сайт открыт.", answer.message.text)
        assertNotEquals("Сейчас открою…", answer.message.text)
        // Промежуточный текст остался в данных сообщения, но в ответ не попал.
        assertEquals("Сейчас открою…", msgs[1].text)
    }

    @Test
    fun toolResultsDoNotAppearAsSeparateFeedItems() {
        val msgs = listOf(
            ChatMessage(role = Role.ASSISTANT, text = "", toolCalls = listOf(call)),
            ChatMessage(role = Role.TOOL, text = "сырой вывод", toolCallId = "c1", toolName = "browser_open"),
        )
        val feed = buildFeed(msgs)
        assertEquals(1, feed.size)
        assertTrue(feed[0] is FeedItem.Actions)
    }

    @Test
    fun actionStates_reflectResult() {
        val done = ActionEntry(call, ChatMessage(role = Role.TOOL, text = "ok", toolCallId = "c1"))
        val failed = ActionEntry(call, ChatMessage(role = Role.TOOL, text = "Ошибка", toolCallId = "c1", isError = true))
        val running = ActionEntry(call, null)
        assertEquals(ActionState.DONE, done.state)
        assertEquals(ActionState.ERROR, failed.state)
        assertEquals(ActionState.RUNNING, running.state)
    }

    @Test
    fun orphanToolMessage_isSkipped() {
        val msgs = listOf(
            ChatMessage(role = Role.USER, text = "Привет"),
            ChatMessage(role = Role.TOOL, text = "сирота", toolCallId = "zzz"),
            ChatMessage(role = Role.ASSISTANT, text = "Ответ"),
        )
        val feed = buildFeed(msgs)
        assertEquals(2, feed.size)
        assertTrue(feed.all { it !is FeedItem.Actions })
    }

    @Test
    fun actionsKeepAssistantThinking() {
        val msgs = listOf(
            ChatMessage(role = Role.ASSISTANT, text = "", thinking = "сначала посмотрю сайт", toolCalls = listOf(call)),
            ChatMessage(role = Role.TOOL, text = "ok", toolCallId = "c1"),
        )
        val actions = buildFeed(msgs).single() as FeedItem.Actions
        assertEquals("сначала посмотрю сайт", actions.thinking)
    }

    @Test
    fun partialAnswerStaysInFeedWithStatus() {
        val msgs = listOf(
            ChatMessage(role = Role.USER, text = "Расскажи"),
            ChatMessage(role = Role.ASSISTANT, text = "Начало отве", status = AnswerStatus.INTERRUPTED, errorText = "Обрыв"),
        )
        val feed = buildFeed(msgs)
        val answer = feed[1] as FeedItem.Answer
        assertEquals(AnswerStatus.INTERRUPTED, answer.message.status)
        assertEquals("Начало отве", answer.message.text)
        assertEquals(1, feed.count { it is FeedItem.Answer })
    }
}
