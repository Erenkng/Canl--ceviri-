package com.erenkng.canliceviri

import android.Manifest
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings as SystemSettings
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.res.stringResource
import androidx.core.graphics.drawable.toDrawable
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.splashscreen.SplashScreenViewProvider
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import com.erenkng.canliceviri.data.Settings
import com.erenkng.canliceviri.data.ThemeChoice
import com.erenkng.canliceviri.ui.ConversationViewModel
import com.erenkng.canliceviri.ui.sheet.HistoryContent
import com.erenkng.canliceviri.ui.sheet.LanguageContent
import com.erenkng.canliceviri.ui.sheet.PhraseActions
import com.erenkng.canliceviri.ui.sheet.PhrasesContent
import com.erenkng.canliceviri.ui.sheet.SettingsActions
import com.erenkng.canliceviri.ui.sheet.SettingsContent
import com.erenkng.canliceviri.ui.sheet.Sheet
import com.erenkng.canliceviri.ui.sheet.SignSheetActions
import com.erenkng.canliceviri.ui.sheet.SignsContent
import com.erenkng.canliceviri.ui.sign.CameraView
import com.erenkng.canliceviri.ui.sign.HandLight
import com.erenkng.canliceviri.ui.sign.SignActions
import com.erenkng.canliceviri.ui.sign.SignStage
import com.erenkng.canliceviri.ui.sign.SignViewModel
import com.erenkng.canliceviri.ui.stage.CoverPresenter
import com.erenkng.canliceviri.ui.stage.CoverScreen
import com.erenkng.canliceviri.ui.stage.CoverState
import com.erenkng.canliceviri.ui.stage.Fold
import com.erenkng.canliceviri.ui.stage.Insets
import com.erenkng.canliceviri.ui.stage.Intro
import com.erenkng.canliceviri.ui.stage.Iris
import com.erenkng.canliceviri.ui.stage.ReplyScreen
import com.erenkng.canliceviri.ui.stage.ShowScreen
import com.erenkng.canliceviri.ui.stage.Stage
import com.erenkng.canliceviri.ui.stage.StageActions
import com.erenkng.canliceviri.ui.stage.photo
import com.erenkng.canliceviri.ui.theme.CeviriTheme
import com.erenkng.canliceviri.ui.theme.LocalPalette
import com.erenkng.canliceviri.ui.welcome.Microphone
import com.erenkng.canliceviri.ui.welcome.Welcome
import com.erenkng.canliceviri.ui.welcome.WelcomeActions
import com.erenkng.canliceviri.ui.welcome.WelcomeStep
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private enum class Panel { None, Settings, Mine, Theirs, WriteFrom, WriteTo, PhraseLanguage, History, Phrases, Signs }

/** Uygulama simgesinin kısayolundan gelir, res/xml/kisayollar.xml içindekiyle aynı olmalı. */
private const val ACTION_SIGNS = "com.erenkng.canliceviri.ISARET"

class MainActivity : ComponentActivity() {
    private val vm: ConversationViewModel by viewModels { (application as CeviriApp).viewModels }
    private val signs: SignViewModel by viewModels { (application as CeviriApp).viewModels }

    /** Başka uygulamalardan gelen metinlerin sayısı. */
    private var arrived by mutableIntStateOf(0)

