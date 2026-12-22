package com.erenkng.canliceviri.ui.stage

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.erenkng.canliceviri.Conversation
import com.erenkng.canliceviri.Language
import com.erenkng.canliceviri.Notice
import com.erenkng.canliceviri.R
import com.erenkng.canliceviri.Side
import com.erenkng.canliceviri.ui.Glyph
import com.erenkng.canliceviri.ui.Pressable
import com.erenkng.canliceviri.ui.QuietButton
import com.erenkng.canliceviri.ui.VoiceBars
import com.erenkng.canliceviri.ui.theme.Corners
import com.erenkng.canliceviri.ui.theme.LocalPalette
import com.erenkng.canliceviri.ui.theme.SmoothCorners
import com.erenkng.canliceviri.ui.theme.Type

/** Kelimeleri bölmeden sığdığı en büyük puntoyla yazar; en küçüğü de sığmazsa kaydırılır. */
@Composable
private fun BigText(text: String, language: Language, modifier: Modifier = Modifier) = BoxWithConstraints(modifier) {
    val style = Type.Title.copy(color = LocalPalette.current.ink, lineHeight = 1.14.em, localeList = LocaleList(language.tag))
    val size = fittingSize(text, style, 64 downTo 20 step 2) ?: 18
    BasicText(
        text, Modifier.verticalScroll(rememberScrollState()).semantics { liveRegion = LiveRegionMode.Polite },
        style = style.copy(fontSize = size.sp),
    )
}

/** Yazının, kelimeleri bölünmeden sığdığı ilk punto; hiçbiriyle sığmıyorsa null. */
@Composable
internal fun BoxWithConstraintsScope.fittingSize(text: String, style: TextStyle, sizes: IntProgression): Int? {
    val measurer = rememberTextMeasurer()
    // Compose'un kendi sığdırması yer yalnız boyca açılınca büyümüyor, klavye kapanınca yazı küçük kalıyordu.
    return remember(measurer, text, style, constraints) {
        sizes.firstOrNull {
            val laid = measurer.measure(text, style.copy(fontSize = it.sp), constraints = Constraints(maxWidth = constraints.maxWidth))
            laid.size.height <= constraints.maxHeight && laid.multiParagraph.minIntrinsicWidth <= constraints.maxWidth
        }
    }
}

/** Katlanır telefonun arka kapağı: karşındaki, çeviriyi buradan okur. Konuşma düğmeleri içeridedir. */
@Composable
fun CoverScreen(state: Conversation, modifier: Modifier = Modifier, opening: () -> Float = { 1f }, intro: Intro = Intro.Done) = Box(modifier) {
    Backdrop({ Rect.Zero }, { Rect.Zero }, state.listening?.let { Side.Mine }, { 0f }, wide = false, Modifier.fillMaxSize(), { flash(opening()) }, intro)
    val live = state.reply ?: state.live?.textFor(Side.Theirs).orEmpty()
    val text = live.ifEmpty { state.turns.lastOrNull()?.textFor(Side.Theirs).orEmpty() }
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer {
                val t = opening() * intro.content
                alpha = t
                scaleX = 0.92f + 0.08f * t
                scaleY = scaleX
            }
            .windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp),
    ) {
        if (text.isEmpty()) BigText(stringResource(R.string.cover_empty), Language.Turkish, Modifier.fillMaxSize())
        else BigText(text, if (state.reply.isNullOrEmpty()) state.theirs else state.mine, Modifier.fillMaxSize())
    }
}

/** Yazılanı bütün ekranda karşıdakine gösterir. */
@Composable
fun ShowScreen(
    text: String, language: Language, onSpeak: () -> Unit, onClose: () -> Unit, notice: Notice? = null, actions: StageActions = StageActions(),
) = BigScreen(onClose, notice, actions, { BigText(text, language, it) }) {
    QuietButton(R.drawable.ic_speak, stringResource(R.string.speak), onSpeak, Modifier.weight(1f), color = LocalPalette.current.panel)
}

/** İşaret edene konuşarak cevap: söylediğin, sen konuşurken büyük yazıya dönüşür. */
@Composable
fun ReplyScreen(
    text: String, language: Language, listening: Boolean, level: () -> Float, onTalk: () -> Unit, onClose: () -> Unit,
    notice: Notice? = null, actions: StageActions = StageActions(),
) = BigScreen(
    onClose, notice, actions,
    text = {
        if (text.isEmpty()) Text(stringResource(R.string.sign_reply_hint), it, LocalPalette.current.muted, style = Type.Title)
        else BigText(text, language, it)
    },
    speaking = listening, level,
) {
    val p = LocalPalette.current
    val label = stringResource(if (listening) R.string.stop_listening else R.string.sign_reply_talk)
    Pressable(onTalk, p.action, SmoothCorners(Corners.InPanel), Modifier.weight(1.6f).height(60.dp).semantics { contentDescription = label }) {
        Glyph(if (listening) R.drawable.ic_stop else R.drawable.ic_mic, null, p.onAction)
        if (listening) VoiceBars(level, p.onAction, Modifier.padding(start = 14.dp).width(96.dp).height(30.dp))
    }
}

/** Karşıdakinin okuyacağı büyük yazı. Kapat ve çevir düğmelerinin yanına ekranın kendi düğmesi gelir. */
@Composable
private fun BigScreen(
    onClose: () -> Unit, notice: Notice?, actions: StageActions, text: @Composable (Modifier) -> Unit,
    speaking: Boolean = false, level: () -> Float = { 0f }, button: @Composable RowScope.() -> Unit,
) = Box(Modifier.fillMaxSize()) {
    var turned by rememberSaveable { mutableStateOf(false) }
    val angle by animateFloatAsState(if (turned) 180f else 0f, spring(0.85f, 260f), label = "dönüş")
    val p = LocalPalette.current
    Backdrop({ Rect.Zero }, { Rect.Zero }, Side.Mine.takeIf { speaking }, level, wide = false, Modifier.fillMaxSize())
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(20.dp),
        Arrangement.spacedBy(20.dp),
    ) {
        text(Modifier.weight(1f).fillMaxWidth().graphicsLayer { rotationZ = angle })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuietButton(R.drawable.ic_close, stringResource(R.string.close), onClose, Modifier.width(72.dp), color = p.panel)
            QuietButton(R.drawable.ic_rotate, stringResource(R.string.rotate), { turned = !turned }, Modifier.weight(1f), color = p.panel)
            button()
        }
    }
    // "Ses yok" gibi uyarılar bu ekranın altında kalmasın.
    NoticeBar(
        notice, actions,
        Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(start = 20.dp, end = 20.dp, bottom = 100.dp).fillMaxWidth().height(BAR_HEIGHT.dp),
    )
}
