package com.erenkng.canliceviri.ui.stage

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.erenkng.canliceviri.Side
import com.erenkng.canliceviri.ui.theme.Corners
import com.erenkng.canliceviri.ui.theme.LocalMaterial
import com.erenkng.canliceviri.ui.theme.LocalPalette
import com.erenkng.canliceviri.ui.theme.Material
import com.erenkng.canliceviri.ui.theme.Palette
import com.erenkng.canliceviri.ui.theme.smoothRect
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.isActive

/** Zemin, iki panelin yüzeyi ve üstlerindeki kenar ışığı. Yazılar ve düğmeler bunun üstüne gelir. */
@Composable
fun Backdrop(
    mine: () -> Rect,
    theirs: () -> Rect,
    speaking: Side?,
    voice: () -> Float,
    wide: Boolean,
    modifier: Modifier = Modifier,
    opening: () -> Float = { 1f },
) {
    val palette = LocalPalette.current
    val material = LocalMaterial.current
    val texture = rememberTexture(material)
    val light = rememberLight(speaking, voice)
    val path = remember { Path() }
    val painter = remember(material, palette.dark) { LightPainter(material, palette) }

    Canvas(modifier) {
        drawRect(palette.ground)
        texture(palette, 0.45f)
        panel(path, theirs(), palette.other, palette, texture)
        panel(path, mine(), palette.panel, palette, texture)
        painter.draw(this, light(wide).opened(opening()))
    }
}

/** Ekran açılırken ışık bütün kenarlarda parlar, geçiş bittikçe yerine çekilir. */
private fun LightState.opened(progress: Float): LightState {
    if (progress >= 1f) return this
    val burst = sin(progress * PI.toFloat())
    return copy(time = time + progress * 1.6f, mine = max(mine, burst), theirs = max(theirs, burst), voice = max(voice, burst))
}

private typealias Texture = DrawScope.(Palette, Float) -> Unit

@Composable
fun rememberTexture(material: Material): Texture {
    val image = ImageBitmap.imageResource(material.texture)
    return remember(image) {
        val brush = ShaderBrush(ImageShader(image, TileMode.Repeated, TileMode.Repeated))
        val draw: Texture = { palette, alpha -> drawRect(brush, alpha = alpha, colorFilter = ColorFilter.tint(palette.fleck)) }
        draw
    }
}

private fun DrawScope.panel(path: Path, dp: Rect, color: Color, palette: Palette, texture: Texture) {
    if (dp.height < 1f || dp.width < 1f) return
    path.reset()
    path.smoothRect(Rect(dp.left * density, dp.top * density, dp.right * density, dp.bottom * density), Corners.Panel.toPx())
    clipPath(path) {
        drawRect(color)
        texture(palette, 0.45f)
    }
}

/** Biri konuşurken akar, susulunca birkaç saniyede durulur; duran ışık pil harcamaz. */
@Composable
private fun rememberLight(speaking: Side?, voice: () -> Float): (Boolean) -> LightState {
    val context = LocalContext.current
    val still = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val mine by animateFloatAsState(
        when (speaking) { Side.Mine -> 1f; Side.Theirs -> 0f; null -> 0.62f }, tween(700), label = "benim ışığım",
    )
    val theirs by animateFloatAsState(if (speaking == Side.Theirs) 1f else 0f, tween(700), label = "karşı ışık")
    var time by remember { mutableFloatStateOf(2.4f) }
    var level by remember { mutableFloatStateOf(0f) }
    val currentVoice by rememberUpdatedState(voice)

    LaunchedEffect(speaking, still) {
        if (still) return@LaunchedEffect
        var last = withFrameNanos { it }
        var speed = 1f
        var quiet = 0f
        while (isActive && speed > 0.01f) {
            withFrameNanos { now ->
                val dt = (now - last) / 1e9f
                // Saniyede 30 kare bu yumuşak ışığa yeter.
                if (dt >= 0.03f) {
                    last = now
                    val step = dt.coerceAtMost(0.1f)
                    if (speaking == null) {
                        quiet += step
                        if (quiet > 5f) speed = (speed - step / 3f).coerceAtLeast(0f)
                    }
                    val target = if (speaking == null) 0f else currentVoice()
                    level += (target - level) * if (target > level) 0.45f else 0.14f
                    time += step * speed * (1f + level)
                }
            }
        }
    }
    return { wide -> LightState(time, mine, theirs, level, wide) }
}

private class LightPainter(material: Material, private val palette: Palette) {
    private val colors = material.glow.map { it.toArgb() and 0xFFFFFF }.toIntArray()
    private val smooth = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val mask = Paint().apply { blendMode = BlendMode.DST_IN }
    private val target = RectF()
    private var size = Size.Zero
    private var light: EdgeLight? = null
    private var frames = emptyList<Frame>()
    private var next = 0

    private class Frame(val glow: Bitmap, val dots: Bitmap)

    fun draw(scope: DrawScope, state: LightState) = with(scope) {
        if (this@LightPainter.size != size) build(size, this)
        val light = light ?: return@with
        light.render(state, colors, palette.dark)
        // Sırayla dönmek, ekran kartının okuduğu görüntünün üstüne yazmayı önler.
        val frame = frames[next]
        next = (next + 1) % frames.size
        frame.glow.setPixels(light.glow, 0, light.columns, 0, 0, light.columns, light.rows)
        frame.dots.setPixels(light.dots, 0, light.columns, 0, 0, light.columns, light.rows)
        target.set(0f, 0f, size.width, size.height)
        drawIntoCanvas {
            // BitmapShader kullanma: içeriği değişen görüntünün eski hâlini önbellekte tutabiliyor.
            val canvas = it.nativeCanvas
            canvas.drawBitmap(frame.glow, null, target, smooth)
            val layer = canvas.saveLayer(target, null)
            canvas.drawBitmap(frame.dots, null, target, smooth)
            canvas.drawRect(target, mask)
            canvas.restoreToCount(layer)
        }
    }

    private fun build(size: Size, density: Density) {
        this.size = size
        light = null
        if (size.width < 1f || size.height < 1f) return
        val made = EdgeLight(size.width / density.density, size.height / density.density, SCREEN_CORNER)
        frames = List(3) {
            Frame(
                Bitmap.createBitmap(made.columns, made.rows, Bitmap.Config.ARGB_8888),
                Bitmap.createBitmap(made.columns, made.rows, Bitmap.Config.ARGB_8888),
            )
        }
        mask.shader = dotPattern(density)
        light = made
    }

    private fun dotPattern(density: Density): Shader = with(density) {
        val cell = 7.5.dp.toPx().roundToInt().coerceAtLeast(4)
        val tile = Bitmap.createBitmap(cell, cell, Bitmap.Config.ARGB_8888)
        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
        android.graphics.Canvas(tile).drawCircle(cell / 2f, cell / 2f, 1.55.dp.toPx(), dot)
        BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    private companion object {
        const val SCREEN_CORNER = 40f
    }
}
