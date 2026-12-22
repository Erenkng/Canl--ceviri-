package com.erenkng.canliceviri

import android.app.Application
import android.os.Bundle
import android.os.Looper
import android.speech.RecognitionService
import android.speech.RecognitionSupport
import android.speech.SpeechRecognizer
import android.content.ComponentName
import android.content.IntentFilter
import com.erenkng.canliceviri.engine.AndroidSpeechEngine
import com.erenkng.canliceviri.engine.SpeechEvent
import com.erenkng.canliceviri.engine.SpeechEvent.Failed
import com.erenkng.canliceviri.engine.SpeechEvent.Final
import com.erenkng.canliceviri.engine.SpeechEvent.Partial
import com.erenkng.canliceviri.engine.SpeechFailure
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSpeechRecognizer

/** Telefonun tanıma hizmeti yerine Robolectric'inki: ne zaman ne duyduğunu sınama söyler. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class SpeechEngineTest {
    private val app = RuntimeEnvironment.getApplication()
    private val engine = AndroidSpeechEngine(app)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val events = mutableListOf<SpeechEvent>()
    private val words get() = events.filter { it !is SpeechEvent.Level }
    private val ear get() = ShadowSpeechRecognizer.getLatestSpeechRecognizer()
    private val shadow get() = shadowOf(ear)

    @Before
    fun setUp() {
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(false)
        service("com.ornek.tanima")
    }

    @After
    fun tearDown() {
        scope.cancel()
        engine.close()
    }

    private fun service(name: String) {
        val component = ComponentName(name, "$name.Hizmet")
        shadowOf(app.packageManager).run {
            addServiceIfNotPresent(component)
            addIntentFilterForService(component, IntentFilter(RecognitionService.SERVICE_INTERFACE))
        }
    }

    private fun pass(millis: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))

    private fun listen(language: Language = Language.Turkish): Job {
        events.clear()
        return scope.launch { engine.listen(language).collect { events += it } }.also { pass() }
    }

    private fun said(text: String, unstable: String? = null) = Bundle().apply {
        putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text))
        unstable?.let { putStringArrayList("android.speech.extra.UNSTABLE_TEXT", arrayListOf(it)) }
    }

    private fun hear(text: String, unstable: String? = null) { shadow.triggerOnPartialResults(said(text, unstable)); pass() }

    @Test
    fun `soz bitince hizmetin gec sonucu beklenmez`() {
        val job = listen()
        shadow.triggerOnRmsChanged(8f)
        hear("merhaba")
        shadow.triggerOnRmsChanged(-2f)
        pass(900)
        assertTrue("bir saniye dolmadan kesilmez", job.isActive)
        pass(1200)
        assertEquals(listOf(Partial("merhaba"), Final("merhaba")), words)
        assertFalse(job.isActive)
    }

    @Test
    fun `ses suruyorsa sozcuk gelmese de kesilmez`() {
        val job = listen()
        hear("yarın sabah")
        repeat(20) {
            shadow.triggerOnRmsChanged(8f)
            pass(200)
        }
        assertTrue(job.isActive)
        assertEquals(listOf(Partial("yarın sabah")), words)
    }

    @Test
    fun `sesi bildirmeyen hizmette susulduguna karar verilmez`() {
        val job = listen()
        hear("bir")
        pass(5000)
        assertTrue(job.isActive)
        shadow.triggerOnResults(said("bir kahve"))
        pass()
        assertEquals(Final("bir kahve"), words.last())
    }

    @Test
    fun `sonuc gelince dinleme hemen kapanir`() {
        val job = listen()
        shadow.triggerOnRmsChanged(8f)
        hear("tamam")
        engine.finish()
        shadow.triggerOnResults(said("Tamam."))
        pass()
        assertEquals(Final("Tamam."), words.last())
        assertFalse(job.isActive)
    }

    @Test
    fun `kesinlesmemis sozcukler de hemen gorunur`() {
        listen()
        hear("", "yarın")
        hear("yarın", "sabah")
        hear("yarın sabah", "sabah")
        assertEquals(listOf(Partial("yarın"), Partial("yarın sabah")), words)
    }

    @Test
    fun `sonraki soz ayni taniyiciyla dinlenir, yarida kesilen yenisiyle`() {
        listen()
        val first = ear
        shadow.triggerOnResults(said("bir"))
        pass()
        val second = listen()
        assertSame(first, ear)
        second.cancel()
        pass()
        listen()
        assertNotSame(first, ear)
    }

    @Test
    fun `kopmus baglanti bir kez yenilenir`() {
        listen()
        val first = ear
        shadow.triggerOnResults(said("bir"))
        pass()
        val job = listen()
        shadow.triggerOnError(SpeechRecognizer.ERROR_SERVER_DISCONNECTED)
        pass()
        assertNotSame(first, ear)
        assertTrue(job.isActive && words.isEmpty())
        shadow.triggerOnError(SpeechRecognizer.ERROR_SERVER_DISCONNECTED)
        pass()
        assertEquals(1, words.size)
        assertFalse(job.isActive)
    }

    private fun phoneKnows(installed: Boolean) {
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
        engine.prepare(Language.Turkish)
        val support = RecognitionSupport.Builder().addSupportedOnDeviceLanguage("tr-TR")
        if (installed) support.addInstalledOnDeviceLanguage("tr-TR")
        shadow.triggerSupportResult(support.build())
        pass()
    }

    @Test
    fun `paketi inmemis dil icin hizlandirma onerilir`() {
        assertFalse(engine.canSpeedUp(Language.Turkish))
        phoneKnows(installed = false)
        assertTrue(engine.canSpeedUp(Language.Turkish))
    }

    @Test
    fun `telefondaki taniyici beceremezse eskisine doner ve bir daha denemez`() {
        phoneKnows(installed = true)
        assertFalse(engine.canSpeedUp(Language.Turkish))
        val job = listen()
        val phone = ear
        shadow.triggerOnError(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)
        pass()
        assertNotSame(phone, ear)
        assertTrue(job.isActive && words.isEmpty())
        val usual = ear
        shadow.triggerOnResults(said("merhaba"))
        pass()
        assertEquals(listOf(Final("merhaba")), words)
        listen()
        assertSame("doğrudan çalışanla başlar", usual, ear)
    }

    @Test
    fun `sessiz oda telefondaki taniyiciyi gozden dusurmez, anlamamasi dusurur`() {
        phoneKnows(installed = true)
        listen()
        val phone = ear
        fun nothing(level: Float) = repeat(2) {
            listen()
            shadow.triggerOnRmsChanged(level)
            shadow.triggerOnError(SpeechRecognizer.ERROR_NO_MATCH)
            pass()
        }
        shadow.triggerOnResults(said("bir"))
        pass()
        nothing(level = -2f)
        listen().cancel()
        pass()
        assertSame("sessizlikten sonra da telefondaki", phone, ear)
        nothing(level = 9f)
        val last = ear
        listen()
        assertNotSame(last, ear)
    }

    @Test
    fun `gec kapanan eski dinleme yenisini kesmez`() {
        val old = listen()
        val job = listen()
        old.cancel()
        pass()
        assertFalse(shadow.isDestroyed)
        engine.finish()
        shadow.triggerOnResults(said("yeni"))
        pass()
        assertEquals(listOf(Final("yeni")), words)
        assertFalse(job.isActive)
    }

    @Test
    fun `hizmet yoksa nedenini soyler`() {
        shadowOf(app.packageManager).removeService(ComponentName("com.ornek.tanima", "com.ornek.tanima.Hizmet"))
        val job = listen()
        assertEquals(listOf(Failed(SpeechFailure.Unavailable)), words)
        assertFalse(job.isActive)
    }
}
