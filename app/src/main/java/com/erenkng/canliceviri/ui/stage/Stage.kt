package com.erenkng.canliceviri.ui.stage

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateRect
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.erenkng.canliceviri.Conversation
import com.erenkng.canliceviri.Language
import com.erenkng.canliceviri.Mode
import com.erenkng.canliceviri.Side
import com.erenkng.canliceviri.ui.theme.Corners
import com.erenkng.canliceviri.ui.theme.SmoothCorners
import kotlin.math.roundToInt

/** Ekranın yapabildikleri; testte ve önizlemede boş bırakılabilir. */
class StageActions(
    val talk: (Side) -> Unit = {},
    val download: (Language) -> Unit = {},
    val pickLanguage: (Side) -> Unit = {},
    /** Çevir bölümünün kaynak (true) ya da hedef dili. */
    val pickWriteLanguage: (Boolean) -> Unit = {},
    val setMode: (Mode) -> Unit = {},
    val openSettings: () -> Unit = {},
    val openPhrases: () -> Unit = {},
    val speak: (String, Language) -> Unit = { _, _ -> },
    val copy: (String) -> Unit = {},
    val write: (String) -> Unit = {},
    val paste: () -> Unit = {},
    val swap: () -> Unit = {},
    val show: () -> Unit = {},
    /** Kopyalanan ya da okunan yazılı çeviriyi geçmişe ekler. */
    val keep: () -> Unit = {},
    val openAppSettings: () -> Unit = {},
    val dismissNotice: () -> Unit = {},
    val toggleCover: () -> Unit = {},
)

enum class CoverState { Unsupported, Available, Active }

/**
 * Tek ekran, üç kullanım. Modlar ayrı sayfa değildir: aynı iki panel yer değiştirir,
 * katlanır ekranda da aynı parçalar kıvrıma göre dizilir.
 */
@Composable
fun Stage(
    state: Conversation,
    level: () -> Float,
    actions: StageActions,
    insets: Insets,
    fold: Fold?,
    multiWindow: Boolean,
    rotateOther: Boolean,
    cover: CoverState,
    modifier: Modifier = Modifier,
) = BoxWithConstraints(modifier.fillMaxSize()) {
    val width = maxWidth.value
    val height = maxHeight.value
    val layout = stageLayout(width, height, fold, multiWindow)

    val opening = rememberOpening(layout)

    if (layout == StageLayout.Cover) {
        CoverScreen(state, Modifier.fillMaxSize(), opening)
        return@BoxWithConstraints
    }

    val transition = updateTransition(state.mode, label = "mod")
    @Composable
    fun rect(name: String, pick: (StageRects) -> Rect) = transition.animateRect(
        // Yalnız mod değişince kay; klavye ve ekran dönüşü zaten kendi hareketiyle gelir.
        transitionSpec = { if (initialState == targetState) snap() else spring(0.86f, 320f) },
        label = name,
    ) { mode -> pick(stageRects(layout, mode, width, height, insets, fold)) }

    val target = stageRects(layout, state.mode, width, height, insets, fold)
    val settledMine by rect("benim yarım") { it.mine }
    val settledTheirs by rect("karşı yarı") { it.theirs }
    val bar by rect("çubuk") { it.bar }
    val hinge = fold?.bounds?.center ?: Offset(width / 2, height / 2)
    val mine = { unfold(settledMine, hinge, layout, opening()) }
    val theirs = { unfold(settledTheirs, hinge, layout, opening()) }
    val turned = layout == StageLayout.Stacked && state.mode == Mode.Face && rotateOther
    val angle by animateFloatAsState(if (turned) 180f else 0f, spring(0.9f, 260f), label = "dönüş")
    val wide = layout == StageLayout.Wide

    Backdrop(mine, theirs, state.listening?.lightSide(state.mode), level, wide, Modifier.fillMaxSize(), opening)

    if (target.theirsVisible || transition.isRunning) {
        Panel(theirs, { settledTheirs }, Modifier.graphicsLayer { rotationZ = angle; alpha = opening() }) {
            Swap(state.mode) { mode ->
                when (mode) {
                    Mode.Face -> FacePanel(Side.Theirs, state, level, actions)
                    Mode.Listen -> ListenSource(state, level, actions)
                    Mode.Write -> WriteResult(state, actions)
                }
            }
        }
    }
    Panel(mine, { settledMine }, Modifier.graphicsLayer { alpha = opening() }) {
        Swap(state.mode) { mode ->
            when (mode) {
                Mode.Face -> FacePanel(Side.Mine, state, level, actions, both = layout == StageLayout.Compact)
                Mode.Listen -> ListenPanel(state, level, actions, talk = !target.theirsVisible)
                Mode.Write -> WritePanel(state, level, actions, compact = layout == StageLayout.Compact)
            }
        }
    }
    if (target.barVisible) {
        Box(Modifier.place { bar }.graphicsLayer { alpha = opening(); translationY = (1f - opening()) * 24.dp.toPx() }) { ModeBar(state.mode, actions, cover) }
    }
    val noticeAt = if (target.barVisible) bar else Rect(target.mine.left, insets.top + GAP, target.mine.right, insets.top + GAP + BAR_HEIGHT)
    NoticeBar(state.notice, actions, Modifier.place { noticeAt })
}

