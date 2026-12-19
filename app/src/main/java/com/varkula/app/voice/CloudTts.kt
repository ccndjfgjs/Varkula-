package com.varkula.app.voice

import android.util.Base64
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Облачный синтез речи через Google Cloud Text-to-Speech (REST, ключ передаётся в заголовке).
 * Вызывать только из фонового потока: метод блокирующий.
 */
object CloudTts {
    private val client = OkHttpClient.Builder()
        .callTimeout(30, TimeUnit.SECONDS)
        .build()

    /** Возвращает MP3-байты. Бросает исключение с текстом ошибки, если запрос не удался. */
    fun synthesize(text: String, apiKey: String): ByteArray {
        val body = JSONObject()
            .put("input", JSONObject().put("text", text))
            .put(
                "voice",
                JSONObject().put("languageCode", languageCode()).put("ssmlGender", "NEUTRAL"),
            )
            .put("audioConfig", JSONObject().put("audioEncoding", "MP3"))

        val request = Request.Builder()
            .url("https://texttospeech.googleapis.com/v1/text:synthesize")
            .header("x-goog-api-key", apiKey)
            .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                error("Google TTS HTTP ${response.code}: ${raw.take(200)}")
            }
            val audio = JSONObject(raw).getString("audioContent")
            return Base64.decode(audio, Base64.DEFAULT)
        }
    }

    /** BCP-47 код языка с регионом: ru-RU, en-US и т.п. */
    private fun languageCode(): String {
        val locale = Locale.getDefault()
        val country = locale.country.ifBlank {
            when (locale.language) {
                "en" -> "US"
                "ru" -> "RU"
                else -> locale.language.uppercase(Locale.ROOT)
            }
        }
        return "${locale.language}-$country"
    }
}
