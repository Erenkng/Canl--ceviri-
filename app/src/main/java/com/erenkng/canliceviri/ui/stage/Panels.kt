package com.erenkng.canliceviri.ui.stage

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.erenkng.canliceviri.Conversation
import com.erenkng.canliceviri.Language
import com.erenkng.canliceviri.Mode
import com.erenkng.canliceviri.Notice
import com.erenkng.canliceviri.R
import com.erenkng.canliceviri.Side
import com.erenkng.canliceviri.Turn
import com.erenkng.canliceviri.ui.Glyph
import com.erenkng.canliceviri.ui.Pressable
import com.erenkng.canliceviri.ui.QuietButton
import com.erenkng.canliceviri.ui.TalkButton
import com.erenkng.canliceviri.ui.ButtonText
import com.erenkng.canliceviri.ui.theme.Corners
import com.erenkng.canliceviri.ui.theme.LocalPalette
import com.erenkng.canliceviri.ui.theme.SmoothCorners
import com.erenkng.canliceviri.ui.theme.Type
import kotlinx.coroutines.delay

/** Çince ile Japonca aynı karakterleri farklı çizer; doğru biçim için dili yazıya ekle. */
private fun TextStyle.inLanguage(language: Language) = copy(localeList = LocaleList(language.tag))

@Composable
internal fun PanelColumn(listOnTop: Boolean = false, content: @Composable ColumnScope.() -> Unit) = Column(
    // Liste panelin üst kenarına kadar uzanır; balonlar yuvarlak köşenin altından kayar.
    Modifier.fillMaxSize().padding(horizontal = Corners.PanelInset)
        .padding(top = if (listOnTop) 0.dp else Corners.PanelInset, bottom = Corners.PanelInset),
    Arrangement.spacedBy(Corners.PanelInset),
    content = content,
)

// Karşılıklı

/** Ekranın bir yarısı. Her şey bu yarıdaki kişinin dilinde: kendi sözü sağda, ötekinin çevirisi solda. */
@Composable
fun FacePanel(side: Side, state: Conversation, level: () -> Float, actions: StageActions, both: Boolean = false) = PanelColumn(listOnTop = true) {
    val list = rememberLazyListState()
    val live = state.live?.takeIf { it.textFor(side).isNotBlank() }
    val turns = state.turns.asReversed()
    LaunchedEffect(turns.size, live != null) { list.animateScrollToItem(0) }

    LazyColumn(
        Modifier.weight(1f).fillMaxWidth(),
        list,
        contentPadding = PaddingValues(top = Corners.PanelInset),
        reverseLayout = true,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom),
    ) {
        if (live != null) item("live") {
            Bubble(live.textFor(side), state.language(side), own = live.speaker == side, latest = true, onClick = null)
        }
        itemsIndexed(turns, key = { _, t -> t.id }) { i, turn ->
            TurnBubble(turn, side, latest = i == 0 && live == null, actions, Modifier.animateItem())
        }
    }
    if (both) Talk(side.other, state, level, actions)
    Talk(side, state, level, actions)
}

@Composable
private fun Talk(
    side: Side, state: Conversation, level: () -> Float, actions: StageActions, label: String? = null,
    language: Language = state.language(side), onPickLanguage: () -> Unit = { actions.pickLanguage(side) },
) {
    TalkButton(
        language = language,
        label = label ?: language.talk,
        pack = state.pack(language),
        listening = state.listening == side,
        level = level,
        onTalk = { actions.talk(side) },
        onDownload = { actions.download(language) },
        onPickLanguage = onPickLanguage,
    )
}

@Composable
private fun TurnBubble(turn: Turn, side: Side, latest: Boolean, actions: StageActions, modifier: Modifier) {
    val text = turn.textFor(side)
    val language = turn.languageFor(side)
    Bubble(text, language, turn.speaker == side, latest, { actions.speak(text, language) }, modifier)
}

@Composable
private fun Bubble(
    text: String, language: Language, own: Boolean, latest: Boolean, onClick: (() -> Unit)?, modifier: Modifier = Modifier,
) {
    val p = LocalPalette.current
    val speak = stringResource(R.string.speak)
    Box(modifier.fillMaxWidth().padding(start = if (own) 36.dp else 0.dp, end = if (own) 0.dp else 36.dp)) {
        Text(
            text,
            Modifier.align(if (own) Alignment.CenterEnd else Alignment.CenterStart)
                .clip(SmoothCorners(Corners.InPanel))
                .background(if (own) p.action else p.ground)
                .then(if (onClick != null) Modifier.clickable(onClickLabel = speak, onClick = onClick) else Modifier)
                .then(if (latest && !own) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier)
                .padding(horizontal = 16.dp, vertical = 11.dp),
            color = if (own) p.onAction else p.ink,
            style = (if (latest) Type.BubbleLatest else Type.Bubble).inLanguage(language),
        )
    }
}

