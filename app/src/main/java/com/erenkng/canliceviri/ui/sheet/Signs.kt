package com.erenkng.canliceviri.ui.sheet

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.erenkng.canliceviri.R
import com.erenkng.canliceviri.ui.sign.SignState
import com.erenkng.canliceviri.ui.theme.Corners
import com.erenkng.canliceviri.ui.theme.LocalPalette
import com.erenkng.canliceviri.ui.theme.Type

class SignSheetActions(
    val useAsl: (Boolean) -> Unit = {},
    val teach: (String) -> Unit = {},
    val forget: (String) -> Unit = {},
)

/** Tanınan işaretler: hazır gelenler ve kullanıcının öğrettikleri. [ready], modelin bildiği işaret sayısı. */
@Composable
fun SignsContent(state: SignState, ready: Int, actions: SignSheetActions) = Column(Modifier.fillMaxWidth().imePadding()) {
    val p = LocalPalette.current
    var asking by remember { mutableStateOf<String?>(null) }

    Heading(stringResource(R.string.signs), Modifier.padding(horizontal = 20.dp).padding(bottom = 14.dp))
    LazyColumn(
        Modifier.weight(1f, fill = false).padding(horizontal = Corners.SheetInset),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (ready > 0) item("asl") {
            Toggle(stringResource(R.string.signs_asl), stringResource(R.string.signs_asl_info, ready), state.known > 0, actions.useAsl)
        }
        item("öğret") {
            Column(Modifier.padding(top = 6.dp), Arrangement.spacedBy(10.dp)) {
                Column(Modifier.padding(horizontal = 4.dp), Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.signs_mine), Modifier.semantics { heading() }, p.ink, style = Type.Button)
                    Text(stringResource(R.string.signs_mine_info), color = p.muted, style = Type.Label)
                }
                AddRow("", stringResource(R.string.signs_hint), stringResource(R.string.signs_teach), onAdd = actions.teach)
            }
        }
        items(state.taught, key = { it.meaning }) { sign ->
            Row(
                Modifier.animateItem().fillMaxWidth().clip(Inner).background(p.ground).heightIn(min = 60.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(sign.meaning, Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 12.dp), p.ink, style = Type.Button)
                if (asking == sign.meaning) ConfirmDelete { asking = null; actions.forget(sign.meaning) }
                else SmallIcon(R.drawable.ic_delete, stringResource(R.string.sign_forget, sign.meaning)) { asking = sign.meaning }
            }
        }
        item("alt") { Box(Modifier.navigationBarsPadding().height(4.dp)) }
    }
}
