package com.erenkng.canliceviri.engine.sign

import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.LEFT_CHEEK
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.LEFT_ELBOW
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.LEFT_EYE
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.LEFT_HAND
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.LEFT_SHOULDER
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.LEFT_WRIST
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.NOSE
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.RIGHT_CHEEK
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.RIGHT_ELBOW
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.RIGHT_EYE
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.RIGHT_HAND
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.RIGHT_SHOULDER
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.RIGHT_WRIST
import kotlin.math.hypot

/**
 * Akan kareleri tek tek işaretlere böler. İşaret el kalkınca başlar; el inince ya da
 * yarım saniyeden biraz uzun süre yerinden kıpırdamayınca biter. Baştan beri havada duran el işaret
 * değildir, uzaktaki kişinin eli de okunmaz. Uzunluk birimi omuz genişliğidir.
 * Süreler, saniyede 7 ile 30 kare arasında oynatılan gerçek işaret kayıtlarıyla ayarlandı.
 */
class SignCutter {
    /** Ellerin saniyedeki hızı. Bulanık karede el bulunamazsa son hız sürer. */
    var speed = 0f
        private set

    /** Sürmekte olan işaretin kareleri; işaret yoksa boş. */
    val going: List<SignFrame> get() = if (moved) kept else emptyList()

    private val recent = ArrayDeque<SignFrame>()
    private var kept = ArrayList<SignFrame>()

    /** Elin görülmesinden önceki kareler. El hızlı kalkarken bulanıktır; kalktığı, kolun bunlardaki yerinden anlaşılır. */
    private var before = emptyList<SignFrame>()
    private var moved = false
    private var seen = Long.MIN_VALUE / 2
    private var missed = 0

    /** Elin durduğu kare. Havada duran el yeni bir işaret sayılmaz, önce buradan uzaklaşmalı. */
    private var parked: SignFrame? = null
    private var leftPark = false

    /** Biten işareti verir, bitmediyse null. */
    fun add(frame: SignFrame): List<SignFrame>? {
        measure(frame)
        val up = frame.handUp()
        if (up) {
            seen = frame.time
            missed = 0
        } else missed++
        // Yavaş telefonda iki kare arası uzundur; el bir iki karede bulunamadı diye işaret bitmiş sayılmaz.
        if (frame.time - seen > GONE && missed >= MISSES) {
            val sign = finish(seen)?.takeUnless { leftPark && it.isLowering() }
            parked = null
            leftPark = false
            speed = 0f
            return sign
        }
        val rest = parked
        if (rest != null) {
            if (travel(rest, frame) < LEAVE) return null
            parked = null
            leftPark = true
        } else if (kept.isEmpty() && !up) {
            return null
        }
        if (kept.isEmpty()) {
            before = recent.dropLast(1)
            if (rest != null) kept += before.filter { frame.time - it.time <= LEAD }
        }
        if (!moved) moved = before.any { moves(it, frame) } || kept.any { moves(it, frame) }
        kept += frame
        if (still(frame)) {
            parked = frame
            leftPark = false
            return finish(frame.time - HOLD / 2)
        }
        return if (frame.time - kept.first().time >= LONGEST) finish(frame.time) else null
    }

    fun reset() {
        recent.clear()
        kept = ArrayList()
        moved = false
        parked = null
        leftPark = false
        speed = 0f
    }

    private fun finish(end: Long): List<SignFrame>? {
        val sign = if (moved) kept.filter { it.time <= end } else emptyList()
        kept = ArrayList()
        moved = false
        return sign.takeIf { it.size >= 3 && it.length() >= SHORTEST }
    }

    /**
     * El iki kare arasında gerçekten yer değiştirdi mi? Kıpırdamadan duran kişinin noktaları da oynar:
     * telefon ona çevrilirken gövdesinin yeri şaşar, bir el öbürünün yerinde görünür. Bunlar hareket sayılmaz.
     */
    private fun moves(a: SignFrame, b: SignFrame): Boolean {
        if (a.far || b.far) return false
        if (!a.sees(NOSE) || !b.sees(NOSE) || !a.sees(LEFT_SHOULDER) || !b.sees(LEFT_SHOULDER)) return false
        if (hypot(b.middle(SignFrame::x) - a.middle(SignFrame::x), b.middle(SignFrame::y) - a.middle(SignFrame::y)) > STEADY * b.span()) return false
        return Arm.entries.any { arm ->
            val other = if (arm == Arm.Left) Arm.Right else Arm.Left
            a.hangs(arm) && b.isUp(arm) ||
                travel(a, b, arm.hand) >= MOVE && travel(a, b, arm.hand, other.hand) !in 0f..MOVE && travel(a, b, other.hand, arm.hand) !in 0f..MOVE
        }
    }

    /** Kol aşağı sarkıyor. Bilek görüntünün altında kalabilir; yanlarında ya da üstündeyse yeri tahmindir. */
    private fun SignFrame.hangs(arm: Arm) =
        points[arm.wrist * 3] in 0f..1f && y(arm.wrist) >= 0f && y(arm.wrist) > y(arm.elbow) + HANGING * span()

    private fun List<SignFrame>.length() = last().time - first().time

    /** Bekleyen elin inişi de harekettir ama işaret değildir: kısa sürer ve yolunun çoğu aşağı doğrudur. */
    private fun List<SignFrame>.isLowering(): Boolean {
        if (length() < LOWERING) return true
        if (length() > SLOW_LOWERING) return false
        var longest = 0f
        var fall = 0f
        for (hand in intArrayOf(LEFT_HAND, RIGHT_HAND)) {
            val seen = filter { it.sees(hand) && it.sees(LEFT_SHOULDER) }
            if (seen.size < 2) continue
            val path = seen.zipWithNext { a, b -> hypot(b.palm(hand, SignFrame::x) - a.palm(hand, SignFrame::x), b.palm(hand, SignFrame::y) - a.palm(hand, SignFrame::y)) }.sum()
            if (path > longest) {
                longest = path
                fall = seen.last().palm(hand, SignFrame::y) - seen.first().palm(hand, SignFrame::y)
            }
        }
        return fall > longest * 0.6f
    }

