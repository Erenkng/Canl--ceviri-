package com.erenkng.canliceviri.ui.sign

import android.hardware.display.DisplayManager
import android.util.Log
import android.util.Size
import android.view.Surface
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.viewfinder.core.ImplementationMode
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.erenkng.canliceviri.engine.sign.SignEye
import com.erenkng.canliceviri.ui.theme.Corners
import com.erenkng.canliceviri.ui.theme.SmoothCorners
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation

/**
 * Kameranın görüntüsü. Ekranda kaldığı sürece kareler [eye] ile okunur, ekrandan kalkınca kamera kapanır.
 *
 * @param ready bitene kadar kamera açılmaz; açılırken ekran takılmasın
 */
@Composable
fun CameraView(front: Boolean, eye: SignEye, onBroken: () -> Unit, ready: suspend () -> Unit = {}) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val rotation = displayRotation()
    var request by remember { mutableStateOf<SurfaceRequest?>(null) }
    var ratio by remember { mutableFloatStateOf(3f / 4) }

    LaunchedEffect(front, owner, rotation) {
        ready()
        val shape = ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
        val preview = Preview.Builder().setResolutionSelector(shape.build()).setTargetRotation(rotation).build()
        val analysis = ImageAnalysis.Builder()
            .setResolutionSelector(shape.setResolutionStrategy(ResolutionStrategy(FRAME, ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build())
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .setOutputImageRotationEnabled(true)
            .setTargetRotation(rotation)
            .build()
        preview.setSurfaceProvider { request = it }
        analysis.setAnalyzer(eye.thread, eye)
        val cameras = try {
            ProcessCameraProvider.awaitInstance(context)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Kamera bulunamadı", e)
            onBroken()
            return@LaunchedEffect
        }
        try {
            val sides = listOf(CameraSelector.DEFAULT_BACK_CAMERA, CameraSelector.DEFAULT_FRONT_CAMERA)
            // İstenen yönde kamera yoksa öbürü açılır.
            val side = (if (front) sides.reversed() else sides).first { cameras.hasCamera(it) }
            val camera = cameras.bindToLifecycle(owner, side, preview, analysis)
            // Algılayıcı yan durur: çeyrek dönüyorsa görüntü diktir.
            ratio = if (camera.cameraInfo.getSensorRotationDegrees(rotation) % 180 == 90) 3f / 4 else 4f / 3
            awaitCancellation()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Kamera açılmadı", e)
            onBroken()
        } finally {
            analysis.clearAnalyzer()
            cameras.unbind(preview, analysis)
            eye.rest()
            request = null
        }
    }

    request?.let { current ->
        val shown = remember(front) { Animatable(0f) }
        LaunchedEffect(front) { shown.animateTo(1f, tween(420, 180)) }
        // Yuvarlak köşeyle kırpılabilmesi için görüntü pencerenin içine çizilir.
        Picture(ratio, Modifier.graphicsLayer { alpha = shown.value }) { CameraXViewfinder(current, Modifier.fillMaxSize(), ImplementationMode.EMBEDDED) }
    }
}

/**
 * Ekranın yönü. Ekran dönünce uygulama yeniden başlamaz, kameraya yeni yönü söylemek gerekir.
 * Yandan öbür yana çevrilince yerleşim de değişmediği için yön ekranın kendisinden dinlenir.
 */
@Composable
private fun displayRotation(): Int {
    val view = LocalView.current
    return produceState(view.display?.rotation ?: Surface.ROTATION_0, view) {
        val displays = view.context.getSystemService(DisplayManager::class.java)
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(id: Int) = Unit
            override fun onDisplayRemoved(id: Int) = Unit
            override fun onDisplayChanged(id: Int) {
                value = view.display?.rotation ?: value
            }
        }
        listener.onDisplayChanged(0)
        displays.registerDisplayListener(listener, null)
        awaitDispose { displays.unregisterDisplayListener(listener) }
    }.value
}

/** Görüntüyü panelde [pictureIn] ile bulunan yere koyar; çerçeveli duruyorsa köşesi panelinkinin içine oturur. */
@Composable
fun Picture(ratio: Float, modifier: Modifier = Modifier, content: @Composable () -> Unit) = BoxWithConstraints(modifier.fillMaxSize()) {
    if (maxWidth < 1.dp || maxHeight < 1.dp) return@BoxWithConstraints
    val panel = Rect(0f, 0f, maxWidth.value, maxHeight.value)
    val at = pictureIn(panel, ratio)
    Box(
        Modifier.offset(at.left.dp, at.top.dp).size(at.width.dp, at.height.dp)
            .then(if (at == panel) Modifier else Modifier.clip(SmoothCorners(Corners.InPanel))),
    ) { content() }
}

private const val TAG = "CanliCeviri"
private val FRAME = Size(640, 480)