/**
 * Telefon katlanınca ya da açılınca 0'dan 1'e giden geçiş. Pencere değişince uygulama yeniden başlamadığı
 * için aynı konuşma, yeni ekranda kıvrımdan açılarak devam eder.
 */
@Composable
private fun rememberOpening(layout: StageLayout): () -> Float {
    val seen = remember { arrayOfNulls<StageLayout>(1) }
    val progress = remember(layout) {
        val changed = seen[0] != null
        seen[0] = layout
        Animatable(if (changed) 0f else 1f)
    }
    LaunchedEffect(progress) { progress.animateTo(1f, tween(620, easing = FastOutSlowInEasing)) }
    return { progress.value }
}

/** Panel, kıvrıma bakan kenarı yerinde kalarak dışa doğru açılır. */
private fun unfold(rect: Rect, hinge: Offset, layout: StageLayout, progress: Float): Rect {
    if (progress >= 1f || rect.isEmpty) return rect
    val from = when (layout) {
        StageLayout.Wide -> Rect(lerp(hinge.x, rect.left, 0.42f), lerp(hinge.y, rect.top, 0.9f), lerp(hinge.x, rect.right, 0.42f), lerp(hinge.y, rect.bottom, 0.9f))
        else -> Rect(lerp(hinge.x, rect.left, 0.9f), lerp(hinge.y, rect.top, 0.42f), lerp(hinge.x, rect.right, 0.9f), lerp(hinge.y, rect.bottom, 0.42f))
    }
    return lerp(from, rect, progress)
}

/** Dinle modunda konuşan karşı taraftır ama ışık, çevirinin okunduğu yerin tabanında yanar. */
private fun Side.lightSide(mode: Mode) = if (mode == Mode.Listen) Side.Mine else this

@Composable
private fun Swap(mode: Mode, content: @Composable (Mode) -> Unit) = AnimatedContent(
    mode,
    Modifier.fillMaxSize(),
    transitionSpec = { fadeIn(tween(220, 120)) togetherWith fadeOut(tween(110)) },
    label = "içerik",
) { content(it) }

@Composable
private fun Panel(rect: () -> Rect, settled: () -> Rect, modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    Box(Modifier.place(settled).squeezeInto(rect, settled).then(modifier).clip(SmoothCorners(Corners.Panel))) { content() }

/**
 * Açılırken içeriği yeniden dizmek yazıyı dar sütunda böler. Bunun yerine bitmiş sayfa,
 * kıvrımdan dönen bir kitap yaprağı gibi daralıp genişler.
 */
private fun Modifier.squeezeInto(rect: () -> Rect, settled: () -> Rect) = graphicsLayer {
    val now = rect()
    val end = settled()
    if (now == end || end.width < 1f || end.height < 1f) return@graphicsLayer
    transformOrigin = TransformOrigin(0f, 0f)
    scaleX = now.width / end.width
    scaleY = now.height / end.height
    translationX = (now.left - end.left) * density
    translationY = (now.top - end.top) * density
}

/** Parçayı dp cinsinden verilen yere, tam o boyutta koyar. */
private fun Modifier.place(rect: () -> Rect) = layout { measurable, constraints ->
    val r = rect()
    val w = (r.width * density).roundToInt().coerceAtLeast(0)
    val h = (r.height * density).roundToInt().coerceAtLeast(0)
    val placeable = measurable.measure(Constraints.fixed(w, h))
    layout(constraints.maxWidth, constraints.maxHeight) {
        placeable.place((r.left * density).roundToInt(), (r.top * density).roundToInt())
    }
}
