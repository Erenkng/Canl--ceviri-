package com.erenkng.canliceviri

import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.erenkng.canliceviri.data.SqliteHistoryStore
import com.erenkng.canliceviri.data.SqlitePhraseStore
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Gerçek uygulamayı gerçek parçalarıyla açar. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w384dp-h832dp-420dpi")
class AppTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private fun waitFor(text: String) {
        rule.waitUntil(5000) { rule.onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun `uygulama acilir, modlar ve ayarlar calisir`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("Speak English")
            rule.onNodeWithText("Türkçe paketini indir", substring = true).assertIsDisplayed()
            rule.onNodeWithContentDescription("Çevir").performClick()
            waitFor("Çeviri burada görünecek.")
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
        ActivityScenario.launch<MainActivity>(intent).use { waitFor("Kapı nerede?") }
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
    fun `hazir cumleler cubuktan acilir`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("Speak English")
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
