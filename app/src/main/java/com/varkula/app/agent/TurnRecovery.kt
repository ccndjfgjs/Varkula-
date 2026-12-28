package com.varkula.app.agent

import com.varkula.app.model.AnswerStatus
import com.varkula.app.model.ChatMessage
import com.varkula.app.model.Role
import com.varkula.app.model.ToolCall

/** Можно ли повторить ход: последний пузырь — прерванный или остановленный ответ ассистента. */
fun canRetry(messages: List<ChatMessage>): Boolean {
    val last = messages.lastOrNull() ?: return false
    return last.role == Role.ASSISTANT &&
        last.status != AnswerStatus.COMPLETE &&
        last.status != AnswerStatus.ERROR
}

/**
 * Убирает прерванный пузырь перед повтором. Сообщение пользователя и результаты действий остаются,
 * поэтому повтор не дублирует вопрос и не переигрывает уже выполненные команды.
 */
fun dropLastInterrupted(messages: List<ChatMessage>): List<ChatMessage> =
    if (canRetry(messages)) messages.dropLast(1) else messages

/**
 * Результаты для инструментов, не завершённых к моменту остановки.
 * [firstUnfinished] — индекс первого незавершённого вызова: уже выполненные результаты не трогаем.
 * Первый незавершённый мог начаться — его результат неизвестен; остальные ещё не запускались.
 * Повторно эти вызовы не выполняются: модель получит их результат и продолжит с учётом него.
 */
fun unfinishedToolResults(
    calls: List<ToolCall>,
    firstUnfinished: Int,
    interruptedText: String,
    notExecutedText: String,
): List<ChatMessage> {
    if (firstUnfinished >= calls.size) return emptyList()
    return calls.drop(firstUnfinished).mapIndexed { offset, call ->
        ChatMessage(
            role = Role.TOOL,
            text = if (offset == 0) interruptedText else notExecutedText,
            toolCallId = call.id,
            toolName = call.name,
            isError = true,
        )
    }
}
