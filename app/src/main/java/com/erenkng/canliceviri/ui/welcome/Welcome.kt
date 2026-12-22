package com.erenkng.canliceviri.ui.welcome

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.erenkng.canliceviri.Conversation
import com.erenkng.canliceviri.Language
import com.erenkng.canliceviri.Mode
import com.erenkng.canliceviri.Pack
import com.erenkng.canliceviri.R
import com.erenkng.canliceviri.Side
import com.erenkng.canliceviri.ui.ButtonText
import com.erenkng.canliceviri.ui.Glyph
import com.erenkng.canliceviri.ui.Pressable
import com.erenkng.canliceviri.ui.sheet.MaterialTile
import com.erenkng.canliceviri.ui.stage.CoverScreen
import com.erenkng.canliceviri.ui.stage.Fold
import com.erenkng.canliceviri.ui.stage.Halves
import com.erenkng.canliceviri.ui.stage.Insets
import com.erenkng.canliceviri.ui.stage.Intro
import com.erenkng.canliceviri.ui.stage.NoticeBar
import com.erenkng.canliceviri.ui.stage.StageActions
import com.erenkng.canliceviri.ui.stage.StageLayout
import com.erenkng.canliceviri.ui.stage.flash
import com.erenkng.canliceviri.ui.stage.logo
import com.erenkng.canliceviri.ui.theme.Corners
import com.erenkng.canliceviri.ui.theme.LocalMaterial
import com.erenkng.canliceviri.ui.theme.LocalPalette
import com.erenkng.canliceviri.ui.theme.Material
import com.erenkng.canliceviri.ui.theme.SmoothCorners
import com.erenkng.canliceviri.ui.theme.Type
import kotlin.math.min
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

enum class WelcomeStep { Hello, Languages, Look, Microphone }

enum class Microphone { NotAsked, Denied, Allowed }

class WelcomeActions(
    val go: (WelcomeStep) -> Unit = {},
    val pickMaterial: (Material) -> Unit = {},
    val askMicrophone: () -> Unit = {},
    val finish: () -> Unit = {},
)

private val Inner = SmoothCorners(Corners.InPanel)

/**
 * İlk açılıştaki tanıtım. Ayrı sayfalar değil, uygulamanın kendi iki paneli: üstte görüp dokunduğun,
 * altta okuyup ilerlediğin. Bitince paneller yerinde kalır, içlerine konuşma gelir.
 */
