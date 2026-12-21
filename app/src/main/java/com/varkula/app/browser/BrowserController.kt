package com.varkula.app.browser

import android.app.Application
import com.varkula.app.model.newId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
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
 * - Агент управляет страницей через команды (открыть, прочитать, нажать, ввести).
 * - Связь со страницей идёт по нативному порту, который открывает content-скрипт
 *   расширения прямо в текущем документе; сообщения принимаются через
 *   [WebExtension.SessionController] этого сеанса (без browser.tabs).
 * - Перехват: пока [takeover] = true, команды агента ждут, а пользователь
 *   управляет страницей сам (касанием в самом окне браузера).
 */
class BrowserController(private val app: Application) {

    /** true — пользователь управляет сам, агент ждёт. */
    val takeover = MutableStateFlow(false)
    val currentUrl = MutableStateFlow("")

    private val portFlow = MutableStateFlow<WebExtension.Port?>(null)
    private val pendingReplies = ConcurrentHashMap<String, CompletableDeferred<Map<String, Any?>>>()

    private var runtime: GeckoRuntime? = null
    private var session: GeckoSession? = null
    private var pageStop: CompletableDeferred<Unit>? = null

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

    /** Агент ждёт, пока пользователь не вернёт управление (не дольше 10 минут). */
    private suspend fun waitForAgentTurn() {
        if (!takeover.value) return
        withTimeoutOrNull(TAKEOVER_LIMIT_MS) { takeover.first { !it } }
            ?: error("Пользователь не вернул управление браузером за 10 минут")
    }

    suspend fun open(url: String): String {
        waitForAgentTurn()
        val s = ensureStarted()
        val stop = CompletableDeferred<Unit>()
        pageStop = stop
        withContext(Dispatchers.Main) { s.loadUri(url) }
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
        waitForAgentTurn()
        ensureStarted()
        val p = withTimeoutOrNull(CONNECT_LIMIT_MS) { portFlow.filterNotNull().first() }
            ?: error("Браузер не готов: откройте страницу командой browser_open и повторите")
        val id = newId()
        val reply = CompletableDeferred<Map<String, Any?>>()
        pendingReplies[id] = reply
        val payload = JSONObject(mapOf<String, Any?>("id" to id, "op" to op) + args)
        withContext(Dispatchers.Main) { p.postMessage(payload) }
        val result = withTimeoutOrNull(COMMAND_LIMIT_MS) { reply.await() }
        if (result == null) {
            pendingReplies.remove(id)
            error("Страница не ответила")
        }
        if (result["ok"] != true) error(result["error"]?.toString() ?: "Ошибка браузера")
        return result
    }

    private companion object {
        const val BRIDGE_URL = "resource://android/assets/browser-bridge/"
        const val BRIDGE_ID = "varkula@varkula.app"
        const val NATIVE_APP = "varkula"
        const val TAKEOVER_LIMIT_MS = 600_000L
        const val PAGE_LIMIT_MS = 30_000L
        const val CONNECT_LIMIT_MS = 15_000L
        const val COMMAND_LIMIT_MS = 20_000L
    }
}
