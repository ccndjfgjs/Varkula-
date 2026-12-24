package com.varkula.app.browser

import android.app.Application
import com.varkula.app.R
import com.varkula.app.i18n.AppLocale
import com.varkula.app.i18n.resolveTag
import com.varkula.app.model.newId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import org.json.JSONObject
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/**
 * Браузер на движке Firefox (GeckoView), общий для агента и пользователя.
 *
 * Теперь это менеджер вкладок: у каждой вкладки своя [GeckoSession], свой владелец
 * ([BrowserControl], `AGENT`/`USER`) и свой мост content-скрипта (порт, очередь ответов).
 *
 * - Владелец вкладки меняется ТОЛЬКО явными действиями: кнопка «Взять управление»,
 *   «Передать агенту», кнопки доступа на карточках, «Всё агенту» / «Всё мне».
 *   Ручные действия пользователя (ввод адреса, тапы, назад/вперёд) владельца НЕ меняют.
 * - Агент видит и трогает только вкладки с владельцем [BrowserOwner.AGENT].
 * - Агентские команды перед исполнением сверяют владельца и поколение вкладки
 *   ([BrowserControl.authorizeAgentCommand]) в одном шаге с отправкой.
 * - Вкладки и их владельцы сохраняются в `browser_tabs.json` в папке приложения
 *   и восстанавливаются при следующем запуске.
 */
class BrowserController(private val app: Application) {

    /** Одна вкладка: сессия, владелец, состояние и её собственный мост. */
    private class Tab(
        val id: String,
        val control: BrowserControl,
        val session: GeckoSession,
        var url: String,
        var title: String,
        var canGoBack: Boolean = false,
        var canGoForward: Boolean = false,
        var loading: Boolean = false,
        val portFlow: MutableStateFlow<WebExtension.Port?>,
        val pendingReplies: MutableMap<String, CompletableDeferred<Map<String, Any?>>>,
        var pageStop: CompletableDeferred<Unit>?,
    ) {
        fun info(): BrowserTabInfo = BrowserTabInfo(
            id = id,
            title = title,
            url = url,
            owner = if (control.isAgent) BrowserOwnerStr.AGENT else BrowserOwnerStr.USER,
            canGoBack = canGoBack,
            canGoForward = canGoForward,
            loading = loading,
        )
    }

    private val _tabs = MutableStateFlow<List<Tab>>(emptyList())
    private val _activeTabId = MutableStateFlow<String?>(null)
    private val _newTabsToAgent = MutableStateFlow(false)

    /** Список вкладок (для UI). */
    val tabs: StateFlow<List<BrowserTabInfo>> get() = _selected

    private val _selected = MutableStateFlow<List<BrowserTabInfo>>(emptyList())

    /** Id активной вкладки. */
    val activeTabId: StateFlow<String?> = _activeTabId

    /** Новые вкладки, созданные пользователем, сразу отдаются агенту. */
    val newTabsToAgent: StateFlow<Boolean> = _newTabsToAgent

    // ── Совместимые с прежним UI состояния (активная вкладка) ─────────────
    private val _ownerCompat = MutableStateFlow(BrowserOwner.AGENT)
    private val _currentUrlCompat = MutableStateFlow("")
    /** Владелец активной вкладки (для старого BrowserScreen). */
    val owner: StateFlow<BrowserOwner> = _ownerCompat
    /** Адрес активной вкладки (для старого BrowserScreen). */
    val currentUrl: StateFlow<String> = _currentUrlCompat

    /** Строки для результатов, которые получает модель, — на языке интерфейса. */
    private val l10n by lazy { AppLocale.localizedContext(app) }
    private fun str(resId: Int): String = l10n.getString(resId)

    private var runtime: GeckoRuntime? = null
    private var bridge: WebExtension? = null
    private var bridgeRequested = false
    private var started = false
    private var tabsFileLoaded = false

    // ── Закладки ───────────────────────────────────────────────────────────
    private var bookmarks: List<Bookmark> = emptyList()
    private var bookmarksLoaded = false

    /** Вкладка, в которой идёт поиск через браузер (создаётся при первом поиске и переиспользуется). */
    private var searchTabId: String? = null

