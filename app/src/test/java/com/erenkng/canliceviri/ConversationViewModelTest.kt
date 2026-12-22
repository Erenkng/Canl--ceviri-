package com.erenkng.canliceviri

import com.erenkng.canliceviri.data.Settings
import com.erenkng.canliceviri.engine.SpeechEvent.Failed
import com.erenkng.canliceviri.engine.SpeechEvent.Final
import com.erenkng.canliceviri.engine.SpeechEvent.Partial
import com.erenkng.canliceviri.engine.SpeechEngine
import com.erenkng.canliceviri.engine.SpeechFailure
import com.erenkng.canliceviri.engine.confident
import com.erenkng.canliceviri.ui.ConversationViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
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
    private val spotter = FakeSpotter()
    private val phrases = FakePhrases("Bu ne kadar?")

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.model(speech: FakeSpeech = FakeSpeech(), settings: Settings = Settings(), mode: Mode = Mode.Face) =
        ConversationViewModel(translator, spotter, speech, voice, history, phrases, FakeSettings(settings)) { 1000L }.also {
            it.setMode(mode)
            advanceUntilIdle()
        }

    @Test
    fun `uygulama cevirle acilir, tanitimdan sonra da oraya gelinir`() = runTest(dispatcher) {
        assertEquals(Mode.Write, Conversation().mode)
        val vm = model(mode = Mode.Listen)
        vm.replayWelcome()
        advanceUntilIdle()
        assertEquals(Mode.Write, vm.state.value.mode)
    }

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
    fun `isaret bolumunde cevap cevrilmeden buyuk yazilir`() = runTest(dispatcher) {
        translator.ready.clear()
        val speech = FakeSpeech(listOf(Partial("beş"), Final("beş dakika bekle")))
        val vm = model(speech, mode = Mode.Sign)
        vm.toggleListening(Side.Mine)
        advanceUntilIdle()
        assertEquals("beş dakika bekle", vm.state.value.reply)
        assertEquals(listOf(Language.Turkish), speech.asked)
        assertNull(vm.state.value.listening)
        assertTrue("işaret edene ses gerekmez", voice.said.isEmpty())
        assertEquals("beş dakika bekle", history.turns.single().translated)
        vm.closeReply()
        assertNull(vm.state.value.reply)
    }

    @Test
    fun `duyulmayan cevap nedenini soyler, gecmise girmez`() = runTest(dispatcher) {
        val vm = model(FakeSpeech(listOf(Failed(SpeechFailure.Silence))), mode = Mode.Sign)
        vm.toggleListening(Side.Mine)
        advanceUntilIdle()
        assertEquals("", vm.state.value.reply)
        assertTrue(vm.state.value.notice != null)
        assertTrue(history.turns.isEmpty())
    }

    @Test
    fun `biten isaret cumlesi gecmise girer ve okunur`() = runTest(dispatcher) {
        model(mode = Mode.Sign).signed("Su istemek")
        advanceUntilIdle()
        assertEquals(Side.Theirs, history.turns.single().speaker)
        assertEquals("Su istemek" to Language.Turkish, voice.said.single())
        model(settings = Settings(autoSpeak = false), mode = Mode.Sign).signed("Evet")
        advanceUntilIdle()
        assertEquals("sesli okuma kapalıyken susar", 1, voice.said.size)
    }

    @Test
    fun `isaret bolumunden girilen yere donulur`() = runTest(dispatcher) {
        val vm = model(mode = Mode.Listen)
        vm.setMode(Mode.Sign)
        vm.setMode(Mode.Sign)
        vm.leaveSign()
        assertEquals(Mode.Listen, vm.state.value.mode)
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
    fun `dikte surerken ceviri soz bitmeden gelir`() = runTest(dispatcher) {
        val speech = object : SpeechEngine by FakeSpeech() {
            override fun listen(language: Language) = flow {
                // Tanıyıcı, yazarkenki beklemeden sık haber verir.
                repeat(20) {
                    emit(Partial(List(it + 1) { "söz" }.joinToString(" ")))
                    delay(100)
                }
                awaitCancellation()
            }
        }
        val vm = ConversationViewModel(translator, spotter, speech, voice, history, phrases, FakeSettings(Settings())) { 1000L }
        advanceUntilIdle()
        vm.toggleListening(Side.Mine)
        advanceTimeBy(550)
        assertEquals("[en] söz söz söz söz söz söz", vm.state.value.draftTranslation)
        vm.stopListening()
    }

    @Test
    fun `konusma paketi bir kez onerilir`() = runTest(dispatcher) {
        val speech = FakeSpeech(listOf(Final("bir")), listOf(Final("iki"))).apply { slow += Language.Turkish }
        val vm = model(speech)
        vm.toggleListening(Side.Mine)
        advanceUntilIdle()
        assertEquals(Notice.FasterSpeech(Language.Turkish), vm.state.value.notice)
        vm.speedUpSpeech(Language.Turkish)
        assertEquals(listOf(Language.Turkish), speech.sped)
        vm.dismissNotice()
        vm.toggleListening(Side.Mine)
        advanceUntilIdle()
        assertEquals(2, vm.state.value.turns.size)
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
        vm.swapWriting()
        advanceUntilIdle()
        val s = vm.state.value
        assertEquals(Language.English to Language.Turkish, s.writeFrom to s.writeTo)
        assertEquals("konuşmanın dilleri yerinde kalır", Language.Turkish to Language.English, s.mine to s.theirs)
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

    private val message = "Wo treffen wir uns morgen?"

    @Test
    fun `yapistirilan mesajin dili taninir, konusma bozulmaz`() = runTest(dispatcher) {
        translator.ready += Language.German
        spotter.guesses[message] = mapOf(Language.German to 0.98f)
        val vm = model()
        vm.open(message)
        advanceUntilIdle()
        var s = vm.state.value
        assertEquals(Direction(Language.German, Language.Turkish, spotted = true), s.direction)
        assertEquals("[tr] $message", s.draftTranslation)
        assertEquals(Language.Turkish to Language.English, s.mine to s.theirs)
        vm.keepDraft()
        assertEquals(1, history.turns.size)
        assertTrue("Almanca söz İngilizce konuşmaya karışmaz", vm.state.value.turns.isEmpty())
        vm.write("")
        advanceUntilIdle()
        s = vm.state.value
        assertEquals("silinince kendi dillerine döner", Language.Turkish to Language.English, s.writeFrom to s.writeTo)
    }

    @Test
    fun `emin olunmayan dil yonu degistirmez`() = runTest(dispatcher) {
        val current = Language.Turkish
        assertNull(emptyMap<Language, Float>().confident(current))
        assertNull(mapOf(Language.Italian to 0.4f).confident(current))
        assertNull(mapOf(Language.Italian to 0.65f, Language.Turkish to 0.3f).confident(current))
        assertEquals(Language.Italian, mapOf(Language.Italian to 0.9f).confident(current))
    }

    @Test
    fun `klavyeden yapistirma taninir, tek tek yazmak taninmaz`() = runTest(dispatcher) {
        translator.ready += Language.German
        spotter.guesses[message] = mapOf(Language.German to 0.98f)
        val vm = model()
        vm.setMode(Mode.Write)
        message.indices.forEach { vm.write(message.take(it + 1)) }
        advanceUntilIdle()
        assertNull(vm.state.value.direction)
        vm.write("")
        vm.write(message)
        advanceUntilIdle()
        assertEquals(Language.German, vm.state.value.writeFrom)
    }

    @Test
    fun `paket inince bekleyen yazi cevrilir`() = runTest(dispatcher) {
        translator.ready.clear()
        translator.strict = true
        val vm = model()
        vm.setMode(Mode.Write)
        vm.write("Merhaba")
        advanceUntilIdle()
        assertEquals("", vm.state.value.draftTranslation)
        vm.download(Language.Turkish)
        advanceUntilIdle()
        assertEquals("[en] Merhaba", vm.state.value.draftTranslation)
    }

    @Test
    fun `cevirde secilen dil konusmaya da gecer`() = runTest(dispatcher) {
        val vm = model()
        vm.setMode(Mode.Write)
        vm.setWriteLanguage(source = false, Language.French)
        advanceUntilIdle()
        assertEquals(Language.French, vm.state.value.theirs)
        vm.setWriteLanguage(source = false, Language.Turkish)
        advanceUntilIdle()
        assertEquals(Language.French to Language.Turkish, vm.state.value.writeFrom to vm.state.value.writeTo)
        assertEquals(Language.Turkish, vm.state.value.mine)
    }

    @Test
    fun `hazir cumle okunur, saklanir ve paket olmadan da acilir`() = runTest(dispatcher) {
        translator.strict = true
        val vm = model()
        vm.loadPhrases()
        advanceUntilIdle()
        val phrase = vm.phrases.value.single()
        assertEquals("[en] Bu ne kadar?", phrase.translations[Language.English])
        translator.ready.clear()
        translator.broken = true
        val turn = vm.sayPhrase(phrase)
        advanceUntilIdle()
        assertEquals("[en] Bu ne kadar?", turn?.translated)
        assertEquals("[en] Bu ne kadar?" to Language.English, voice.said.single())
        assertEquals(1, vm.state.value.turns.size)
    }

    @Test
    fun `cevirisi olmayan cumle eksik paketi soyler`() = runTest(dispatcher) {
        val vm = model(settings = Settings(theirs = Language.Japanese))
        vm.loadPhrases()
        advanceUntilIdle()
        assertNull(vm.sayPhrase(vm.phrases.value.single()))
        assertEquals(Notice.PackFirst(Language.Japanese), vm.state.value.notice)
    }

    @Test
    fun `cumle eklenir ve silinir`() = runTest(dispatcher) {
        val vm = model()
        vm.addPhrase("  Fıstığa alerjim var ")
        advanceUntilIdle()
        assertEquals("Fıstığa alerjim var", vm.phrases.value.first().text)
        assertEquals("[en] Fıstığa alerjim var", vm.phrases.value.first().translations[Language.English])
        vm.deletePhrase(vm.phrases.value.first().id)
        advanceUntilIdle()
        assertEquals(listOf("Bu ne kadar?"), vm.phrases.value.map { it.text })
    }

    @Test
    fun `tanitim bir kez biter, paylasilan metin onu beklemez`() = runTest(dispatcher) {
        val vm = model()
        assertEquals(false, vm.settings.value?.welcomed)
        vm.open("Kapı nerede?")
        advanceUntilIdle()
        assertTrue(vm.visiting.value)
        assertEquals("metinle gelmek tanıtımı bitirmez", false, vm.settings.value?.welcomed)
        vm.enter()
        vm.finishWelcome()
        advanceUntilIdle()
        assertEquals(false, vm.visiting.value)
        assertEquals(true, vm.settings.value?.welcomed)
        vm.replayWelcome()
        advanceUntilIdle()
        assertEquals(false, vm.settings.value?.welcomed)
    }
}
