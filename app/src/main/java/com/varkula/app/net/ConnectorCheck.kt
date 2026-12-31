package com.varkula.app.net

import com.varkula.app.model.ConnectorCheck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Итог живой проверки коннектора. Текст для человека собирает экран — по строковым ресурсам. */
sealed interface ConnectorCheckResult {
    data class Ok(val detail: String? = null) : ConnectorCheckResult
    data class Rejected(val reason: String? = null, val code: Int? = null) : ConnectorCheckResult
    data class Failed(val code: Int? = null, val reason: String? = null) : ConnectorCheckResult
    data object Unsupported : ConnectorCheckResult
}

/** Базовый адрес сервиса: пустой — берём официальный, иначе введённый пользователем без хвостового слэша. */
fun connectorApiBase(address: String, defaultBase: String): String {
    val a = address.trim().trimEnd('/')
    return if (a.isEmpty()) defaultBase else a
}

fun isValidConnectorAddress(address: String): Boolean {
    val a = address.trim()
    return a.startsWith("https://") || a.startsWith("http://")
}

fun telegramBotMethodUrl(token: String, method: String): String =
    "https://api.telegram.org/bot${token.trim()}/$method"

/** Discord ждёт префикс «Bot » у токена бота; если он уже введён — приводим к каноническому виду. */
fun discordAuthHeader(token: String): String {
    val t = token.trim()
    return when {
        t.startsWith("Bot ", ignoreCase = true) -> "Bot " + t.substring(4).trim()
        t.startsWith("Bearer ", ignoreCase = true) -> "Bearer " + t.substring(7).trim()
        else -> "Bot $t"
    }
}

/**
 * Живые проверки коннекторов: короткий запрос к самому сервису.
 * Где удобного запроса нет (Jira, Exa, Obsidian) — NONE, и экран честно говорит,
 * что автоматической проверки нет.
 */
object ConnectorCheckRunner {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()
    private val jsonMedia = "application/json".toMediaType()
    private val emptyJson = "{}".toRequestBody(jsonMedia)

