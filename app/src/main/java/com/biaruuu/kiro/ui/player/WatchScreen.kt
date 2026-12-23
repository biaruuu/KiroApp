package com.biaruuu.kiro.ui.player

import android.content.Intent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.*
import com.biaruuu.kiro.data.auth.AuthRepository
import com.biaruuu.kiro.data.auth.AuthState
import com.biaruuu.kiro.ui.components.*
import com.biaruuu.kiro.ui.detail.DetailUiState
import com.biaruuu.kiro.ui.detail.DownloadButton
import com.biaruuu.kiro.ui.detail.EpisodeDownloads
import com.biaruuu.kiro.ui.detail.SeasonChoice
import com.biaruuu.kiro.ui.theme.CrBody
import com.biaruuu.kiro.ui.theme.CrBrand
import com.biaruuu.kiro.ui.theme.KiroBlue
import com.google.firebase.firestore.FirebaseFirestore

private val Secondary = Color(0xFFA1A1A1)
private val Surface = Color(0xFF242529)
private val BodyText = Color(0xFFDADADA)

@Composable
fun WatchScreen(
    animeId: Int,
    startEpisode: Int,
    partyCode: String?,
    onSeries: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var full by rememberSaveable { mutableStateOf(false) }
    PlayerScreen(
        animeId, startEpisode, onClose, modifier, partyCode,
        fullscreen = partyCode != null || full,
        onFullscreen = if (partyCode == null) ({ full = !full }) else null,
        onSeries = onSeries,
    )
}

/** Keep the AndroidView in the same slot during resize, including transitions to PiP. */
@Composable
internal fun WatchLayout(
    embedded: Boolean,
    information: @Composable () -> Unit,
    video: @Composable BoxScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Box(
            modifier = if (embedded) Modifier.fillMaxWidth().aspectRatio(16f / 9f).clipToBounds()
                else Modifier.fillMaxSize(),
            content = video,
        )
        if (embedded) Box(Modifier.weight(1f).fillMaxWidth()) { information() }
    }
}

@Composable
internal fun WatchIcon(
    icon: Int, label: String, size: Int = 24, tint: Color = Color.White, onClick: () -> Unit,
) {
    Box(Modifier.size(48.dp).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), label, Modifier.size(size.dp), tint = tint)
    }
}

internal fun watchHeading(
    ep: EpisodeInfo, season: SeasonChoice?, prefix: Boolean, fallback: String? = null,
): String {
    val number = season?.display(ep.number) ?: ep.number
    val name = EpisodeTitles.clean(ep.title, ep.number) ?: EpisodeTitles.clean(fallback, ep.number)
    if (name == null) return "Episode $number"
    return if (prefix) "E$number - $name" else "$number. $name"
}

