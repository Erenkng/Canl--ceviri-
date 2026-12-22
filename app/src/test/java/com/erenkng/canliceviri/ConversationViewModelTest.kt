package com.erenkng.canliceviri

import com.erenkng.canliceviri.data.Settings
import com.erenkng.canliceviri.engine.SpeechEvent.Failed
import com.erenkng.canliceviri.engine.SpeechEvent.Final
import com.erenkng.canliceviri.engine.SpeechEvent.Partial
import com.erenkng.canliceviri.engine.SpeechFailure
import com.erenkng.canliceviri.ui.ConversationViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ConversationViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val translator = FakeTranslator()
    private val voice = FakeVoice()
    private val history = FakeHistory()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.model(speech: FakeSpeech = FakeSpeech(), settings: Settings = Settings()) =
        ConversationViewModel(translator, speech, voice, history, FakeSettings(settings)) { 1000L }.also { advanceUntilIdle() }

    @Test
    fun `soylenen cevrilir, okunur ve gecmise yazilir`() = runTest(dispatcher) {
        val vm = model(FakeSpeech(listOf(Partial("mer"), Final("merhaba"))))
        vm.toggleListening(Side.Mine)
        advanceUntilIdle()
        val turn = vm.state.value.turns.single()
        assertEquals("merhaba", turn.textFor(Side.Mine))
        assertEquals("[en] merhaba", turn.textFor(Side.Theirs))
        assertEquals("[en] merhaba" to Language.English, voice.said.single())
        assertEquals(1, history.turns.size)
        assertNull(vm.state.value.listening)
        assertNull(vm.state.value.live)
    }

    @Test
    fun `karsi taraf kendi dilinde dinlenir`() = runTest(dispatcher) {
        val speech = FakeSpeech(listOf(Final("hello")))
        val vm = model(speech)
        vm.toggleListening(Side.Theirs)
        advanceUntilIdle()
        assertEquals(listOf(Language.English), speech.asked)
        assertEquals("[tr] hello", vm.state.value.turns.single().textFor(Side.Mine))
    }

    @Test
    fun `sesli okuma kapaliyken susar`() = runTest(dispatcher) {
        val vm = model(FakeSpeech(listOf(Final("merhaba"))), Settings(autoSpeak = false))
        vm.toggleListening(Side.Mine)
        advanceUntilIdle()
        assertTrue(voice.said.isEmpty())
    }

    @Test
    fun `paket yokken dinlemez, hangisi gerektigini soyler`() = runTest(dispatcher) {
        translator.ready.clear()
        val speech = FakeSpeech(listOf(Final("hello")))
        val vm = model(speech)
        vm.toggleListening(Side.Theirs)
        advanceUntilIdle()
        assertEquals(Notice.PackFirst(Language.Turkish), vm.state.value.notice)
        assertTrue(speech.asked.isEmpty())
        vm.download(Language.Turkish)
        advanceUntilIdle()
        assertEquals(Pack.Ready, vm.state.value.pack(Language.Turkish))
    }

    @Test
    fun `inmeyen paket yeniden denenebilir`() = runTest(dispatcher) {
        translator.ready.clear()
        val vm = model()
        translator.broken = true
        vm.download(Language.Turkish)
        advanceUntilIdle()
        assertEquals(Pack.Missing, vm.state.value.pack(Language.Turkish))
        assertEquals(Notice.DownloadFailed(Language.Turkish), vm.state.value.notice)
    }

    @Test
    fun `yarida kesilen soz kaybolmaz`() = runTest(dispatcher) {
        val vm = model(FakeSpeech(listOf(Partial("bir kahve"), Failed(SpeechFailure.Silence))))
        vm.toggleListening(Side.Mine)
        advanceUntilIdle()
        assertEquals("bir kahve", vm.state.value.turns.single().source)
        assertNull(vm.state.value.notice)
    }

    @Test
    fun `dinle modu susunca birakmaz, ustune okumaz`() = runTest(dispatcher) {
        val speech = FakeSpeech(listOf(Final("one")), listOf(Failed(SpeechFailure.Silence)), listOf(Final("two")))
        val vm = model(speech)
        vm.setMode(Mode.Listen)
        vm.toggleListening(Side.Theirs)
        advanceUntilIdle()
        assertEquals(listOf("one", "two"), vm.state.value.turns.map { it.source })
        assertEquals(Side.Theirs, vm.state.value.listening)
        assertTrue(voice.said.isEmpty())
        vm.toggleListening(Side.Theirs)
        advanceUntilIdle()
        assertNull(vm.state.value.listening)
    }

    @Test
    fun `internet yoksa dinle modu sonsuza dek denemez`() = runTest(dispatcher) {
        val fail = listOf(Failed(SpeechFailure.Network))
        val speech = FakeSpeech(fail, fail, fail, fail, fail)
        val vm = model(speech)
        vm.setMode(Mode.Listen)
        vm.toggleListening(Side.Theirs)
        advanceUntilIdle()
        assertEquals(3, speech.asked.size)
        assertEquals(Notice.SpeechNetwork, vm.state.value.notice)
        assertNull(vm.state.value.listening)
    }

    @Test
    fun `yazilan cevrilir, dikte yaziya eklenir`() = runTest(dispatcher) {
        val vm = model(FakeSpeech(listOf(Partial("na"), Final("nasılsın"))))
        vm.setMode(Mode.Write)
        vm.write("Merhaba")
        advanceUntilIdle()
        assertEquals("[en] Merhaba", vm.state.value.draftTranslation)
        vm.toggleListening(Side.Mine)
        advanceUntilIdle()
        assertEquals("Merhaba nasılsın", vm.state.value.draft)
        assertEquals("[en] Merhaba nasılsın", vm.state.value.draftTranslation)
        assertTrue(vm.state.value.turns.isEmpty())
        vm.keepDraft()
        vm.keepDraft()
        assertEquals("aynı yazı bir kez kaydedilir", 1, history.turns.size)
    }

    @Test
    fun `diller yer degistirince metin de degisir`() = runTest(dispatcher) {
        val vm = model()
        vm.setMode(Mode.Write)
        vm.write("Merhaba")
        advanceUntilIdle()
        vm.swapLanguages()
        advanceUntilIdle()
        val s = vm.state.value
        assertEquals(Language.English to Language.Turkish, s.mine to s.theirs)
        assertEquals("[en] Merhaba", s.draft)
        assertEquals("[tr] [en] Merhaba", s.draftTranslation)
    }

    @Test
    fun `iki tarafa ayni dil secilemez`() = runTest(dispatcher) {
        val vm = model()
        vm.setLanguage(Side.Mine, Language.English)
        advanceUntilIdle()
        assertEquals(Language.English to Language.Turkish, vm.state.value.mine to vm.state.value.theirs)
    }

    @Test
    fun `paylasilan metin cevir bolumunde acilir`() = runTest(dispatcher) {
        val vm = model()
        vm.open("  Günaydın ")
        advanceUntilIdle()
        assertEquals(Mode.Write, vm.state.value.mode)
        assertEquals("[en] Günaydın", vm.state.value.draftTranslation)
    }

    @Test
    fun `ses yoksa haber verir`() = runTest(dispatcher) {
        voice.available = false
        val vm = model()
        vm.speak("salam", Language.Persian)
        advanceUntilIdle()
        assertEquals(Notice.NoVoice(Language.Persian), vm.state.value.notice)
    }

    @Test
    fun `gecmis tek tek ve toplu silinir`() = runTest(dispatcher) {
        val vm = model(FakeSpeech(listOf(Final("bir")), listOf(Final("iki"))))
        repeat(2) { vm.toggleListening(Side.Mine); advanceUntilIdle() }
        vm.deleteTurn(history.turns.first().id)
        advanceUntilIdle()
        assertEquals(listOf("iki"), vm.past.value.map { it.source })
        assertEquals(listOf("iki"), vm.state.value.turns.map { it.source })
        vm.clearHistory()
        advanceUntilIdle()
        assertTrue(vm.past.value.isEmpty() && history.turns.isEmpty())
    }
}
