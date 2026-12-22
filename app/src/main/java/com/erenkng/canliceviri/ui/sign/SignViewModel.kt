package com.erenkng.canliceviri.ui.sign

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.erenkng.canliceviri.Language
import com.erenkng.canliceviri.data.Settings
import com.erenkng.canliceviri.data.SettingsStore
import com.erenkng.canliceviri.data.SignStore
import com.erenkng.canliceviri.engine.Translator
import com.erenkng.canliceviri.engine.sign.FaceReader
import com.erenkng.canliceviri.engine.sign.Guess
import com.erenkng.canliceviri.engine.sign.SignCutter
import com.erenkng.canliceviri.engine.sign.SignFrame
import com.erenkng.canliceviri.engine.sign.SignReader
import com.erenkng.canliceviri.engine.sign.SignShape
import com.erenkng.canliceviri.engine.sign.SignWord
import com.erenkng.canliceviri.engine.sign.TaughtReader
import com.erenkng.canliceviri.engine.sign.TaughtSign
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "CanliCeviri"

/** Kameranın o an gördüğü. */
enum class Sight { Opening, Nobody, Far, Ready, Signing, Broken }

/** @param text kelimenin senin dilindeki karşılığı */
data class SignedWord(val word: SignWord, val text: String)

const val LESSON_SAMPLES = 3

/**
 * Bir işaretin öğretilmesi: aynı işaret [LESSON_SAMPLES] kez gösterilir.
 * @param odd son gösterilen, öncekilere benzemediyse
 */
data class Lesson(val meaning: String, val samples: List<SignShape> = emptyList(), val odd: SignShape? = null) {
    val finished get() = samples.size >= LESSON_SAMPLES
    val unlike get() = odd != null
}

data class SignState(
    val sight: Sight = Sight.Opening,
    val words: List<SignedWord> = emptyList(),
    /** Kaşlarla soru soruldu. */
    val asking: Boolean = false,
    /** Cümle bitti; ekranda durur, yeni işaret yeni cümle başlatır. */
    val done: Boolean = false,
    /** Son işaretin öbür olası anlamları. */
    val options: List<SignWord> = emptyList(),
    /** Hiçbir anlamdan emin olunamadı: kelime yazılmadı, seçeneklerden birinin seçilmesi bekleniyor. */
    val unsure: Boolean = false,
    val past: List<String> = emptyList(),
    val taught: List<TaughtSign> = emptyList(),
    val lesson: Lesson? = null,
    val language: Language = Language.Turkish,
    /** Tanınan hazır işaret sayısı; kapalıysa sıfır. */
    val known: Int = 0,
) {
    val sentence: String
        get() {
            val text = words.joinToString(" ") { it.text }
            if (text.isEmpty()) return ""
            return text.replaceFirstChar { it.titlecase(Locale.forLanguageTag(language.tag)) } + if (asking) "?" else ""
        }
}

