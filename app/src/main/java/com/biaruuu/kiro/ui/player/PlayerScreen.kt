@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.biaruuu.kiro.ui.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biaruuu.kiro.data.Downloads
import com.biaruuu.kiro.ui.theme.KiroBlue
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import com.biaruuu.kiro.data.EpisodeInfo
import com.biaruuu.kiro.data.WatchHistory
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import com.biaruuu.kiro.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.draw.scale
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.stream.StreamRepository
import com.biaruuu.kiro.data.stream.StreamRequest
import com.biaruuu.kiro.data.stream.StreamSource
import com.biaruuu.kiro.ui.detail.DetailViewModel
import com.biaruuu.kiro.ui.detail.releasedEpisodes
import com.biaruuu.kiro.ui.theme.KiroAccent
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private val PanelBackground = Color(0xFF18181B)
private val TrackGrey = Color(0xFF3A3A3F)
private val MutedText = Color(0xFF8E8E93)

private const val NO_SOURCE = "Sorry, this episode isn't available yet. Please wait until a source adds it."

private enum class Panel { Menu, Tracks, Episodes, Speed, Quality, SubStyle, Boost, AutoSkip, Party, Members, Chat, Sleep, CaptionTiming }

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun formatTime(ms: Long): String {
    val total = (ms.coerceAtLeast(0) / 1000)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%02d:%02d", m, s)
}

/**
 * Full-screen landscape video player (Media3 ExoPlayer) with custom controls: close, title and
 * more at the top, rewind / play-pause / forward in the middle, a seek bar with times, and the
 * Audio & Subtitles / Episodes / Next Episode / Lock actions underneath.
 */
@Composable
fun PlayerScreen(
    animeId: Int,
    startEpisode: Int,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    partyCode: String? = null,
    /** False when the player sits inside another page (the watch party room): no rotation, normal system bars. */
    fullscreen: Boolean = true,
    onFullscreen: (() -> Unit)? = null,
    onSeries: (() -> Unit)? = null,
) {
    com.biaruuu.kiro.ui.components.RatingGate(animeId,onClose) {
        PlaybackSession(animeId,startEpisode,onClose,modifier,partyCode,fullscreen,onFullscreen,onSeries)
    }
}

