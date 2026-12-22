package com.erenkng.canliceviri.ui.sign

import android.os.SystemClock
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.erenkng.canliceviri.engine.sign.SignFrame
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.LEFT_HAND
import com.erenkng.canliceviri.engine.sign.SignFrame.Companion.RIGHT_HAND
import com.erenkng.canliceviri.ui.theme.Corners
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlinx.coroutines.currentCoroutineContext

/**
 * Kenardaki noktalı ışığın ellere ve yüze inmiş hâli. Noktaların ızgarası yerinde durur; el altından
 * geçerken yanar, geçince söner. Böylece işaretin hareketi ekranda kısa bir iz bırakır.
 */
class HandLight(frame: SignFrame? = null, private val mirrored: () -> Boolean = { false }) {
    /** Işığın düşeceği son kare; yoksa var olan ışık söner. */
    var frame by mutableStateOf(frame)

    /** Örnek kişinin durabileceği boş yer. */
    var room by mutableStateOf(Rect.Zero)

    /** Bölüm açılırken ekrana yayılan halka. */
    var ring by mutableStateOf<Ring?>(null)

    /** Ölçüler dp. */
    class Ring(val center: Offset, val radius: Float, val strength: Float)

    private var tick by mutableIntStateOf(0)
    private var heat = FloatArray(0)
    private var hot = false
    private var drawn = 0L

    /**
     * Izgaranın her gözündeki parlaklık, 0 ile 1 arası; ışık yoksa null.
     * Ölçüler dp, [panel] kameranın durduğu panel, [now] milisaniye.
     */
    fun fall(columns: Int, rows: Int, width: Float, height: Float, panel: Rect, now: Long = SystemClock.uptimeMillis()): FloatArray? {
        tick
        val frame = frame
        val ring = ring
        if (frame == null && ring == null && !hot) return null
        if (heat.size != columns * rows) heat = FloatArray(columns * rows)
        val fade = exp((drawn - now) / TRAIL)
        drawn = now
        for (i in heat.indices) heat[i] *= fade
        if (frame != null && panel.height > 1f && panel.width > 1f) Brush(frame, panel, columns, width / columns, height / rows).paint()
        if (ring != null) paint(ring, columns, width / columns, height / rows)
        hot = heat.any { it > 0.02f }
        return heat
    }

    /** Kamera açılana kadar örnek kişiyi oynatır; telefonda animasyonlar kapalıysa kişi kıpırdamaz. */
    suspend fun mime() {
        frame = Mime.at(Mime.STILL)
        if (currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f) return
        val start = withInfiniteAnimationFrameNanos { it }
        var shown = start
        while (true) withInfiniteAnimationFrameNanos { now ->
            // Saniyede 30 kare yeter.
            if (now - shown >= 30_000_000) {
                shown = now
                frame = Mime.at(Mime.STILL + (now - start) / 1e9f)
            }
        }
    }

    /** Görüntü kesilince ışık birden kaybolmaz, söner. */
    suspend fun fade() {
        frame = null
        cool()
    }

    /** Kalan ışık sönene kadar ekranı yeniden çizdirir. Ekran çizilmiyorsa bir saniyede bırakır, ışık o sürede zaten söner. */
    suspend fun cool() {
        val start = withFrameNanos { it }
        while (hot && withFrameNanos { it } - start < 1_000_000_000) tick++
    }

    private fun paint(ring: Ring, columns: Int, cellX: Float, cellY: Float) {
        for (i in heat.indices) {
            val dx = (i % columns + 0.5f) * cellX - ring.center.x
            val dy = (i / columns + 0.5f) * cellY - ring.center.y
            val away = abs(sqrt(dx * dx + dy * dy) - ring.radius) / RING
            if (away < 3f) heat[i] = max(heat[i], ring.strength * exp(-away * away))
        }
    }

