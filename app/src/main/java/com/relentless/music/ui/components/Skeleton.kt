package com.relentless.music.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.relentless.music.ui.theme.Motion
import com.relentless.music.ui.theme.Radius
import com.relentless.music.ui.theme.Rl
import com.relentless.music.ui.theme.Space

/*
 * Loading, as the theme asks: grey-green blocks in the shape of the real content that breathe from surfaceAlt to
 * greenSoft. One shared animation drives every block on screen, so they pulse together. With "remove animations"
 * on they stay still.
 */

private val LocalShimmer = staticCompositionLocalOf<State<Float>> { mutableFloatStateOf(0f) }

/** Wrap a loading layout in this so all its [SkeletonBlock]s share one pulse. */
@Composable
fun SkeletonGroup(content: @Composable () -> Unit) {
    val reduce = Rl.reduceMotion
    val phase = if (reduce) {
        remember { mutableFloatStateOf(0f) }
    } else {
        rememberInfiniteTransition(label = "skeleton").animateFloat(
            initialValue = 0f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(900, easing = Motion.EaseOut), RepeatMode.Reverse),
            label = "skeletonPhase",
        )
    }
    CompositionLocalProvider(LocalShimmer provides phase, content = content)
}

@Composable
fun SkeletonBlock(modifier: Modifier, radius: Dp = Radius.xs) {
    val c = Rl.colors
    val phase = LocalShimmer.current
    // greenSoft is translucent in dark mode; lay it over the screen so the blend stays opaque.
    val from = c.surfaceAlt
    val to = c.greenSoft.compositeOver(c.bg)
    Box(
        modifier.drawBehind {
            drawRoundRect(lerp(from, to, phase.value), cornerRadius = CornerRadius(radius.toPx()))
        },
    )
}

/** Placeholder for one song row: cover, title line, artist line. */
@Composable
fun SongRowSkeleton() {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = Space.md, vertical = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SkeletonBlock(Modifier.size(48.dp), Radius.sm)
        Spacer(Modifier.width(Space.sm))
        Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            SkeletonBlock(Modifier.fillMaxWidth(0.6f).height(14.dp))
            SkeletonBlock(Modifier.fillMaxWidth(0.35f).height(12.dp))
        }
    }
}

/** Placeholder for a horizontal shelf of album / playlist cards. */
@Composable
fun ShelfSkeleton() {
    Column(Modifier.padding(vertical = Space.xs)) {
        SkeletonBlock(Modifier.padding(horizontal = Space.md).width(160.dp).height(19.dp))
        Spacer(Modifier.height(Space.sm))
        Row(Modifier.padding(horizontal = Space.md), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            repeat(3) {
                Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                    SkeletonBlock(Modifier.size(136.dp), Radius.md)
                    SkeletonBlock(Modifier.width(110.dp).height(14.dp))
                    SkeletonBlock(Modifier.width(70.dp).height(12.dp))
                }
            }
        }
    }
}
