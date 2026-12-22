package com.erenkng.canliceviri

import com.erenkng.canliceviri.engine.sign.SignFrame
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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Bir elin duruşu. Yer, omuzların ortasına göre ve omuz genişliği birimindedir; parmaklar 0 açık, 1 kapalı. */
class Hand(val x: Float, val y: Float, val fingers: FloatArray, val turn: Float = 0f)

/** İşaretin 0 ile 1 arasındaki bir anında sağ ve sol el. */
typealias Motion = (Float) -> Pair<Hand?, Hand?>

private fun wave(t: Float, turns: Float) = sin(t * turns * 2 * PI.toFloat())
private val Flat = FloatArray(5)
private val Fist = FloatArray(5) { 1f }
private val Three = floatArrayOf(1f, 0f, 0f, 0f, 1f)
private val Two = floatArrayOf(1f, 0f, 0f, 1f, 1f)

/** Gerçek işaretlere benzeyen, birbirinden yalnız eliyle ya da yalnız yeriyle ayrılanları da olan hareketler. */
object Motions {
    val water: Motion = { t -> Hand(0.02f, -0.42f + 0.1f * wave(t, 2f), Three) to null }
    val mother: Motion = { t -> Hand(0.02f + 0.08f * wave(t, 2f), -0.42f, Flat, -0.5f) to null }
    val thanks: Motion = { t -> Hand(-0.02f - 0.2f * t, -0.4f + 0.55f * t, Flat, -0.3f) to null }
    val hello: Motion = { t -> Hand(-0.8f + 0.15f * wave(t, 2f), -0.65f, Flat, 0.5f * wave(t, 2f)) to null }
    val coffee: Motion = { t -> Hand(0.1f * wave(t, 1.5f), -0.05f + 0.08f * wave(t + 0.17f, 1.5f), Fist, 1.2f) to Hand(0.05f, 0.2f, Fist, -1.2f) }
    val book: Motion = { t -> Hand(-0.08f - 0.3f * t, 0.1f, Flat, -0.9f * t) to Hand(0.08f + 0.3f * t, 0.1f, Flat, 0.9f * t) }
    val see: Motion = { t -> Hand(-0.1f - 0.35f * t, -0.6f + 0.3f * t, Two) to null }

    /** Hiçbirine benzemeyen bir hareket. */
    val strange: Motion = { t -> Hand(-0.9f, 0.35f - 0.9f * t, Fist, 0.4f) to Hand(0.9f, -0.5f + 0.9f * t, Fist, -0.4f) }

    val all = mapOf("su" to water, "anne" to mother, "teşekkürler" to thanks, "merhaba" to hello, "kahve" to coffee, "kitap" to book, "görmek" to see)
}

/**
 * Kameranın karşısındaki örnek kişi ve onun çekilen kareleri. Kişinin boyu, yeri, eli değişebilir;
 * noktaları gerçek kameradaki gibi biraz titrer.
 *
 * @param span omuz genişliği, görüntünün boyuna oranla
 * @param shake telefonu tutan elin titremesi, görüntünün boyuna oranla
 */
