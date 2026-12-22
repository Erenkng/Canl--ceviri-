package com.erenkng.canliceviri.ui.stage

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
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
    burst: () -> Float = { 0f },
    intro: Intro = Intro.Done,
) {
    val palette = LocalPalette.current
    val material = LocalMaterial.current
    val texture = rememberTexture(material)
    val light = rememberLight(speaking, voice)
    val path = remember { Path() }
    val painter = remember { LightPainter() }
    val ground by blended(palette.ground)
    val mineColor by blended(palette.panel)
    val theirsColor by blended(palette.other)
    val fleck by blended(palette.fleck)
    val glow = material.glow.map { blended(it) }

    Canvas(modifier) {
        val shown = intro.surface
        val (m, t) = mine() to theirs()
        drawRect(ground)
        texture(fleck, 0.45f * shown)
        panel(path, t, theirsColor, fleck, texture, shown)
        panel(path, m, mineColor, fleck, texture, shown)
        painter.draw(this, glow, palette.dark, light(wide).flare(shown, max(intro.burst, burst())))
        if (intro.running) {
            val screen = size / density
            when {
                m.isEmpty -> intro.grow(Rect(GAP, GAP, screen.width - GAP, screen.height - GAP), true, true, screen).let { introRings(intro, it, it, palette) }
                t.isEmpty -> introRings(intro, m, m, palette)
                wide -> introRings(intro, m, t, palette)
                else -> introRings(intro, t, m, palette)
            }
        }
    }
}

/** 0'dan 1'e giden bir geçişin ortasında en parlak olan ışık. */
internal fun flash(progress: Float) = sin(progress * PI.toFloat())

/** Ekran açılırken ya da görünüm değişirken ışık bütün kenarlarda parlar, sonra yerine çekilir. */
private fun LightState.flare(shown: Float, burst: Float) =
    if (shown >= 1f && burst < 0.001f) this
    else copy(time = time + burst * 0.8f, mine = max(mine * shown, burst), theirs = max(theirs * shown, burst), voice = max(voice, burst))

/** Malzeme ya da tema değişince renkler birbirine akar. */
@Composable
private fun blended(color: Color) = animateColorAsState(color, tween(560), label = "malzeme")

private typealias Texture = DrawScope.(Color, Float) -> Unit

@Composable
fun rememberTexture(material: Material): Texture {
    val image = ImageBitmap.imageResource(material.texture)
    return remember(image) {
        val brush = ShaderBrush(ImageShader(image, TileMode.Repeated, TileMode.Repeated))
        val draw: Texture = { fleck, alpha -> drawRect(brush, alpha = alpha, colorFilter = ColorFilter.tint(fleck)) }
        draw
    }
}

private fun DrawScope.panel(path: Path, dp: Rect, color: Color, fleck: Color, texture: Texture, alpha: Float) {
    if (dp.height < 1f || dp.width < 1f || alpha <= 0f) return
    path.reset()
    path.smoothRect(Rect(dp.left * density, dp.top * density, dp.right * density, dp.bottom * density), Corners.Panel.toPx())
    clipPath(path) {
        drawRect(color, alpha = alpha)
        texture(fleck, 0.45f * alpha)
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
        var last = withInfiniteAnimationFrameNanos { it }
        var speed = 1f
        var quiet = 0f
        while (isActive && speed > 0.01f) {
            withInfiniteAnimationFrameNanos { now ->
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

private class LightPainter {
    private val colors = IntArray(5)
    private val smooth = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val mask = Paint().apply { blendMode = BlendMode.DST_IN }
    private val target = RectF()
    private var size = Size.Zero
    private var light: EdgeLight? = null
    private var frames = emptyList<Frame>()
    private var next = 0

    private class Frame(val glow: Bitmap, val dots: Bitmap)

    fun draw(scope: DrawScope, glow: List<State<Color>>, dark: Boolean, state: LightState) = with(scope) {
        if (this@LightPainter.size != size) build(size, this)
        val light = light ?: return@with
        for (i in colors.indices) colors[i] = glow[i].value.toArgb() and 0xFFFFFF
        light.render(state, colors, dark)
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
