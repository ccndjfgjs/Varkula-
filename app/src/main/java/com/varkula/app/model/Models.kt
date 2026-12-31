package com.varkula.app.model

import androidx.annotation.StringRes
import com.varkula.app.R
import com.varkula.app.i18n.UiLanguage
import com.varkula.app.net.TermuxMcpConfig
import kotlinx.serialization.Serializable
import java.util.UUID

fun newId(): String = UUID.randomUUID().toString()

/** Протокол API: большинство провайдеров говорят на OpenAI-совместимом API, Claude — на своём. */
@Serializable
enum class Protocol(val label: String, @StringRes val labelRes: Int) {
    OPENAI_COMPATIBLE("OpenAI-совместимый", R.string.protocol_openai),
    ANTHROPIC("Anthropic", R.string.protocol_anthropic),
}

/** Уровень рассуждения модели (reasoning effort / extended thinking budget). */
@Serializable
enum class ReasoningLevel(val label: String, @StringRes val labelRes: Int) {
    OFF("Выкл", R.string.reasoning_off),
    LOW("Низкий", R.string.reasoning_low),
    MEDIUM("Средний", R.string.reasoning_medium),
    HIGH("Высокий", R.string.reasoning_high),
}

/** Режим автономии агента. Поля label/description (русские) уходят в промпт агента; для интерфейса — labelRes/descriptionRes. */
@Serializable
enum class AutonomyMode(
    val label: String,
    val description: String,
    @StringRes val labelRes: Int,
    @StringRes val descriptionRes: Int,
) {
    ASK_ALL("Спрашивать всегда", "агент спрашивает перед любым действием, которое меняет данные",
        R.string.autonomy_ask_all, R.string.autonomy_ask_all_desc),
    ASK_RISKY("Спрашивать для опасных", "агент спрашивает только перед удалением и внешними действиями",
        R.string.autonomy_ask_risky, R.string.autonomy_ask_risky_desc),
    AUTO("Авто", "агент выполняет все действия без подтверждения",
        R.string.autonomy_auto, R.string.autonomy_auto_desc),
}

@Serializable
data class ProviderConfig(
    val id: String = newId(),
    val name: String,
    val protocol: Protocol,
    val baseUrl: String,
    val apiKey: String = "",
    val model: String,
    /**
     * Лимиты контекста, которые провайдер сообщил вместе со списком моделей
     * (id модели → токены). Запоминаются при загрузке /models в настройках и в чате.
     */
    val modelLimits: Map<String, Int> = emptyMap(),
)

