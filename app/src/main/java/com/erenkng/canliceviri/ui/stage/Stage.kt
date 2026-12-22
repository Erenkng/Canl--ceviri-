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
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.erenkng.canliceviri.Conversation
import com.erenkng.canliceviri.Language
import com.erenkng.canliceviri.Mode
import com.erenkng.canliceviri.Side
import com.erenkng.canliceviri.ui.sign.CameraPanel
import com.erenkng.canliceviri.ui.sign.CaptionPanel
import com.erenkng.canliceviri.ui.sign.HandLight
import com.erenkng.canliceviri.ui.sign.Sight
import com.erenkng.canliceviri.ui.sign.SignStage
import com.erenkng.canliceviri.ui.sign.SignState
import com.erenkng.canliceviri.ui.theme.Corners
import com.erenkng.canliceviri.ui.theme.SmoothCorners
import kotlin.math.max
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
    val speedUpSpeech: (Language) -> Unit = {},
    val toggleCover: () -> Unit = {},
)

enum class CoverState { Unsupported, Available, Active }

/**
 * Tek ekran, dört kullanım. İlk üçü ayrı sayfa değildir: aynı iki panel yer değiştirir, katlanır ekranda da
 * aynı parçalar kıvrıma göre dizilir. İşaret bölümünde karşındakinin yerinde kamera durur.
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
    intro: Intro = Intro.Done,
    reveal: () -> Float = { 1f },
    sign: SignStage = SignStage(),
) {
    val signing = state.mode == Mode.Sign
    // İşaret bölümü ayrı bir ekrandır: paneller oraya kayarak değil, hazır gelir. Geçişi [Iris] gösterir.
    key(signing) {
        Halves(
            state.mode, insets, fold, multiWindow,
            speaking = if (signing) Side.Theirs.takeIf { sign.state.sight == Sight.Signing } else state.listening?.lightSide(state.mode),
            voice = if (signing) sign.motion else level,
            modifier, intro, reveal, burst = rememberSpark(sign.state),
            camera = { if (signing) sign.camera?.invoke() },
            hands = sign.light,
            cover = { opening -> CoverScreen(state, Modifier.fillMaxSize(), opening, intro) },
            bar = { ModeBar(state.mode, actions, cover) },
            notice = { NoticeBar(state.notice, actions, it) },
            theirs = { layout ->
                Swap(state.mode) { mode ->
                    when (mode) {
                        Mode.Face -> Turned(rotateOther && layout == StageLayout.Stacked) { FacePanel(Side.Theirs, state, level, actions) }
                        // Telefonda dinlerken tek panel kalır; kapanan panele yeni bir şey yazma.
                        Mode.Listen -> if (layout != StageLayout.Stacked) ListenSource(state, level, actions)
                        Mode.Write -> WriteResult(state, actions)
                        Mode.Sign -> CameraPanel(sign, small = layout == StageLayout.Compact)
                    }
                }
            },
        ) { layout, alone ->
            Swap(state.mode) { mode ->
                when (mode) {
                    Mode.Face -> FacePanel(Side.Mine, state, level, actions, both = layout == StageLayout.Compact)
                    Mode.Listen -> ListenPanel(state, level, actions, talk = alone)
                    Mode.Write -> WritePanel(state, level, actions, compact = layout == StageLayout.Compact)
                    Mode.Sign -> CaptionPanel(sign, small = layout == StageLayout.Compact)
                }
            }
        }
    }
}

/** Bir işaret okununca ya da öğrenilince ışık bütün kenarlarda bir an çakar, telefon hafifçe tıklar. */
@Composable
private fun rememberSpark(sign: SignState): () -> Float {
    val spark = remember { Animatable(0f) }
    val haptics = LocalHapticFeedback.current
    val read = sign.words.size + (sign.lesson?.samples?.size ?: 0)
    val seen = remember { intArrayOf(read) }
    LaunchedEffect(read) {
        val more = read > seen[0]
        seen[0] = read
        if (!more) return@LaunchedEffect
        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
        spark.animateTo(0.5f, tween(110))
        spark.animateTo(0f, tween(640))
    }
    return { spark.value }
}

/**
 * Ekranın iskeleti: zemin, kenar ışığı, iki panel ve aralarındaki çubuk. Uygulama da ilk açılıştaki
 * tanıtım da bunun içini doldurur; biri bitince öbürü, paneller kıpırdamadan başlar.
 *
 * @param reveal panellerin içindekilerin görünürlüğü; zemin ve ışık bundan etkilenmez
 * @param burst ışığın bütün kenarlardaki parlaması, 0 ile 1 arası
 * @param camera karşındakinin panelini kaplayan görüntü; kenar ışığı onun da üstüne düşer
 * @param hands görüntüdeki ellerin üstüne düşen ışık
 * @param mine ikinci değer, tek panel göründüğünü söyler
 */
