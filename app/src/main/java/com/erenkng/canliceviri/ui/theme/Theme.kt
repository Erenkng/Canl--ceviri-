package com.erenkng.canliceviri.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.erenkng.canliceviri.R
import com.erenkng.canliceviri.data.ThemeChoice

val LocalPalette = staticCompositionLocalOf { Material.Yosun.light }
val LocalMaterial = staticCompositionLocalOf { Material.Yosun }

private val Geologica = FontFamily(
    listOf(400, 500, 600).map { w ->
        Font(R.font.geologica, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    },
)

object Type {
    // Yön, yazının kendisinden bulunur: Arapça ve Farsça sağdan başlar.
    private fun style(size: TextUnit, line: TextUnit, weight: Int = 400) = TextStyle(
        fontFamily = Geologica,
        fontSize = size,
        lineHeight = line,
        fontWeight = FontWeight(weight),
        textDirection = TextDirection.Content,
        letterSpacing = if (size.value >= 22) (-0.01).em else 0.em,
    )

    val Label = style(14.sp, 18.sp, 500)
    val Body = style(16.sp, 22.sp)
    val Button = style(17.sp, 22.sp, 500)
    val Bubble = style(17.sp, 23.sp)
    val BubbleLatest = style(21.sp, 27.sp, 500)
    val Caption = style(28.sp, 34.sp, 500)
    val Title = style(26.sp, 31.sp, 600)
    val Hello = style(60.sp, 66.sp, 600).copy(letterSpacing = (-0.02).em)
}

@Composable
fun CeviriTheme(material: Material, theme: ThemeChoice, content: @Composable () -> Unit) {
    val dark = when (theme) {
        ThemeChoice.System -> isSystemInDarkTheme()
        ThemeChoice.Light -> false
        ThemeChoice.Dark -> true
    }
    val p = material.palette(dark)
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = p.action, onPrimary = p.onAction,
        surface = p.panel, onSurface = p.ink, onSurfaceVariant = p.muted,
        surfaceContainerLow = p.panel, background = p.ground, onBackground = p.ink,
    )
    CompositionLocalProvider(LocalPalette provides p, LocalMaterial provides material) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