class FakeSigner(
    var span: Float = 0.27f,
    var x: Float = 0f,
    private val y: Float = 0f,
    private val leftHanded: Boolean = false,
    private val fps: Int = 20,
    private val noise: Float = 0.012f,
    private val shake: Float = 0f,
    seed: Int = 1,
) {
    val frames = mutableListOf<SignFrame>()
    var time = 10_000L
        private set
    private val random = Random(seed)

    /** Kaşların ve başın o anki hâli. */
    var brows = 0f
    var turn = 0f
    var bow = 0f

    /** Eller görünmüyor. */
    fun rest(ms: Long) = shoot(ms) { null to null }

    /** Kimse görünmüyor. */
    fun nobody(ms: Long): FakeSigner {
        repeat((ms * fps / 1000).toInt()) {
            frames += SignFrame(time, FloatArray(SignFrame.COUNT * 3) { Float.NaN }, RATIO)
            time += 1000L / fps
        }
        return this
    }

    /** Eller kucakta, dirsekten aşağıda duruyor. */
    fun lap(ms: Long) = shoot(ms) { Hand(-0.25f, 1.35f, Flat) to Hand(0.25f, 1.35f, Flat) }

    /** Eli kaldırır, işareti yapar, indirir. */
    fun sign(motion: Motion, ms: Long = 900, lower: Boolean = true): FakeSigner {
        shoot(160) { t -> motion(0f).down(1f - t) }
        shoot(ms) { t -> motion(t) }
        if (lower) shoot(160) { t -> motion(1f).down(t) }
        return this
    }

    /** İşaretin son hâlinde durur. */
    fun hold(motion: Motion, ms: Long) = shoot(ms) { motion(1f) }

    fun shoot(ms: Long, hands: Motion): FakeSigner {
        val count = (ms * fps / 1000).toInt().coerceAtLeast(1)
        repeat(count) {
            val (right, left) = hands(it / (count - 1f).coerceAtLeast(1f))
            frames += frame(right, left)
            time += 1000L / fps
        }
        return this
    }

    private fun Pair<Hand?, Hand?>.down(t: Float) = first?.lower(t) to second?.lower(t)
    private fun Hand.lower(t: Float) = Hand(x * (1 + 0.3f * t), y + (1.4f - y) * t, fingers, turn)

    fun frame(right: Hand?, left: Hand?): SignFrame {
        val points = FloatArray(SignFrame.COUNT * 3) { Float.NaN }
        val cx = RATIO / 2 + x + (random.nextFloat() - 0.5f) * 2 * shake
        val cy = 0.56f + y + (random.nextFloat() - 0.5f) * 2 * shake
        val side = if (leftHanded) -1f else 1f
        fun put(point: Int, dx: Float, dy: Float, z: Float = 0f) {
            fun tremble() = (random.nextFloat() - 0.5f) * noise
            points[point * 3] = (cx + (dx + tremble()) * span) / RATIO
            points[point * 3 + 1] = cy + (dy + tremble()) * span
            points[point * 3 + 2] = z * span / RATIO
        }
        put(LEFT_SHOULDER, 0.5f, 0f)
        put(RIGHT_SHOULDER, -0.5f, 0f)
        put(LEFT_ELBOW, 0.62f, 0.85f)
        put(RIGHT_ELBOW, -0.62f, 0.85f)
        // Görünmeyen el yanda sarkar.
        put(if (leftHanded) LEFT_WRIST else RIGHT_WRIST, (right?.x ?: -0.66f) * side, right?.y ?: 1.55f)
        put(if (leftHanded) RIGHT_WRIST else LEFT_WRIST, (left?.x ?: 0.66f) * side, left?.y ?: 1.55f)
        put(NOSE, 0.6f * turn, -0.62f + 0.6f * bow)
        put(LEFT_EYE, 0.145f, -0.76f)
        put(RIGHT_EYE, -0.145f, -0.76f)
        put(LEFT_CHEEK, 0.3f, -0.62f)
        put(RIGHT_CHEEK, -0.3f, -0.62f)

        // Kişinin sağ eli görüntünün solundadır.
        fun draw(hand: Hand, first: Int, mirror: Float) {
            put(first, hand.x * side, hand.y)
            for (finger in 0..4) {
                val base = if (finger == 0) -0.75f else -0.3f + 0.2f * (finger - 1)
                val length = if (finger == 0) 0.3f else 0.44f - 0.02f * finger
                val curl = hand.fingers[finger]
                for (joint in 1..4) {
                    // Kapalı parmak avuca döner: ucu yaklaşır, kameraya çıkar.
                    val open = if (finger == 0) length * (0.25f + 0.25f * joint) else 0.36f + length * (joint - 1) / 3f
                    val shut = if (finger == 0) length * 0.7f else 0.36f - 0.05f * (joint - 1)
                    val reach = open + (shut - open) * curl
                    val angle = base * mirror + hand.turn
                    put(first + finger * 4 + joint, (hand.x + sin(angle) * reach) * side, hand.y - cos(angle) * reach, -0.1f * curl * (joint - 1))
                }
            }
        }
        right?.let { draw(it, if (leftHanded) LEFT_HAND else RIGHT_HAND, 1f) }
        left?.let { draw(it, if (leftHanded) RIGHT_HAND else LEFT_HAND, -1f) }
        return SignFrame(time, points, RATIO, brows)
    }

    private companion object {
        const val RATIO = 0.75f
    }
}
