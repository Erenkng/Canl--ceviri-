package com.erenkng.canliceviri.ui.sheet

import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.erenkng.canliceviri.Conversation
import com.erenkng.canliceviri.Language
import com.erenkng.canliceviri.Pack
import com.erenkng.canliceviri.R
import com.erenkng.canliceviri.Side
import com.erenkng.canliceviri.Turn
import com.erenkng.canliceviri.data.Settings
import com.erenkng.canliceviri.data.ThemeChoice
import com.erenkng.canliceviri.ui.Glyph
import com.erenkng.canliceviri.ui.Pressable
import com.erenkng.canliceviri.ui.QuietButton
import com.erenkng.canliceviri.ui.theme.Corners
import com.erenkng.canliceviri.ui.theme.LocalPalette
import com.erenkng.canliceviri.ui.theme.Material
import com.erenkng.canliceviri.ui.theme.SmoothCorners
import com.erenkng.canliceviri.ui.theme.Type
import java.util.Date
import java.util.Locale

internal val Inner = SmoothCorners(Corners.InSheet)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(onClose: () -> Unit, content: @Composable () -> Unit) {
    val p = LocalPalette.current
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = Corners.Sheet, topEnd = Corners.Sheet),
        containerColor = p.panel,
        contentColor = p.ink,
        content = { content() },
    )
}

@Composable
internal fun Heading(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.semantics { heading() }, LocalPalette.current.ink, style = Type.Title)

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Text(title, Modifier.padding(horizontal = 4.dp).semantics { heading() }, LocalPalette.current.muted, style = Type.Label)
    content()
}

// Ayarlar

class SettingsActions(
    val change: ((Settings) -> Settings) -> Unit = {},
    val pickLanguage: (Side) -> Unit = {},
    val swap: () -> Unit = {},
    val openHistory: () -> Unit = {},
    val clearScreen: () -> Unit = {},
    val replayWelcome: () -> Unit = {},
)

@Composable
fun SettingsContent(settings: Settings, state: Conversation, actions: SettingsActions) {
    val p = LocalPalette.current
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Corners.SheetInset)
            .navigationBarsPadding().padding(bottom = Corners.SheetInset),
        Arrangement.spacedBy(26.dp),
    ) {
        Heading(stringResource(R.string.settings), Modifier.padding(horizontal = 4.dp))

        Section(stringResource(R.string.languages)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                LanguageTile(stringResource(R.string.language_mine), state.mine, Modifier.weight(1f)) { actions.pickLanguage(Side.Mine) }
                QuietButton(R.drawable.ic_swap, stringResource(R.string.swap), actions.swap, Modifier.width(52.dp), color = p.panel, turn = 90f)
                LanguageTile(stringResource(R.string.language_theirs), state.theirs, Modifier.weight(1f)) { actions.pickLanguage(Side.Theirs) }
            }
        }

        Section(stringResource(R.string.material)) {
            Column(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) {
                Material.entries.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { m ->
                            MaterialTile(m, m == settings.material, Modifier.weight(1f).aspectRatio(1.7f)) { actions.change { it.copy(material = m) } }
                        }
                    }
                }
            }
        }

        Section(stringResource(R.string.theme)) {
            Row(
                Modifier.fillMaxWidth().height(56.dp).clip(Inner).background(p.ground).padding(Corners.BarInset).selectableGroup(),
                Arrangement.spacedBy(4.dp),
            ) {
                listOf(
                    ThemeChoice.System to R.string.theme_system,
                    ThemeChoice.Light to R.string.theme_light,
                    ThemeChoice.Dark to R.string.theme_dark,
                ).forEach { (choice, title) ->
                    val on = choice == settings.theme
                    Box(
                        Modifier.weight(1f).fillMaxHeight()
                            .clip(SmoothCorners(Corners.inside(Corners.InSheet, Corners.BarInset)))
                            .background(if (on) p.ink else Color.Transparent)
                            .selectable(on, role = Role.RadioButton) { actions.change { it.copy(theme = choice) } },
                        Alignment.Center,
                    ) { Text(stringResource(title), color = if (on) p.ground else p.ink, style = Type.Label, maxLines = 1) }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Toggle(stringResource(R.string.auto_speak), stringResource(R.string.auto_speak_info), settings.autoSpeak) { on ->
                actions.change { it.copy(autoSpeak = on) }
            }
            Toggle(stringResource(R.string.rotate_other), stringResource(R.string.rotate_other_info), settings.rotateOther) { on ->
                actions.change { it.copy(rotateOther = on) }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RowButton(R.drawable.ic_history, stringResource(R.string.history), actions.openHistory)
            if (state.turns.isNotEmpty()) RowButton(R.drawable.ic_close, stringResource(R.string.clear_screen), actions.clearScreen)
            RowButton(R.drawable.ic_replay, stringResource(R.string.welcome_again), actions.replayWelcome)
        }
    }
}

@Composable
internal fun LanguageTile(owner: String, language: Language, modifier: Modifier, chevron: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    Pressable(onClick, p.ground, Inner, modifier.heightIn(min = 68.dp)) {
        Column(Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text(owner, color = p.muted, style = Type.Label)
            Text(language.title, color = p.ink, style = Type.Button, maxLines = 1)
        }
        if (chevron) Glyph(R.drawable.ic_chevron, null, p.ink, Modifier.padding(end = 14.dp))
    }
}

@Composable
internal fun MaterialTile(material: Material, on: Boolean, modifier: Modifier, shape: Shape = Inner, onClick: () -> Unit) {
    val p = LocalPalette.current
    val own = material.palette(p.dark)
    Box(
        modifier.clip(shape)
            .then(if (on) Modifier.border(3.dp, p.ink, shape) else Modifier)
            .drawBehind {
                drawRect(own.ground)
                // Kenar ışığının küçük bir örneği: alttan yükselir, ortayı boş bırakır.
                listOf(0.02f to 1, 0.4f to 0, 0.78f to 2, 1f to 4).forEach { (x, color) ->
                    val c = material.glow[color]
                    val at = Offset(size.width * x, size.height * 1.08f)
                    drawRect(Brush.radialGradient(listOf(c, c.copy(alpha = 0f)), at, size.height * 0.62f))
                }
            }
            .selectable(on, role = Role.RadioButton, onClick = onClick),
    ) {
        Text(material.title, Modifier.padding(14.dp), own.ink, style = Type.Label)
        if (on) Box(
            Modifier.align(Alignment.BottomEnd).padding(12.dp).size(26.dp).clip(SmoothCorners(13.dp)).background(own.ink), Alignment.Center,
        ) { Glyph(R.drawable.ic_check, null, own.ground, size = 18.dp) }
    }
}

@Composable
internal fun Toggle(title: String, info: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clip(Inner).toggleable(on, role = Role.Switch, onValueChange = onChange).padding(horizontal = 4.dp, vertical = 10.dp),
        Arrangement.spacedBy(16.dp),
        Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(title, color = p.ink, style = Type.Button)
            Text(info, color = p.muted, style = Type.Label)
        }
        Switch(
            on, null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = p.onAction, checkedTrackColor = p.action,
                uncheckedThumbColor = p.muted, uncheckedTrackColor = p.ground, uncheckedBorderColor = p.muted,
            ),
        )
    }
}