/** Kameradan gelen kareleri kelimelere, kelimeleri cümleye çevirir. */
class SignViewModel(
    frames: Flow<Result<SignFrame>>,
    private val signs: SignReader,
    private val store: SignStore,
    private val translator: Translator,
    settingsStore: SettingsStore,
    private val work: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val _state = MutableStateFlow(SignState())
    val state: StateFlow<SignState> = _state

    private val _frame = MutableStateFlow<SignFrame?>(null)

    /** Işığın düştüğü son kare. */
    val frame: StateFlow<SignFrame?> = _frame

    private val _said = Channel<String>(Channel.BUFFERED)

    /** Biten cümleler. */
    val said: Flow<String> = _said.receiveAsFlow()

    /** Hazır gelen işaret sayısı; ayarı kapalı olsa da değişmez. */
    val ready get() = signs.size

    /** Ellerin hareketi, 0 ile 1 arası; ses gibi ışığı kabartır. */
    val motion get() = (cutter.speed / 5f).coerceIn(0f, 1f)

    private val cutter = SignCutter()
    private val face = FaceReader()
    private val taught = TaughtReader { _state.value.taught }
    private val cut = Channel<List<SignFrame>>(Channel.UNLIMITED)
    /** Okunana kadar boş; hazır işaretler kapalıysa modelleri boşuna açılmasın. */
    private var settings: Settings? = null
    private var seen = 0L
    private var near = 0L
    private var busy = 0L
    private var reading = 0
    private var watching = false

    init {
        viewModelScope.launch {
            settingsStore.settings.collect { s ->
                if (s.signFront != settings?.signFront) {
                    // Öbür kamera başka birine bakar.
                    cutter.reset()
                    face.newFace()
                }
                settings = s
                _state.update { it.copy(language = s.mine, known = known()) }
                warm()
            }
        }
        viewModelScope.launch { refresh() }
        viewModelScope.launch {
            frames.collect { found ->
                if (watching) found.onSuccess(::see).onFailure { broken() }
            }
        }
        viewModelScope.launch {
            for (sign in cut) {
                if (_state.value.lesson != null) learn(sign) else accept(withContext(work) { read(sign) }, sign.first().time)
                reading--
            }
        }
    }

    // Kamera

    /** Bölümden çıkınca ya da cevap verirken kamera başka yere bakar; o sırada görülenler işaret sayılmaz. */
    fun watch(on: Boolean) {
        if (watching == on) return
        watching = on
        cutter.reset()
        _frame.value = null
        if (!on) finish()
        _state.update { it.copy(sight = if (it.sight == Sight.Broken) it.sight else Sight.Opening, known = known()) }
        warm()
    }

    private fun known() = if (settings?.signAsl == true) signs.size else 0

    /** Hazır işaretlerin modeli, bölüm açılır açılmaz arka planda açılır. Açılmazsa hazır işaret yok sayılır. */
    private fun warm() {
        if (watching && _state.value.known > 0) viewModelScope.launch(work) {
            try {
                signs.warm()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "İşaret modeli açılamadı", e)
                _state.update { it.copy(known = 0) }
            }
        }
    }

    fun broken() {
        _frame.value = null
        _state.update { it.copy(sight = Sight.Broken) }
    }

    private fun see(frame: SignFrame) {
        _frame.value = frame
        val sign = cutter.add(frame)
        val signing = cutter.going.isNotEmpty()
        face.add(frame, signing)
        if (frame.sees(SignFrame.NOSE) || frame.sees(SignFrame.LEFT_SHOULDER)) {
            seen = frame.time
            if (!frame.far) near = frame.time
        }
        if (signing || sign != null || reading > 0) busy = frame.time
        if (signing && _state.value.done) nextSentence()
        val sight = when {
            signing -> Sight.Signing
            frame.time - seen > NOBODY -> Sight.Nobody
            frame.time - near > NOBODY -> Sight.Far
            else -> Sight.Ready
        }
        _state.update { it.copy(sight = sight, asking = if (it.done) it.asking else face.asking && it.words.isNotEmpty()) }
        if (sign != null) {
            reading++
            cut.trySend(sign)
        }
        if (frame.time - busy > SENTENCE_GAP) finish()
    }

    // Cümle

    private suspend fun read(sign: List<SignFrame>): List<Guess> {
        val mine = taught.read(sign)
        // Kendi öğrettiğin işaret, hazır olandan önce gelir.
        if (_state.value.known == 0 || mine.any { it.chance >= LIKELY }) return mine
        return mine + try {
            signs.read(sign)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "İşaret okunamadı", e)
            emptyList()
        }
    }

    private suspend fun accept(guesses: List<Guess>, start: Long) {
        val likely = guesses.filter { it.chance >= POSSIBLE }.sortedByDescending { it.chance }
        if (likely.isNotEmpty()) face.signed(start)
        val sure = likely.firstOrNull()?.takeIf { it.chance >= SURE }
        val others = likely.filter { it != sure }.take(3).map { it.word }
        if (sure == null) {
            if (others.isNotEmpty()) _state.update { it.copy(options = others, unsure = true) }
            return
        }
        val word = SignedWord(sure.word, sure.word.inMine())
        _state.update { it.copy(words = it.words + word, options = others, unsure = false) }
    }

    /** Emin olunamayan işaretin anlamını sen seçersin; yazılmış son kelimeyi de böyle değiştirirsin. */
    fun choose(word: SignWord) {
        viewModelScope.launch {
            val chosen = SignedWord(word, word.inMine())
            _state.update { s ->
                val before = s.words.lastOrNull()?.word
                if (s.unsure || before == null) s.copy(words = s.words + chosen, options = emptyList(), unsure = false)
                else s.copy(words = s.words.dropLast(1) + chosen, options = s.options.map { if (it == word) before else it })
            }
        }
    }

    /** Son kelimeyi siler; kelime yoksa ekrandaki seçenekleri. */
    fun erase() = _state.update { s ->
        val words = if (s.unsure) s.words else s.words.dropLast(1)
        s.copy(words = words, asking = s.asking && words.isNotEmpty(), options = emptyList(), unsure = false)
    }

    private fun finish() {
        val s = _state.value
        if (s.done || s.words.isEmpty()) return
        val last = if (face.refusing) s.copy(words = s.words + s.not()) else s
        _state.value = last.copy(done = true)
        _said.trySend(last.sentence)
    }

    private fun SignState.not() = SignWord("yüz:değil", "değil", "not").let { SignedWord(it, it.title(language)) }

    private fun nextSentence() {
        face.nextSentence()
        _state.update {
            it.copy(
                words = emptyList(), asking = false, done = false, options = emptyList(), unsure = false,
                past = if (it.words.isEmpty()) it.past else (it.past + it.sentence).takeLast(20),
            )
        }
    }

    private suspend fun SignWord.inMine(): String {
        val mine = _state.value.language
        if (english == null || mine == Language.Turkish || mine == Language.English) return title(mine)
        return try {
            translator.translate(english, Language.English, mine).ifBlank { english }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "İşaretin anlamı çevrilemedi", e)
            english
        }
    }

    // Öğretme

    fun teach(meaning: String) {
        val clean = meaning.trim()
        if (clean.isEmpty()) return
        finish()
        cutter.reset()
        _state.update { it.copy(lesson = Lesson(clean)) }
    }

    fun endLesson() {
        cutter.reset()
        _state.update { it.copy(lesson = null) }
    }

    private suspend fun learn(sign: List<SignFrame>) {
        val shape = withContext(work) { SignShape.of(sign) }
        val lesson = _state.value.lesson ?: return
        if (lesson.finished) return
        fun like(other: SignShape) = TaughtReader.distance(other, shape) <= TaughtReader.LIMIT
        val next = when {
            lesson.samples.all(::like) -> lesson.copy(samples = lesson.samples + shape, odd = null)
            // Son ikisi birbirine benziyorsa hatalı olan ilkiydi: telefona uzanan elin geri çekilmesi gibi.
            lesson.samples.size == 1 && lesson.odd?.let(::like) == true -> Lesson(lesson.meaning, listOf(lesson.odd, shape))
            // Öncekilere benzemeyen örnek öğretmez, karıştırır.
            else -> lesson.copy(odd = shape)
        }
        _state.update { if (it.lesson == lesson) it.copy(lesson = next) else it }
        if (next.finished) {
            store.teach(TaughtSign(next.meaning, next.samples))
            refresh()
        }
    }

    fun forget(meaning: String) {
        viewModelScope.launch {
            store.forget(meaning)
            refresh()
        }
    }

    private suspend fun refresh() {
        val all = store.all()
        _state.update { it.copy(taught = all) }
    }

    override fun onCleared() {
        signs.close()
        translator.close()
    }

    private companion object {
        /** Bundan emin olunan anlam yazılır. Gerçek ASL kayıtlarında böyle yazılanların yüzde 96'sı doğru. */
        const val SURE = 0.5f

        /** Öğretilen işarete bu kadar benziyorsa hazır işaretlere bakılmaz. */
        const val LIKELY = 0.25f
        const val POSSIBLE = 0.1f
        const val SENTENCE_GAP = 1800L
        const val NOBODY = 700L
    }
}
