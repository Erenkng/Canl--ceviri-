package com.erenkng.canliceviri

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.erenkng.canliceviri.data.ThemeChoice
import com.erenkng.canliceviri.ui.stage.CoverState
import com.erenkng.canliceviri.ui.stage.Insets
import com.erenkng.canliceviri.ui.stage.ShowScreen
import com.erenkng.canliceviri.ui.stage.Stage
import com.erenkng.canliceviri.ui.stage.StageActions
import com.erenkng.canliceviri.ui.theme.CeviriTheme
import com.erenkng.canliceviri.ui.theme.Material
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Bölüm ya da ekran boyu değişirken arada ne göründüğüne kare kare bakar. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w384dp-h832dp-420dpi", application = android.app.Application::class)
class StageMotionTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf(Conversation(packs = mapOf(Language.Turkish to Pack.Ready), draft = "Nerede?", draftTranslation = "Where?"))

    private fun show() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CeviriTheme(Material.Yosun, ThemeChoice.Light) {
                Stage(state, { 0f }, StageActions(), Insets(top = 36f, bottom = 24f), null, false, true, CoverState.Unsupported)
            }
        }
        rule.mainClock.advanceTimeBy(1000)
    }

    private fun go(mode: Mode, eachFrame: () -> Unit = {}) {
        state = state.copy(mode = mode)
        repeat(60) {
            rule.mainClock.advanceTimeByFrame()
            eachFrame()
        }
    }

    /** Yazının ekrandaki yeri; ekranda yoksa null. */
    private fun place(text: String): Rect? =
        rule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot

    private fun lineHeight(text: String): Float {
        val results = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText(text, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.first().run { getLineBottom(0) - getLineTop(0) }
    }

    @Test
    fun `karsilikliya gecerken ust paneldeki yazi donmez`() {
        show()
        val translation = place("Where?")!!
        val button = mutableListOf<Rect>()
        go(Mode.Face) {
            place("Where?")?.let { assertEquals("giden yazı yerinde söner", translation, it) }
            place("Speak English")?.let { button += it }
        }
        val near = 10 * rule.density.density
        assertTrue("düğme hiç görünmedi", button.size > 10)
        button.forEach { assertTrue("gelen düğme yerinde belirir: $it, sonunda ${button.last()}", (it.center - button.last().center).getDistance() < near) }
    }

    @Test
    fun `dinleye gecerken kapanan panele yeni yazi gelmez`() {
        show()
        go(Mode.Listen) { rule.onAllNodesWithText("Duyulan sözler burada yazılır.").assertCountEquals(0) }
        go(Mode.Write) { rule.onAllNodesWithText("Duyulan sözler burada yazılır.").assertCountEquals(0) }
    }

    @Test
    fun `dinleden donunce dil adi kuculmus kalmaz`() {
        show()
        val before = lineHeight("İngilizce")
        go(Mode.Listen)
        go(Mode.Write)
        assertEquals(before, lineHeight("İngilizce"), 0.5f)
    }

    @Test
    fun `klavye kapaninca karsidakine gosterilen yazi buyur`() {
        val text = "Could you tell me where the nearest train station is and when the last train to the airport leaves?"
        var height by mutableStateOf(400.dp)
        var fresh by mutableStateOf(0)
        rule.setContent {
            CeviriTheme(Material.Yosun, ThemeChoice.Light) {
                Box(Modifier.fillMaxWidth().height(height)) { key(fresh) { ShowScreen(text, Language.English, {}, {}) } }
            }
        }
        val withKeyboard = lineHeight(text)
        height = 780.dp
        rule.waitForIdle()
        val grown = lineHeight(text)
        fresh++
        rule.waitForIdle()
        assertEquals("$withKeyboard olarak kaldı", lineHeight(text), grown, 0.5f)
        assertTrue(grown > withKeyboard)
    }
}
