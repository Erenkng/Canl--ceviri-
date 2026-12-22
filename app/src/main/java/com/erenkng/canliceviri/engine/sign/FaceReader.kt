package com.erenkng.canliceviri.engine.sign

import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.LEFT_CHEEK
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.LEFT_EYE
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.NOSE
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.RIGHT_CHEEK
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.RIGHT_EYE
import kotlin.math.abs

/**
 * İşaret dilinde sorunun ve olumsuzluğun bir kısmı elde değil yüzdedir: kaşlar kalkar ya da çatılır,
 * baş iki yana sallanır. İkisi de cümlenin sonundaki işarete eşlik eder, öncekilerdeki yüz hareketi sayılmaz.
 * Herkesin yüzü farklı durduğu için kaşlar kişinin kendi durağan hâliyle ölçülür.
 * Sınırlar gerçek işaret kayıtlarıyla, düz cümleler soruya ya da olumsuza dönmesin diye ayarlandı.
 */
class FaceReader {
    /** Son işaret kaşla mı soruldu. */
    val asking get() = asked >= from

    /** Son işaretten beri baş "hayır" diye sallandı mı. */
    val refusing get() = refused >= from

    private var from = 0L
    private var asked = NEVER
    private var refused = NEVER
    private var calm = Float.NaN
    private var calmBow = 0f
    private var known = 0L
    private var lifted = 0L
    private var withHands = false
    private var last = 0L
    private val turns = ArrayDeque<Long>()
    private var edge = 0f
    private var way = 0

    fun add(frame: SignFrame, signing: Boolean) {
        if (!frame.sees(NOSE)) return
        if (frame.time - last > ABSENT) newFace()
        val gap = (frame.time - last).coerceIn(0, 200)
        last = frame.time
        val left = frame.x(LEFT_CHEEK)
        val right = frame.x(RIGHT_CHEEK)
        val width = abs(left - right)
        if (width < 0.01f) return
        brows(frame, (frame.y(NOSE) - (frame.y(LEFT_EYE) + frame.y(RIGHT_EYE)) / 2) / width, gap, signing)
        shake(frame.time, (frame.x(NOSE) - (left + right) / 2) / width)
    }

    /** Cümleye [start] anında başlayan yeni bir işaret eklendi. */
    fun signed(start: Long) {
        from = start
    }

    /** Karşıdaki değişmiş olabilir: durağan yüz yeniden öğrenilir, sorulan soru durur. */
    fun newFace() {
        calm = Float.NaN
        lifted = 0
        withHands = false
        turns.clear()
        way = 0
    }

    /** Yeni cümle: kişinin durağan yüzü hatırlanır, sorduğu unutulur. */
    fun nextSentence() {
        asked = NEVER
        refused = NEVER
        lifted = 0
        withHands = false
        turns.clear()
    }

    /** @param bow başın öne eğikliği. Öne eğilen başta kaş çatık, arkaya yatanda kalkık görünür; bu pay çıkarılır. */
    private fun brows(frame: SignFrame, bow: Float, gap: Long, signing: Boolean) {
        if (calm.isNaN()) {
            calm = frame.brows
            calmBow = bow
            known = 0
        } else known += gap
        val away = abs(frame.brows - calm + (bow - calmBow) * BOW) > BROW
        lifted = if (away) lifted + gap else 0
        // İşaret bittikten sonra, cevap beklerken kalkan kaş soru değildir.
        withHands = away && (withHands || signing)
        if (withHands && lifted > BROW_TIME) asked = frame.time
        // Yeni yüzün ilk saniyesinde ortalama alınır, sonra durağan hâl ağır ağır öğrenilir;
        // işaret ederken kaş oynar, o sırada daha da ağır.
        val pace = if (known == 0L) 0f else gap / when {
            known < LEARNING -> known.toFloat()
            signing || away -> 12_000f
            else -> 1_500f
        }
        calm += (frame.brows - calm) * pace
        calmBow += (bow - calmBow) * pace
    }

    /** @param turn burnun iki yanak arasındaki yeri: başın ne yana döndüğü */
    private fun shake(time: Long, turn: Float) {
        when {
            way == 0 -> { edge = turn; way = 1 }
            (turn - edge) * way > 0 -> edge = turn
            abs(turn - edge) > SWING -> {
                way = -way
                edge = turn
                turns.addLast(time)
                while (time - turns.first() > SHAKE_TIME) turns.removeFirst()
                if (turns.size >= 3) refused = time
            }
        }
    }

    private companion object {
        const val NEVER = Long.MIN_VALUE
        const val BROW = 0.35f
        const val BROW_TIME = 500L
        const val BOW = 1.8f
        const val LEARNING = 1000L
        const val ABSENT = 1000L

        /** Bir yandan öbürüne yaklaşık 15 derece. İşaret ederken baş 9-10 derece kendiliğinden oynar. */
        const val SWING = 0.2f
        const val SHAKE_TIME = 1300L
    }
}