@Composable
internal fun WatchInformation(
    animeId: Int,
    ui: DetailUiState,
    current: EpisodeInfo,
    next: EpisodeInfo?,
    season: SeasonChoice?,
    watched: Set<Int>,
    downloader: EpisodeDownloads?,
    scroll: ScrollState,
    expanded: Boolean,
    onExpand: () -> Unit,
    onSeries: () -> Unit,
    onNext: (Int) -> Unit,
    onEpisodes: () -> Unit,
) {
    val anime = ui.base
    val downloads by Downloads.items.collectAsStateWithLifecycle()
    val saved = downloads.firstOrNull { it.animeId == animeId && it.episode == current.number }
    val series = anime?.displayTitle.orEmpty().ifBlank { saved?.title.orEmpty() }
    val fallback = remember(animeId, current.number, saved) {
        saved?.episodeTitle ?: EpisodeTitles.cached(animeId, current.number)
    }
    val heading = watchHeading(current, season, true, fallback)
    val age = if (anime != null) ageLabel(rememberTmdbMeta(anime).value) else null
    val advisory = remember(anime, age) {
        buildList {
            age?.let { add(it) }
            val tags = anime?.genres.orEmpty()
            val descriptors = buildList {
                if (tags.any { it.equals("Hentai", true) }) add("Explicit Content")
                if (tags.any { it.equals("Ecchi", true) }) add("Suggestive Themes")
                if (tags.any { it.equals("Horror", true) }) add("Horror")
            }
            if (descriptors.isNotEmpty()) add(descriptors.joinToString(", "))
        }.joinToString("\n")
    }
    val tmdbPlot = current.overview.orEmpty().ifBlank { saved?.overview.orEmpty() }.trim()
    // TMDB has no plot for some episodes: ask MyAnimeList for that one episode instead of leaving the box empty.
    val malId = ui.detail?.malId ?: 0
    val malPlot by androidx.compose.runtime.produceState("", malId, current.number, tmdbPlot.isEmpty()) {
        value = ""
        if (tmdbPlot.isEmpty() && malId > 0) {
            value = kotlinx.coroutines.suspendCancellableCoroutine { c ->
                val job = com.biaruuu.kiro.data.EpisodeApi.synopsis(malId, current.number, object : com.biaruuu.kiro.data.AniListApi.Callback<String> {
                    override fun onSuccess(result: String) { if (c.isActive) c.resumeWith(Result.success(result)) }
                    override fun onError(error: Exception) { if (c.isActive) c.resumeWith(Result.success("")) }
                })
                c.invokeOnCancellation { job.cancel() }
            }
        }
    }
    val plot = tmdbPlot.ifEmpty { malPlot }
    val dubShows by TagalogDub.shows.collectAsStateWithLifecycle()
    val filipino = remember(dubShows, animeId) { TagalogDub.episodeNumbers(animeId) }

    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(top = 23.dp, bottom = 28.dp)) {
        if (series.isNotBlank()) {
            Text(series, Modifier.fillMaxWidth().clickable(onClick = onSeries).padding(horizontal = 16.dp),
                color = KiroBlue, fontFamily = CrBrand, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else if (ui.loading) Placeholder(.36f)
        Text(heading, Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
            color = Color.White, fontFamily = CrBrand, fontWeight = FontWeight.Bold, fontSize = 18.sp,
            lineHeight = 23.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row(Modifier.padding(horizontal = 16.dp, vertical = 3.dp).heightIn(min = 17.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
            age?.let { AgeTile(it, minWidth = 30.dp) }
            Languages(animeId, current.number, saved, current.number in filipino)
        }
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 6.dp).height(50.dp),
            verticalAlignment = Alignment.CenterVertically) {
            EpisodeReactions(animeId, current.number)
            Spacer(Modifier.weight(1f))
            key(current.number) {
                EpisodeDownload(animeId, current, saved, downloader)
                EpisodeMenu(anime, animeId, series, heading, current.number, current.number in watched)
            }
        }
        if (plot.isNotEmpty() || advisory.isNotEmpty()) {
            Synopsis(plot, advisory, expanded, onExpand)
        } else if (ui.loading) {
            Placeholder(.88f)
            Placeholder(.66f)
        }
        if (next != null) {
            val item = downloads.firstOrNull { it.animeId == animeId && it.episode == next.number }
            val context = LocalContext.current
            val progress = remember(animeId, next.number, watched) {
                WatchHistory.all(context).firstOrNull { it.animeId == animeId && it.episode == next.number }?.progress() ?: 0f
            }
            Text("Next Episode", Modifier.padding(start = 16.dp, top = 16.dp, bottom = 12.dp),
                color = BodyText, fontFamily = CrBody, fontSize = 16.sp, lineHeight = 21.sp)
            key(next.number) {
                Row(Modifier.fillMaxWidth().clickable { onNext(next.number) }.padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.fillMaxWidth(.488f).widthIn(max = 260.dp).aspectRatio(16f / 9f).background(Surface)) {
                        AsyncImage(
                            model = next.thumbnailUrl ?: item?.thumb, contentDescription = null,
                            contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                        )
                        val minutes = next.durationMinutes.takeIf { it > 0 } ?: ui.detail?.durationMinutes ?: 0
                        if (minutes > 0) Text("${minutes}m",
                            Modifier.align(Alignment.BottomEnd).padding(4.dp).background(Color(0xCC000000))
                                .padding(horizontal = 4.dp, vertical = 1.dp),
                            fontFamily = CrBody, fontSize = 10.sp, color = Color.White)
                        if (next.number in watched) WatchedBadge(Modifier.align(Alignment.TopStart))
                        else if (progress > 0f) Box(Modifier.align(Alignment.BottomStart)
                            .fillMaxWidth(progress.coerceIn(0f, 1f)).height(3.dp).background(KiroBlue))
                    }
                    Column(Modifier.weight(1f).heightIn(min = 90.dp), verticalArrangement = Arrangement.SpaceBetween) {
                        Text(watchHeading(next, season, false, item?.episodeTitle),
                            Modifier.padding(top = 6.dp), fontFamily = CrBody, fontSize = 14.sp, lineHeight = 18.sp,
                            color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) {
                                Languages(animeId, next.number, item, next.number in filipino)
                            }
                            EpisodeDownload(animeId, next, item, downloader)
                        }
                    }
                }
            }
        }
        Text("All Episodes", Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)
            .clickable(onClick = onEpisodes).padding(horizontal = 18.dp, vertical = 16.dp),
            color = KiroBlue, fontFamily = CrBrand, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    }
}