    // ── Расширения ──────────────────────────────────────────────────────────
    private val uiLangTag: String by lazy {
        resolveTag(AppLocale.choice(app), AppLocale.systemLanguage())
    }
    private val extensions by lazy { BrowserExtensions(OkHttpClient(), uiLangTag) }

    private val _installPrompt = MutableStateFlow<InstallPrompt?>(null)
    /** Голова очереди запросов на подтверждение установки (увидеть поверх любого экрана). */
    val installPrompt: StateFlow<InstallPrompt?> = _installPrompt
    private val promptQueue = ArrayDeque<InstallPrompt>()
    private val pendingPermission =
        ConcurrentHashMap<String, GeckoResult<WebExtension.PermissionPromptResponse>>()
    private val pendingUpdate = ConcurrentHashMap<String, GeckoResult<AllowOrDeny>>()
    @Volatile
    private var nextInstallByAgent = false

    // ── Публичные состояния и утилиты UI ───────────────────────────────────

    private fun currentTab(): Tab? = _tabs.value.firstOrNull { it.id == _activeTabId.value }

    /** Сессия активной вкладки (для GeckoView). */
    fun currentSession(): GeckoSession? = currentTab()?.session

    /** Сессия вкладки по id (для GeckoView при переключении). */
    fun sessionOf(id: String): GeckoSession? = _tabs.value.firstOrNull { it.id == id }?.session

    /** Пользователь берёт управление активной вкладкой: агент её больше не трогает. */
    fun takeControl() {
        currentTab()?.let { t ->
            t.control.takeByUser()
            syncOnTabChanged(t)
            saveTabs()
        }
    }

    /** Пользователь явно возвращает активную вкладку агенту. */
    fun giveControlToAgent() {
        currentTab()?.let { t ->
            t.control.giveToAgent()
            syncOnTabChanged(t)
            saveTabs()
        }
    }

    /** Переключить доступ конкретной вкладки (кнопка на карточке). */
    fun toggleAccess(id: String) {
        val t = _tabs.value.firstOrNull { it.id == id } ?: return
        if (t.control.isAgent) t.control.takeByUser() else t.control.giveToAgent()
        syncOnTabChanged(t)
        saveTabs()
    }

    /** Все вкладки — агенту. */
    fun allToAgent() {
        _tabs.value.forEach { it.control.giveToAgent(); syncOnTabChanged(it) }
        saveTabs()
    }

    /** Все вкладки — пользователю (поколение растёт у каждой). */
    fun allToUser() {
        _tabs.value.forEach { it.control.takeByUser(); syncOnTabChanged(it) }
        saveTabs()
    }

    /** Новые вкладки, созданные пользователем, отдавать агенту. */
    fun setNewTabsToAgent(on: Boolean) {
        _newTabsToAgent.value = on
        saveTabs()
    }

    /** Обновить совместимые состояния и публичный список после изменения вкладки. */
    private fun syncOnTabChanged(t: Tab?) {
        _selected.value = _tabs.value.map { it.info() }
        val active = t ?: currentTab()
        _ownerCompat.value = active?.control?.owner?.value ?: BrowserOwner.AGENT
        _currentUrlCompat.value = active?.url.orEmpty()
    }

    private fun syncAll() {
        _selected.value = _tabs.value.map { it.info() }
        val active = currentTab()
        _ownerCompat.value = active?.control?.owner?.value ?: BrowserOwner.AGENT
        _currentUrlCompat.value = active?.url.orEmpty()
    }

    // ── Запуск и восстановление ───────────────────────────────────────────

    /**
     * Создаёт движок и сессии один раз, на главном потоке.
     * Возвращает сессию активной вкладки (совместимость со старым BrowserScreen).
     */
    suspend fun ensureStarted(): GeckoSession = withContext(Dispatchers.Main) {
        if (!started) {
            started = true
            ensureBuiltInBridge()
            if (!tabsFileLoaded) restoreTabs()
            if (!bookmarksLoaded) loadBookmarks()
        }
        val existing = currentTab()
        if (existing != null) return@withContext existing.session
        // Нет активной — создать первую вкладку
        val tab = createTab(ownerForNewTab(), about = "about:blank")
        _tabs.value = _tabs.value + tab
        _activeTabId.value = tab.id
        syncAll()
        saveTabs()
        tab.session
    }

