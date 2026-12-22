package com.erenkng.canliceviri.ui.sign

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.erenkng.canliceviri.R
import com.erenkng.canliceviri.engine.sign.SignWord
import com.erenkng.canliceviri.ui.ButtonText
import com.erenkng.canliceviri.ui.Glyph
import com.erenkng.canliceviri.ui.Pressable
import com.erenkng.canliceviri.ui.QuietButton
import com.erenkng.canliceviri.ui.stage.Hint
import com.erenkng.canliceviri.ui.stage.PanelColumn
import com.erenkng.canliceviri.ui.theme.Corners
import com.erenkng.canliceviri.ui.theme.LocalPalette
import com.erenkng.canliceviri.ui.theme.SmoothCorners
import com.erenkng.canliceviri.ui.theme.Type

/** İşaret bölümünde yapılabilenler; testte ve önizlemede boş bırakılabilir. */
class SignActions(
    val close: () -> Unit = {},
    val flip: () -> Unit = {},
    val openSigns: () -> Unit = {},
    val allowCamera: () -> Unit = {},
    val choose: (SignWord) -> Unit = {},
    val erase: () -> Unit = {},
    val speak: (String) -> Unit = {},
    val reply: () -> Unit = {},
    val endLesson: () -> Unit = {},
)

/**
 * İşaret bölümünün ekrana verdikleri.
 *
 * @param motion ellerin hareketi, 0 ile 1 arası
 * @param camera kameranın görüntüsü; izin yoksa null
 */
class SignStage(
    val state: SignState = SignState(),
    val actions: SignActions = SignActions(),
    val light: HandLight = HandLight(),
    val motion: () -> Float = { 0f },
    val camera: (@Composable () -> Unit)? = null,
)

// Kamera

/**
 * Kameranın üstündekiler: çıkış, tanınan işaretler, kamera değiştirme ve o anki durum.
 *
 * @param small bölünmüş ekranda görüntü zaten küçük, üstünü yalnız gerekenler kaplar
 */
@Composable
fun CameraPanel(sign: SignStage, small: Boolean = false) = Column(Modifier.fillMaxSize().padding(Corners.PanelInset)) {
    val p = LocalPalette.current
    val state = sign.state
    // Orta boş kalır: orada işaret eden kişinin yüzü var.
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        Floating(R.drawable.ic_close, stringResource(R.string.sign_close), sign.actions.close)
        Spacer(Modifier.weight(1f))
        Floating(R.drawable.ic_book, stringResource(R.string.signs), sign.actions.openSigns)
        if (sign.camera != null) Floating(R.drawable.ic_flip, stringResource(R.string.sign_flip), sign.actions.flip)
    }
    val density = LocalDensity.current.density
    Spacer(
        Modifier.weight(1f).fillMaxWidth().onPlaced { sign.light.room = it.boundsInRoot().run { Rect(left / density, top / density, right / density, bottom / density) } },
    )
    if (sign.camera == null) {
        Text(stringResource(R.string.sign_camera), Modifier.padding(horizontal = 8.dp), p.ink, style = Type.Title)
        if (!small) Text(stringResource(R.string.sign_camera_info), Modifier.padding(horizontal = 8.dp, vertical = 6.dp), p.muted, style = Type.Body)
        Spacer(Modifier.height(10.dp))
        Pressable(sign.actions.allowCamera, p.action, SmoothCorners(Corners.InPanel), Modifier.fillMaxWidth().heightIn(min = 60.dp)) {
            Glyph(R.drawable.ic_camera, null, p.onAction)
            Spacer(Modifier.width(10.dp))
            ButtonText(stringResource(R.string.sign_camera_allow), p.onAction)
        }
    } else if (!small || state.sight == Sight.Broken) AnimatedContent(sightText(state), Modifier.align(Alignment.CenterHorizontally), { fadeIn(tween(220, 90)) togetherWith fadeOut(tween(90)) }, label = "durum") { text ->
        if (text != null) Text(
            stringResource(text),
            Modifier.clip(SmoothCorners(Corners.InPanel)).background(p.veil).semantics { liveRegion = LiveRegionMode.Polite }
                .padding(horizontal = 18.dp, vertical = 13.dp),
            p.ink, style = Type.Label,
        )
    }
}

