package com.varkula.app.model

import androidx.annotation.StringRes
import com.varkula.app.R
import kotlinx.serialization.Serializable

/** Категория каталога коннекторов (заголовок группы на экране). */
@Serializable
enum class ConnectorCategory(@StringRes val labelRes: Int) {
    DEV(R.string.conn_group_dev),
    WORK(R.string.conn_group_work),
    CHAT(R.string.conn_group_chat),
    AI(R.string.conn_group_ai),
    MEDIA(R.string.conn_group_media),
}

/** Фильтры-чипы вверху экрана «Коннекторы». */
enum class ConnectorFilter(@StringRes val labelRes: Int) {
    ALL(R.string.conn_filter_all),
    POPULAR(R.string.conn_filter_popular),
    DEV(R.string.conn_filter_dev),
    WORK(R.string.conn_filter_work),
    AI(R.string.conn_filter_ai),
    CHAT(R.string.conn_filter_chat),
}

/** Как коннектор получает доступ: токен, настройка провайдера или папка на устройстве. */
enum class ConnectorAuth { TOKEN, PROVIDER, FOLDER }

/** Дополнительное поле рядом с токеном: адрес сервера или папка заметок. */
enum class ConnectorExtra { NONE, URL, FOLDER }

/** Чем проверяется подключение: живой запрос к сервису или честное «проверки нет». */
enum class ConnectorCheck {
    GITHUB, GITLAB, LINEAR, FIGMA, SENTRY, NOTION, SLACK, TELEGRAM,
    DISCORD, GOOGLE, SPOTIFY, HOME_ASSISTANT, NONE,
}

/** Возможности коннектора — чипы «Что умеет». */
enum class ConnectorAbility(@StringRes val labelRes: Int) {
    REPOS(R.string.conn_ab_repos),
    CODE(R.string.conn_ab_code),
    ISSUES(R.string.conn_ab_issues),
    PULL_REQUESTS(R.string.conn_ab_pr),
    RELEASES(R.string.conn_ab_releases),
    ACTIONS(R.string.conn_ab_actions),
    BOARDS(R.string.conn_ab_boards),
    DESIGN(R.string.conn_ab_design),
    ERRORS(R.string.conn_ab_errors),
    FILES(R.string.conn_ab_files),
    CALENDAR(R.string.conn_ab_calendar),
    MAIL(R.string.conn_ab_mail),
    NOTES(R.string.conn_ab_notes),
    MARKDOWN(R.string.conn_ab_markdown),
    CHANNELS(R.string.conn_ab_channels),
    MESSAGES(R.string.conn_ab_messages),
    BOTS(R.string.conn_ab_bots),
    MODELS(R.string.conn_ab_models),
    FAST(R.string.conn_ab_fast),
    ROUTER(R.string.conn_ab_router),
    SEARCH(R.string.conn_ab_search),
    SMART_HOME(R.string.conn_ab_smart_home),
    MUSIC(R.string.conn_ab_music),
}

/** Встроенный коннектор из каталога. */
data class ConnectorSpec(
    val id: String,
    val name: String,
    val initials: String,
    /** Оригинальный логотип сервиса (ресурс drawable); null — рисуются буквы-инициалы. */
    val logoRes: Int? = null,
    val category: ConnectorCategory,
    val popular: Boolean = false,
    val auth: ConnectorAuth = ConnectorAuth.TOKEN,
    @StringRes val descriptionRes: Int,
    val abilities: List<ConnectorAbility> = emptyList(),
    @StringRes val tokenHintRes: Int? = null,
    val check: ConnectorCheck = ConnectorCheck.NONE,
    val extra: ConnectorExtra = ConnectorExtra.NONE,
    /** Для extra = URL: обязателен ли адрес (у Home Assistant — да, у GitLab — нет). */
    val urlRequired: Boolean = false,
    val helpUrl: String? = null,
    /** Названия встроенных пресетов провайдеров для auth = PROVIDER (совпадение по началу имени). */
    val providerNames: List<String> = emptyList(),
)

