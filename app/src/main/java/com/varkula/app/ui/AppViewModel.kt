package com.varkula.app.ui

import com.varkula.app.screen.ScreenShare
import android.app.Application
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.varkula.app.agent.ApprovalRequest
import com.varkula.app.browser.BrowserController
import com.varkula.app.agent.AgentRunner
import com.varkula.app.agent.ContextSnapshot
import com.varkula.app.agent.buildContextSnapshot
import com.varkula.app.agent.buildTools
import com.varkula.app.agent.canRetry
import com.varkula.app.agent.dropLastInterrupted
import com.varkula.app.data.Store
import com.varkula.app.data.VarkulaDatabase
import com.varkula.app.data.defaultBaseIdForNewChat
import com.varkula.app.data.deleteMemoryBaseAndRefs
import com.varkula.app.data.selectActiveBase
import com.varkula.app.i18n.AppLocale
import com.varkula.app.model.AppState
import com.varkula.app.R
import com.varkula.app.model.Attachment
import com.varkula.app.model.Chat
import com.varkula.app.model.ConnectorLink
import com.varkula.app.model.CustomConnector
import com.varkula.app.model.CustomTheme
import com.varkula.app.model.ThemeChoice
import com.varkula.app.model.applyThemeProposal
import com.varkula.app.model.declineThemeProposal
import com.varkula.app.model.deleteCustomTheme
import com.varkula.app.model.removeThemeProposalsForChat
import com.varkula.app.model.saveCustomTheme
import com.varkula.app.model.selectBuiltInTheme
import com.varkula.app.model.selectCustomTheme
import com.varkula.app.model.toggleFollowSystemTheme
import com.varkula.app.model.withConnectorLink
import com.varkula.app.model.withoutConnectorLink
import com.varkula.app.model.MemoryBase
import com.varkula.app.model.MemoryFact
import com.varkula.app.model.MemoryType
import com.varkula.app.model.Project
import com.varkula.app.model.ProviderConfig
import com.varkula.app.model.Role
import com.varkula.app.model.Settings
import com.varkula.app.model.Skill
import com.varkula.app.model.newId
import com.varkula.app.BuildConfig
import com.varkula.app.net.LlmClient
import com.varkula.app.net.ReleaseInfo
import com.varkula.app.net.downloadApk
import com.varkula.app.net.signaturesMatchInstalled
import com.varkula.app.net.fetchLatestRelease
import com.varkula.app.net.installIntent
import com.varkula.app.net.isNewerVersion
import com.varkula.app.net.unknownSourcesIntent
import com.varkula.app.util.encodeImage
import com.varkula.app.voice.VoiceController
import com.varkula.app.voice.VoicePhase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File

private val TEXT_MIMES = setOf("application/json", "application/xml", "application/javascript", "application/x-yaml")

