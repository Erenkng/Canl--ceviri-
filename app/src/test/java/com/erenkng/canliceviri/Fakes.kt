package com.erenkng.canliceviri

import com.erenkng.canliceviri.data.HistoryStore
import com.erenkng.canliceviri.data.PhraseStore
import com.erenkng.canliceviri.data.Settings
import com.erenkng.canliceviri.data.SettingsStore
import com.erenkng.canliceviri.data.SignStore
import com.erenkng.canliceviri.engine.LanguageSpotter
import com.erenkng.canliceviri.engine.SpeechEngine
import com.erenkng.canliceviri.engine.SpeechEvent
import com.erenkng.canliceviri.engine.Translator
import com.erenkng.canliceviri.engine.Voice
import com.erenkng.canliceviri.engine.sign.Guess
import com.erenkng.canliceviri.engine.sign.SignFrame
import com.erenkng.canliceviri.engine.sign.SignReader
import com.erenkng.canliceviri.engine.sign.TaughtSign
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update

class FakeTranslator(val ready: MutableSet<Language> = mutableSetOf(Language.Turkish)) : Translator {
    var broken = false

    /** Gerçek motor gibi, paketi olmayan dili çevirmez. */
    var strict = false
    override suspend fun translate(text: String, from: Language, to: Language): String {
        check(!broken)
        if (strict) check(listOf(from, to).all { it.builtIn || it in ready })
        return "[${to.code}] $text"
    }
    override suspend fun downloaded() = ready.toSet()
    override suspend fun download(language: Language) { check(!broken); ready += language }
    override suspend fun delete(language: Language) { ready -= language }
    override fun close() = Unit
}

/** Her dinlemede sıradaki olayları verir; bitince sessizce bekler. */
class FakeSpeech(vararg rounds: List<SpeechEvent>) : SpeechEngine {
    private val left = ArrayDeque(rounds.toList())
    val asked = mutableListOf<Language>()
    var finished = 0
    override fun listen(language: Language): Flow<SpeechEvent> = flow {
        asked += language
        val round = left.removeFirstOrNull() ?: awaitCancellation()
        round.forEach { emit(it) }
    }
    override fun finish() { finished++ }
    val slow = mutableSetOf<Language>()
    val sped = mutableListOf<Language>()
    override fun prepare(language: Language) = Unit
    override fun canSpeedUp(language: Language) = language in slow
    override fun speedUp(language: Language) { sped += language }
    override fun close() = Unit
}

class FakeSpotter(val guesses: MutableMap<String, Map<Language, Float>> = mutableMapOf()) : LanguageSpotter {
    override suspend fun spot(text: String) = guesses[text].orEmpty()
    override fun close() = Unit
}

class FakePhrases(vararg texts: String) : PhraseStore {
    private var next = 1L
    val items = texts.map { Phrase(next++, it, Language.Turkish) }.toMutableList()
    override suspend fun all() = items.reversed()
    override suspend fun add(text: String, from: Language) { items += Phrase(next++, text, from) }
    override suspend fun keepTranslation(id: Long, to: Language, text: String) {
        items.replaceAll { if (it.id == id) it.copy(translations = it.translations + (to to text)) else it }
    }
    override suspend fun delete(id: Long) { items.removeAll { it.id == id } }
}

class FakeVoice(var available: Boolean = true) : Voice {
    val said = mutableListOf<Pair<String, Language>>()
    override suspend fun speak(text: String, language: Language): Boolean { said += text to language; return available }
    override fun stop() = Unit
    override fun close() = Unit
}

class FakeHistory : HistoryStore {
    val turns = mutableListOf<Turn>()
    override suspend fun add(turn: Turn) = turn.copy(id = turns.size + 1L).also { turns += it }
    override suspend fun all() = turns.reversed()
    override suspend fun delete(id: Long) { turns.removeAll { it.id == id } }
    override suspend fun clear() = turns.clear()
}

/** Hazır işaret modelinin yerine, sıradaki tahminleri verir. */
class FakeSigns(vararg rounds: List<Guess>) : SignReader {
    val left = ArrayDeque(rounds.toList())
    var broken = false
    var asked = 0
    var warm = false
    override val size = 250
    override suspend fun warm() {
        warm = true
        check(!broken)
    }
    override suspend fun read(sign: List<SignFrame>): List<Guess> {
        asked++
        check(!broken)
        return left.removeFirstOrNull().orEmpty()
    }
}

class FakeSignStore(vararg signs: TaughtSign) : SignStore {
    val items = signs.toMutableList()
    override suspend fun all() = items.reversed()
    override suspend fun teach(sign: TaughtSign) { forget(sign.meaning); items += sign }
    override suspend fun forget(meaning: String) { items.removeAll { it.meaning == meaning } }
}

class FakeSettings(start: Settings = Settings()) : SettingsStore {
    override val settings = MutableStateFlow(start)
    override suspend fun update(change: (Settings) -> Settings) = settings.update(change)
}