/** Пользовательский коннектор, добавленный кнопкой «+». */
@Serializable
data class CustomConnector(
    val id: String = newId(),
    val name: String,
    val category: ConnectorCategory = ConnectorCategory.DEV,
    val description: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

/** Сохранённое подключение: токен и адрес лежат только в приватной базе приложения. */
@Serializable
data class ConnectorLink(
    val id: String,
    val token: String = "",
    val address: String = "",
    val enabled: Boolean = true,
    val lastCheckAt: Long = 0,
    val lastCheckOk: Boolean? = null,
)

enum class ConnectorStatus { ACTIVE, OFF, TUNE, ERROR }

/** Встроенный каталог: 21 популярный сервис из макета. Звёздочка — самые востребованные. */
fun connectorCatalog(): List<ConnectorSpec> = listOf(
    ConnectorSpec(
        id = "github", name = "GitHub", initials = "GH", logoRes = R.drawable.logo_github, category = ConnectorCategory.DEV, popular = true,
        descriptionRes = R.string.conn_github_desc,
        abilities = listOf(
            ConnectorAbility.REPOS, ConnectorAbility.CODE, ConnectorAbility.ISSUES,
            ConnectorAbility.PULL_REQUESTS, ConnectorAbility.RELEASES, ConnectorAbility.ACTIONS,
        ),
        tokenHintRes = R.string.conn_hint_github, check = ConnectorCheck.GITHUB,
        helpUrl = "https://github.com/settings/tokens",
    ),
    ConnectorSpec(
        id = "gitlab", name = "GitLab", initials = "GL", logoRes = R.drawable.logo_gitlab, category = ConnectorCategory.DEV,
        descriptionRes = R.string.conn_gitlab_desc,
        abilities = listOf(ConnectorAbility.REPOS, ConnectorAbility.CODE, ConnectorAbility.ISSUES, ConnectorAbility.PULL_REQUESTS),
        tokenHintRes = R.string.conn_hint_gitlab, check = ConnectorCheck.GITLAB, extra = ConnectorExtra.URL,
        helpUrl = "https://gitlab.com/-/user_settings/personal_access_tokens",
    ),
    ConnectorSpec(
        id = "linear", name = "Linear", initials = "LN", logoRes = R.drawable.logo_linear, category = ConnectorCategory.DEV,
        descriptionRes = R.string.conn_linear_desc,
        abilities = listOf(ConnectorAbility.BOARDS, ConnectorAbility.ISSUES),
        tokenHintRes = R.string.conn_hint_linear, check = ConnectorCheck.LINEAR,
        helpUrl = "https://linear.app/settings/api",
    ),
    ConnectorSpec(
        id = "jira", name = "Jira", initials = "JR", logoRes = R.drawable.logo_jira, category = ConnectorCategory.DEV,
        descriptionRes = R.string.conn_jira_desc,
        abilities = listOf(ConnectorAbility.BOARDS, ConnectorAbility.ISSUES),
        tokenHintRes = R.string.conn_hint_jira, check = ConnectorCheck.NONE,
        helpUrl = "https://id.atlassian.com/manage-profile/security/api-tokens",
    ),
    ConnectorSpec(
        id = "figma", name = "Figma", initials = "FG", logoRes = R.drawable.logo_figma, category = ConnectorCategory.DEV,
        descriptionRes = R.string.conn_figma_desc,
        abilities = listOf(ConnectorAbility.DESIGN, ConnectorAbility.FILES),
        tokenHintRes = R.string.conn_hint_figma, check = ConnectorCheck.FIGMA,
        helpUrl = "https://www.figma.com/settings",
    ),
    ConnectorSpec(
        id = "sentry", name = "Sentry", initials = "SN", logoRes = R.drawable.logo_sentry, category = ConnectorCategory.DEV,
        descriptionRes = R.string.conn_sentry_desc,
        abilities = listOf(ConnectorAbility.ERRORS),
        tokenHintRes = R.string.conn_hint_sentry, check = ConnectorCheck.SENTRY,
        helpUrl = "https://sentry.io/settings/account/api/auth-tokens/",
    ),

    ConnectorSpec(
        id = "gdrive", name = "Google Drive", initials = "GD", logoRes = R.drawable.logo_gdrive, category = ConnectorCategory.WORK, popular = true,
        descriptionRes = R.string.conn_gdrive_desc,
        abilities = listOf(ConnectorAbility.FILES),
        tokenHintRes = R.string.conn_hint_google, check = ConnectorCheck.GOOGLE,
        helpUrl = "https://developers.google.com/oauthplayground",
    ),
    ConnectorSpec(
        id = "gcal", name = "Google Calendar", initials = "GC", logoRes = R.drawable.logo_gcal, category = ConnectorCategory.WORK,
        descriptionRes = R.string.conn_gcal_desc,
        abilities = listOf(ConnectorAbility.CALENDAR),
        tokenHintRes = R.string.conn_hint_google, check = ConnectorCheck.GOOGLE,
        helpUrl = "https://developers.google.com/oauthplayground",
    ),
    ConnectorSpec(
        id = "gmail", name = "Gmail", initials = "GM", logoRes = R.drawable.logo_gmail, category = ConnectorCategory.WORK,
        descriptionRes = R.string.conn_gmail_desc,
        abilities = listOf(ConnectorAbility.MAIL),
        tokenHintRes = R.string.conn_hint_google, check = ConnectorCheck.GOOGLE,
        helpUrl = "https://developers.google.com/oauthplayground",
    ),
    ConnectorSpec(
        id = "notion", name = "Notion", initials = "NO", logoRes = R.drawable.logo_notion, category = ConnectorCategory.WORK, popular = true,
        descriptionRes = R.string.conn_notion_desc,
        abilities = listOf(ConnectorAbility.NOTES, ConnectorAbility.FILES),
        tokenHintRes = R.string.conn_hint_notion, check = ConnectorCheck.NOTION,
        helpUrl = "https://www.notion.so/my-integrations",
    ),
    ConnectorSpec(
        id = "obsidian", name = "Obsidian", initials = "OB", logoRes = R.drawable.logo_obsidian, category = ConnectorCategory.WORK,
        auth = ConnectorAuth.FOLDER,
        descriptionRes = R.string.conn_obsidian_desc,
        abilities = listOf(ConnectorAbility.NOTES, ConnectorAbility.MARKDOWN),
        tokenHintRes = R.string.conn_hint_obsidian, check = ConnectorCheck.NONE, extra = ConnectorExtra.FOLDER,
    ),

    ConnectorSpec(
        id = "slack", name = "Slack", initials = "SL", logoRes = R.drawable.logo_slack, category = ConnectorCategory.CHAT,
        descriptionRes = R.string.conn_slack_desc,
        abilities = listOf(ConnectorAbility.CHANNELS, ConnectorAbility.MESSAGES),
        tokenHintRes = R.string.conn_hint_slack, check = ConnectorCheck.SLACK,
        helpUrl = "https://api.slack.com/apps",
    ),
    ConnectorSpec(
        id = "telegram", name = "Telegram", initials = "TG", logoRes = R.drawable.logo_telegram, category = ConnectorCategory.CHAT,
        descriptionRes = R.string.conn_telegram_desc,
        abilities = listOf(ConnectorAbility.MESSAGES, ConnectorAbility.BOTS),
        tokenHintRes = R.string.conn_hint_telegram, check = ConnectorCheck.TELEGRAM,
        helpUrl = "https://t.me/BotFather",
    ),
    ConnectorSpec(
        id = "discord", name = "Discord", initials = "DC", logoRes = R.drawable.logo_discord, category = ConnectorCategory.CHAT,
        descriptionRes = R.string.conn_discord_desc,
        abilities = listOf(ConnectorAbility.CHANNELS, ConnectorAbility.MESSAGES),
        tokenHintRes = R.string.conn_hint_discord, check = ConnectorCheck.DISCORD,
        helpUrl = "https://discord.com/developers/applications",
    ),

    ConnectorSpec(
        id = "openai", name = "OpenAI", initials = "OA", logoRes = R.drawable.logo_openai, category = ConnectorCategory.AI,
        auth = ConnectorAuth.PROVIDER, descriptionRes = R.string.conn_openai_desc,
        abilities = listOf(ConnectorAbility.MODELS), providerNames = listOf("OpenAI"),
    ),
    ConnectorSpec(
        id = "claude", name = "Claude", initials = "CL", logoRes = R.drawable.logo_claude, category = ConnectorCategory.AI,
        auth = ConnectorAuth.PROVIDER, descriptionRes = R.string.conn_claude_desc,
        abilities = listOf(ConnectorAbility.MODELS), providerNames = listOf("Anthropic"),
    ),
    ConnectorSpec(
        id = "groq", name = "Groq", initials = "GQ", logoRes = R.drawable.logo_groq, category = ConnectorCategory.AI,
        auth = ConnectorAuth.PROVIDER, descriptionRes = R.string.conn_groq_desc,
        abilities = listOf(ConnectorAbility.MODELS, ConnectorAbility.FAST), providerNames = listOf("Groq"),
    ),
    ConnectorSpec(
        id = "openrouter", name = "OpenRouter", initials = "OR", logoRes = R.drawable.logo_openrouter, category = ConnectorCategory.AI,
        auth = ConnectorAuth.PROVIDER, descriptionRes = R.string.conn_openrouter_desc,
        abilities = listOf(ConnectorAbility.ROUTER, ConnectorAbility.MODELS), providerNames = listOf("OpenRouter"),
    ),

    ConnectorSpec(
        id = "exa", name = "Exa", initials = "EX", logoRes = R.drawable.logo_exa, category = ConnectorCategory.MEDIA,
        descriptionRes = R.string.conn_exa_desc,
        abilities = listOf(ConnectorAbility.SEARCH),
        tokenHintRes = R.string.conn_hint_exa, check = ConnectorCheck.NONE,
        helpUrl = "https://dashboard.exa.ai/api-keys",
    ),
    ConnectorSpec(
        id = "homeassistant", name = "Home Assistant", initials = "HA", logoRes = R.drawable.logo_homeassistant, category = ConnectorCategory.MEDIA,
        descriptionRes = R.string.conn_homeassistant_desc,
        abilities = listOf(ConnectorAbility.SMART_HOME),
        tokenHintRes = R.string.conn_hint_homeassistant, check = ConnectorCheck.HOME_ASSISTANT, extra = ConnectorExtra.URL,
        urlRequired = true,
        helpUrl = "https://www.home-assistant.io/docs/authentication/",
    ),
    ConnectorSpec(
        id = "spotify", name = "Spotify", initials = "SP", logoRes = R.drawable.logo_spotify, category = ConnectorCategory.MEDIA,
        descriptionRes = R.string.conn_spotify_desc,
        abilities = listOf(ConnectorAbility.MUSIC),
        tokenHintRes = R.string.conn_hint_spotify, check = ConnectorCheck.SPOTIFY,
        helpUrl = "https://developer.spotify.com/dashboard",
    ),
)

fun connectorSpec(id: String): ConnectorSpec? = connectorCatalog().firstOrNull { it.id == id }

/** Короткое имя для значка пользовательского коннектора: «Мой сервис» → «МС», «Notion» → «NO». */
fun connectorInitials(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return "?"
    return if (words.size == 1) {
        words[0].take(2).uppercase()
    } else {
        (words[0].take(1) + words[1].take(1)).uppercase()
    }
}

fun CustomConnector.toSpec(): ConnectorSpec = ConnectorSpec(
    id = id,
    name = name,
    initials = connectorInitials(name),
    category = category,
    descriptionRes = 0,
    check = ConnectorCheck.NONE,
)

/** Названия встроенных пресетов провайдеров, которые подходят этому коннектору. */
fun ConnectorSpec.matchesProvider(provider: ProviderConfig): Boolean =
    providerNames.any { n -> provider.name.trim().equals(n, ignoreCase = true) || provider.name.trim().startsWith(n, ignoreCase = true) }

fun connectorLink(state: AppState, id: String): ConnectorLink? =
    state.settings.connectorLinks.firstOrNull { it.id == id }

/** Заполнены ли обязательные данные подключения. */
fun isConnectorConfigured(spec: ConnectorSpec, state: AppState): Boolean {
    val link = connectorLink(state, spec.id)
    return when (spec.auth) {
        ConnectorAuth.PROVIDER -> state.providers.any { spec.matchesProvider(it) && it.apiKey.isNotBlank() }
        ConnectorAuth.FOLDER -> link != null && link.enabled && link.address.isNotBlank()
        ConnectorAuth.TOKEN -> link != null && link.enabled && link.token.isNotBlank()
    }
}

fun connectorStatus(spec: ConnectorSpec, state: AppState): ConnectorStatus {
    if (spec.auth == ConnectorAuth.PROVIDER) {
        return if (state.providers.any { spec.matchesProvider(it) && it.apiKey.isNotBlank() }) {
            ConnectorStatus.ACTIVE
        } else {
            ConnectorStatus.TUNE
        }
    }
    val link = connectorLink(state, spec.id)
    return when {
        !isConnectorConfigured(spec, state) -> ConnectorStatus.OFF
        link?.lastCheckOk == false -> ConnectorStatus.ERROR
        else -> ConnectorStatus.ACTIVE
    }
}

fun filterConnectors(specs: List<ConnectorSpec>, filter: ConnectorFilter): List<ConnectorSpec> =
    specs.filter { spec ->
        when (filter) {
            ConnectorFilter.ALL -> true
            ConnectorFilter.POPULAR -> spec.popular
            ConnectorFilter.DEV -> spec.category == ConnectorCategory.DEV
            ConnectorFilter.WORK -> spec.category == ConnectorCategory.WORK
            ConnectorFilter.AI -> spec.category == ConnectorCategory.AI
            ConnectorFilter.CHAT -> spec.category == ConnectorCategory.CHAT
        }
    }

enum class ConnectorNameError { EMPTY, DUPLICATE }

fun validateCustomConnector(
    name: String,
    existing: List<CustomConnector>,
    catalog: List<ConnectorSpec> = connectorCatalog(),
): ConnectorNameError? {
    val n = name.trim()
    if (n.isEmpty()) return ConnectorNameError.EMPTY
    if (catalog.any { it.name.equals(n, ignoreCase = true) } || existing.any { it.name.trim().equals(n, ignoreCase = true) }) {
        return ConnectorNameError.DUPLICATE
    }
    return null
}

fun buildCustomConnector(name: String, category: ConnectorCategory, description: String): CustomConnector =
    CustomConnector(name = name.trim(), category = category, description = description.trim())

fun withConnectorLink(links: List<ConnectorLink>, link: ConnectorLink): List<ConnectorLink> =
    if (links.any { it.id == link.id }) links.map { if (it.id == link.id) link else it } else links + link

fun withoutConnectorLink(links: List<ConnectorLink>, id: String): List<ConnectorLink> =
    links.filterNot { it.id == id }
