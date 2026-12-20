package com.varkula.app.agent

import android.content.Context
import android.net.Uri
import com.varkula.app.files.FileWorkspace
import com.varkula.app.files.TreeWorkspace
import com.varkula.app.files.WorkspaceFs
import com.varkula.app.browser.BrowserController
import com.varkula.app.data.Store
import com.varkula.app.model.AppState
import com.varkula.app.model.Attachment
import com.varkula.app.model.AutonomyMode
import com.varkula.app.model.Chat
import com.varkula.app.model.ChatMessage
import com.varkula.app.model.Project
import com.varkula.app.model.Role
import com.varkula.app.model.ToolCall
import com.varkula.app.model.newId
import com.varkula.app.net.LlmClient
import com.varkula.app.net.parseJsonObject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.OkHttpClient
import java.io.File
import java.time.LocalDate

/** Запрос на подтверждение действия; пользователь отвечает через [AgentRunner.resolve]. */
data class ApprovalRequest(
    val id: String,
    val toolName: String,
    val arguments: String,
    val risk: Risk,
    val reply: CompletableDeferred<Boolean>,
)

fun needsApproval(mode: AutonomyMode, risk: Risk): Boolean = when (mode) {
    AutonomyMode.AUTO -> false
    AutonomyMode.ASK_RISKY -> risk == Risk.DANGEROUS
    AutonomyMode.ASK_ALL -> risk != Risk.READ
}

/**
 * Цикл агента: запрос к модели → вызовы инструментов → результаты → снова модель,
 * пока модель не даст ответ без вызовов инструментов.
 */
