package com.erenkng.canliceviri.ui.stage

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.Window
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import com.erenkng.canliceviri.ui.sign.HandLight
import kotlin.coroutines.resume
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * İşaret bölümünün açılıp kapanması. Eski ekranın resmi üstte durur; simgeye dokunulan yerden büyüyen
 * halkanın içinde yeni ekran görünür. Çıkarken halka aynı yere kapanır.
 *
 * @param light halkanın kenarında yanan noktalı ışık
 */
class Iris(private val light: HandLight) {
    private var picture by mutableStateOf<ImageBitmap?>(null)
    private val opened = Animatable(0f)
    private var inward = false
    private var from = Offset.Unspecified
    private var screen = Size.Zero

    /** Ekrana son dokunulan yer, piksel. */
    private var touch = Offset.Unspecified

    /** Geçiş sürüyor; ağır işler bitmesini beklemeli. */
    val turning get() = picture != null

    /**
     * @param closing açıldığı yere geri kapanır
     * @param photo eski ekranın resmi; çekilemezse ekran geçişsiz değişir
     * @param change ekranı değiştirir
     */
    suspend fun turn(closing: Boolean, density: Float, photo: suspend () -> ImageBitmap?, change: () -> Unit) {
        val old = photo()
        if (old != null) {
            inward = closing
            if (!closing) from = touch
            screen = Size(old.width.toFloat(), old.height.toFloat())
            opened.snapTo(0f)
            picture = old
        }
        change()
        if (old == null) return
        try {
            // Yeni ekranın ilk çizimi uzun sürer; halka ondan sonra kıpırdasın.
            repeat(2) { withFrameNanos { } }
            opened.animateTo(1f, tween(TIME, easing = FastOutSlowInEasing)) {
                light.ring = HandLight.Ring(center() / density, radius() / density, 1f - value * value)
            }
        } finally {
            if (picture === old) {
                picture = null
                light.ring = null
            }
        }
        light.cool()
    }

    private fun center() = if (from.isSpecified) Offset(from.x.coerceIn(0f, screen.width), from.y.coerceIn(0f, screen.height)) else Offset(screen.width, screen.height) / 2f

    private fun radius(): Float {
        val at = center()
        val far = hypot(max(at.x, screen.width - at.x), max(at.y, screen.height - at.y))
        return far * if (inward) 1f - opened.value else opened.value
    }

    /** Geçiş sürerken eski ekranı gösterir ve dokunulan yeri izler. Ekrandaki her şeyin üstünde durmalı. */
    @Composable
    fun Curtain() {
        val old = picture ?: return
        val hole = remember { Path() }
        Canvas(Modifier.fillMaxSize()) {
            hole.rewind()
            hole.addOval(Rect(center(), radius()))
            clipPath(hole, if (inward) ClipOp.Intersect else ClipOp.Difference) {
                drawImage(old, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
            }
        }
    }

    fun Modifier.follow() = pointerInput(Unit) {
        awaitEachGesture { touch = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position }
    }

    private companion object {
        const val TIME = 640
    }
}

/** Pencerenin o anki görüntüsü; daha çizilmemişse null. */
suspend fun Window.photo(): ImageBitmap? {
    val view = decorView
    if (view.width == 0 || view.height == 0) return null
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    return suspendCancellableCoroutine { next ->
        try {
            PixelCopy.request(this, bitmap, { next.resume(bitmap.asImageBitmap().takeIf { _ -> it == PixelCopy.SUCCESS }) }, Handler(Looper.getMainLooper()))
        } catch (_: IllegalArgumentException) {
            next.resume(null)
        }
    }
}
