package com.biaruuu.kiro.ui.me

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.biaruuu.kiro.data.AniListExtra
import com.biaruuu.kiro.data.Anime
import com.biaruuu.kiro.data.MyListStore
import com.biaruuu.kiro.data.ReleaseTimes
import com.biaruuu.kiro.ui.components.AirTag
import com.biaruuu.kiro.ui.components.CountdownPill
import com.biaruuu.kiro.ui.components.KiroSpinner
import com.biaruuu.kiro.ui.components.permitted
import com.biaruuu.kiro.ui.components.spanLabel
import com.biaruuu.kiro.ui.i18n.Text
import com.biaruuu.kiro.ui.library.ListDivider
import com.biaruuu.kiro.ui.library.ListMuted
import com.biaruuu.kiro.ui.theme.CrBody
import com.biaruuu.kiro.ui.theme.CrBrand
import com.biaruuu.kiro.ui.theme.KiroBlue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private class Notice(val anime: Anime, val release: ReleaseTimes.Release) {
    val key = "${release.id}:${release.episode}:${release.air}"
}

/** Episodes out in the last three days, and those due within a day with a countdown. */
@Composable
internal fun EpisodeNotices(onRoute: (String) -> Unit) {
    val context = LocalContext.current
    val now by produceState(System.currentTimeMillis() / 1000) {
        while (true) { delay(30_000); value = System.currentTimeMillis() / 1000 }
    }
    val releases by ReleaseTimes.board.collectAsStateWithLifecycle()
    var tried by remember { mutableStateOf(false) }
    LaunchedEffect(now / 900) { ReleaseTimes.ensure(context); tried = true }
    var mineOnly by rememberSaveable { mutableStateOf(false) }
    val mine = remember { MyListStore.all(context).mapTo(HashSet()) { it.id } }
    // What was new is decided before this visit marks everything as seen.
    val seen = remember {
        val prefs = context.getSharedPreferences("kiro_alerts", Context.MODE_PRIVATE)
        val last = prefs.getLong("episodes_seen", 0L)
        prefs.edit().putLong("episodes_seen", System.currentTimeMillis() / 1000).apply()
        last
    }
    val notices by produceState<List<Notice>?>(null, releases, now / 300) {
        value = withContext(Dispatchers.IO) {
            val due = (ReleaseTimes.between(ReleaseTimes.SUB, now - 3 * 86_400, now + 86_400) +
                ReleaseTimes.between(ReleaseTimes.DUB, now - 3 * 86_400, now + 86_400))
            val anime = AniListExtra.byIds(due.map { it.id }.distinct()).associateBy { it.id }
            due.mapNotNull { r -> anime[r.id]?.let { Notice(it, r) } }.distinctBy { it.key }
        }
    }
    val list = notices
    if (list == null || (releases.isEmpty() && !tried)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { KiroSpinner(size = 28.dp) }
        return
    }
    val shown = permitted(list, { it.anime.id }, { it.anime }).filter { !mineOnly || it.anime.id in mine }
    val coming = shown.filter { it.release.at > now }.sortedBy { it.release.at }
    val out = shown.filter { it.release.at <= now }.sortedByDescending { it.release.at }

    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val thumb = if (maxWidth < 360.dp) 116.dp else if (maxWidth < 600.dp) 140.dp else 190.dp
        LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "chips") {
                Row(Modifier.padding(start = 16.dp, top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(false to "All", true to "My List").forEach { (value, label) ->
                        Text(
                            label, color = if (mineOnly == value) Color.Black else Color.White, fontSize = 13.sp,
                            fontFamily = CrBrand, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(RoundedCornerShape(18.dp))
                                .background(if (mineOnly == value) KiroBlue else Color(0xFF242529))
                                .clickable { mineOnly = value }.padding(horizontal = 18.dp, vertical = 8.dp),
                        )
                    }
                }
            }
            if (shown.isEmpty()) item(key = "empty") {
                Text(
                    if (releases.isEmpty()) "Release times are unavailable. Check your connection."
                    else "No new episodes right now.",
                    color = ListMuted, fontSize = 14.sp, fontFamily = CrBody, modifier = Modifier.padding(16.dp),
                )
            }
            if (coming.isNotEmpty()) {
                item(key = "h:coming") { Header("Coming up") }
                items(coming, key = { it.key }) { NoticeItem(it, now, thumb, false) { onRoute("d:${it.anime.id}") } }
            }
            if (out.isNotEmpty()) {
                item(key = "h:out") { Header("New episodes") }
                items(out, key = { it.key }) {
                    NoticeItem(it, now, thumb, seen > 0 && it.release.at > seen) { onRoute("d:${it.anime.id}") }
                }
            }
            item(key = "credit") {
                val links = LocalUriHandler.current
                Text(
                    "Release times from AnimeSchedule.net", color = ListMuted, fontSize = 12.sp, fontFamily = CrBody,
                    modifier = Modifier.clickable { runCatching { links.openUri("https://animeschedule.net") } }.padding(16.dp),
                )
            }
        }
    }
}

@Composable
private fun Header(text: String) {
    Text(text, color = Color.White, fontSize = 16.sp, fontFamily = CrBrand, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 18.dp, bottom = 2.dp))
}

@Composable
private fun NoticeItem(n: Notice, now: Long, thumb: androidx.compose.ui.unit.Dp, unread: Boolean, open: () -> Unit) {
    val left = n.release.at - now
    Column(Modifier.fillMaxWidth().clickable(onClick = open)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.width(thumb).aspectRatio(16f / 9f).clip(RoundedCornerShape(4.dp)).background(Color(0xFF242529))) {
                AsyncImage(n.anime.bannerUrl ?: n.anime.heroUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                if (left > 0) CountdownPill(left, Modifier.align(Alignment.BottomEnd).padding(4.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(n.anime.displayTitle, color = Color.White, fontSize = 14.sp, fontFamily = CrBrand, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("Episode ${n.release.episode}", color = ListMuted, fontSize = 13.sp, fontFamily = CrBody)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    AirTag(n.release.air)
                    Text(
                        if (left > 0) "In ${spanLabel(left)}" else "${spanLabel(left)} ago",
                        color = if (left > 0) KiroBlue else ListMuted, fontSize = 12.sp, fontFamily = CrBody,
                    )
                }
            }
            if (unread) Box(Modifier.padding(top = 4.dp).size(8.dp).clip(CircleShape).background(KiroBlue))
        }
        Box(Modifier.fillMaxWidth().padding(start = 16.dp).height(1.dp).background(ListDivider))
    }
}
