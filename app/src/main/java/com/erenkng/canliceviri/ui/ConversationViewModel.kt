package com.erenkng.canliceviri.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.erenkng.canliceviri.Conversation
import com.erenkng.canliceviri.Direction
import com.erenkng.canliceviri.Language
import com.erenkng.canliceviri.Live
import com.erenkng.canliceviri.Mode
import com.erenkng.canliceviri.Notice
import com.erenkng.canliceviri.Pack
import com.erenkng.canliceviri.Phrase
import com.erenkng.canliceviri.Side
import com.erenkng.canliceviri.Turn
import com.erenkng.canliceviri.data.HistoryStore
import com.erenkng.canliceviri.data.PhraseStore
import com.erenkng.canliceviri.data.Settings
import com.erenkng.canliceviri.data.SettingsStore
import com.erenkng.canliceviri.engine.LanguageSpotter
import com.erenkng.canliceviri.engine.SpeechEngine
import com.erenkng.canliceviri.engine.SpeechEvent
import com.erenkng.canliceviri.engine.SpeechFailure
import com.erenkng.canliceviri.engine.Translator
import com.erenkng.canliceviri.engine.Voice
import com.erenkng.canliceviri.engine.confident
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "CanliCeviri"

class ConversationViewModel(
    private val translator: Translator,
    private val spotter: LanguageSpotter,
    private val speech: SpeechEngine,
    private val voice: Voice,
    private val history: HistoryStore,
    private val phraseStore: PhraseStore,
    private val store: SettingsStore,
    private val now: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    private val _state = MutableStateFlow(Conversation())
    val state: StateFlow<Conversation> = _state

    /** Her saniye defalarca değişir; ekranı baştan çizdirmesin diye ayrı durur. */
    private val _level = MutableStateFlow(0f)
    val level: StateFlow<Float> = _level

    /** İlk okuma bitene kadar null; açılışta yanlış tema görünmesin diye. */
    val settings: StateFlow<Settings?> = store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _visiting = MutableStateFlow(false)

    /** Başka uygulamadan metinle gelindi; çeviriyi bekleyen kişinin önüne tanıtım çıkmaz. */
    val visiting: StateFlow<Boolean> = _visiting

    private val _past = MutableStateFlow<List<Turn>>(emptyList())
    val past: StateFlow<List<Turn>> = _past

    private val _phrases = MutableStateFlow<List<Phrase>>(emptyList())
    val phrases: StateFlow<List<Phrase>> = _phrases

    private data class Heard(val text: String, val from: Language, val to: Language)

    private val heard = MutableStateFlow<Heard?>(null)

    /** Aynı istek yinelenebilir: paket inince aynı yazı bir daha çevrilir. */
    private val draft = MutableSharedFlow<Heard>(replay = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Dikte edilirken yazı hiç durulmaz; beklemek çeviriyi söz bitene kadar geciktirirdi. */
    private val settled = MutableSharedFlow<Heard>(replay = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private var listenJob: Job? = null
    private var spotJob: Job? = null
    private var phraseJob: Job? = null

    private var beforeSign = Mode.entries.first()

    /** Aynı yazı art arda gösterilince geçmişe bir kez girsin diye. */
    private var kept: Turn? = null
    private var unsavedId = -1L

    init {
        viewModelScope.launch {
            store.settings.collect { s ->
                _state.update { it.copy(mine = s.mine, theirs = s.theirs) }
                speech.prepare(s.mine)
                speech.prepare(s.theirs)
                translateDraft()
            }
        }
        viewModelScope.launch { refreshPacks() }
        viewModelScope.launch {
            // Yetişemeyen ara sonuçlar atlanır, elindeki çeviri yarıda kesilmez.
            heard.filterNotNull().conflate().collect { h ->
                val text = tryTranslate(h.text, h.from, h.to) ?: return@collect
                _state.update { s ->
                    if (heard.value == null || s.live == null) s else s.copy(live = s.live.copy(translated = text))
                }
            }
        }
        viewModelScope.launch {
            draft.collectLatest { d ->
                if (d.text.isBlank()) {
                    _state.update { it.copy(draftTranslation = "") }
                    return@collectLatest
                }
                if (_state.value.listening == null) delay(220)
                settled.tryEmit(d)
            }
        }
        viewModelScope.launch {
            // Yarıda kesilmez: hızlı konuşurken de her çeviri ekrana gelir, arada kalanlar atlanır.
            settled.conflate().collect { d ->
                val text = tryTranslate(d.text, d.from, d.to) ?: return@collect
                _state.update { if (it.draft.isBlank() || it.writeFrom != d.from || it.writeTo != d.to) it else it.copy(draftTranslation = text) }
            }
        }
    }

    // Konuşma

    fun toggleListening(side: Side) {
        val current = _state.value.listening
        if (current == side) {
            if (_state.value.mode == Mode.Listen) stopListening() else speech.finish()
            return
        }
        stopListening()
        voice.stop()
        val s = _state.value
        s.missingPack?.let { missing ->
            notify(Notice.PackFirst(missing))
            return
        }
        val from = s.language(side)
        val to = s.language(side.other)
        val continuous = s.mode == Mode.Listen
        if (s.mode == Mode.Write) {
            dictate(side, s.writeFrom)
            return
        }
        if (s.mode == Mode.Sign) {
            reply(s.mine)
            return
        }
        _state.update { it.copy(listening = side, live = Live(side), notice = null) }
        listenJob = viewModelScope.launch {
            var failures = 0
            do {
                val failed = hearOnce(side, from, to, continuous)
                failures = if (failed) failures + 1 else 0
                if (failed) delay(400L * failures)
            } while (continuous && failures < 3 && _state.value.listening == side)
            endListening()
            offerFasterSpeech(from)
        }
    }

    /** Telefon bu dili kendi içinde de tanıyabiliyorsa, ilk sözden sonra bir kez önerilir. */
    private fun offerFasterSpeech(language: Language) {
        val offered = settings.value?.speechOffered ?: return
        if (language in offered || _state.value.notice != null || !speech.canSpeedUp(language)) return
        notify(Notice.FasterSpeech(language))
        change { it.copy(speechOffered = it.speechOffered + language) }
    }

    fun speedUpSpeech(language: Language) = speech.speedUp(language)

    /** Çevir bölümünde söylenenler yazı alanına eklenir. */
    private fun dictate(side: Side, language: Language) {
        val before = _state.value.draft.trimEnd().let { if (it.isEmpty()) "" else "$it " }
        _state.update { it.copy(listening = side, notice = null) }
        listenJob = viewModelScope.launch {
            speech.listen(language).collect { event ->
                when (event) {
                    is SpeechEvent.Level -> _level.value = event.value
                    is SpeechEvent.Partial -> setDraft(before + event.text)
                    is SpeechEvent.Final -> setDraft(before + event.text)
                    is SpeechEvent.Failed -> if (_state.value.draft.trimEnd() == before.trimEnd()) notify(notice(event.reason, language))
                }
            }
            endListening()
            offerFasterSpeech(language)
        }
    }

    /** İşaret edene konuşarak cevap: söylediğin çevrilmeden, o okusun diye büyük yazılır. */
    private fun reply(language: Language) {
        _state.update { it.copy(listening = Side.Mine, reply = "", notice = null) }
        listenJob = viewModelScope.launch {
            speech.listen(language).collect { event ->
                when (event) {
                    is SpeechEvent.Level -> _level.value = event.value
                    is SpeechEvent.Partial -> _state.update { it.copy(reply = event.text) }
                    is SpeechEvent.Final -> _state.update { it.copy(reply = event.text) }
                    is SpeechEvent.Failed -> if (_state.value.reply.isNullOrBlank()) notify(notice(event.reason, language))
                }
            }
            _state.value.reply?.takeIf { it.isNotBlank() }?.let { keepAsIs(Side.Mine, it, language) }
            endListening()
            offerFasterSpeech(language)
        }
    }

    fun closeReply() {
        stopListening()
        _state.update { it.copy(reply = null) }
    }

    /** Biten işaret cümlesi: geçmişe girer, istenirse okunur. */
    fun signed(sentence: String) {
        val language = _state.value.mine
        viewModelScope.launch { keepAsIs(Side.Theirs, sentence, language) }
        if (settings.value?.autoSpeak == true) speak(sentence, language)
    }

    private suspend fun keepAsIs(speaker: Side, text: String, language: Language) =
        history.add(Turn(unsavedId--, now(), speaker, language, language, text, text))

    fun stopListening() {
        listenJob?.cancel()
        listenJob = null
        // Sürekli dinlemede yarım kalan söz kaybolmasın.
        val s = _state.value
        val live = s.live
        if (s.mode == Mode.Listen && live != null && live.source.isNotBlank()) {
            val from = s.language(live.speaker)
            val to = s.language(live.speaker.other)
            viewModelScope.launch { commit(live.speaker, live.source, from, to, speak = false) }
        }
        endListening()
    }

    private fun endListening() {
        heard.value = null
        _level.value = 0f
        _state.update { it.copy(listening = null, live = null) }
    }

    /** Bir söz dinler. Tekrar denemeye değer bir hata olduysa true döner. */
    private suspend fun hearOnce(side: Side, from: Language, to: Language, continuous: Boolean): Boolean {
        var last = ""
        var failure: SpeechFailure? = null
        speech.listen(from).collect { event ->
            when (event) {
                is SpeechEvent.Level -> _level.value = event.value
                is SpeechEvent.Partial -> {
                    last = event.text
                    _state.update { it.copy(live = (it.live ?: Live(side)).copy(source = event.text)) }
                    heard.value = Heard(event.text, from, to)
                }
                is SpeechEvent.Final -> last = event.text
                is SpeechEvent.Failed -> failure = event.reason
            }
        }
        _level.value = 0f
        if (last.isNotBlank()) {
            heard.value = null
            commit(side, last, from, to, speak = !continuous && settings.value?.autoSpeak == true)
            return false
        }
        val reason = failure ?: return false
        if (continuous && reason == SpeechFailure.Silence) return false
        notify(notice(reason, from))
        val retry = reason == SpeechFailure.Network || reason == SpeechFailure.Other
        if (!retry) _state.update { it.copy(listening = null) }
        return retry
    }

    private fun notice(reason: SpeechFailure, language: Language) = when (reason) {
        SpeechFailure.Unavailable -> Notice.NoRecognizer
        SpeechFailure.Network -> Notice.SpeechNetwork
        SpeechFailure.Language -> Notice.SpeechLanguage(language)
        SpeechFailure.Permission -> Notice.MicDenied
        SpeechFailure.Silence -> Notice.NothingHeard
        SpeechFailure.Other -> Notice.SpeechFailed
    }

    private suspend fun commit(side: Side, source: String, from: Language, to: Language, speak: Boolean) {
        val translated = tryTranslate(source, from, to)
        if (translated == null) {
            notify(Notice.TranslateFailed)
            return
        }
        val turn = history.add(Turn(unsavedId--, now(), side, from, to, source, translated))
        kept = null
        _state.update { it.copy(turns = it.turns + turn, live = if (it.live?.speaker == side) Live(side) else it.live) }
        if (speak) speak(translated, to)
    }

    fun speak(text: String, language: Language) {
        if (text.isBlank()) return
        viewModelScope.launch {
            if (!voice.speak(text, language)) notify(Notice.NoVoice(language))
        }
    }

    // Yazarak çeviri

    fun write(text: String) {
        // Klavyenin kendi yapıştırması da buradan gelir: bir anda birden çok söz eklendiyse dilini tanı.
        val added = text.length - _state.value.draft.length
        if (added >= 12 && text.trim().any(Char::isWhitespace)) paste(text) else setDraft(text)
    }

    private fun setDraft(text: String) {
        _state.update { s ->
            // Tanınan dil o metin içindi; yazı silinince kendi dillerine dön.
            if (text.isEmpty() && s.direction?.spotted == true) s.copy(draft = text, direction = null) else s.copy(draft = text)
        }
        translateDraft()
    }

    /** Metni yazı alanına koyar ve dilini tanıyıp çevirinin yönünü ona göre kurar. */
    fun paste(text: String) {
        spotJob?.cancel()
        _state.update { it.copy(draft = text) }
        spotJob = viewModelScope.launch {
            // Paylaşımla açılışta dil tercihleri henüz okunmamış olabilir.
            if (settings.value == null) store.settings.first().let { saved ->
                _state.update { it.copy(mine = saved.mine, theirs = saved.theirs) }
            }
            val guesses = try {
                spotter.spot(text)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Dil tanınamadı", e)
                emptyMap()
            }
            _state.update { s ->
                val language = guesses.confident(s.writeFrom)
                if (s.draft != text || language == null || language == s.writeFrom) return@update s
                val to = when {
                    language != s.mine -> s.mine
                    s.writeTo != s.mine -> s.writeTo
                    else -> s.theirs
                }
                s.copy(direction = Direction(language, to, spotted = true), draftTranslation = "")
            }
            translateDraft()
        }
    }

    /** Seçilen ya da paylaşılan metni Çevir bölümünde açar. */
    fun open(text: String) {
        _visiting.value = true
        setMode(Mode.Write)
        paste(text.trim())
    }

    /** Simgenin kısayolu işaret bölümünü açtı; karşındaki beklerken tanıtım çıkmaz. */
    fun openSign() {
        _visiting.value = true
        setMode(Mode.Sign)
    }

    /** Uygulama kendi simgesinden açıldı. */
    fun enter() { _visiting.value = false }

    fun finishWelcome() = change { it.copy(welcomed = true) }

    fun replayWelcome() {
        stopListening()
        setMode(Mode.entries.first())
        enter()
        change { it.copy(welcomed = false) }
    }

    private fun translateDraft() {
        val s = _state.value
        draft.tryEmit(Heard(s.draft, s.writeFrom, s.writeTo))
    }

    /** Yazılanı konuşmaya ve geçmişe ekler, çevirisiyle döner. */
    suspend fun keepDraft(): Turn? {
        val s = _state.value
        val source = s.draft.trim()
        if (source.isEmpty()) return null
        s.missingPack?.let {
            notify(Notice.PackFirst(it))
            return null
        }
        val translated = tryTranslate(source, s.writeFrom, s.writeTo)
        if (translated == null) {
            notify(Notice.TranslateFailed)
            return null
        }
        _state.update { if (it.draft.trim() == source) it.copy(draftTranslation = translated) else it }
        return record(source, translated, s.writeFrom, s.writeTo)
    }

    private suspend fun record(source: String, translated: String, from: Language, to: Language): Turn {
        kept?.let { if (it.source == source && it.translated == translated && it.from == from && it.to == to) return it }
        val s = _state.value
        val turn = history.add(Turn(unsavedId--, now(), if (from == s.theirs) Side.Theirs else Side.Mine, from, to, source, translated))
        kept = turn
        // Konuşmanın dillerinde değilse yalnızca geçmişe girer; karşındaki okuyamayacağı bir balon görmesin.
        if (setOf(from, to) == setOf(s.mine, s.theirs)) _state.update { it.copy(turns = it.turns + turn) }
        return turn
    }

    fun swapWriting() {
        stopListening()
        spotJob?.cancel()
        _state.update { s ->
            s.copy(
                // Metin de yer değiştirir: çeviri, yeni kaynak olur.
                draft = s.draftTranslation.ifBlank { s.draft },
                draftTranslation = "",
                direction = Direction(s.writeTo, s.writeFrom),
            )
        }
        translateDraft()
    }

    /** Çevir bölümünün kaynak ya da hedef dilini seçer. */
    fun setWriteLanguage(source: Boolean, language: Language) {
        stopListening()
        spotJob?.cancel()
        val s = _state.value
        val (from, to) = when {
            language == (if (source) s.writeTo else s.writeFrom) -> s.writeTo to s.writeFrom
            source -> language to s.writeTo
            else -> s.writeFrom to language
        }
        // Elle seçilen yabancı dil kalıcıdır, konuşma da onunla sürer.
        val theirs = when (s.mine) {
            from -> to
            to -> from
            else -> s.theirs
        }
        _state.update { it.copy(theirs = theirs, direction = Direction(from, to), draftTranslation = "") }
        translateDraft()
        if (theirs != s.theirs) change { it.copy(theirs = theirs) }
    }

    // Hazır cümleler

    /** Cümleleri okur ve eksik çevirilerini tamamlayıp saklar; paket sonra silinse de cümle açılır. */
    fun loadPhrases() {
        phraseJob?.cancel()
        phraseJob = viewModelScope.launch {
            _phrases.value = phraseStore.all()
            _phrases.value.forEach { phraseIn(it, _state.value.phraseTarget(it.from)) }
        }
    }

    private suspend fun phraseIn(phrase: Phrase, to: Language): String? {
        phrase.translations[to]?.let { return it }
        val s = _state.value
        if (s.pack(phrase.from) != Pack.Ready || s.pack(to) != Pack.Ready) return null
        val text = tryTranslate(phrase.text, phrase.from, to) ?: return null
        phraseStore.keepTranslation(phrase.id, to, text)
        _phrases.update { all -> all.map { if (it.id == phrase.id) it.copy(translations = it.translations + (to to text)) else it } }
        return text
    }

    fun addPhrase(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val from = _state.value.let { if (it.mode == Mode.Write && clean == it.draft.trim()) it.writeFrom else it.mine }
        viewModelScope.launch {
            phraseStore.add(clean, from)
            loadPhrases()
        }
    }

    fun deletePhrase(id: Long) {
        viewModelScope.launch {
            phraseStore.delete(id)
            loadPhrases()
        }
    }

    /** Cümleyi konuşmaya ekler, okur ve gösterilecek hâliyle döner. */
    suspend fun sayPhrase(phrase: Phrase): Turn? {
        val s = _state.value
        val to = s.phraseTarget(phrase.from)
        val text = phraseIn(phrase, to)
        if (text == null) {
            val missing = listOf(phrase.from, to).firstOrNull { s.pack(it) != Pack.Ready }
            notify(if (missing != null) Notice.PackFirst(missing) else Notice.TranslateFailed)
            return null
        }
        stopListening()
        if (settings.value?.autoSpeak == true) speak(text, to)
        return record(phrase.text, text, phrase.from, to)
    }

    // Diller ve paketler

    fun setMode(mode: Mode) {
        val old = _state.value.mode
        if (mode == old) return
        stopListening()
        if (mode == Mode.Sign) beforeSign = old
        _state.update { it.copy(mode = mode, reply = null) }
    }

    /** İşaret bölümünden, girilmeden önceki bölüme döner. */
    fun leaveSign() = setMode(beforeSign)

    fun setLanguage(side: Side, language: Language) {
        stopListening()
        val s = _state.value
        // Aynı dil iki tarafta olmaz: karşıdakinin dilini seçmek yer değiştirmektir.
        val (mine, theirs) = when {
            language == s.language(side.other) -> s.theirs to s.mine
            side == Side.Mine -> language to s.theirs
            else -> s.mine to language
        }
        _state.update { it.copy(mine = mine, theirs = theirs, direction = null) }
        translateDraft()
        change { it.copy(mine = mine, theirs = theirs) }
    }

    fun swapLanguages() = setLanguage(Side.Mine, _state.value.theirs)

    fun download(language: Language) {
        if (_state.value.pack(language) != Pack.Missing) return
        setPack(language, Pack.Downloading)
        viewModelScope.launch {
            try {
                translator.download(language)
                setPack(language, Pack.Ready)
                translateDraft()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "${language.code} paketi inmedi", e)
                setPack(language, Pack.Missing)
                notify(Notice.DownloadFailed(language))
            }
        }
    }

    fun deletePack(language: Language) {
        viewModelScope.launch {
            try {
                translator.delete(language)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Silinemediyse aşağıdaki tazeleme gerçek durumu gösterir.
            }
            refreshPacks()
        }
    }

    private suspend fun refreshPacks() {
        val ready = try {
            translator.downloaded()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "İnen paketler okunamadı", e)
            return
        }
        _state.update { s ->
            val downloading = s.packs.filterValues { it == Pack.Downloading }
            s.copy(packs = ready.associateWith { Pack.Ready } + downloading)
        }
    }

    private fun setPack(language: Language, pack: Pack) =
        _state.update { it.copy(packs = it.packs + (language to pack)) }

    // Ayarlar, geçmiş, bildirim

    fun change(change: (Settings) -> Settings) {
        viewModelScope.launch { store.update(change) }
    }

    fun loadHistory() {
        viewModelScope.launch { _past.value = history.all() }
    }

    fun deleteTurn(id: Long) {
        viewModelScope.launch {
            history.delete(id)
            kept = null
            _state.update { s -> s.copy(turns = s.turns.filterNot { it.id == id }) }
            _past.value = history.all()
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            history.clear()
            kept = null
            _state.update { it.copy(turns = emptyList()) }
            _past.value = emptyList()
        }
    }

    fun clearScreen() {
        kept = null
        _state.update { it.copy(turns = emptyList()) }
    }

    fun notify(notice: Notice) = _state.update { it.copy(notice = notice) }

    fun dismissNotice() = _state.update { it.copy(notice = null) }

    private suspend fun tryTranslate(text: String, from: Language, to: Language): String? = try {
        translator.translate(text, from, to).takeIf { it.isNotBlank() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "${from.code}-${to.code} çevrilemedi", e)
        null
    }

    override fun onCleared() {
        speech.close()
        voice.close()
        translator.close()
        spotter.close()
    }
}