@Composable
private fun PlaybackSession(
    animeId: Int, startEpisode: Int, onClose: () -> Unit, modifier: Modifier,
    partyCode: String?, fullscreen: Boolean, onFullscreen: (() -> Unit)?, onSeries: (() -> Unit)?,
) {
    val viewer by com.biaruuu.kiro.data.Household.active.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    // Tells the live announcement to use its thin one-line bar while a video is on screen.
    androidx.compose.runtime.DisposableEffect(Unit) {
        com.biaruuu.kiro.data.GlobalSocket.inPlayer.value = true
        onDispose { com.biaruuu.kiro.data.GlobalSocket.inPlayer.value = false }
    }

    // Same view model the details page uses, so the episode list is already loaded.
    val vm: DetailViewModel = viewModel(key = "detail-$animeId", factory = DetailViewModel.Factory(animeId))
    LaunchedEffect(vm) { vm.ensureLoaded() }
    val ui by vm.state.collectAsStateWithLifecycle()
    val watch = onFullscreen != null
    val inPip by PipState.inPip.collectAsState()
    val embedded = watch && !fullscreen && !inPip
    val downloads by Downloads.items.collectAsStateWithLifecycle()
    val saved = remember(downloads, animeId) { downloads.filter { it.animeId == animeId && it.completed } }
    val episodes = remember(ui.episodes, ui.detail, ui.base, saved) {
        releasedEpisodes(
            ui.episodes.ifEmpty { ui.detail?.episodes.orEmpty() },
            ui.detail?.nextEpisode ?: 0,
            ui.base?.status,
        ).ifEmpty {
            saved.map { EpisodeInfo(it.episode, it.episodeTitle, it.thumb, 0, null, it.overview) }
        }.sortedBy { it.number }
    }

    var current by rememberSaveable { mutableIntStateOf(startEpisode) }
    val episode = episodes.firstOrNull { it.number == current }
    val title = episode?.heading ?: ui.base?.displayTitle.orEmpty().ifEmpty { com.biaruuu.kiro.data.Downloads.item(animeId, current)?.title.orEmpty() }
    val season = remember(episodes, ui.base, ui.seasons, current, watch) {
        if (!watch) null else ui.base?.let { anime ->
            com.biaruuu.kiro.ui.detail.seasonChoices(anime, ui.seasons, episodes, emptyList())
                .firstOrNull { it.key.animeId == animeId && it.contains(current) }
        }
    }
    val seasonEpisodes = remember(episodes, season) {
        if (season == null) episodes else episodes.filter { season.contains(it.number) }
    }
    val nextEpisode = seasonEpisodes.firstOrNull { if (watch) it.number == current + 1 else it.number > current }
    val latestNext by rememberUpdatedState(nextEpisode)
    val wifiOnly = !viewer.cellular
    val networkAllowed = !wifiOnly || unmeteredTransport(context)
    val captionRenderers = remember { CaptionRenderers(context) }
    val captionSources = remember { CaptionSources(context, Downloads.dataSourceFactory(context)) }

    val exo = remember {
        // Phone decoders first; the bundled FFmpeg decoders only step in for audio the phone
        // can't play (AC3, E-AC3, DTS, FLAC...), so a stream is never silent.
        val renderers = captionRenderers
            .setExtensionRendererMode(androidx.media3.exoplayer.DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
        // Reads downloaded episodes from the offline cache; everything else comes from the network.
        // Auto adapts to the real connection speed and stops at 1080p so it never stalls trying to start
        // a huge 4K stream; pick 1440p / 2160p by hand in Quality to play those (every size is listed).
        val selector = androidx.media3.exoplayer.trackselection.DefaultTrackSelector(context).apply {
            parameters = buildUponParameters()
                .setMaxVideoSize(Int.MAX_VALUE, AUTO_MAX_HEIGHT)
                .clearViewportSizeConstraints()
                .apply {
                    // The subtitle choice from last time: off, or a language.
                    when (val sp = com.biaruuu.kiro.data.AppSettings.subtitlePref(context)) {
                        "" -> Unit
                        "off" -> setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        else -> setPreferredTextLanguage(sp)
                    }
                }
                .build()
        }
        // Start playing after 1.5 s of data, recover quickly, and keep a deep buffer ahead on good Wi-Fi.
        val load = androidx.media3.exoplayer.DefaultLoadControl.Builder()
            .setBufferDurationsMs(25_000, 60_000, 1_500, 3_000)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
        val meter = androidx.media3.exoplayer.upstream.DefaultBandwidthMeter.Builder(context).build()
        ExoPlayer.Builder(context, renderers)
            .setTrackSelector(selector)
            .setLoadControl(load)
            .setBandwidthMeter(meter)
            .setMediaSourceFactory(androidx.media3.exoplayer.source.DefaultMediaSourceFactory(captionSources)
                .setSubtitleParserFactory(CaptionParsers(captionSources::failure)))
            .build()
    }
    LaunchedEffect(viewer.ad,viewer.cc) {
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .setPreferredAudioRoleFlags(if (viewer.ad) C.ROLE_FLAG_DESCRIBES_VIDEO else 0)
            .setPreferredTextRoleFlags(if (viewer.cc) C.ROLE_FLAG_CAPTION or C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND else 0)
            .build()
    }

    // Choices from last time: playback speed and subtitles.
    LaunchedEffect(exo) { exo.setPlaybackSpeed(com.biaruuu.kiro.data.AppSettings.playSpeed(context)) }
    // The player listener lives for the whole screen, so it must read the latest values.
    val latestEpisodes by rememberUpdatedState(episodes)
    val latestCurrent by rememberUpdatedState(current)
    var mediaEpisode by remember { mutableIntStateOf(0) } // the episode that is really loaded in the player
    val latestUi by rememberUpdatedState(ui)
    val latestMediaEpisode = rememberUpdatedState(mediaEpisode)

    // What the viewer is using right now, saved with the History entry so History can show it.
    var audioForHistory by remember { mutableStateOf("") }
    // Remembers where you stopped so Home can offer "Continue Watching".
    fun saveProgress() {
        val ep = latestMediaEpisode.value
        val dur = exo.duration
        val pos = exo.currentPosition
        if (ep <= 0 || dur <= 0 || pos <= 0) return
        val base = latestUi.base ?: return
        com.biaruuu.kiro.data.Achievements.recordWatch(context)
        val info = latestEpisodes.firstOrNull { it.number == ep }
        val subsNow = if (exo.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)) 0
            else if (exo.currentTracks.groups.any { it.type == C.TRACK_TYPE_TEXT && it.isSelected }) 1 else 0
        if (pos >= dur * 0.93) {
            val total = if (base.episodes > 0) base.episodes
                else if ("FINISHED".equals(base.status, true)) (latestEpisodes.maxOfOrNull { it.number } ?: 0) else 0
            com.biaruuu.kiro.data.WatchedStore.markWatched(context, animeId, base.displayTitle, base.posterUrl.orEmpty(), ep, total)
            // Finished: carry on from the next episode, or drop it if that was the last one.
            val next = latestEpisodes.firstOrNull { it.number > ep }
            if (next != null) {
                WatchHistory.save(
                    context,
                    WatchHistory.Entry(animeId, next.number, 0L, 0L, base.displayTitle, base.heroUrl, next.thumbnailUrl, System.currentTimeMillis(), com.biaruuu.kiro.data.EpisodeTitles.clean(next.title, next.number) ?: "", audioForHistory, subsNow),
                )
            } else {
                WatchHistory.remove(context, animeId)
            }
        } else {
            WatchHistory.save(
                context,
                WatchHistory.Entry(animeId, ep, pos, dur, base.displayTitle, base.heroUrl, info?.thumbnailUrl, System.currentTimeMillis(), com.biaruuu.kiro.data.EpisodeTitles.clean(info?.title, ep) ?: "", audioForHistory, subsNow),
            )
        }
    }

    var isPlaying by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(true) }
    var duration by remember { mutableLongStateOf(0L) }
    var position by remember { mutableLongStateOf(0L) }
    var error by remember { mutableStateOf<String?>(null) }
    // What went wrong on this episode, for the automatic broken-episode report.
    var failLog by remember { mutableStateOf<List<String>>(emptyList()) }
    var stalled by remember { mutableStateOf(false) }
    var reported by remember { mutableStateOf<Set<String>>(emptySet()) }
    var tracks by remember { mutableStateOf(Tracks.EMPTY) }
    var speed by remember { mutableFloatStateOf(com.biaruuu.kiro.data.AppSettings.playSpeed(context)) }

    // Watch time for the stats page, streak and XP: counted while the video really plays.
    val latestPlaying by rememberUpdatedState(isPlaying && !buffering && error == null)
    val latestSpeed by rememberUpdatedState(speed)
    LaunchedEffect(Unit) {
        var acc = 0f
        try {
            while (true) {
                kotlinx.coroutines.delay(5000)
                if (latestPlaying) {
                    acc += 5f * latestSpeed
                    if (acc >= 30f) {
                        com.biaruuu.kiro.data.WatchStats.addWatchTime(context, acc.toInt(), latestUi.base?.genres.orEmpty(), animeId, latestUi.base?.displayTitle.orEmpty(), latestUi.base?.posterUrl.orEmpty())
                        acc = 0f
                    }
                }
            }
        } finally {
            if (acc >= 1f) com.biaruuu.kiro.data.WatchStats.addWatchTime(context, acc.toInt(), latestUi.base?.genres.orEmpty(), animeId, latestUi.base?.displayTitle.orEmpty(), latestUi.base?.posterUrl.orEmpty())
        }
    }

    var firstFrame by remember(current) { mutableStateOf(false) }
    val latestFrame by rememberUpdatedState<() -> Unit>({ firstFrame = true })
    val infoScroll = rememberScrollState()
    LaunchedEffect(current) { if (watch) infoScroll.scrollTo(0) }
    var expanded by rememberSaveable(current) { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var interaction by remember { mutableIntStateOf(0) }
    var locked by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf<Panel?>(null) }
    var seeking by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var audioTick by remember { mutableIntStateOf(0) }

    // Intro / outro / recap times for this exact episode (Aniskip), looked up once the real length is known.
    var autoSkip by remember { mutableStateOf(com.biaruuu.kiro.data.AppSettings.autoSkip(context)) }
    val handledSkips = remember(current) { mutableStateListOf<String>() }
    val autoProgress = remember { androidx.compose.animation.core.Animatable(0f) }
    var skipFound by remember { mutableStateOf<List<com.biaruuu.kiro.data.SkipTimes.Segment>>(emptyList()) }
    val skipMalId = ui.detail?.malId ?: 0
    val hasDuration = duration > 0
    // Looked up once per episode when the length is known; the length wobbling afterwards (streams
    // refine it as they load) must not clear the markers or the skip button.
    LaunchedEffect(current, skipMalId, hasDuration) {
        if (!hasDuration) { skipFound = emptyList(); return@LaunchedEffect }
        val found = com.biaruuu.kiro.data.SkipTimes.load(skipMalId, current, duration / 1000.0)
        skipFound = found
    }

    var sources by remember { mutableStateOf<List<StreamSource>>(emptyList()) }
    var sourceIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(sources, sourceIndex, audioTick) {
        sources.getOrNull(sourceIndex)?.let { audioForHistory = audioLanguage(it) }
    }
    // The Filipino dub has its own cut, so the usual intro/outro times don't fit it: no skip buttons there.
    val skipSegments = if (sources.getOrNull(sourceIndex)?.providerName?.startsWith("Filipino") == true) emptyList() else skipFound
    var resolving by remember { mutableStateOf(true) }
    var pendingSeek by remember { mutableLongStateOf(0L) }
    val prefs = remember { context.getSharedPreferences("kiro_user_data", android.content.Context.MODE_PRIVATE) }
    var boostDb by remember { mutableIntStateOf(prefs.getInt("audio_boost_db", 0)) }
    // Screen brightness picked with the slider in the fullscreen player; null leaves the phone's own.
    var brightness by remember { mutableStateOf<Float?>(null) }
    var unlockAsk by remember { mutableStateOf(false) }
    var preferredAudio by remember { mutableStateOf<String?>(null) }
    val subStyle = remember { SubtitleStyleStore.load(context) }
    // Sleep timer: minutes picked (0 = off), or stop when this episode ends.
    var sleepMinutes by remember { mutableIntStateOf(0) }
    var sleepAtEnd by remember { mutableStateOf(false) }
    // Nudge for captions that run early or late. It belongs to one episode's file.
    var captionDelay by remember(current) { mutableIntStateOf(0) }
    // True while a finger is held on the picture to play at double speed.
    var fastHold by remember { mutableStateOf(false) }
    var playerView by remember { mutableStateOf<PlayerView?>(null) }
    var quality by remember { mutableIntStateOf(0) } // 0 = Auto, otherwise a video height
    val latestSources by rememberUpdatedState(sources)
    val latestIndex by rememberUpdatedState(sourceIndex)

    val watchedVersion by com.biaruuu.kiro.data.WatchedStore.version.collectAsState()
    val watchedEps = remember(watchedVersion, animeId) { com.biaruuu.kiro.data.WatchedStore.watchedEpisodes(context, animeId) }
    var rewatchEp by remember { mutableStateOf<Int?>(null) }
    fun playEpisode(number: Int) {
        if (number == current) return
        saveProgress() // keep the place in the episode being left
        current = number
        position = 0
        mediaEpisode = 0
        resolving = true
        buffering = true
        controlsVisible = true
    }

    rewatchEp?.let { n ->
        com.biaruuu.kiro.ui.components.RewatchDialog(
            onNo = { rewatchEp = null },
            onYes = {
                rewatchEp = null
                com.biaruuu.kiro.ui.components.ReplayRequest.start(animeId,n)
                playEpisode(n)
                panel = null
            },
        )
    }

    // ---- Watch party: the host's player drives everyone else's ----
    val party by com.biaruuu.kiro.data.WatchParty.session.collectAsState()
    val partyRemote by com.biaruuu.kiro.data.WatchParty.remote.collectAsState()
    val partyMembers by com.biaruuu.kiro.data.WatchParty.members.collectAsState()
    val partyMessage by com.biaruuu.kiro.data.WatchParty.message.collectAsState()
    val isGuest = party?.host == false
    // Pill and chat cards over the video open the room's chat; in fullscreen (guest, or a landscape phone) the chat opens inside the player.
    val landscapeNow = context.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val openPartyChat: () -> Unit = {
        if (fullscreen && (isGuest || landscapeNow)) panel = Panel.Chat else com.biaruuu.kiro.ui.party.PartyNav.openChat()
    }
    fun guestBlocked(): Boolean {
        if (isGuest) com.biaruuu.kiro.ui.components.KiroToast.show("Only the host controls the watch party", com.biaruuu.kiro.ui.components.KiroToast.Kind.Info)
        return isGuest
    }
    LaunchedEffect(partyCode) {
        if (partyCode != null) com.biaruuu.kiro.data.WatchParty.enter(context, partyCode)
    }
    LaunchedEffect(partyMessage) {
        partyMessage?.let {
            com.biaruuu.kiro.ui.components.KiroToast.show(it, com.biaruuu.kiro.ui.components.KiroToast.Kind.Info)
            com.biaruuu.kiro.data.WatchParty.message.value = null
        }
    }
    // The host's player reports every change at once (play, pause, seek, buffering) ...
    val partyHost = party?.host == true
    DisposableEffect(exo, partyHost) {
        fun pushNow() {
            if (!partyHost) return
            com.biaruuu.kiro.data.WatchParty.push(
                animeId, latestCurrent, exo.currentPosition,
                exo.playWhenReady && exo.playbackState == Player.STATE_READY,
            )
        }
        val l = object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = pushNow()
            override fun onPlaybackStateChanged(playbackState: Int) = pushNow()
            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int,
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) pushNow()
            }
        }
        exo.addListener(l)
        onDispose { exo.removeListener(l) }
    }
    // ... and sends its position every 1.5 seconds while playing, so nobody drifts.
    LaunchedEffect(party?.code, partyHost, current) {
        if (!partyHost) return@LaunchedEffect
        com.biaruuu.kiro.data.WatchParty.push(animeId, current, exo.currentPosition, exo.playWhenReady && exo.playbackState == Player.STATE_READY, ui.base?.displayTitle.orEmpty())
        while (true) {
            delay(1500)
            if (exo.isPlaying) com.biaruuu.kiro.data.WatchParty.push(animeId, latestCurrent, exo.currentPosition, true)
        }
    }
    // Guest: match the host's episode, play / pause and position. This runs the instant an update
    // arrives and again every 0.25 s; the time the update spent travelling is added to the host's
    // position, so a pause or a skip lands within a fraction of a second.
    val latestParty by rememberUpdatedState(party)
    val latestRemote by rememberUpdatedState(partyRemote)
    val hostSettings by com.biaruuu.kiro.data.WatchParty.settings.collectAsState()
    val latestHostSettings by rememberUpdatedState(hostSettings)
    val lastSeek = remember { longArrayOf(0L) }
    fun syncGuest() {
        val p = latestParty ?: return
        val r = latestRemote ?: return
        if (p.host) return
        if (r.episode != latestCurrent) {
            playEpisode(r.episode)
            return
        }
        if (exo.playWhenReady != r.playing) exo.playWhenReady = r.playing
        if (exo.playbackState == Player.STATE_IDLE || exo.duration <= 0L) return
        val travelled = System.currentTimeMillis() - r.sentAt
        // Phone clocks can differ; only trust the host's timestamp when it is plausible.
        val elapsed = if (r.sentAt > 0L && travelled in 0L..6000L) travelled
        else android.os.SystemClock.elapsedRealtime() - r.receivedAt
        val target = r.positionMs + if (r.playing) (elapsed * latestHostSettings.speed).toLong() else 0L
        val now = android.os.SystemClock.elapsedRealtime()
        val allowed = if (r.playing) 700L else 250L
        if (kotlin.math.abs(exo.currentPosition - target) > allowed && now - lastSeek[0] > 800L) {
            lastSeek[0] = now
            exo.seekTo(target.coerceIn(0L, exo.duration))
        }
    }
    LaunchedEffect(partyRemote, hasDuration) { syncGuest() }
    LaunchedEffect(Unit) {
        while (true) {
            delay(250)
            syncGuest()
        }
    }

    // Guest: when the host switches provider or audio, switch to the same one (the position carries over).
    LaunchedEffect(hostSettings.provider, hostSettings.audio, hostSettings.src, sources) {
        if (party?.host != false || sources.isEmpty()) return@LaunchedEffect
        val withHost = withHostSource(sources, hostSettings)
        if (withHost.size != sources.size) { sources = withHost; return@LaunchedEffect }
        val idx = hostSourceIndex(sources, hostSettings)
        if (idx >= 0 && idx != sourceIndex) {
            pendingSeek = exo.currentPosition
            sourceIndex = idx
        }
    }
    // Guest: same subtitle as the host (a language, or off), and the host's speed.
    fun applyHostSub() {
        if (latestParty?.host != false) return
        val want = latestHostSettings.sub
        if (want.isBlank()) return
        val b = exo.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_TEXT)
        if (want == "off") {
            b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).setPreferredTextLanguage(want)
        }
        val next = b.build()
        if (next != exo.trackSelectionParameters) exo.trackSelectionParameters = next
    }
    LaunchedEffect(hostSettings.sub, sources, sourceIndex) { applyHostSub() }
    DisposableEffect(exo) {
        val l = object : Player.Listener {
            override fun onTracksChanged(t: Tracks) = applyHostSub()
        }
        exo.addListener(l)
        onDispose { exo.removeListener(l) }
    }
    LaunchedEffect(hostSettings.speed, party?.host) {
        if (party?.host != false) return@LaunchedEffect
        speed = hostSettings.speed
        exo.setPlaybackSpeed(hostSettings.speed)
    }

    // Host: publish the provider, audio, subtitle and speed in use, so every guest copies them.
    fun currentSubCode(): String {
        val groups = exo.currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
        if (groups.isEmpty()) return if (exo.currentTracks.groups.isEmpty()) "" else "off"
        if (exo.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)) return "off"
        for (g in groups) {
            for (i in 0 until g.length) if (g.isTrackSelected(i)) return g.getTrackFormat(i).language ?: ""
        }
        return "off"
    }
    var trackTick by remember { mutableIntStateOf(0) }
    DisposableEffect(exo, partyHost) {
        val l = object : Player.Listener {
            override fun onTracksChanged(t: Tracks) { trackTick++ }
            override fun onTrackSelectionParametersChanged(p: androidx.media3.common.TrackSelectionParameters) { trackTick++ }
        }
        if (partyHost) exo.addListener(l)
        onDispose { exo.removeListener(l) }
    }
    LaunchedEffect(partyHost, trackTick, sourceIndex, sources, speed, subStyle) {
        if (!partyHost) return@LaunchedEffect
        val src = sources.getOrNull(sourceIndex)
        com.biaruuu.kiro.data.WatchParty.pushSettings(
            com.biaruuu.kiro.data.WatchParty.settings.value.copy(
                provider = src?.providerName.orEmpty(),
                audio = src?.let { audioLanguage(it) }.orEmpty(),
                sub = currentSubCode(),
                speed = speed,
                subFont = subStyle.font,
                subSize = subStyle.size,
                subBg = subStyle.background,
                subEdge = subStyle.edge,
                src = src?.let { encodeSrc(it) }.orEmpty(),
            ),
        )
    }

    // Sub and dub come as separate streams; this jumps to the best one of the other kind.
    fun switchAudio(language: String) {
        val idx = latestSources.indexOfFirst { audioLanguage(it) == language }
        if (idx >= 0 && watch) preferredAudio = language
        if (idx < 0 || idx == latestIndex) return
        pendingSeek = exo.currentPosition
        sourceIndex = idx
    }

    // 1. Ask every provider for this episode; the best (quality + speed) comes first.
    LaunchedEffect(current, retry, networkAllowed) {
        if (!networkAllowed && mediaEpisode == current) saveProgress()
        if (mediaEpisode == current && Downloads.item(animeId,current)?.completed == true &&
            exo.mediaItemCount > 0 && error == null && sources.firstOrNull()?.url == Downloads.playbackSource(context,animeId,current)?.url) return@LaunchedEffect
        // Stop the old episode at once and wait a moment, so tapping Next over and over only
        // ever looks up the episode you land on (and never hammers the streaming server).
        captionSources.cancel()
        playerView?.kiroCaptions()?.setCues(emptyList())
        exo.stop()
        exo.clearMediaItems()
        duration = 0
        error = null
        failLog = emptyList()
        buffering = true
        resolving = true
        sources = emptyList()
        sourceIndex = 0
        if (retry > 0) com.biaruuu.kiro.data.stream.StreamResolver.forget(animeId, current)
        if (!watch) delay(350)
        pendingSeek = if (com.biaruuu.kiro.ui.components.ReplayRequest.consume(animeId,current)) 0L else WatchHistory.positionFor(context, animeId, current)
        val request = StreamRequest(
            animeId,
            current,
            ui.base?.displayTitle.orEmpty(),
            ui.base?.titleEnglish,
            ui.base?.titleRomaji,
            ui.base?.seasonYear ?: 0,
            ui.detail?.malId ?: 0,
            ui.base?.episodes ?: 0,
        )
        // A downloaded episode plays from the phone, with no lookup and no network.
        val offline = com.biaruuu.kiro.data.Downloads.playbackSource(context, animeId, current)
        if (!networkAllowed && offline == null) {
            resolving = false
            buffering = false
            controlsVisible = true
            error = "Wi-Fi required. Cellular streaming is off."
            return@LaunchedEffect
        }
        val found = if (offline != null) listOf(offline) else try {
            StreamRepository.resolve(context, request)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        // A guest plays the very stream the host plays, even if its own lookup did not find that one.
        val list = if (latestParty?.host == false) withHostSource(found, com.biaruuu.kiro.data.WatchParty.settings.value) else found
        sources = list
        if (watch) {
            val preferred = list.indexOfFirst { audioLanguage(it) == preferredAudio }
            if (preferred >= 0) sourceIndex = preferred
        }
        // A guest uses the host's provider and audio, so the same subtitles are there too.
        if (latestParty?.host == false) {
            val idx = hostSourceIndex(list, com.biaruuu.kiro.data.WatchParty.settings.value)
            if (idx >= 0) sourceIndex = idx
        }
        resolving = false
        if (found.isEmpty()) {
            buffering = false
            error = NO_SOURCE
        }
    }

    // 1b. Quietly look up the next episode a while into this one, so Next starts at once.
    LaunchedEffect(current, sources.isNotEmpty(), nextEpisode?.number, networkAllowed) {
        if (!networkAllowed) return@LaunchedEffect
        if (sources.isEmpty()) return@LaunchedEffect
        val next = if (watch) nextEpisode?.number ?: return@LaunchedEffect else current + 1
        if (Downloads.item(animeId, next)?.completed == true) return@LaunchedEffect
        delay(if (watch) 2_000L else 60_000L)
        val total = ui.base?.episodes ?: 0
        if (total > 0 && next > total) return@LaunchedEffect
        try {
            StreamRepository.resolve(
                context,
                StreamRequest(
                    animeId, next, ui.base?.displayTitle.orEmpty(), ui.base?.titleEnglish, ui.base?.titleRomaji,
                    ui.base?.seasonYear ?: 0, ui.detail?.malId ?: 0, total,
                ),
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    // 1c. Trust the sound itself: if the stream's audio is not the language it was filed under, relabel it.
    DisposableEffect(exo, sources, sourceIndex) {
        val src = sources.getOrNull(sourceIndex)
        val l = object : Player.Listener {
            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                if (src == null || src.providerName.startsWith("Filipino")) return
                val langs = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
                    .flatMap { g -> (0 until g.length).filter { g.isTrackSelected(it) }.mapNotNull { g.getTrackFormat(it).language } }
                    .map { it.lowercase().substringBefore('-') }
                val ja = langs.any { it == "ja" || it == "jpn" }
                val en = langs.any { it == "en" || it == "eng" }
                val now = audioLanguage(src)
                if (ja && !en && now != "Japanese") { audioFix[src.url] = "Japanese"; audioTick++ }
                else if (en && !ja && now == "Japanese") { audioFix[src.url] = "English"; audioTick++ }
            }
        }
        exo.addListener(l)
        onDispose { exo.removeListener(l) }
    }

    // 2. Play the chosen source (also when switching source or adding a subtitle file).
    LaunchedEffect(sources, sourceIndex) {
        val source = sources.getOrNull(sourceIndex) ?: return@LaunchedEffect
        if (!networkAllowed && Downloads.item(animeId,current)?.completed != true) return@LaunchedEffect
        val subtitles = captionSources.configure(source)
        val preference = com.biaruuu.kiro.data.AppSettings.subtitlePref(context)
        if (preference != "off" && subtitles.isNotEmpty()) {
            // Overlap the likely first track with video preparation. The loader
            // joins the same request through CaptionFiles if it gets there first.
            launch(kotlinx.coroutines.Dispatchers.IO) {
                val preferred = subtitles.firstOrNull { it.language == preference } ?: subtitles.first()
                captionSources.load(preferred.uri.toString())
            }
        }
        // Some servers only answer with their own Referer / Origin; the player adds them.
        com.biaruuu.kiro.data.stream.StreamHeaders.activate(com.biaruuu.kiro.data.stream.StreamHeaders.Slot.Playback, source.url, source.headers)
        error = null
        buffering = true
        // The quality picked last time (the best one at or below it when this stream has no such size).
        quality = com.biaruuu.kiro.data.AppSettings.qualityPref(context)
        applyQuality(exo, quality)
        // A stream that carries both Japanese and English audio plays the language this source stands for.
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setPreferredAudioLanguage(
                when (audioLanguage(source)) { "Japanese" -> "ja"; "English" -> "en"; else -> null },
            ).build()
        exo.setMediaItem(
            MediaItem.Builder()
                .setUri(source.url)
                // The API's proxy address has no ".m3u8" ending, so ExoPlayer can't guess it is HLS.
                .apply { if (source.isHls) setMimeType(MimeTypes.APPLICATION_M3U8) }
                .setSubtitleConfigurations(subtitles)
                .build(),
            pendingSeek,
        )
        pendingSeek = 0
        mediaEpisode = current
        exo.prepare()
        // A guest waits for the host: it only plays while the host is playing.
        val guestNow = party?.host == false || (partyCode != null && party == null)
        exo.playWhenReady = if (guestNow) partyRemote?.playing == true else true
    }

    // Audio booster: Android's LoudnessEnhancer on the player's audio session (+10 / +20 dB).
    var audioSession by remember { mutableIntStateOf(exo.audioSessionId) }
    DisposableEffect(exo) {
        val l = object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                audioSession = audioSessionId
            }
        }
        exo.addListener(l)
        onDispose { exo.removeListener(l) }
    }
    DisposableEffect(audioSession, boostDb) {
        prefs.edit().putInt("audio_boost_db", boostDb).apply()
        val enhancer = if (boostDb > 0 && audioSession != C.AUDIO_SESSION_ID_UNSET) {
            try {
                android.media.audiofx.LoudnessEnhancer(audioSession).apply {
                    setTargetGain(boostDb * 100) // millibels
                    enabled = true
                }
            } catch (_: Exception) {
                null
            }
        } else null
        onDispose { enhancer?.release() }
    }

    // Lets the developer's admin panel show what is being watched right now.
    val watchTitle = ui.base?.displayTitle.orEmpty()
    DisposableEffect(animeId, current, watchTitle) {
        com.biaruuu.kiro.data.Presence.watching.value = com.biaruuu.kiro.data.Presence.Watching(animeId, watchTitle, current)
        onDispose { com.biaruuu.kiro.data.Presence.watching.value = null }
    }

    // HDR10, HLG and Dolby Vision need no switch: the phone's decoder plays them, and the window
    // moves to HDR colour while such a picture is selected.
    val hdrPlaying = remember(tracks) { isHdrPlaying(tracks) }
    DisposableEffect(hdrPlaying) {
        prefs.edit().remove("hdr_tunneling").apply() // the old manual switch
        val window = (context as? android.app.Activity)?.window
        if (hdrPlaying && android.os.Build.VERSION.SDK_INT >= 26) {
            window?.colorMode = android.content.pm.ActivityInfo.COLOR_MODE_HDR
        }
        onDispose {
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                window?.colorMode = android.content.pm.ActivityInfo.COLOR_MODE_DEFAULT
            }
        }
    }

    // Keep the caption look in sync with the saved style.
    // In a watch party a guest's captions look exactly like the host's.
    // Captions are the same for everyone, watch party guests included.
    val shownSubStyle = subStyle.copy(delayMs = captionDelay)
    LaunchedEffect(sleepMinutes) {
        if (sleepMinutes <= 0) return@LaunchedEffect
        delay(sleepMinutes * 60_000L)
        exo.pause()
        controlsVisible = true
        sleepMinutes = 0
        com.biaruuu.kiro.ui.components.KiroToast.show("Sleep timer ended", com.biaruuu.kiro.ui.components.KiroToast.Kind.Info)
    }
    val speedNow by rememberUpdatedState(speed)
    val inParty by rememberUpdatedState(party != null)
    LaunchedEffect(playerView, shownSubStyle) {
        captionRenderers.delayUs = shownSubStyle.delayMs * 1000L
        playerView?.kiroCaptions()?.applyKiroStyle(context, shownSubStyle)
    }
    val inset = with(LocalDensity.current) {
        when {
            !controlsVisible || inPip || locked || (!watch && !fullscreen) -> 0f
            embedded -> 46.dp.toPx()
            else -> 100.dp.toPx()
        }
    }
    val controlInset = androidx.compose.animation.core.animateFloatAsState(
        inset, androidx.compose.animation.core.tween(180), label = "Caption clearance",
    )
    LaunchedEffect(playerView) {
        val captions = playerView?.kiroCaptions() ?: return@LaunchedEffect
        androidx.compose.runtime.snapshotFlow { controlInset.value }.collect { captions.setControlHeight(it) }
    }

    // A broken external file should never trigger video failover. Try a supported
    // alternative in the same language, leaving the user's saved preference alone.
    val failedCaptions by captionSources.failed.collectAsStateWithLifecycle()
    val captionsOnline by com.biaruuu.kiro.data.Connectivity.online.collectAsStateWithLifecycle()
    LaunchedEffect(failedCaptions, tracks, captionsOnline, playerView, shownSubStyle.delayMs) {
        if (failedCaptions.isEmpty()) return@LaunchedEffect
        val active = exo.currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
        val choices = active.flatMap { group ->
            (0 until group.length).filter { group.isTrackSupported(it) }.map { group to it }
        }
        val (group, index) = choices.firstOrNull { (g, i) ->
            g.isTrackSelected(i) && g.getTrackFormat(i).id.orEmpty() in failedCaptions
        } ?: return@LaunchedEffect
        val lang = group.getTrackFormat(index).language?.substringBefore('-')
        val alternate = choices.firstOrNull { (g, i) ->
            val fmt = g.getTrackFormat(i)
            !lang.isNullOrBlank() && lang != "und" && fmt.language?.substringBefore('-') == lang &&
                fmt.id.orEmpty() !in failedCaptions && !g.isTrackSelected(i)
        }
        if (alternate != null) {
            exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                .setOverrideForType(TrackSelectionOverride(alternate.first.mediaTrackGroup, alternate.second))
                .build()
        } else {
            val layer = playerView?.kiroCaptions() ?: return@LaunchedEffect
            val id = group.getTrackFormat(index).id ?: return@LaunchedEffect
            if (captionsOnline && networkAllowed) {
                delay(900L)
                recoverCaptions(id, captionSources, exo, layer, shownSubStyle.delayMs)
            }
            if (id in captionSources.failed.value) {
                Toast.makeText(context, "Captions unavailable. Try another track or source.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Deliver cues immediately on the player clock, including after a view reattachment.
    DisposableEffect(exo, playerView, shownSubStyle.fade) {
        val view = playerView?.kiroCaptions()
        view?.setCues(exo.currentCues.cues)
        val fadeListener = object : Player.Listener {
            override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) {
                if (view == null) return
                view.setCues(cueGroup.cues)
                if (shownSubStyle.fade && cueGroup.cues.isNotEmpty()) {
                    view.animate().cancel()
                    view.alpha = 0.8f
                    view.animate().alpha(1f).setDuration(60).start()
                }
            }
        }
        exo.addListener(fadeListener)
        onDispose {
            exo.removeListener(fadeListener)
            view?.animate()?.cancel()
            view?.alpha = 1f
        }
    }

    DisposableEffect(exo) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() { latestFrame() }

            override fun onIsPlayingChanged(isPlayingNow: Boolean) {
                isPlaying = isPlayingNow
            }

            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                if (exo.duration > 0) duration = exo.duration
                if (state == Player.STATE_ENDED) {
                    val next = latestNext
                    if (sleepAtEnd) {
                        sleepAtEnd = false
                        controlsVisible = true
                    } else if (next != null) playEpisode(next.number) else controlsVisible = true
                }
            }

            override fun onPlayerError(e: PlaybackException) {
                // An error from an episode we already left must not mark the new one as broken.
                if (resolving) return
                val http = (e.cause as? androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)?.responseCode
                failLog = failLog + "${latestSources.getOrNull(latestIndex)?.providerName ?: "?"}: ${e.errorCodeName}" +
                    (if (http != null) " (HTTP $http)" else "")
                // Instant failover: try the next-best source before giving up.
                if (latestIndex + 1 < latestSources.size) {
                    pendingSeek = exo.currentPosition
                    sourceIndex = latestIndex + 1
                } else {
                    error = "Couldn't play this video (${e.errorCodeName})"
                }
            }

            override fun onTracksChanged(t: Tracks) {
                tracks = t
            }
        }
        exo.addListener(listener)
        onDispose {
            saveProgress()
            captionSources.cancel()
            exo.removeListener(listener)
            exo.release()
        }
    }

    // Buffering for 25 s with no error is a broken episode too.
    LaunchedEffect(buffering, resolving, error, sourceIndex, current, retry) {
        stalled = false
        if (buffering && !resolving && error == null) {
            delay(25_000)
            stalled = true
        }
    }

    // Progress ticker.
    LaunchedEffect(exo) {
        var ticks = 0
        while (true) {
            if (!seeking) position = exo.currentPosition
            if (exo.duration > 0) duration = exo.duration
            if (++ticks % 20 == 0 && exo.isPlaying) saveProgress() // every 5 s
            delay(250)
        }
    }

    // Pause when the app leaves the foreground.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                saveProgress()
                // Picture in picture keeps playing; only a normal leave pauses.
                if (!PipState.inPip.value) exo.pause()
            } else if (event == Lifecycle.Event.ON_STOP) {
                exo.pause() // the small window was closed or the screen turned off
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Keep the activity, surface and session mounted. Only the requested orientation changes.
    val activity = context.findActivity()
    DisposableEffect(activity) {
        val original = activity?.requestedOrientation
        onDispose {
            if (activity != null && original != null) {
                val window = activity.window
                WindowCompat.getInsetsController(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
                activity.requestedOrientation = original
            }
        }
    }
    LaunchedEffect(fullscreen, inPip) {
        if (activity == null || inPip) return@LaunchedEffect
        val window = activity.window
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (fullscreen) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
            activity.requestedOrientation = if (watch) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            locked = false
        }
    }

    // The slider changes this window only, and only while fullscreen.
    DisposableEffect(activity, brightness, fullscreen) {
        val window = activity?.window
        fun apply(value: Float) {
            window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = value } }
        }
        val own = brightness
        if (fullscreen && own != null) apply(own)
        onDispose { apply(android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) }
    }
    LaunchedEffect(controlsVisible, locked) {
        if (!controlsVisible || !locked) unlockAsk = false
    }

    DisposableEffect(isPlaying) {
        PipState.canEnter = isPlaying
        onDispose { PipState.canEnter = false }
    }
    LaunchedEffect(inPip) {
        if (inPip) {
            controlsVisible = false
            panel = null
        }
    }

    // Hide the controls a few seconds after the last touch while playing.
    LaunchedEffect(controlsVisible, isPlaying, interaction, panel, seeking, inPip) {
        if (inPip || seeking) return@LaunchedEffect
        if (watch && !isPlaying && !buffering) controlsVisible = true
        if (controlsVisible && isPlaying && panel == null) {
            delay(3000)
            controlsVisible = false
        }
    }

    BackHandler(enabled = watch && fullscreen) { onFullscreen?.invoke() }
    BackHandler(enabled = panel != null) { panel = null }

    // The "-10 / +10" mark that fades in on the side that was skipped; repeats add up (+20, +30...).
    var skipDir by remember { mutableIntStateOf(0) }
    var skipTotal by remember { mutableIntStateOf(0) }
    var skipStamp by remember { mutableLongStateOf(0L) }
    var skipShown by remember { mutableStateOf(false) }
    LaunchedEffect(skipStamp) {
        if (skipShown) {
            delay(800)
            skipShown = false
        }
    }
    fun flashSkip(dir: Int) {
        val now = System.currentTimeMillis()
        skipTotal = if (skipShown && dir == skipDir && now - skipStamp < 1000L) skipTotal + 10 else 10
        skipDir = dir
        skipStamp = now
        skipShown = true
    }

    fun seekBy(deltaMs: Long) {
        if (guestBlocked()) return
        flashSkip(if (deltaMs < 0) -1 else 1)
        val target = (exo.currentPosition + deltaMs).coerceIn(0L, if (duration > 0) duration else Long.MAX_VALUE)
        exo.seekTo(target)
        position = target
        if (party?.host == true) com.biaruuu.kiro.data.WatchParty.push(animeId, current, target, exo.isPlaying)
        interaction++
    }

    val preparingArt = episode?.thumbnailUrl ?: saved.firstOrNull { it.episode == current }?.thumb
    val currentInfo = remember(episode, current) { episode ?: EpisodeInfo(current, null, null, 0, null) }
    val downloader = if (watch) ui.base?.let { com.biaruuu.kiro.ui.detail.rememberEpisodeDownloads(it, ui.detail) } else null
    Box(modifier = modifier.fillMaxSize().background(Color.Black)
        .then(if (embedded) Modifier.statusBarsPadding().navigationBarsPadding() else Modifier)) {
        WatchLayout(embedded, information = {
            WatchInformation(
                animeId, ui, currentInfo, nextEpisode, season, watchedEps, downloader,
                infoScroll, expanded, onExpand = { expanded = !expanded },
                onSeries = { onSeries?.invoke() }, onNext = { playEpisode(it) },
                onEpisodes = { panel = Panel.Episodes },
            )
        }) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                    player = exo
                    kiroCaptions()
                    keepScreenOn = true
                    playerView = this
                }
            },
        )

        if (embedded && !firstFrame && !preparingArt.isNullOrBlank() && error == null) {
            coil.compose.AsyncImage(
                model = preparingArt, contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Touch layer: tap shows / hides controls, double tap skips 10 seconds.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(locked) {
                    detectTapGestures(
                        onTap = {
                            controlsVisible = (watch && !exo.playWhenReady) || !controlsVisible
                            interaction++
                        },
                        onDoubleTap = { offset ->
                            if (!locked) seekBy(if (offset.x < size.width / 2f) -10_000L else 10_000L)
                        },
                        // Hold anywhere on the picture to play at 2x; letting go returns to the chosen speed.
                        onLongPress = {
                            if (!locked && !inParty && exo.isPlaying && speedNow < 2f) {
                                fastHold = true
                                exo.setPlaybackSpeed(2f)
                            }
                        },
                        onPress = {
                            try {
                                tryAwaitRelease()
                            } finally {
                                if (fastHold) {
                                    fastHold = false
                                    exo.setPlaybackSpeed(speedNow)
                                }
                            }
                        },
                    )
                },
        )

        if (fastHold) {
            Text(
                "2x speed ▶▶", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 16.dp)
                    .clip(RoundedCornerShape(16.dp)).background(Color(0x99000000)).padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }

        // Skip mark: just "+10" (or "-10") on the left or right half, fading out by itself.
        Row(Modifier.fillMaxSize()) {
            for (side in intArrayOf(-1, 1)) {
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = skipShown && skipDir == side,
                        enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(100)),
                        exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(250)),
                    ) {
                        Text(
                            (if (side < 0) "-" else "+") + skipTotal,
                            color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Medium,
                            style = TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color(0x99000000), androidx.compose.ui.geometry.Offset(0f, 1f), 6f)),
                        )
                    }
                }
            }
        }

        // The spinner is drawn here only while the controls are hidden; with the controls up it
        // sits inside them (below), so the dimming layer never turns it grey.
        if (buffering && error == null) {
            if (!controlsVisible) {
                com.biaruuu.kiro.ui.components.KiroSpinner(Modifier.align(Alignment.Center), size = 48.dp)
            }
            if (resolving && !embedded) {
                Text(
                    "Finding the best source...",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.align(Alignment.Center).padding(top = 84.dp),
                )
            }
        }

        // A report is only offered when the episode really is broken, and it carries the cause.
        val reportKey = "$animeId:$current"
        fun reportBroken() {
            val src = sources.getOrNull(sourceIndex)
            val cause = when {
                error == NO_SOURCE -> "No provider returned a stream"
                stalled -> "Stuck buffering for over 25 s on ${src?.providerName ?: "?"}"
                else -> error ?: "Playback failed"
            }
            reported = reported + reportKey
            com.biaruuu.kiro.data.BrokenReport.send(
                context,
                com.biaruuu.kiro.data.BrokenReport.Info(
                    animeId = animeId,
                    title = title,
                    episode = current,
                    provider = src?.providerName ?: "none found",
                    quality = if (quality == 0) "Auto" else "${quality}p",
                    triedProviders = sources.map { it.providerName }.distinct(),
                    problem = cause + if (failLog.isNotEmpty()) ". Errors: " + failLog.joinToString("; ") else "",
                ),
            ) { sent ->
                com.biaruuu.kiro.ui.components.KiroToast.show(if (sent) "Thanks! Report sent." else "Opening your email app to send the report",
                    if (sent) com.biaruuu.kiro.ui.components.KiroToast.Kind.Success else com.biaruuu.kiro.ui.components.KiroToast.Kind.Info,
                )
            }
        }
        val alreadyReported = reportKey in reported

        error?.let { message ->
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    message, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 32.dp),
                )
                val due = if (message == NO_SOURCE) com.biaruuu.kiro.data.ReleaseTimes.at(animeId, com.biaruuu.kiro.data.ReleaseTimes.SUB, current) else null
                val wait = (due ?: 0L) - System.currentTimeMillis() / 1000
                if (wait > 0) {
                    Spacer(Modifier.height(6.dp))
                    Text(com.biaruuu.kiro.ui.detail.countdownLabel(wait), color = KiroAccent, fontSize = 13.sp)
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Retry",
                        color = Color.Black,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(KiroAccent)
                            .clickable { retry++ }
                            .padding(horizontal = 24.dp, vertical = 8.dp),
                    )
                    Text(
                        if (alreadyReported) "Reported" else "Report",
                        color = if (alreadyReported) Color(0xFF9A9A9F) else Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF3A3A3E))
                            .clickable(enabled = !alreadyReported) { reportBroken() }
                            .padding(horizontal = 24.dp, vertical = 8.dp),
                    )
                }
            }
        }
        if (stalled && error == null) {
            Text(
                if (alreadyReported) "Reported" else "Stuck loading? Report this episode",
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 96.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xCC1E1E22))
                    .clickable(enabled = !alreadyReported) { reportBroken() }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }

        // ---- Skip Intro / Outro / Recap while inside one of the segments ----
        if (!inPip && !locked && error == null) {
            val posSec = position / 1000.0
            val active = skipSegments.firstOrNull { posSec >= it.start - 0.5 && posSec < it.end - 1.0 }
            val activeKey = active?.let { "${it.type}:${it.start}" }
            val skipNow = skip@{ seg: com.biaruuu.kiro.data.SkipTimes.Segment ->
                if (isGuest) {
                    guestBlocked()
                    return@skip false
                }
                val target = (seg.end * 1000).toLong().coerceAtMost(if (duration > 0) duration else Long.MAX_VALUE)
                exo.seekTo(target)
                position = target
                handledSkips.add("${seg.type}:${seg.start}")
            }
            // Auto skip: a short, visible countdown, then jump. Each part is skipped once, so
            // going back into it with the seek bar is never fought over.
            LaunchedEffect(activeKey, autoSkip, isGuest) {
                autoProgress.snapTo(0f)
                if (active != null && autoSkip && !isGuest && activeKey !in handledSkips) {
                    autoProgress.animateTo(1f, androidx.compose.animation.core.tween(2500, easing = androidx.compose.animation.core.LinearEasing))
                    skipNow(active)
                }
            }
            val counting = active != null && autoSkip && !isGuest && activeKey !in handledSkips
            val bottomPad by androidx.compose.animation.core.animateDpAsState(
                if (embedded) (if (controlsVisible) 68.dp else 12.dp) else if (controlsVisible) 116.dp else 40.dp,
                androidx.compose.animation.core.tween(220),
                label = "skip-bottom",
            )
            AnimatedVisibility(
                visible = active != null,
                enter = fadeIn() + androidx.compose.animation.slideInHorizontally { it / 2 },
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 32.dp, bottom = bottomPad),
            ) {
                val seg = active
                val shape = RoundedCornerShape(4.dp)
                Box(
                    modifier = Modifier
                        .height(44.dp)
                        .clip(shape)
                        .background(Color.Black.copy(alpha = 0.7f))
                        .border(1.5.dp, Color.White, shape)
                        .drawBehind {
                            if (counting) {
                                drawRect(KiroBlue.copy(alpha = 0.7f), size = androidx.compose.ui.geometry.Size(size.width * autoProgress.value, size.height))
                            }
                        }
                        .clickable { if (seg != null) skipNow(seg) },
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            com.biaruuu.kiro.ui.i18n.I18n.tr(if (counting) "Skipping ${seg?.noun?.lowercase() ?: ""}..." else (seg?.label ?: "Skip")).uppercase(),
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            painter = painterResource(R.drawable.player_next),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }

        // ---- Next episode prompt: appears 15 seconds before the end and fills as the end nears ----
        run {
            val next = nextEpisode
            var dismissed by remember(current) { mutableStateOf(false) }
            val remaining = duration - position
            val show = !inPip && !embedded && !locked && error == null && next != null && !dismissed && !sleepAtEnd && duration > 60_000L &&
                position > 0 && remaining in 0..15_000L
            val posSec = position / 1000.0
            val skipShowing = skipSegments.any { posSec >= it.start - 0.5 && posSec < it.end - 1.0 }
            val bottomPad by androidx.compose.animation.core.animateDpAsState(
                (if (controlsVisible) 116.dp else 40.dp) + (if (skipShowing) 56.dp else 0.dp),
                androidx.compose.animation.core.tween(220),
                label = "next-bottom",
            )
            AnimatedVisibility(
                visible = show,
                enter = fadeIn() + androidx.compose.animation.slideInHorizontally { it / 2 },
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 32.dp, bottom = bottomPad),
            ) {
                val fill = (1f - remaining / 15_000f).coerceIn(0f, 1f)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black.copy(alpha = 0.65f))
                            .clickable { dismissed = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.fluent_dismiss_regular),
                            contentDescription = "Dismiss",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .height(44.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.Black.copy(alpha = 0.7f))
                            .border(1.5.dp, Color.White, RoundedCornerShape(4.dp))
                            .drawBehind {
                                drawRect(KiroBlue.copy(alpha = 0.7f), size = androidx.compose.ui.geometry.Size(size.width * fill, size.height))
                            }
                            .clickable { if (next != null && !guestBlocked()) playEpisode(next.number) },
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                com.biaruuu.kiro.ui.i18n.I18n.tr("Next Episode${if (next != null) " ${next.number}" else ""}").uppercase(),
                                color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.width(8.dp))
                            Icon(
                                painter = painterResource(R.drawable.player_next),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }

        // ---- Locked: a lock button at the bottom; tapping it asks before unlocking ----
        if (locked && !inPip) {
            AnimatedVisibility(
                visible = controlsVisible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp),
            ) {
                LockedPrompt(asking = unlockAsk) {
                    if (unlockAsk) locked = false else unlockAsk = true
                    interaction++
                }
            }
        } else {
            AnimatedVisibility(
                visible = controlsVisible && !inPip && !(party != null && !fullscreen),
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize(),
            ) {
                Controls(
                    series = ui.base?.displayTitle.orEmpty(),
                    title = title,
                    episodeLine = episode?.title?.let { "E$current \u201C$it\u201D" },
                    speed = speed,
                    quality = quality,
                    brightness = brightness ?: remember { systemBrightness(context) },
                    onBrightness = { brightness = it; interaction++ },
                    onSpeed = { if (!guestBlocked()) panel = Panel.Speed },
                    onQuality = { panel = Panel.Quality },
                    isPlaying = isPlaying,
                    buffering = buffering,
                    position = position,
                    duration = duration,
                    hasNext = nextEpisode != null,
                    skipSegments = skipSegments,
                    onClose = if (fullscreen && onFullscreen != null) onFullscreen else onClose,
                    enterFullscreen = if (embedded) onFullscreen else null,
                    failed = error != null || stalled,
                    onMore = { panel = Panel.Menu },
                    onTogglePlay = {
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                        if (!guestBlocked()) {
                            if (exo.isPlaying) exo.pause() else exo.play()
                            interaction++
                        }
                    },
                    onBack10 = {
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                        seekBy(-10_000L)
                    },
                    onForward10 = {
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                        seekBy(10_000L)
                    },
                    onSeekStart = { seeking = true },
                    onSeekPreview = { position = it },
                    onSeekEnd = {
                        if (!guestBlocked()) {
                            exo.seekTo(it)
                            position = it
                            if (party?.host == true) com.biaruuu.kiro.data.WatchParty.push(animeId, current, it, exo.isPlaying)
                        }
                        seeking = false
                        interaction++
                    },
                    onTracks = { if (!guestBlocked()) panel = Panel.Tracks },
                    onEpisodes = { panel = Panel.Episodes },
                    onNext = {
                        val next = nextEpisode
                        if (guestBlocked()) Unit
                        else if (next != null) playEpisode(next.number)
                        else com.biaruuu.kiro.ui.components.KiroToast.show("No more episodes", com.biaruuu.kiro.ui.components.KiroToast.Kind.Info)
                    },
                    onLock = {
                        locked = true
                        controlsVisible = true
                        interaction++
                    },
                    topExtra = {
                        if (party != null) com.biaruuu.kiro.ui.party.PartyTopPill(onClick = openPartyChat)
                    },
                )
            }
        }

        // A friend's new message shows for a few seconds without opening the chat.
        // In the room page the picture is only a view: nobody can tap it. The host goes fullscreen from the button under it.
        if (party != null && !fullscreen) {
            Box(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    awaitPointerEventScope { while (true) { awaitPointerEvent().changes.forEach { it.consume() } } }
                },
            )
        }
        if (party != null && fullscreen && !inPip && panel == null) {
            com.biaruuu.kiro.ui.party.PartyToast(Modifier.align(Alignment.BottomStart).padding(start = if (fullscreen) 20.dp else 12.dp, bottom = if (fullscreen) 108.dp else 70.dp).fillMaxWidth(if (fullscreen) 0.5f else 0.75f), onClick = openPartyChat)
        }

        }

        // ---- Side panels ----
        panel?.let { open ->
            if (open == Panel.Tracks) TracksDialog(
                exo, tracks,
                languages = audioTick.let { sources }.map { audioLanguage(it) }.distinct().sortedBy { if (it == "Japanese") 0 else 1 },
                currentLanguage = sources.getOrNull(sourceIndex)?.let { audioLanguage(it) } ?: "Japanese",
                onPickLanguage = { language -> switchAudio(language); panel = null },
            ) { panel = null } else if (open == Panel.Episodes) EpisodeShelf(
                heading = listOfNotNull(ui.base?.displayTitle, season?.name).distinct().joinToString(" · "),
                season = season,
                episodes = seasonEpisodes,
                current = current,
                watched = watchedEps,
                onClose = { panel = null },
            ) { ep ->
                if (guestBlocked()) {
                    // Guests follow the host.
                } else if (ep.number in watchedEps && ep.number != current) {
                    rewatchEp = ep.number
                } else {
                    playEpisode(ep.number)
                    panel = null
                }
            } else SidePanel(
                title = when (open) {
                    Panel.Menu -> "Settings"
                    Panel.Quality -> "Quality"
                    Panel.SubStyle -> "Subtitle style"
                    Panel.Boost -> "Audio boost"
                    Panel.AutoSkip -> "Auto Skip Intro/Outro"
                    Panel.Tracks -> "Audio & Subtitles"
                    Panel.Episodes -> "Episodes"
                    Panel.Speed -> "Playback speed"
                    Panel.Party -> "Watch party"
                    Panel.Members -> "In this party"
                    Panel.Chat -> "Chat & voice"
                    Panel.Sleep -> "Sleep timer"
                    Panel.CaptionTiming -> "Caption timing"
                },
                onClose = { panel = null },
                wide = open == Panel.Episodes,
            ) {
                when (open) {
                    Panel.Menu -> LazyColumn {
                        item {
                            MenuRow(R.drawable.player_next, "Auto Skip Intro/Outro", if (autoSkip && !isGuest) "On" else "Off") { if (!guestBlocked()) panel = Panel.AutoSkip }
                        }
                        item { MenuRow(R.drawable.player_volume, "Audio boost", if (boostDb == 0) "Off" else "+$boostDb dB") { panel = Panel.Boost } }
                        item {
                            MenuRow(R.drawable.player_subtitles, "Caption timing", captionDelayLabel(captionDelay)) { panel = Panel.CaptionTiming }
                        }
                        if (party == null) item {
                            MenuRow(R.drawable.player_pause, "Sleep timer",
                                if (sleepAtEnd) "End of episode" else if (sleepMinutes == 0) "Off" else "$sleepMinutes min") { panel = Panel.Sleep }
                        }
                    }
                    Panel.Quality -> {
                        val heights = remember(tracks) { videoHeights(tracks) }
                        LazyColumn {
                            item {
                                PanelRow(label = "Auto", selected = quality == 0) {
                                    quality = 0
                                    com.biaruuu.kiro.data.AppSettings.setQualityPref(context, 0)
                                    applyQuality(exo, 0)
                                    panel = null
                                }
                            }
                            items(heights) { h ->
                                PanelRow(label = "${h}p", selected = quality == h) {
                                    quality = h
                                    com.biaruuu.kiro.data.AppSettings.setQualityPref(context, h)
                                    applyQuality(exo, h)
                                    panel = null
                                }
                            }
                        }
                    }
                    Panel.SubStyle -> Unit // subtitle style is fixed by Kiro; viewers cannot change it
                    Panel.Tracks -> Unit
                    Panel.Chat -> Column(Modifier.fillMaxSize()) {
                        com.biaruuu.kiro.ui.party.VoiceControls(Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
                        com.biaruuu.kiro.ui.party.PartyChatPane(Modifier.weight(1f).fillMaxWidth())
                    }
                    Panel.Members -> androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth()) {
                        items(partyMembers, key = { it.uid }) { m ->
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                com.biaruuu.kiro.ui.components.DecoratedAvatar(m.avatar, m.name, 40.dp, m.decoration)
                                Spacer(Modifier.width(14.dp))
                                Text(
                                    m.name,
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    fontFamily = com.biaruuu.kiro.data.NameStyles.family(context, m.nameFont),
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (m.host) {
                                    Icon(
                                        painter = painterResource(R.drawable.fluent_crown_filled), contentDescription = "Host",
                                        tint = Color.Unspecified, modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                    Panel.Party -> Column(
                        Modifier.fillMaxWidth().widthIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val p = party
                        fun shareCode(code: String) {
                            val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(
                                    android.content.Intent.EXTRA_TEXT,
                                    "Watch ${ui.base?.displayTitle.orEmpty()} with me on Kiro! Open Me > Watch party and enter the code $code",
                                )
                            }
                            context.startActivity(android.content.Intent.createChooser(send, null))
                        }
                        if (p == null) {
                            Text("Watch together", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Start a party and send the code to your friends. Their player follows yours: play, pause, seeking and next episodes. Everyone needs to be logged in.",
                                color = Color(0xFF8E8E93), fontSize = 12.sp, textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(18.dp))
                            PartyButton("Start a watch party", true) {
                                com.biaruuu.kiro.data.WatchParty.host(context, animeId, current, ui.base?.displayTitle.orEmpty()) { code, err ->
                                    if (code != null) shareCode(code)
                                    else com.biaruuu.kiro.ui.components.KiroToast.show(err ?: "Couldn't start the party", com.biaruuu.kiro.ui.components.KiroToast.Kind.Error)
                                }
                            }
                        } else {
                            Text(if (p.host) "You are hosting" else "You are in a party", color = Color(0xFF8E8E93), fontSize = 12.sp)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                p.code, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Medium, letterSpacing = 5.sp,
                                modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFF18181B)).padding(horizontal = 20.dp, vertical = 10.dp),
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                if (partyMembers.size <= 1) "Waiting for friends to join..."
                                else "${partyMembers.size} watching.",
                                color = Color(0xFFD0D0D4), fontSize = 12.sp, textAlign = TextAlign.Center,
                            )
                            if (!p.host) {
                                Spacer(Modifier.height(6.dp))
                                Text("The host controls playback, audio, subtitles, speed and fullscreen.", color = Color(0xFF8E8E93), fontSize = 12.sp, textAlign = TextAlign.Center)
                            }
                            Spacer(Modifier.height(18.dp))
                            PartyButton("Share code", true) { shareCode(p.code) }
                            Spacer(Modifier.height(10.dp))
                            PartyButton("Chat & voice", false) { panel = Panel.Chat }
                            Spacer(Modifier.height(10.dp))
                            PartyButton("Members", false) { panel = Panel.Members }
                            Spacer(Modifier.height(10.dp))
                            PartyButton(if (p.host) "End party" else "Leave party", false) {
                                com.biaruuu.kiro.data.WatchParty.leave()
                                panel = null
                            }
                        }
                    }
                    Panel.Boost -> LazyColumn {
                        items(listOf(0, 10, 20)) { db ->
                            PanelRow(label = if (db == 0) "Off" else "+$db dB", selected = boostDb == db) {
                                boostDb = db
                                panel = null
                            }
                        }
                        item {
                            Text(
                                "Makes quiet dialogue louder. Loud scenes may distort at +20 dB.",
                                color = Color(0xFF6A6A70), fontSize = 12.sp, lineHeight = 18.sp,
                                modifier = Modifier.padding(20.dp),
                            )
                        }
                    }
                    Panel.Sleep -> LazyColumn {
                        items(listOf(0, 15, 30, 45, 60)) { minutes ->
                            PanelRow(
                                label = if (minutes == 0) "Off" else "$minutes minutes",
                                selected = !sleepAtEnd && sleepMinutes == minutes,
                            ) {
                                sleepAtEnd = false
                                sleepMinutes = minutes
                                panel = null
                            }
                        }
                        item {
                            PanelRow(label = "End of episode", selected = sleepAtEnd) {
                                sleepMinutes = 0
                                sleepAtEnd = true
                                panel = null
                            }
                        }
                    }
                    Panel.CaptionTiming -> LazyColumn {
                        items(listOf(-2000, -1000, -500, -250, 0, 250, 500, 1000, 2000)) { ms ->
                            PanelRow(label = captionDelayLabel(ms), selected = captionDelay == ms) {
                                captionDelay = ms
                                // Redraw from the current moment with the new timing.
                                captionRenderers.delayUs = ms * 1000L
                                exo.seekTo(exo.currentPosition)
                                panel = null
                            }
                        }
                        item {
                            Text(
                                "Use this when captions appear before or after the words are spoken. It resets on the next episode.",
                                color = Color(0xFF6A6A70), fontSize = 12.sp, lineHeight = 18.sp,
                                modifier = Modifier.padding(20.dp),
                            )
                        }
                    }
                    Panel.AutoSkip -> LazyColumn {
                        items(listOf(true, false)) { on ->
                            PanelRow(label = if (on) "On" else "Off", selected = autoSkip == on) {
                                autoSkip = on
                                com.biaruuu.kiro.data.AppSettings.setAutoSkip(context, on)
                                panel = null
                            }
                        }
                        item {
                            Text(
                                "When on, Kiro skips the intro, outro and recap for you after a short countdown. Only parts that are confirmed for this exact episode are skipped; nothing is guessed.",
                                color = Color(0xFF6A6A70), fontSize = 12.sp, lineHeight = 18.sp,
                                modifier = Modifier.padding(20.dp),
                            )
                        }
                    }
                    Panel.Episodes -> {
                        val listState = androidx.compose.foundation.lazy.rememberLazyListState(
                            initialFirstVisibleItemIndex = episodes.indexOfFirst { it.number == current }.coerceAtLeast(0),
                        )
                        LazyColumn(state = listState) {
                            items(episodes.distinctBy { it.number }, key = { it.number }) { ep ->
                                EpisodeRow(ep, ep.number == current, ep.number in watchedEps) {
                                    if (guestBlocked()) {
                                        // Guests follow the host.
                                    } else if (ep.number in watchedEps && ep.number != current) {
                                        rewatchEp = ep.number
                                    } else {
                                        playEpisode(ep.number)
                                        panel = null
                                    }
                                }
                            }
                        }
                    }
                    Panel.Speed -> LazyColumn {
                        items(listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)) { s ->
                            PanelRow(
                                label = if (s == 1f) "Normal" else "${s}x",
                                selected = s == speed,
                            ) {
                                speed = s
                                com.biaruuu.kiro.data.AppSettings.setPlaySpeed(context, s)
                                exo.setPlaybackSpeed(s)
                                panel = null
                            }
                        }
                    }
                }
            }
        }
    }
}

