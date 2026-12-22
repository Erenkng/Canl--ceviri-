package com.erenkng.canliceviri.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.erenkng.canliceviri.Language
import com.erenkng.canliceviri.Pack
import com.erenkng.canliceviri.R
import com.erenkng.canliceviri.ui.theme.Corners
import com.erenkng.canliceviri.ui.theme.LocalPalette
import com.erenkng.canliceviri.ui.theme.SmoothCorners
import com.erenkng.canliceviri.ui.theme.Type

@Composable
fun Glyph(@DrawableRes id: Int, description: String?, tint: Color, modifier: Modifier = Modifier, size: Dp = 24.dp) =
    Icon(painterResource(id), description, modifier.size(size), tint)

/** Basınca hafifçe içeri çöken yüzey. */
@Composable
fun Pressable(
    onClick: () -> Unit,
    color: Color,
    shape: Shape,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    longClickLabel: String? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.975f else 1f, spring(0.55f, 700f), label = "basma")
    val fill by animateColorAsState(color, label = "renk")
    Row(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(fill)
            .combinedClickable(
                interactionSource = touch,
                indication = ripple(),
                enabled = enabled,
                role = Role.Button,
                onLongClickLabel = longClickLabel,
                onLongClick = onLongClick,
                onClick = onClick,
            ),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/**
 * Panelin tabanını boydan boya kaplayan konuşma düğmesi. Paketi eksik dilde indirme düğmesine,
 * dinlerken ses dalgasına dönüşür. Sağdaki ok ve uzun basış dili değiştirir.
 */
@Composable
fun TalkButton(
    language: Language,
    label: String,
    pack: Pack,
    listening: Boolean,
    level: () -> Float,
    onTalk: () -> Unit,
    onDownload: () -> Unit,
    onPickLanguage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalPalette.current
    val haptics = LocalHapticFeedback.current
    val stop = stringResource(R.string.stop_listening)
    val pick = stringResource(R.string.change_language)
    val ready = pack == Pack.Ready
    val back = if (ready) p.action else p.ink
    val front = if (ready) p.onAction else p.ground

    Pressable(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            if (ready) onTalk() else if (pack == Pack.Missing) onDownload()
        },
        color = back,
        shape = SmoothCorners(Corners.InPanel),
        modifier = modifier.fillMaxWidth().heightIn(min = 60.dp).height(IntrinsicSize.Min)
            .then(if (listening) Modifier.semantics { contentDescription = stop } else Modifier),
        onLongClick = onPickLanguage,
        longClickLabel = pick,
    ) {
        Spacer(Modifier.width(52.dp))
        Row(
            Modifier.weight(1f).padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                listening -> {
                    Glyph(R.drawable.ic_stop, null, front)
                    Spacer(Modifier.width(14.dp))
                    VoiceBars(level, front, Modifier.width(112.dp).height(30.dp))
                }
                pack == Pack.Downloading -> {
                    CircularProgressIndicator(Modifier.size(22.dp), front, strokeWidth = 2.5.dp)
                    Spacer(Modifier.width(12.dp))
                    ButtonText(stringResource(R.string.pack_downloading, language.title), front)
                }
                pack == Pack.Missing -> {
                    Glyph(R.drawable.ic_download, null, front)
                    Spacer(Modifier.width(10.dp))
                    ButtonText(stringResource(R.string.pack_download, language.title), front)
                }
                else -> {
                    Glyph(R.drawable.ic_mic, null, front)
                    Spacer(Modifier.width(10.dp))
                    ButtonText(label, front)
                }
            }
        }
        Box(
            Modifier.width(52.dp).fillMaxHeight().heightIn(min = 60.dp)
                .combinedClickable(role = Role.Button, onClick = onPickLanguage)
                .semantics { contentDescription = "$pick, ${language.title}" },
            Alignment.Center,
        ) { if (!listening) Glyph(R.drawable.ic_chevron, null, front) }
    }
}

@Composable
fun ButtonText(text: String, color: Color, modifier: Modifier = Modifier) = Text(
    text, modifier, color, style = Type.Button, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
)

/** Logodaki dalga gibi ortadan iki yana açılan ses çubukları. */
@Composable
fun VoiceBars(level: () -> Float, color: Color, modifier: Modifier = Modifier) {
    val shown by animateFloatAsState(level(), spring(0.7f, 420f), label = "ses")
    Canvas(modifier.clearAndSetSemantics { }) {
        val count = 13
        val step = size.width / count
        val thick = step * 0.46f
        repeat(count) { i ->
            val away = kotlin.math.abs(i - count / 2) / (count / 2f)
            val shape = (1f - away * away * 0.8f) * (0.7f + 0.3f * kotlin.math.cos(i * 2.3f))
            val h = (thick + (size.height - thick) * shown.coerceIn(0f, 1f) * shape).coerceAtLeast(thick)
            drawRoundRect(
                color, Offset(i * step + (step - thick) / 2, (size.height - h) / 2), Size(thick, h), CornerRadius(thick / 2),
            )
        }
    }
}

/** Panel içindeki ikincil düğme. */
@Composable
fun QuietButton(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = LocalPalette.current.ground,
    ink: Color = LocalPalette.current.ink,
    turn: Float = 0f,
) {
    val p = LocalPalette.current
    Pressable(
        onClick, color, SmoothCorners(Corners.InPanel),
        modifier.height(60.dp).semantics { contentDescription = label }, enabled,
    ) { Glyph(icon, null, if (enabled) ink else p.muted.copy(alpha = 0.6f), Modifier.rotate(turn)) }
}
