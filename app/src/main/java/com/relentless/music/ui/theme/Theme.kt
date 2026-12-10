package com.relentless.music.ui.theme

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.lerp
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** Spacing, radii, sizes and motion from tokens.json. */
object Space { val xxs = 4.dp; val xs = 8.dp; val sm = 12.dp; val md = 16.dp; val lg = 24.dp; val xl = 32.dp; val xxl = 48.dp }
object Radius { val xs = 6.dp; val sm = 10.dp; val ctl = 12.dp; val md = 18.dp; val lg = 24.dp }
object Size { val control = 40.dp; val field = 46.dp; val target = 44.dp; val header = 64.dp; val tabBar = 64.dp }
object Motion {
    val EaseOut = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
    const val FAST = 120
    const val BASE = 200
    const val SLOW = 320
}

/** True when the user turned animations off ("remove animations"): use fades, no pulses or shimmer. */
val LocalReduceMotion = staticCompositionLocalOf { false }

/** Short access to the theme: `Rl.colors.green`, `Rl.type.title`, `Rl.reduceMotion`. */
object Rl {
    val colors: RelentlessColors @Composable @ReadOnlyComposable get() = LocalRelentlessColors.current
    val type: RelentlessType @Composable @ReadOnlyComposable get() = LocalRelentlessType.current
    val reduceMotion: Boolean @Composable @ReadOnlyComposable get() = LocalReduceMotion.current
}

@Composable
fun RelentlessTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    // Switching light/dark cross-fades every colour instead of jumping (the screen isn't rebuilt either: the activity
    // handles the night-mode change itself).
    val t by androidx.compose.animation.core.animateFloatAsState(
        if (darkTheme) 1f else 0f, androidx.compose.animation.core.tween(400), label = "theme",
    )
    val c = remember(t, darkTheme) { if (t == 0f) LightColors else if (t == 1f) DarkColors else blend(LightColors, DarkColors, t, darkTheme) }
    val type = remember { RelentlessType() }
    val context = LocalContext.current
    val reduceMotion = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }

    // Material components read this scheme, so stock widgets follow the kit too. No dynamic colour (it would
    // replace the theme), text on green is ink (never white), and the tint is the surface itself so raised
    // surfaces don't get washed green.
    val base = if (darkTheme) darkColorScheme() else lightColorScheme()
    val scheme = base.copy(
        primary = c.green, onPrimary = c.onGreen,
        primaryContainer = c.greenSoft, onPrimaryContainer = c.greenText,
        secondary = c.greenDeep, onSecondary = c.onGreen,
        secondaryContainer = c.greenSoft, onSecondaryContainer = c.greenText,
        tertiary = c.greenDeep, onTertiary = c.onGreen,
        background = c.bg, onBackground = c.ink,
        surface = c.bg, onSurface = c.ink,
        surfaceVariant = c.surfaceAlt, onSurfaceVariant = c.inkMuted,
        surfaceTint = c.bg,
        surfaceContainerLowest = c.bg, surfaceContainerLow = c.surface, surfaceContainer = c.surface,
        surfaceContainerHigh = c.surface, surfaceContainerHighest = c.surfaceAlt,
        surfaceBright = c.bg, surfaceDim = c.surfaceAlt,
        inverseSurface = c.ink, inverseOnSurface = c.bg, inversePrimary = c.greenDeep,
        outline = c.borderStrong, outlineVariant = c.borderSubtle,
        error = c.red, onError = if (darkTheme) c.onGreen else c.bg,
        errorContainer = c.redSoft, onErrorContainer = c.red,
        scrim = c.overlay,
    )
    val typography = Typography(
        displaySmall = type.display, headlineMedium = type.headline, headlineSmall = type.headline,
        titleLarge = type.title, titleMedium = type.titleSm, titleSmall = type.titleSm,
        bodyLarge = type.body, bodyMedium = type.bodySm, bodySmall = type.caption,
        labelLarge = type.label, labelMedium = type.label, labelSmall = type.caption,
    )
    val shapes = Shapes(
        extraSmall = RoundedCornerShape(Radius.xs), small = RoundedCornerShape(Radius.sm),
        medium = RoundedCornerShape(Radius.ctl), large = RoundedCornerShape(Radius.md),
        extraLarge = RoundedCornerShape(Radius.lg),
    )

    CompositionLocalProvider(
        LocalRelentlessColors provides c,
        LocalRelentlessType provides type,
        LocalReduceMotion provides reduceMotion,
    ) {
        MaterialTheme(colorScheme = scheme, typography = typography, shapes = shapes, content = content)
    }
}

/** Every colour of [a] moved [t] of the way to [b]. */
private fun blend(a: RelentlessColors, b: RelentlessColors, t: Float, dark: Boolean) = RelentlessColors(
    bg = lerp(a.bg, b.bg, t), surface = lerp(a.surface, b.surface, t), surfaceAlt = lerp(a.surfaceAlt, b.surfaceAlt, t),
    green = lerp(a.green, b.green, t), greenPressed = lerp(a.greenPressed, b.greenPressed, t), greenDeep = lerp(a.greenDeep, b.greenDeep, t),
    greenText = lerp(a.greenText, b.greenText, t), greenSoft = lerp(a.greenSoft, b.greenSoft, t), greenBorder = lerp(a.greenBorder, b.greenBorder, t),
    ink = lerp(a.ink, b.ink, t), inkMuted = lerp(a.inkMuted, b.inkMuted, t), onGreen = lerp(a.onGreen, b.onGreen, t),
    border = lerp(a.border, b.border, t), borderSubtle = lerp(a.borderSubtle, b.borderSubtle, t), borderStrong = lerp(a.borderStrong, b.borderStrong, t),
    sun = lerp(a.sun, b.sun, t), sunSoft = lerp(a.sunSoft, b.sunSoft, t), sunText = lerp(a.sunText, b.sunText, t),
    amber = lerp(a.amber, b.amber, t), amberSoft = lerp(a.amberSoft, b.amberSoft, t),
    red = lerp(a.red, b.red, t), redSoft = lerp(a.redSoft, b.redSoft, t), overlay = lerp(a.overlay, b.overlay, t),
    isDark = dark,
)
