package com.biaruuu.kiro.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.remember
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.biaruuu.kiro.data.Anime
import com.biaruuu.kiro.ui.components.AnimeRow
import com.biaruuu.kiro.ui.components.ErrorState
import com.biaruuu.kiro.ui.components.RankedRow
import com.biaruuu.kiro.ui.components.HomeSkeleton
import com.biaruuu.kiro.ui.theme.LocalDimens

@Composable
fun HomeScreen(
    listState: LazyListState,
    onAnimeClick: (Anime) -> Unit,
    onPlay: (Anime) -> Unit,
    onContinue: (Int, Int) -> Unit,
    onNotifications: () -> Unit,
    onSchedule: () -> Unit = {},
    modifier: Modifier = Modifier,
    hasUnread: Boolean = false,
    viewModel: HomeViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val dims = LocalDimens.current
    val history = rememberWatchHistory()

    // "Because you watched ..." rows, from what was watched most recently.
    val appContext = androidx.compose.ui.platform.LocalContext.current
    val watchedVersion by com.biaruuu.kiro.data.WatchedStore.version.collectAsState()
    // The single latest thing watched or finished decides the recommendations.
    val seeds = remember(history, watchedVersion) {
        val recent = ArrayList<Triple<Long, Int, String>>()
        history.take(2).forEach { recent.add(Triple(it.updatedAt, it.animeId, it.title)) }
        com.biaruuu.kiro.data.WatchedStore.completed(appContext).take(1).forEach { recent.add(Triple(it.at, it.id, it.title)) }
        recent.sortedByDescending { it.first }.map { it.second to it.third }.distinctBy { it.first }
    }
    // Top Watchers: the ten users with the most XP, live. Also keeps this user's own card up to date.
    val topUsers by com.biaruuu.kiro.data.Leaderboard.top.collectAsState()
    val authNow by com.biaruuu.kiro.data.auth.AuthRepository.state.collectAsState()
    val me = authNow as? com.biaruuu.kiro.data.auth.AuthState.SignedIn
    val myProfile by com.biaruuu.kiro.data.ProfileRepository.profile.collectAsState()
    LaunchedEffect(me?.uid) {
        if (me != null) com.biaruuu.kiro.data.Leaderboard.listen()
    }
    LaunchedEffect(me?.uid, myProfile, watchedVersion) {
        if (me != null && me.uid.isNotBlank()) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { com.biaruuu.kiro.data.Leaderboard.publish(appContext, me.uid, myProfile) }
            }
        }
    }
    var because by remember { mutableStateOf<List<com.biaruuu.kiro.data.BecauseYouWatched.Row>>(emptyList()) }
    LaunchedEffect(seeds) {
        because = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.biaruuu.kiro.data.BecauseYouWatched.load(appContext, seeds)
        }
    }

    when (val current = state) {
        HomeUiState.Loading -> HomeSkeleton(modifier = modifier)

        is HomeUiState.Error -> ErrorState(
            message = current.message,
            onRetry = viewModel::load,
            modifier = modifier,
        )

        is HomeUiState.Success -> Box(modifier = modifier.fillMaxSize()) {
        // Quick jumps: section name -> position in the list. Filled while the list is built, read when the chips draw.
        val anchors = ArrayList<Pair<String, Int>>()
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(dims.rowSpacing),
        ) {
            anchors.clear()
            var n = 0
            if (current.content.hero.isNotEmpty()) {
                n++
                item(key = "hero", contentType = "hero") {
                    HeroCarousel(
                        heroes = current.content.hero,
                        onPlay = onPlay,
                        onNotifications = onNotifications,
                        onSchedule = onSchedule,
                        hasUnread = hasUnread,
                    )
                }
            }
            n++
            if (history.isNotEmpty()) {
                anchors.add("Continue" to n); n++
                item(key = "continue", contentType = "continue") {
                    ContinueWatchingRow(items = history, onContinue = onContinue)
                }
            }
            if (me != null && topUsers.isNotEmpty()) {
                anchors.add("Top Watchers" to n); n++
                item(key = "top-users", contentType = "top-users") {
                    com.biaruuu.kiro.ui.home.TopUsersSection(users = topUsers, myUid = me.uid)
                }
            }
            current.content.sections.forEachIndexed { index, section ->
                anchors.add(section.title to n); n++
                item(key = section.title, contentType = if (section.isRanked) "ranked" else "row") {
                    if (section.isRanked) {
                        RankedRow(title = section.title, items = section.items, onAnimeClick = onAnimeClick)
                    } else {
                        AnimeRow(title = section.title, items = section.items, onAnimeClick = onAnimeClick)
                    }
                }
                // Right under Trending Now.
                if (index == 0) {
                    n += because.size
                    items(because, key = { "by:" + it.title }, contentType = { "row" }) { row ->
                        AnimeRow(title = row.title, items = row.items, onAnimeClick = onAnimeClick)
                    }
                }
            }
        }
        // Once the hero has scrolled away, a black strip keeps titles from running under the clock.
        val showStrip by remember(listState) { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
        if (showStrip) {
            Spacer(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsTopHeight(WindowInsets.statusBars)
                    .background(Color.Black)
                    .align(Alignment.TopCenter),
            )
        }
        }
    }
}

/** A slim row of section names under the banner: tap one to jump there; the one in view is highlighted. */
@Composable
private fun SectionChips(anchors: List<Pair<String, Int>>, listState: LazyListState, onJump: (Int) -> Unit) {
    if (anchors.size < 2) return
    val dims = LocalDimens.current
    val active by remember(listState) {
        derivedStateOf {
            val first = listState.firstVisibleItemIndex
            anchors.lastOrNull { it.second <= first + 1 }?.second ?: -1
        }
    }
    androidx.compose.foundation.lazy.LazyRow(
        contentPadding = PaddingValues(horizontal = dims.gutter),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(anchors.size, key = { anchors[it].first }) { i ->
            val (name, index) = anchors[i]
            val on = index == active
            Box(
                Modifier
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
                    .background(if (on) Color.White else com.biaruuu.kiro.ui.theme.KiroSurface)
                    .clickable { onJump(index) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                androidx.compose.material3.Text(
                    name, color = if (on) Color.Black else Color.White.copy(alpha = 0.78f), fontSize = 13.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, maxLines = 1,
                )
            }
        }
    }
}
