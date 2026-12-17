package com.relentless.music.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.relentless.music.ui.theme.Motion
import com.relentless.music.ui.theme.Rl
import com.relentless.music.ui.theme.Size

/** [outline] is the unselected look, for icons that have one; the selected tab shows [icon], filled. */
data class TabItem(val label: String, val icon: Int, val outline: Int = icon)

/**
 * The tab bar: bg and a top hairline; the active tab's icon fills, turns green and grows a little, inactive ones are
 * inkMuted. 64dp tall, plus the system navigation bar's space under it.
 */
@Composable
fun TabBar(tabs: List<TabItem>, selected: Int, onSelect: (Int) -> Unit) {
    val c = Rl.colors
    Row(
        Modifier
            .fillMaxWidth()
            .background(c.bg)
            .drawBehind { drawLine(c.border, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx()) }
            .windowInsetsPadding(WindowInsets.navigationBars)
            .height(Size.tabBar),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEachIndexed { i, tab ->
            val active = i == selected
            val tint by animateColorAsState(
                if (active) c.greenText else c.inkMuted, tween(Motion.BASE, easing = Motion.EaseOut), label = "tabTint",
            )
            val iconTint by animateColorAsState(
                if (!active) c.inkMuted else if (c.isDark) c.green else c.greenDeep, tween(Motion.BASE, easing = Motion.EaseOut), label = "tabIcon",
            )
            val scale by animateFloatAsState(
                if (active && !Rl.reduceMotion) 1.12f else 1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy), label = "tabScale",
            )
            Column(
                Modifier
                    // Longer names get more room, so six tabs still fit on one line each.
                    .weight(maxOf(tab.label.length, 6).toFloat())
                    .fillMaxHeight()
                    .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { onSelect(i) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    painterResource(if (active) tab.icon else tab.outline), contentDescription = null, tint = iconTint,
                    modifier = Modifier.size(26.dp).graphicsLayer { scaleX = scale; scaleY = scale },
                )
                Spacer(Modifier.height(4.dp))
                Text(tab.label, style = Rl.type.label, color = tint, maxLines = 1, softWrap = false)
            }
        }
    }
}
