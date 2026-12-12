package com.biaruuu.kiro.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.biaruuu.kiro.R
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect

/** Height of the bar below the status bar. */
val HomeTopBarHeight = 56.dp

/**
 * App logo on the left, schedule / notifications / search on the right. Over the hero it is see-through with a
 * soft dark scrim so the icons stay readable on bright art; after scrolling it becomes frosted glass: the
 * posters and text under it are blurred (Android 12+) and tinted black, with a soft bottom edge.
 */
@Composable
fun HomeTopBar(
    solid: Boolean,
    onSchedule: () -> Unit,
    onNotifications: () -> Unit,
    onSearch: () -> Unit,
    hasUnread: Boolean,
    hazeState: HazeState,
    blur: Boolean,
    modifier: Modifier = Modifier,
) {
    val frost by animateFloatAsState(if (solid) 1f else 0f, tween(180), label = "frost")
    // Over the hero: a dark, softly blurred fade over the top 96 dp (blur strongest at the very top, none at the
    // bottom edge, no hard edge). After the hero has scrolled away the bar is solid black.
    Column(modifier = modifier.fillMaxWidth()) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = frost)))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(96.dp)
                    .align(Alignment.TopStart)
                    .graphicsLayer { alpha = 1f - frost }
                    .then(
                        if (blur) Modifier.hazeEffect(state = hazeState) {
                            // Haze throws without a background colour (that was the startup crash in 1.0.40).
                            backgroundColor = Color.Black
                            blurRadius = 12.dp
                            progressive = dev.chrisbanes.haze.HazeProgressive.verticalGradient(startIntensity = 1f, endIntensity = 0f)
                        } else Modifier,
                    )
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = if (blur) 0.45f else 0.6f), Color.Transparent),
                        ),
                    ),
            )
            Row(
                modifier = Modifier.fillMaxWidth().statusBarsPadding().height(HomeTopBarHeight).padding(start = 16.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // The Kiro logo: a blue circle with a white K, exactly 32 dp.
                Icon(
                    painterResource(R.drawable.ic_kiro_logo), contentDescription = "Kiro",
                    tint = Color.Unspecified, modifier = Modifier.size(32.dp),
                )
                Box(Modifier.weight(1f))
                IconButton(onClick = onNotifications, modifier = Modifier.size(44.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.fluent_alert_regular), contentDescription = "Notifications", tint = Color.White, modifier = Modifier.size(28.dp))
                        if (hasUnread) {
                            Box(
                                Modifier.align(Alignment.TopEnd).offset(x = 1.dp, y = (-1).dp).size(10.dp)
                                    .clip(CircleShape).background(Color(0xFFFF4D4F)),
                            )
                        }
                    }
                }
                IconButton(onClick = onSearch, modifier = Modifier.size(44.dp)) {
                    Icon(painterResource(R.drawable.fluent_search_regular), contentDescription = "Search", tint = Color.White, modifier = Modifier.size(28.dp))
                }
            }
        }
    }
}
