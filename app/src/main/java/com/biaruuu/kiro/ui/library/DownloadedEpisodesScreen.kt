package com.biaruuu.kiro.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.biaruuu.kiro.data.Downloads
import com.biaruuu.kiro.data.EpisodeTitles
import com.biaruuu.kiro.data.WatchHistory
import com.biaruuu.kiro.data.WatchedStore
import com.biaruuu.kiro.ui.components.KiroDialog
import com.biaruuu.kiro.ui.components.KiroMenu
import com.biaruuu.kiro.ui.components.KiroMenuItem
import com.biaruuu.kiro.ui.components.KiroShare
import com.biaruuu.kiro.ui.components.KiroToast
import com.biaruuu.kiro.ui.components.fitSp
import com.biaruuu.kiro.ui.theme.CrBody
import com.biaruuu.kiro.ui.theme.KiroBackground
import com.biaruuu.kiro.ui.theme.KiroBlue

private val EpRed = Color(0xFFE94529)
private val EpDeleteRed = Color(0xFFEE4325)

/**
 * The downloaded (and downloading) episodes of one series, laid out like the History tab:
 * the same 2-column cards with thumbnail, series, episode name and "E1 • Dub English | Sub".
 */
@Composable
fun DownloadedEpisodesScreen(
    animeId: Int,
    onBack: () -> Unit,
    onPlay: (animeId: Int, episode: Int) -> Unit,
    onOpenAnime: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val all by Downloads.items.collectAsState()
    val episodes = remember(all, animeId) { all.filter { it.animeId == animeId }.sortedBy { it.episode } }
    val history = remember(all, animeId) { WatchHistory.all(context).filter { it.animeId == animeId } }
    val watchedSet = remember(all, animeId) { WatchedStore.watchedEpisodes(context, animeId) }
    val title = episodes.firstOrNull()?.title.orEmpty()

    var selecting by remember { mutableStateOf(false) }
    val picked = remember { mutableStateListOf<Int>() }
    var manage by remember { mutableStateOf(false) }
    var deleteEps by remember { mutableStateOf<List<Int>?>(null) }
    fun leave() { selecting = false; picked.clear() }

    BackHandler(enabled = selecting) { leave() }
    // Nothing left to show: go back.
    var hadEpisodes by remember { mutableStateOf(false) }
    LaunchedEffect(episodes.size) {
        if (episodes.isNotEmpty()) hadEpisodes = true
        else if (hadEpisodes) onBack()
    }

    com.biaruuu.kiro.ui.theme.CrunchyrollType {
    Box(modifier = modifier.background(KiroBackground), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 700.dp).fillMaxSize().statusBarsPadding()) {
            Column(Modifier.weight(1f)) {
                ListsPageHeader(title = title, back = true, onClose = { if (selecting) leave() else onBack() })

                // ---- Manage / Cancel row: 47 dp, same as History ----
                Box(Modifier.fillMaxWidth().height(47.dp)) {
                    Box(Modifier.align(Alignment.CenterEnd).padding(end = 8.dp).width(80.dp).height(47.dp)) {
                        Text(
                            if (selecting) "Cancel" else "Manage", color = KiroBlue, fontFamily = CrBody, fontWeight = FontWeight.Bold,
                            fontSize = fitSp("Manage", 47.5f, CrBody, FontWeight.Bold),
                            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 8.dp)
                                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                    if (selecting) leave() else manage = true
                                },
                        )
                        KiroMenu(expanded = manage, onDismiss = { manage = false }, offset = DpOffset((-116).dp, (-11.5).dp)) {
                            KiroMenuItem("Select") { manage = false; selecting = true }
                            KiroMenuItem("Delete All Downloads", EpRed) { manage = false; deleteEps = episodes.map { it.episode } }
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(ListDivider))

                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(episodes, key = { it.id }) { d ->
                        val h = history.firstOrNull { it.episode == d.episode }
                        val progress = h?.progress() ?: 0f
                        val watched = progress >= 0.93f || d.episode in watchedSet
                        val name = EpisodeTitles.clean(d.episodeTitle, d.episode)
                            ?: EpisodeTitles.cached(d.animeId, d.episode) ?: "Episode ${d.episode}"
                        val audio = when (d.audio) {
                            "English" -> "Dub English"
                            "Filipino" -> "Dub Filipino"
                            "Japanese" -> "Dub Japanese"
                            else -> "Dub Japanese"
                        }
                        val language = "E${d.episode} • $audio" + if (d.audio.isEmpty() || d.subtitles.isNotEmpty()) " | Sub" else ""
                        val overlay: String? = when {
                            d.completed -> null
                            d.failed -> "Failed"
                            d.paused -> "Paused"
                            d.queued || d.waitingForNetwork -> "Waiting"
                            else -> "${d.percent.toInt().coerceIn(0, 100)}%"
                        }
                        EpisodeGridCard(
                            thumb = d.thumb.ifEmpty { d.poster }.ifEmpty { null },
                            progress = progress, watched = watched && d.completed,
                            seriesTitle = d.title, epName = name, language = language,
                            selecting = selecting, selected = d.episode in picked,
                            overlayText = overlay,
                            overlayProgress = if (d.completed || d.failed) null else d.percent / 100f,
                            overlayColor = if (d.failed) EpRed else Color.White,
                            onClick = {
                                when {
                                    selecting -> if (!picked.remove(d.episode)) picked.add(d.episode)
                                    d.completed -> onPlay(d.animeId, d.episode)
                                    d.failed -> Downloads.retry(context, d)
                                }
                            },
                        ) { close ->
                            KiroMenuItem("Series Info") { close(); onOpenAnime(animeId) }
                            KiroMenuItem("Share") { close(); KiroShare.open(d.animeId, d.title, d.poster.ifEmpty { d.thumb }) }
                            KiroMenuItem("Delete Download", EpRed) { close(); deleteEps = listOf(d.episode) }
                        }
                    }
                }
            }
            // This page covers the app's bottom bar, so the Select bar is drawn here.
            if (selecting) {
                HistorySelectBar(HistorySelect.Bar(picked.size) { deleteEps = picked.toList() })
            } else {
                Box(Modifier.navigationBarsPadding())
            }
        }
    }

    deleteEps?.let { eps ->
        KiroDialog(
            title = "Delete download?".let { if (eps.size > 1) "Delete downloads?" else it },
            body = if (eps.size == 1) "This episode will be deleted from your phone." else "These ${eps.size} episodes will be deleted from your phone.",
            confirmLabel = "Delete", confirmColor = EpDeleteRed,
            onCancel = { deleteEps = null },
            onConfirm = {
                eps.forEach { Downloads.remove(context, animeId, it) }
                deleteEps = null
                leave()
                KiroToast.show(if (eps.size == 1) "Download deleted" else "Downloads deleted")
            },
        )
    }
    }
}