@Composable
private fun Placeholder(width: Float) {
    Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth(width).height(12.dp).background(Surface))
}

@Composable
private fun Languages(id: Int, ep: Int, item: Downloads.Item?, filipino: Boolean) {
    val fact = rememberEpisodeLangs(id, ep)
    val local = item?.takeIf { it.completed }
    val english = fact?.enAudio == true || local?.audio == "English"
    val subtitles = fact?.enSubs == true || local?.subtitles?.any { it.isEnglish() } == true
    val fil = filipino || local?.audio == "Filipino"
    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        AudioSubLine(dubbed = fil, color = Secondary, gap = 7, enAudio = english, enSubs = subtitles)
        if (fact?.ja == true || local?.audio == "Japanese") {
            if (english || subtitles || fil) Spacer(Modifier.width(7.dp))
            Text("JA", fontFamily = CrBody, fontSize = 12.sp, color = Secondary)
            Icon(painterResource(R.drawable.ic_mic_outline), "Japanese audio", Modifier.size(16.dp), tint = Secondary)
        }
    }
}

@Composable
private fun EpisodeDownload(id: Int, ep: EpisodeInfo, item: Downloads.Item?, downloader: EpisodeDownloads?) {
    val context = LocalContext.current
    if (downloader == null && item == null) return
    DownloadButton(
        item = item, size = 44.dp,
        onStart = {
            if (item?.failed == true) Downloads.retry(context, item) else downloader?.start?.invoke(ep, false)
        },
        onRemove = { Downloads.remove(context, id, ep.number) },
        onChangeAudio = { downloader?.start?.invoke(ep, true) },
        onPauseResume = {
            if (item != null) {
                if (item.paused) Downloads.resume(context, item.id) else Downloads.pause(context, item.id)
            }
        },
    )
}

