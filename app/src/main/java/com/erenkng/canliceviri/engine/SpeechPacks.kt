package com.erenkng.canliceviri.engine

import android.content.Context
import android.content.Intent
import android.os.Build
import android.speech.ModelDownloadListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.annotation.RequiresApi
import com.erenkng.canliceviri.Language

/** Telefonun kendi içinde tanıyabildiği diller. Android 13'ten önce sorulamaz, hepsi yok sayılır. */
class SpeechPacks(private val context: Context) {
    private enum class Pack { Asking, Ready, Missing, None }

    private val packs = mutableMapOf<Language, Pack>()
    private val busy = mutableSetOf<SpeechRecognizer>()

    fun ready(language: Language) = packs[language] == Pack.Ready
    fun missing(language: Language) = packs[language] == Pack.Missing

    /** Dil daha sorulmadıysa ya da paketi eksikse telefona sorar; yanıt sonraki dinlemede kullanılır. */
    fun check(language: Language, intent: Intent) {
        if (Build.VERSION.SDK_INT < 33 || packs[language].let { it != null && it != Pack.Missing }) return
        if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) return
        if (packs[language] == null) packs[language] = Pack.Asking
        ask(language, intent)
    }

    fun download(language: Language, intent: Intent) {
        if (Build.VERSION.SDK_INT < 33) return
        val recognizer = open()
        if (Build.VERSION.SDK_INT >= 34) follow(recognizer, language, intent) else recognizer.triggerModelDownload(intent)
    }

    fun close() {
        busy.forEach(SpeechRecognizer::destroy)
        busy.clear()
    }

    @RequiresApi(33)
    private fun open() = SpeechRecognizer.createOnDeviceSpeechRecognizer(context).also { busy += it }

    private fun release(recognizer: SpeechRecognizer) {
        if (busy.remove(recognizer)) recognizer.destroy()
    }

    @RequiresApi(33)
    private fun ask(language: Language, intent: Intent) {
        val recognizer = open()
        recognizer.checkRecognitionSupport(intent, context.mainExecutor, object : RecognitionSupportCallback {
            override fun onSupportResult(support: RecognitionSupport) {
                fun List<String>.has() = any { it.equals(language.tag, ignoreCase = true) }
                packs[language] = when {
                    support.installedOnDeviceLanguages.has() -> Pack.Ready
                    support.supportedOnDeviceLanguages.has() || support.pendingOnDeviceLanguages.has() -> Pack.Missing
                    else -> Pack.None
                }
                Log.i(TAG, "Telefonda konuşma tanıma, ${language.tag}: ${packs[language]}")
                release(recognizer)
            }

            override fun onError(error: Int) {
                Log.i(TAG, "Telefonda konuşma tanıma sorulamadı, ${language.tag}: $error")
                packs[language] = Pack.None
                release(recognizer)
            }
        })
    }

    @RequiresApi(34)
    private fun follow(recognizer: SpeechRecognizer, language: Language, intent: Intent) {
        recognizer.triggerModelDownload(intent, context.mainExecutor, object : ModelDownloadListener {
            override fun onProgress(completedPercent: Int) = Unit
            override fun onScheduled() = release(recognizer)
            override fun onSuccess() {
                packs[language] = Pack.Ready
                release(recognizer)
            }

            override fun onError(error: Int) {
                Log.w(TAG, "${language.tag} konuşma paketi inmedi: $error")
                release(recognizer)
            }
        })
    }

    private companion object {
        const val TAG = "CanliCeviri"
    }
}
