package com.erenkng.canliceviri.engine.sign

import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.LEFT_ELBOW
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.LEFT_HAND
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.LEFT_SHOULDER
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.RIGHT_ELBOW
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.RIGHT_HAND
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.RIGHT_SHOULDER
import kotlin.math.hypot

/**
 * Akan kareleri tek tek işaretlere böler. İşaret el kalkınca başlar; el inince ya da
 * yarım saniyeden biraz uzun süre yerinden kıpırdamayınca biter. Uzunluk birimi omuz genişliğidir.
 * Süreler, saniyede 7 ile 30 kare arasında oynatılan gerçek işaret kayıtlarıyla ayarlandı.
 */
class SignCutter {
    /** Ellerin saniyedeki hızı. Bulanık karede el bulunamazsa son hız sürer. */
    var speed = 0f
        private set

    /** Sürmekte olan işaretin kareleri; işaret yoksa boş. */
    val going: List<SignFrame> get() = kept

    private val recent = ArrayDeque<SignFrame>()
    private var kept = ArrayList<SignFrame>()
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
            kept += recent.filter { it !== frame && frame.time - it.time <= LEAD }
        } else if (kept.isEmpty() && !up) {
            return null
        }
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
        parked = null
        leftPark = false
        speed = 0f
    }

    private fun finish(end: Long): List<SignFrame>? {
        val sign = kept.filter { it.time <= end }
        kept = ArrayList()
        return sign.takeIf { it.size >= 3 && it.length() >= SHORTEST }
    }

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

    private fun travel(a: SignFrame, b: SignFrame, hand: Int): Float {
        if (!a.sees(hand) || !b.sees(hand)) return -1f
        // Gövdeye göre ölçülür: telefonu tutan elin titremesi işaret edenin hareketi sanılmasın.
        val body = a.sees(LEFT_SHOULDER) && b.sees(LEFT_SHOULDER)
        val dx = if (body) b.middle(SignFrame::x) - a.middle(SignFrame::x) else 0f
        val dy = if (body) b.middle(SignFrame::y) - a.middle(SignFrame::y) else 0f
        return TIPS.map { hypot(b.x(hand + it) - a.x(hand + it) - dx, b.y(hand + it) - a.y(hand + it) - dy) }.average().toFloat() / b.span()
    }

    private inline fun SignFrame.middle(at: SignFrame.(Int) -> Float) = (at(LEFT_SHOULDER) + at(RIGHT_SHOULDER)) / 2

    private fun SignFrame.handUp() = isUp(LEFT_HAND, LEFT_ELBOW) || isUp(RIGHT_HAND, RIGHT_ELBOW)

    /** Yanda ya da kucakta duran el dirsekten aşağıdadır. */
    private fun SignFrame.isUp(hand: Int, elbow: Int) =
        sees(hand) && (!sees(elbow) || y(hand) < y(elbow) + 0.2f * span())

    private companion object {
        val TIPS = intArrayOf(0, 4, 8, 12, 20)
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
    }
}