// Dinle

/** Karşıdaki konuşurken akan çeviri. */
@Composable
fun ListenPanel(state: Conversation, level: () -> Float, actions: StageActions, talk: Boolean) = PanelColumn(listOnTop = true) {
    val p = LocalPalette.current
    val list = rememberLazyListState()
    val turns = state.turns.filter { it.speaker == Side.Theirs }.asReversed()
    val live = state.live?.translated.orEmpty()
    LaunchedEffect(turns.size, live.isNotEmpty()) { list.animateScrollToItem(0) }

    if (turns.isEmpty() && live.isEmpty()) {
        Hint(stringResource(R.string.listen_hint), Modifier.weight(1f))
    } else LazyColumn(
        Modifier.weight(1f).fillMaxWidth(),
        list,
        contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 20.dp),
        reverseLayout = true,
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.Bottom),
    ) {
        if (live.isNotEmpty()) item("live") { Text(live, color = p.ink, style = Type.Caption.inLanguage(state.mine)) }
        itemsIndexed(turns, key = { _, t -> t.id }) { i, turn ->
            val latest = i == 0 && live.isEmpty()
            Column(
                Modifier.animateItem().fillMaxWidth()
                    .clickable(onClickLabel = stringResource(R.string.speak)) { actions.speak(turn.translated, turn.to) },
                Arrangement.spacedBy(4.dp),
            ) {
                Text(turn.source, color = p.muted, style = Type.Body.inLanguage(turn.from))
                Text(
                    turn.translated,
                    color = if (latest) p.ink else p.muted,
                    style = (if (latest) Type.Caption else Type.BubbleLatest).inLanguage(turn.to),
                )
            }
        }
    }
    if (talk) ListenButton(state, level, actions)
}

/** Geniş ekranda çevirinin yanında duran özgün metin. */
@Composable
fun ListenSource(state: Conversation, level: () -> Float, actions: StageActions) = PanelColumn(listOnTop = true) {
    val p = LocalPalette.current
    val live = state.live?.source.orEmpty()
    val turns = state.turns.filter { it.speaker == Side.Theirs }.asReversed()
    if (turns.isEmpty() && live.isEmpty()) {
        Hint(stringResource(R.string.listen_source_hint), Modifier.weight(1f))
    } else LazyColumn(
        Modifier.weight(1f).fillMaxWidth(),
        contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 20.dp),
        reverseLayout = true,
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.Bottom),
    ) {
        if (live.isNotEmpty()) item("live") { Text(live, color = p.ink, style = Type.Bubble.inLanguage(state.theirs)) }
        itemsIndexed(turns, key = { _, t -> t.id }) { _, turn ->
            Text(turn.source, color = p.muted, style = Type.Bubble.inLanguage(turn.from))
        }
    }
    ListenButton(state, level, actions)
}

@Composable
private fun ListenButton(state: Conversation, level: () -> Float, actions: StageActions) =
    Talk(Side.Theirs, state, level, actions, stringResource(R.string.listen_to, state.theirs.title))

/** Boş panelin ipucu. Dar yerde küçülür; en küçük hâliyle de sığmıyorsa yarım görünmesin diye hiç yazılmaz. */
@Composable
internal fun Hint(text: String, modifier: Modifier = Modifier) = BoxWithConstraints(
    modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), Alignment.BottomStart,
) {
    val style = Type.Title.copy(color = LocalPalette.current.muted, lineHeight = 1.19.em)
    val size = fittingSize(text, style, Type.Title.fontSize.value.toInt() downTo 16)
    if (size != null) Text(text, style = style.copy(fontSize = size.sp))
}

// Çevir