/** "On time", "0.5 s later" or "1 s earlier". */
private fun captionDelayLabel(ms: Int): String {
    if (ms == 0) return "On time"
    val seconds = (kotlin.math.abs(ms) / 1000f).toString().removeSuffix(".0")
    return if (ms > 0) "$seconds s later" else "$seconds s earlier"
}

/** Distinct video heights the stream offers, tallest first. */
private fun videoHeights(tracks: Tracks): List<Int> {
    val out = sortedSetOf<Int>()
    tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }.forEach { g ->
        for (i in 0 until g.length) {
            val h = g.getTrackFormat(i).height
            if (g.isTrackSupported(i) && h > 0) out += h
        }
    }
    return out.toList().sortedDescending()
}

private const val AUTO_MAX_HEIGHT = 1080

/** 0 = Auto (adapts to the connection); otherwise the best track at or below that height. */
private fun applyQuality(exo: ExoPlayer, height: Int) {
    val p = exo.trackSelectionParameters.buildUpon()
    if (height == 0) p.setMaxVideoSize(Int.MAX_VALUE, AUTO_MAX_HEIGHT) else p.setMaxVideoSize(Int.MAX_VALUE, height)
    exo.trackSelectionParameters = p.build()
}

private fun isHdrPlaying(tracks: Tracks): Boolean = tracks.groups.any { group ->
    group.type == C.TRACK_TYPE_VIDEO && (0 until group.length).any { i ->
        val format = group.getTrackFormat(i)
        val transfer = format.colorInfo?.colorTransfer
        group.isTrackSelected(i) && (format.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION ||
            transfer == C.COLOR_TRANSFER_ST2084 || transfer == C.COLOR_TRANSFER_HLG)
    }
}

