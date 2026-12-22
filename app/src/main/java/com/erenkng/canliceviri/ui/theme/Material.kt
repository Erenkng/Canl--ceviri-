package com.erenkng.canliceviri.ui.theme

import androidx.annotation.DrawableRes
import androidx.annotation.StyleRes
import androidx.compose.ui.graphics.Color
import com.erenkng.canliceviri.R
import com.erenkng.canliceviri.data.ThemeChoice

/**
 * @param ground en arkadaki yüzey
 * @param panel senin yarın
 * @param other karşındakinin yarısı ve çubuk
 * @param action konuşma düğmesi ve senin sözlerin
 * @param fleck dokunun rengi
 */
data class Palette(
    val ground: Color,
    val panel: Color,
    val other: Color,
    val ink: Color,
    val muted: Color,
    val action: Color,
    val onAction: Color,
    val fleck: Color,
    val dark: Boolean,
)

private fun palette(dark: Boolean, vararg c: Long): Palette {
    val (ground, panel, other, ink, muted) = c.map { Color(0xFF000000 or it) }
    return Palette(ground, panel, other, ink, muted, Color(0xFF000000 or c[5]), Color(0xFF000000 or c[6]), Color(0xFF000000 or c[7]), dark)
}

/** Dört organik malzeme. [glow] kenar ışığının beş rengidir. */
enum class Material(
    val title: String,
    @DrawableRes val texture: Int,
    val light: Palette,
    val dark: Palette,
    val glow: List<Color>,
) {
    Yosun(
        "Yosun ve sis", R.drawable.doku_yosun,
        palette(false, 0xDDE3DC, 0xEFF3EE, 0xCBD5CB, 0x17221B, 0x46564B, 0x2F5A3C, 0xF0F8E8, 0x2F5A3C),
        palette(true, 0x0E1511, 0x19231C, 0x131B16, 0xE6EFE5, 0x9DB0A1, 0xB5CF72, 0x16210C, 0x8FB58A),
        glow(0xB7D26A, 0x4F9A62, 0x1F6A55, 0xDDEBA6, 0x79B7A4),
    ),
    Kil(
        "Kil ve kehribar", R.drawable.doku_kil,
        palette(false, 0xE6DFD6, 0xF4F0EA, 0xD8CDC0, 0x2A1D15, 0x5E4B39, 0x8A3B1C, 0xFFF3E4, 0x6B4630),
        palette(true, 0x17110D, 0x261D17, 0x1D1511, 0xF5EADD, 0xB8A391, 0xF0A63C, 0x2A1606, 0xD9A06B),
        glow(0xF2A93B, 0xE0662A, 0xA8421D, 0xF7CE86, 0xC98B5B),
    ),
    Sedef(
        "Sedef ve deniz", R.drawable.doku_sedef,
        palette(false, 0xE4E8EA, 0xF6F8F8, 0xD3DCE0, 0x13262E, 0x465C66, 0x0F6673, 0xF1FCFB, 0x2D7F8C),
        palette(true, 0x0B161B, 0x15242B, 0x0F1C22, 0xE9F4F5, 0x98B0B7, 0x8FE0D6, 0x06282A, 0x8CC9CF),
        glow(0xF59C86, 0x6FD6CC, 0x8FA6EE, 0xFFD9A8, 0x2FA3B0),
    ),
    GeceTasi(
        "Gece taşı", R.drawable.doku_gece_tasi,
        palette(false, 0xD9DADC, 0xEEEFF0, 0xC5C7CA, 0x15171A, 0x44484E, 0x1C1F24, 0xF2C29B, 0x5A4636),
        palette(true, 0x08090B, 0x15171B, 0x0F1114, 0xF0EEEB, 0xA1A4AA, 0xDB8D57, 0x1E0E04, 0xDB8D57),
        glow(0xD67A3E, 0xF0B083, 0x7E3E1E, 0x5F8F8C, 0xB9572A),
    ),
    ;

    fun palette(dark: Boolean) = if (dark) this.dark else light

    /** Uygulama başlamadan önce telefonun çizdiği açılış ekranının teması. */
    @StyleRes
    fun launch(theme: ThemeChoice) = when (this) {
        Yosun -> theme.pick(R.style.Acilis_Yosun, R.style.Acilis_Yosun_Acik, R.style.Acilis_Yosun_Koyu)
        Kil -> theme.pick(R.style.Acilis_Kil, R.style.Acilis_Kil_Acik, R.style.Acilis_Kil_Koyu)
        Sedef -> theme.pick(R.style.Acilis_Sedef, R.style.Acilis_Sedef_Acik, R.style.Acilis_Sedef_Koyu)
        GeceTasi -> theme.pick(R.style.Acilis_GeceTasi, R.style.Acilis_GeceTasi_Acik, R.style.Acilis_GeceTasi_Koyu)
    }
}

private fun ThemeChoice.pick(system: Int, light: Int, dark: Int) = when (this) {
    ThemeChoice.System -> system
    ThemeChoice.Light -> light
    ThemeChoice.Dark -> dark
}

private fun glow(vararg c: Long) = c.map { Color(0xFF000000 or it) }
