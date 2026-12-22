package com.erenkng.canliceviri.engine

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.erenkng.canliceviri.Language
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn

enum class SpeechFailure { Unavailable, Network, Language, Permission, Silence, Other }

sealed interface SpeechEvent {
    /** Ses yüksekliği, 0 ile 1 arası. */
    data class Level(val value: Float) : SpeechEvent
    data class Partial(val text: String) : SpeechEvent
    data class Final(val text: String) : SpeechEvent
    data class Failed(val reason: SpeechFailure) : SpeechEvent
}

interface SpeechEngine {
    /** Tek bir sözü dinler. [SpeechEvent.Final] ya da [SpeechEvent.Failed] ile biter. */
    fun listen(language: Language): Flow<SpeechEvent>

    /** Dinlemeyi keser ama o ana kadar duyulanı sonuçlandırır. */
    fun finish()
}

class AndroidSpeechEngine(private val context: Context) : SpeechEngine {
    private var active: SpeechRecognizer? = null

    override fun finish() {
        active?.stopListening()
    }

    override fun listen(language: Language): Flow<SpeechEvent> = callbackFlow {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            trySend(SpeechEvent.Failed(SpeechFailure.Unavailable))
            close()
            awaitClose()
            return@callbackFlow
        }

        fun start(service: ComponentName?) {
            active?.destroy()
            val recognizer = SpeechRecognizer.createSpeechRecognizer(context, service)
            active = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onRmsChanged(rmsdB: Float) {
                    trySend(SpeechEvent.Level(((rmsdB + 2f) / 12f).coerceIn(0f, 1f)))
                }

                override fun onPartialResults(results: Bundle?) {
                    results.text()?.let { trySend(SpeechEvent.Partial(it)) }
                }

                override fun onResults(results: Bundle?) {
                    val text = results.text()
                    trySend(if (text != null) SpeechEvent.Final(text) else SpeechEvent.Failed(SpeechFailure.Silence))
                    close()
                }

                override fun onError(error: Int) {
                    val reason = failure(error)
                    // Samsung'un kendi tanıyıcısı az dil bilir; Google'ınki kuruluysa bir de onu dene.
                    val google = googleService()
                    if (reason == SpeechFailure.Language && service == null && google != null) {
                        start(google)
                        return
                    }
                    trySend(SpeechEvent.Failed(reason))
                    close()
                }

                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            recognizer.startListening(intent(language))
        }

        start(null)
        awaitClose {
            active?.destroy()
            active = null
        }
    }.flowOn(Dispatchers.Main.immediate)

    private fun intent(language: Language) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.tag)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language.tag)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        if (Build.VERSION.SDK_INT >= 33) {
            // Noktalama, çevirinin cümleyi doğru bölmesine yardım eder.
            putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_LATENCY)
        }
    }

    private fun googleService(): ComponentName? = context.packageManager
        .queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
        .map { it.serviceInfo }
        .firstOrNull { it.packageName == "com.google.android.googlequicksearchbox" }
        ?.let { ComponentName(it.packageName, it.name) }

    private fun Bundle?.text() =
        this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()?.takeIf(String::isNotEmpty)

    private fun failure(error: Int) = when (error) {
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> SpeechFailure.Silence
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
        SpeechRecognizer.ERROR_SERVER, SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> SpeechFailure.Network
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> SpeechFailure.Language
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> SpeechFailure.Permission
        else -> SpeechFailure.Other
    }
}