    private fun ensureBuiltInBridge() {
        if (bridgeRequested) return
        bridgeRequested = true
        val rt = GeckoRuntime.getDefault(app)
        runtime = rt
        rt.webExtensionController.setPromptDelegate(object : WebExtensionController.PromptDelegate {
            override fun onInstallPromptRequest(
                extension: WebExtension,
                permissions: Array<String>,
                origins: Array<String>,
            ): GeckoResult<WebExtension.PermissionPromptResponse> {
                val r = GeckoResult<WebExtension.PermissionPromptResponse>()
                val id = newId()
                pendingPermission[id] = r
                enqueuePrompt(
                    InstallPrompt(
                        id = id,
                        addonName = extension.metaData?.name ?: extension.id,
                        permissions = permissions.toList(),
                        origins = origins.toList(),
                        byAgent = nextInstallByAgent,
                    )
                )
                return r
            }

            override fun onUpdatePrompt(
                extension: WebExtension,
                oldExtension: WebExtension,
                newPermissions: Array<String>,
                newOrigins: Array<String>,
            ): GeckoResult<AllowOrDeny> {
                val r = GeckoResult<AllowOrDeny>()
                val id = newId()
                pendingUpdate[id] = r
                enqueuePrompt(
                    InstallPrompt(
                        id = id,
                        addonName = extension.metaData?.name ?: extension.id,
                        permissions = newPermissions.toList(),
                        origins = newOrigins.toList(),
                        byAgent = nextInstallByAgent,
                        isUpdate = true,
                    )
                )
                return r
            }
        })
        rt.webExtensionController
            .ensureBuiltIn(BRIDGE_URL, BRIDGE_ID)
            .accept { ext ->
                if (ext != null) {
                    bridge = ext
                    // Привязываем мост ко всем уже созданным сессиям
                    _tabs.value.forEach { t -> attachBridge(t.session, ext) }
                }
            }
    }

    private fun enqueuePrompt(prompt: InstallPrompt) {
        promptQueue.addLast(prompt)
        if (_installPrompt.value == null) {
            _installPrompt.value = promptQueue.removeFirst()
        }
    }

    /** Ответ на текущий запрос подтверждения установки. */
    fun answerInstallPrompt(allow: Boolean) {
        val cur = _installPrompt.value ?: return
        _installPrompt.value = null
        if (cur.isUpdate) {
            pendingUpdate.remove(cur.id)?.complete(if (allow) AllowOrDeny.ALLOW else AllowOrDeny.DENY)
        } else {
            pendingPermission.remove(cur.id)?.complete(WebExtension.PermissionPromptResponse(allow, false))
        }
        val next = promptQueue.removeFirstOrNull()
        if (next != null) _installPrompt.value = next
    }

