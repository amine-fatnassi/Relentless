package com.relentless.music.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.relentless.music.R

// The bundled fonts are variable fonts (OFL); each weight is one instance of the same file.
@OptIn(ExperimentalTextApi::class)
private fun variable(res: Int, vararg weights: Int) = FontFamily(
    weights.map { w ->
        Font(res, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    },
)

val DisplayFont = variable(R.font.plus_jakarta_sans, 500, 600, 700, 800)
val BodyFont = variable(R.font.roboto, 400, 500, 700)
val MonoFont = variable(R.font.roboto_mono, 700)

/** The type scale from tokens.json. Letter spacing in px is converted to em of the font size. */
@Immutable
data class RelentlessType(
    val display: TextStyle = TextStyle(fontFamily = DisplayFont, fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.6 / 34).em),
    val headline: TextStyle = TextStyle(fontFamily = DisplayFont, fontSize = 26.sp, lineHeight = 31.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5 / 26).em),
    val title: TextStyle = TextStyle(fontFamily = DisplayFont, fontSize = 19.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold),
    val titleSm: TextStyle = TextStyle(fontFamily = DisplayFont, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold),
    val body: TextStyle = TextStyle(fontFamily = BodyFont, fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Normal),
    val bodySm: TextStyle = TextStyle(fontFamily = BodyFont, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
    val label: TextStyle = TextStyle(fontFamily = DisplayFont, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
    val caption: TextStyle = TextStyle(fontFamily = BodyFont, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    val number: TextStyle = TextStyle(fontFamily = MonoFont, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold),
)

val LocalRelentlessType = staticCompositionLocalOf { RelentlessType() }
