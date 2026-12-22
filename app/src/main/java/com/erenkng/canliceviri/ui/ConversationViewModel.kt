package com.erenkng.canliceviri.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.erenkng.canliceviri.Conversation
import com.erenkng.canliceviri.Language
import com.erenkng.canliceviri.Live
import com.erenkng.canliceviri.Mode
import com.erenkng.canliceviri.Notice
import com.erenkng.canliceviri.Pack
import com.erenkng.canliceviri.Side
import com.erenkng.canliceviri.Turn
import com.erenkng.canliceviri.data.HistoryStore
import com.erenkng.canliceviri.data.Settings
import com.erenkng.canliceviri.data.SettingsStore
import com.erenkng.canliceviri.engine.SpeechEngine
import com.erenkng.canliceviri.engine.SpeechEvent
import com.erenkng.canliceviri.engine.SpeechFailure
import com.erenkng.canliceviri.engine.Translator
import com.erenkng.canliceviri.engine.Voice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ConversationViewModel(
    private val translator: Translator,
    private val speech: SpeechEngine,
    private val voice: Voice,
    private val history: HistoryStore,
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

    private val _past = MutableStateFlow<List<Turn>>(emptyList())
    val past: StateFlow<List<Turn>> = _past

    private data class Heard(val text: String, val from: Language, val to: Language)

    private val heard = MutableStateFlow<Heard?>(null)
    private val draft = MutableStateFlow<Heard?>(null)
    private var listenJob: Job? = null
    private var unsavedId = -1L

    init {
        viewModelScope.launch {
            store.settings.collect { s -> _state.update { it.copy(mine = s.mine, theirs = s.theirs) } }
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
                if (d == null || d.text.isBlank()) {
                    _state.update { it.copy(draftTranslation = "") }
                    return@collectLatest
                }
                delay(220)
                val text = tryTranslate(d.text, d.from, d.to) ?: return@collectLatest
                _state.update { it.copy(draftTranslation = text) }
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
            dictate(side, from)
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
        }
    }

    /** Çevir bölümünde söylenenler yazı alanına eklenir. */
    private fun dictate(side: Side, language: Language) {
        val before = _state.value.draft.trimEnd().let { if (it.isEmpty()) "" else "$it " }
        _state.update { it.copy(listening = side, notice = null) }
        listenJob = viewModelScope.launch {
            speech.listen(language).collect { event ->
                when (event) {
                    is SpeechEvent.Level -> _level.value = event.value
                    is SpeechEvent.Partial -> write(before + event.text)
                    is SpeechEvent.Final -> write(before + event.text)
                    is SpeechEvent.Failed -> if (_state.value.draft.trimEnd() == before.trimEnd()) notify(notice(event.reason, language))
                }
            }
            endListening()
        }
    }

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
        _state.update { it.copy(draft = text) }
        translateDraft()
    }

    /** Seçilen ya da paylaşılan metni Çevir bölümünde açar. */
    fun open(text: String) {
        setMode(Mode.Write)
        write(text.trim())
    }

    private fun translateDraft() {
        val s = _state.value
        draft.value = Heard(s.draft, s.mine, s.theirs)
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
        s.turns.lastOrNull()?.let { if (it.source == source && it.to == s.theirs && it.speaker == Side.Mine) return it }
        val translated = tryTranslate(source, s.mine, s.theirs)
        if (translated == null) {
            notify(Notice.TranslateFailed)
            return null
        }
        val turn = history.add(Turn(unsavedId--, now(), Side.Mine, s.mine, s.theirs, source, translated))
        _state.update { it.copy(turns = it.turns + turn, draftTranslation = translated) }
        return turn
    }

    // Diller ve paketler

    fun setMode(mode: Mode) {
        if (mode == _state.value.mode) return
        stopListening()
        _state.update { it.copy(mode = mode) }
    }

    fun setLanguage(side: Side, language: Language) {
        stopListening()
        val s = _state.value
        // Aynı dil iki tarafta olmaz: karşıdakinin dilini seçmek yer değiştirmektir.
        val (mine, theirs) = when {
            language == s.language(side.other) -> s.theirs to s.mine
            side == Side.Mine -> language to s.theirs
            else -> s.mine to language
        }
        _state.update { it.copy(mine = mine, theirs = theirs) }
        translateDraft()
        change { it.copy(mine = mine, theirs = theirs) }
    }

    /** Çevir bölümünde metin de yer değiştirir: çeviri, yeni kaynak olur. */
    fun swapLanguages() {
        val s = _state.value
        if (s.mode == Mode.Write && s.draftTranslation.isNotBlank()) {
            _state.update { it.copy(draft = s.draftTranslation, draftTranslation = "") }
        }
        setLanguage(Side.Mine, s.theirs)
    }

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
            } catch (_: Exception) {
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
        } catch (_: Exception) {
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
            _state.update { s -> s.copy(turns = s.turns.filterNot { it.id == id }) }
            _past.value = history.all()
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            history.clear()
            _state.update { it.copy(turns = emptyList()) }
            _past.value = emptyList()
        }
    }

    fun clearScreen() = _state.update { it.copy(turns = emptyList()) }

    fun notify(notice: Notice) = _state.update { it.copy(notice = notice) }

    fun dismissNotice() = _state.update { it.copy(notice = null) }

    private suspend fun tryTranslate(text: String, from: Language, to: Language): String? = try {
        translator.translate(text, from, to).takeIf { it.isNotBlank() }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    override fun onCleared() {
        voice.close()
        translator.close()
    }
}
