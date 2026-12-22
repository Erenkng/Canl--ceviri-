package com.erenkng.canliceviri.ui.stage

import androidx.compose.ui.geometry.Rect
import com.erenkng.canliceviri.Mode
import kotlin.math.max
import kotlin.math.min

/** Ekranı bölen kıvrım; ölçüler dp. */
data class Fold(val bounds: Rect, val vertical: Boolean, val halfOpen: Boolean, val separating: Boolean)

enum class StageLayout {
    /** Normal telefon: iki yarı üst üste. */
    Stacked,

    /** Açık katlanır, tablet ya da yan çevrilmiş telefon: iki yarı yan yana. */
    Wide,

    /** Yarı kapalı katlanır masada dururken: okuma üstte, konuşma altta. */
    Tabletop,

    /** Bölünmüş ekrandaki küçük pencere. */
    Compact,

    /** Katlı telefonun arka kapağı: yalnız okuma. */
    Cover,
}

fun stageLayout(width: Float, height: Float, fold: Fold?, multiWindow: Boolean): StageLayout = when {
    fold != null && !fold.vertical && fold.halfOpen -> StageLayout.Tabletop
    fold != null && fold.vertical && fold.separating -> StageLayout.Wide
    width < 520 && height < 520 -> if (multiWindow) StageLayout.Compact else StageLayout.Cover
    height < 520 && width < 600 -> StageLayout.Compact
    width >= 600 -> StageLayout.Wide
    else -> StageLayout.Stacked
}

data class Insets(val left: Float = 0f, val top: Float = 0f, val right: Float = 0f, val bottom: Float = 0f, val keyboard: Float = 0f)

/** Üç parçanın dp cinsinden yeri. Boş dikdörtgen, parçanın o düzende görünmediği anlamına gelir. */
data class StageRects(val mine: Rect, val theirs: Rect, val bar: Rect) {
    val theirsVisible get() = theirs.height > 1f
    val barVisible get() = bar.height > 1f
}

const val GAP = 8f
const val BAR_HEIGHT = 54f
private const val BAR_MAX_WIDTH = 460f

/** İşaret bölümünde kamera, telefonun çektiği 3:4 görüntünün boyuna uyar ama yazıya da yer bırakır. */
private const val CAMERA_SHARE = 0.62f

fun stageRects(layout: StageLayout, mode: Mode, width: Float, height: Float, insets: Insets, fold: Fold?): StageRects {
    val left = insets.left + GAP
    val right = width - insets.right - GAP
    val top = max(insets.top, GAP)
    val typing = insets.keyboard > insets.bottom
    // Hareketle gezinmede paneller ekranın kendi köşesine oturur; üç düğmede çubuğun üstünde kalır.
    val gestures = insets.bottom <= 32f
    val bottom = height - when {
        typing -> insets.keyboard + GAP
        gestures -> GAP
        else -> insets.bottom
    }
    val barBottom = height - max(insets.bottom, GAP)
    val center = (left + right) / 2
    val barWidth = min(right - left, BAR_MAX_WIDTH)
    fun bar(top: Float) = Rect(center - barWidth / 2, top, center + barWidth / 2, top + BAR_HEIGHT)
    val noBar = Rect(center, bottom, center, bottom)

    if (mode == Mode.Sign) {
        // Kamera karşındakinin yerindedir, yazı senin yerinde; çubuk çekilir.
        val hinge = fold?.bounds
        val away = noBar.translate(0f, height - bottom + GAP)
        return when (layout) {
            StageLayout.Wide -> {
                val middle = hinge?.takeIf { fold.vertical }?.center?.x ?: center
                val half = max(hinge?.takeIf { fold.vertical }?.width ?: 0f, GAP) / 2
                StageRects(Rect(left, top, middle - half, bottom), Rect(middle + half, top, right, bottom), away)
            }
            StageLayout.Tabletop -> {
                checkNotNull(hinge)
                val upper = min(hinge.top, hinge.center.y - GAP / 2)
                StageRects(Rect(left, max(hinge.bottom, hinge.center.y + GAP / 2), right, bottom), Rect(left, top, right, upper), away)
            }
            else -> {
                val share = if (layout == StageLayout.Stacked) CAMERA_SHARE else 0.5f
                val cut = top + min((right - left) * 4 / 3, (bottom - top) * share)
                StageRects(Rect(left, cut + GAP, right, bottom), Rect(left, top, right, cut), away)
            }
        }
    }

    return when (layout) {
        StageLayout.Cover, StageLayout.Compact ->
            StageRects(Rect(left, top, right, bottom), Rect(left, top, right, top), noBar)

        StageLayout.Stacked -> if (mode == Mode.Listen) {
            val bar = bar(barBottom - BAR_HEIGHT)
            StageRects(Rect(left, top, right, bar.top - GAP), Rect(left, top, right, top), bar)
        } else if (typing) {
            // Klavye açıkken yer dar: çubuk çekilir, yazdığın ve çevirisi kalır.
            val middle = (top + bottom) / 2
            StageRects(Rect(left, middle + GAP / 2, right, bottom), Rect(left, top, right, middle - GAP / 2), noBar.translate(0f, middle - bottom))
        } else {
            val middle = (top + bottom) / 2
            val bar = bar(middle - BAR_HEIGHT / 2)
            StageRects(Rect(left, bar.bottom + GAP, right, bottom), Rect(left, top, right, bar.top - GAP), bar)
        }

        StageLayout.Wide -> {
            val bar = if (typing) noBar else bar(barBottom - BAR_HEIGHT)
            val panelBottom = if (typing) bottom else bar.top - GAP
            val hinge = fold?.takeIf { it.vertical }?.bounds
            val middle = hinge?.center?.x ?: center
            val half = max(hinge?.width ?: 0f, GAP) / 2
            StageRects(Rect(left, top, middle - half, panelBottom), Rect(middle + half, top, right, panelBottom), bar)
        }

        StageLayout.Tabletop -> {
            val hinge = checkNotNull(fold).bounds
            val upper = Rect(left, top, right, min(hinge.top, hinge.center.y - GAP / 2))
            val lowerTop = max(hinge.bottom, hinge.center.y + GAP / 2)
            val bar = if (typing) noBar else bar(lowerTop)
            val lower = Rect(left, if (typing) lowerTop else bar.bottom + GAP, right, bottom)
            // Dinlerken çeviri dik duran üst yarıya geçer.
            if (mode == Mode.Listen) StageRects(mine = upper, theirs = lower, bar = bar)
            else StageRects(mine = lower, theirs = upper, bar = bar)
        }
    }
}
