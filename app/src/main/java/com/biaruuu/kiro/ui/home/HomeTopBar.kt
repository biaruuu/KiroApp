package com.biaruuu.kiro.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.background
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.biaruuu.kiro.R
import com.biaruuu.kiro.ui.theme.KiroBlue
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect

/** Height of the bar below the status bar. */
val HomeTopBarHeight = 56.dp

private val topShade = Brush.verticalGradient(
    0f to Color.Black, .18f to Color.Black.copy(alpha = .94f),
    .36f to Color.Black.copy(alpha = .80f), .55f to Color.Black.copy(alpha = .58f),
    .73f to Color.Black.copy(alpha = .28f), .90f to Color.Black.copy(alpha = .07f),
    1f to Color.Transparent,
)

@Composable
fun HomeTopBar(
    opacity: () -> Float,
    onSchedule: () -> Unit,
    onNotifications: () -> Unit,
    onSearch: () -> Unit,
    hasUnread: Boolean,
    hazeState: HazeState,
    blur: Boolean,
    modifier: Modifier = Modifier,
) {
    val inset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Box(modifier.fillMaxWidth()) {
        Box(
            Modifier.fillMaxWidth().height(inset + HomeTopBarHeight)
                .graphicsLayer {
                    val fraction = opacity()
                    alpha = if (blur) 2f * fraction * (1f - fraction) else 0f
                }
                .then(if (blur) Modifier.hazeEffect(state = hazeState) {
                    backgroundColor = Color.Black
                    blurRadius = 12.dp
                    progressive = dev.chrisbanes.haze.HazeProgressive.verticalGradient(
                        startIntensity = 1f, endIntensity = 0f,
                    )
                } else Modifier),
        )
        Box(Modifier.fillMaxWidth().height(inset + 70.dp)
            .graphicsLayer { alpha = 1f - opacity() }.background(topShade))
        Box(Modifier.fillMaxWidth().height(inset + HomeTopBarHeight)
            .graphicsLayer { alpha = opacity() }.background(Color.Black))
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().height(HomeTopBarHeight)
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(48.dp).clickable(onClick = onSchedule), contentAlignment = Alignment.CenterStart) {
                Icon(painterResource(R.drawable.ic_kiro_mark), "Kiro · Schedule", tint = KiroBlue,
                    modifier = Modifier.size(34.dp))
            }
            Box(Modifier.weight(1f))
            IconButton(onClick = onNotifications, modifier = Modifier.size(48.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.fluent_alert_regular), "Notifications",
                        tint = Color.White, modifier = Modifier.size(24.dp))
                    if (hasUnread) {
                        Box(Modifier.align(Alignment.TopEnd).offset(x = 1.dp, y = (-1).dp).size(8.dp)
                            .clip(CircleShape).background(KiroBlue))
                    }
                }
            }
            IconButton(onClick = onSearch, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(R.drawable.fluent_search_regular), "Search",
                    tint = Color.White, modifier = Modifier.size(24.dp))
            }
        }
    }
}
