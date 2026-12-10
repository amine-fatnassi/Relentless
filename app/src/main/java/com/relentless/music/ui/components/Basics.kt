package com.relentless.music.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.relentless.music.ui.theme.Motion
import com.relentless.music.ui.theme.Rl
import com.relentless.music.ui.theme.Size
import com.relentless.music.ui.theme.Space

/** Primary button: green pill, ink label. Pressed: greenPressed and 0.98 scale. Disabled: 45% opacity. */
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val c = Rl.colors
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed && !Rl.reduceMotion) 0.98f else 1f, tween(Motion.FAST, easing = Motion.EaseOut), label = "press",
    )
    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .alpha(if (enabled) 1f else 0.45f)
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(if (pressed) c.greenPressed else c.green)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.lg),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Rl.type.label, color = c.onGreen)
    }
}

/** A title and an optional muted line under it. Nothing above it, no underline. */
@Composable
fun SectionHeader(title: String, sub: String? = null, modifier: Modifier = Modifier, big: Boolean = false) {
    Column(modifier) {
        Text(title, style = if (big) Rl.type.headline else Rl.type.title, color = Rl.colors.ink)
        if (sub != null) {
            Spacer(Modifier.height(Space.xxs))
            Text(sub, style = Rl.type.bodySm, color = Rl.colors.inkMuted)
        }
    }
}

/** Empty state: an icon, one title, one muted line, optionally one primary button. */
@Composable
fun EmptyState(icon: Int, title: String, body: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(
        Modifier.fillMaxSize().padding(Space.xl),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(64.dp).clip(CircleShape).background(Rl.colors.greenSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(icon), contentDescription = null, tint = Rl.colors.greenDeep, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(Space.md))
        Text(title, style = Rl.type.title, color = Rl.colors.ink, textAlign = TextAlign.Center)
        Spacer(Modifier.height(Space.xs))
        Text(body, style = Rl.type.bodySm, color = Rl.colors.inkMuted, textAlign = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(Space.lg))
            PrimaryButton(action, onAction, Modifier.heightIn(min = Size.target))
        }
    }
}

/** Secondary button: pill, bg fill, 1px borderStrong, ink label. Pressed: surfaceAlt. */
@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: Int? = null) {
    val c = Rl.colors
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    androidx.compose.foundation.layout.Row(
        modifier
            .heightIn(min = Size.control)
            .clip(CircleShape)
            .background(if (pressed) c.surfaceAlt else c.bg)
            .border(1.dp, c.borderStrong, CircleShape)
            .clickable(source, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(painterResource(icon), null, tint = c.ink, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(Space.xs))
        }
        Text(text, style = Rl.type.label, color = c.ink)
    }
}

/** Toggle chip: pill, 1px borderStrong; selected is greenSoft with a green border and greenText label. */
@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    val c = Rl.colors
    Box(
        Modifier
            .heightIn(min = 36.dp)
            .clip(CircleShape)
            .background(if (selected) c.greenSoft else c.bg)
            .border(1.dp, if (selected) c.green else c.borderStrong, CircleShape)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Rl.type.label, color = if (selected) c.greenText else c.ink)
    }
}
