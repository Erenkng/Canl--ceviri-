package com.erenkng.canliceviri.ui.stage

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Işığın o anki hâli. Şiddetler 0 ile 1, ses 0 ile 1 arasıdır. */
data class LightState(
    val time: Float,
    val mine: Float,
    val theirs: Float,
    val voice: Float,
    /** İki yarı yan yanaysa ışık alt ve üst yerine sol ve sağ kenarda toplanır. */
    val wide: Boolean,
)

/**
 * Ekranın kenarından içeri sızan ışığı küçük bir ızgarada hesaplar; ekran kartı onu büyütür.
 * Orta bölge her zaman boş kalır, böylece yazı okunur.
 */
class EdgeLight(widthDp: Float, heightDp: Float, cornerDp: Float) {
    val columns: Int
    val rows: Int
    val glow: IntArray
    val dots: IntArray

    private val scale = min(widthDp, heightDp) / 384f
    private val reach = scale.coerceIn(0.75f, 1.2f)
    // Kapak gibi basık ekranda alttaki kabarma yazının üstüne çıkmasın.
    private val rise = min(reach, heightDp / 640f) / reach
    private val u: FloatArray
    private val v: FloatArray
    private val edge: FloatArray
    private val fromTop: FloatArray

    init {
        val cell = max(5.5f * scale, sqrt(widthDp * heightDp / 9000f))
        columns = (widthDp / cell).toInt().coerceAtLeast(8)
        rows = (heightDp / cell).toInt().coerceAtLeast(8)
        val n = columns * rows
        glow = IntArray(n)
        dots = IntArray(n)
        u = FloatArray(columns) { (it + 0.5f) / columns }
        v = FloatArray(rows) { (it + 0.5f) / rows }
        fromTop = FloatArray(rows) { v[it] * heightDp }
        edge = FloatArray(n) { i ->
            val qx = abs(u[i % columns] * widthDp - widthDp / 2) - widthDp / 2 + cornerDp
            val qy = abs(v[i / columns] * heightDp - heightDp / 2) - heightDp / 2 + cornerDp
            val outside = sqrt(max(qx, 0f).pow(2) + max(qy, 0f).pow(2))
            max(0f, cornerDp - outside - min(max(qx, qy), 0f))
        }
    }

    private val height = heightDp

    /**
     * @param colors beş renk, 0xRRGGBB
     * @param touch kenardan ayrı, ellerin üstüne düşen ışık; ızgaranın her gözü için 0 ile 1 arası
     */
    fun render(s: LightState, colors: IntArray, darkTheme: Boolean, touch: FloatArray? = null) {
        val t = s.time
        val swell = reach * (0.8f + 0.75f * s.voice) * (0.92f + 0.08f * sin(t * 2.1f))
        val bx = FloatArray(5) { 0.5f + 0.62f * cos(t * (0.32f + 0.07f * it) + it * 2.1f) }
        val by = FloatArray(5) { 0.5f + 0.56f * sin((t * (0.32f + 0.07f * it) + it * 2.1f) * 0.83f + it) }
        val dotShift = if (darkTheme) 60 else -34

        var i = 0
        for (row in 0 until rows) {
            val y = v[row]
            for (col in 0 until columns) {
                val x = u[col]
                val e = edge[i]
                var a = 0f
                var bulge = 0f
                if (s.mine > 0.01f) {
                    val b = bulge(x, height - fromTop[row], t, swell)
                    val side = if (s.wide) ramp((0.62f - x) / 0.36f) else ramp((y - 0.44f) / 0.34f)
                    a += s.mine * max(rim(x, y, e, t, swell) * side, b * if (s.wide) side else 1f)
                    bulge += s.mine * b
                }
                if (s.theirs > 0.01f) {
                    // Karşı yarı, ekranın 180 derece dönmüş hâlidir; yan yanayken sadece aynası.
                    val b = bulge(1f - x, if (s.wide) height - fromTop[row] else fromTop[row], t + 7f, swell)
                    val side = if (s.wide) ramp((x - 0.38f) / 0.36f) else ramp((0.56f - y) / 0.34f)
                    a += s.theirs * max(rim(1f - x, if (s.wide) y else 1f - y, e, t + 7f, swell) * side, b * if (s.wide) side else 1f)
                    bulge += s.theirs * b
                }
                a = min(a, 1f)
                val hand = touch?.get(i) ?: 0f
                if (a < 0.004f && hand < 0.02f) {
                    glow[i] = 0
                    dots[i] = 0
                } else {
                    var r = 0f
                    var g = 0f
                    var bl = 0f
                    var w = 0f
                    for (k in 0 until 5) {
                        val dx = x - bx[k]
                        val dy = (y - by[k]) * 1.15f
                        val d2 = dx * dx + dy * dy
                        val f = 1f / (0.012f + d2 * sqrt(d2))
                        val c = colors[k]
                        w += f
                        r += f * (c shr 16 and 255)
                        g += f * (c shr 8 and 255)
                        bl += f * (c and 255)
                    }
                    val red = (r / w).toInt()
                    val green = (g / w).toInt()
                    val blue = (bl / w).toInt()
                    glow[i] = argb((max(a, hand * 0.42f) * 225).toInt(), red, green, blue)
                    val dotAlpha = max(min(1f, a * 1.5f) * (1f - 0.55f * min(bulge, 1f)), min(1f, hand * 1.3f))
                    dots[i] = argb((dotAlpha * 235).toInt(), red + dotShift, green + dotShift, blue + dotShift)
                }
                i++
            }
        }
    }

    private fun rim(x: Float, y: Float, edge: Float, t: Float, swell: Float): Float {
        val wobble = 1f + 0.35f * sin(x * 5f + t * 0.9f) + 0.25f * sin(y * 9f - t * 1.2f + x * 3f)
        val d = edge / (18f * swell * wobble)
        return if (d > 5f) 0f else exp(-d * sqrt(sqrt(d)))
    }

    private fun bulge(x: Float, distance: Float, t: Float, swell: Float): Float {
        val d = distance / ((66f + 22f * sin(x * 4.2f - t * 0.8f)) * swell * rise)
        return if (d > 3f) 0f else 0.95f * exp(-d * sqrt(d))
    }

    private fun ramp(x: Float): Float {
        val c = x.coerceIn(0f, 1f)
        return c * c * (3f - 2f * c)
    }

    private fun argb(a: Int, r: Int, g: Int, b: Int) =
        (a.coerceIn(0, 255) shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
}
