package com.erenkng.canliceviri.ui.sheet

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.dp
import com.erenkng.canliceviri.Conversation
import com.erenkng.canliceviri.Language
import com.erenkng.canliceviri.Pack
import com.erenkng.canliceviri.Phrase
import com.erenkng.canliceviri.R
import com.erenkng.canliceviri.ui.Glyph
import com.erenkng.canliceviri.ui.Pressable
import com.erenkng.canliceviri.ui.theme.Corners
import com.erenkng.canliceviri.ui.theme.LocalPalette
import com.erenkng.canliceviri.ui.theme.SmoothCorners
import com.erenkng.canliceviri.ui.theme.Type

class PhraseActions(
    val say: (Phrase) -> Unit = {},
    val add: (String) -> Unit = {},
    val delete: (Long) -> Unit = {},
    val pickLanguage: () -> Unit = {},
    val download: (Language) -> Unit = {},
)

/** Dokununca karşındakinin dilinde bütün ekranda açılan ve okunan kayıtlı cümleler. */
@Composable
fun PhrasesContent(phrases: List<Phrase>, state: Conversation, actions: PhraseActions) = Column(Modifier.fillMaxWidth().imePadding()) {
    val p = LocalPalette.current
    var asking by remember { mutableStateOf<Long?>(null) }

    Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 14.dp), Arrangement.spacedBy(4.dp)) {
        Heading(stringResource(R.string.phrases))
        Text(stringResource(R.string.phrases_info), color = p.muted, style = Type.Body)
    }
    LazyColumn(
        Modifier.weight(1f, fill = false).padding(horizontal = Corners.SheetInset),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item("dil") {
            LanguageTile(stringResource(R.string.language_theirs), state.theirs, Modifier.fillMaxWidth(), chevron = true, onClick = actions.pickLanguage)
        }
        state.missingPhrasePack?.let { missing ->
            item("paket") {
                val loading = state.pack(missing) == Pack.Downloading
                RowButton(R.drawable.ic_download, stringResource(if (loading) R.string.pack_downloading else R.string.pack_download, missing.title)) {
                    actions.download(missing)
                }
            }
        }
        // Çevir bölümünde yazılı bir şey varsa kaydetmesi tek dokunuş olsun.
        item("ekle") { AddRow(state.draft.trim(), stringResource(R.string.phrase_hint), stringResource(R.string.phrase_add), actions.add) }
        items(phrases, key = { it.id }) { phrase ->
            val to = state.phraseTarget(phrase.from)
            val translated = phrase.translations[to]
            Row(
                Modifier.animateItem().fillMaxWidth().clip(Inner).background(p.ground),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Pressable({ actions.say(phrase) }, p.ground, Inner, Modifier.weight(1f).heightIn(min = 64.dp)) {
                    Column(Modifier.weight(1f).padding(start = 16.dp, top = 12.dp, bottom = 12.dp), Arrangement.spacedBy(2.dp)) {
                        Text(phrase.text, color = p.ink, style = Type.Button)
                        if (translated != null) Text(translated, color = p.muted, style = Type.Body.copy(localeList = LocaleList(to.tag)))
                    }
                }
                if (asking == phrase.id) ConfirmDelete { asking = null; actions.delete(phrase.id) }
                else SmallIcon(R.drawable.ic_delete, stringResource(R.string.delete)) { asking = phrase.id }
            }
        }
        item("alt") { Box(Modifier.navigationBarsPadding().height(4.dp)) }
    }
}

/** Listeye yeni bir şey ekleyen yazı satırı. */
@Composable
internal fun AddRow(start: String, hint: String, label: String, onAdd: (String) -> Unit) {
    val p = LocalPalette.current
    var text by rememberSaveable { mutableStateOf(start) }
    val ready = text.isNotBlank()
    val add = {
        if (ready) onAdd(text)
        text = ""
    }
    Row(
        Modifier.fillMaxWidth().clip(Inner).background(p.ground).padding(Gap),
        verticalAlignment = Alignment.Bottom,
    ) {
        BasicTextField(
            text,
            { text = it },
            Modifier.weight(1f).align(Alignment.CenterVertically).padding(horizontal = 16.dp - Gap, vertical = 8.dp)
                .semantics { contentDescription = hint },
            textStyle = Type.Button.copy(color = p.ink),
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions { add() },
            maxLines = 4,
            cursorBrush = SolidColor(p.action),
            decorationBox = { field ->
                Box {
                    if (text.isEmpty()) Text(hint, color = p.muted, style = Type.Button)
                    field()
                }
            },
        )
        Pressable(
            add, if (ready) p.action else p.panel, SmoothCorners(Corners.inside(Corners.InSheet, Gap)),
            Modifier.size(52.dp).semantics { contentDescription = label }, enabled = ready,
        ) { Glyph(R.drawable.ic_add, null, if (ready) p.onAction else p.muted) }
    }
}

private val Gap = 6.dp