    private fun createTab(owner: String, about: String, restoreUrl: String? = null): Tab {
        val control = BrowserControl()
        if (owner == BrowserOwnerStr.USER) control.takeByUser()
        val s = GeckoSession()
        s.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStop(session: GeckoSession, success: Boolean) {
                findTab(session)?.let { it.pageStop?.complete(Unit) }
            }
        }
        s.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(session: GeckoSession, title: String?) {
                findTab(session)?.let { it.title = title.orEmpty(); syncForSession(session); saveTabs() }
            }
        }
        s.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: List<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean,
            ) {
                if (url != null && url != "about:blank") {
                    findTab(session)?.let { it.url = url; syncForSession(session); saveTabs() }
                }
            }
            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                findTab(session)?.let { it.canGoBack = canGoBack; syncForSession(session) }
            }
            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
                findTab(session)?.let { it.canGoForward = canGoForward; syncForSession(session) }
            }
        }
        val tab = Tab(
            id = newId(),
            control = control,
            session = s,
            url = restoreUrl ?: about,
            title = "",
            portFlow = MutableStateFlow(null),
            pendingReplies = ConcurrentHashMap(),
            pageStop = null,
        )
        s.open(runtime!!)
        bridge?.let { attachBridge(s, it) }
        s.loadUri(restoreUrl ?: about)
        return tab
    }

    private fun findTab(session: GeckoSession): Tab? = _tabs.value.firstOrNull { it.session === session }

    private fun syncForSession(session: GeckoSession) {
        val t = findTab(session) ?: return
        syncOnTabChanged(t)
    }

    private fun attachBridge(session: GeckoSession, ext: WebExtension) {
        session.webExtensionController.setMessageDelegate(ext, sessionBridgeDelegate(session), NATIVE_APP)
    }

    private fun sessionBridgeDelegate(session: GeckoSession) = object : WebExtension.MessageDelegate {
        override fun onConnect(port: WebExtension.Port) {
            val tab = findTab(session) ?: return
            tab.portFlow.value = port
            port.setDelegate(object : WebExtension.PortDelegate {
                override fun onPortMessage(message: Any, source: WebExtension.Port) {
                    val map = toMap(message) ?: return
                    val id = map["id"] as? String ?: return
                    tab.pendingReplies.remove(id)?.complete(map)
                }

                override fun onDisconnect(source: WebExtension.Port) {
                    if (tab.portFlow.value === source) tab.portFlow.value = null
                }
            })
        }
    }

    /** GeckoView присылает JSON-объекты (JSONObject); поддерживаем и Map на всякий случай. */
    private fun toMap(message: Any): Map<String, Any?>? = when (message) {
        is JSONObject -> message.keys().asSequence().associateWith { message.opt(it) }
        is Map<*, *> -> message.entries.associate { it.key.toString() to it.value }
        else -> null
    }

    private fun ownerForNewTab(): String =
        if (_newTabsToAgent.value) BrowserOwnerStr.AGENT else BrowserOwnerStr.USER

    // ── Операции пользователя ─────────────────────────────────────────────

    /** Пользователь создаёт новую вкладку. Владельца НЕ меняет ни у кого. */
    suspend fun userNewTab(): String = withContext(Dispatchers.Main) {
        ensureStarted()
        val tab = createTab(ownerForNewTab(), about = "about:blank")
        _tabs.value = _tabs.value + tab
        _activeTabId.value = tab.id
        syncAll()
        saveTabs()
        tab.id
    }

    /** Пользователь выбирает вкладку (переключение владельца не меняет). */
    suspend fun selectTab(id: String) = withContext(Dispatchers.Main) {
        ensureStarted()
        if (_tabs.value.none { it.id == id }) return@withContext
        _activeTabId.value = id
        syncAll()
    }

    /** Пользователь закрывает вкладку. */
    suspend fun userCloseTab(id: String) = withContext(Dispatchers.Main) {
        ensureStarted()
        val list = _tabs.value
        val tab = list.firstOrNull { it.id == id } ?: return@withContext
        val wasActive = _activeTabId.value == id
        val rest = list.filterNot { it.id == id }
        tab.session.close()
        if (rest.isEmpty()) {
            // Закрыли последнюю — новая пустая
            val fresh = createTab(ownerForNewTab(), about = "about:blank")
            _tabs.value = listOf(fresh)
            _activeTabId.value = fresh.id
        } else {
            _tabs.value = rest
            if (wasActive) {
                // активная закрыта: соседняя (сначала правее, иначе левее)
                val idx = list.indexOfFirst { it.id == id }
                val next = if (idx + 1 < list.size) list[idx + 1] else list[idx - 1]
                _activeTabId.value = next.id
            }
        }
        syncAll()
        saveTabs()
    }

    /** Пользователь открывает адрес в активной вкладке. Владельца НЕ меняет. */
    suspend fun userOpen(url: String): String {
        withContext(Dispatchers.Main) { ensureStarted() }
        val tab = currentTab() ?: error(str(R.string.browser_not_ready))
        val stop = CompletableDeferred<Unit>()
        withContext(Dispatchers.Main) {
            tab.pageStop?.complete(Unit)
            tab.pageStop = stop
            tab.session.loadUri(url)
        }
        withTimeoutOrNull(PAGE_LIMIT_MS) { stop.await() }
        tab.url = url
        syncForSession(tab.session)
        saveTabs()
        return "Открыто: $url"
    }

    /** Пользователь: назад по истории активной вкладки. */
    suspend fun userGoBack() = withContext(Dispatchers.Main) {
        currentTab()?.session?.goBack()
    }

    /** Пользователь: вперёд по истории активной вкладки. */
    suspend fun userGoForward() = withContext(Dispatchers.Main) {
        currentTab()?.session?.goForward()
    }

    // ── Закладки пользователя ─────────────────────────────────────────────

    /** Закладка текущей страницы активной вкладки. */
    suspend fun userAddBookmarkCurrent(): String {
        val tab = currentTab() ?: return str(R.string.browser_not_ready)
        if (tab.url.isBlank() || tab.url == "about:blank") return str(R.string.browser_bookmark_bad_url)
        return addBookmark(tab.url, tab.title)
    }

    private fun addBookmark(url: String, title: String): String {
        if (url.isBlank() || url == "about:blank") return str(R.string.browser_bookmark_bad_url)
        if (bookmarks.any { it.url == url }) return str(R.string.browser_bookmark_already)
        bookmarks = bookmarks + Bookmark(newId(), title, url)
        saveBookmarks()
        return str(R.string.browser_bookmark_added)
    }

    /** Удалить закладку по id. */
    fun userRemoveBookmark(id: String): String {
        val was = bookmarks.any { it.id == id }
        bookmarks = bookmarks.filterNot { it.id == id }
        if (was) saveBookmarks()
        return if (was) str(R.string.browser_bookmark_removed) else str(R.string.browser_bookmark_not_found)
    }

    /** Список закладок. */
    fun userBookmarks(): List<Bookmark> = bookmarks

    /** Агентская закладка: страница вкладки или явные url/title. */
    suspend fun agentAddBookmark(url: String?, title: String?, tabId: String?): String {
        if (!url.isNullOrBlank()) {
            return addBookmark(url, title.orEmpty())
        }
        val tab = if (tabId != null) agentTab(tabId) else currentTab() ?: error(str(R.string.browser_not_ready))
        if (!tab.control.isAgent) error(str(R.string.browser_tab_denied))
        if (tab.url.isBlank() || tab.url == "about:blank") return str(R.string.browser_bookmark_bad_url)
        return addBookmark(tab.url, title ?: tab.title)
    }

    /** Агент: текстовый список закладок. */
    suspend fun agentBookmarks(): String {
        if (bookmarks.isEmpty()) return str(R.string.browser_bookmarks_empty)
        return bookmarks.joinToString("\n") { "${it.id} — ${it.title.ifBlank { it.url }}" }
    }


    // ── Операции агента ───────────────────────────────────────────────────

    private fun agentTab(tabId: String?): Tab {
        val t = if (tabId != null) {
            _tabs.value.firstOrNull { it.id == tabId }
                ?: error(str(R.string.browser_tab_not_found))
        } else {
            currentTab() ?: error(str(R.string.browser_not_ready))
        }
        if (!t.control.isAgent) error(str(R.string.browser_tab_denied))
        return t
    }

    /** Агентские вкладки для команд со старой сигнатурой (без tab): активная. */
    private fun requireAgentActive(): Tab = agentTab(null)

    suspend fun open(url: String): String {
        val tab = requireAgentActive()
        return agentOpenIn(tab, url)
    }

    suspend fun read(): String = read(tab = null)

    suspend fun read(tab: String?): String {
        val t = agentTab(tab)
        val r = send(t, "read", emptyMap())
        val url = r["url"]?.toString().orEmpty()
        t.url = url
        syncForSession(t.session)
        saveTabs()
        return "Заголовок: ${r["title"]}\nАдрес: $url\n\n${r["text"]}"
    }

    suspend fun click(selector: String): String = click(selector, null)

    suspend fun click(selector: String, tab: String?): String {
        val t = agentTab(tab)
        val r = send(t, "click", mapOf("selector" to selector))
        return r["data"]?.toString() ?: "Нажато"
    }

    suspend fun type(selector: String, text: String): String = type(selector, text, null)

    suspend fun type(selector: String, text: String, tab: String?): String {
        val t = agentTab(tab)
        val r = send(t, "type", mapOf("selector" to selector, "text" to text))
        return r["data"]?.toString() ?: "Введено"
    }

    private suspend fun agentOpenIn(tab: Tab, url: String): String {
        val stop = CompletableDeferred<Unit>()
        withContext(Dispatchers.Main) {
            tab.pageStop?.complete(Unit)
            tab.pageStop = stop
            // Старый мост относится к прежней странице: новый подключится после её загрузки.
            tab.portFlow.value = null
            tab.session.loadUri(url)
        }
        withTimeoutOrNull(PAGE_LIMIT_MS) { stop.await() }
        tab.url = url
        syncForSession(tab.session)
        saveTabs()
        return "Открыто: $url"
    }

    /**
     * Поиск в интернете через встроенный браузер (кнопка «Поиск через браузер» в чате):
     * открывает выдачу DuckDuckGo в отдельной агентской вкладке (создаётся при первом поиске
     * и переиспользуется дальше) и возвращает прочитанный текст страницы агенту.
     */
    suspend fun agentSearch(query: String): String {
        val url = "https://html.duckduckgo.com/html/?q=" + URLEncoder.encode(query, "UTF-8")
        val tab = withContext(Dispatchers.Main) {
            ensureStarted()
            val existing = searchTabId?.let { id -> _tabs.value.firstOrNull { it.id == id && it.control.isAgent } }
            val t = existing ?: createTab(BrowserOwnerStr.AGENT, about = "about:blank").also { nt ->
                _tabs.value = _tabs.value + nt
                searchTabId = nt.id
            }
            _activeTabId.value = t.id
            syncAll()
            saveTabs()
            t
        }
        agentOpenIn(tab, url)
        return read(tab.id)
    }

    /** Открыть URL вкладкой агента: с `newTab=true` или когда активная — пользовательская. */
    suspend fun agentOpen(url: String, newTab: Boolean = false, tabId: String? = null): String {
        if (!newTab && tabId == null) {
            val active = currentTab()
            if (active != null && active.control.isAgent) {
                return agentOpenIn(active, url)
            }
        }
        return agentNewTab(url)
    }

    /** Агент открывает новую вкладку (всегда агентская), становится активной. */
    suspend fun agentNewTab(url: String? = null): String = withContext(Dispatchers.Main) {
        ensureStarted()
        val target = url ?: "about:blank"
        val tab = createTab(BrowserOwnerStr.AGENT, about = target)
        _tabs.value = _tabs.value + tab
        _activeTabId.value = tab.id
        syncAll()
        saveTabs()
        val result = agentOpenIn(tab, target)
        tab.id to result
    }.let { (_, result) -> result }

    /** Агент переключает вкладку (только доступную агенту). */
    suspend fun agentSwitchTab(id: String): String = withContext(Dispatchers.Main) {
        ensureStarted()
        val t = _tabs.value.firstOrNull { it.id == id } ?: error(str(R.string.browser_tab_not_found))
        if (!t.control.isAgent) error(str(R.string.browser_tab_denied))
        _activeTabId.value = id
        syncAll()
        "Вкладка выбрана"
    }

    /** Агент закрывает вкладку (только агентскую). */
    suspend fun agentCloseTab(id: String): String = withContext(Dispatchers.Main) {
        ensureStarted()
        val t = _tabs.value.firstOrNull { it.id == id } ?: error(str(R.string.browser_tab_not_found))
        if (!t.control.isAgent) error(str(R.string.browser_tab_denied))
        userCloseTab(id)
        "Вкладка закрыта"
    }

    /** Агент: список доступных вкладок. */
    suspend fun agentTabs(): String {
        val list = _tabs.value.filter { it.control.isAgent }
        if (list.isEmpty()) return str(R.string.browser_tab_no_agent)
        return list.joinToString("\n") { t ->
            val mark = if (t.id == _activeTabId.value) "• " else ""
            "$mark${t.id} — ${t.title.ifEmpty { t.url }}" + (if (t.id == _activeTabId.value) " (активная)" else "")
        }
    }

    /** Агент: назад/вперёд в указанной вкладке. */
    suspend fun agentBack(tabId: String? = null): String {
        val t = agentTab(tabId)
        withContext(Dispatchers.Main) { t.session.goBack() }
        return "Назад"
    }

    suspend fun agentForward(tabId: String? = null): String {
        val t = agentTab(tabId)
        withContext(Dispatchers.Main) { t.session.goForward() }
        return "Вперёд"
    }

    private suspend fun send(tab: Tab, op: String, args: Map<String, Any?>): Map<String, Any?> {
        val started = tab.control.epoch()
        if (!tab.control.authorizeAgentCommand(started)) error(str(R.string.browser_denied_user))
        val p = withTimeoutOrNull(CONNECT_LIMIT_MS) { tab.portFlow.filterNotNull().first() }
            ?: error(str(R.string.browser_not_ready))
        val id = newId()
        val reply = CompletableDeferred<Map<String, Any?>>()
        tab.pendingReplies[id] = reply
        val payload = JSONObject(mapOf<String, Any?>("id" to id, "op" to op) + args)
        val sent = withContext(Dispatchers.Main) {
            if (!tab.control.authorizeAgentCommand(started)) {
                false
            } else {
                p.postMessage(payload)
                true
            }
        }
        if (!sent) {
            tab.pendingReplies.remove(id)
            error(str(R.string.browser_denied_user))
        }
        val result = withTimeoutOrNull(COMMAND_LIMIT_MS) { reply.await() }
        if (result == null) {
            tab.pendingReplies.remove(id)
            error(str(R.string.browser_unknown_result))
        }
        if (result["ok"] != true) error(result["error"]?.toString() ?: "Ошибка браузера")
        return result
    }

    // ── Расширения: поиск, установка, управление ──────────────────────────

    /** Поиск расширений в каталоге Mozilla. */
    suspend fun searchExtensions(query: String): List<AmoAddon> = extensions.search(query)

    /**
     * Установка расширения. Сначала получает адрес .xpi из каталога по slug/ссылке,
     * затем GeckoView проверяет подпись и через диалог подтверждения спрашивает права.
     * Завершается после ответа на диалог (или падением установки).
     */
    suspend fun installExtension(slugOrLink: String, byAgent: Boolean = false): String {
        val slug = parseAddonSlug(slugOrLink)
        val addon = extensions.addonBySlug(slug) ?: error(str(R.string.browser_ext_not_found))
        val url = addon.fileUrl.ifEmpty { error(str(R.string.browser_ext_no_file)) }
        nextInstallByAgent = byAgent
        val result = withContext(Dispatchers.Main) {
            runtime?.webExtensionController?.install(url, WebExtensionController.INSTALLATION_METHOD_MANAGER)
        } ?: error(str(R.string.browser_not_ready))
        return try {
            result.awaitGecko()
            str(R.string.browser_ext_installed) + ": " + addon.name.ifEmpty { addon.slug }
        } catch (e: WebExtension.InstallException) {
            error(str(R.string.browser_ext_error) + ": " + installErrorText(e.code))
        } catch (e: Exception) {
            error(str(R.string.browser_ext_error) + ": " + (e.message ?: e.javaClass.simpleName))
        }
    }

    /** Список установленных расширений (id, имя, версия, включено ли). */
    suspend fun installedExtensions(): List<InstalledExtension> = withContext(Dispatchers.Main) {
        val rt = runtime ?: return@withContext emptyList()
        runCatching {
            rt.webExtensionController.list().awaitGecko().map { ext ->
                InstalledExtension(
                    id = ext.id,
                    name = ext.metaData?.name.orEmpty(),
                    version = ext.metaData?.version.orEmpty(),
                    enabled = ext.metaData?.enabled ?: true,
                )
            }
        }.getOrDefault(emptyList())
    }

    /** Включить/выключить установленное расширение. */
    suspend fun toggleExtension(id: String, enable: Boolean): String = withContext(Dispatchers.Main) {
        val rt = runtime ?: error(str(R.string.browser_not_ready))
        val ext = rt.webExtensionController.list().awaitGecko().firstOrNull { it.id == id }
            ?: error(str(R.string.browser_ext_not_found2))
        val source = WebExtensionController.EnableSource.USER
        runCatching {
            if (enable) rt.webExtensionController.enable(ext, source).awaitGecko()
            else rt.webExtensionController.disable(ext, source).awaitGecko()
        }.getOrElse { error(str(R.string.browser_ext_error)) }
        str(R.string.browser_ext_toggled)
    }

    /** Удалить установленное расширение. */
    suspend fun uninstallExtension(id: String): String = withContext(Dispatchers.Main) {
        val rt = runtime ?: error(str(R.string.browser_not_ready))
        val ext = rt.webExtensionController.list().awaitGecko().firstOrNull { it.id == id }
            ?: error(str(R.string.browser_ext_not_found2))
        runCatching {
            rt.webExtensionController.uninstall(ext).awaitGecko()
        }.getOrElse { error(str(R.string.browser_ext_error)) }
        str(R.string.browser_ext_uninstalled)
    }

    /** Человеческий текст для кода ошибки установки расширения. */
    private fun installErrorText(code: Int): String = when (code) {
        WebExtension.InstallException.ErrorCodes.ERROR_NETWORK_FAILURE ->
            str(R.string.browser_ext_err_network)
        WebExtension.InstallException.ErrorCodes.ERROR_INCORRECT_ID ->
            str(R.string.browser_ext_err_bad)
        WebExtension.InstallException.ErrorCodes.ERROR_CORRUPT_FILE ->
            str(R.string.browser_ext_err_corrupt)
        WebExtension.InstallException.ErrorCodes.ERROR_BLOCKLISTED ->
            str(R.string.browser_ext_err_blocked)
        WebExtension.InstallException.ErrorCodes.ERROR_USER_CANCELED ->
            str(R.string.browser_ext_err_canceled)
        WebExtension.InstallException.ErrorCodes.ERROR_INCOMPATIBLE ->
            str(R.string.browser_ext_err_incompatible)
        else -> str(R.string.browser_ext_err_other)
    }

    /** Ожидание завершения GeckoResult в корутине. */
    private suspend fun <T : Any> GeckoResult<T>.awaitGecko(): T {
        val d = CompletableDeferred<T>()
        accept(
            { v -> d.complete(checkNotNull(v) { "GeckoView вернул null" }) },
            { e -> d.completeExceptionally(e ?: RuntimeException("GeckoView упал без причины")) },
        )
        return d.await()
    }

    // ── Хранение вкладок ──────────────────────────────────────────────────

    private fun tabsFile(): File = File(app.filesDir, "browser_tabs.json")

    private fun bookmarksFile(): File = File(app.filesDir, "browser_bookmarks.json")

    private fun loadBookmarks() {
        bookmarksLoaded = true
        bookmarks = runCatching { bookmarksFile().readText(Charsets.UTF_8) }
            .getOrNull()?.let { decodeBookmarks(it) } ?: emptyList()
    }

    private fun saveBookmarks() {
        runCatching { bookmarksFile().writeText(encodeBookmarks(bookmarks), Charsets.UTF_8) }
    }


    private fun saveTabs() {
        val list = _tabs.value
        val activeIndex = _tabs.value.indexOfFirst { it.id == _activeTabId.value }.takeIf { it >= 0 } ?: 0
        val json = encodeTabsFile(list.map { it.info() }, activeIndex, _newTabsToAgent.value)
        runCatching { tabsFile().writeText(json, Charsets.UTF_8) }
    }

    private fun restoreTabs() {
        tabsFileLoaded = true
        runCatching { tabsFile().readText(Charsets.UTF_8) }
            .getOrNull()
            ?.let { decodeTabsFile(it) }
            ?.let { (infos, idx, newToAgent) ->
                if (infos.isEmpty()) return
                _newTabsToAgent.value = newToAgent
                val created = infos.map { info ->
                    createTab(info.owner, about = info.url, restoreUrl = info.url)
                }
                _tabs.value = created
                val active = created.getOrNull(idx) ?: created.firstOrNull()
                if (active != null) _activeTabId.value = active.id
                syncAll()
                return
            }
        // Нет файла или битый — одна пустая вкладка для агента (как раньше)
        val first = createTab(BrowserOwnerStr.AGENT, about = "about:blank")
        _tabs.value = listOf(first)
        _activeTabId.value = first.id
        syncAll()
    }

    private companion object {
        const val BRIDGE_URL = "resource://android/assets/browser-bridge/"
        const val BRIDGE_ID = "varkula@varkula.app"
        const val NATIVE_APP = "varkula"
        const val PAGE_LIMIT_MS = 30_000L
        const val CONNECT_LIMIT_MS = 15_000L
        const val COMMAND_LIMIT_MS = 20_000L
    }
}
