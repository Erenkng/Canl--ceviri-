package com.erenkng.canliceviri

import android.Manifest
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.erenkng.canliceviri.data.DataStoreSettings
import com.erenkng.canliceviri.data.Settings
import com.erenkng.canliceviri.data.SqliteHistoryStore
import com.erenkng.canliceviri.data.SqlitePhraseStore
import com.erenkng.canliceviri.data.SqliteSignStore
import com.erenkng.canliceviri.engine.sign.SignShape
import com.erenkng.canliceviri.engine.sign.TaughtSign
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Gerçek uygulamayı gerçek parçalarıyla açar. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w384dp-h832dp-420dpi")
class AppTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    /** Ayar deposu süreçte tek; önceki testin seçimleri sonrakine geçmesin. */
    @Before
    fun freshSettings() = runBlocking { DataStoreSettings(ApplicationProvider.getApplicationContext()).update { Settings() } }

    private fun waitFor(text: String) {
        rule.waitUntil(5000) { rule.onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun click(text: String) = rule.onNodeWithText(text).performClick()

    /** Açılış animasyonu sürerken ekran dokunuşları yok sayar. */
    private fun waitForOpening(text: String) {
        waitFor(text)
        rule.mainClock.advanceTimeBy(2600)
    }

    /** Uygulamanın açıldığı Çevir bölümünden bir yazı. */
    private val home = "Çeviri burada görünecek."

    /** Tanıtımı atlayıp uygulamaya geçer. */
    private fun enter() {
        waitForOpening("Atla")
        click("Atla")
        waitFor(home)
    }

    @Test
    fun `ilk acilista tanitim adim adim gezilir, sonraki acilista cikmaz`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForOpening("Merhaba")
            click("Başlayalım")
            waitFor("Hangi dilleri kullanacaksın?")
            rule.onNodeWithText("Türkçe paketi bir kez iner", substring = true).assertIsDisplayed()
            click("Sonra")
            waitFor("Bir renk seç")
            click("Kil ve kehribar")
            click("Devam et")
            waitFor("Sıra mikrofonda")
            rule.onNodeWithContentDescription("Geri").performClick()
            waitFor("Bir renk seç")
            click("Devam et")
            waitFor("Mikrofona izin ver")
            click("Atla")
            waitFor(home)
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForOpening(home)
            rule.onNodeWithText("Atla").assertDoesNotExist()
            rule.onNodeWithContentDescription("Ayarlar").performClick()
            waitFor("Tanıtımı yeniden izle")
            rule.onNodeWithText("Tanıtımı yeniden izle").performScrollTo().performClick()
            waitFor("Başlayalım")
        }
    }

    @Test
    fun `mikrofon izni varsa tanitim yeniden sormaz`() {
        val app = ApplicationProvider.getApplicationContext<CeviriApp>()
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForOpening("Başlayalım")
            click("Başlayalım")
            waitFor("Sonra")
            click("Sonra")
            waitFor("Bir renk seç")
            click("Devam et")
            waitFor("Her şey hazır")
            rule.waitUntil(5000) { rule.onAllNodes(androidx.compose.ui.test.hasText("Atla")).fetchSemanticsNodes().isEmpty() }
            click("Başla")
            waitFor(home)
        }
    }

    @Test
    fun `uygulama acilir, modlar ve ayarlar calisir`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            enter()
            rule.onNodeWithText("Türkçe paketini indir", substring = true).assertIsDisplayed()
            rule.onNodeWithContentDescription("Karşılıklı").performClick()
            waitFor("Speak English")
            rule.onNodeWithContentDescription("Dinle").performClick()
            waitFor("Karşındaki konuşsun, çevirisi burada aksın.")
            rule.onNodeWithContentDescription("Ayarlar").performClick()
            waitFor("Yosun ve sis")
        }
    }

    @Test
    fun `baska uygulamada secilen metin cevire gelir`() {
        val intent = Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
            .setAction(Intent.ACTION_PROCESS_TEXT).putExtra(Intent.EXTRA_PROCESS_TEXT, "Kapı nerede?")
        ActivityScenario.launch<MainActivity>(intent).use {
            waitFor("Kapı nerede?")
            // Çevirisini bekleyen kişinin önüne tanıtım çıkmaz.
            rule.onNodeWithText("Atla").assertDoesNotExist()
        }
    }

    @Test
    fun `yazarken baska uygulamadan metin gelirse klavye onunu kapatmaz`() {
        ActivityScenario.launch(MainActivity::class.java).use { app ->
            enter()
            val field = rule.onNodeWithContentDescription("Yaz, yapıştır ya da söyle")
            field.performClick()
            field.assertIsFocused()
            val shared = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Kapı nerede?")
            app.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, shared) }
            waitFor("Kapı nerede?")
            field.assertIsNotFocused()
        }
    }

    @Test
    fun `hazir cumleler kaydedilir, cevirisiyle silinir`() = runTest {
        val store = SqlitePhraseStore(ApplicationProvider.getApplicationContext())
        val starters = store.all().size
        assertTrue(starters > 0)
        repeat(2) { store.add("Fıstığa alerjim var", Language.Turkish) }
        val added = store.all().first()
        assertEquals("aynı cümle iki kez girmez", starters + 1, store.all().size)
        store.keepTranslation(added.id, Language.Arabic, "eski")
        store.keepTranslation(added.id, Language.Arabic, "لدي حساسية من الفول السوداني")
        assertEquals(mapOf(Language.Arabic to "لدي حساسية من الفول السوداني"), store.all().first().translations)
        store.delete(added.id)
        store.keepTranslation(added.id, Language.English, "geç kalan çeviri")
        assertEquals(starters, store.all().size)
    }

    @Test
    fun `isaret bolumu simgesinden acilir, girilen yere kapanir`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            enter()
            rule.onNodeWithContentDescription("İşaret dili").performClick()
            waitFor("Kameraya izin ver")
            rule.onNodeWithContentDescription("Karşılıklı").assertDoesNotExist()
            rule.onNodeWithContentDescription("İşaret sözlüğü").performClick()
            rule.waitUntil(5000) { rule.onNodeWithContentDescription("Bu işareti öğret").isDisplayed() }
            rule.onNodeWithContentDescription("Anlamını yaz, örneğin merhaba").performTextInput("Fıstık")
            rule.onNodeWithContentDescription("Bu işareti öğret").performClick()
            waitFor("“Fıstık” işaretini göster")
            it.onActivity { activity -> activity.onBackPressedDispatcher.onBackPressed() }
            waitFor("Henüz bildiği işaret yok. Önce birkaçını öğret.")
            rule.onNodeWithContentDescription("İşaret dilinden çık").performClick()
            waitFor(home)
        }
    }

    @Test
    fun `simge kisayolu isaret bolumunu acar`() {
        val intent = Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java).setAction("com.erenkng.canliceviri.ISARET")
        ActivityScenario.launch<MainActivity>(intent).use { waitFor("Kameraya izin ver") }
        val shortcuts = ApplicationProvider.getApplicationContext<CeviriApp>().resources.getXml(R.xml.kisayollar)
        val actions = generateSequence { shortcuts.next().takeIf { it != org.xmlpull.v1.XmlPullParser.END_DOCUMENT } }
            .filter { it == org.xmlpull.v1.XmlPullParser.START_TAG && shortcuts.name == "intent" }
            .map { shortcuts.getAttributeValue("http://schemas.android.com/apk/res/android", "action") }.toList()
        assertEquals(listOf(intent.action), actions)
    }

    @Test
    fun `ogretilen isaret saklanir, yeniden ogretilince yenilenir`() = runTest {
        val store = SqliteSignStore(ApplicationProvider.getApplicationContext())
        fun shape(value: Float) = SignShape(FloatArray(SignShape.STEPS * SignShape.STRIDE) { if (it % 7 == 0) Float.NaN else value + it })
        store.teach(TaughtSign("su", List(3) { shape(it.toFloat()) }))
        store.teach(TaughtSign("çay", listOf(shape(9f))))
        store.teach(TaughtSign("su", listOf(shape(5f), shape(6f))))
        val all = SqliteSignStore(ApplicationProvider.getApplicationContext()).all()
        assertEquals("son öğretilen başta", listOf("su", "çay"), all.map { it.meaning })
        assertEquals(2, all[0].samples.size)
        assertEquals(setOf(5f, 6f).map { v -> shape(v).values.toList() }.toSet(), all[0].samples.map { it.values.toList() }.toSet())
        store.forget("su")
        assertEquals(listOf("çay"), store.all().map { it.meaning })
    }

    @Test
    fun `hazir cumleler cubuktan acilir`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            enter()
            rule.onNodeWithContentDescription("Hazır cümleler").performClick()
            waitFor("Bu ne kadar?")
        }
    }

    @Test
    fun `gecmis kaydedilir ve silinir`() = runTest {
        val store = SqliteHistoryStore(ApplicationProvider.getApplicationContext())
        val first = store.add(Turn(-1, 1, Side.Mine, Language.Turkish, Language.Arabic, "Teşekkürler", "شكراً"))
        val second = store.add(Turn(-1, 2, Side.Theirs, Language.Japanese, Language.Turkish, "はい", "Evet"))
        assertEquals(listOf(second, first), store.all())
        store.delete(first.id)
        assertEquals(listOf(second), store.all())
        store.clear()
        assertEquals(emptyList<Turn>(), store.all())
    }
}