@Composable
fun Welcome(
    state: Conversation,
    step: WelcomeStep,
    microphone: Microphone,
    welcome: WelcomeActions,
    actions: StageActions,
    insets: Insets,
    fold: Fold?,
    multiWindow: Boolean,
    modifier: Modifier = Modifier,
    intro: Intro = Intro.Done,
    reveal: () -> Float = { 1f },
) {
    val material = LocalMaterial.current
    val host = remember { Host(if (state.theirs == state.mine) Language.English else state.theirs) }
    LaunchedEffect(step) {
        snapshotFlow { intro.running }.first { !it }
        host.run(step, state.mine)
    }
    // Yeni renk seçilince ışık bir kez bütün kenarı dolaşır.
    val spark = remember { Animatable(1f) }
    val before = remember { arrayOf(material) }
    LaunchedEffect(material) {
        if (before[0] == material) return@LaunchedEffect
        before[0] = material
        spark.snapTo(0f)
        spark.animateTo(1f, tween(900))
    }
    val steps = @Composable {
        // Son düğme "Başla" olunca atlanacak bir şey kalmaz.
        val skippable = step != WelcomeStep.Microphone || microphone == Microphone.NotAsked
        Steps(step, skippable, { welcome.go(WelcomeStep.entries[step.ordinal - 1]) }, welcome.finish)
    }

    Halves(
        Mode.Face, insets, fold, multiWindow, host.speaking, host::voice, modifier, intro, reveal,
        burst = { 0.55f * flash(spark.value) },
        cover = { opening -> CoverScreen(state, Modifier.fillMaxSize(), opening, intro) },
        bar = {
            Box(Modifier.fillMaxSize().clip(SmoothCorners(Corners.Bar)).background(LocalPalette.current.other).padding(Corners.BarInset)) { steps() }
        },
        notice = { NoticeBar(state.notice, actions, it) },
        theirs = { layout ->
            Pages(step, wait = 50) {
                when (it) {
                    WelcomeStep.Hello -> Greeting(host.greeting, turned = layout == StageLayout.Stacked)
                    WelcomeStep.Languages -> LanguagePair(state, actions.pickLanguage, Modifier.fillMaxSize().padding(Corners.PanelInset))
                    WelcomeStep.Look -> MaterialGrid(material, welcome.pickMaterial, Modifier.fillMaxSize().padding(Corners.PanelInset))
                    WelcomeStep.Microphone -> Ear(host::voice, microphone == Microphone.Allowed)
                }
            }
        },
    ) { _, alone ->
        Column(Modifier.fillMaxSize().padding(Corners.PanelInset), Arrangement.spacedBy(Corners.PanelInset)) {
            if (alone) Box(Modifier.fillMaxWidth().height(44.dp)) { steps() }
            Pages(step, Modifier.weight(1f)) {
                val scroll = rememberScrollState()
                Column(
                    Modifier.fillMaxSize().softEdges(scroll).verticalScroll(scroll).padding(start = 8.dp, end = 8.dp, top = 6.dp),
                    Arrangement.spacedBy(10.dp),
                ) {
                    Words(it, state, microphone)
                    // Bölünmüş ekranda üst panele yer yok; seçimler yazının altına gelir.
                    if (alone && it == WelcomeStep.Languages) LanguagePair(state, actions.pickLanguage, Modifier.fillMaxWidth().height(196.dp))
                    if (alone && it == WelcomeStep.Look) MaterialGrid(material, welcome.pickMaterial, Modifier.fillMaxWidth().height(196.dp))
                }
            }
            Buttons(step, state, microphone, welcome, actions)
        }
    }
}

/** Tanıtımın sesi: önce karşındaki başka başka dillerde selam verir, sonunda söz sana geçer. */
@Stable
private class Host(first: Language) {
    var greeting by mutableStateOf(first)
        private set
    var speaking by mutableStateOf<Side?>(null)
        private set
    private val level = Animatable(0f)

    fun voice() = level.value

    suspend fun run(step: WelcomeStep, mine: Language) {
        speaking = null
        level.snapTo(0f)
        // Animasyonları kapatan kişi kendiliğinden değişen ekran istemez.
        if (currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f) return
        when (step) {
            WelcomeStep.Hello -> while (true) {
                say(Side.Theirs, 4)
                delay(1300)
                val all = Greetings - mine
                greeting = all[(all.indexOf(greeting) + 1) % all.size]
                delay(140)
            }
            WelcomeStep.Microphone -> while (true) {
                delay(500)
                say(Side.Mine, 9)
                delay(700)
            }
            else -> Unit
        }
    }

    private suspend fun say(side: Side, beats: Int) {
        speaking = side
        try {
            repeat(beats) { level.animateTo(Beat[it % Beat.size], tween(170)) }
            level.animateTo(0f, tween(280))
        } finally {
            speaking = null
        }
    }

    private companion object {
        val Beat = floatArrayOf(0.8f, 0.35f, 0.95f, 0.5f, 0.7f, 0.25f)
        val Greetings = listOf(
            Language.English, Language.Spanish, Language.Japanese, Language.Arabic, Language.French, Language.Korean, Language.German,
            Language.Hindi, Language.Italian, Language.Russian, Language.Chinese, Language.Persian, Language.Ukrainian, Language.Turkish,
        )
    }
}

