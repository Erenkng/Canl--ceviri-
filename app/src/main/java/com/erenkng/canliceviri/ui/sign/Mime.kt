package com.erenkng.canliceviri.ui.sign

import com.erenkng.canliceviri.engine.sign.SignFrame
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.HAND_POINTS
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.LEFT_HAND
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.RIGHT_HAND
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Kamera açılmadan önce bölümün ne yaptığını gösteren, ellerini ve yüzünü oynatan örnek kişi. */
object Mime {
    const val RATIO = 1.05f

    /** Sağ elin "seni seviyorum" dediği an, saniye. */
    const val STILL = 3.9f

    /** Duruşun bir anı; [seconds] ilerledikçe eller salınır, sağ el "seni seviyorum" ile açık el arasında gidip gelir. */
    fun at(seconds: Float): SignFrame {
        val points = FloatArray(SignFrame.COUNT * 3) { Float.NaN }
        fun put(point: Int, x: Float, y: Float) {
            points[point * 3] = (RATIO / 2 + x) / RATIO
            points[point * 3 + 1] = y
            points[point * 3 + 2] = 0f
        }

        val nod = 0.006f * wave(seconds, 3.1f)
        val lift = 0.012f * ((1f + wave(seconds, 4.7f)) / 2)
        val lips = 0.017f + 0.01f * wave(seconds, 1.3f)
        put(SignFrame.NOSE, nod, 0.3f)
        fun ring(part: List<Int>, x: Float, y: Float, wide: Float, tall: Float) = part.dropLast(1).forEachIndexed { i, p ->
            val turn = PI.toFloat() * (1f - 2f * i / (part.size - 1f))
            put(p, x + nod + cos(turn) * wide, y - sin(turn) * tall)
        }
        fun brow(part: List<Int>, x: Float) =
            part.forEachIndexed { i, p -> put(p, x + nod + (i - 2) * 0.026f, 0.145f - lift - 0.016f * sin(PI.toFloat() * i / 4f)) }
        ring(Face.Lips, 0f, 0.38f, 0.062f, lips)
        ring(Face.LeftEye, 0.083f, 0.212f, 0.038f, 0.016f)
        ring(Face.RightEye, -0.083f, 0.212f, 0.038f, 0.016f)
        brow(Face.LeftBrow, 0.083f)
        brow(Face.RightBrow, -0.083f)

        fun hand(first: Int, x: Float, y: Float, turn: Float, mirror: Float, shape: (Int) -> Float) = repeat(HAND_POINTS) {
            val across = shape(it * 2) * HAND * mirror
            val up = shape(it * 2 + 1) * HAND
            put(first + it, x + across * cos(turn) + up * sin(turn), y + across * sin(turn) - up * cos(turn))
        }
        // Bir duruşta biraz kalır, sonra öbürüne geçer.
        val open = ((1.6f * wave(seconds, 5.2f) + 1f) / 2).coerceIn(0f, 1f)
        hand(RIGHT_HAND, -0.3f + 0.012f * wave(seconds, 2.6f), 0.86f, -0.12f + 0.1f * wave(seconds, 2.6f), 1f) { LOVE[it] + (OPEN[it] - LOVE[it]) * open }
        hand(LEFT_HAND, 0.3f + 0.02f * wave(seconds, 1.9f), 0.9f, 0.14f + 0.12f * wave(seconds, 1.9f), -1f) { OPEN[it] }
        return Frame(points)
    }

    internal class Frame(points: FloatArray) : SignFrame(0, points, RATIO)

    private fun wave(seconds: Float, period: Float) = sin(seconds * 2 * PI.toFloat() / period)

    /** Bilekten orta parmağın dibine kadar olan uzunluk. */
    private const val HAND = 0.165f

    private val LOVE = floatArrayOf(
        0f, 0f, -0.28f, 0.22f, -0.55f, 0.45f, -0.8f, 0.62f, -1.02f, 0.76f, -0.28f, 0.95f, -0.33f, 1.35f, -0.36f, 1.62f, -0.38f, 1.88f,
        0f, 1f, 0f, 1.26f, 0.01f, 1.05f, 0.01f, 0.8f, 0.24f, 0.93f, 0.26f, 1.16f, 0.25f, 0.97f, 0.24f, 0.75f, 0.46f, 0.8f, 0.58f, 1.12f, 0.66f, 1.34f, 0.73f, 1.56f,
    )
    private val OPEN = floatArrayOf(
        0f, 0f, -0.3f, 0.2f, -0.58f, 0.44f, -0.82f, 0.66f, -1.02f, 0.86f, -0.28f, 0.95f, -0.4f, 1.34f, -0.48f, 1.6f, -0.54f, 1.84f,
        0f, 1f, -0.02f, 1.44f, -0.03f, 1.74f, -0.04f, 2f, 0.24f, 0.94f, 0.33f, 1.34f, 0.39f, 1.62f, 0.44f, 1.87f, 0.46f, 0.8f, 0.64f, 1.1f, 0.76f, 1.3f, 0.87f, 1.5f,
    )
}
