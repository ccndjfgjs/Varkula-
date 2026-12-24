package com.varkula.app.agent

import com.varkula.app.model.AppState
import com.varkula.app.model.Chat
import com.varkula.app.model.Project
import com.varkula.app.model.Role
import java.time.LocalDate

/**
 * Системный промпт хода агента: базовые правила, инструкции проекта, доступные навыки,
 * явно вызванные через «@» навыки и память подключённых баз.
 *
 * Вынесен отдельно, чтобы его можно было посчитать для панели «Занято контекста»
 * без запуска хода агента.
 */
fun buildSystemPrompt(s: AppState, project: Project?, chat: Chat): String = buildString {
    appendLine("Ты — агент в приложении Varkula на Android. Отвечай на языке пользователя, кратко и по делу.")
    appendLine("Сегодня: ${LocalDate.now()}.")
    appendLine("Режим работы: ${s.settings.autonomy.label} — ${s.settings.autonomy.description}.")
    appendLine(
        "У тебя есть инструменты для файлов, памяти, навыков и браузера. " +
            "Записывай в память устойчивые факты о пользователе и проекте (memory_add). " +
            "Создавай навык (skill_create), когда одна и та же процедура повторяется."
    )
    appendLine(
        "Если пользователь просит открыть сайт, посмотреть страницу или что-то нажать — вызови browser_open, затем browser_read; " +
            "не отвечай по памяти. Для свежих сведений сначала вызови web_search, затем web_fetch нужной страницы."
    )
    if (s.settings.searchViaBrowser) {
        appendLine("Поиск в интернете (web_search) сейчас выполняется через встроенный браузер Firefox.")
    }
    project?.let { p ->
        if (p.instructions.isNotBlank()) {
            appendLine()
            appendLine("Инструкции проекта «${p.name}»:")
            appendLine(p.instructions)
        }
    }
    val skills = s.skills.filter { it.enabled && (project == null || it.id in project.skillIds) }
    if (skills.isNotEmpty()) {
        appendLine()
        appendLine("Доступные навыки:")
        skills.forEach { appendLine("- ${it.name}: ${it.description}\n  ${it.instructions}") }
    }
    // Навыки, вызванные через «@» в последнем сообщении пользователя, действуют на этот ход.
    val invoked = (chat.messages.lastOrNull { it.role == Role.USER }?.skillIds).orEmpty()
        .mapNotNull { id -> s.skills.firstOrNull { it.id == id } }
    if (invoked.isNotEmpty()) {
        appendLine()
        appendLine("Пользователь явно вызвал навыки для этого сообщения:")
        invoked.forEach { appendLine("- ${it.name}:\n  ${it.instructions}") }
    }
    // Базы проекта подключаются внутри проекта; любые другие базы — только если выбраны для этого чата.
    val bases = s.memoryBases.filter {
        it.id in (project?.memoryBaseIds).orEmpty() || it.id in chat.contextBaseIds
    }
    if (bases.isNotEmpty()) {
        appendLine()
        appendLine("Память:")
        bases.forEach { b ->
            appendLine("[${b.name}]")
            b.facts.takeLast(200).forEach { appendLine("- ${it.text}") }
        }
    }
}.take(30_000)
