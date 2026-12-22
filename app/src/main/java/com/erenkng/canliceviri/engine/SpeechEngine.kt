package com.erenkng.canliceviri.engine

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.erenkng.canliceviri.Language
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch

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

    /** Dil seçilince çağrılır: telefon bu dili kendi içinde tanıyabiliyor mu, önceden öğrenilir. */
    fun prepare(language: Language)

    /** Telefon bu dili kendi içinde, daha hızlı tanıyabilir ama konuşma paketi inmemiş. */
    fun canSpeedUp(language: Language): Boolean

    /** Konuşma paketini telefonun tanıma hizmetine indirtir. */
    fun speedUp(language: Language)
    fun close()
}

/**
 * Telefonun konuşma tanıma hizmetini en az bekleterek kullanır: dil telefondaysa sese internete gitmeden
 * bakar, sözcükleri kesinleşmeden gösterir, söz bitince hizmetin geciken sonucunu beklemez.
 * Yalnız ana iş parçacığında kullanılır.
 */
class AndroidSpeechEngine(private val context: Context) : SpeechEngine {
    /** Sesi yazıya dökebilecekler, denendikleri sırayla. */
    private enum class Ear { Phone, Usual, Google }

    private val packs = SpeechPacks(context)

    /** Bir dili tanımayan hizmet, uygulama kapanana kadar o dilde bir daha denenmez. */
    private val refused = mutableSetOf<Pair<Ear, Language>>()

    /** Telefonun içindeki tanıyıcının, ses geldiği hâlde art arda bir şey anlamadığı dinlemeler. */
    private var deaf = 0
    private var recognizer: SpeechRecognizer? = null
    private var kind: Ear? = null
    private var wrapUp: (() -> Unit)? = null

    override fun finish() {
        wrapUp?.invoke()
    }

    override fun prepare(language: Language) = packs.check(language, intent(language))
    override fun canSpeedUp(language: Language) = packs.missing(language) && (Ear.Phone to language) !in refused
    override fun speedUp(language: Language) = packs.download(language, intent(language))

    override fun close() {
        drop()
        packs.close()
    }

    private fun drop() {
        recognizer?.destroy()
        recognizer = null
        kind = null
    }