/** Предустановленные провайдеры. Названия моделей можно поменять в настройках. */
fun providerPresets(): List<ProviderConfig> = listOf(
    ProviderConfig(name = "OpenAI", protocol = Protocol.OPENAI_COMPATIBLE,
        baseUrl = "https://api.openai.com/v1", model = "gpt-4o"),
    ProviderConfig(name = "Anthropic (Claude)", protocol = Protocol.ANTHROPIC,
        baseUrl = "https://api.anthropic.com/v1", model = "claude-sonnet-5-5"),
    ProviderConfig(name = "Google Gemini", protocol = Protocol.OPENAI_COMPATIBLE,
        baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai", model = "gemini-3.8-flash"),
    ProviderConfig(name = "OpenRouter", protocol = Protocol.OPENAI_COMPATIBLE,
        baseUrl = "https://openrouter.ai/api/v1", model = "openai/gpt-4o-mini"),
    ProviderConfig(name = "DeepSeek", protocol = Protocol.OPENAI_COMPATIBLE,
        baseUrl = "https://api.deepseek.com", model = "deepseek-flash"),
    ProviderConfig(name = "Groq", protocol = Protocol.OPENAI_COMPATIBLE,
        baseUrl = "https://api.groq.com/openai/v1", model = "llama-3.3-70b-versatile"),
    ProviderConfig(name = "Mistral AI", protocol = Protocol.OPENAI_COMPATIBLE,
        baseUrl = "https://api.mistral.ai/v1", model = "mistral-large-latest"),
    ProviderConfig(name = "xAI (Grok)", protocol = Protocol.OPENAI_COMPATIBLE,
        baseUrl = "https://api.x.ai/v1", model = "grok-4.7"),
    ProviderConfig(name = "Together AI", protocol = Protocol.OPENAI_COMPATIBLE,
        baseUrl = "https://api.together.ai/v1", model = "MiniMaxAI/MiniMax-M3"),
    ProviderConfig(name = "Fireworks AI", protocol = Protocol.OPENAI_COMPATIBLE,
        baseUrl = "https://api.fireworks.ai/inference/v1", model = "accounts/fireworks/models/glm-5p3-flash"),
    ProviderConfig(name = "Cerebras", protocol = Protocol.OPENAI_COMPATIBLE,
        baseUrl = "https://api.cerebras.ai/v1", model = "qwen-3.8-27b"),
    ProviderConfig(name = "OpenCode (подписка Zen/Go)", protocol = Protocol.OPENAI_COMPATIBLE,
        baseUrl = "https://opencode.ai/inference/openai/v1", model = "glm-5.3-flash"),
    ProviderConfig(name = "Token Harbor", protocol = Protocol.OPENAI_COMPATIBLE,
        baseUrl = "https://tokenharbor.ai/v1", model = "deepseek-v4.1-flash:free"),
    ProviderConfig(name = "Inception Labs (Mercury)", protocol = Protocol.OPENAI_COMPATIBLE,
        baseUrl = "https://api.inceptionlabs.ai/v1", model = "mercury-coder-small"),
    ProviderConfig(name = "Dahl (inference.dahl.global)", protocol = Protocol.OPENAI_COMPATIBLE,
        baseUrl = "https://inference.dahl.global/v1", model = "deepseek-ai/DeepSeek-V4-Flash-0731"),
)

/**
 * Пользовательский пресет провайдера (его добавляет человек или агент).
 * Хранится в настройках; при выборе в окне «Добавить провайдера» превращается в провайдера
 * с новым id — ключ API человек вводит сам.
 */
@Serializable
data class UserPreset(
    val id: String = newId(),
    val name: String,
    val protocol: Protocol = Protocol.OPENAI_COMPATIBLE,
    val baseUrl: String,
    val model: String,
)

/** Ошибки проверки пользовательского пресета. */
enum class PresetError { EMPTY_NAME, BAD_URL, EMPTY_MODEL, DUPLICATE_NAME }

/** Имена встроенных пресетов — чтобы пользовательский не повторял их название. */
fun providerPresetNames(): Set<String> = providerPresets().map { it.name }.toSet()

/**
 * Проверяет новый пресет. Возвращает ошибку или null, если всё верно.
 * Дубликат — совпадение названия с встроенным или уже добавленным (без учёта регистра).
 */
fun validateUserPreset(
    name: String,
    baseUrl: String,
    model: String,
    builtinNames: Set<String>,
    userPresets: List<UserPreset>,
): PresetError? {
    val n = name.trim()
    if (n.isEmpty()) return PresetError.EMPTY_NAME
    val u = baseUrl.trim()
    if (!u.startsWith("https://") && !u.startsWith("http://")) return PresetError.BAD_URL
    if (model.trim().isEmpty()) return PresetError.EMPTY_MODEL
    if (builtinNames.any { it.equals(n, ignoreCase = true) }) return PresetError.DUPLICATE_NAME
    if (userPresets.any { it.name.trim().equals(n, ignoreCase = true) }) return PresetError.DUPLICATE_NAME
    return null
}

/** Собирает пользовательский пресет из уже проверенных значений (значения обрезаются). */
fun buildUserPreset(name: String, baseUrl: String, model: String, protocol: Protocol): UserPreset =
    UserPreset(name = name.trim(), protocol = protocol, baseUrl = baseUrl.trim(), model = model.trim())

/** Удаляет пользовательский пресет по id или по названию (без учёта регистра). */
fun removeUserPreset(presets: List<UserPreset>, idOrName: String): List<UserPreset> {
    val key = idOrName.trim()
    return presets.filterNot { it.id == key || it.name.equals(key, ignoreCase = true) }
}

/** Превращает пользовательский пресет в заготовку провайдера (новый id, пустой ключ). */
fun UserPreset.toProviderDraft(): ProviderConfig =
    ProviderConfig(name = name, protocol = protocol, baseUrl = baseUrl, model = model)


/** Факт в базе памяти. fromAgent = true, если факт записал агент, а не пользователь. */
@Serializable
data class MemoryFact(
    val id: String = newId(),
    val text: String,
    val fromAgent: Boolean,
    val createdAt: Long = System.currentTimeMillis(),
)

/** Тип базы памяти: обычная (факты в JSON-записи) или SQLite с полнотекстовым FTS4-индексом. */
@Serializable
enum class MemoryType(
    val label: String,
    val description: String,
    @StringRes val labelRes: Int,
    @StringRes val descriptionRes: Int,
) {
    PLAIN("Обычная", "Факты хранятся в записи базы (JSON). Поиск по словам перебором — для небольших баз.",
        R.string.memory_plain, R.string.memory_plain_desc),
    SQLITE("SQLite с индексом", "Факты лежат в отдельной таблице SQLite с полнотекстовым FTS4-индексом. Быстрый поиск для больших баз.",
        R.string.memory_sqlite, R.string.memory_sqlite_desc),
}

@Serializable
data class MemoryBase(
    val id: String = newId(),
    val name: String,
    val facts: List<MemoryFact> = emptyList(),
    /** null — личная база; иначе база проекта. */
    val projectId: String? = null,
    /** Старые базы без поля читаются как обычные. */
    val type: MemoryType = MemoryType.PLAIN,
)

/** Навык — сохранённая процедура, которую агент учитывает в ответах. Принадлежит одной базе памяти. */
@Serializable
data class Skill(
    val id: String = newId(),
    val name: String,
    val description: String,
    val instructions: String,
    val createdByAgent: Boolean = false,
    val enabled: Boolean = true,
    /** База памяти, которой принадлежит навык; null бывает только до миграции старых данных. */
    val baseId: String? = null,
)

@Serializable
data class Project(
    val id: String = newId(),
    val name: String,
    val instructions: String = "",
    val memoryBaseIds: List<String> = emptyList(),
    /** Устарело: навыки принадлежат базам памяти (`Skill.baseId`); поле оставлено для чтения старых данных. */
    val skillIds: List<String> = emptyList(),
    /** URI папки на устройстве (Storage Access Framework); null — внутренняя папка приложения. */
    val folderUri: String? = null,
)

/** Вложение, скопированное в приватную папку приложения. */
@Serializable
data class Attachment(val path: String, val mime: String)

@Serializable
enum class Role { USER, ASSISTANT, TOOL }

/** Состояние ответа ассистента: обычный, прервался (ошибка/обрыв) или остановлен пользователем. */
@Serializable
enum class AnswerStatus { COMPLETE, INTERRUPTED, STOPPED, ERROR }

@Serializable
data class ToolCall(val id: String, val name: String, val arguments: String)

@Serializable
data class ChatMessage(
    val id: String = newId(),
    val role: Role,
    val text: String = "",
    val attachments: List<Attachment> = emptyList(),
    val toolCalls: List<ToolCall> = emptyList(),
    val toolCallId: String? = null,
    val toolName: String? = null,
    val thinking: String? = null,
    val thinkingSignature: String? = null,
    val isError: Boolean = false,
    /** У ответа ассистента: COMPLETE — обычный, INTERRUPTED — обрыв, STOPPED — остановлен пользователем. */
    val status: AnswerStatus = AnswerStatus.COMPLETE,
    /** Причина обрыва (status = INTERRUPTED): показывается под частичным текстом. */
    val errorText: String? = null,
    /** Навыки, которые пользователь вызвал через «@» в этом сообщении. */
    val skillIds: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
)

@Serializable
data class Chat(
    val id: String = newId(),
    val title: String = "",
    val projectId: String? = null,
    val messages: List<ChatMessage> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis(),
    /** Сообщения с этого индекса передаются модели; меньшие остаются в истории (команда «Очистить контекст»). */
    val contextFromIndex: Int = 0,
    /** Устарело: несколько баз на чат больше не используется. Оставлено для чтения и миграции старых данных. */
    val contextBaseIds: List<String> = emptyList(),
    /** Одна активная база памяти чата; null — без базы. */
    val activeBaseId: String? = null,
    /** История размера контекста (оценка в токенах) по каждому запросу к модели — для графика «Добавлено со временем». */
    val contextHistory: List<Int> = emptyList(),
)

/** Движок озвучки ответов: системный TextToSpeech (на Android обычно Google) или облачный Google Cloud TTS. */
@Serializable
enum class TtsEngine(
    val label: String,
    val description: String,
    @StringRes val labelRes: Int,
    @StringRes val descriptionRes: Int,
) {
    DEVICE("На телефоне", "системный TextToSpeech, работает офлайн, если голос скачан",
        R.string.tts_device, R.string.tts_device_desc),
    GOOGLE_CLOUD("Google Cloud TTS", "облачный синтез по вашему API-ключу, качество выше, требует интернет",
        R.string.tts_google, R.string.tts_google_desc),
}

@Serializable
data class Settings(
    val activeProviderId: String? = null,
    val reasoning: ReasoningLevel = ReasoningLevel.MEDIUM,
    val autonomy: AutonomyMode = AutonomyMode.ASK_RISKY,
    val voiceReplies: Boolean = false,
    val ttsEngine: TtsEngine = TtsEngine.DEVICE,
    val googleTtsKey: String = "",
    /** Папка на устройстве для чатов без проекта (Storage Access Framework); null — внутренняя папка. */
    val generalFolderUri: String? = null,
    /** Язык интерфейса; SYSTEM — системный (ru/en/de, прочие → русский). */
    val uiLanguage: UiLanguage = UiLanguage.SYSTEM,
    /** Пользовательские пресеты провайдеров (добавленные человеком или агентом). */
    val userPresets: List<UserPreset> = emptyList(),
    /** Поиск в интернете (web_search) выполняется через встроенный браузер, а не прямым HTTP-запросом. */
    val searchViaBrowser: Boolean = false,
    /** Лимит контекстного окна модели в токенах; 0 — определять автоматически по названию модели. */
    val contextLimitOverride: Int = 0,
    /** Кастомный мост к MCP-серверу Termux на loopback (без root). */
    val termuxMcp: TermuxMcpConfig = TermuxMcpConfig(),
    /** Последняя выбранная пользователем база памяти — по умолчанию для новых чатов без проекта. */
    val lastActiveBaseId: String? = null,
    /** Выбранная тема оформления. По умолчанию — чёрно-красная из макета. */
    val theme: ThemeChoice = ThemeChoice.BLACK_RED,
    /** Автоматически переключать: системная светлая → «Светлая», тёмная → выбранная тёмная. */
    val followSystemTheme: Boolean = true,
    /** Свои темы, собранные человеком или агентом (применены только после согласия). */
    val customThemes: List<CustomTheme> = emptyList(),
    /** Выбранная своя тема; null — выбрана встроенная [theme]. */
    val activeCustomThemeId: String? = null,
    /** Предложения тем от агента (карточки в чате с решением пользователя). */
    val themeProposals: List<ThemeProposal> = emptyList(),
    /** Подключения коннекторов (токены и адреса) — хранятся только в приватной базе приложения. */
    val connectorLinks: List<ConnectorLink> = emptyList(),
    /** Пользовательские коннекторы, добавленные кнопкой «+». */
    val customConnectors: List<CustomConnector> = emptyList(),
)

/** Всё состояние приложения; хранится в одном JSON-файле в приватной папке приложения. */
@Serializable
data class AppState(
    val providers: List<ProviderConfig> = emptyList(),
    val projects: List<Project> = emptyList(),
    val chats: List<Chat> = emptyList(),
    val memoryBases: List<MemoryBase> = emptyList(),
    val skills: List<Skill> = emptyList(),
    val settings: Settings = Settings(),
)