/** The phone's brightness setting as 0..1, where the slider starts. */
private fun systemBrightness(context: Context): Float =
    android.provider.Settings.System.getInt(context.contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS, 128)
        .coerceIn(0, 255) / 255f

private fun speedText(speed: Float): String = if (speed == speed.toInt().toFloat()) "${speed.toInt()}x" else "${speed}x"

@Composable
private fun Controls(
    series: String,
    title: String,
    episodeLine: String?,
    speed: Float,
    quality: Int,
    brightness: Float,
    onBrightness: (Float) -> Unit,
    onSpeed: () -> Unit,
    onQuality: () -> Unit,
    isPlaying: Boolean,
    buffering: Boolean,
    position: Long,
    duration: Long,
    hasNext: Boolean,
    skipSegments: List<com.biaruuu.kiro.data.SkipTimes.Segment>,
    onClose: () -> Unit,
    onMore: () -> Unit,
    onTogglePlay: () -> Unit,
    onBack10: () -> Unit,
    onForward10: () -> Unit,
    onSeekStart: () -> Unit,
    onSeekPreview: (Long) -> Unit,
    onSeekEnd: (Long) -> Unit,
    onTracks: () -> Unit,
    onEpisodes: () -> Unit,
    onNext: () -> Unit,
    onLock: () -> Unit,
    enterFullscreen: (() -> Unit)?,
    failed: Boolean,
    topExtra: @Composable () -> Unit = {},
) {
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().background(
            androidx.compose.ui.graphics.Brush.verticalGradient(
                0f to Color.Black.copy(alpha = 0.6f),
                0.35f to Color.Black.copy(alpha = 0.22f),
                0.65f to Color.Black.copy(alpha = 0.22f),
                1f to Color.Black.copy(alpha = 0.75f),
            ),
        ),
    ) {
        if (enterFullscreen != null) {
            // The small player on the watch page.
            Row(Modifier.fillMaxWidth().padding(4.dp)) {
                WatchIcon(R.drawable.player_back, "Back", onClick = onClose)
            }
            if (!failed) {
                Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(32.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    WatchIcon(R.drawable.player_replay_10, "Rewind 10 seconds", 32, onClick = onBack10)
                    if (buffering) com.biaruuu.kiro.ui.components.KiroSpinner(size = 48.dp)
                    else WatchIcon(
                        if (isPlaying) R.drawable.player_pause else R.drawable.player_play,
                        if (isPlaying) "Pause" else "Play", 48, onClick = onTogglePlay,
                    )
                    WatchIcon(R.drawable.player_forward_10, "Forward 10 seconds", 32, onClick = onForward10)
                }
            }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${formatTime(position)} / ${formatTime(duration)}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.weight(1f))
                    WatchIcon(R.drawable.player_fullscreen, "Fullscreen", onClick = enterFullscreen)
                }
                SeekBar(position, duration, skipSegments, onSeekStart, onSeekPreview, onSeekEnd,
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp), embedded = true)
            }
            return@BoxWithConstraints
        }
        // Fullscreen. A narrow (upright) screen drops the words and keeps the icons.
        val compact = maxHeight < 280.dp
        val narrow = maxWidth < 560.dp
        val screenWidth = maxWidth
        val sidePad = if (compact || narrow) 8.dp else 20.dp

        // Top bar: back and the episode on the left, settings and the screen lock on the right.
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = sidePad).padding(top = if (compact) 4.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WatchIcon(R.drawable.player_back, "Back", onClick = onClose)
            Text(episodeLine ?: series.ifBlank { title }, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
            topExtra()
            WatchIcon(R.drawable.player_settings, "Player settings", onClick = onMore)
            WatchIcon(R.drawable.player_lock_open, "Lock", onClick = onLock)
        }

        // Left side: screen brightness.
        if (!narrow) {
            BrightnessSlider(
                value = brightness,
                height = if (compact) 70.dp else 110.dp,
                onChange = onBrightness,
                modifier = Modifier.align(Alignment.CenterStart).padding(start = sidePad),
            )
        }

        // Centre: rewind 10, play / pause, forward 10.
        if (!failed) {
            Row(
                modifier = Modifier.align(Alignment.Center),
                horizontalArrangement = Arrangement.spacedBy((maxWidth * 0.12f).coerceIn(28.dp, 120.dp)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val side = if (compact) 36 else 44
                val middle = if (compact) 52 else 68
                BigButton(R.drawable.player_replay_10, "Rewind 10 seconds", side, onBack10)
                if (buffering) {
                    Box(Modifier.size((middle + 16).dp), contentAlignment = Alignment.Center) {
                        com.biaruuu.kiro.ui.components.KiroSpinner(size = middle.dp)
                    }
                } else {
                    BigButton(
                        if (isPlaying) R.drawable.player_pause else R.drawable.player_play,
                        if (isPlaying) "Pause" else "Play", middle, onTogglePlay,
                    )
                }
                BigButton(R.drawable.player_forward_10, "Forward 10 seconds", side, onForward10)
            }
        }

        // Bottom: the seek bar with the time left, then the labelled buttons spread across.
        Column(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .padding(horizontal = sidePad + 8.dp).padding(bottom = if (compact) 4.dp else 12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SeekBar(position, duration, skipSegments, onSeekStart, onSeekPreview, onSeekEnd, Modifier.weight(1f))
                Spacer(Modifier.width(12.dp))
                Text(formatTime((duration - position).coerceAtLeast(0L)), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
            // Icons sit above the words when the screen is too small for them side by side.
            val stacked = screenWidth < 760.dp
            val tr = com.biaruuu.kiro.ui.i18n.I18n::tr
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                BarButton(R.drawable.player_quality, "${tr("Quality")} (${if (quality == 0) "Auto" else "${quality}p"})", stacked, onQuality)
                BarButton(R.drawable.player_speed, "${tr("Speed")} (${speedText(speed)})", stacked, onSpeed)
                BarButton(R.drawable.player_episodes, "Episodes", stacked, onEpisodes)
                BarButton(R.drawable.player_subtitles, "Audio & Subtitles", stacked, onTracks)
                if (hasNext) BarButton(R.drawable.player_next, "Next Ep.", stacked, onNext)
            }
        }
    }
}

/** One labelled button in the bottom bar; each takes an equal share of the width. */
@Composable
private fun RowScope.BarButton(icon: Int, label: String, stacked: Boolean, onClick: () -> Unit) {
    val modifier = Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).clickable(onClick = onClick).heightIn(min = 44.dp).padding(horizontal = 4.dp)
    val image = @Composable { Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp)) }
    val words = @Composable {
        Text(label, color = Color.White, fontSize = if (stacked) 11.sp else 13.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (stacked) {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            image()
            words()
        }
    } else {
        Row(modifier, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            image()
            Spacer(Modifier.width(8.dp))
            words()
        }
    }
}

