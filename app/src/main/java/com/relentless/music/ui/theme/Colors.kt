package com.relentless.music.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Every colour role from theme-kit/tokens.json. Use these through [Rl.colors]; never hard-code colours. */
@Immutable
data class RelentlessColors(
    val bg: Color,
    val surface: Color,
    val surfaceAlt: Color,
    val green: Color,
    val greenPressed: Color,
    val greenDeep: Color,
    val greenText: Color,
    val greenSoft: Color,
    val greenBorder: Color,
    val ink: Color,
    val inkMuted: Color,
    val onGreen: Color,
    val border: Color,
    val borderSubtle: Color,
    val borderStrong: Color,
    val sun: Color,
    val sunSoft: Color,
    val sunText: Color,
    val amber: Color,
    val amberSoft: Color,
    val red: Color,
    val redSoft: Color,
    val overlay: Color,
    val isDark: Boolean,
)

/** rgba(r, g, b, a) from the tokens. */
private fun rgba(r: Int, g: Int, b: Int, a: Float) = Color(r, g, b, (a * 255).toInt())

val LightColors = RelentlessColors(
    bg = Color(0xFFFFFFFF),
    surface = Color(0xFFF6FBF8),
    surfaceAlt = Color(0xFFEAF8F0),
    green = Color(0xFF3DDC84),
    greenPressed = Color(0xFF32CC77),
    greenDeep = Color(0xFF1FA85F),
    greenText = Color(0xFF0E7C44),
    greenSoft = Color(0xFFEAF8F0),
    greenBorder = rgba(61, 220, 132, 0.45f),
    ink = Color(0xFF073042),
    inkMuted = Color(0xFF4B6572),
    onGreen = Color(0xFF073042),
    border = Color(0xFFCBDED3),
    borderSubtle = Color(0xFFDDE9E2),
    borderStrong = Color(0xFFA7BFB2),
    sun = Color(0xFFFFD54A),
    sunSoft = Color(0xFFFFF6D6),
    sunText = Color(0xFF8A5A00),
    amber = Color(0xFFF5B724),
    amberSoft = rgba(245, 183, 36, 0.14f),
    red = Color(0xFFDC2626),
    redSoft = rgba(220, 38, 38, 0.10f),
    overlay = rgba(7, 48, 66, 0.45f),
    isDark = false,
)

val DarkColors = RelentlessColors(
    bg = Color(0xFF0E1C23),
    surface = Color(0xFF13252E),
    surfaceAlt = Color(0xFF1A2F39),
    green = Color(0xFF3DDC84),
    greenPressed = Color(0xFF34C97A),
    greenDeep = Color(0xFF34C97A),
    greenText = Color(0xFF3DDC84),
    greenSoft = rgba(61, 220, 132, 0.12f),
    greenBorder = rgba(61, 220, 132, 0.36f),
    ink = Color(0xFFE9F0F2),
    inkMuted = Color(0xFFA6B8C0),
    onGreen = Color(0xFF073042),
    border = Color(0xFF3A5562),
    borderSubtle = Color(0xFF2A414C),
    borderStrong = Color(0xFF5F7D8A),
    sun = Color(0xFFFFD54A),
    sunSoft = rgba(255, 213, 74, 0.12f),
    sunText = Color(0xFFFFD54A),
    amber = Color(0xFFF5B724),
    amberSoft = rgba(245, 183, 36, 0.14f),
    red = Color(0xFFF87171),
    redSoft = rgba(248, 113, 113, 0.14f),
    overlay = rgba(0, 0, 0, 0.55f),
    isDark = true,
)

val LocalRelentlessColors = androidx.compose.runtime.compositionLocalOf { LightColors }
