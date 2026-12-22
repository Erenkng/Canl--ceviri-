package com.erenkng.canliceviri.ui.stage

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.util.lerp
import com.erenkng.canliceviri.ui.theme.Corners
import com.erenkng.canliceviri.ui.theme.Palette
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

// Logonun ölçüleri; acilis_logosu.xml ile aynı. Telefon onu 288 dp'lik kutuya 1536 birim olarak çizer.
internal const val LOGO_BOX = 288f
private const val LOGO_UNIT = LOGO_BOX / 1536f
private const val OUTER = 286 * LOGO_UNIT
private const val INNER = 128 * LOGO_UNIT
private const val STROKE = 92 * LOGO_UNIT

internal const val RING = 460f
private const val FLIGHT = 800f
private const val END = RING + FLIGHT

/**
 * Uygulamanın açılışı. Logodaki iç içe halkalar ekranın kendi köşeleridir: dış halka panelin,
 * iç halka içindeki düğmenin köşesi olur. Üst soldaki çift birinci panele, alt sağdaki ikinciye uçar.
 */
@Stable
class Intro(done: Boolean = true) {
    private var clock by mutableFloatStateOf(if (done) END else 0f)
    private val arrived = CompletableDeferred<Unit>()
    private val handover = CompletableDeferred<Unit>()
    private var logo by mutableStateOf<Rect?>(null)

    val running by derivedStateOf { clock < END }

    /** Önde hâlâ telefonun açılış ekranı var; uygulamanın logosu altında, kıpırdamadan bekliyor. */
    var waiting by mutableStateOf(!done)
        private set

    /** Dış halkanın iç halkadan ayrılması. */
    internal val ring get() = FastOutSlowInEasing.transform((clock / RING).coerceIn(0f, 1f))
    private val time get() = ((clock - RING) / FLIGHT).coerceIn(0f, 1f)

    /** 0: logo ortada, 1: iki panel yerinde. */
    internal val flight get() = Fly.transform(time)

    /** Zemin dokusu, paneller ve ışık. */
    internal val surface get() = ramp(time / 0.42f)

    /** Panellerin içindekiler. */
    val content get() = ramp((time - 0.42f) / 0.5f)

    /** Halkalar kenara varınca ışık bütün çerçevede parlar. */
    internal val burst get() = 0.6f * sin(ramp((time - 0.12f) / 0.88f) * PI.toFloat())
    internal val ringAlpha get() = 1f - ramp((time - 0.5f) / 0.4f)

    /** Telefonun açılış ekranı uygulamaya geçti; [takeOver] gelene kadar başlama. */
    fun expect() {
        arrived.complete(Unit)
    }

    /**
     * Perde kalkmadan önce uygulamanın logosu oradakinin tıpkısı olur.
     * @param logo oradaki logonun kutusu, dp
     * @param opened halkalar orada açıldı mı; Android 11 ve öncesinde duran bir resimdir
     */
    fun match(logo: Rect?, opened: Boolean) {
        if (!waiting) return
        this.logo = logo
        if (opened) clock = RING
    }

    /** Telefonun açılış ekranı kalktı, hareket buradan sürer. */
    fun takeOver() {
        waiting = false
        expect()
        handover.complete(Unit)
    }

    /** Açılış ekranından haber gelmezse, örneğin telefon onu hiç göstermediyse, kendiliğinden başlar. */
    suspend fun play() {
        if (!running) return
        if (withTimeoutOrNull(1000) { arrived.await() } != null) handover.await()
        waiting = false
        val from = clock
        animate(from, END, animationSpec = tween((END - from).roundToInt(), easing = LinearEasing)) { now, _ -> clock = now }
        clock = END
    }

    private fun center(screen: Size) = logo?.center ?: Offset(screen.width / 2, screen.height / 2)
    internal val scale get() = (logo?.width ?: LOGO_BOX) / LOGO_BOX

    /** Panelin o anki yeri: logonun kendi çeyreğinden asıl yerine büyür. Tek panel varsa iki çeyrek de onundur. */
    internal fun grow(rect: Rect, first: Boolean, second: Boolean, screen: Size): Rect {
        if (!running || rect.isEmpty) return rect
        val c = center(screen)
        val r = OUTER * scale
        val from = Rect(if (first) c.x - r else c.x, if (first) c.y - r else c.y, if (second) c.x + r else c.x, if (second) c.y + r else c.y)
        return lerp(from, rect, flight)
    }

    companion object {
        val Done = Intro()
        private val Fly = CubicBezierEasing(0.4f, 0f, 0.12f, 1f)
    }
}

private fun ramp(x: Float): Float {
    val c = x.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}

/** [first] ve [second]: halka çiftlerinin köşesine oturduğu panellerin o anki yeri, dp. */
internal fun DrawScope.introRings(intro: Intro, first: Rect, second: Rect, palette: Palette) {
    val alpha = intro.ringAlpha
    if (alpha <= 0f) return
    val t = intro.flight
    val corner = lerp(OUTER * intro.scale, Corners.Panel.value, t)
    val outer = corner * lerp(INNER / OUTER, 1f, intro.ring)
    val inner = lerp(INNER * intro.scale, Corners.InPanel.value, t)
    val thick = lerp(STROKE * intro.scale, 3f, t)
    val outerThick = thick * lerp(INNER / OUTER, 1f, intro.ring)
    val upper = first.topLeft + Offset(corner, corner)
    val lower = second.bottomRight - Offset(corner, corner)
    ring(upper, outer, outerThick, palette.ink.copy(alpha = alpha), true, (first.width - 2 * outer) * t, (first.height - 2 * outer) * t)
    ring(upper, inner, thick, palette.ink.copy(alpha = alpha), true)
    ring(lower, outer, outerThick, palette.action.copy(alpha = alpha), false, (second.width - 2 * outer) * t, (second.height - 2 * outer) * t)
    ring(lower, inner, thick, palette.action.copy(alpha = alpha), false)
}

/** Çeyrek halka; uçlarından [across] ve [down] kadar düz uzar. Ölçüler dp. */
private fun DrawScope.ring(center: Offset, radius: Float, thick: Float, color: Color, upper: Boolean, across: Float = 0f, down: Float = 0f) {
    val way = if (upper) 1f else -1f
    val path = Path().apply {
        moveTo((center.x + way * across.coerceAtLeast(0f)) * density, (center.y - way * radius) * density)
        lineTo(center.x * density, (center.y - way * radius) * density)
        arcTo(Rect(center * density, radius * density), if (upper) 270f else 90f, -90f, false)
        lineTo((center.x - way * radius) * density, (center.y + way * down.coerceAtLeast(0f)) * density)
    }
    drawPath(path, color, style = Stroke(thick * density, cap = StrokeCap.Round))
}

/** Logonun kendisi, ortasına bir simge sığacak kadar ince. [voice] ile halkalar dışa doğru nefes alır. */
internal fun DrawScope.logo(palette: Palette, scale: Float, voice: Float) {
    val c = center / density
    val thick = STROKE * scale * 0.72f
    for ((upper, color) in listOf(true to palette.ink, false to palette.action)) {
        ring(c, OUTER * scale * (1f + 0.12f * voice), thick * (1f - 0.3f * voice), color, upper)
        ring(c, INNER * scale * (1.16f + 0.05f * voice), thick, color, upper)
    }
}