/** Sun above a thin upright bar, filled from the bottom. Tap or drag anywhere on it. */
@Composable
private fun BrightnessSlider(value: Float, height: androidx.compose.ui.unit.Dp, onChange: (Float) -> Unit, modifier: Modifier) {
    val change by rememberUpdatedState(onChange)
    // Never fully dark: the screen must stay readable enough to slide back up.
    fun pick(y: Float, full: Int) = change((1f - y / full).coerceIn(0.02f, 1f))
    Column(modifier.width(44.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(painterResource(R.drawable.player_brightness), contentDescription = "Brightness", tint = Color.White, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier.width(44.dp).height(height)
                .pointerInput(Unit) { detectTapGestures { pick(it.y, size.height) } }
                .pointerInput(Unit) {
                    detectDragGestures { event, _ ->
                        event.consume()
                        pick(event.position.y, size.height)
                    }
                },
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(Modifier.width(4.dp).fillMaxHeight().clip(CircleShape).background(Color.White.copy(alpha = 0.3f)))
            Box(Modifier.width(4.dp).fillMaxHeight(value.coerceIn(0f, 1f)).clip(CircleShape).background(Color.White))
        }
    }
}

/** The locked screen's button: a white circle with a lock, which becomes an "Unlock controls?" pill. */
@Composable
private fun LockedPrompt(asking: Boolean, onClick: () -> Unit) {
    val icon = @Composable { Icon(painterResource(R.drawable.player_lock), contentDescription = null, tint = Color.Black, modifier = Modifier.size(22.dp)) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (asking) {
            Row(
                Modifier.height(44.dp).clip(CircleShape).background(Color.White).clickable(onClick = onClick).padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                icon()
                Spacer(Modifier.width(8.dp))
                Text("Unlock controls?", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        } else {
            Box(Modifier.size(44.dp).clip(CircleShape).background(Color.White).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
                icon()
            }
        }
        Spacer(Modifier.height(8.dp))
        val shadow = TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color(0xCC000000), androidx.compose.ui.geometry.Offset(0f, 1f), 6f))
        Text("Screen Locked", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium, style = shadow)
        Text("Tap to Unlock", color = Color(0xFFC6C7CC), fontSize = 12.sp, style = shadow)
    }
}

/** A large centre control with room around it for the thumb. */
@Composable
private fun BigButton(icon: Int, description: String, size: Int, onClick: () -> Unit) {
    Box(Modifier.size((size + 16).dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), contentDescription = description, tint = Color.White, modifier = Modifier.size(size.dp))
    }
}

