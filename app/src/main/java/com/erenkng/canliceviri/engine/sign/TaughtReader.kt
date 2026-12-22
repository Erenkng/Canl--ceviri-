package com.erenkng.canliceviri.engine.sign

import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.HAND_POINTS
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.LEFT_HAND
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.LEFT_SHOULDER
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.NOSE
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.RIGHT_HAND
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.RIGHT_SHOULDER
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sqrt

/** Öğretilmiş bir işaret ve gösterilen örnekleri. */
data class TaughtSign(val meaning: String, val samples: List<SignShape>)

/**
 * Bir işaretin kişiden, kameraya uzaklıktan ve hızdan bağımsız özeti: eşit aralıklı [STEPS] an,
 * her anda iki elin gövdeye göre yeri ve parmakların ele göre duruşu. Görülmeyen el NaN'dır.
 */
class SignShape(val values: FloatArray) {
    init { require(values.size == STEPS * STRIDE) }

    fun sees(step: Int, hand: Int) = !values[(step * 2 + hand) * SIDE].isNaN()

    companion object {
        const val STEPS = 24
        /** Bir el: iki sayı yeri, yirmi eklemin üçer sayısı biçimi. */
        const val SIDE = 2 + (HAND_POINTS - 1) * 3
        const val STRIDE = 2 * SIDE

        fun of(sign: List<SignFrame>): SignShape {
            val values = FloatArray(STEPS * STRIDE)
            val start = sign.first().time
            val length = (sign.last().time - start).coerceAtLeast(1)
            val shots = sign.map(::shot)
            var next = 1
            for (step in 0 until STEPS) {
                val at = start + length * step / (STEPS - 1f)
                while (next < sign.lastIndex && sign[next].time < at) next++
                val (a, b) = sign[next - 1] to sign[next]
                val mix = if (b.time == a.time) 0f else ((at - a.time) / (b.time - a.time)).coerceIn(0f, 1f)
                for (i in 0 until STRIDE) {
                    val from = shots[next - 1][i]
                    val to = shots[next][i]
                    // El iki kareden yalnız birinde görüldüyse görülen kullanılır.
                    values[step * STRIDE + i] = if (from.isNaN()) to else if (to.isNaN()) from else from + (to - from) * mix
                }
            }
            return SignShape(values)
        }

        private fun shot(frame: SignFrame): FloatArray {
            val out = FloatArray(STRIDE) { Float.NaN }
            val span = frame.span()
            val shoulders = frame.sees(LEFT_SHOULDER)
            if (!shoulders && !frame.sees(NOSE)) return out
            val cx = if (shoulders) (frame.x(LEFT_SHOULDER) + frame.x(RIGHT_SHOULDER)) / 2 else frame.x(NOSE)
            val cy = if (shoulders) (frame.y(LEFT_SHOULDER) + frame.y(RIGHT_SHOULDER)) / 2 else frame.y(NOSE) + 0.6f * span
            intArrayOf(LEFT_HAND, RIGHT_HAND).forEachIndexed { side, hand ->
                if (!frame.sees(hand)) return@forEachIndexed
                val at = side * SIDE
                val palm = hand + 9
                out[at] = ((frame.x(hand) + frame.x(palm)) / 2 - cx) / span
                out[at + 1] = ((frame.y(hand) + frame.y(palm)) / 2 - cy) / span
                val depth = frame.z(palm) - frame.z(hand)
                val size = sqrt(frame.distance(hand, palm).let { it * it } + depth * depth).coerceAtLeast(1e-4f)
                for (p in 1 until HAND_POINTS) {
                    val i = at + 2 + (p - 1) * 3
                    out[i] = (frame.x(hand + p) - frame.x(hand)) / size
                    out[i + 1] = (frame.y(hand + p) - frame.y(hand)) / size
                    out[i + 2] = (frame.z(hand + p) - frame.z(hand)) / size
                }
            }
            return out
        }
    }
}

/**
 * Kullanıcının öğrettiği işaretleri tanır; hangi işaret dili olduğunun önemi yoktur.
 * Yapılan işareti her örnekle hızlanıp yavaşlamasına izin vererek karşılaştırır.
 * Sınırlar gerçek işaret kayıtlarıyla ayarlandı.
 */
class TaughtReader(private val signs: () -> List<TaughtSign>) : SignReader {
    override suspend fun read(sign: List<SignFrame>): List<Guess> {
        val shape = SignShape.of(sign)
        val near = signs()
            .map { known -> known to known.samples.map { distance(shape, it) }.sorted().take(2).average().toFloat() }
            .sortedBy { (_, away) -> away }
        // İkinci işarete de neredeyse o kadar benziyorsa emin olunamaz; öğretilmemiş işaretler de çoğu kez böyledir.
        val clear = near.isNotEmpty() && near[0].second < CLOSE && (near.size == 1 || near[1].second > near[0].second * APART)
        return near.filter { (_, away) -> away < LIMIT }.mapIndexed { i, (known, away) ->
            val chance = 1f - away / CLOSE / 2
            Guess(SignWord("öğretilen:${known.meaning}", known.meaning), if (i == 0 && clear) chance else chance / 2)
        }
    }

    companion object {
        /** Bundan uzaktaki işaret öğretilenlerden biri sayılmaz. */
        const val LIMIT = 0.7f

        /** Emin olmak için bundan yakın olmalı. */
        private const val CLOSE = 0.62f
        private const val APART = 1.3f
        private const val PLACE = 1f
        private const val FORM = 0.45f
        private const val DEPTH = 0.4f
        private const val ABSENT = 0.9f
        private const val BAND = 6

        /** Solak biri aynı işareti öbür eliyle yapar, o yüzden aynadaki hâline de bakılır. */
        fun distance(a: SignShape, b: SignShape) = min(warp(a, b, false), warp(a, b, true))

        private fun warp(a: SignShape, b: SignShape, mirrored: Boolean): Float {
            val n = SignShape.STEPS
            var before = FloatArray(n + 1) { Float.POSITIVE_INFINITY }
            before[0] = 0f
            for (i in 1..n) {
                val now = FloatArray(n + 1) { Float.POSITIVE_INFINITY }
                for (j in maxOf(1, i - BAND)..min(n, i + BAND)) {
                    now[j] = gap(a, i - 1, b, j - 1, mirrored) + minOf(before[j], before[j - 1], now[j - 1])
                }
                before = now
            }
            return before[n] / n
        }

        private fun gap(a: SignShape, i: Int, b: SignShape, j: Int, mirrored: Boolean): Float {
            var sum = 0f
            var hands = 0
            for (hand in 0..1) {
                val other = if (mirrored) 1 - hand else hand
                val here = a.sees(i, hand)
                val there = b.sees(j, other)
                if (!here && !there) continue
                hands++
                sum += if (here && there) hands(a.values, (i * 2 + hand) * SignShape.SIDE, b.values, (j * 2 + other) * SignShape.SIDE, mirrored) else ABSENT
            }
            return if (hands == 0) 0f else sum / hands
        }

        private fun hands(a: FloatArray, i: Int, b: FloatArray, j: Int, mirrored: Boolean): Float {
            val flip = if (mirrored) -1f else 1f
            val place = hypot(a[i] - flip * b[j], a[i + 1] - b[j + 1])
            var form = 0f
            for (k in 2 until SignShape.SIDE step 3) {
                form += hypot(a[i + k] - flip * b[j + k], a[i + k + 1] - b[j + k + 1]) + DEPTH * abs(a[i + k + 2] - b[j + k + 2])
            }
            return PLACE * place + FORM * form / (HAND_POINTS - 1)
        }
    }
}