@Composable
fun WritePanel(state: Conversation, level: () -> Float, actions: StageActions, compact: Boolean) = PanelColumn {
    val p = LocalPalette.current
    if (compact && state.draftTranslation.isNotEmpty()) {
        Text(
            state.draftTranslation, Modifier.padding(horizontal = 8.dp), p.ink,
            style = Type.BubbleLatest.inLanguage(state.writeTo), maxLines = 3, overflow = TextOverflow.Ellipsis,
        )
    }
    val hint = stringResource(R.string.write_hint)
    BasicTextField(
        state.draft,
        actions.write,
        Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp).semantics { contentDescription = hint },
        textStyle = Type.Title.copy(color = p.ink).inLanguage(state.writeFrom),
        cursorBrush = SolidColor(p.action),
        decorationBox = { field ->
            Box {
                if (state.draft.isEmpty()) Text(hint, color = p.muted, style = Type.Title)
                field()
            }
        },
    )
    val listening = state.listening == Side.Mine
    val missing = state.missingPack
    if (missing != null || listening) {
        val source = missing == null || missing == state.writeFrom
        Talk(
            if (source) Side.Mine else Side.Theirs, state, level, actions,
            language = if (source) state.writeFrom else state.writeTo, onPickLanguage = { actions.pickWriteLanguage(source) },
        )
    } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val written = state.draft.isNotBlank()
        LanguageButton(state.writeFrom, Modifier.weight(1f), state.direction?.spotted == true) { actions.pickWriteLanguage(true) }
        if (state.draft.isEmpty()) QuietButton(R.drawable.ic_paste, stringResource(R.string.write_paste), actions.paste, Modifier.width(60.dp))
        else QuietButton(R.drawable.ic_close, stringResource(R.string.write_clear), { actions.write("") }, Modifier.width(60.dp))
        // Yazı yokken mikrofon öne çıkar, yazınca vurgu çeviriyi gösteren düğmeye geçer.
        QuietButton(
            R.drawable.ic_mic, stringResource(R.string.write_dictate), { actions.talk(Side.Mine) }, Modifier.width(60.dp),
            color = if (written) p.ground else p.action, ink = if (written) p.ink else p.onAction,
        )
        QuietButton(
            R.drawable.ic_expand, stringResource(R.string.write_show), actions.show, Modifier.width(60.dp), written,
            if (written) p.action else p.ground, p.onAction,
        )
    }
}

