package com.erenkng.canliceviri.engine.sign

import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.LEFT_CHEEK
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.NOSE
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.RIGHT_CHEEK
import kotlin.math.abs

/**
 * İşaret dilinde sorunun ve olumsuzluğun bir kısmı elde değil yüzdedir: kaşlar kalkar ya da çatılır,
 * baş iki yana sallanır. Herkesin yüzü farklı durduğu için kaşlar kişinin kendi durağan hâliyle ölçülür.
 */
class FaceReader {
    /** Cümlenin başından beri kaşla soru soruldu mu. */
    var asking = false
        private set

    /** Cümlenin başından beri baş "hayır" diye sallandı mı. */
    var refusing = false
        private set

    private var calm = Float.NaN
    private var lifted = 0L
    private var last = 0L
    private val turns = ArrayDeque<Long>()
    private var edge = 0f
    private var way = 0

    fun add(frame: SignFrame, signing: Boolean) {
        if (!frame.sees(NOSE)) return
        val gap = (frame.time - last).coerceIn(0, 200)
        last = frame.time
        brows(frame, gap, signing)
        shake(frame)
    }

    /** Yeni cümle: kişinin durağan yüzü hatırlanır, sorduğu unutulur. */
    fun nextSentence() {
        asking = false
        refusing = false
        lifted = 0
        turns.clear()
    }

    private fun brows(frame: SignFrame, gap: Long, signing: Boolean) {
        if (calm.isNaN()) calm = frame.brows
        val away = abs(frame.brows - calm)
        lifted = if (away > BROW) lifted + gap else 0
        if (lifted > BROW_TIME) asking = true
        // Durağan hâl ağır ağır öğrenilir; işaret ederken kaş oynar, o sırada daha da ağır.
        calm += (frame.brows - calm) * (gap / if (signing || away > BROW) 12_000f else 1_500f)
    }

    /** Burnun iki yanak arasındaki yeri, başın ne yana döndüğünü verir. */
    private fun shake(frame: SignFrame) {
        val left = frame.x(LEFT_CHEEK)
        val right = frame.x(RIGHT_CHEEK)
        val width = abs(left - right)
        if (width < 0.01f) return
        val turn = (frame.x(NOSE) - (left + right) / 2) / width
        when {
            way == 0 -> { edge = turn; way = 1 }
            (turn - edge) * way > 0 -> edge = turn
            abs(turn - edge) > SWING -> {
                way = -way
                edge = turn
                turns.addLast(frame.time)
            }
        }
        while (turns.isNotEmpty() && frame.time - turns.first() > SHAKE_TIME) turns.removeFirst()
        if (turns.size >= 3) refusing = true
    }

    private companion object {
        const val BROW = 0.3f
        const val BROW_TIME = 350L
        const val SWING = 0.12f
        const val SHAKE_TIME = 1300L
    }
}
