package com.erenkng.canliceviri

import com.erenkng.canliceviri.data.HistoryStore
import com.erenkng.canliceviri.data.Settings
import com.erenkng.canliceviri.data.SettingsStore
import com.erenkng.canliceviri.engine.SpeechEngine
import com.erenkng.canliceviri.engine.SpeechEvent
import com.erenkng.canliceviri.engine.Translator
import com.erenkng.canliceviri.engine.Voice
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update

class FakeTranslator(val ready: MutableSet<Language> = mutableSetOf(Language.Turkish)) : Translator {
    var broken = false
    override suspend fun translate(text: String, from: Language, to: Language): String {
        check(!broken)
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

class FakeSettings(start: Settings = Settings()) : SettingsStore {
    override val settings = MutableStateFlow(start)
    override suspend fun update(change: (Settings) -> Settings) = settings.update(change)
}