/** Görüntünün üstünde duran düğmelerin, altını hafifçe gösteren rengi. */
private val com.erenkng.canliceviri.ui.theme.Palette.veil get() = ground.copy(alpha = 0.78f)

@Composable
private fun Floating(icon: Int, label: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Pressable(onClick, p.veil, SmoothCorners(Corners.InPanel), Modifier.size(48.dp).semantics { contentDescription = label }) { Glyph(icon, null, p.ink) }
}

@Composable
private fun knownText(state: SignState): String {
    val mine = state.taught.size
    return when {
        state.known > 0 && mine > 0 -> stringResource(R.string.sign_known_both, mine)
        state.known > 0 -> stringResource(R.string.sign_known_asl, state.known)
        mine > 0 -> stringResource(R.string.sign_known_mine, mine)
        else -> stringResource(R.string.signs_teach_first)
    }
}

/** Her şey yolundayken durum yazısı görüntünün önünden çekilir. */
private fun sightText(state: SignState): Int? = when (state.sight) {
    Sight.Opening -> R.string.sign_opening
    Sight.Nobody -> R.string.sign_nobody
    Sight.Far -> R.string.sign_far
    Sight.Broken -> R.string.sign_broken
    Sight.Ready -> R.string.sign_ready.takeIf { state.words.isEmpty() && state.past.isEmpty() && state.options.isEmpty() && state.lesson == null }
    Sight.Signing -> null
}

// Yazı

/** İşaretlerin yazıya döküldüğü yarı. */
@Composable
fun CaptionPanel(sign: SignStage, small: Boolean = false) = PanelColumn(listOnTop = true) {
    val lesson = sign.state.lesson
    if (lesson != null) LessonPanel(lesson, sign.actions, small) else Captions(sign, small)
}

@Composable
private fun ColumnScope.Captions(sign: SignStage, small: Boolean) {
    val p = LocalPalette.current
    val state = sign.state
    val actions = sign.actions
    val list = rememberLazyListState()
    val past = state.past.asReversed()
    val said = state.sentence.ifEmpty { state.past.lastOrNull().orEmpty() }
    LaunchedEffect(past.size, state.words.size) { list.animateScrollToItem(0) }

    if (said.isEmpty()) {
        Hint(stringResource(if (state.known == 0 && state.taught.isEmpty()) R.string.sign_hint_empty else R.string.sign_hint), Modifier.weight(1f))
        // İlk kelime gelene kadar neleri tanıdığı burada yazar; sonra köşedeki sözlük düğmesi yeter.
        if (!small && state.options.isEmpty()) Pressable(actions.openSigns, p.ground, SmoothCorners(Corners.InPanel), Modifier.heightIn(min = 48.dp)) {
            Text(knownText(state), Modifier.weight(1f, fill = false).padding(start = 18.dp), p.ink, style = Type.Label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Glyph(R.drawable.ic_chevron, null, p.ink, Modifier.padding(start = 2.dp, end = 12.dp), 20.dp)
        }
    } else BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        // Açık katlanır ekranda yer bol: cümle büyür, uzaktan da okunur. En uzun kelime yine bir satıra sığmalı.
        val widest = with(LocalDensity.current) { Type.Caption.fontSize.toDp() } * 7
        val big = minOf(maxHeight / 320.dp, maxWidth / widest).coerceIn(1f, 1.7f)
        LazyColumn(
            Modifier.fillMaxSize(),
            list,
            contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 20.dp),
            reverseLayout = true,
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.Bottom),
        ) {
            if (state.words.isNotEmpty()) item("cümle") {
                Sentence(state, big, Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.speak)) { actions.speak(state.sentence) })
            }
            itemsIndexed(past, key = { i, _ -> past.size - i }) { i, sentence ->
                Text(
                    sentence, Modifier.animateItem().fillMaxWidth().clickable(onClickLabel = stringResource(R.string.speak)) { actions.speak(sentence) },
                    if (i == 0 && state.words.isEmpty()) p.ink else p.muted, style = Type.BubbleLatest,
                )
            }
        }
    }

    AnimatedVisibility(state.options.isNotEmpty(), enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        val shown = remember { arrayOf(state.options to state.unsure) }
        if (state.options.isNotEmpty()) shown[0] = state.options to state.unsure
        val (options, unsure) = shown[0]
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Text(stringResource(if (unsure) R.string.sign_which else R.string.sign_or), Modifier.padding(start = 8.dp, end = 4.dp), p.muted, style = Type.Label)
            options.forEach { word ->
                Pressable({ actions.choose(word) }, if (unsure) p.action else p.ground, SmoothCorners(Corners.InPanel), Modifier.height(48.dp)) {
                    Text(word.title(state.language), Modifier.padding(horizontal = 18.dp), if (unsure) p.onAction else p.ink, style = Type.Button, maxLines = 1)
                }
            }
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val label = stringResource(R.string.sign_reply_label)
        Pressable(actions.reply, p.action, SmoothCorners(Corners.InPanel), Modifier.weight(1f).height(60.dp).semantics { contentDescription = label }) {
            Glyph(R.drawable.ic_mic, null, p.onAction)
            ButtonText(stringResource(R.string.sign_reply), p.onAction, Modifier.padding(start = 10.dp, end = 4.dp))
        }
        QuietButton(R.drawable.ic_speak, stringResource(R.string.speak), { actions.speak(said) }, Modifier.width(60.dp), said.isNotEmpty())
        QuietButton(R.drawable.ic_erase, stringResource(R.string.sign_erase), actions.erase, Modifier.width(60.dp), state.words.isNotEmpty() || state.unsure)
    }
}