class AgentRunner(
    private val store: Store,
    private val llm: LlmClient,
    private val tools: List<Tool>,
    private val http: OkHttpClient,
    private val workspaceRoot: File,
    private val openUrl: (String) -> Unit,
    private val browser: BrowserController,
    private val appContext: Context,
) {
    val pending = MutableStateFlow<ApprovalRequest?>(null)
    val busy = MutableStateFlow(false)

    fun resolve(approved: Boolean) {
        pending.value?.reply?.complete(approved)
    }

    /** Отправляет сообщение и возвращает текст финального ответа этого хода; null, если ответа нет из-за ошибки. */
    suspend fun send(chatId: String, text: String, attachments: List<Attachment>, skillIds: List<String> = emptyList()): String? {
        append(chatId, ChatMessage(role = Role.USER, text = text, attachments = attachments, skillIds = skillIds))
        store.update { s ->
            s.copy(chats = s.chats.map { c ->
                if (c.id == chatId && c.title == "Новый чат") {
                    c.copy(title = text.lineSequence().firstOrNull().orEmpty().take(40).ifBlank { "Чат" })
                } else c
            })
        }

        busy.value = true
        var answer: String? = null
        try {
            var step = 0
            while (step < MAX_STEPS) {
                step++
                val s = store.state.value
                val chat = s.chats.firstOrNull { it.id == chatId } ?: return null
                val project = s.projects.firstOrNull { it.id == chat.projectId }
                val provider = s.providers.firstOrNull { it.id == s.settings.activeProviderId }
                    ?: throw IllegalStateException("Не выбран провайдер API. Добавьте его в разделе «Провайдеры API».")

                // Пустое сообщение-заглушка показывает ответ по мере поступления.
                val streamId = newId()
                append(chatId, ChatMessage(id = streamId, role = Role.ASSISTANT, text = ""))
                val streamed = StringBuilder()
                var lastPreview = 0L
                val reply = try {
                    llm.complete(
                        p = provider,
                        system = systemPrompt(s, project, chat),
                        messages = chat.messages.drop(chat.contextFromIndex.coerceAtMost(chat.messages.size)),
                        tools = tools.map { it.spec },
                        reasoning = s.settings.reasoning,
                        onDelta = { piece ->
                            streamed.append(piece)
                            val now = System.currentTimeMillis()
                            if (now - lastPreview >= PREVIEW_INTERVAL_MS) {
                                lastPreview = now
                                val text = streamed.toString()
                                store.preview { st -> editMessage(st, chatId, streamId) { it.copy(text = text) } }
                            }
                        },
                    )
                } catch (e: Exception) {
                    replaceMessage(chatId, streamId, null)
                    throw e
                }
                val final = if (reply.text.isNotBlank() || reply.toolCalls.isNotEmpty()) {
                    ChatMessage(
                        id = streamId,
                        role = Role.ASSISTANT,
                        text = reply.text,
                        toolCalls = reply.toolCalls,
                        thinking = reply.thinking,
                        thinkingSignature = reply.thinkingSignature,
                    )
                } else {
                    null
                }
                replaceMessage(chatId, streamId, final)
                if (reply.toolCalls.isEmpty()) {
                    answer = reply.text
                    break
                }
                for (call in reply.toolCalls) {
                    append(chatId, runTool(call, s.settings.autonomy, project, s.settings.generalFolderUri, chat.contextBaseIds))
                }
            }
        } catch (e: Exception) {
            answer = null
            append(chatId, ChatMessage(role = Role.ASSISTANT, text = e.message ?: "Неизвестная ошибка", isError = true))
        } finally {
            busy.value = false
        }
        return answer
    }

    private suspend fun runTool(
        call: ToolCall,
        autonomy: AutonomyMode,
        project: Project?,
        generalFolder: String?,
        chatBaseIds: List<String>,
    ): ChatMessage {
        fun result(text: String, error: Boolean = false) = ChatMessage(
            role = Role.TOOL,
            text = text,
            toolCallId = call.id,
            toolName = call.name,
            isError = error,
        )

        val tool = tools.firstOrNull { it.spec.name == call.name }
            ?: return result("Неизвестный инструмент: ${call.name}", error = true)

        if (needsApproval(autonomy, tool.risk)) {
            val req = ApprovalRequest(newId(), call.name, call.arguments, tool.risk, CompletableDeferred())
            pending.value = req
            val approved = try {
                req.reply.await()
            } finally {
                pending.value = null
            }
            if (!approved) return result("Пользователь отклонил это действие.", error = true)
        }

        val ctx = ToolContext(store, http, fsFor(project, generalFolder), project, openUrl, browser, chatBaseIds)
        return try {
            result(tool.exec(parseJsonObject(call.arguments), ctx))
        } catch (e: Exception) {
            result("Ошибка: ${e.message}", error = true)
        }
    }

    /** Папка проекта на устройстве; для чатов без проекта — общая папка из настроек; иначе внутренняя папка агента. */
    private fun fsFor(project: Project?, generalFolder: String?): WorkspaceFs {
        val uri = project?.folderUri ?: generalFolder
        return if (uri != null) TreeWorkspace(appContext, Uri.parse(uri)) else FileWorkspace(workspace(project))
    }

    private fun workspace(project: Project?): File =
        File(workspaceRoot, project?.id ?: "general").apply { mkdirs() }

    private fun append(chatId: String, m: ChatMessage) = store.update { s ->
        s.copy(chats = s.chats.map { c ->
            if (c.id == chatId) c.copy(messages = c.messages + m, updatedAt = System.currentTimeMillis()) else c
        })
    }

    /** Заменяет сообщение с id [id] (null — удаляет его). */
    private fun replaceMessage(chatId: String, id: String, m: ChatMessage?) = store.update { s ->
        editMessage(s, chatId, id) { m ?: it }.let { st ->
            if (m != null) st else st.copy(chats = st.chats.map { c ->
                if (c.id == chatId) c.copy(messages = c.messages.filter { it.id != id }) else c
            })
        }
    }

    private fun editMessage(s: AppState, chatId: String, id: String, transform: (ChatMessage) -> ChatMessage): AppState =
        s.copy(chats = s.chats.map { c ->
            if (c.id != chatId) c else c.copy(messages = c.messages.map { if (it.id == id) transform(it) else it })
        })

    private fun systemPrompt(s: AppState, project: Project?, chat: Chat): String = buildString {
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

    companion object {
        const val MAX_STEPS = 25
        /** Не чаще, чем раз в эти миллисекунды, обновлять текст потокового ответа на экране. */
        const val PREVIEW_INTERVAL_MS = 60L
    }
}