@Composable
private fun LanguageButton(language: Language, modifier: Modifier, spotted: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    Pressable(onClick, p.ground, SmoothCorners(Corners.InPanel), modifier.height(60.dp)) {
        Column(Modifier.weight(1f, fill = false).padding(start = 12.dp).then(if (spotted) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier)) {
            if (spotted) Text(stringResource(R.string.write_spotted), color = p.muted, style = Type.Label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // "Ukraynaca" dar ekranda kesilmesin, biraz küçülsün. Yalnız ene bakar: panel açılırken basık kalan yazı bir daha büyümüyordu.
            Text(
                language.title, Modifier.wrapContentHeight(unbounded = true), p.ink, style = Type.Button, maxLines = 1,
                autoSize = TextAutoSize.StepBased(10.sp, Type.Button.fontSize, 0.5.sp),
            )
        }
        Glyph(R.drawable.ic_chevron, null, p.ink, Modifier.padding(start = 2.dp, end = 8.dp), 20.dp)
    }
}

@Composable
fun WriteResult(state: Conversation, actions: StageActions) = PanelColumn {
    val p = LocalPalette.current
    val text = state.draftTranslation
    if (text.isEmpty()) {
        Hint(stringResource(R.string.translation_hint), Modifier.weight(1f))
    } else {
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp), Alignment.BottomStart) {
            Text(
                text, Modifier.verticalScroll(rememberScrollState()).fillMaxWidth(), p.ink,
                style = Type.Caption.inLanguage(state.writeTo),
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LanguageButton(state.writeTo, Modifier.weight(1f)) { actions.pickWriteLanguage(false) }
        QuietButton(R.drawable.ic_swap, stringResource(R.string.swap), actions.swap, Modifier.width(60.dp))
        QuietButton(
            R.drawable.ic_speak, stringResource(R.string.speak), { actions.speak(text, state.writeTo); actions.keep() },
            Modifier.width(60.dp), text.isNotEmpty(),
        )
        QuietButton(
            R.drawable.ic_copy, stringResource(R.string.copy), { actions.copy(text); actions.keep() }, Modifier.width(60.dp), text.isNotEmpty(),
        )
    }
}

// Çubuk

@Composable
fun ModeBar(mode: Mode, actions: StageActions, cover: CoverState) = BoxWithConstraints(
    Modifier.fillMaxSize().clip(SmoothCorners(Corners.Bar)).background(LocalPalette.current.other).padding(Corners.BarInset),
) {
    val p = LocalPalette.current
    // Yazılar sığmayacaksa simgeye döner: büyük yazıda ya da dar ekranda arka ekran düğmesi de varken.
    val icons = LocalDensity.current.fontScale > 1.15f || cover != CoverState.Unsupported && maxWidth < 400.dp
    Row(Modifier.fillMaxSize(), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        Row(Modifier.weight(1f).fillMaxHeight().selectableGroup(), Arrangement.spacedBy(4.dp)) {
            TABS.forEach { (item, title, icon) ->
                val on = item == mode
                val back by animateColorAsState(if (on) p.ink else Color.Transparent, label = "sekme")
                val front by animateColorAsState(if (on) p.ground else p.ink, label = "sekme yazısı")
                val label = stringResource(title)
                Box(
                    // Her yazının iki yanında aynı boşluk kalsın diye uzun olana daha çok yer verilir.
                    Modifier.weight(if (icons) 1f else label.length + 3f).fillMaxHeight().clip(SmoothCorners(Corners.InBar)).background(back)
                        .selectable(on, role = Role.Tab) { actions.setMode(item) }
                        .semantics { contentDescription = label },
                    Alignment.Center,
                ) {
                    if (icons) Glyph(icon, null, front) else Text(label, color = front, style = Type.Label, maxLines = 1)
                }
            }
        }
        if (cover != CoverState.Unsupported) {
            val on = cover == CoverState.Active
            BarIcon(R.drawable.ic_cover, stringResource(if (on) R.string.cover_hide else R.string.cover_show), on, actions.toggleCover)
        }
        BarIcon(R.drawable.ic_sign, stringResource(R.string.mode_sign), false) { actions.setMode(Mode.Sign) }
        BarIcon(R.drawable.ic_bookmark, stringResource(R.string.phrases), false, actions.openPhrases)
        BarIcon(R.drawable.ic_tune, stringResource(R.string.settings), false, actions.openSettings)
    }
}

/** İşaret bölümü sekme değildir: ekranın bütününü değiştirdiği için kendi düğmesi vardır. */
private val TABS = listOf(
    Triple(Mode.Write, R.string.mode_write, R.drawable.ic_translate),
    Triple(Mode.Face, R.string.mode_face, R.drawable.ic_forum),
    Triple(Mode.Listen, R.string.mode_listen, R.drawable.ic_hearing),
)

@Composable
private fun BarIcon(icon: Int, label: String, on: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    Pressable(
        onClick, if (on) p.action else p.other, SmoothCorners(Corners.InBar),
        Modifier.width(48.dp).fillMaxHeight().semantics { contentDescription = label },
    ) { Glyph(icon, null, if (on) p.onAction else p.ink) }
}

/** Uyarılar çubuğun yerinde belirir; hem yeni bir katman açmaz hem iki kişinin arasında durur. */
@Composable
fun NoticeBar(notice: Notice?, actions: StageActions, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    var shown by remember { mutableStateOf(notice) }
    LaunchedEffect(notice) {
        if (notice != null) {
            shown = notice
            delay(6000)
            actions.dismissNotice()
        }
    }
    val current = notice ?: shown ?: return
    AnimatedVisibility(notice != null, modifier, enter = fadeIn(), exit = fadeOut()) {
        Row(
            Modifier.fillMaxSize().clip(SmoothCorners(Corners.Bar)).background(p.ink)
                .clickable(onClick = actions.dismissNotice)
                .padding(start = 18.dp, end = Corners.BarInset, top = Corners.BarInset, bottom = Corners.BarInset),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                current.text(), Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Assertive }, p.ground,
                // Çubuğun boyu sabit: büyük yazı seçilmişse uyarı kesileceğine biraz küçülür.
                style = Type.Label.copy(lineHeight = 1.28.em), maxLines = 2, overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(9.sp, Type.Label.fontSize, 0.5.sp),
            )
            val action: Pair<Int, () -> Unit>? = when (current) {
                Notice.MicDenied, Notice.CameraDenied -> R.string.notice_open_settings to actions.openAppSettings
                is Notice.FasterSpeech -> R.string.notice_faster_speech_get to { actions.speedUpSpeech(current.language) }
                else -> null
            }
            if (action != null) Pressable(
                { actions.dismissNotice(); action.second() }, p.ground, SmoothCorners(Corners.InBar),
                Modifier.padding(start = 8.dp).fillMaxHeight().widthIn(min = 72.dp),
            ) { Text(stringResource(action.first), Modifier.padding(horizontal = 14.dp), p.ink, style = Type.Label, maxLines = 1) }
        }
    }
}

@Composable
private fun Notice.text(): String = when (this) {
    Notice.MicDenied -> stringResource(R.string.notice_mic_denied)
    Notice.CameraDenied -> stringResource(R.string.notice_camera_denied)
    Notice.NoRecognizer -> stringResource(R.string.notice_no_recognizer)
    Notice.SpeechNetwork -> stringResource(R.string.notice_speech_network)
    is Notice.SpeechLanguage -> stringResource(R.string.notice_speech_language, language.title)
    Notice.SpeechFailed -> stringResource(R.string.notice_speech_failed)
    Notice.NothingHeard -> stringResource(R.string.notice_nothing_heard)
    is Notice.NoVoice -> stringResource(R.string.notice_no_voice, language.title)
    is Notice.DownloadFailed -> stringResource(R.string.notice_download_failed, language.title)
    is Notice.PackFirst -> stringResource(R.string.notice_pack_first, language.title)
    Notice.TranslateFailed -> stringResource(R.string.notice_translate_failed)
    is Notice.FasterSpeech -> stringResource(R.string.notice_faster_speech, language.title)
}