    private val cover by lazy {
        CoverPresenter(this) {
            val settings by vm.settings.collectAsStateWithLifecycle()
            val state by vm.state.collectAsStateWithLifecycle()
            val opening = remember { Animatable(0f) }
            LaunchedEffect(Unit) { opening.animateTo(1f, tween(620, easing = FastOutSlowInEasing)) }
            settings?.let { CeviriTheme(it.material, it.theme) { CoverScreen(state, Modifier.fillMaxSize(), opening::value) } }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        splash.setKeepOnScreenCondition { vm.settings.value == null }
        // Metin paylaşan kişi çevirisini bekliyor: ona açılışı izletme.
        val intro = Intro(done = savedInstanceState != null || openShared(intent) || openSigns(intent))
        if (intro.running) splash.setOnExitAnimationListener { handOver(it, intro) }
        setContent {
            val settings by vm.settings.collectAsStateWithLifecycle()
            val state by vm.state.collectAsStateWithLifecycle()
            settings?.let { s ->
                LaunchedEffect(intro) { intro.play() }
                // Kamera karanlıkta daha iyi görülür: işaret bölümü her temada koyudur.
                CeviriTheme(s.material, if (state.mode == Mode.Sign) ThemeChoice.Dark else s.theme) { Screen(s, state, intro) }
            }
        }
    }

    /** Telefonun açılış ekranındaki logo durur. Uygulama aynısını altına çizer, perde ancak ondan sonra kalkar. */
    private fun handOver(splash: SplashScreenViewProvider, intro: Intro) {
        intro.match(logoBox(splash.iconView))
        fun lift() {
            if (!intro.drawn) return splash.view.postOnAnimation(::lift)
            splash.remove()
            intro.takeOver()
        }
        splash.view.postOnAnimation(::lift)
    }

    /** Android 12'den beri bu görünüm logo resminin yalnız ortadaki üçte ikisidir; telefon gerisini maskeler. */
    private fun logoBox(icon: View): Rect? {
        if (icon.width == 0 || icon.width != icon.height) return null
        val density = resources.displayMetrics.density
        val half = icon.width / 2f
        val whole = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 1.5f else 1f
        return Rect(Offset(icon.left + half, icon.top + half) / density, half * whole / density)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (!openShared(intent) && !openSigns(intent)) vm.enter()
    }

    /** Simgeye uzun basınca çıkan "İşaret dili" kısayolu. */
    private fun openSigns(intent: Intent) = (intent.action == ACTION_SIGNS).also { if (it) vm.openSign() }

    private fun openShared(intent: Intent): Boolean {
        val text = when (intent.action) {
            Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)
            Intent.ACTION_SEND -> intent.getCharSequenceExtra(Intent.EXTRA_TEXT)
            else -> null
        }
        if (text.isNullOrBlank()) return false
        vm.open(text.toString())
        arrived++
        return true
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            vm.stopListening()
            cover.close()
        }
    }

    @Composable
    private fun Screen(settings: Settings, state: Conversation, intro: Intro) {
        val level by vm.level.collectAsStateWithLifecycle()
        val phrases by vm.phrases.collectAsStateWithLifecycle()
        val past by vm.past.collectAsStateWithLifecycle()
        val coverState by remember { cover.state }.collectAsStateWithLifecycle(CoverState.Unsupported)
        val fold = rememberFold()
        var panel by rememberSaveable { mutableStateOf(Panel.None) }
        var showing by remember { mutableStateOf<Turn?>(null) }
        val scope = rememberCoroutineScope()
        val clipboard = LocalClipboard.current
        val keyboard = LocalSoftwareKeyboardController.current
        val palette = LocalPalette.current
        val focus = LocalFocusManager.current

        // Yazarken başka uygulamadan metin geldi: çevirisi klavyenin arkasında kalmasın.
        LaunchedEffect(arrived) { if (arrived > 0) focus.clearFocus() }
        // Android 12'de açılış ekranı kalkarken çubukların rengini geri alır; kalkınca bir daha söyle.
        LaunchedEffect(palette.dark, intro.waiting) {
            val clear = android.graphics.Color.TRANSPARENT
            val style = if (palette.dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
            enableEdgeToEdge(style, style)
        }
        // Ekran katlanırken pencerenin arkası bir an görünür, o da aynı renkte olsun.
        LaunchedEffect(palette.ground) { window.setBackgroundDrawable(palette.ground.toArgb().toDrawable()) }
        LaunchedEffect(settings.material, settings.theme) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) splashScreen.setSplashScreenTheme(settings.material.launch(settings.theme))
        }
        val awake = state.listening != null || state.mode == Mode.Sign
        LaunchedEffect(awake) {
            val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            if (awake) window.addFlags(flag) else window.clearFlags(flag)
        }

        var waiting by remember { mutableStateOf<Side?>(null) }
        val askMic = rememberLauncherForActivityResult(RequestPermission()) { granted ->
            val side = waiting
            waiting = null
            if (!granted) vm.notify(Notice.MicDenied) else if (side != null) vm.toggleListening(side)
        }
        val talk = { side: Side ->
            if (allowed(Manifest.permission.RECORD_AUDIO)) {
                vm.toggleListening(side)
            } else {
                waiting = side
                askMic.launch(Manifest.permission.RECORD_AUDIO)
            }
        }

        val front by rememberUpdatedState(settings.signFront)
        val light = remember { HandLight { front } }
        val iris = remember { Iris(light) }
        val density = LocalDensity.current.density
        val setMode = { mode: Mode ->
            if (mode == Mode.Sign) scope.launch { keyboard?.hide(); iris.turn(false, density, window::photo) { vm.setMode(mode) } } else vm.setMode(mode)
        }
        val leaveSign = { scope.launch { iris.turn(true, density, window::photo) { vm.leaveSign() } }; Unit }

        val actions = remember {
            StageActions(
                talk = talk,
                download = vm::download,
                pickLanguage = { panel = if (it == Side.Mine) Panel.Mine else Panel.Theirs },
                setMode = { setMode(it) },
                pickWriteLanguage = { source -> panel = if (source) Panel.WriteFrom else Panel.WriteTo },
                openSettings = { panel = Panel.Settings },
                openPhrases = { panel = Panel.Phrases },
                speak = vm::speak,
                copy = { text ->
                    scope.launch {
                        clipboard.setClipEntry(ClipData.newPlainText("", text).toClipEntry())
                        // Android 13'ten sonra kopyalandığını telefonun kendisi gösterir.
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) Toast.makeText(this@MainActivity, R.string.copied, Toast.LENGTH_SHORT).show()
                    }
                },
                write = vm::write,
                paste = {
                    scope.launch {
                        val clip = clipboard.getClipEntry()?.clipData
                        val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this@MainActivity)
                        if (!text.isNullOrBlank()) vm.paste(text.toString().trim())
                    }
                },
                swap = vm::swapWriting,
                keep = { scope.launch { vm.keepDraft() } },
                show = {
                    keyboard?.hide()
                    scope.launch { showing = vm.keepDraft() }
                },
                openAppSettings = {
                    startActivity(Intent(SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
                },
                dismissNotice = vm::dismissNotice,
                speedUpSpeech = vm::speedUpSpeech,
                toggleCover = cover::toggle,
            )
        }

        val visiting by vm.visiting.collectAsStateWithLifecycle()
        val welcome = updateTransition(!settings.welcomed && !visiting, label = "tanıtım")
        // Paneller aynı yerde durur, yalnız içleri değişir: önce eskisi silinir, sonra yenisi belirir.
        val stageShown by welcome.animateFloat({ if (targetState) tween(150) else tween(320, 170) }, label = "uygulama") { if (it) 0f else 1f }
        val welcomeShown by welcome.animateFloat({ if (targetState) tween(320, 170) else tween(150) }, label = "tanıtım") { if (it) 1f else 0f }
        if (!welcome.currentState || !welcome.targetState) {
            val sign = signStage(settings, state, light, iris, busy = panel != Panel.None, talk, leaveSign) { panel = Panel.Signs }
            Box(with(iris) { Modifier.fillMaxSize().follow() }) {
                Stage(
                    state, { level }, actions, stageInsets(), fold, isInMultiWindowMode, settings.rotateOther, coverState,
                    intro = intro, reveal = { stageShown }, sign = sign,
                )
                iris.Curtain()
            }
        }
        welcome.AnimatedVisibility({ it }, enter = fadeIn(tween(420)), exit = fadeOut(tween(420))) {
            FirstRun(state, actions, fold, intro) { welcomeShown }
        }

        var last by remember { mutableStateOf<Turn?>(null) }
        LaunchedEffect(showing) { showing?.let { last = it } }
        AnimatedVisibility(showing != null, enter = fadeIn(), exit = fadeOut()) {
            val turn = showing ?: last ?: return@AnimatedVisibility
            BackHandler { showing = null }
            ShowScreen(turn.translated, turn.to, { vm.speak(turn.translated, turn.to) }, { showing = null }, state.notice, actions)
        }

        var lastReply by remember { mutableStateOf("") }
        LaunchedEffect(state.reply) { state.reply?.let { lastReply = it } }
        AnimatedVisibility(state.reply != null, enter = fadeIn(), exit = fadeOut()) {
            BackHandler(onBack = vm::closeReply)
            ReplyScreen(
                state.reply ?: lastReply, state.mine, state.listening == Side.Mine, { level }, { talk(Side.Mine) }, vm::closeReply, state.notice, actions,
            )
        }

        val close = { panel = Panel.None }
        when (panel) {
            Panel.None -> Unit
            Panel.Signs -> Sheet(close) {
                val signState by signs.state.collectAsStateWithLifecycle()
                SignsContent(
                    signState, signs.ready,
                    remember {
                        SignSheetActions(
                            useAsl = { on -> vm.change { it.copy(signAsl = on) } },
                            teach = { meaning -> signs.teach(meaning); close() },
                            forget = signs::forget,
                        )
                    },
                )
            }
            Panel.Settings -> Sheet(close) {
                SettingsContent(
                    settings, state,
                    remember {
                        SettingsActions(
                            change = vm::change,
                            pickLanguage = { panel = if (it == Side.Mine) Panel.Mine else Panel.Theirs },
                            swap = vm::swapLanguages,
                            openHistory = { panel = Panel.History },
                            clearScreen = vm::clearScreen,
                            replayWelcome = { panel = Panel.None; vm.replayWelcome() },
                        )
                    },
                )
            }
            Panel.Mine, Panel.Theirs, Panel.WriteFrom, Panel.WriteTo, Panel.PhraseLanguage -> {
                // Hazır cümlelerden gelindiyse seçince oraya dön.
                val done = { panel = if (panel == Panel.PhraseLanguage) Panel.Phrases else Panel.None }
                Sheet(done) {
                    val (title, chosen, pick) = when (panel) {
                        Panel.Mine -> Triple(R.string.choose_mine, state.mine, { l: Language -> vm.setLanguage(Side.Mine, l) })
                        Panel.WriteFrom -> Triple(R.string.choose_from, state.writeFrom, { l: Language -> vm.setWriteLanguage(true, l) })
                        Panel.WriteTo -> Triple(R.string.choose_to, state.writeTo, { l: Language -> vm.setWriteLanguage(false, l) })
                        else -> Triple(R.string.choose_theirs, state.theirs, { l: Language -> vm.setLanguage(Side.Theirs, l) })
                    }
                    LanguageContent(stringResource(title), chosen, state, { pick(it); done() }, vm::download, vm::deletePack)
                }
            }
            Panel.Phrases -> Sheet(close) {
                // Dil değişince ya da paket inince eksik çeviriler tamamlanır.
                LaunchedEffect(state.mine, state.theirs, state.missingPhrasePack) { vm.loadPhrases() }
                PhrasesContent(
                    phrases, state,
                    remember {
                        PhraseActions(
                            say = { phrase -> scope.launch { showing = vm.sayPhrase(phrase); close() } },
                            add = vm::addPhrase,
                            delete = vm::deletePhrase,
                            pickLanguage = { panel = Panel.PhraseLanguage },
                            download = vm::download,
                        )
                    },
                )
            }
            Panel.History -> Sheet(close) {
                LaunchedEffect(Unit) { vm.loadHistory() }
                HistoryContent(past, vm::deleteTurn, vm::clearHistory)
            }
        }
    }

    /** İşaret bölümünün parçaları. [busy]: önünde açık bir sayfa var, o sırada görülenler işaret sayılmaz. */
    @Composable
    private fun signStage(
        settings: Settings, state: Conversation, light: HandLight, iris: Iris, busy: Boolean, talk: (Side) -> Unit, close: () -> Unit, openSigns: () -> Unit,
    ): SignStage {
        val signState by signs.state.collectAsStateWithLifecycle()
        val on = state.mode == Mode.Sign
        val front by rememberUpdatedState(settings.signFront)
        LaunchedEffect(on, busy, state.reply) { signs.watch(on && !busy && state.reply == null) }
        LaunchedEffect(Unit) { signs.said.collect(vm::signed) }
        BackHandler(on) { if (signState.lesson != null) signs.endLesson() else close() }

        var camera by remember { mutableStateOf(allowed(Manifest.permission.CAMERA)) }
        // İzin, telefonun ayarlarından açılıp dönülmüş olabilir.
        LifecycleResumeEffect(Unit) {
            camera = allowed(Manifest.permission.CAMERA)
            onPauseOrDispose { }
        }
        val ask = rememberLauncherForActivityResult(RequestPermission()) { granted ->
            camera = granted
            if (!granted) vm.notify(Notice.CameraDenied)
        }
        LaunchedEffect(on, camera) {
            when {
                !on -> light.fade()
                camera -> signs.frame.collectLatest { if (it != null) light.frame = it else light.fade() }
                else -> light.mime()
            }
        }
        val actions = remember {
            SignActions(
                close = close,
                flip = { vm.change { it.copy(signFront = !it.signFront) } },
                openSigns = { signs.endLesson(); openSigns() },
                allowCamera = { ask.launch(Manifest.permission.CAMERA) },
                choose = signs::choose,
                erase = signs::erase,
                speak = { vm.speak(it, vm.state.value.mine) },
                reply = { talk(Side.Mine) },
                endLesson = signs::endLesson,
            )
        }
        val view: @Composable () -> Unit = remember {
            { CameraView(front, (application as CeviriApp).eye, signs::broken) { snapshotFlow { iris.turning }.first { !it } } }
        }
        return SignStage(signState, actions, light, { signs.motion }, view.takeIf { camera })
    }

    @Composable
    private fun FirstRun(state: Conversation, actions: StageActions, fold: Fold?, intro: Intro, reveal: () -> Float) {
        var step by rememberSaveable { mutableStateOf(WelcomeStep.Hello) }
        var microphone by remember { mutableStateOf(if (allowed(Manifest.permission.RECORD_AUDIO)) Microphone.Allowed else Microphone.NotAsked) }
        // İzin, telefonun ayarlarından açılıp dönülmüş olabilir.
        LifecycleResumeEffect(Unit) {
            if (allowed(Manifest.permission.RECORD_AUDIO)) microphone = Microphone.Allowed
            onPauseOrDispose { }
        }
        val ask = rememberLauncherForActivityResult(RequestPermission()) { microphone = if (it) Microphone.Allowed else Microphone.Denied }
        val welcome = remember {
            WelcomeActions(
                go = { step = it },
                pickMaterial = { material -> vm.change { it.copy(material = material) } },
                askMicrophone = { ask.launch(Manifest.permission.RECORD_AUDIO) },
                finish = vm::finishWelcome,
            )
        }
        BackHandler(step != WelcomeStep.Hello) { step = WelcomeStep.entries[step.ordinal - 1] }
        Welcome(state, step, microphone, welcome, actions, stageInsets(), fold, isInMultiWindowMode, intro = intro, reveal = reveal)
    }

    private fun allowed(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    @Composable
    private fun stageInsets(): Insets {
        val density = LocalDensity.current
        val direction = LocalLayoutDirection.current
        val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        val keyboard = WindowInsets.ime
        return with(density) {
            Insets(
                bars.getLeft(this, direction).toDp().value,
                bars.getTop(this).toDp().value,
                bars.getRight(this, direction).toDp().value,
                bars.getBottom(this).toDp().value,
                keyboard.getBottom(this).toDp().value,
            )
        }
    }

    @Composable
    private fun rememberFold(): Fold? {
        val density = LocalDensity.current.density
        val info by remember { WindowInfoTracker.getOrCreate(this).windowLayoutInfo(this) }.collectAsStateWithLifecycle(null)
        val feature = info?.displayFeatures?.filterIsInstance<FoldingFeature>()?.firstOrNull() ?: return null
        val b = feature.bounds
        return Fold(
            Rect(b.left / density, b.top / density, b.right / density, b.bottom / density),
            vertical = feature.orientation == FoldingFeature.Orientation.VERTICAL,
            halfOpen = feature.state == FoldingFeature.State.HALF_OPENED,
            separating = feature.isSeparating,
        )
    }
}