    suspend fun check(kind: ConnectorCheck, token: String, address: String): ConnectorCheckResult =
        withContext(Dispatchers.IO) {
            val t = token.trim()
            try {
                when (kind) {
                    ConnectorCheck.NONE -> ConnectorCheckResult.Unsupported

                    ConnectorCheck.GITHUB -> request(
                        Request.Builder().url("https://api.github.com/user")
                            .header("Authorization", "Bearer $t")
                            .header("Accept", "application/vnd.github+json")
                            .get().build()
                    ) { json ->
                        ConnectorCheckResult.Ok(json?.optString("login")?.takeIf { it.isNotBlank() })
                    }

                    ConnectorCheck.GITLAB -> {
                        val base = connectorApiBase(address, "https://gitlab.com")
                        request(
                            Request.Builder().url("$base/api/v4/user")
                                .header("PRIVATE-TOKEN", t)
                                .header("Accept", "application/json")
                                .get().build()
                        ) { json ->
                            ConnectorCheckResult.Ok(
                                json?.optString("username")?.takeIf { it.isNotBlank() }
                                    ?: json?.optString("name")?.takeIf { it.isNotBlank() }
                            )
                        }
                    }

                    ConnectorCheck.LINEAR -> {
                        val body = """{"query":"{ viewer { name email } }"}""".toRequestBody(jsonMedia)
                        val req = Request.Builder().url("https://api.linear.app/graphql")
                            .header("Authorization", t)
                            .header("Accept", "application/json")
                            .post(body).build()
                        client.newCall(req).execute().use { resp ->
                            val text = resp.body?.string().orEmpty()
                            if (resp.code == 401 || resp.code == 403) {
                                ConnectorCheckResult.Rejected(code = resp.code)
                            } else if (!resp.isSuccessful) {
                                ConnectorCheckResult.Failed(code = resp.code)
                            } else {
                                val json = runCatching { JSONObject(text) }.getOrNull()
                                val viewer = json?.optJSONObject("data")?.optJSONObject("viewer")
                                if (viewer != null) {
                                    val name = viewer.optString("name").takeIf { it.isNotBlank() }
                                        ?: viewer.optString("email").takeIf { it.isNotBlank() }
                                    ConnectorCheckResult.Ok(name)
                                } else {
                                    val reason = json?.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                                    ConnectorCheckResult.Rejected(reason = reason?.takeIf { it.isNotBlank() })
                                }
                            }
                        }
                    }

                    ConnectorCheck.FIGMA -> request(
                        Request.Builder().url("https://api.figma.com/v1/me")
                            .header("X-Figma-Token", t)
                            .get().build()
                    ) { json ->
                        ConnectorCheckResult.Ok(
                            json?.optString("email")?.takeIf { it.isNotBlank() }
                                ?: json?.optString("handle")?.takeIf { it.isNotBlank() }
                        )
                    }

                    ConnectorCheck.SENTRY -> request(
                        Request.Builder().url("https://sentry.io/api/0/")
                            .header("Authorization", "Bearer $t")
                            .get().build()
                    ) { ConnectorCheckResult.Ok() }

                    ConnectorCheck.NOTION -> request(
                        Request.Builder().url("https://api.notion.com/v1/users/me")
                            .header("Authorization", "Bearer $t")
                            .header("Notion-Version", "2022-06-28")
                            .get().build()
                    ) { json ->
                        ConnectorCheckResult.Ok(json?.optString("name")?.takeIf { it.isNotBlank() })
                    }

                    ConnectorCheck.SLACK -> {
                        val req = Request.Builder().url("https://slack.com/api/auth.test")
                            .header("Authorization", "Bearer $t")
                            .post(emptyJson).build()
                        client.newCall(req).execute().use { resp ->
                            val text = resp.body?.string().orEmpty()
                            val json = runCatching { JSONObject(text) }.getOrNull()
                            when {
                                resp.code == 401 || resp.code == 403 -> ConnectorCheckResult.Rejected(code = resp.code)
                                !resp.isSuccessful -> ConnectorCheckResult.Failed(code = resp.code)
                                json?.optBoolean("ok") == true -> ConnectorCheckResult.Ok(
                                    listOf(json.optString("team"), json.optString("user"))
                                        .filter { it.isNotBlank() }.joinToString(" · ").takeIf { it.isNotBlank() }
                                )
                                else -> ConnectorCheckResult.Rejected(reason = json?.optString("error")?.takeIf { it.isNotBlank() })
                            }
                        }
                    }

                    ConnectorCheck.TELEGRAM -> request(
                        Request.Builder().url(telegramBotMethodUrl(t, "getMe")).get().build()
                    ) { json ->
                        if (json?.optBoolean("ok") == true) {
                            val username = json.optJSONObject("result")?.optString("username").orEmpty()
                            ConnectorCheckResult.Ok(username.takeIf { it.isNotBlank() }?.let { "@$it" })
                        } else {
                            ConnectorCheckResult.Rejected(reason = json?.optString("description")?.takeIf { it.isNotBlank() })
                        }
                    }

                    ConnectorCheck.DISCORD -> request(
                        Request.Builder().url("https://discord.com/api/v10/users/@me")
                            .header("Authorization", discordAuthHeader(t))
                            .get().build()
                    ) { json ->
                        ConnectorCheckResult.Ok(json?.optString("username")?.takeIf { it.isNotBlank() })
                    }

                    ConnectorCheck.GOOGLE -> request(
                        Request.Builder().url("https://www.googleapis.com/oauth2/v3/userinfo")
                            .header("Authorization", "Bearer $t")
                            .get().build()
                    ) { json ->
                        ConnectorCheckResult.Ok(
                            json?.optString("email")?.takeIf { it.isNotBlank() }
                                ?: json?.optString("name")?.takeIf { it.isNotBlank() }
                        )
                    }

                    ConnectorCheck.SPOTIFY -> request(
                        Request.Builder().url("https://api.spotify.com/v1/me")
                            .header("Authorization", "Bearer $t")
                            .get().build()
                    ) { json ->
                        ConnectorCheckResult.Ok(
                            json?.optString("display_name")?.takeIf { it.isNotBlank() }
                                ?: json?.optString("email")?.takeIf { it.isNotBlank() }
                                ?: json?.optString("id")?.takeIf { it.isNotBlank() }
                        )
                    }

                    ConnectorCheck.HOME_ASSISTANT -> {
                        val base = connectorApiBase(address, "")
                        if (base.isEmpty()) {
                            ConnectorCheckResult.Failed(reason = "address")
                        } else {
                            request(
                                Request.Builder().url("$base/api/")
                                    .header("Authorization", "Bearer $t")
                                    .header("Accept", "application/json")
                                    .get().build()
                            ) { json ->
                                ConnectorCheckResult.Ok(json?.optString("message")?.takeIf { it.isNotBlank() })
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                ConnectorCheckResult.Failed(reason = e.message ?: e.javaClass.simpleName)
            }
        }

    private fun request(req: Request, parse: (JSONObject?) -> ConnectorCheckResult): ConnectorCheckResult {
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (resp.code == 401 || resp.code == 403) return ConnectorCheckResult.Rejected(code = resp.code)
            if (!resp.isSuccessful) return ConnectorCheckResult.Failed(code = resp.code)
            val json = runCatching { JSONObject(body) }.getOrNull()
            return parse(json)
        }
    }
}