/** Thin line with white progress and a small white thumb. Tap or drag to seek. */
@Composable
private fun SeekBar(
    position: Long,
    duration: Long,
    skipSegments: List<com.biaruuu.kiro.data.SkipTimes.Segment>,
    onSeekStart: () -> Unit,
    onSeekPreview: (Long) -> Unit,
    onSeekEnd: (Long) -> Unit,
    modifier: Modifier = Modifier,
    embedded: Boolean = false,
) {
    val fraction = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val thumb = if (embedded) 12.dp else 18.dp
    BoxWithConstraints(
        modifier = modifier
            .height(if (embedded) 28.dp else 32.dp)
            .pointerInput(duration) {
                detectTapGestures { offset ->
                    if (duration > 0) {
                        onSeekEnd((offset.x / size.width * duration).toLong().coerceIn(0L, duration))
                    }
                }
            }
            .pointerInput(duration) {
                var last = 0L
                detectDragGestures(
                    onDragStart = { offset ->
                        onSeekStart()
                        last = if (duration > 0) (offset.x / size.width * duration).toLong().coerceIn(0L, duration) else 0L
                        onSeekPreview(last)
                    },
                    onDragEnd = { onSeekEnd(last) },
                    onDragCancel = { onSeekEnd(last) },
                    onDrag = { change, _ ->
                        change.consume()
                        if (duration > 0) {
                            last = (change.position.x / size.width * duration).toLong().coerceIn(0L, duration)
                            onSeekPreview(last)
                        }
                    },
                )
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val travel = maxWidth - thumb
        Box(modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.25f)))
        // Amber stretches on the line mark what can be skipped (intro, outro, recap).
        if (duration > 0) {
            val usable = maxWidth - thumb
            for (seg in skipSegments) {
                val from = (seg.start * 1000 / duration).toFloat().coerceIn(0f, 1f)
                val to = (seg.end * 1000 / duration).toFloat().coerceIn(from, 1f)
                Box(
                    modifier = Modifier
                        .padding(start = thumb / 2 + usable * from)
                        .width(usable * (to - from))
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(SkipMarker),
                )
            }
        }
        Box(modifier = Modifier.width(thumb / 2 + travel * fraction).height(4.dp).clip(CircleShape).background(KiroBlue))
        Box(
            modifier = Modifier
                .padding(start = travel * fraction)
                .size(thumb)
                .clip(CircleShape)
                .background(KiroBlue),
        )
    }
}

