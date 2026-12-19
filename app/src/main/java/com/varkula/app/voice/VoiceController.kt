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
import com.varkula.app.model.TtsEngine
import java.io.File
import java.util.Locale

/** Начало сообщения об отсутствии распознанной речи; по нему голосовой режим перезапускает прослушивание. */
const val NO_SPEECH = "Речь не распознана"

/** Фаза голосового режима — показывается в оверлее. */
enum class VoicePhase { IDLE, LISTENING, THINKING, SPEAKING }

/**
 * Голосовой ввод (SpeechRecognizer) и озвучивание ответов.
 * Озвучка: системный TextToSpeech либо облачный Google Cloud TTS (с откатом на системный при ошибке).
 * Все колбэки вызываются в главном потоке.
 */
class VoiceController(
    private val context: Context,
    private val onText: (String) -> Unit,
    private val onFail: (String) -> Unit,
    private val onNotice: (String) -> Unit,
    private val onSpeakDone: () -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var player: MediaPlayer? = null

    init {
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                tts?.language = Locale.getDefault()
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        finishSpeech()
                    }

                    override fun onError(utteranceId: String?) {
                        finishSpeech()
                    }
                })
            }
        }
    }

    private fun finishSpeech() = main.post { onSpeakDone() }

    fun listen() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onFail("Распознавание речи недоступно на этом устройстве")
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
        if (clean.isEmpty()) {
            finishSpeech()
            return
        }
        if (engine == TtsEngine.GOOGLE_CLOUD && apiKey.isNotBlank()) {
            Thread {
                val result = runCatching { CloudTts.synthesize(clean, apiKey) }
                main.post {
                    result.onSuccess { playMp3(it) }
                        .onFailure {
                            onNotice("Google TTS недоступен, озвучиваю системным голосом")
                            speakDevice(clean)
                        }
                }
            }.start()
        } else {
            speakDevice(clean)
        }
    }

    private fun speakDevice(clean: String) {
        if (!ttsReady) {
            finishSpeech()
            return
        }
        val result = tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "varkula-reply")
        if (result == TextToSpeech.ERROR) finishSpeech()
    }

    private fun playMp3(bytes: ByteArray) {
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
                setOnCompletionListener { finishSpeech() }
                setOnErrorListener { _, _, _ -> finishSpeech(); true }
                prepare()
                start()
            }
        } catch (e: Exception) {
            finishSpeech()
        }
    }

    /** Останавливает озвучку (и системную, и облачную), не трогая распознавание. */
    fun stopSpeaking() {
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
                    onFail("$NO_SPEECH, попробуйте ещё раз")
                else -> onFail("Ошибка распознавания речи (код $error)")
            }
        }

        override fun onResults(results: Bundle?) {
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (!text.isNullOrBlank()) onText(text)
        }
    }
}
