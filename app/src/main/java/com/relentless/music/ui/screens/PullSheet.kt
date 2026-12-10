package com.relentless.music.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * A sheet pulled up from the bottom: [y] is how far down it is ([height] closed, 0 open). It stays under the finger,
 * and on release carries on at the finger's speed. [flick] is the speed (px/s) from which direction alone decides.
 */
class PullSheet(private val height: Float, private val flick: Float, private val scope: CoroutineScope) {
    var y by mutableFloatStateOf(height)
        private set
    /** Where it is, or is heading. */
    var open by mutableStateOf(false)
        private set
    private var settling: Job? = null

    var moving by mutableStateOf(false)
        private set

    /** Holds it where it is: a finger caught it. */
    fun stop() { settling?.cancel(); moving = false }

    /** Moves with the finger; returns how much of [dy] it used. */
    fun drag(dy: Float): Float {
        stop()
        val before = y
        y = (y + dy).coerceIn(0f, height)
        return y - before
    }

    fun settle(open: Boolean, velocity: Float = 0f) {
        this.open = open
        stop()
        moving = true
        settling = scope.launch {
            animate(y, if (open) 0f else height, velocity, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow)) { v, _ ->
                y = v.coerceIn(0f, height)
            }
            moving = false
        }
    }

    /** A flick goes its way; a slower drag changes over once it has covered a quarter of the way. */
    fun release(velocity: Float) = settle(
        if (kotlin.math.abs(velocity) > flick) velocity < 0 else y < height * (if (open) 0.25f else 0.75f),
        velocity,
    )

    /** Lets a list inside the sheet pull it down: dragging down at the list's top moves the sheet. */
    val fromList = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
            // Already part way down: dragging back up moves the sheet before the list.
            if (source == NestedScrollSource.UserInput && available.y < 0 && y > 0f) Offset(0f, drag(available.y)) else Offset.Zero

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
            if (source == NestedScrollSource.UserInput && available.y > 0) Offset(0f, drag(available.y)) else Offset.Zero

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (y <= 0f) return Velocity.Zero
            release(available.y)
            return available
        }
    }
}