/** Yeni kelime ışığın renginde gelir, sonra yazının rengine oturur. */
@Composable
private fun Sentence(state: SignState, big: Float, modifier: Modifier) {
    val p = LocalPalette.current
    val fresh = remember(state.words.size) { Animatable(1f) }
    LaunchedEffect(state.words.size) { fresh.animateTo(0f, tween(900, 250)) }
    val text = state.sentence
    val last = state.words.last().text
    val from = (text.trimEnd('?').length - last.length).coerceAtLeast(0)
    Text(
        buildAnnotatedString {
            append(text.take(from))
            withStyle(SpanStyle(lerp(p.ink, p.action, fresh.value))) { append(text.drop(from)) }
        },
        modifier.semantics { liveRegion = LiveRegionMode.Polite }, p.ink,
        style = Type.Caption.copy(fontSize = Type.Caption.fontSize * big, lineHeight = Type.Caption.lineHeight * big),
    )
}

// Öğretme

@Composable
private fun ColumnScope.LessonPanel(lesson: Lesson, actions: SignActions, small: Boolean) {
    val p = LocalPalette.current
    Column(Modifier.weight(1f).fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 20.dp), Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(if (lesson.finished) R.string.lesson_done else R.string.lesson_title, lesson.meaning),
            Modifier.semantics { liveRegion = LiveRegionMode.Polite }, p.ink, style = Type.Title,
        )
        val info = when {
            lesson.finished -> R.string.lesson_done_info
            lesson.unlike -> R.string.lesson_unlike
            else -> R.string.lesson_info
        }
        if (!small || lesson.unlike) Text(stringResource(info), color = if (lesson.unlike) p.ink else p.muted, style = Type.Body)
        Spacer(Modifier.weight(1f))
        Row(
            Modifier.padding(bottom = 8.dp).semantics(mergeDescendants = true) { contentDescription = "${lesson.samples.size} / $LESSON_SAMPLES" },
            Arrangement.spacedBy(10.dp),
        ) {
            repeat(LESSON_SAMPLES) { i ->
                val color by animateColorAsState(if (i < lesson.samples.size) p.action else p.ground, tween(360), label = "örnek")
                Box(Modifier.size(28.dp).clip(SmoothCorners(14.dp)).background(color), Alignment.Center) {
                    if (i < lesson.samples.size) Glyph(R.drawable.ic_check, null, p.onAction, size = 18.dp)
                }
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (lesson.finished) {
            LessonButton(R.string.lesson_more, p.ground, p.ink, Modifier.weight(1f), actions.openSigns)
            LessonButton(R.string.lesson_try, p.action, p.onAction, Modifier.weight(1f), actions.endLesson)
        } else LessonButton(R.string.cancel, p.ground, p.ink, Modifier.weight(1f), actions.endLesson)
    }
}

@Composable
private fun LessonButton(label: Int, color: Color, ink: Color, modifier: Modifier, onClick: () -> Unit) =
    Pressable(onClick, color, SmoothCorners(Corners.InPanel), modifier.heightIn(min = 60.dp)) { ButtonText(stringResource(label), ink, Modifier.padding(horizontal = 10.dp)) }
