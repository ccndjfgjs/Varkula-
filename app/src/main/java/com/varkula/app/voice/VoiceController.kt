package com.varkula.app.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.varkula.app.R
import com.varkula.app.i18n.AppLocale
import com.varkula.app.model.TtsEngine
import java.io.File
import java.util.Locale

/** Фаза голосового режима — показывается в оверлее. */
enum class VoicePhase { IDLE, LISTENING, THINKING, SPEAKING }

/**
 * Голосовой ввод (SpeechRecognizer) и озвучивание ответов.
 * Озвучка: системный TextToSpeech либо облачный Google Cloud TTS (с откатом на системный при ошибке).
 * Каждый запуск озвучки получает номер поколения; остановка увеличивает его, и устаревшие
 * колбэки и ответы облака просто игнорируются. Все колбэки вызываются в главном потоке.
 */
class VoiceController(
    private val context: Context,
    private val onText: (String) -> Unit,
    private val onFail: (String) -> Unit,
    private val onNoSpeech: (String) -> Unit,
    private val onNotice: (String) -> Unit,
    private val onSpeakDone: () -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var player: MediaPlayer? = null

    /** Локализованный контекст для голосовых сообщений. */
    private val l10n by lazy { AppLocale.localizedContext(context) }
    private fun str(resId: Int): String = l10n.getString(resId)
    private fun str(resId: Int, vararg args: Any): String = l10n.getString(resId, *args)

    /** Текущее поколение озвучки. Увеличивается при каждой новой озвучке и при остановке. */
    private var generation = 0

    init {
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                tts?.language = Locale.getDefault()
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) = finishIfCurrent(utteranceId)
                    override fun onError(utteranceId: String?) = finishIfCurrent(utteranceId)
                })
            }
        }
    }

    /** Сообщает о конце речи, только если это актуальная озвучка (не остановленная и не устаревшая). */
    private fun finishIfCurrent(utteranceId: String?) {
        if (utteranceId == "varkula-$generation") main.post { onSpeakDone() }
    }

    private fun finishGen(gen: Int) {
        if (gen == generation) main.post { onSpeakDone() }
    }

    fun listen() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onFail(str(R.string.speech_unavailable))
            return
        }
        stopSpeaking()
        val r = recognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also {
            it.setRecognitionListener(listener)
            recognizer = it
        }
        r.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            }
        )
    }

    fun stopListening() {
        recognizer?.stopListening()
    }

    /** Озвучивает текст выбранным движком. onSpeakDone вызывается по окончании (или сразу, если озвучка недоступна). */
    fun speak(text: String, engine: TtsEngine, apiKey: String) {
        // Убираем разметку Markdown, чтобы синтезатор не читал символы.
        val clean = text.replace(Regex("[*_#`>]"), "").trim()
        stopSpeaking()
        val gen = generation
        if (clean.isEmpty()) {
            finishGen(gen)
            return
        }
        if (engine == TtsEngine.GOOGLE_CLOUD && apiKey.isNotBlank()) {
            Thread {
                val result = runCatching { CloudTts.synthesize(clean, apiKey) }
                main.post {
                    // Остановку во время запроса уважаем: устаревший ответ не проигрываем.
                    if (gen != generation) return@post
                    result.onSuccess { playMp3(it, gen) }
                        .onFailure {
                            onNotice(str(R.string.tts_fallback))
                            speakDevice(clean, gen)
                        }
                }
            }.start()
        } else {
            speakDevice(clean, gen)
        }
    }

    private fun speakDevice(clean: String, gen: Int) {
        if (!ttsReady) {
            finishGen(gen)
            return
        }
        val result = tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "varkula-$gen")
        if (result == TextToSpeech.ERROR) finishGen(gen)
    }

    private fun playMp3(bytes: ByteArray, gen: Int) {
        try {
            val file = File(context.cacheDir, "reply.mp3")
            file.writeBytes(bytes)
            player?.release()
            player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(file.path)
                setOnCompletionListener { finishGen(gen) }
                setOnErrorListener { _, _, _ -> finishGen(gen); true }
                prepare()
                start()
            }
        } catch (e: Exception) {
            finishGen(gen)
        }
    }

    /** Останавливает озвучку (системную и облачную), включая запрос, который ещё в пути. Распознавание не трогает. */
    fun stopSpeaking() {
        generation++
        tts?.stop()
        player?.let {
            runCatching { it.stop() }
            it.release()
        }
        player = null
    }

    fun stop() {
        recognizer?.cancel()
        stopSpeaking()
    }

    fun release() {
        recognizer?.destroy()
        recognizer = null
        player?.release()
        player = null
        tts?.shutdown()
        tts = null
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onPartialResults(partialResults: Bundle?) {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onError(error: Int) {
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                    onNoSpeech(str(R.string.speech_retry))
                else -> onFail(str(R.string.speech_error, error))
            }
        }

        override fun onResults(results: Bundle?) {
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (!text.isNullOrBlank()) onText(text)
        }
    }
}