@Composable
internal fun Halves(
    mode: Mode,
    insets: Insets,
    fold: Fold?,
    multiWindow: Boolean,
    speaking: Side?,
    voice: () -> Float,
    modifier: Modifier,
    intro: Intro,
    reveal: () -> Float,
    burst: () -> Float = { 0f },
    camera: @Composable () -> Unit = {},
    hands: HandLight? = null,
    cover: @Composable (opening: () -> Float) -> Unit,
    bar: @Composable () -> Unit,
    notice: @Composable (Modifier) -> Unit,
    theirs: @Composable (StageLayout) -> Unit,
    mine: @Composable (StageLayout, Boolean) -> Unit,
) = BoxWithConstraints(modifier.fillMaxSize()) {
    val width = maxWidth.value
    val height = maxHeight.value
    val screen = Size(width, height)
    val layout = stageLayout(width, height, fold, multiWindow)
    val opening = rememberOpening(layout)
    val shown = { opening() * intro.content * reveal() }

    if (layout == StageLayout.Cover) {
        cover(opening)
        return@BoxWithConstraints
    }

    val transition = updateTransition(mode, label = "mod")
    @Composable
    fun rect(name: String, pick: (StageRects) -> Rect) = transition.animateRect(
        // Yalnız mod değişince kay; klavye ve ekran dönüşü zaten kendi hareketiyle gelir.
        transitionSpec = { if (initialState == targetState) snap() else spring(0.86f, 320f) },
        label = name,
    ) { pick(stageRects(layout, it, width, height, insets, fold)) }

    val target = stageRects(layout, mode, width, height, insets, fold)
    val settledMine by rect("benim yarım") { it.mine }
    val settledTheirs by rect("karşı yarı") { it.theirs }
    val barAt by rect("çubuk") { it.bar }
    val hinge = fold?.bounds?.center ?: Offset(width / 2, height / 2)
    val wide = layout == StageLayout.Wide
    val alone = !target.theirsVisible
    val mineAt = { intro.grow(unfold(settledMine, hinge, layout, opening()), wide || alone, !wide || alone, screen) }
    val theirsAt = { intro.grow(unfold(settledTheirs, hinge, layout, opening()), !wide, wide, screen) }

    Backdrop(
        mineAt, theirsAt, speaking, voice, wide, Modifier.fillMaxSize(), { max(flash(opening()), burst()) }, intro,
        camera = { Panel(theirsAt, { settledTheirs }, Modifier.graphicsLayer { alpha = shown() }, camera) }, hands,
    )

    if (layout != StageLayout.Compact || mode == Mode.Sign) {
        Panel(theirsAt, { settledTheirs }, Modifier.graphicsLayer { alpha = shown() }) { theirs(layout) }
    }
    Panel(mineAt, { settledMine }, Modifier.graphicsLayer { alpha = shown() }) { mine(layout, alone) }
    if (target.barVisible) {
        Box(Modifier.place { barAt }.graphicsLayer { alpha = shown(); translationY = (1f - opening()) * 24.dp.toPx() }) { bar() }
    }
    val noticeAt = if (target.barVisible) barAt else Rect(target.mine.left, insets.top + GAP, target.mine.right, insets.top + GAP + BAR_HEIGHT)
    notice(Modifier.place { noticeAt })

    // Simgeye çift dokunan, daha görünmeyen bir düğmeye basmış olmasın.
    val visible by rememberUpdatedState(shown)
    val hidden by remember { derivedStateOf { visible() < 0.5f } }
    if (hidden) Box(Modifier.fillMaxSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } })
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
    transitionSpec = {
        val swap = (fadeIn(tween(240, 90)) + scaleIn(tween(360, 90, FastOutSlowInEasing), 0.95f)) togetherWith fadeOut(tween(90))
        swap using null // boyu panel canlandırıyor
    },
    label = "içerik",
) { content(it) }

/** Üst yarı masada karşıdakine dönük durur. Bölüm değişince dönmüş gelir, yalnız ayarı değişince döner. */
@Composable
private fun Turned(on: Boolean, content: @Composable () -> Unit) {
    val angle by animateFloatAsState(if (on) 180f else 0f, spring(0.9f, 260f), label = "dönüş")
    Box(Modifier.graphicsLayer { rotationZ = angle }) { content() }
}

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
