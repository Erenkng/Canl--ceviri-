package com.erenkng.canliceviri

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import com.erenkng.canliceviri.ui.stage.BAR_HEIGHT
import com.erenkng.canliceviri.ui.stage.Fold
import com.erenkng.canliceviri.ui.stage.GAP
import com.erenkng.canliceviri.ui.stage.Insets
import com.erenkng.canliceviri.ui.stage.Intro
import com.erenkng.canliceviri.ui.stage.StageLayout
import com.erenkng.canliceviri.ui.stage.stageLayout
import com.erenkng.canliceviri.ui.stage.stageRects
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StageGeometryTest {
    private val phone = Insets(top = 36f, bottom = 24f)
    private val bookFold = Fold(Rect(410f, 0f, 410f, 740f), vertical = true, halfOpen = false, separating = true)
    private val flex = Fold(Rect(0f, 430f, 384f, 430f), vertical = false, halfOpen = true, separating = true)

    @Test
    fun `her ekran kendi duzenini alir`() {
        assertEquals(StageLayout.Stacked, stageLayout(384f, 832f, null, false))
        assertEquals("yan çevrilmiş telefon", StageLayout.Wide, stageLayout(832f, 384f, null, false))
        assertEquals("açık katlanır", StageLayout.Wide, stageLayout(820f, 740f, bookFold, false))
        assertEquals("masada yarı kapalı", StageLayout.Tabletop, stageLayout(384f, 860f, flex, false))
        assertEquals("arka kapak", StageLayout.Cover, stageLayout(412f, 372f, null, false))
        assertEquals("bölünmüş ekran kapak sanılmaz", StageLayout.Compact, stageLayout(384f, 400f, null, true))
        assertEquals("düz açık kapaklı telefon", StageLayout.Stacked, stageLayout(384f, 860f, flex.copy(halfOpen = false), false))
    }

    private val screens = listOf(
        Triple(360f to 640f, null, phone), Triple(384f to 832f, null, phone), Triple(832f to 384f, null, Insets(36f, 0f, 0f, 24f)),
        Triple(820f to 740f, bookFold, phone), Triple(384f to 860f, flex, phone), Triple(384f to 832f, null, phone.copy(bottom = 48f)),
        Triple(384f to 832f, null, phone.copy(keyboard = 300f)), Triple(820f to 740f, bookFold, phone.copy(keyboard = 280f)),
    )

    @Test
    fun `parcalar hicbir ekranda ust uste binmez ve tasmaz`() {
        for ((size, fold, insets) in screens) for (mode in Mode.entries) {
            val (w, h) = size
            val r = stageRects(stageLayout(w, h, fold, false), mode, w, h, insets, fold)
            val seen = buildList {
                add(r.mine)
                if (r.theirsVisible) add(r.theirs)
                if (r.barVisible) add(r.bar)
            }
            val name = "$size $mode $r"
            seen.forEach { assertTrue(name, it.left >= 0 && it.top >= insets.top && it.right <= w && it.bottom <= h && it.width > 0 && it.height > 0) }
            for (a in seen) for (b in seen) if (a !== b) assertFalse(name, a.overlaps(b))
        }
    }

    @Test
    fun `tanitim bitip uygulama acilirken paneller kipirdamaz`() {
        for ((size, fold, insets) in screens) {
            val (w, h) = size
            fun rects(mode: Mode) = stageRects(stageLayout(w, h, fold, false), mode, w, h, insets, fold)
            assertEquals("$size", rects(Mode.Face), rects(Conversation().mode))
        }
    }

    @Test
    fun `kivrima hicbir parca denk gelmez`() {
        val wide = Fold(Rect(400f, 0f, 420f, 740f), vertical = true, halfOpen = false, separating = true)
        val r = stageRects(StageLayout.Wide, Mode.Face, 820f, 740f, phone, wide)
        assertTrue(r.mine.right <= 400f && r.theirs.left >= 420f)
        val t = stageRects(StageLayout.Tabletop, Mode.Face, 384f, 860f, phone, flex)
        assertTrue(t.theirs.bottom <= 430f && t.bar.top >= 430f)
    }

    @Test
    fun `karsilikli modda iki yari esit ve cubuk ortada`() {
        val r = stageRects(StageLayout.Stacked, Mode.Face, 384f, 832f, phone, null)
        assertEquals(r.theirs.height, r.mine.height, 0.01f)
        assertEquals(GAP, r.bar.top - r.theirs.bottom, 0.01f)
        assertEquals(GAP, r.mine.top - r.bar.bottom, 0.01f)
        assertEquals(BAR_HEIGHT, r.bar.height, 0.01f)
    }

    @Test
    fun `acilista paneller logonun ceyreklerinden buyur`() {
        val screen = Size(384f, 832f)
        val r = stageRects(StageLayout.Stacked, Mode.Face, 384f, 832f, phone, null)
        val intro = Intro(done = false)
        intro.takeOver()
        val upper = intro.grow(r.theirs, first = true, second = false, screen)
        val lower = intro.grow(r.mine, first = false, second = true, screen)
        assertEquals("iki çeyrek logonun ortasında buluşur", upper.bottomRight, lower.topLeft)
        assertEquals(Offset(192f, 416f), lower.topLeft)
        assertEquals(upper.size, lower.size)
        assertEquals("açılış bitince yerinden oynatmaz", r.mine, Intro.Done.grow(r.mine, first = false, second = true, screen))
    }
}