/** Adımlar, gidilen yöne doğru kayarak değişir. */
@Composable
private fun Pages(step: WelcomeStep, modifier: Modifier = Modifier, wait: Int = 0, content: @Composable (WelcomeStep) -> Unit) = AnimatedContent(
    step,
    modifier.fillMaxSize(),
    transitionSpec = {
        val way = if (targetState > initialState) 1 else -1
        (fadeIn(tween(280, 120 + wait)) + slideInHorizontally(tween(440, 60 + wait, FastOutSlowInEasing)) { way * it / 6 }) togetherWith
            (fadeOut(tween(130)) + slideOutHorizontally(tween(260)) { -way * it / 10 })
    },
    label = "adım",
) { content(it) }

/** Sığmayan yazı düz bir çizgiyle kesilmez, kenara doğru silinir. */
private fun Modifier.softEdges(scroll: ScrollState) = graphicsLayer {
    if (scroll.canScrollForward || scroll.canScrollBackward) compositingStrategy = CompositingStrategy.Offscreen
}.drawWithContent {
    drawContent()
    val fade = 28.dp.toPx()
    val above = (scroll.value / fade).coerceIn(0f, 1f)
    val below = if (scroll.maxValue == Int.MAX_VALUE) 0f else ((scroll.maxValue - scroll.value) / fade).coerceIn(0f, 1f)
    val solid = Color.Black
    if (above > 0f) drawRect(Brush.verticalGradient(listOf(solid.copy(alpha = 1f - above), solid), 0f, fade), blendMode = BlendMode.DstIn)
    if (below > 0f) drawRect(Brush.verticalGradient(listOf(solid, solid.copy(alpha = 1f - below)), size.height - fade, size.height), blendMode = BlendMode.DstIn)
}

private fun TextStyle.inLanguage(language: Language) = copy(localeList = LocaleList(language.tag))

// Üst panel

/** Karşındakinin selamı. Oyun kâğıdı gibi, üst yarıda ona dönük durur. */
@Composable
private fun Greeting(language: Language, turned: Boolean) = AnimatedContent(
    language,
    Modifier.fillMaxSize().graphicsLayer { rotationZ = if (turned) 180f else 0f }
        .padding(horizontal = 20.dp, vertical = 18.dp).clearAndSetSemantics { },
    transitionSpec = {
        (fadeIn(tween(340, 90)) + slideInVertically(tween(420, 60, FastOutSlowInEasing)) { it / 9 }) togetherWith
            (fadeOut(tween(170)) + slideOutVertically(tween(230)) { -it / 14 })
    },
    label = "selam",
) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(10.dp)) {
        BigHello(it)
        Text(it.native, Modifier.fillMaxWidth(), p.muted, style = Type.Button.inLanguage(it))
    }
}

@Composable
private fun BigHello(language: Language, modifier: Modifier = Modifier) = Text(
    language.hello, modifier.fillMaxWidth(), LocalPalette.current.ink,
    style = Type.Hello.inLanguage(language), maxLines = 1, autoSize = TextAutoSize.StepBased(24.sp, Type.Hello.fontSize, 1.sp),
)

