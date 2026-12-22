package com.erenkng.canliceviri.engine.sign

import android.content.Context
import android.os.SystemClock
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.channels.FileChannel
import kotlin.math.exp
import org.tensorflow.lite.Interpreter

private const val TAG = "CanliCeviri"

/** Hazır gelen Amerikan İşaret Dili (ASL) kelimelerini tanır. Model, işaret bölümü açılınca arka planda açılır. */
class AslReader(private val context: Context) : SignReader {
    private val words by lazy { context.assets.open("isaret/asl.tsv").bufferedReader().useLines(::parse) }
    private var model: Interpreter? = null

    override val size get() = words.size

    override suspend fun warm() {
        if (model != null) return
        val started = SystemClock.uptimeMillis()
        val first = read(List(20, ::sample)).first()
        Log.i(TAG, "İşaret modeli ${SystemClock.uptimeMillis() - started} ms'de hazır, örnek işaret: ${first.word.key} ${first.chance}")
    }

    override suspend fun read(sign: List<SignFrame>): List<Guess> {
        val frames = even(sign)
        val chances = chances(points(frames), frames.size)
        return chances.indices.sortedByDescending { chances[it] }.take(4).map { Guess(words[it], chances[it]) }
    }

    /** Okuma sürerken bölüm kapanabilir; model o sırada kapatılmaz. */
    @Synchronized
    private fun chances(points: FloatBuffer, frames: Int): FloatArray {
        val model = model ?: open().also { model = it }
        model.resizeInput(0, intArrayOf(frames, SignFrame.COUNT, 3))
        val out = FloatArray(words.size)
        model.run(points, out)
        return softmax(out)
    }

    private fun open(): Interpreter {
        val file = context.assets.openFd("isaret/asl.tflite").use { asset ->
            asset.createInputStream().channel.use { it.map(FileChannel.MapMode.READ_ONLY, asset.startOffset, asset.declaredLength) }
        }
        return try {
            Interpreter(file, Interpreter.Options().setNumThreads(2))
        } catch (e: LinkageError) {
            // Kitaplık bu telefonda çalışmıyorsa uygulama kapanmasın.
            throw IllegalStateException(e)
        }
    }

    @Synchronized
    override fun close() {
        model?.close()
        model = null
    }

    companion object {
        /** Satırlar modelin çıktısıyla aynı sıradadır. */
        fun parse(lines: Sequence<String>) = lines.filterNot { it.startsWith("#") }.map { line ->
            val (key, english, turkish) = line.split('\t')
            SignWord("asl:$key", turkish, english)
        }.toList()

        /**
         * Kareleri eşit aralığa getirir. Telefon yavaşsa kareler seyrek ve düzensiz gelir, model ise saniyede
         * 20-30 karelik kayıtlarla eğitildi. İki karede de görülen noktanın ara konumu bulunur, yoksa yakın karedeki alınır.
         */
        fun even(sign: List<SignFrame>, step: Long = 40): List<SignFrame> {
            if (sign.size < 2) return sign
            var next = 1
            return (sign.first().time..sign.last().time step step).map { time ->
                while (sign[next].time < time) next++
                val a = sign[next - 1]
                val b = sign[next]
                val part = (time - a.time) / (b.time - a.time).toFloat()
                val near = if (part < 0.5f) a else b
                SignFrame(time, FloatArray(a.points.size) { i ->
                    val between = a.points[i] + (b.points[i] - a.points[i]) * part
                    if (between.isNaN()) near.points[i] else between
                }, a.ratio)
            }
        }

        /** Model görülmeyen noktayı NaN olarak bekler, kareler de öyle tutar. */
        private fun points(sign: List<SignFrame>): FloatBuffer =
            ByteBuffer.allocateDirect(sign.size * SignFrame.COUNT * 3 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
                sign.forEach { put(it.points) }
                rewind()
            }

        /** Modeli denemek için uydurma bir kare; hep aynı sonucu vermeli. */
        private fun sample(at: Int) = SignFrame(at * 33L, FloatArray(SignFrame.COUNT * 3) { ((it * 7 + at * 3) % 100) / 100f }, 0.75f)

        fun softmax(values: FloatArray): FloatArray {
            val top = values.max()
            val raised = values.map { exp(it - top) }
            val sum = raised.sum()
            return FloatArray(values.size) { raised[it] / sum }
        }
    }
}
