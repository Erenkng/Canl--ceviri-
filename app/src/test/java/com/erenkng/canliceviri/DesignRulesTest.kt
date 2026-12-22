package com.erenkng.canliceviri

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.erenkng.canliceviri.ui.stage.EdgeLight
import com.erenkng.canliceviri.ui.stage.LightState
import com.erenkng.canliceviri.ui.theme.Corners
import com.erenkng.canliceviri.ui.theme.Material
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DesignRulesTest {
    private fun contrast(a: Color, b: Color): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05f) / (lo + 0.05f)
    }

    @Test
    fun `icteki kose distakinden bosluk kadar az yuvarlak`() {
        assertEquals(Corners.Panel - Corners.PanelInset, Corners.InPanel)
        assertEquals(Corners.Bar - Corners.BarInset, Corners.InBar)
        assertEquals(Corners.Sheet - Corners.SheetInset, Corners.InSheet)
        assertEquals("boşluk yarıçaptan büyükse köşe kaybolmaz", 4.dp, Corners.inside(6.dp, 20.dp))
    }

    @Test
    fun `butun malzemelerde yazi okunur`() {
        for (m in Material.entries) for (p in listOf(m.light, m.dark)) {
            val name = "${m.title} ${if (p.dark) "koyu" else "açık"}"
            for (back in listOf(p.ground, p.panel, p.other)) {
                assertTrue("$name yazı", contrast(p.ink, back) >= 7f)
                assertTrue("$name soluk yazı ${contrast(p.muted, back)}", contrast(p.muted, back) >= 4.5f)
            }
            assertTrue("$name düğme", contrast(p.onAction, p.action) >= 4.5f)
        }
    }

    @Test
    fun `isik kenarda toplanir ve orta temiz kalir`() {
        val colors = Material.Yosun.glow.map { it.toArgb() and 0xFFFFFF }.toIntArray()
        for ((w, h) in listOf(384f to 832f, 820f to 740f, 412f to 372f)) {
            val light = EdgeLight(w, h, 40f)
            for (voice in listOf(0f, 1f)) for (time in listOf(0f, 3f, 11f, 40f)) {
                light.render(LightState(time, mine = 1f, theirs = 0f, voice = voice, wide = false), colors, false)
                fun alpha(x: Float, y: Float) = light.glow[(y * light.rows).toInt() * light.columns + (x * light.columns).toInt()] ushr 24
                assertTrue("orta temiz $w $h $voice $time: ${alpha(0.5f, 0.45f)}", alpha(0.5f, 0.45f) < 12)
                assertTrue("alt kenar yanar", alpha(0.5f, 0.99f) > 120)
                assertTrue("susan tarafta ışık yok", alpha(0.5f, 0.02f) < 8)
            }
        }
    }
}