@Composable
private fun LanguagePair(state: Conversation, onPick: (Side) -> Unit, modifier: Modifier) = Column(modifier, Arrangement.spacedBy(8.dp)) {
    // Karşındaki üstte, sen altta: telefonun masadaki duruşu gibi.
    for (side in listOf(Side.Theirs, Side.Mine)) {
        val p = LocalPalette.current
        val owner = stringResource(if (side == Side.Mine) R.string.language_mine else R.string.language_theirs)
        Pressable({ onPick(side) }, p.ground, Inner, Modifier.weight(1f).fillMaxWidth()) {
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.SpaceBetween) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text(owner, color = p.muted, style = Type.Label)
                    Glyph(R.drawable.ic_chevron, null, p.ink)
                }
                AnimatedContent(state.language(side), transitionSpec = { fadeIn(tween(260, 80)) togetherWith fadeOut(tween(120)) }, label = "dil") {
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                        Text(it.title, Modifier.alignByBaseline(), p.ink, style = Type.Title, maxLines = 1)
                        Text(
                            it.hello, Modifier.weight(1f).alignByBaseline().clearAndSetSemantics { }, p.muted,
                            style = Type.Body.inLanguage(it), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MaterialGrid(chosen: Material, onPick: (Material) -> Unit, modifier: Modifier) =
    Column(modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) {
        Material.entries.chunked(2).forEach { pair ->
            Row(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
                pair.forEach { MaterialTile(it, it == chosen, Modifier.weight(1f).fillMaxHeight(), Inner) { onPick(it) } }
            }
        }
    }

/** Logo burada kulak kesilir: ortasında mikrofon, halkaları sesle açılır. */
@Composable
private fun Ear(voice: () -> Float, allowed: Boolean) = BoxWithConstraints(Modifier.fillMaxSize().clearAndSetSemantics { }, Alignment.Center) {
    val p = LocalPalette.current
    val scale = min(1.9f, min(maxWidth.value, maxHeight.value) / 172f)
    Canvas(Modifier.fillMaxSize()) { logo(p, scale, voice()) }
    AnimatedContent(allowed, transitionSpec = { fadeIn(tween(240, 90)) togetherWith fadeOut(tween(120)) }, label = "izin") {
        Glyph(if (it) R.drawable.ic_check else R.drawable.ic_mic, null, p.ink, size = (26 * scale).dp)
    }
}

// Alt panel

@Composable
private fun Words(step: WelcomeStep, state: Conversation, microphone: Microphone) {
    val title = when {
        step == WelcomeStep.Hello -> null
        step == WelcomeStep.Languages -> R.string.welcome_languages
        step == WelcomeStep.Look -> R.string.welcome_look
        microphone == Microphone.Allowed -> R.string.welcome_ready
        else -> R.string.welcome_mic
    }
    val info = when (step) {
        WelcomeStep.Hello -> stringResource(R.string.welcome_hello)
        WelcomeStep.Languages -> packs(state)
        WelcomeStep.Look -> stringResource(R.string.welcome_look_info)
        WelcomeStep.Microphone -> stringResource(
            when (microphone) {
                Microphone.NotAsked -> R.string.welcome_mic_info
                Microphone.Denied -> R.string.welcome_mic_denied
                Microphone.Allowed -> R.string.welcome_ready_info
            },
        )
    }
    // Dil ya da izin değişince yazı da yumuşak değişir.
    AnimatedContent(title to info, transitionSpec = { fadeIn(tween(240, 90)) togetherWith fadeOut(tween(110)) }, label = "yazı") { (title, info) ->
        val p = LocalPalette.current
        val spoken = Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (title == null) BigHello(state.mine, spoken) else Text(stringResource(title), spoken, p.ink, style = Type.Title)
            Text(info, color = p.muted, style = Type.Body)
        }
    }
}

private val Conversation.missingPacks get() = listOf(mine, theirs).filter { pack(it) == Pack.Missing }

@Composable
private fun packs(state: Conversation): String {
    val missing = state.missingPacks.map { it.title }
    return when {
        missing.size == 2 -> stringResource(R.string.welcome_languages_two, missing[0], missing[1])
        missing.size == 1 -> stringResource(R.string.welcome_languages_one, missing[0])
        state.missingPack != null -> stringResource(R.string.welcome_languages_coming)
        else -> stringResource(R.string.welcome_languages_ready)
    }
}

private class Choice(val title: Int, @DrawableRes val icon: Int? = null, val onClick: () -> Unit)

/** Düğmeler, uygulamada panelin tabanındaki düğmelerin tam yerinde durur. */
@Composable
private fun Buttons(step: WelcomeStep, state: Conversation, microphone: Microphone, welcome: WelcomeActions, actions: StageActions) {
    val p = LocalPalette.current
    val next = { welcome.go(WelcomeStep.entries[step.ordinal + 1]) }
    val missing = state.missingPacks
    val main = when (step) {
        WelcomeStep.Hello -> Choice(R.string.welcome_hello_next, onClick = next)
        WelcomeStep.Languages ->
            if (missing.isEmpty()) Choice(R.string.welcome_next, onClick = next)
            else Choice(R.string.welcome_download, R.drawable.ic_download) { missing.forEach(actions.download); next() }
        WelcomeStep.Look -> Choice(R.string.welcome_next, onClick = next)
        WelcomeStep.Microphone ->
            if (microphone == Microphone.NotAsked) Choice(R.string.welcome_mic_allow, R.drawable.ic_mic, welcome.askMicrophone)
            else Choice(R.string.welcome_start, onClick = welcome.finish)
    }
    val side = when {
        step == WelcomeStep.Languages && missing.isNotEmpty() -> Choice(R.string.welcome_later, onClick = next)
        step == WelcomeStep.Microphone && microphone == Microphone.Denied -> Choice(R.string.notice_open_settings, onClick = actions.openAppSettings)
        else -> null
    }
    // Kapanırken de yazısı görünsün.
    val lastSide = remember { arrayOfNulls<Choice>(1) }
    if (side != null) lastSide[0] = side

    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        AnimatedVisibility(side != null, enter = fadeIn() + expandHorizontally(), exit = fadeOut() + shrinkHorizontally()) {
            val shown = side ?: lastSide[0] ?: return@AnimatedVisibility
            Pressable(shown.onClick, p.ground, Inner, Modifier.padding(end = 8.dp).fillMaxHeight().heightIn(min = 60.dp)) {
                ButtonText(stringResource(shown.title), p.ink, Modifier.padding(horizontal = 18.dp))
            }
        }
        Pressable(main.onClick, p.action, Inner, Modifier.weight(1f).fillMaxHeight().heightIn(min = 60.dp)) {
            AnimatedContent(
                main.icon to stringResource(main.title),
                transitionSpec = { fadeIn(tween(220, 90)) togetherWith fadeOut(tween(110)) },
                contentAlignment = Alignment.Center,
                label = "düğme",
            ) { (icon, title) ->
                Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    if (icon != null) Glyph(icon, null, p.onAction)
                    ButtonText(title, p.onAction)
                }
            }
        }
    }
}