@Composable
private fun SidePanel(title: String, onClose: () -> Unit, wide: Boolean = false, content: @Composable () -> Unit) {
    val shown = remember { androidx.compose.animation.core.MutableTransitionState(false).apply { targetState = true } }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.7f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose),
    ) {
        // The panel grows with the screen (phones, tablets, fold-outs) instead of a fixed width.
        val panelWidth = if (wide) (maxWidth * 0.5f).coerceIn(380.dp, 560.dp) else (maxWidth * 0.42f).coerceIn(300.dp, 440.dp)
        AnimatedVisibility(
            visibleState = shown,
            enter = androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(220)) { it } + fadeIn(),
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(panelWidth)
                    .background(Color(0xFF141519))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
                    .padding(top = 12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    if (title.isEmpty()) Spacer(Modifier.weight(1f))
                    Icon(
                        painter = painterResource(R.drawable.player_close),
                        contentDescription = "Close",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp).clip(CircleShape).clickable(onClick = onClose),
                    )
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF222226)))
                content()
            }
        }
    }
}

/**
 * Episodes shelf over the paused picture: the show's name, then a row of episode cards (picture,
 * "1. Title", length). The one playing has a white outline. Cards size themselves to the screen.
 */
@Composable
private fun EpisodeShelf(
    heading: String,
    season: com.biaruuu.kiro.ui.detail.SeasonChoice?,
    episodes: List<EpisodeInfo>,
    current: Int,
    watched: Set<Int>,
    onClose: () -> Unit,
    onPick: (EpisodeInfo) -> Unit,
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.8f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose),
    ) {
        val card = (maxWidth / (if (maxWidth >= 700.dp) 3.4f else 2.3f)).coerceIn(150.dp, 300.dp)
        val state = androidx.compose.foundation.lazy.rememberLazyListState(
            initialFirstVisibleItemIndex = episodes.indexOfFirst { it.number == current }.coerceAtLeast(0),
        )
        val descLines = if (maxWidth >= 700.dp) 4 else 3
        Column(Modifier.align(Alignment.Center).fillMaxWidth()) {
            Text(
                heading,
                color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 24.dp, end = 64.dp, bottom = 16.dp),
            )
            androidx.compose.foundation.lazy.LazyRow(
                state = state,
                contentPadding = PaddingValues(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(episodes.distinctBy { it.number }, key = { it.number }) { ep ->
                    val playing = ep.number == current
                    Column(
                        modifier = Modifier
                            .width(card)
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onPick(ep) },
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF18181B))
                                .then(if (playing) Modifier.border(2.dp, Color.White, RoundedCornerShape(8.dp)) else Modifier),
                        ) {
                            if (!ep.thumbnailUrl.isNullOrEmpty()) {
                                coil.compose.AsyncImage(
                                    model = ep.thumbnailUrl, contentDescription = null,
                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize().padding(if (playing) 3.dp else 0.dp).clip(RoundedCornerShape(if (playing) 6.dp else 8.dp)),
                                )
                            }
                            if (ep.number in watched) com.biaruuu.kiro.ui.components.WatchedBadge(Modifier.align(Alignment.TopStart))
                        }
                        Text(
                            watchHeading(ep, season, prefix = false),
                            color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 10.dp),
                        )
                        if (ep.durationMinutes > 0) {
                            Text("${ep.durationMinutes}m", color = Color(0xFF9A9AA2), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
                        }
                        val plot = ep.overview
                        if (!plot.isNullOrBlank()) {
                            Text(
                                plot.replace(Regex("<[^>]*>"), "").trim(),
                                color = Color(0xFF9A9AA2), fontSize = 12.sp, lineHeight = 17.sp,
                                maxLines = descLines, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                }
            }
        }
        Icon(
            painter = painterResource(R.drawable.fluent_dismiss_regular),
            contentDescription = "Close",
            tint = Color.White,
            modifier = Modifier.align(Alignment.TopEnd).padding(16.dp).size(24.dp).clip(CircleShape).clickable(onClick = onClose),
        )
    }
}

/** One episode like the Netflix list: thumbnail, "1. Title", length, and the plot. */
@Composable
private fun EpisodeRow(ep: EpisodeInfo, playing: Boolean, watched: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (playing) Color(0xFF18181B) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Box(
            modifier = Modifier
                .width(150.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF262628)),
            contentAlignment = Alignment.Center,
        ) {
            if (!ep.thumbnailUrl.isNullOrEmpty()) {
                coil.compose.AsyncImage(
                    model = ep.thumbnailUrl,
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f))
                    .border(1.dp, Color.White.copy(alpha = 0.8f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.fluent_play_filled),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
            }
            if (watched) com.biaruuu.kiro.ui.components.WatchedBadge(Modifier.align(Alignment.TopStart))
            if (playing) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(Color.White),
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    ep.heading,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (ep.durationMinutes > 0) {
                    Text(
                        "${ep.durationMinutes}m",
                        color = Color(0xFFB3B3B3),
                        fontSize = 12.sp,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
            val plot = ep.overview
            if (!plot.isNullOrBlank()) {
                Text(
                    plot,
                    color = Color(0xFFB3B3B3),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun PanelRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onClick).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = if (selected) KiroBlue else Color.White, fontSize = 15.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f))
        if (selected) Icon(painterResource(R.drawable.player_check), contentDescription = "Selected", tint = KiroBlue, modifier = Modifier.size(22.dp))
    }
}

/**
 * Audio & Subtitles as a dark rounded card with two columns. Picks are held until Apply;
 * Cancel (or the X) closes without changing anything.
 */
@Composable
private fun TracksDialog(
    exo: ExoPlayer,
    tracks: Tracks,
    languages: List<String>,
    currentLanguage: String,
    onPickLanguage: (String) -> Unit,
    onClose: () -> Unit,
) {
    class Choice(val label: String, val group: Tracks.Group?, val index: Int, val selected: Boolean)

    fun build(type: Int, withOff: Boolean): List<Choice> {
        val out = mutableListOf<Choice>()
        val groups = tracks.groups.filter { it.type == type }
        if (withOff) out += Choice("Off", null, -1, groups.none { it.isSelected })
        val fallback = if (type == C.TRACK_TYPE_AUDIO) "Audio" else "Subtitles"
        var n = 0
        groups.forEach { group ->
            for (i in 0 until group.length) {
                if (!group.isTrackSupported(i)) continue
                n++
                val format = group.getTrackFormat(i)
                val name = format.label
                    ?: format.language?.let { Locale.forLanguageTag(it).displayLanguage }?.takeIf { it.isNotBlank() }
                    ?: "$fallback $n"
                out += Choice(name, group, i, group.isTrackSelected(i))
            }
        }
        return out
    }

    val ctx = LocalContext.current
    val audio = remember(tracks) { build(C.TRACK_TYPE_AUDIO, false) }
    val subs = remember(tracks) { build(C.TRACK_TYPE_TEXT, true) }
    // When the episode has a Japanese and an English stream, the Audio list is just those two
    // languages (English is the dub, Japanese the original); choosing one switches stream.
    val twoLanguages = languages.size > 1 || languages.firstOrNull().let { it != null && it != "Japanese" }
    var pickLanguage by remember { mutableIntStateOf(languages.indexOf(currentLanguage).coerceAtLeast(0)) }
    var pickAudio by remember(tracks) { mutableIntStateOf(audio.indexOfFirst { it.selected }.coerceAtLeast(0)) }
    var pickSub by remember(tracks) { mutableIntStateOf(subs.indexOfFirst { it.selected }.coerceAtLeast(0)) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.7f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 780.dp).fillMaxWidth()
                .fillMaxHeight(0.88f)
                .clip(RoundedCornerShape(topStart=16.dp,topEnd=16.dp))
                .background(Color(0xFF141519))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { },
        ) {
            Column(modifier = Modifier.fillMaxSize().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 16.dp)) {
                Row(modifier = Modifier.weight(1f)) {
                    if (twoLanguages) {
                        TrackColumn("Audio", languages, pickLanguage, { pickLanguage = it }, Modifier.weight(1f))
                    } else {
                        TrackColumn("Audio", audio.map { it.label }, pickAudio, { pickAudio = it }, Modifier.weight(1f))
                    }
                    Spacer(Modifier.width(24.dp))
                    TrackColumn("Subtitles", subs.map { it.label }, pickSub, { pickSub = it }, Modifier.weight(1f))
                    Spacer(Modifier.width(28.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Cancel",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(24.dp))
                            .border(1.dp, Color(0xFF3A3A3F), RoundedCornerShape(24.dp))
                            .clickable(onClick = onClose)
                            .padding(horizontal = 22.dp, vertical = 10.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "Apply",
                        color = Color.Black,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(24.dp))
                            .background(KiroBlue)
                            .clickable {
                                if (twoLanguages && languages.getOrNull(pickLanguage) != currentLanguage) {
                                    onPickLanguage(languages[pickLanguage])
                                    return@clickable
                                }
                                val params = exo.trackSelectionParameters.buildUpon()
                                audio.getOrNull(pickAudio)?.takeIf { !twoLanguages }?.group?.let { g ->
                                    params.setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                                    params.setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, audio[pickAudio].index))
                                }
                                subs.getOrNull(pickSub)?.let { c ->
                                    if (c.group == null) {
                                        params.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                        com.biaruuu.kiro.data.AppSettings.setSubtitlePref(ctx, "off")
                                    } else {
                                        com.biaruuu.kiro.data.AppSettings.setSubtitlePref(
                                            ctx, c.group.getTrackFormat(c.index).language ?: "",
                                        )
                                        params.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                        params.setPreferredTextLanguage(c.group.getTrackFormat(c.index).language)
                                        params.setOverrideForType(TrackSelectionOverride(c.group.mediaTrackGroup, c.index))
                                    }
                                }
                                exo.trackSelectionParameters = params.build()
                                onClose()
                            }
                            .padding(horizontal = 26.dp, vertical = 10.dp),
                    )
                }
            }
            Icon(
                painter = painterResource(R.drawable.fluent_dismiss_regular),
                contentDescription = "Close",
                tint = Color(0xFFB4B4BA),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onClose),
            )
        }
    }
}

