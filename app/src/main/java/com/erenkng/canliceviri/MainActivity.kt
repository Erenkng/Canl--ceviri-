package com.erenkng.canliceviri

import android.Manifest
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings as SystemSettings
import android.view.WindowManager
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
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import com.erenkng.canliceviri.data.Settings
import com.erenkng.canliceviri.ui.ConversationViewModel
import com.erenkng.canliceviri.ui.sheet.HistoryContent
import com.erenkng.canliceviri.ui.sheet.LanguageContent
import com.erenkng.canliceviri.ui.sheet.PhraseActions
import com.erenkng.canliceviri.ui.sheet.PhrasesContent
import com.erenkng.canliceviri.ui.sheet.SettingsActions
import com.erenkng.canliceviri.ui.sheet.SettingsContent
import com.erenkng.canliceviri.ui.sheet.Sheet
import com.erenkng.canliceviri.ui.stage.CoverPresenter
import com.erenkng.canliceviri.ui.stage.CoverScreen
import com.erenkng.canliceviri.ui.stage.CoverState
import com.erenkng.canliceviri.ui.stage.Fold
import com.erenkng.canliceviri.ui.stage.Insets
import com.erenkng.canliceviri.ui.stage.ShowScreen
import com.erenkng.canliceviri.ui.stage.Stage
import com.erenkng.canliceviri.ui.stage.StageActions
import com.erenkng.canliceviri.ui.theme.CeviriTheme
import com.erenkng.canliceviri.ui.theme.LocalPalette
import kotlinx.coroutines.launch

private enum class Panel { None, Settings, Mine, Theirs, WriteFrom, WriteTo, PhraseLanguage, History, Phrases }

class MainActivity : ComponentActivity() {
    private val vm: ConversationViewModel by viewModels { (application as CeviriApp).viewModels }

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
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) openShared(intent)
        setContent {
            val settings by vm.settings.collectAsStateWithLifecycle()
            settings?.let { s -> CeviriTheme(s.material, s.theme) { Screen(s) } }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openShared(intent)
    }

    private fun openShared(intent: Intent) {
        val text = when (intent.action) {
            Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)
            Intent.ACTION_SEND -> intent.getCharSequenceExtra(Intent.EXTRA_TEXT)
            else -> null
        }
        if (!text.isNullOrBlank()) vm.open(text.toString())
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            vm.stopListening()
            cover.close()
        }
    }

    @Composable
    private fun Screen(settings: Settings) {
        val state by vm.state.collectAsStateWithLifecycle()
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
        val dark = LocalPalette.current.dark

        LaunchedEffect(dark) {
            val clear = android.graphics.Color.TRANSPARENT
            val style = if (dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
            enableEdgeToEdge(style, style)
        }
        LaunchedEffect(state.listening) {
            val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            if (state.listening != null) window.addFlags(flag) else window.clearFlags(flag)
        }

        var waiting by remember { mutableStateOf<Side?>(null) }
        val askMic = rememberLauncherForActivityResult(RequestPermission()) { granted ->
            val side = waiting
            waiting = null
            if (!granted) vm.notify(Notice.MicDenied) else if (side != null) vm.toggleListening(side)
        }

        val actions = remember {
            StageActions(
                talk = { side ->
                    if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        vm.toggleListening(side)
                    } else {
                        waiting = side
                        askMic.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                download = vm::download,
                pickLanguage = { panel = if (it == Side.Mine) Panel.Mine else Panel.Theirs },
                setMode = vm::setMode,
                pickWriteLanguage = { source -> panel = if (source) Panel.WriteFrom else Panel.WriteTo },
                openSettings = { panel = Panel.Settings },
                openPhrases = { panel = Panel.Phrases },
                speak = vm::speak,
                copy = { text -> scope.launch { clipboard.setClipEntry(ClipData.newPlainText("", text).toClipEntry()) } },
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
                toggleCover = cover::toggle,
            )
        }

        Stage(state, { level }, actions, stageInsets(), fold, isInMultiWindowMode, settings.rotateOther, coverState)

        var last by remember { mutableStateOf<Turn?>(null) }
        LaunchedEffect(showing) { showing?.let { last = it } }
        AnimatedVisibility(showing != null, enter = fadeIn(), exit = fadeOut()) {
            val turn = showing ?: last ?: return@AnimatedVisibility
            BackHandler { showing = null }
            ShowScreen(turn.translated, turn.to, { vm.speak(turn.translated, turn.to) }, { showing = null }, state.notice, actions)
        }

        val close = { panel = Panel.None }
        when (panel) {
            Panel.None -> Unit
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
