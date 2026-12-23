package com.varkula.app.browser

import android.app.Application
import com.varkula.app.R
import com.varkula.app.i18n.AppLocale
import com.varkula.app.model.newId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebExtension
import java.util.concurrent.ConcurrentHashMap

/**
 * Браузер на движке Firefox (GeckoView), общий для агента и пользователя.
 *
 * - Вкладкой владеет либо агент, либо пользователь ([BrowserOwner]). Владелец меняется
 *   только явными действиями: «Взять управление», «Передать агенту», открытие адреса вручную.
 * - Агентские команды перед исполнением сверяют владельца и поколение управления
 *   ([BrowserControl.authorizeAgentCommand]) в одном шаге с отправкой. После перехвата
 *   ни одна команда из старой очереди не выполняется, даже если управление вернули.
 * - Уже отправленная в страницу команда не отменяется: её результат возвращается честно
 *   («сделано» или «результат неизвестен»), потому что действие уже началось.
 * - Связь со страницей идёт по нативному порту, который открывает content-скрипт
 *   расширения прямо в текущем документе; сообщения принимаются через
 *   [WebExtension.SessionController] этого сеанса (без browser.tabs).
 */
class BrowserController(private val app: Application) {

    private val control = BrowserControl()

    /** Владелец вкладки: агент или пользователь. */
    val owner: StateFlow<BrowserOwner> = control.owner

    val currentUrl = MutableStateFlow("")

    /** Строки для результатов, которые получает модель, — на языке интерфейса. */
    private val l10n by lazy { AppLocale.localizedContext(app) }
    private fun str(resId: Int): String = l10n.getString(resId)

    private val portFlow = MutableStateFlow<WebExtension.Port?>(null)
    private val pendingReplies = ConcurrentHashMap<String, CompletableDeferred<Map<String, Any?>>>()

    private var runtime: GeckoRuntime? = null
    private var session: GeckoSession? = null
    private var pageStop: CompletableDeferred<Unit>? = null

    /** Пользователь берёт управление: агент больше не взаимодействует с вкладкой. */
    fun takeControl() = control.takeByUser()

    /** Пользователь явно возвращает управление агенту. */
    fun giveControlToAgent() = control.giveToAgent()

    /** Создаёт движок и сеанс один раз, на главном потоке. */
    suspend fun ensureStarted(): GeckoSession = withContext(Dispatchers.Main) {
        session ?: start().also { session = it }
    }

    private fun start(): GeckoSession {
        val rt = GeckoRuntime.getDefault(app)
        runtime = rt
        val s = GeckoSession()
        s.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStop(session: GeckoSession, success: Boolean) {
                pageStop?.complete(Unit)
            }
        }
        // Мост на уровне сессии: content-скрипт открывает порт через
        // connectNative, сообщения приходят в onConnect. Старый путь через
        // background.js + browser.tabs.query не работал: для сессий, созданных
        // приложением, WebExtension API вкладок ничего не находит.
        rt.webExtensionController
            .ensureBuiltIn(BRIDGE_URL, BRIDGE_ID)
            .accept { ext ->
                ext?.let { s.webExtensionController.setMessageDelegate(it, bridgeDelegate(), NATIVE_APP) }
            }
        s.open(rt)
        return s
    }

    private fun bridgeDelegate() = object : WebExtension.MessageDelegate {
        override fun onConnect(port: WebExtension.Port) {
            portFlow.value = port
            port.setDelegate(object : WebExtension.PortDelegate {
                override fun onPortMessage(message: Any, source: WebExtension.Port) {
                    val map = toMap(message) ?: return
                    val id = map["id"] as? String ?: return
                    pendingReplies.remove(id)?.complete(map)
                }

                override fun onDisconnect(source: WebExtension.Port) {
                    if (portFlow.value === source) portFlow.value = null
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

    /** Открывает страницу по команде агента. Проверка владельца — прямо перед загрузкой. */
    suspend fun open(url: String): String {
        val started = control.epoch()
        if (!control.authorizeAgentCommand(started)) error(str(R.string.browser_denied_user))
        val s = ensureStarted()
        val stop = CompletableDeferred<Unit>()
        val allowed = withContext(Dispatchers.Main) {
            // Проверка владельца и запуск загрузки — одним шагом, чтобы перехват не проскочил между ними.
            if (!control.authorizeAgentCommand(started)) {
                false
            } else {
                pageStop?.complete(Unit)
                pageStop = stop
                s.loadUri(url)
                true
            }
        }
        if (!allowed) error(str(R.string.browser_denied_user))
        withTimeoutOrNull(PAGE_LIMIT_MS) { stop.await() }
        currentUrl.value = url
        return "Открыто: $url"
    }

    /**
     * Пользователь открывает адрес сам (кнопка «Открыть» на экране браузера).
     * Это перехват управления: владелец становится пользователем, старые команды агента не выполняются.
     */
    suspend fun userOpen(url: String): String {
        control.takeByUser()
        val s = ensureStarted()
        val stop = CompletableDeferred<Unit>()
        withContext(Dispatchers.Main) {
            pageStop?.complete(Unit)
            pageStop = stop
            s.loadUri(url)
        }
        withTimeoutOrNull(PAGE_LIMIT_MS) { stop.await() }
        currentUrl.value = url
        return "Открыто: $url"
    }

    suspend fun read(): String {
        val r = send("read", emptyMap())
        val url = r["url"]?.toString().orEmpty()
        currentUrl.value = url
        return "Заголовок: ${r["title"]}\nАдрес: $url\n\n${r["text"]}"
    }

    suspend fun click(selector: String): String {
        val r = send("click", mapOf("selector" to selector))
        return r["data"]?.toString() ?: "Нажато"
    }

    suspend fun type(selector: String, text: String): String {
        val r = send("type", mapOf("selector" to selector, "text" to text))
        return r["data"]?.toString() ?: "Введено"
    }

    private suspend fun send(op: String, args: Map<String, Any?>): Map<String, Any?> {
        // Поколение управления запоминается при начале команды: если за время ожидания
        // пользователь перехватил управление, команда из старой очереди уже не выполнится.
        val started = control.epoch()
        if (!control.authorizeAgentCommand(started)) error(str(R.string.browser_denied_user))
        ensureStarted()
        val p = withTimeoutOrNull(CONNECT_LIMIT_MS) { portFlow.filterNotNull().first() }
            ?: error(str(R.string.browser_not_ready))
        val id = newId()
        val reply = CompletableDeferred<Map<String, Any?>>()
        pendingReplies[id] = reply
        val payload = JSONObject(mapOf<String, Any?>("id" to id, "op" to op) + args)
        // Проверка владельца непосредственно перед исполнением — в одном шаге с отправкой.
        val sent = withContext(Dispatchers.Main) {
            if (!control.authorizeAgentCommand(started)) {
                false
            } else {
                p.postMessage(payload)
                true
            }
        }
        if (!sent) {
            pendingReplies.remove(id)
            error(str(R.string.browser_denied_user))
        }
        val result = withTimeoutOrNull(COMMAND_LIMIT_MS) { reply.await() }
        if (result == null) {
            pendingReplies.remove(id)
            // Команда уже ушла в страницу: она могла выполниться, а могла и нет.
            error(str(R.string.browser_unknown_result))
        }
        if (result["ok"] != true) error(result["error"]?.toString() ?: "Ошибка браузера")
        return result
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