@Composable
internal fun RowButton(icon: Int, title: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Pressable(onClick, p.ground, Inner, Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
        Glyph(icon, null, p.ink, Modifier.padding(start = 16.dp))
        Text(title, Modifier.weight(1f).padding(horizontal = 14.dp, vertical = 12.dp), p.ink, style = Type.Button)
    }
}

// Dil seçimi

@Composable
fun LanguageContent(
    title: String,
    chosen: Language,
    state: Conversation,
    onPick: (Language) -> Unit,
    onDownload: (Language) -> Unit,
    onDelete: (Language) -> Unit,
) = Column(Modifier.fillMaxWidth()) {
    val p = LocalPalette.current
    Heading(title, Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp))
    LazyColumn(Modifier.padding(horizontal = 8.dp).selectableGroup()) {
        items(Language.entries, key = { it.code }) { language ->
            val on = language == chosen
            val inUse = language in listOf(state.mine, state.theirs, state.writeFrom, state.writeTo)
            Row(
                Modifier.fillMaxWidth().clip(Inner).background(if (on) p.ground else Color.Transparent)
                    .selectable(on, role = Role.RadioButton) { onPick(language) }
                    .heightIn(min = 64.dp).padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    Text(language.title, color = p.ink, style = Type.Button)
                    Text(subtitle(language, packText(language, state.pack(language))), color = p.muted, style = Type.Label)
                }
                when {
                    state.pack(language) == Pack.Downloading ->
                        Box(Modifier.size(52.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(22.dp), p.ink, strokeWidth = 2.5.dp) }
                    state.pack(language) == Pack.Missing ->
                        SmallIcon(R.drawable.ic_download, stringResource(R.string.pack_download, language.title)) { onDownload(language) }
                    !language.builtIn && !inUse ->
                        SmallIcon(R.drawable.ic_delete, stringResource(R.string.pack_delete, language.title)) { onDelete(language) }
                }
                if (on) Box(Modifier.size(44.dp), Alignment.Center) { Glyph(R.drawable.ic_check, null, p.ink) }
            }
        }
        item { Box(Modifier.navigationBarsPadding().height(12.dp)) }
    }
}