@Composable
private fun EpisodeReactions(id: Int, ep: Int) {
    val context = LocalContext.current
    if (!AuthRepository.isConfigured(context)) return
    val auth by AuthRepository.state.collectAsStateWithLifecycle()
    val uid = (auth as? AuthState.SignedIn)?.uid?.takeIf { it.isNotBlank() }
    val totals = remember(id, ep) { FirebaseFirestore.getInstance().document("episodeTotals/${id}_$ep") }
    var counts by remember(id, ep) { mutableStateOf<Pair<Long,Long>?>(null) }
    var mode by remember { mutableStateOf("legacy") }
    DisposableEffect(Unit) {
        val listener = FirebaseFirestore.getInstance().document("kiroBackend/counters")
            .addSnapshotListener { snapshot,_ -> if (snapshot!=null) mode=snapshot.getString("mode") ?: "legacy" }
        onDispose { listener.remove() }
    }
    val enabled = mode == "atomic"
    DisposableEffect(totals, enabled, uid) {
        val sub = if (enabled) totals.addSnapshotListener(com.google.firebase.firestore.MetadataChanges.INCLUDE) { snap, error ->
            counts = when {
                error != null || snap == null -> null
                !snap.exists() && snap.metadata.isFromCache -> counts
                else -> (snap.getLong("likes") ?: 0L) to (snap.getLong("dislikes") ?: 0L)
            }
        } else null
        onDispose { sub?.remove() }
    }
    val document = remember(uid, id, ep) {
        uid?.let { FirebaseFirestore.getInstance().collection("users").document(it)
            .collection("episodeReactions").document("${id}_$ep") }
    }
    var choice by remember(document) { mutableStateOf<String?>(null) }
    var available by remember(document) { mutableStateOf(false) }
    var lastTap by remember(document) { mutableLongStateOf(0L) }
    DisposableEffect(document) {
        val registration = document?.addSnapshotListener { snapshot, error ->
            available = error == null && snapshot != null
            choice = snapshot?.getString("vote")
        }
        onDispose { registration?.remove() }
    }
    fun vote(value: String) {
        if (document == null) {
            CloudSync.requireLogin(context)
            return
        }
        val now = android.os.SystemClock.elapsedRealtime()
        if (!available || mode=="migrating") {
            KiroToast.show("Reactions are temporarily unavailable.")
            return
        }
        if (now - lastTap < 250L) return
        lastTap = now
        // Local Firestore snapshots apply immediately, queue offline and roll back rejected writes.
        val next = if (value == choice) "none" else value
        val stamp = com.google.firebase.firestore.FieldValue.serverTimestamp()
        val data = mapOf("vote" to next, "updatedAt" to stamp)
        val task = if (enabled) {
            fun delta(kind:String) = (if(next==kind) 1L else 0L) - (if(choice==kind) 1L else 0L)
            FirebaseFirestore.getInstance().batch()
                .set(document, data)
                .set(totals, mapOf(
                    "likes" to com.google.firebase.firestore.FieldValue.increment(delta("up")),
                    "dislikes" to com.google.firebase.firestore.FieldValue.increment(delta("down")),
                    "updatedAt" to stamp,
                ), com.google.firebase.firestore.SetOptions.merge()).commit()
        } else if(next=="none") document.delete() else document.set(data)
        task.addOnFailureListener { KiroToast.show("Couldn’t save reaction", KiroToast.Kind.Error) }
    }
    Reaction(if (choice == "up") R.drawable.ic_thumb_up else R.drawable.ic_thumb_up_outline, "Like", counts?.first?.takeIf { enabled }, choice == "up") { vote("up") }
    Reaction(if (choice == "down") R.drawable.ic_thumb_down else R.drawable.ic_thumb_down_outline, "Dislike", counts?.second?.takeIf { enabled }, choice == "down") { vote("down") }
}

@Composable
private fun Reaction(icon: Int, label: String, count: Long?, selected: Boolean, action: () -> Unit) {
    val ink = if (selected) KiroBlue else Color.White
    Row(Modifier.widthIn(min = 84.dp).height(48.dp).clickable(onClick = action).padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), label, Modifier.size(24.dp), tint = ink)
        if (count != null) Text(shortTotal(count), Modifier.padding(start = 6.dp), color = ink,
            fontFamily = CrBrand, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
    }
}

