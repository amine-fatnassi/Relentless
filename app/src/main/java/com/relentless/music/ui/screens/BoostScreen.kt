package com.relentless.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.relentless.music.AppGraph
import com.relentless.music.R
import com.relentless.music.playback.Boost
import com.relentless.music.ui.components.Chip
import com.relentless.music.ui.theme.Rl
import com.relentless.music.ui.theme.Space
import java.util.Locale
import kotlin.math.roundToInt

/** The volume booster: one slider from 100% to 200%, with a safe zone and warnings past it. */
@Composable
fun BoostScreen() {
    val c = Rl.colors
    val boost = AppGraph.settings.state.collectAsState().value.boost
    val playing = AppGraph.player.state.collectAsState().value.isPlaying
    val unlocked by Boost.unlocked.collectAsState()
    val supported by Boost.supported.collectAsState()
    var asking by remember { mutableStateOf(false) }

    val zone = when {
        boost > Boost.HIGH -> c.red
        boost > Boost.SAFE -> c.amber
        else -> c.greenDeep
    }
    fun choose(v: Int) {
        if (v > Boost.SAFE && !unlocked) asking = true
        Boost.set(v)
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.md).padding(bottom = Space.xl)) {
        Text(stringResource(R.string.boost_title), style = Rl.type.headline, color = c.ink, modifier = Modifier.padding(top = Space.md))

        val active = supported && boost > 0 && playing
        Text(
            stringResource(
                when {
                    !supported -> R.string.boost_unsupported
                    boost == 0 -> R.string.boost_off
                    playing -> R.string.boost_active
                    else -> R.string.boost_ready
                },
            ),
            style = Rl.type.label, color = if (active) c.greenText else c.inkMuted,
            modifier = Modifier.padding(top = Space.xs).background(if (active) c.greenSoft else c.surfaceAlt, RoundedCornerShape(50))
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )

        Column(Modifier.fillMaxWidth().padding(top = Space.xl), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${100 + boost}%", style = Rl.type.display, color = zone)
            Text(
                String.format(Locale.US, "+%.1f dB \u00b7 ", Boost.gainMb(boost) / 100f) + stringResource(
                    when {
                        boost > Boost.HIGH -> R.string.boost_zone_danger
                        boost > Boost.SAFE -> R.string.boost_zone_caution
                        else -> R.string.boost_zone_safe
                    },
                ),
                style = Rl.type.bodySm, color = c.inkMuted,
            )
        }
        Slider(
            value = boost.toFloat(), onValueChange = { choose((it / 5).roundToInt() * 5) }, enabled = supported,
            valueRange = 0f..Boost.MAX.toFloat(), modifier = Modifier.padding(top = Space.sm),
            colors = SliderDefaults.colors(thumbColor = zone, activeTrackColor = zone, inactiveTrackColor = c.surfaceAlt),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("100%", style = Rl.type.bodySm, color = c.inkMuted)
            Text(stringResource(R.string.boost_safe_up_to, 100 + Boost.SAFE), style = Rl.type.bodySm, color = c.greenText)
            Text("200%", style = Rl.type.bodySm, color = c.inkMuted)
        }
        Row(Modifier.padding(top = Space.md), horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
            Chip(stringResource(R.string.boost_chip_off), boost == 0) { choose(0) }
            Chip("120%", boost == 20) { choose(20) }
            Chip("${100 + Boost.SAFE}%", boost == Boost.SAFE) { choose(Boost.SAFE) }
        }

        if (boost > Boost.SAFE) Text(
            stringResource(if (boost > Boost.HIGH) R.string.boost_warn_danger else R.string.boost_warn_caution),
            style = Rl.type.bodySm, color = if (boost > Boost.HIGH) c.red else c.ink,
            modifier = Modifier.padding(top = Space.md).fillMaxWidth()
                .background(if (boost > Boost.HIGH) c.redSoft else c.amberSoft, RoundedCornerShape(14.dp)).padding(Space.sm),
        )
        Text(stringResource(R.string.boost_tips), style = Rl.type.bodySm, color = c.inkMuted, modifier = Modifier.padding(top = Space.lg))
    }

    if (asking) AlertDialog(
        onDismissRequest = { asking = false },
        containerColor = c.bg,
        title = { Text(stringResource(R.string.boost_risk_title), style = Rl.type.title, color = c.ink) },
        text = { Text(stringResource(R.string.boost_risk_body, 100 + Boost.SAFE), style = Rl.type.body, color = c.ink) },
        confirmButton = {
            TextButton(onClick = { Boost.unlocked.value = true; asking = false }) {
                Text(stringResource(R.string.boost_risk_accept), style = Rl.type.label, color = c.red)
            }
        },
        dismissButton = {
            TextButton(onClick = { asking = false }) { Text(stringResource(R.string.boost_risk_cancel), style = Rl.type.label, color = c.greenDeep) }
        },
    )
}
