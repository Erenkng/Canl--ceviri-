package com.erenkng.canliceviri.engine.sign

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.holisticlandmarker.HolisticLandmarker
import com.google.mediapipe.tasks.vision.holisticlandmarker.HolisticLandmarkerResult
import java.util.concurrent.Executors
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

private const val TAG = "CanliCeviri"

/**
 * Kameranın karelerinde el, yüz ve vücut noktalarını bulur. Kare okunduktan sonra atılır:
 * görüntü ne saklanır ne de telefondan çıkar.
 */
class SignEye(private val context: Context) : ImageAnalysis.Analyzer {
    private val _frames = MutableSharedFlow<Result<SignFrame>>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val frames: SharedFlow<Result<SignFrame>> = _frames

    /** Model aynı iş parçacığında açılıp kapanmalı. */
    val thread = Executors.newSingleThreadExecutor()
    private var finder: HolisticLandmarker? = null
    private var broken = false
    private var picture: Bitmap? = null
    private var last = 0L
    private var count = 0
    private var spent = 0L

    override fun analyze(image: ImageProxy): Unit = image.use {
        if (broken) return@use
        try {
            val finder = finder ?: open().also { finder = it }
            last = maxOf(last + 1, SystemClock.uptimeMillis())
            val result = finder.detectForVideo(BitmapImageBuilder(image.read()).build(), last)
            spent += SystemClock.uptimeMillis() - last
            if (++count == 50) Log.i(TAG, "El ve yüz, kare başına ortalama ${spent / count} ms'de bulundu")
            _frames.tryEmit(Result.success(result.toFrame(last, image.width / image.height.toFloat())))
        } catch (e: RuntimeException) {
            fail(e)
        } catch (e: LinkageError) {
            fail(e)
        }
    }

    /** Model ya da kitaplığı bu telefonda çalışmıyorsa her karede yeniden denemenin anlamı yok. */
    private fun fail(e: Throwable) {
        Log.e(TAG, "Noktalar bulunamadı", e)
        broken = true
        _frames.tryEmit(Result.failure(e))
    }

    /** Moddan çıkınca modelin belleği geri verilir; kamera yeniden açılırsa model de açılır. */
    fun rest() = thread.execute {
        finder?.close()
        finder = null
        picture = null
        broken = false
        count = 0
        spent = 0
    }

    private fun open(): HolisticLandmarker {
        val started = SystemClock.uptimeMillis()
        val options = HolisticLandmarker.HolisticLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("isaret/govde.task").build())
            .setRunningMode(RunningMode.VIDEO)
            .setOutputFaceBlendshapes(true)
            .build()
        return HolisticLandmarker.createFromOptions(context, options).also {
            Log.i(TAG, "El ve yüz modeli ${SystemClock.uptimeMillis() - started} ms'de açıldı")
        }
    }

    private fun ImageProxy.read(): Bitmap {
        val plane = planes[0]
        val wide = plane.rowStride / plane.pixelStride
        val bitmap = picture?.takeIf { it.width == wide && it.height == height }
            ?: Bitmap.createBitmap(wide, height, Bitmap.Config.ARGB_8888).also { picture = it }
        plane.buffer.rewind()
        bitmap.copyPixelsFromBuffer(plane.buffer)
        return if (wide == width) bitmap else Bitmap.createBitmap(bitmap, 0, 0, width, height)
    }
}

private fun HolisticLandmarkerResult.toFrame(time: Long, ratio: Float): SignFrame {
    val points = FloatArray(SignFrame.COUNT * 3) { Float.NaN }
    fun put(from: Int, count: Int, found: List<NormalizedLandmark>) {
        for (i in 0 until minOf(count, found.size)) {
            val at = (from + i) * 3
            points[at] = found[i].x()
            points[at + 1] = found[i].y()
            points[at + 2] = found[i].z()
        }
    }
    put(0, SignFrame.LEFT_HAND, faceLandmarks())
    put(SignFrame.LEFT_HAND, SignFrame.HAND_POINTS, leftHandLandmarks())
    put(SignFrame.BODY, SignFrame.RIGHT_HAND - SignFrame.BODY, poseLandmarks())
    put(SignFrame.RIGHT_HAND, SignFrame.HAND_POINTS, rightHandLandmarks())

    var up = 0f
    var sides = 0f
    var down = 0f
    faceBlendshapes().ifPresent { shapes ->
        shapes.forEach {
            when (it.categoryName()) {
                "browInnerUp" -> up = it.score()
                "browOuterUpLeft", "browOuterUpRight" -> sides += it.score() / 2
                "browDownLeft", "browDownRight" -> down += it.score() / 2
            }
        }
    }
    return SignFrame(time, points, ratio, maxOf(up, sides) - down)
}