private fun shortTotal(n: Long): String {
    if (n < 1000) return n.toString()
    val millions = n >= 999950
    return java.math.BigDecimal.valueOf(n).movePointLeft(if (millions) 6 else 3)
        .setScale(1, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() +
        if (millions) "M" else "K"
}

@Composable
private fun EpisodeMenu(anime: Anime?, id: Int, title: String, heading: String, ep: Int, watched: Boolean) {
    var open by remember { mutableStateOf(false) }
    val context = LocalContext.current
    Box {
        WatchIcon(R.drawable.fluent_more_vertical_regular, "Episode options") { open = true }
        if (open) {
            var listed by remember { mutableStateOf(MyListStore.isInList(context, id)) }
            DisposableEffect(id) {
                val observer = MyListStore.observe(context) { listed = MyListStore.isInList(context, id) }
                onDispose { observer.run() }
            }
            DropdownMenu(expanded = true, onDismissRequest = { open = false }, modifier = Modifier.background(Surface)) {
                DropdownMenuItem(text = { Text("Share episode", color = Color.White) }, onClick = {
                    open = false
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, "$title · $heading\nhttps://anilist.co/anime/$id")
                    }
                    context.startActivity(Intent.createChooser(share, "Share episode"))
                })
                if (anime != null) {
                    DropdownMenuItem(text = { Text(if (watched) "Mark as unwatched" else "Mark as watched", color = Color.White) },
                        onClick = {
                            open = false
                            MarkWatched.episode(context, id, title, anime.posterUrl.orEmpty(), ep, anime.episodes, !watched)
                        })
                    DropdownMenuItem(text = { Text(if (listed) "Remove from Watchlist" else "Add to Watchlist", color = Color.White) },
                        onClick = {
                            open = false
                            if (CloudSync.allowed(context)) MyListStore.toggle(context, anime) else CloudSync.requireLogin(context)
                        })
                }
            }
        }
    }
}

@Composable
private fun Synopsis(plot: String, advisory: String, expanded: Boolean, onExpand: () -> Unit) {
    val measurer = rememberTextMeasurer()
    val body = TextStyle(fontFamily = CrBody, fontSize = 14.sp, lineHeight = 20.5.sp, color = BodyText)
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).animateContentSize()) {
        val width = constraints.maxWidth
        val collapsed = remember(plot, advisory, width, measurer, body) {
            val bounds = Constraints(maxWidth = width)
            fun withAction(length: Int) = buildAnnotatedString {
                append(plot.take(length).trimEnd())
                if (length < plot.length) append("…")
                else if (length > 0) append(" ")
                withStyle(SpanStyle(color = KiroBlue, fontFamily = CrBrand, fontWeight = FontWeight.Bold, fontSize = 12.sp)) {
                    append(if (plot.isBlank()) "Content Advisory" else "Read\u00a0more")
                }
            }
            if (advisory.isEmpty() && measurer.measure(plot, body, constraints = bounds).lineCount <= 3) null
            else {
                var low = 0
                var high = plot.length
                while (low < high) {
                    val mid = (low + high + 1) / 2
                    if (measurer.measure(withAction(mid), body, constraints = bounds, maxLines = 3).hasVisualOverflow)
                        high = mid - 1 else low = mid
                }
                if (low in 1 until plot.length && !plot[low].isWhitespace()) {
                    val boundary = plot.lastIndexOf(' ', low)
                    if (boundary > 0 && low - boundary < 16) low = boundary
                    else if (plot[low].isLowSurrogate()) low--
                }
                withAction(low)
            }
        }
        if (!expanded && collapsed != null) {
            Text(collapsed, Modifier.fillMaxWidth().clickable(onClick = onExpand), style = body)
        } else {
            Column(Modifier.fillMaxWidth()) {
                if (plot.isNotEmpty()) Text(plot, style = body)
                if (expanded && advisory.isNotEmpty()) {
                    Text("Content Advisory", Modifier.padding(top = if (plot.isEmpty()) 0.dp else 16.dp, bottom = 6.dp),
                        fontFamily = CrBrand, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color.White)
                    Text(advisory, style = body.copy(color = Secondary))
                }
                if (expanded) Text("Read less", Modifier.clickable(onClick = onExpand).padding(vertical = 6.dp),
                    fontSize = 12.sp, fontFamily = CrBrand, fontWeight = FontWeight.Bold, color = KiroBlue)
            }
        }
    }
}
