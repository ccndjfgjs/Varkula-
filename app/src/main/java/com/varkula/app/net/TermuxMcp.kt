package com.varkula.app.net

import android.content.Context
import com.varkula.app.R
import com.varkula.app.i18n.AppLocale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/** Настройки кастомного моста к Termux MCP. Хранятся в [com.varkula.app.model.Settings]. */
@Serializable
data class TermuxMcpConfig(
    val enabled: Boolean = false,
    val url: String = DEFAULT_URL,
    val token: String = "",
) {
    companion object {
        const val DEFAULT_URL = "http://127.0.0.1:8081/mcp"
    }
}

private val mcpJson = Json { ignoreUnknownKeys = true }
private val mcpHttp = OkHttpClient.Builder()
    .connectTimeout(3, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.SECONDS)
    .build()

private val jsonType = "application/json; charset=utf-8".toMediaType()

class TermuxMcpException(message: String) : Exception(message)

/** Ответ JSON-RPC 2.0 и идентификатор сессии, если сервер его выдал. */
private data class RpcReply(val body: JsonObject, val sessionId: String?)

/**
 * Клиент Streamable HTTP MCP (JSON-RPC 2.0) для сервера termux-native-mcp,
 * запущенного внутри Termux на loopback-адресе устройства. Root не требуется.
 */
object TermuxMcp {

    suspend fun listTools(cfg: TermuxMcpConfig, context: Context): List<String> = withContext(Dispatchers.IO) {
        val l10n = AppLocale.localizedContext(context)
        requireEnabled(cfg, l10n.getString(R.string.termux_disabled))
        val url = normalizeUrl(cfg, l10n.getString(R.string.termux_bad_url))
        val initialized = initialize(url, cfg, l10n.getString(R.string.termux_unreachable))
        notifyInitialized(url, cfg, initialized.sessionId)
        val reply = rpc(url, cfg, initialized.sessionId, "tools/list", buildJsonObject {}, 2, l10n.getString(R.string.termux_unreachable))
        val tools = reply.body["result"]?.jsonObject?.get("tools")?.jsonArray ?: JsonArray(emptyList())
        tools.mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.contentOrNull }
    }

    suspend fun callTool(
        cfg: TermuxMcpConfig,
        context: Context,
        name: String,
        arguments: JsonObject,
    ): String = withContext(Dispatchers.IO) {
        val l10n = AppLocale.localizedContext(context)
        requireEnabled(cfg, l10n.getString(R.string.termux_disabled))
        val url = normalizeUrl(cfg, l10n.getString(R.string.termux_bad_url))
        val initialized = initialize(url, cfg, l10n.getString(R.string.termux_unreachable))
        notifyInitialized(url, cfg, initialized.sessionId)
        val args = buildJsonObject {
            put("name", name)
            putJsonObject("arguments") {
                for ((k, v) in arguments) put(k, v)
            }
        }
        val reply = rpc(url, cfg, initialized.sessionId, "tools/call", args, 3, l10n.getString(R.string.termux_unreachable))
        val result = reply.body["result"]?.jsonObject
            ?: throw TermuxMcpException(shortError(reply.body, cfg.token, l10n.getString(R.string.termux_call_failed)))
        val content = result["content"]?.jsonArray ?: JsonArray(emptyList())
        val text = content.joinToString("\n") { item ->
            item.jsonObject["text"]?.jsonPrimitive?.contentOrNull ?: ""
        }.trim()
        if (text.isEmpty()) l10n.getString(R.string.termux_empty_result) else text.take(20_000)
    }

    private fun requireEnabled(cfg: TermuxMcpConfig, message: String) {
        if (!cfg.enabled) throw TermuxMcpException(message)
    }

    internal fun normalizeUrl(cfg: TermuxMcpConfig, badUrlMessage: String): String {
        val url = cfg.url.trim().trimEnd('/')
        if (!url.startsWith("http://127.0.0.1") && !url.startsWith("http://localhost")) {
            throw TermuxMcpException(badUrlMessage)
        }
        return if (url.endsWith("/mcp")) url else "$url/mcp"
    }

    private suspend fun initialize(url: String, cfg: TermuxMcpConfig, unreachable: String): RpcReply {
        val params = buildJsonObject {
            put("protocolVersion", "2025-03-26")
            putJsonObject("capabilities") {}
            putJsonObject("clientInfo") {
                put("name", "Varkula")
                put("version", "0.4.0")
            }
        }
        return rpc(url, cfg, null, "initialize", params, 1, unreachable)
    }

    private suspend fun notifyInitialized(url: String, cfg: TermuxMcpConfig, sessionId: String?) {
        runCatching { rpc(url, cfg, sessionId, "notifications/initialized", null, null, "") }
    }

    private suspend fun rpc(
        url: String,
        cfg: TermuxMcpConfig,
        sessionId: String?,
        method: String,
        params: JsonObject?,
        id: Int?,
        unreachable: String,
    ): RpcReply {
        val body = buildJsonObject {
            put("jsonrpc", "2.0")
            if (id != null) put("id", id)
            put("method", method)
            if (params != null) putJsonObject("params") {
                for ((k, v) in params) put(k, v)
            }
        }
        val req = Request.Builder().url(url).post(body.toString().toRequestBody(jsonType))
            .header("Accept", "application/json, text/event-stream")
        if (sessionId != null) req.header("Mcp-Session-Id", sessionId)
        if (cfg.token.isNotBlank()) req.header("Authorization", "Bearer ${cfg.token.trim()}")
        var raw = ""
        var sid: String? = null
        var respCode = 0
        try {
            mcpHttp.newCall(req.build()).execute().use { r ->
                respCode = r.code
                sid = r.header("Mcp-Session-Id")
                if (r.isSuccessful) raw = r.body?.string().orEmpty()
            }
        } catch (e: Exception) {
            throw TermuxMcpException(unreachable)
        }
        if (respCode !in 200..299) throw TermuxMcpException("HTTP $respCode: ${shortText(raw, cfg.token)}")
        val msg = firstRpcMessage(raw) ?: throw TermuxMcpException(shortText(raw, cfg.token))
        val obj = runCatching { mcpJson.parseToJsonElement(msg).jsonObject }.getOrNull()
            ?: throw TermuxMcpException(shortText(msg, cfg.token))
        val error = obj["error"]?.jsonObject
        if (error != null) {
            val emsg = error["message"]?.jsonPrimitive?.contentOrNull ?: "MCP error"
            throw TermuxMcpException(shortText(emsg, cfg.token))
        }
        return RpcReply(obj, sid)
    }

    /** Извлекает первый JSON-RPC объект из обычного JSON или из потока SSE. */
    internal fun firstRpcMessage(raw: String): String? {
        val text = raw.trim()
        if (text.startsWith("{")) return text
        for (line in text.lineSequence()) {
            val data = line.removePrefix("data:").trim()
            if (data.startsWith("{") && (data.contains("\"result\"") || data.contains("\"error\""))) return data
        }
        return null
    }

    internal fun shortError(body: JsonObject, token: String, fallback: String): String {
        val msg = body["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
        return shortText(msg ?: fallback, token)
    }

    private fun shortText(s: String, token: String): String {
        val flat = s.replace(Regex("\\s+"), " ").trim()
        val masked = if (token.length >= 4) flat.replace(token.trim(), "***") else flat
        return masked.take(180).ifBlank { "MCP error" }
    }
}
