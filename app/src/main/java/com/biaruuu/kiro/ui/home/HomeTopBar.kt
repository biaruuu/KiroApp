package com.biaruuu.kiro.ui.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.biaruuu.kiro.R
import com.biaruuu.kiro.ui.theme.KiroBlue

/** Height of the bar below the status bar. */
val HomeTopBarHeight = 56.dp

/**
 * Kiro mark on the left, schedule / notifications / search on the right. Transparent over the hero (with a soft
 * dark scrim so the icons stay readable on bright art); solid black once the page has scrolled past it.
 */
@Composable
fun HomeTopBar(
    solid: Boolean,
    onSchedule: () -> Unit,
    onNotifications: () -> Unit,
    onSearch: () -> Unit,
    hasUnread: Boolean,
    modifier: Modifier = Modifier,
) {
    val bg by animateColorAsState(if (solid) Color.Black else Color.Transparent, tween(180), label = "topbar")
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(bg)
            .then(
                if (solid) Modifier else Modifier.background(
                    Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.5f), Color.Transparent)),
                ),
            ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().height(HomeTopBarHeight).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(32.dp).clip(CircleShape).background(KiroBlue),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_kiro_mark), contentDescription = "Kiro", tint = Color.White, modifier = Modifier.size(17.dp))
            }
            Box(Modifier.weight(1f))
            IconButton(onClick = onSchedule, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(R.drawable.fluent_calendar_regular), contentDescription = "Schedule", tint = Color.White, modifier = Modifier.size(24.dp))
            }
            IconButton(onClick = onNotifications, modifier = Modifier.size(48.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.fluent_alert_regular), contentDescription = "Notifications", tint = Color.White, modifier = Modifier.size(24.dp))
                    if (hasUnread) {
                        Box(
                            Modifier.align(Alignment.TopEnd).offset(x = 1.dp, y = (-1).dp).size(10.dp)
                                .clip(CircleShape).background(Color(0xFFFF4D4F)),
                        )
                    }
                }
            }
            IconButton(onClick = onSearch, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(R.drawable.fluent_search_regular), contentDescription = "Search", tint = Color.White, modifier = Modifier.size(24.dp))
            }
        }
    }
}
