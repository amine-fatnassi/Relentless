package com.relentless.music.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.relentless.music.R
import com.relentless.music.ui.theme.Motion
import com.relentless.music.ui.theme.Rl
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private const val BARS = 56
/** The splash icon is 288dp with an 80dp-radius disc at its centre: the loader draws the same, so nothing jumps. */
private const val ICON = 288f
private const val DISC = 80f
/** The mark's scale on the splash (its 256 grid inside the 288dp icon). */
private const val MARK = 0.48f

/**
 * The launch screen after the system splash: the logo's disc, a ring of equalizer bars around it moving like live
 * music, notes drifting off it, and the motto underneath. When [ready] (or after 3 s at most) the ring settles and
 * everything fades into the app. With animations off it only fades.
 */
@Composable
fun LaunchLoader(ready: Boolean, onDone: () -> Unit) {
    val c = Rl.colors
    val reduce = Rl.reduceMotion
    var t by remember { mutableFloatStateOf(0f) }
    val ring = remember { Animatable(0f) }
    val motto = remember { Animatable(0f) }
    val alpha = remember { Animatable(1f) }
    var running by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        launch { motto.animateTo(1f, tween(500, delayMillis = 150, easing = Motion.EaseOut)) }
        if (reduce) return@LaunchedEffect
        launch { ring.animateTo(1f, tween(450, easing = Motion.EaseOut)) }
        val start = withFrameMillis { it }
        while (isActive && running) withFrameMillis { t = (it - start) / 1000f }
    }
    val readyNow by rememberUpdatedState(ready)
    LaunchedEffect(Unit) {
        // Long enough to be seen; it waits for Home (loading since the app opened) up to 3 s, then Home's own
        // placeholders take over.
        delay(700)
        withTimeoutOrNull(2_300) { snapshotFlow { readyNow }.first { it } }
        ring.animateTo(0f, tween(Motion.SLOW, easing = Motion.EaseOut))
        running = false
        alpha.animateTo(0f, tween(Motion.BASE, easing = Motion.EaseOut))
        onDone()
    }

    // A beat a little over 2 a second: the disc swells on it and the bars jump with it.
    val beat = (1f - ((t * 2.1f) % 1f)).let { it * it * it }
    val swell = 1f + 0.035f * beat * ring.value
    Box(Modifier.fillMaxSize().alpha(alpha.value).background(c.bg), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(ICON.dp)) {
            val u = size.width / ICON
            val centre = Offset(size.width / 2, size.height / 2)
            drawRing(t, beat, ring.value, u, centre, c.green)
            if (ring.value > 0f) drawNotes(t, ring.value, u, centre, c.green)
            drawCircle(c.green, radius = DISC * u * swell, center = centre)
        }
        // Same size and place as the splash's mark.
        Image(painterResource(R.drawable.ic_logo_mark), null, Modifier.size((256 * MARK).dp).scale(swell))
        Text(
            stringResource(R.string.motto), style = Rl.type.titleSm, color = c.inkMuted,
            modifier = Modifier.offset(y = 150.dp).alpha(motto.value),
        )
    }
}

/** Bars standing out of the disc all round, each a frequency band: a slow swell, a fast flutter, and the beat. */
private fun DrawScope.drawRing(t: Float, beat: Float, on: Float, u: Float, centre: Offset, color: Color) {
    if (on <= 0f) return
    val inner = (DISC + 8f) * u
    val w = 4.2f * u
    for (i in 0 until BARS) {
        val band = i.toFloat() / BARS
        val level = 0.35f * abs(sin(t * 1.7f + band * 9f)) + 0.3f * abs(sin(t * 5.3f + i * 1.3f)) +
            0.35f * beat * abs(cos(band * 2f * PI.toFloat() * 3f))
        val len = (4f + 34f * level) * u * on
        rotate(i * 360f / BARS, centre) {
            drawLine(color.copy(alpha = 0.5f + 0.5f * level), Offset(centre.x, centre.y - inner), Offset(centre.x, centre.y - inner - len), w, StrokeCap.Round)
        }
    }
}

/** Notes that rise off the ring, sway and fade; each comes round again on its own cycle. */
private fun DrawScope.drawNotes(t: Float, on: Float, u: Float, centre: Offset, color: Color) {
    repeat(6) { i ->
        val cycle = 1.9f + i * 0.23f
        val p = ((t + i * 0.61f) % cycle) / cycle
        val angle = (-90f + (i - 2.5f) * 34f) * PI.toFloat() / 180f
        val dist = (DISC + 34f + 70f * p) * u
        val x = centre.x + cos(angle) * dist + sin(p * 6f + i) * 6f * u
        val y = centre.y + sin(angle) * dist - 26f * p * u
        val fade = (if (p < 0.2f) p / 0.2f else 1f - (p - 0.2f) / 0.8f) * on
        drawNote(Offset(x, y), (9f + (i % 3) * 2f) * u, color.copy(alpha = fade.coerceIn(0f, 1f)), double = i % 2 == 1)
    }
}

/** A note (or two beamed): oval heads, stems, and a flag or a beam. */
private fun DrawScope.drawNote(at: Offset, s: Float, color: Color, double: Boolean) {
    val stemH = s * 2.6f
    val gap = s * 1.6f
    val heads = if (double) listOf(at.copy(x = at.x - gap / 2), at.copy(x = at.x + gap / 2)) else listOf(at)
    heads.forEach { h ->
        rotate(-20f, h) { drawOval(color, Offset(h.x - s * 0.62f, h.y - s * 0.45f), Size(s * 1.24f, s * 0.9f)) }
        drawLine(color, Offset(h.x + s * 0.55f, h.y), Offset(h.x + s * 0.55f, h.y - stemH), s * 0.2f, StrokeCap.Round)
    }
    if (double) {
        drawLine(color, Offset(heads[0].x + s * 0.55f, heads[0].y - stemH), Offset(heads[1].x + s * 0.55f, heads[1].y - stemH), s * 0.42f, StrokeCap.Butt)
    } else {
        val top = Offset(at.x + s * 0.55f, at.y - stemH)
        val flag = Path().apply {
            moveTo(top.x, top.y)
            cubicTo(top.x + s * 0.2f, top.y + s * 0.7f, top.x + s * 1.1f, top.y + s * 0.6f, top.x + s * 0.8f, top.y + s * 1.5f)
        }
        drawPath(flag, color, style = Stroke(s * 0.22f, cap = StrokeCap.Round))
    }
}
