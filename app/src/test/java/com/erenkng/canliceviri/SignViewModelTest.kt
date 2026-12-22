package com.erenkng.canliceviri

import com.erenkng.canliceviri.data.Settings
import com.erenkng.canliceviri.engine.sign.Guess
import com.erenkng.canliceviri.engine.sign.SignFrame
import com.erenkng.canliceviri.engine.sign.SignWord
import com.erenkng.canliceviri.ui.sign.Sight
import com.erenkng.canliceviri.ui.sign.SignViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Kameradan gelen işaretlerin kelimeye ve cümleye dönüşmesi. */
@OptIn(ExperimentalCoroutinesApi::class)
class SignViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val camera = MutableSharedFlow<Result<SignFrame>>(extraBufferCapacity = 5000)
    private val store = FakeSignStore()
    private val said = mutableListOf<String>()
    private val signer = FakeSigner()
    private lateinit var stored: FakeSettings
    private var sent = 0

    private val water = SignWord("water", "su", "water")
    private val milk = SignWord("milk", "süt", "milk")
    private val want = SignWord("want", "istemek", "want")

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.model(signs: FakeSigns = FakeSigns(), settings: Settings = Settings(), translator: FakeTranslator = FakeTranslator()): SignViewModel {
        stored = FakeSettings(settings)
        val vm = SignViewModel(camera, signs, store, translator, stored, dispatcher)
        backgroundScope.launch { vm.said.toList(said) }
        vm.watch(true)
        advanceUntilIdle()
        return vm
    }

    /** Örnek kişi hareket eder, kameranın çektikleri uygulamaya gider. */
    private fun TestScope.film(act: FakeSigner.() -> Unit) {
        signer.act()
        while (sent < signer.frames.size) {
            camera.tryEmit(Result.success(signer.frames[sent++]))
            advanceUntilIdle()
        }
    }

    private fun sure(word: SignWord, vararg others: Pair<SignWord, Float>) = listOf(Guess(word, 0.8f)) + others.map { Guess(it.first, it.second) }

    @Test
    fun `isaretler kelimeye, eller inince cumleye donusur`() = runTest(dispatcher) {
        val vm = model(FakeSigns(sure(water), sure(want), sure(milk)))
        film { rest(400).sign(Motions.water).rest(300) }
        assertEquals("Su", vm.state.value.sentence)
        assertFalse(vm.state.value.done)
        film { sign(Motions.thanks).rest(500) }
        assertEquals("Su istemek", vm.state.value.sentence)
        assertTrue(said.isEmpty())
        film { rest(2000) }
        assertTrue(vm.state.value.done)
        assertEquals(listOf("Su istemek"), said)
        film { sign(Motions.water).rest(300) }
        assertEquals("yeni işaret yeni cümle başlatır", "Süt", vm.state.value.sentence)
        assertEquals(listOf("Su istemek"), vm.state.value.past)
    }

    @Test
    fun `kameranin gordugu soylenir`() = runTest(dispatcher) {
        val vm = model()
        assertEquals(Sight.Opening, vm.state.value.sight)
        film { rest(400) }
        assertEquals(Sight.Ready, vm.state.value.sight)
        film { sign(Motions.hello, lower = false) }
        assertEquals(Sight.Signing, vm.state.value.sight)
        film { rest(400) }
        repeat(20) { camera.tryEmit(Result.success(SignFrame(signer.time + it * 50L, FloatArray(SignFrame.COUNT * 3) { Float.NaN }, 0.75f))) }
        advanceUntilIdle()
        assertEquals(Sight.Nobody, vm.state.value.sight)
        signer.span = 0.07f
        film { rest(1000) }
        assertEquals("uzaktakine yaklaşılması söylenir", Sight.Far, vm.state.value.sight)
        signer.span = 0.27f
        film { rest(200) }
        assertEquals(Sight.Ready, vm.state.value.sight)
        camera.tryEmit(Result.failure(IllegalStateException()))
        advanceUntilIdle()
        assertEquals(Sight.Broken, vm.state.value.sight)
        assertNull("ışık donup kalmaz", vm.frame.value)
        vm.watch(false)
        assertEquals("kapatıp açınca hata gizlenmez", Sight.Broken, vm.state.value.sight)
    }

    @Test
    fun `emin olunmayan isaret yazilmaz, sorulur`() = runTest(dispatcher) {
        val vm = model(FakeSigns(listOf(Guess(water, 0.3f), Guess(milk, 0.25f), Guess(want, 0.01f))))
        film { rest(400).sign(Motions.water).rest(300) }
        assertTrue(vm.state.value.unsure)
        assertTrue(vm.state.value.words.isEmpty())
        assertEquals("çok uzak olasılık sorulmaz", listOf(water, milk), vm.state.value.options)
        vm.choose(milk)
        advanceUntilIdle()
        assertEquals("Süt", vm.state.value.sentence)
        assertFalse(vm.state.value.unsure)
        film { rest(2000) }
        assertEquals(listOf("Süt"), said)
    }

    @Test
    fun `yanlis kelime degistirilir ya da silinir`() = runTest(dispatcher) {
        val vm = model(FakeSigns(sure(want), sure(water, milk to 0.1f)))
        film { rest(400).sign(Motions.thanks).rest(300).sign(Motions.water).rest(300) }
        assertEquals("İstemek su", vm.state.value.sentence)
        vm.choose(milk)
        advanceUntilIdle()
        assertEquals("İstemek süt", vm.state.value.sentence)
        assertEquals("geri dönülebilir", listOf(water), vm.state.value.options)
        vm.erase()
        assertEquals("İstemek", vm.state.value.sentence)
        vm.erase()
        film { rest(2500) }
        assertTrue("silinen cümle söylenmez", said.isEmpty())
    }

    @Test
    fun `kaslar soru, sallanan bas hayir ekler`() = runTest(dispatcher) {
        val vm = model(FakeSigns(sure(water), sure(want)))
        film { rest(1200); brows = 0.7f; sign(Motions.water).rest(300); brows = 0f; rest(2000) }
        assertEquals("Su?", vm.state.value.sentence)
        film { sign(Motions.thanks) }
        assertFalse("yeni cümle soru değil", vm.state.value.asking)
        film { for (side in listOf(0.2f, -0.2f, 0.2f, -0.2f, 0f)) { turn = side; rest(200) }; rest(2000) }
        assertEquals(listOf("Su?", "İstemek değil"), said)
    }

    @Test
    fun `ilk isaretteki kas ve bas hareketi cumleyi degistirmez`() = runTest(dispatcher) {
        val vm = model(FakeSigns(sure(water), sure(want)))
        film { rest(1200); brows = 0.7f; sign(Motions.water); brows = 0f; for (side in listOf(0.2f, -0.2f, 0.2f, -0.2f, 0f)) { turn = side; rest(200) } }
        assertEquals("şimdilik soru", "Su?", vm.state.value.sentence)
        film { sign(Motions.thanks).rest(2500) }
        assertEquals(listOf("Su istemek"), said)
    }

    @Test
    fun `kamera cevrilince oncekinin yuzu olcu alinmaz`() = runTest(dispatcher) {
        model(FakeSigns(sure(water)))
        film { rest(3000) }
        stored.update { it.copy(signFront = true) }
        film { brows = 0.6f; rest(300).sign(Motions.water).rest(2500) }
        assertEquals("kaşları yüksek duran birine geçildi", listOf("Su"), said)
    }

    @Test
    fun `isaret uc ornekle ogrenilir, sonra taninir`() = runTest(dispatcher) {
        val signs = FakeSigns()
        val vm = model(signs)
        vm.teach("  Fıstık alerjim var ")
        film { rest(400).sign(Motions.coffee).rest(400) }
        assertEquals(1, vm.state.value.lesson?.samples?.size)
        film { sign(Motions.strange).rest(400) }
        assertTrue("başka bir hareket örnek sayılmaz", vm.state.value.lesson!!.unlike)
        assertEquals(1, vm.state.value.lesson?.samples?.size)
        film { sign(Motions.coffee, 700).rest(400).sign(Motions.coffee, 1100).rest(400) }
        assertTrue(vm.state.value.lesson!!.finished)
        assertEquals("Fıstık alerjim var", store.items.single().meaning)
        film { sign(Motions.coffee).rest(400) }
        assertEquals("öğretirken cümle yazılmaz", 0, signs.asked)
        assertEquals("fazlası eklenmez", 3, store.items.single().samples.size)
        vm.endLesson()
        assertNull(vm.state.value.lesson)
        film { sign(Motions.coffee, 800).rest(400) }
        assertEquals("Fıstık alerjim var", vm.state.value.sentence)
        assertEquals("kendi öğrettiğin işaret için hazırlara sorulmaz", 0, signs.asked)
        vm.forget("Fıstık alerjim var")
        advanceUntilIdle()
        assertTrue(vm.state.value.taught.isEmpty())
    }

    @Test
    fun `ilk ornek hataliysa sonraki ikisi onun yerine gecer`() = runTest(dispatcher) {
        val vm = model()
        vm.teach("kahve")
        film { rest(400).sign(Motions.strange).rest(400).sign(Motions.coffee).rest(400) }
        assertTrue(vm.state.value.lesson!!.unlike)
        assertEquals(1, vm.state.value.lesson?.samples?.size)
        film { sign(Motions.coffee, 800).rest(400) }
        assertFalse(vm.state.value.lesson!!.unlike)
        assertEquals(2, vm.state.value.lesson?.samples?.size)
        film { sign(Motions.strange).rest(400).sign(Motions.strange).rest(400) }
        assertEquals("iki örnek birbirini doğruladıysa değişmez", 2, vm.state.value.lesson?.samples?.size)
        film { sign(Motions.coffee).rest(400) }
        assertTrue(vm.state.value.lesson!!.finished)
        vm.endLesson()
        film { sign(Motions.coffee).rest(400) }
        assertEquals("Kahve", vm.state.value.sentence)
    }

    @Test
    fun `iki ogrettigine benzeyen isaret sorulur, hazir olanlara bakilmaz`() = runTest(dispatcher) {
        val signs = FakeSigns(sure(milk))
        val vm = model(signs)
        for (meaning in listOf("çay", "kahve")) {
            vm.teach(meaning)
            film { rest(400).sign(Motions.coffee).rest(400).sign(Motions.coffee, 800).rest(400).sign(Motions.coffee, 1000).rest(400) }
            vm.endLesson()
        }
        film { sign(Motions.coffee).rest(400) }
        assertTrue(vm.state.value.unsure)
        assertEquals(setOf("çay", "kahve"), vm.state.value.options.map { it.turkish }.toSet())
        assertEquals(0, signs.asked)
    }

    @Test
    fun `kapaliyken gorulenler isaret sayilmaz`() = runTest(dispatcher) {
        val signs = FakeSigns(sure(water), sure(milk))
        val vm = model(signs)
        film { rest(400).sign(Motions.water).rest(300) }
        vm.watch(false)
        runCurrent()
        assertEquals("yarım kalan cümle tamam sayılır", listOf("Su"), said)
        film { sign(Motions.thanks).rest(400) }
        assertEquals(1, signs.asked)
        assertNull(vm.frame.value)
        vm.watch(true)
        film { rest(400) }
        assertNotNull(vm.frame.value)
        assertEquals("Su", vm.state.value.sentence)
    }

    @Test
    fun `hazir isaretler kapatilirsa yalniz ogretilenler okunur`() = runTest(dispatcher) {
        val signs = FakeSigns(sure(water))
        val vm = model(signs, Settings(signAsl = false))
        film { rest(400).sign(Motions.water).rest(400) }
        assertEquals(0, signs.asked)
        assertFalse(signs.warm)
        assertEquals(0, vm.state.value.known)
        assertEquals(250, vm.ready)
        assertTrue(vm.state.value.words.isEmpty())
    }

    @Test
    fun `model bolum acilinca isitilir`() = runTest(dispatcher) {
        val signs = FakeSigns()
        SignViewModel(camera, signs, store, FakeTranslator(), FakeSettings(Settings()), dispatcher).also { vm ->
            advanceUntilIdle()
            assertFalse("bölüm açılmadan model de açılmaz", signs.warm)
            vm.watch(true)
        }
        advanceUntilIdle()
        assertTrue(signs.warm)
    }

    @Test
    fun `model acilmazsa hazir isaret yok sayilir, bolum yeniden acilinca yine denenir`() = runTest(dispatcher) {
        val signs = FakeSigns(sure(water)).apply { broken = true }
        val vm = model(signs)
        assertEquals(0, vm.state.value.known)
        film { rest(400).sign(Motions.water).rest(300) }
        assertEquals("açılmayan modele sorulmaz", 0, signs.asked)
        signs.broken = false
        vm.watch(false)
        vm.watch(true)
        film { rest(400).sign(Motions.water).rest(300) }
        assertEquals(250, vm.state.value.known)
        assertEquals("Su", vm.state.value.sentence)
    }

    @Test
    fun `isaretin anlami senin diline cevrilir`() = runTest(dispatcher) {
        val translator = FakeTranslator()
        val vm = model(FakeSigns(sure(water), sure(milk)), Settings(mine = Language.German), translator)
        film { rest(400).sign(Motions.water).rest(300) }
        assertEquals("[de] water", vm.state.value.sentence)
        translator.broken = true
        film { sign(Motions.thanks).rest(300) }
        assertEquals("paket yoksa İngilizcesi yazılır", "[de] water milk", vm.state.value.sentence)
        val english = model(FakeSigns(sure(water)), Settings(mine = Language.English))
        film { sign(Motions.water).rest(300) }
        assertEquals("Water", english.state.value.sentence)
    }

    @Test
    fun `okuyucu bozulursa bolum calismaya devam eder`() = runTest(dispatcher) {
        val signs = FakeSigns(sure(water))
        val vm = model(signs)
        signs.broken = true
        film { rest(400).sign(Motions.water).rest(300) }
        assertTrue(vm.state.value.words.isEmpty())
        signs.broken = false
        film { sign(Motions.water).rest(300) }
        assertEquals("Su", vm.state.value.sentence)
    }
}