    /** Avucun gövdeye göre yeri. */
    private inline fun SignFrame.palm(hand: Int, at: SignFrame.(Int) -> Float) = (at(hand) + at(hand + 9)) / 2 - middle(at)

    /** El son [HOLD] milisaniyede hiç yer değiştirmedi; ileri geri sallanan el durmuş sayılmaz. */
    private fun still(frame: SignFrame): Boolean {
        if (frame.time - kept.first().time < HOLD || frame.time - recent.first().time < HOLD * 3 / 4) return false
        var shared = 0
        for (i in recent.indices) for (j in 0 until i) {
            val step = travel(recent[j], recent[i])
            if (step >= REST) return false
            if (step >= 0) shared++
        }
        return shared >= 3
    }

    private fun measure(frame: SignFrame) {
        while (recent.isNotEmpty() && frame.time - recent.first().time > HOLD) recent.removeFirst()
        // Titreme hareket sanılmasın diye bir önceki kareye değil, biraz öncesine bakılır.
        recent.lastOrNull { frame.time - it.time >= WINDOW }?.let { before ->
            val step = travel(before, frame)
            if (step >= 0f) speed = step / ((frame.time - before.time) / 1000f)
        }
        recent.addLast(frame)
    }

    /** Daha çok yer değiştiren elin yolu; iki karede ortak el yoksa eksi. */
    private fun travel(a: SignFrame, b: SignFrame) = maxOf(travel(a, b, LEFT_HAND), travel(a, b, RIGHT_HAND))

    /** İlk karedeki [hand] ile ikincideki [then] arası, gövdeye göre: telefonun oynaması ya da yaklaşması hareket sanılmasın. */
    private fun travel(a: SignFrame, b: SignFrame, hand: Int, then: Int = hand): Float {
        if (!a.sees(hand) || !b.sees(then)) return -1f
        val body = a.sees(LEFT_SHOULDER) && b.sees(LEFT_SHOULDER)
        val ax = if (body) a.middle(SignFrame::x) else 0f
        val ay = if (body) a.middle(SignFrame::y) else 0f
        val bx = if (body) b.middle(SignFrame::x) else 0f
        val by = if (body) b.middle(SignFrame::y) else 0f

        /** Noktaların omuzların ortasından kaç kat uzaklaştığı. */
        fun growth(points: IntArray, first: Int, second: Int): Float {
            var both = 0f
            var size = 0f
            for (i in points) if (a.sees(first + i) && b.sees(second + i)) {
                val x = a.x(first + i) - ax
                val y = a.y(first + i) - ay
                both += x * (b.x(second + i) - bx) + y * (b.y(second + i) - by)
                size += x * x + y * y
            }
            return if (size > 0f) both / size else 1f
        }
        // Yaklaşan görüntüde el de gövdeyle birlikte büyür. Gövdenin büyümesi kesin ölçülemez;
        // onu aşmamak üzere, elin yerini en iyi açıklayan büyüme hesaptan çıkarılır.
        val zoom = if (body) growth(TORSO, 0, 0) else 1f
        val scale = if (body) growth(TIPS, hand, then).coerceIn(minOf(1f, zoom), maxOf(1f, zoom)) else 1f
        var sum = 0f
        for (i in TIPS) sum += hypot(b.x(then + i) - bx - scale * (a.x(hand + i) - ax), b.y(then + i) - by - scale * (a.y(hand + i) - ay))
        return sum / TIPS.size / b.span()
    }

    private inline fun SignFrame.middle(at: SignFrame.(Int) -> Float) = (at(LEFT_SHOULDER) + at(RIGHT_SHOULDER)) / 2

    private fun SignFrame.handUp() = !far && Arm.entries.any { isUp(it) }

    /** Dirsek görünmüyorsa görülen el işaret eden eldir. */
    private fun SignFrame.isUp(arm: Arm) =
        sees(arm.hand) && (!sees(arm.elbow) || y(arm.hand) < y(arm.elbow) + 0.2f * span())

    private enum class Arm(val hand: Int, val elbow: Int, val wrist: Int) {
        Left(LEFT_HAND, LEFT_ELBOW, LEFT_WRIST),
        Right(RIGHT_HAND, RIGHT_ELBOW, RIGHT_WRIST),
    }

    private companion object {
        val TIPS = intArrayOf(0, 4, 8, 12, 20)
        val TORSO = intArrayOf(LEFT_SHOULDER, RIGHT_SHOULDER, NOSE, LEFT_EYE, RIGHT_EYE, LEFT_CHEEK, RIGHT_CHEEK)
        const val WINDOW = 120L
        const val GONE = 220L
        const val MISSES = 3
        const val HOLD = 600L

        /** Durmuş elin yeniden kıpırdamasından önceki bu kadarı da yeni işarete katılır. */
        const val LEAD = 150L
        const val SHORTEST = 130L
        const val LOWERING = 300L
        const val SLOW_LOWERING = 1000L
        const val LONGEST = 3500L
        const val REST = 0.07f
        const val LEAVE = 0.16f

        /** İşaret sayılması için elin gitmesi gereken yol. Duran elin noktaları 0,2 kadar oynayabiliyor. */
        const val MOVE = 0.25f
        const val HANGING = 0.4f
        const val STEADY = 0.15f
    }
}
