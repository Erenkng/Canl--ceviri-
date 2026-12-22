package com.erenkng.canliceviri.engine.sign

import kotlin.math.hypot

/**
 * Bir karede görülen noktalar: yüz, sol el, vücut, sağ el. Sıra, işaret modelinin beklediği sıradır.
 * Konumlar görüntünün enine ve boyuna oranlıdır, görülmeyen noktanın değeri NaN'dır.
 *
 * @param time kareden kareye artan milisaniye
 * @param ratio görüntünün eni / boyu
 * @param brows kaşlar kalkıkken artı, çatıkken eksi; -1 ile 1 arası
 */
open class SignFrame(val time: Long, val points: FloatArray, val ratio: Float, val brows: Float = 0f) {
    /** Enine konum; boyuna konumla aynı birimdedir ki uzunluklar ölçülebilsin. */
    fun x(point: Int) = points[point * 3] * ratio
    fun y(point: Int) = points[point * 3 + 1]
    fun z(point: Int) = points[point * 3 + 2] * ratio
    fun sees(point: Int) = !points[point * 3].isNaN()

    fun distance(a: Int, b: Int) = hypot(x(a) - x(b), y(a) - y(b))

    /**
     * Omuz genişliği, bütün ölçülerin birimi. Kişi yan dönünce omuzları daralır;
     * o zaman gözlerinin arasından tahmin edilir.
     */
    fun span(): Float {
        val shoulders = if (sees(LEFT_SHOULDER)) distance(LEFT_SHOULDER, RIGHT_SHOULDER) else 0f
        val eyes = if (sees(LEFT_EYE)) distance(LEFT_EYE, RIGHT_EYE) * 3.4f else 0f
        return maxOf(shoulders, eyes, 0.02f)
    }

    /** Kişi yaklaşık üç metreden uzakta: eli birkaç pikseldir, bulunan noktaları gelişigüzel sıçrar. */
    val far get() = sees(LEFT_SHOULDER) && span() < FAR

    companion object {
        const val COUNT = 543
        private const val FAR = 0.1f
        const val LEFT_HAND = 468
        const val BODY = 489
        const val RIGHT_HAND = 522
        const val HAND_POINTS = 21

        const val NOSE = 1
        const val LEFT_EYE = 263
        const val RIGHT_EYE = 33
        const val LEFT_CHEEK = 454
        const val RIGHT_CHEEK = 234

        const val LEFT_SHOULDER = BODY + 11
        const val RIGHT_SHOULDER = BODY + 12
        const val LEFT_ELBOW = BODY + 13
        const val RIGHT_ELBOW = BODY + 14
        const val LEFT_WRIST = BODY + 15
        const val RIGHT_WRIST = BODY + 16
    }
}
