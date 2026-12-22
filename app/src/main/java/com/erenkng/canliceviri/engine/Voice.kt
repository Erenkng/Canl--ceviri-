package com.erenkng.canliceviri.engine

import android.content.Context
import android.speech.tts.TextToSpeech
import com.erenkng.canliceviri.Language
import java.util.Locale
import kotlinx.coroutines.CompletableDeferred

interface Voice {
    /** Okuyabildiyse true; telefonda o dilin sesi yoksa false. */
    suspend fun speak(text: String, language: Language): Boolean
    fun stop()
    fun close()
}

class AndroidVoice(private val context: Context) : Voice {
    private val ready = CompletableDeferred<Boolean>()

    // Ses motoru ilk okumada açılır; açılışı yavaşlatmaz.
    private val engine by lazy {
        TextToSpeech(context) { ready.complete(it == TextToSpeech.SUCCESS) }
    }

    override suspend fun speak(text: String, language: Language): Boolean {
        val tts = engine
        if (!ready.await()) return false
        val locale = Locale.forLanguageTag(language.tag)
        if (tts.isLanguageAvailable(locale) < TextToSpeech.LANG_AVAILABLE) return false
        tts.language = locale
        return tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "ceviri") == TextToSpeech.SUCCESS
    }

    override fun stop() {
        if (ready.isCompleted) engine.stop()
    }

    override fun close() {
        if (ready.isCompleted) engine.shutdown()
    }
}