/** Связывает UI, хранилище, агента и голос. */
class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val store = Store(VarkulaDatabase.create(app), File(app.filesDir, "state.json"))
    val state: StateFlow<AppState> = store.state
    val workspaceRoot = File(app.filesDir, "workspaces")

    /** Локализованный контекст для строк уведомлений и статусов (вне Activity). */
    private val l10n by lazy { AppLocale.localizedContext(getApplication<Application>()) }
    private fun str(resId: Int): String = l10n.getString(resId)
    private fun str(resId: Int, vararg args: Any): String = l10n.getString(resId, *args)

    /** Браузер Firefox: общий для агента и пользователя, с перехватом управления. */
    val browser = BrowserController(app)

    /** Инструменты агента одни на всё приложение: их схемы нужны и для расчёта занятого контекста. */
    private val tools = buildTools()

    private val runner = AgentRunner(
        store = store,
        llm = LlmClient({ att -> encodeImage(File(att.path), errorMessage = str(R.string.image_read_failed)) }, app),
        tools = tools,
        http = OkHttpClient(),
        workspaceRoot = workspaceRoot,
        openUrl = { url ->
            app.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        },
        browser = browser,
        appContext = app,
    )

    /** Снимок занятого контекста для кольца в шапке чата и панели «Занято контекста». */
    fun contextSnapshot(chatId: String?): ContextSnapshot =
        buildContextSnapshot(state.value, state.value.chats.firstOrNull { it.id == chatId }, tools.map { it.spec })

    /** true с момента отправки (включая подготовку вложений) и до конца хода агента. */
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy
    /** Текущий ход агента: его отменяет кнопка «Остановить». */
    private var sendJob: Job? = null
    val pending: StateFlow<ApprovalRequest?> = runner.pending
    val currentChatId = MutableStateFlow<String?>(null)
    val voiceMode = MutableStateFlow(false)
    val voicePhase = MutableStateFlow(VoicePhase.IDLE)
    val voiceHeard = MutableStateFlow("")
    /** Текст ответа, который озвучивается сейчас (нужен кнопке у сообщения, чтобы показать «стоп»). */
    val speakingText = MutableStateFlow<String?>(null)
    val notice = MutableStateFlow<String?>(null)

    /** Черновики сообщений по чатам: переживают уход в браузер и возврат в чат. */
    private val _drafts = MutableStateFlow<Map<String, String>>(emptyMap())
    val drafts: StateFlow<Map<String, String>> = _drafts

    fun setDraft(chatId: String, text: String) {
        _drafts.update { if (text.isEmpty()) it - chatId else it + (chatId to text) }
    }

    /** Найденная новая версия приложения; диалог показывается, пока пользователь не решил. */
    val availableUpdate = MutableStateFlow<ReleaseInfo?>(null)
    /** Статус ручной проверки и загрузки обновления для экрана настроек. */
    val updateStatus = MutableStateFlow<String?>(null)
    /** Прогресс скачивания обновления в процентах; null, когда не скачиваем. */
    val updateProgress = MutableStateFlow<Int?>(null)
    /** true, пока идёт скачивание или установка: кнопка «Обновить» не нажимается повторно. */
    val updateBusy = MutableStateFlow(false)
    /** Уже скачанный APK, чтобы после выдачи разрешения не качать 700 МБ заново. */
    private var downloaded: Pair<String, File>? = null

    init {
        checkForUpdates(manual = false)
    }

    fun checkForUpdates(manual: Boolean) {
        viewModelScope.launch {
            if (manual) updateStatus.value = str(R.string.update_checking)
            try {
                val release = fetchLatestRelease(getApplication())
                val current = BuildConfig.VERSION_NAME
                if (release != null && isNewerVersion(release.version, current)) {
                    availableUpdate.value = release
                    updateStatus.value = null
                } else if (manual) {
                    updateStatus.value = if (release == null) {
                        str(R.string.update_no_releases)
                    } else {
                        str(R.string.update_latest, current)
                    }
                }
            } catch (e: Exception) {
                if (manual) updateStatus.value = e.message ?: str(R.string.update_check_failed)
            }
        }
    }

    fun dismissUpdate() {
        availableUpdate.value = null
    }

    /**
     * Скачивает APK и открывает системный установщик. Ход и ошибки видны в диалоге обновления.
     * Без разрешения «Установка неизвестных приложений» сначала открывает настройки.
     */
    fun installUpdate(release: ReleaseInfo) {
        if (updateBusy.value) return
        val app = getApplication<Application>()
        viewModelScope.launch {
            updateBusy.value = true
            try {
                val cached = downloaded?.takeIf { it.first == release.version && it.second.exists() }?.second
                val apk = cached ?: run {
                    updateStatus.value = str(R.string.update_downloading, release.version)
                    updateProgress.value = 0
                    downloadApk(app, release) { updateProgress.value = it }.also {
                        downloaded = release.version to it
                    }
                }
                updateProgress.value = null
                if (!app.packageManager.canRequestPackageInstalls()) {
                    updateStatus.value = str(R.string.update_allow_install)
                    app.startActivity(unknownSourcesIntent(app))
                    return@launch
                }
                val sameKey = withContext(Dispatchers.IO) { signaturesMatchInstalled(app, apk) }
                if (!sameKey) {
                    updateStatus.value = str(R.string.update_signature_mismatch)
                    return@launch
                }
                updateStatus.value = null
                availableUpdate.value = null
                app.startActivity(installIntent(app, apk))
            } catch (e: Exception) {
                updateStatus.value = e.message ?: str(R.string.update_download_failed)
            } finally {
                updateProgress.value = null
                updateBusy.value = false
            }
        }
    }

    private val voice: VoiceController = VoiceController(
        context = app,
        onText = { text ->
            voiceHeard.value = text
            voicePhase.value = VoicePhase.THINKING
            sendMessage(text, emptyList())
        },
        onFail = { msg ->
            // Ошибка распознавания: не связана с тишиной — показываем и завершаем голосовой режим.
            notice.value = msg
            endVoiceMode()
        },
        onNoSpeech = { msg ->
            // Тишина или неразборчиво: в голосовом режиме просто слушаем снова.
            if (voiceMode.value) {
                voice.listen()
            } else {
                notice.value = msg
                endVoiceMode()
            }
        },
        onNotice = { msg -> notice.value = msg },
        onSpeakDone = {
            speakingText.value = null
            // После озвучивания ответа в голосовом режиме снова слушаем пользователя.
            if (voiceMode.value) {
                voicePhase.value = VoicePhase.LISTENING
                voice.listen()
            }
        },
    )

    // ----- Чаты -----

    fun newChat(projectId: String? = null): String {
        var id = ""
        store.update { s ->
            // В проекте — первая существующая база проекта; без проекта — последняя выбранная база.
            val chat = Chat(projectId = projectId, activeBaseId = defaultBaseIdForNewChat(s, projectId))
            id = chat.id
            s.copy(chats = listOf(chat) + s.chats)
        }
        currentChatId.value = id
        return id
    }

    fun openChat(id: String) {
        currentChatId.value = id
    }

    /** Команда «Очистить контекст»: история остаётся, но модель видит только сообщения после этой точки. */
    fun clearContext() {
        val id = currentChatId.value ?: return
        store.update { s ->
            s.copy(chats = s.chats.map { c -> if (c.id == id) c.copy(contextFromIndex = c.messages.size) else c })
        }
    }

    /** Ставит одну активную базу памяти текущему чату; baseId == null — «Без базы». */
    fun pickActiveBase(baseId: String?) {
        val id = currentChatId.value ?: return
        store.update { selectActiveBase(it, id, baseId) }
    }

    /** Команда «Новый чат» внутри того же проекта, что и текущий чат. */
    fun newChatInCurrentProject() {
        val projectId = state.value.chats.firstOrNull { it.id == currentChatId.value }?.projectId
        newChat(projectId)
    }

    /** Озвучивает один ответ ассистента выбранным движком (кнопка у сообщения). */
    fun speakMessage(text: String) {
        // Повторное нажатие на тот же ответ останавливает озвучку.
        if (speakingText.value == text) {
            stopSpeaking()
            return
        }
        val s = state.value.settings
        speakingText.value = text
        voice.speak(text, s.ttsEngine, s.googleTtsKey)
    }

    fun stopSpeaking() {
        speakingText.value = null
        voice.stopSpeaking()
    }

    fun deleteChat(id: String) {
        store.update { s ->
            s.copy(
                chats = s.chats.filterNot { it.id == id },
                settings = removeThemeProposalsForChat(s.settings, id),
            )
        }
        if (currentChatId.value == id) currentChatId.value = null
    }

    fun sendMessage(text: String, uris: List<Uri>) {
        if (text.isBlank() && uris.isEmpty()) return
        if (_busy.value) {
            notice.value = str(R.string.wait_agent)
            if (voiceMode.value) voice.listen()
            return
        }
        val chatId = currentChatId.value ?: newChat()
        startTurn {
            val (imported, extraText) = withContext(Dispatchers.IO) { importAttachments(uris) }
            // Демонстрация экрана: к сообщению прикладывается последний кадр экрана.
            val shot = if (ScreenShare.active.value) {
                withContext(Dispatchers.IO) { ScreenShare.captureTo(File(getApplication<Application>().filesDir, "attachments/${newId()}.jpg")) }
            } else {
                null
            }
            if (ScreenShare.active.value && shot == null) notice.value = str(R.string.shot_not_ready)
            val attachments = if (shot != null) imported + Attachment(shot.path, "image/jpeg") else imported
            val full = listOf(text.trim(), extraText).filter { it.isNotBlank() }.joinToString("\n\n")
            // «@имя» вызывает навык активной базы чата на это сообщение; имена сравниваются без учёта регистра.
            val activeBaseId = state.value.chats.firstOrNull { it.id == chatId }?.activeBaseId
            val invoked = state.value.skills
                .filter { it.enabled && activeBaseId != null && it.baseId == activeBaseId && text.contains("@${it.name}", ignoreCase = true) }
                .map { it.id }
            runner.send(chatId, full, attachments, invoked)
        }
    }

    /** Останавливает идущий ответ: запрос к API отменяется, частичный текст остаётся на экране. */
    fun stopAnswer() {
        sendJob?.cancel()
    }

    /**
     * Повторяет прерванный или остановленный ответ на том же месте.
     * Сообщение пользователя не дублируется, уже выполненные действия не запускаются заново.
     */
    fun retryAnswer() {
        if (_busy.value) {
            notice.value = str(R.string.wait_agent)
            return
        }
        val chatId = currentChatId.value ?: return
        val chat = state.value.chats.firstOrNull { it.id == chatId } ?: return
        if (!canRetry(chat.messages)) return
        // Прерванный пузырь убираем; вопрос пользователя и результаты действий остаются в истории.
        store.update { s ->
            s.copy(chats = s.chats.map { c -> if (c.id == chatId) c.copy(messages = dropLastInterrupted(c.messages)) else c })
        }
        startTurn { runner.runTurn(chatId) }
    }

    /** Запускает один ход агента: держит [busy] с первой секунды и возвращает голосовой режим после хода. */
    private fun startTurn(block: suspend () -> String?) {
        _busy.value = true
        sendJob = viewModelScope.launch {
            try {
                val answer = block()
                afterTurn(answer)
            } finally {
                _busy.value = false
                // Ход остановили до озвучки/прослушивания — голосовой режим снова слушает.
                if (voiceMode.value && voicePhase.value == VoicePhase.THINKING) {
                    voicePhase.value = VoicePhase.LISTENING
                    voice.listen()
                }
            }
        }
    }

    /** После хода в голосовом режиме: озвучить ответ или снова слушать. */
    private fun afterTurn(answer: String?) {
        if (!voiceMode.value) return
        val settings = state.value.settings
        // Озвучиваем только ответ на это сообщение; при ошибке не читаем старый ответ.
        val reply = answer.orEmpty()
        if (settings.voiceReplies && reply.isNotBlank()) {
            voicePhase.value = VoicePhase.SPEAKING
            speakingText.value = reply
            voice.speak(reply, settings.ttsEngine, settings.googleTtsKey)
        } else {
            voicePhase.value = VoicePhase.LISTENING
            voice.listen()
        }
    }


    /** Изображения копируются в приватную папку; текстовые файлы вставляются в сообщение. */
    private fun importAttachments(uris: List<Uri>): Pair<List<Attachment>, String> {
        val app = getApplication<Application>()
        val cr = app.contentResolver
        val atts = mutableListOf<Attachment>()
        val texts = mutableListOf<String>()
        for (uri in uris) {
            val mime = cr.getType(uri) ?: "application/octet-stream"
            val name = uri.lastPathSegment ?: "file"
            when {
                mime.startsWith("image/") -> {
                    val dest = File(app.filesDir, "attachments/${newId()}")
                    dest.parentFile?.mkdirs()
                    cr.openInputStream(uri)?.use { i -> dest.outputStream().use { o -> i.copyTo(o) } }
                    atts += Attachment(dest.path, mime)
                }
                mime.startsWith("text/") || mime in TEXT_MIMES -> {
                    val content = cr.openInputStream(uri)?.bufferedReader()?.use { it.readText().take(100_000) }.orEmpty()
                    texts += "[Файл: $name]\n$content"
                }
                mime.startsWith("video/") -> {
                    // Большинство API не принимает видеофайлы: отправляем равномерные кадры по всей длительности.
                    val frames = extractVideoFrames(uri)
                    if (frames.isEmpty()) {
                        texts += "[Видео $name: кадры извлечь не удалось]"
                    } else {
                        atts += frames.map { it.first }
                        val marks = frames.joinToString(", ") { formatTime(it.second) }
                        texts += "[Видео $name: переданы ${frames.size} кадров по всей длительности (на $marks). Звук не передаётся.]"
                    }
                }
                else -> texts += "[Файл $name ($mime) пока не поддерживается]"
            }
        }
        return atts to texts.joinToString("\n\n")
    }

    /** Кадры видео с равным шагом по времени; пары «вложение — время в миллисекундах». */
    private fun extractVideoFrames(uri: Uri, count: Int = VIDEO_FRAMES): List<Pair<Attachment, Long>> {
        val app = getApplication<Application>()
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(app, uri)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val times = if (duration <= 0L) listOf(0L) else (0 until count).map { i -> duration * i / count }
            times.mapNotNull { t ->
                val bitmap = retriever.getFrameAtTime(t * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: return@mapNotNull null
                val dest = File(app.filesDir, "attachments/${newId()}.jpg")
                dest.parentFile?.mkdirs()
                dest.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                Attachment(dest.path, "image/jpeg") to t
            }
        } catch (e: Exception) {
            emptyList()
        } finally {
            retriever.release()
        }
    }

    private fun formatTime(ms: Long): String = "%d:%02d".format(ms / 60_000, (ms / 1000) % 60)

    fun approve(yes: Boolean) = runner.resolve(yes)

    companion object {
        /** Сколько кадров берём из видео. */
        const val VIDEO_FRAMES = 8
    }

    fun clearNotice() {
        notice.value = null
    }

    // ----- Голос -----

    /** Разовое голосовое сообщение (кнопка микрофона). Нужно разрешение RECORD_AUDIO. */
    fun listenOnce() = voice.listen()

    fun setVoiceMode(on: Boolean) {
        if (on) {
            voiceMode.value = true
            voicePhase.value = VoicePhase.LISTENING
            voice.listen()
        } else {
            endVoiceMode()
        }
    }

    /** Выключает голосовой режим и останавливает запись и озвучку. */
    private fun endVoiceMode() {
        voiceMode.value = false
        voicePhase.value = VoicePhase.IDLE
        voice.stop()
    }

    /** Пауза: остановить речь, но оставить режим открытым. */
    fun toggleMicPause() {
        if (voiceMode.value) {
            voice.stopSpeaking()
            voice.listen()
            voicePhase.value = VoicePhase.LISTENING
        }
    }

    // ----- Настройки -----

    fun updateSettings(block: (Settings) -> Settings) {
        val current = state.value.settings
        val next = block(current)
        // Язык интерфейса синхронизируем в SharedPreferences: его читает attachBaseContext при старте.
        if (next.uiLanguage != current.uiLanguage) AppLocale.setChoice(getApplication(), next.uiLanguage)
        store.update { it.copy(settings = next) }
    }

    fun upsertProvider(p: ProviderConfig) = store.update { s ->
        s.copy(
            providers = s.providers.upsertBy(p) { it.id },
            settings = if (s.settings.activeProviderId == null) s.settings.copy(activeProviderId = p.id) else s.settings,
        )
    }

    fun deleteProvider(id: String) = store.update { s ->
        s.copy(
            providers = s.providers.filterNot { it.id == id },
            settings = if (s.settings.activeProviderId == id) s.settings.copy(activeProviderId = null) else s.settings,
        )
    }

    fun setActiveProvider(id: String) = store.update { it.copy(settings = it.settings.copy(activeProviderId = id)) }

    /** Переключение модели из чата: выбранный провайдер становится активным, у него меняется модель. */
    fun pickModel(providerId: String, model: String, modelLimits: Map<String, Int> = emptyMap()) = store.update { s ->
        s.copy(
            providers = s.providers.map {
                if (it.id == providerId) it.copy(model = model, modelLimits = it.modelLimits + modelLimits) else it
            },
            settings = s.settings.copy(activeProviderId = providerId),
        )
    }

    // ----- Коннекторы -----

    /** Сохраняет токен и адрес коннектора только в приватной базе приложения. */
    fun saveConnectorLink(link: ConnectorLink) = store.update { s ->
        s.copy(settings = s.settings.copy(connectorLinks = withConnectorLink(s.settings.connectorLinks, link)))
    }

    /** Отключает коннектор: удаляет токен и адрес с устройства. */
    fun disconnectConnector(id: String) = store.update { s ->
        s.copy(settings = s.settings.copy(connectorLinks = withoutConnectorLink(s.settings.connectorLinks, id)))
    }

    fun addCustomConnector(connector: CustomConnector) = store.update { s ->
        s.copy(settings = s.settings.copy(customConnectors = s.settings.customConnectors + connector))
    }

    // ----- Темы -----

    /** Выбор встроенной темы применяется сразу и выключает следование системе. */
    fun selectBuiltInTheme(choice: ThemeChoice) = updateSettings { selectBuiltInTheme(it, choice) }

    /** Выбор своей темы применяется сразу. */
    fun selectCustomTheme(id: String) = updateSettings { selectCustomTheme(it, id) }

    /** Сохраняет свою тему (новую или изменённую) и сразу включает её. */
    fun saveCustomTheme(theme: CustomTheme) = updateSettings { saveCustomTheme(it, theme) }

    fun deleteCustomTheme(id: String) = updateSettings { deleteCustomTheme(it, id) }

    fun toggleFollowSystemTheme(on: Boolean) = updateSettings { toggleFollowSystemTheme(it, on) }

    /** «Применить» в карточке агента: тема сохраняется в «Мои темы» и сразу включается. */
    fun applyThemeProposal(id: String) = updateSettings { applyThemeProposal(it, id) }

    /** «Отклонить» в карточке агента: ничего не сохраняется. */
    fun declineThemeProposal(id: String) = updateSettings { declineThemeProposal(it, id) }

    // ----- Память -----

    fun upsertMemoryBase(b: MemoryBase) = store.update { s ->
        s.copy(
            memoryBases = s.memoryBases.upsertBy(b) { it.id },
            // База, созданная для проекта, сразу подключается к нему и его чатам; личная — отключается от проектов.
            projects = s.projects.map { p ->
                val shouldHave = p.id == b.projectId
                val has = b.id in p.memoryBaseIds
                when {
                    shouldHave && !has -> p.copy(memoryBaseIds = p.memoryBaseIds + b.id)
                    !shouldHave && has -> p.copy(memoryBaseIds = p.memoryBaseIds - b.id)
                    else -> p
                }
            },
        )
    }

    /** Переводит базу памяти в другой тип. Store сам переносит факты в таблицы индекса или обратно в JSON. */
    fun convertMemoryBase(id: String, to: MemoryType) = store.update { s ->
        s.copy(memoryBases = s.memoryBases.map { if (it.id == id) it.copy(type = to) else it })
    }

    /** Пересобирает FTS-индекс по всем SQLITE-базам; возвращает число проиндексированных фактов. */
    fun rebuildMemoryIndex(): Int {
        store.update { it }
        return store.state.value.memoryBases
            .filter { it.type == MemoryType.SQLITE }
            .sumOf { it.facts.size }
    }

    fun deleteMemoryBase(id: String) = store.update { s -> deleteMemoryBaseAndRefs(s, id) }

    fun addFact(baseId: String, text: String) = store.update { s ->
        val fact = MemoryFact(text = text.trim(), fromAgent = false)
        s.copy(memoryBases = s.memoryBases.map { if (it.id == baseId) it.copy(facts = it.facts + fact) else it })
    }

    fun deleteFact(baseId: String, factId: String) = store.update { s ->
        s.copy(memoryBases = s.memoryBases.map {
            if (it.id == baseId) it.copy(facts = it.facts.filterNot { f -> f.id == factId }) else it
        })
    }

    // ----- Навыки и проекты -----

    fun upsertSkill(sk: Skill) = store.update { s -> s.copy(skills = s.skills.upsertBy(sk) { it.id }) }

    fun deleteSkill(id: String) = store.update { s ->
        s.copy(
            skills = s.skills.filterNot { it.id == id },
            projects = s.projects.map { p -> p.copy(skillIds = p.skillIds - id) },
        )
    }

    fun upsertProject(p: Project) = store.update { s -> s.copy(projects = s.projects.upsertBy(p) { it.id }) }

    fun deleteProject(id: String) = store.update { s ->
        s.copy(
            projects = s.projects.filterNot { it.id == id },
            chats = s.chats.map { c -> if (c.projectId == id) c.copy(projectId = null) else c },
        )
    }

    // ----- Файлы агента -----

    fun listWorkspaceFiles(): List<File> =
        workspaceRoot.walkTopDown().filter { it.isFile }.sortedBy { it.path }.toList()

    override fun onCleared() {
        voice.release()
        super.onCleared()
    }
}

private fun <T> List<T>.upsertBy(item: T, key: (T) -> String): List<T> =
    if (any { key(it) == key(item) }) map { if (key(it) == key(item)) item else it } else this + item
