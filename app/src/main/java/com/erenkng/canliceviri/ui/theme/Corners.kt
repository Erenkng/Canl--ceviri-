package com.erenkng.canliceviri.ui.theme

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Köşe kuralı: içteki parça, dıştakinden aradaki boşluk kadar daha az yuvarlaktır.
 * Aynı yarıçap kullanılırsa boşluk köşede kalınlaşır. Yarıçapları elle yazma, buradan türet.
 */
object Corners {
    val Panel = 34.dp
    val Gap = 8.dp
    val PanelInset = 12.dp
    val BarInset = 5.dp

    val InPanel = inside(Panel, PanelInset)
    val Bar = 27.dp
    val InBar = inside(Bar, BarInset)
    val Sheet = 34.dp
    val SheetInset = 16.dp
    val InSheet = inside(Sheet, SheetInset)

    fun inside(outer: Dp, gap: Dp): Dp = (outer - gap).coerceAtLeast(4.dp)
}

/** Kenardan köşeye ani geçiş yerine yavaş yavaş kıvrılan köşe. */
data class SmoothCorners(val radius: Dp, val smoothing: Float = 0.6f) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(Path().apply { smoothRect(Rect(0f, 0f, size.width, size.height), with(density) { radius.toPx() }, smoothing) })
}

fun Path.smoothRect(rect: Rect, wantedRadius: Float, wantedSmoothing: Float = 0.6f) {
    val half = min(rect.width, rect.height) / 2f
    val r = min(wantedRadius, half)
    if (r <= 0f) {
        addRect(rect)
        return
    }
    // Düğme alçaksa yumuşatmaya yer kalmaz; yarıçapı koru, yumuşatmayı azalt.
    val s = min(wantedSmoothing, (half / r - 1f).coerceAtLeast(0f))
    val p = (1f + s) * r
    val rad = (PI / 180.0).toFloat()
    val sweep = 90f * (1f - s)
    val arc = sin(sweep / 2f * rad) * r * sqrt(2f)
    val chord = r * tan(45f * s / 2f * rad)
    val c = chord * cos(45f * s * rad)
    val d = c * tan(45f * s * rad)
    val b = (p - arc - c - d) / 3f
    val a = 2f * b
    val (l, t) = rect.left to rect.top
    val (rt, bt) = rect.right to rect.bottom

    moveTo(rt - p, t)
    relativeCubicTo(a, 0f, a + b, 0f, a + b + c, d)
    arcTo(Rect(rt - 2 * r, t, rt, t + 2 * r), 270f + 45f * s, sweep, false)
    relativeCubicTo(d, c, d, b + c, d, a + b + c)
    lineTo(rt, bt - p)
    relativeCubicTo(0f, a, 0f, a + b, -d, a + b + c)
    arcTo(Rect(rt - 2 * r, bt - 2 * r, rt, bt), 45f * s, sweep, false)
    relativeCubicTo(-c, d, -(b + c), d, -(a + b + c), d)
    lineTo(l + p, bt)
    relativeCubicTo(-a, 0f, -(a + b), 0f, -(a + b + c), -d)
    arcTo(Rect(l, bt - 2 * r, l + 2 * r, bt), 90f + 45f * s, sweep, false)
    relativeCubicTo(-d, -c, -d, -(b + c), -d, -(a + b + c))
    lineTo(l, t + p)
    relativeCubicTo(0f, -a, 0f, -(a + b), d, -(a + b + c))
    arcTo(Rect(l, t, l + 2 * r, t + 2 * r), 180f + 45f * s, sweep, false)
    relativeCubicTo(c, -d, b + c, -d, a + b + c, -d)
    close()
}