/** Yalıtma işaretleri, Arapça ve Farsça adın satırın yönünü çevirmesini önler. */
private fun subtitle(language: Language, pack: String) =
    if (language.native == language.title) pack else "\u2068${language.native}\u2069, ${pack.lowercase(Locale.forLanguageTag("tr"))}"

@Composable
private fun packText(language: Language, pack: Pack) = when {
    language.builtIn -> stringResource(R.string.pack_builtin)
    pack == Pack.Ready -> stringResource(R.string.pack_ready)
    pack == Pack.Downloading -> stringResource(R.string.pack_progress)
    else -> stringResource(R.string.pack_missing)
}

@Composable
internal fun SmallIcon(icon: Int, label: String, onClick: () -> Unit) = Box(
    Modifier.size(52.dp).clip(Inner).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
    Alignment.Center,
) { Glyph(icon, null, LocalPalette.current.ink) }

@Composable
internal fun ConfirmDelete(onClick: () -> Unit) {
    val p = LocalPalette.current
    Pressable(
        onClick, p.ink, SmoothCorners(Corners.inside(Corners.InSheet, 8.dp)), Modifier.padding(horizontal = 8.dp).height(48.dp),
    ) { Text(stringResource(R.string.delete_confirm), Modifier.padding(horizontal = 14.dp), p.ground, style = Type.Label) }
}

// Geçmiş

@Composable
fun HistoryContent(turns: List<Turn>, onDelete: (Long) -> Unit, onClear: () -> Unit) = Column(Modifier.fillMaxWidth()) {
    val p = LocalPalette.current
    val context = LocalContext.current
    var asking by remember { mutableStateOf<Long?>(null) }
    var askingAll by remember { mutableStateOf(false) }

    Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 14.dp), Arrangement.spacedBy(4.dp)) {
        Heading(stringResource(R.string.history))
        Text(stringResource(if (turns.isEmpty()) R.string.history_empty else R.string.history_info), color = p.muted, style = Type.Body)
    }
    LazyColumn(
        Modifier.weight(1f, fill = false).padding(horizontal = Corners.SheetInset),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        turns.groupBy { dayOf(it.at) }.forEach { (_, day) ->
            item(key = "gün${day.first().id}") {
                Text(dayTitle(day.first().at), Modifier.padding(start = 4.dp, top = 10.dp, bottom = 2.dp).semantics { heading() }, p.muted, style = Type.Label)
            }
            items(day, key = { it.id }) { turn ->
                Row(
                    Modifier.animateItem().fillMaxWidth().clip(Inner).background(p.ground).padding(start = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(vertical = 12.dp), Arrangement.spacedBy(2.dp)) {
                        // İşaretten yazıya dökülen ve ona verilen cevap tek dildedir.
                        val spoken = turn.from == turn.to
                        val languages = if (spoken) stringResource(R.string.mode_sign) else "${turn.from.title} → ${turn.to.title}"
                        Text("${DateFormat.getTimeFormat(context).format(Date(turn.at))}, $languages", color = p.muted, style = Type.Label)
                        if (!spoken) Text(turn.source, color = p.muted, style = Type.Body)
                        Text(turn.translated, color = p.ink, style = Type.Button)
                    }
                    if (asking == turn.id) ConfirmDelete { asking = null; onDelete(turn.id) }
                    else SmallIcon(R.drawable.ic_delete, stringResource(R.string.delete)) { asking = turn.id }
                }
            }
        }
    }
    if (turns.isNotEmpty()) Row(
        Modifier.padding(Corners.SheetInset).navigationBarsPadding(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        if (askingAll) {
            Text(stringResource(R.string.history_clear_confirm), Modifier.weight(1f).padding(start = 4.dp), p.ink, style = Type.Label)
            Pressable({ askingAll = false }, p.ground, Inner, Modifier.height(52.dp)) {
                Text(stringResource(R.string.cancel), Modifier.padding(horizontal = 16.dp), p.ink, style = Type.Label)
            }
            Pressable({ askingAll = false; onClear() }, p.ink, Inner, Modifier.height(52.dp)) {
                Text(stringResource(R.string.delete), Modifier.padding(horizontal = 20.dp), p.ground, style = Type.Label)
            }
        } else RowButton(R.drawable.ic_delete, stringResource(R.string.history_clear)) { askingAll = true }
    } else Box(Modifier.navigationBarsPadding().height(24.dp))
}

private fun dayOf(at: Long): String = DateFormat.format("yyyy-MM-dd", at).toString()

@Composable
private fun dayTitle(at: Long): String = when {
    DateUtils.isToday(at) -> stringResource(R.string.today)
    DateUtils.isToday(at + DateUtils.DAY_IN_MILLIS) -> stringResource(R.string.yesterday)
    else -> DateFormat.getLongDateFormat(LocalContext.current).format(Date(at))
}