// Çubuk

@Composable
private fun Steps(step: WelcomeStep, skippable: Boolean, onBack: () -> Unit, onSkip: () -> Unit) = Row(
    Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically,
) {
    val p = LocalPalette.current
    val shape = SmoothCorners(Corners.InBar)
    Box(Modifier.weight(1f).fillMaxHeight()) {
        androidx.compose.animation.AnimatedVisibility(step != WelcomeStep.Hello, enter = fadeIn(), exit = fadeOut()) {
            val back = stringResource(R.string.welcome_back)
            Pressable({ if (step != WelcomeStep.Hello) onBack() }, p.other, shape, Modifier.width(48.dp).fillMaxHeight().semantics { contentDescription = back }) {
                Glyph(R.drawable.ic_back, null, p.ink)
            }
        }
    }
    val place = stringResource(R.string.welcome_step, step.ordinal + 1, WelcomeStep.entries.size)
    Row(
        Modifier.clearAndSetSemantics { contentDescription = place },
        Arrangement.spacedBy(6.dp),
        Alignment.CenterVertically,
    ) {
        WelcomeStep.entries.forEach {
            val width by animateDpAsState(if (it == step) 28.dp else 8.dp, spring(0.72f, 420f), label = "nokta")
            val color by animateColorAsState(if (it <= step) p.ink else p.muted.copy(alpha = 0.45f), label = "nokta rengi")
            Box(Modifier.size(width, 8.dp).clip(CircleShape).background(color))
        }
    }
    Box(Modifier.weight(1f).fillMaxHeight(), Alignment.CenterEnd) {
        androidx.compose.animation.AnimatedVisibility(skippable, enter = fadeIn(), exit = fadeOut()) {
            Pressable(onSkip, p.other, shape, Modifier.fillMaxHeight()) {
                Text(stringResource(R.string.welcome_skip), Modifier.padding(horizontal = 18.dp), p.ink, style = Type.Label, maxLines = 1)
            }
        }
    }
}