@Composable
private fun TrackColumn(title: String, labels: List<String>, picked: Int, onPick: (Int) -> Unit, modifier: Modifier) {
    Column(modifier = modifier) {
        Text(title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 20.dp, bottom = 8.dp))
        if (labels.isEmpty()) {
            Text("None available", color = Color(0xFF8E8E93), fontSize = 14.sp, modifier = Modifier.padding(start = 40.dp, top = 8.dp))
        }
        LazyColumn {
            items(labels.size) { i ->
                PanelRow(label = labels[i], selected = i == picked) { onPick(i) }
            }
        }
    }
}

private val SkipMarker = Color(0xFF86BEFF)

@Composable
private fun MenuRow(icon: Int, label: String, value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
        Text(label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f).padding(horizontal = 16.dp))
        Text(value, color = KiroBlue, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 130.dp))
        Icon(painterResource(R.drawable.player_chevron), contentDescription = null, tint = Color(0xFF8E8F96),
            modifier = Modifier.padding(start = 6.dp).size(20.dp))
    }
}

/**
 * Subtitle style as a list: FONT (each name shown in its own typeface), SIZE, BACKGROUND and TEXT
 * STYLE, with the chosen row ticked. Changes are saved and applied to the captions at once.
 */
@Composable
private fun SubtitleStylePanel(style: SubtitleStyle, onChange: (SubtitleStyle) -> Unit) {
    val context = LocalContext.current
    val trebuchet = remember { FontFamily(SubtitleOptions.typeface(context, SubtitleOptions.TREBUCHET)) }

    androidx.compose.material3.ProvideTextStyle(TextStyle(fontFamily = trebuchet)) {
    Column(Modifier.fillMaxSize()) {
    CaptionPreview(style)
    LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
        item { SectionLabel("Font") }
        items(SubtitleOptions.fonts) { font ->
            val selected = style.font == font
            val typeface = remember(font) { SubtitleOptions.typeface(context, font) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onChange(style.copy(font = font)) }
                    .padding(horizontal = 20.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    font,
                    color = if (selected) Color.White else Color(0xFF9A9AA2),
                    fontFamily = FontFamily(typeface),
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (selected) Box(Modifier.padding(start = 8.dp).size(6.dp).clip(CircleShape).background(Color.White))
            }
        }

        item { SectionLabel("Dialogue") }
        item {
            Chips(DialogueMode.entries.map { it.label }, style.dialogue.ordinal) {
                onChange(style.copy(dialogue = DialogueMode.entries[it]))
            }
            Text(when (style.dialogue) {
                DialogueMode.SMART -> "Italicize only the words marked by the subtitle track."
                DialogueMode.REGULAR -> "Keep all dialogue upright."
                DialogueMode.ITALIC -> "Italicize all dialogue."
            }, color = MutedText, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
        }
        item { SectionLabel("Size") }
        item { Chips(SubtitleOptions.sizes.map { it.first }, style.size) { onChange(style.copy(size = it)) } }
        item {
            val presets = listOf(12, 20, 26)
            SectionLabel("Outline thickness · ${style.strokePercent}%")
            Chips(listOf("Thin", "Medium", "Thick", "Custom"),
                presets.indexOf(style.strokePercent).takeIf { it >= 0 } ?: 3) {
                onChange(style.copy(strokePercent = presets.getOrElse(it) { 20 }))
            }
            CaptionSlider(style.strokePercent, 8..32, 1) { onChange(style.copy(strokePercent = it)) }
        }
        item {
            SectionLabel("Bottom margin · ${style.bottomPermille / 10f}%")
            CaptionSlider(style.bottomPermille, 20..400, 5) { onChange(style.copy(bottomPermille = it)) }
        }
        item {
            SectionLabel("Subtitle delay · ${style.delayMs} ms")
            CaptionSlider(style.delayMs, -5000..5000, 100) { onChange(style.copy(delayMs = it)) }
        }
        item {
            Text("Reset subtitle settings", color = KiroBlue, fontSize = 14.sp,
                modifier = Modifier.clickable { onChange(SubtitleStyle()) }.padding(20.dp))
        }
        item { SectionLabel("Background") }
        item {
            Chips(SubtitleOptions.backgrounds.map { it.first }, style.background) { onChange(style.copy(background = it)) }
        }
        item { SectionLabel("Animation") }
        item { Chips(listOf("Fade", "None"), if (style.fade) 0 else 1) { onChange(style.copy(fade = it == 0)) } }
        item { SectionLabel("Outline colour") }
        item { Chips(SubtitleOptions.outlineColors.map { it.first }, style.outline) { onChange(style.copy(outline = it)) } }
        item { SectionLabel("Text style") }
        item { Chips(SubtitleOptions.edges.map { it.first }, style.edge) { onChange(style.copy(edge = it)) } }
        item { Spacer(Modifier.height(16.dp)) }
    }
    }
    }
}

/** The source on this phone that matches what the host uses: same provider and audio, else same audio. -1 if none. */
private fun hostSourceIndex(list: List<StreamSource>, h: com.biaruuu.kiro.data.WatchParty.Settings): Int {
    if (list.isEmpty()) return -1
    // 1. The very same stream address the host plays.
    val url = hostSrc(h)?.url
    if (url != null) {
        val same = list.indexOfFirst { it.url == url }
        if (same >= 0) return same
    }
    if (h.provider.isNotBlank()) {
        val exact = list.indexOfFirst { it.providerName == h.provider && (h.audio.isBlank() || audioLanguage(it) == h.audio) }
        if (exact >= 0) return exact
        // 2. Same provider (any of its servers) in the same language.
        val family = h.provider.substringBefore(" · ")
        val sameProvider = list.indexOfFirst { it.providerName.substringBefore(" · ") == family && (h.audio.isBlank() || audioLanguage(it) == h.audio) }
        if (sameProvider >= 0) return sameProvider
    }
    if (h.audio.isNotBlank()) {
        val byAudio = list.indexOfFirst { audioLanguage(it) == h.audio }
        if (byAudio >= 0) return byAudio
    }
    return -1
}

/** The stream the host says it plays, if the address can be opened from another phone. */
private fun hostSrc(h: com.biaruuu.kiro.data.WatchParty.Settings): com.biaruuu.kiro.data.stream.StreamSource? {
    if (h.src.isBlank()) return null
    return try {
        val o = org.json.JSONObject(h.src)
        val url = o.optString("u").takeIf { it.startsWith("http") && !it.startsWith("http://127.0.0.1") } ?: return null
        val hd = o.optJSONObject("hd")
        val headers = LinkedHashMap<String, String>()
        hd?.keys()?.forEach { k -> headers[k] = hd.optString(k) }
        val subs = ArrayList<com.biaruuu.kiro.data.stream.SubtitleTrack>()
        val st = o.optJSONArray("st")
        if (st != null) for (i in 0 until st.length()) {
            val t = st.optJSONObject(i) ?: continue
            subs.add(com.biaruuu.kiro.data.stream.SubtitleTrack(t.optString("u"), t.optString("l"), t.optString("g"), t.optString("m")))
        }
        com.biaruuu.kiro.data.stream.StreamSource(o.optString("n"), url, o.optInt("h", 0), o.optBoolean("l", true), subs, o.optString("a"))
            .withHeaders(headers)
    } catch (_: Exception) {
        null
    }
}

@Composable
private fun CaptionSlider(value: Int, range: IntRange, step: Int, onChange: (Int) -> Unit) {
    androidx.compose.material3.Slider(
        value = value.toFloat(),
        onValueChange = { next ->
            val rounded = Math.round(next / step) * step
            if (rounded != value) onChange(rounded.coerceIn(range))
        },
        valueRange = range.first.toFloat()..range.last.toFloat(),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        colors = androidx.compose.material3.SliderDefaults.colors(thumbColor = KiroBlue, activeTrackColor = KiroBlue),
    )
}

/** Host side: the stream in use as a small JSON note (cached caption files are shared by their original address). */
private fun encodeSrc(s: com.biaruuu.kiro.data.stream.StreamSource): String {
    if (!s.url.startsWith("http") || s.url.startsWith("http://127.0.0.1")) return ""
    val o = org.json.JSONObject().put("n", s.providerName).put("u", s.url).put("h", s.height).put("l", s.isHls).put("a", s.audio)
    o.put("hd", org.json.JSONObject(s.headers as Map<*, *>))
    val st = org.json.JSONArray()
    for (t in s.subtitles) {
        val u = t.url
        if (u.startsWith("http")) st.put(org.json.JSONObject().put("u", u).put("l", t.label).put("g", t.language).put("m", t.mimeType))
    }
    o.put("st", st)
    return o.toString().takeIf { it.length <= 6000 } ?: ""
}

/** Guest side: the host's own stream goes first in the list when this phone's lookup did not return it. */
private fun withHostSource(list: List<StreamSource>, h: com.biaruuu.kiro.data.WatchParty.Settings): List<StreamSource> {
    val host = hostSrc(h) ?: return list
    return if (list.any { it.url == host.url }) list else listOf(host) + list
}

/** Japanese for the original, Filipino for the developer's own dub, English for every other dub. */
private val audioFix = java.util.concurrent.ConcurrentHashMap<String, String>()

private fun audioLanguage(s: com.biaruuu.kiro.data.stream.StreamSource): String = audioFix[s.url] ?: when {
    !s.isDub -> "Japanese"
    s.providerName.startsWith("Filipino") -> "Filipino"
    else -> "English"
}

/** A live sample of the captions, pinned above the options so every change shows at once. */
@Composable
private fun CaptionPreview(style: SubtitleStyle) {
    // The very same view the player uses, so the preview is exactly what you will see.
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF3F6FA8)),
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx -> OutlinedCaptionView(ctx).apply {
                setCues(listOf(androidx.media3.common.text.Cue.Builder()
                    .setText("I can <i>finally</i> hear you.\n<i>Did you hear that?</i>").build()))
            } },
            update = { v -> v.applyKiroStyle(v.context, style) },
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        color = MutedText,
        fontSize = 12.sp,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp),
    )
}

/** One-line choice: pills, the chosen one filled white. Scrolls sideways if the panel is narrow. */
@Composable
private fun Chips(labels: List<String>, selected: Int, onPick: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        labels.forEachIndexed { i, label ->
            val on = i == selected
            Text(
                label,
                color = if (on) Color.Black else Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .then(if (on) Modifier.background(Color.White) else Modifier.border(1.dp, Color(0xFF2E2E33), RoundedCornerShape(20.dp)))
                    .clickable { onPick(i) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun PartyButton(label: String, filled: Boolean, onClick: () -> Unit) {
    Text(
        label,
        color = if (filled) Color.Black else Color.White,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .then(if (filled) Modifier.background(Color.White) else Modifier.border(1.dp, Color(0xFF3A3A3F), RoundedCornerShape(24.dp)))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
    )
}

@Composable
private fun unmeteredTransport(context: Context): Boolean {
    val cm = remember { context.getSystemService(android.net.ConnectivityManager::class.java) }
    fun allowed(): Boolean {
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return !caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) &&
            (caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET))
    }
    val permitted = remember { mutableStateOf(allowed()) }
    DisposableEffect(cm) {
        val callback = object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) { permitted.value = allowed() }
            override fun onLost(network: android.net.Network) { permitted.value = allowed() }
            override fun onCapabilitiesChanged(network: android.net.Network, caps: android.net.NetworkCapabilities) {
                permitted.value = allowed()
            }
        }
        cm?.registerDefaultNetworkCallback(callback)
        onDispose { cm?.unregisterNetworkCallback(callback) }
    }
    return permitted.value
}