    private fun ears(language: Language) = buildList {
        if (packs.ready(language)) add(Ear.Phone)
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            add(Ear.Usual)
            // Samsung'un kendi tanıyıcısı az dil bilir; Google'ınki kuruluysa bir de onu dene.
            if (googleService() != null) add(Ear.Google)
        }
    }.let { all -> all.filter { (it to language) !in refused }.ifEmpty { all.takeLast(1) } }

    private fun create(ear: Ear) = when {
        ear == Ear.Phone && Build.VERSION.SDK_INT >= 31 -> SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        else -> SpeechRecognizer.createSpeechRecognizer(context, if (ear == Ear.Google) googleService() else null)
    }

    override fun listen(language: Language): Flow<SpeechEvent> = callbackFlow {
        val left = ArrayDeque(ears(language))
        if (left.isEmpty()) {
            trySend(SpeechEvent.Failed(SpeechFailure.Unavailable))
            close()
            awaitClose()
            return@callbackFlow
        }

        val began = SystemClock.elapsedRealtime()
        var firstWord = 0L
        var heard = ""
        var peak = 0f
        var loudAt = 0L
        var ended = false
        var over = false
        var pause: Job? = null
        var last: Job? = null

        fun done(event: SpeechEvent, healthy: Boolean) {
            if (over) return
            over = true
            val now = SystemClock.elapsedRealtime()
            Log.i(TAG, "Konuşma tanıma ($kind): ilk söz ${if (firstWord > 0) firstWord - began else -1} ms, toplam ${now - began} ms")
            // Kendiliğinden biten tanıyıcı açık kalır, sonraki söz baştan bağlanmayı beklemez.
            if (!healthy) drop()
            trySend(event)
            close()
        }

        /** Söz bitti; hizmet sonucu geciktirirse duyulanla yetinilir. */
        fun conclude() {
            ended = true
            last?.cancel()
            last = launch {
                delay(LAST_WORDS)
                if (heard.isNotEmpty()) done(SpeechEvent.Final(heard), healthy = false)
            }
        }

        fun stop() {
            if (over || ended) return
            recognizer?.stopListening()
            conclude()
        }

        /** Yeni sözcük gelmiyor ve ses de kesildiyse söz bitmiştir. */
        fun watchPause() {
            pause?.cancel()
            // Ses yüksekliğini bildirmeyen hizmette konuşanın sürdürüp sürdürmediği bilinemez.
            if (peak == 0f) return
            pause = launch {
                delay(PAUSE)
                while (SystemClock.elapsedRealtime() - loudAt < QUIET) delay(100)
                stop()
            }
        }

        fun start(ear: Ear, fresh: Boolean) {
            if (fresh || kind != ear) drop()
            val reused = recognizer != null
            val current = recognizer ?: create(ear).also {
                recognizer = it
                kind = ear
            }
            current.setRecognitionListener(object : RecognitionListener {
                override fun onRmsChanged(rmsdB: Float) {
                    if (over) return
                    val level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    peak = maxOf(peak, level)
                    if (level > maxOf(0.25f, peak / 2)) loudAt = SystemClock.elapsedRealtime()
                    trySend(SpeechEvent.Level(level))
                }

                override fun onPartialResults(results: Bundle?) {
                    if (over) return
                    val text = results.soFar() ?: return
                    if (text == heard) return
                    if (heard.isEmpty()) firstWord = SystemClock.elapsedRealtime()
                    heard = text
                    trySend(SpeechEvent.Partial(text))
                    if (ended) conclude() else watchPause()
                }

                override fun onEndOfSpeech() {
                    pause?.cancel()
                    if (!over && !ended) conclude()
                }

                override fun onResults(results: Bundle?) {
                    val text = results.text() ?: heard
                    deaf = 0
                    done(if (text.isNotEmpty()) SpeechEvent.Final(text) else SpeechEvent.Failed(SpeechFailure.Silence), healthy = true)
                }

                override fun onError(error: Int) {
                    if (over) return
                    val reason = failure(error)
                    if (heard.isEmpty() && !ended) {
                        // Açık tutulan bağlantı arada kopmuş olabilir; aynı hizmete bir kez baştan bağlan.
                        if (reused && error in BROKEN) return start(ear, fresh = true)
                        if (ear == Ear.Phone && reason == SpeechFailure.Silence && peak > 0.5f && ++deaf >= 2) refused += ear to language
                        val unable = reason == SpeechFailure.Language || ear == Ear.Phone && reason != SpeechFailure.Silence && reason != SpeechFailure.Permission
                        if (unable) {
                            refused += ear to language
                            left.removeFirstOrNull()?.let { return start(it, fresh = true) }
                        }
                    }
                    done(SpeechEvent.Failed(reason), healthy = reason == SpeechFailure.Silence)
                }

                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            current.startListening(intent(language))
        }

        // Yarıda bırakılan tanıyıcının geç gelen sonucu sonraki söze karışmasın.
        val interrupts = wrapUp != null
        val mine = { stop() }
        wrapUp = mine
        start(left.removeFirst(), fresh = interrupts)
        awaitClose {
            // Yerine yeni bir dinleme başladıysa tanıyıcı artık onundur.
            if (wrapUp === mine) {
                wrapUp = null
                if (!over) drop()
            }
            over = true
            packs.check(language, intent(language))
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

    /** Kesinleşen sözcükler ve arkasından gelen, daha değişebilecek olanlar. */
    private fun Bundle?.soFar(): String? {
        val sure = text().orEmpty()
        // Google'ın tanıyıcısı son sözcükleri burada, kesinleşmeden verir.
        val maybe = this?.getStringArrayList("android.speech.extra.UNSTABLE_TEXT")?.firstOrNull()?.trim().orEmpty()
        return when {
            maybe.isEmpty() || sure.endsWith(maybe) -> sure
            sure.isEmpty() || maybe.startsWith(sure) -> maybe
            else -> "$sure $maybe"
        }.takeIf(String::isNotEmpty)
    }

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

    private companion object {
        const val TAG = "CanliCeviri"
        const val PAUSE = 1000L
        const val QUIET = 700L
        const val LAST_WORDS = 1000L
        val BROKEN = setOf(SpeechRecognizer.ERROR_CLIENT, SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_SERVER_DISCONNECTED)
    }
}