    private inner class Brush(val frame: SignFrame, panel: Rect, val columns: Int, val cellX: Float, val cellY: Float) {
        private val sample = frame is Mime.Frame
        private val picture = if (sample) mimeIn(room) else pictureIn(panel, frame.ratio)
        private val mirror = !sample && mirrored()

        // Işık görüntünün dışına taşmasın.
        private val firstColumn = ceil(picture.left / cellX).toInt()
        private val lastColumn = floor(picture.right / cellX).toInt() - 1
        private val firstRow = ceil(picture.top / cellY).toInt()
        private val lastRow = floor(picture.bottom / cellY).toInt() - 1

        fun paint() {
            if (picture.isEmpty) return
            for (hand in intArrayOf(LEFT_HAND, RIGHT_HAND)) if (frame.sees(hand)) {
                val palm = (at(hand + 9) - at(hand)).getDistance()
                val thick = (palm * 0.17f).coerceIn(3.6f, 12f)
                for ((a, b) in BONES) line(at(hand + a), at(hand + b), thick, 1f)
            }
            if (frame.sees(SignFrame.NOSE)) for (part in Face.parts) part.zipWithNext { a, b -> line(at(a), at(b), 3.2f, 0.62f) }
        }

        fun at(point: Int) = frame.on(picture, point, mirror)

        /** İki nokta arasına düşen, kenarlara doğru yumuşayan ışık. */
        fun line(a: Offset, b: Offset, thick: Float, strength: Float) {
            val reach = thick * 2.2f
            val left = ((min(a.x, b.x) - reach) / cellX).toInt().coerceAtLeast(firstColumn)
            val right = ((max(a.x, b.x) + reach) / cellX).toInt().coerceAtMost(lastColumn)
            val top = ((min(a.y, b.y) - reach) / cellY).toInt().coerceAtLeast(firstRow)
            val bottom = ((max(a.y, b.y) + reach) / cellY).toInt().coerceAtMost(lastRow)
            val way = b - a
            val length = max(way.x * way.x + way.y * way.y, 0.01f)
            for (row in top..bottom) for (column in left..right) {
                val x = (column + 0.5f) * cellX - a.x
                val y = (row + 0.5f) * cellY - a.y
                val t = ((x * way.x + y * way.y) / length).coerceIn(0f, 1f)
                val dx = x - way.x * t
                val dy = y - way.y * t
                val away = sqrt(dx * dx + dy * dy) / thick
                val i = row * columns + column
                heat[i] = max(heat[i], strength * exp(-away * away))
            }
        }
    }

    private companion object {
        /** Işığın üçte birine inmesi için geçen milisaniye. */
        const val TRAIL = 160f

        /** Halkanın kalınlığı, dp. */
        const val RING = 16f

        val BONES = listOf(
            0 to 1, 1 to 2, 2 to 3, 3 to 4, 0 to 5, 5 to 6, 6 to 7, 7 to 8, 5 to 9, 9 to 10, 10 to 11, 11 to 12,
            9 to 13, 13 to 14, 14 to 15, 15 to 16, 13 to 17, 17 to 18, 18 to 19, 19 to 20, 0 to 17, 0 to 9,
        )
    }
}

/** Yüzdeki noktaların, işarette anlam taşıyan parçaları. */
internal object Face {
    val Lips = listOf(61, 146, 91, 181, 84, 17, 314, 405, 321, 375, 291, 409, 270, 269, 267, 0, 37, 39, 40, 185, 61)
    val LeftEye = listOf(263, 249, 390, 373, 374, 380, 381, 382, 362, 398, 384, 385, 386, 387, 388, 466, 263)
    val RightEye = listOf(33, 7, 163, 144, 145, 153, 154, 155, 133, 173, 157, 158, 159, 160, 161, 246, 33)
    val LeftBrow = listOf(300, 293, 334, 296, 336)
    val RightBrow = listOf(70, 63, 105, 66, 107)
    val parts = listOf(Lips, LeftEye, RightEye, LeftBrow, RightBrow)
}

/**
 * Kamera görüntüsünün panelde durduğu yer. Panelin biçimi görüntüye yakınsa onu doldurur, taşan kenarlar kırpılır.
 * Yanlardan çok kırpılacaksa eller kadraj dışında kalmasın diye görüntü küçülür ve panelin içinde çerçeveli durur.
 *
 * @param ratio görüntünün eni / boyu
 */
fun pictureIn(panel: Rect, ratio: Float): Rect {
    val shape = panel.width / panel.height
    if (shape / ratio > 0.8f && ratio / shape > 0.62f) return panel
    val room = panel.deflate(Corners.PanelInset.value)
    val width = min(room.width, room.height * ratio)
    return Rect(room.center - Offset(width / 2, width / ratio / 2), room.center + Offset(width / 2, width / ratio / 2))
}

/** Görüntüdeki noktanın ekrandaki yeri. */
internal fun SignFrame.on(picture: Rect, point: Int, mirrored: Boolean): Offset {
    val scale = max(picture.width / ratio, picture.height)
    val x = (x(point) - ratio / 2) * scale
    return picture.center + Offset(if (mirrored) -x else x, (y(point) - 0.5f) * scale)
}

/** Örnek kişi boş yere sığdığı kadar büyür. Seçilemeyecek kadar küçülecekse hiç çizilmez. */
private fun mimeIn(room: Rect): Rect {
    val height = min(room.height, room.width / Mime.RATIO)
    if (height < 120f) return Rect.Zero
    val half = Offset(height * Mime.RATIO / 2, height / 2)
    return Rect(room.center - half, room.center + half)
}
