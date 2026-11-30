package com.biaruuu.kiro.ui.home

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.Leaderboard
import com.biaruuu.kiro.ui.components.DecoratedAvatar
import com.biaruuu.kiro.ui.theme.KiroSurface
import com.biaruuu.kiro.ui.theme.KiroText
import com.biaruuu.kiro.ui.theme.LocalDimens

private val Gold = Color(0xFFFFD54F)
private val Silver = Color(0xFFD7DEE4)
private val Bronze = Color(0xFFE59A5B)
private val Muted = com.biaruuu.kiro.ui.theme.KiroOnSurfaceMuted

private fun rankColor(rank: Int) = when (rank) { 1 -> Gold; 2 -> Silver; else -> Bronze }

/** "Top Watchers": a podium for the first three (with glowing, spinning rings) and a tidy list for the rest. */
@Composable
fun TopUsersSection(users: List<Leaderboard.Entry>, myUid: String, modifier: Modifier = Modifier) {
    if (users.isEmpty()) return
    val dims = LocalDimens.current
    Column(modifier = modifier) {
        Text(
            "Top Watchers",
            style = MaterialTheme.typography.titleLarge,
            fontSize = dims.sectionTitle,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.3).sp,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = dims.gutter),
        )
        Text(
            "Ranked by XP from watching",
            color = Muted, fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = dims.gutter).padding(top = 2.dp),
        )
        Spacer(Modifier.height(14.dp))

        val podium = users.take(3)
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = dims.gutter),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            // Second, first, third: the winner stands in the middle and a little taller.
            val order = listOfNotNull(podium.getOrNull(1)?.let { 2 to it }, podium.getOrNull(0)?.let { 1 to it }, podium.getOrNull(2)?.let { 3 to it })
            order.forEach { (rank, u) ->
                PodiumCard(rank, u, mine = u.uid == myUid, modifier = Modifier.weight(1f))
            }
        }

        val rest = users.drop(3)
        if (rest.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier.padding(horizontal = dims.gutter).fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp)).background(KiroSurface),
            ) {
                rest.forEachIndexed { i, u ->
                    if (i > 0) Box(Modifier.fillMaxWidth().height(0.5.dp).background(com.biaruuu.kiro.ui.theme.KiroOutline))
                    ListRow(rank = i + 4, u = u, mine = u.uid == myUid)
                }
            }
        }
    }
}

/** Spinning gradient ring with a soft pulsing glow behind the avatar. */
@Composable
private fun GlowRing(color: Color, size: Dp, strong: Boolean, content: @Composable () -> Unit) {
    val t = rememberInfiniteTransition(label = "ring")
    val angle by t.animateFloat(0f, 360f, infiniteRepeatable(tween(if (strong) 3200 else 4800, easing = LinearEasing)), label = "angle")
    val pulse by t.animateFloat(0.35f, if (strong) 0.9f else 0.65f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "pulse")
    Box(Modifier.size(size + 22.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size + 22.dp)) {
            val c = Offset(this.size.width / 2f, this.size.height / 2f)
            val r = this.size.width / 2f
            drawCircle(
                brush = Brush.radialGradient(listOf(color.copy(alpha = pulse * 0.55f), Color.Transparent), center = c, radius = r),
                radius = r, center = c,
            )
            rotate(angle, c) {
                drawCircle(
                    brush = Brush.sweepGradient(listOf(color, color.copy(alpha = 0.05f), color, color.copy(alpha = 0.05f), color), center = c),
                    radius = (size.toPx() / 2f) + 5.dp.toPx(), center = c,
                    style = Stroke(width = if (strong) 3.dp.toPx() else 2.5.dp.toPx()),
                )
            }
        }
        content()
    }
}

@Composable
private fun LevelChip(level: Int, color: Color) {
    Text(
        "Lv $level", color = color, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.14f)).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

@Composable
private fun Trophies(count: Int, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.fluent_trophy_regular), null, tint = color, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(3.dp))
        Text("$count", color = Muted, fontSize = 12.sp, maxLines = 1)
    }
}

@Composable
private fun PodiumCard(rank: Int, u: Leaderboard.Entry, mine: Boolean, modifier: Modifier) {
    val color = rankColor(rank)
    val first = rank == 1
    val avatar = if (first) 76.dp else 60.dp
    val bob by rememberInfiniteTransition(label = "bob").animateFloat(-2f, 2f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "bob")
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.verticalGradient(listOf(color.copy(alpha = if (first) 0.20f else 0.12f), KiroSurface)))
            .border(1.dp, color.copy(alpha = if (mine) 0.9f else 0.35f), RoundedCornerShape(20.dp))
            .padding(top = if (first) 10.dp else 14.dp, bottom = 14.dp, start = 6.dp, end = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Crown for the winner, medal numbers for the others.
        if (first) Text("👑", fontSize = 20.sp, modifier = Modifier.offset(y = bob.dp)) else Spacer(Modifier.height(4.dp))
        GlowRing(color, avatar, strong = first) {
            DecoratedAvatar(u.avatar, u.name, avatar, u.decoration)
        }
        Text(
            "#$rank", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.offset(y = (-6).dp).clip(RoundedCornerShape(50)).background(color).padding(horizontal = 9.dp, vertical = 1.dp),
        )
        Text(
            u.name, color = KiroText, fontSize = if (first) 14.sp else 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis,
            fontFamily = com.biaruuu.kiro.data.NameStyles.family(androidx.compose.ui.platform.LocalContext.current, u.nameFont),
            modifier = Modifier.padding(horizontal = 2.dp),
        )
        Spacer(Modifier.height(5.dp))
        LevelChip(u.level, color)
        Spacer(Modifier.height(6.dp))
        Trophies(u.trophies, color)
    }
}

@Composable
private fun ListRow(rank: Int, u: Leaderboard.Entry, mine: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .background(if (mine) Color.White.copy(alpha = 0.06f) else Color.Transparent)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("$rank", color = Muted, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.width(24.dp))
        DecoratedAvatar(u.avatar, u.name, 38.dp, u.decoration)
        Spacer(Modifier.width(12.dp))
        Text(
            u.name, color = KiroText, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            fontFamily = com.biaruuu.kiro.data.NameStyles.family(androidx.compose.ui.platform.LocalContext.current, u.nameFont),
        )
        Spacer(Modifier.width(8.dp))
        LevelChip(u.level, Color.White.copy(alpha = 0.85f))
        Spacer(Modifier.width(10.dp))
        Trophies(u.trophies, Gold)
    }
}
