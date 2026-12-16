package com.biaruuu.kiro.ui

import com.biaruuu.kiro.ui.theme.KiroText
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ime
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Scaffold
import com.biaruuu.kiro.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.toMutableStateList
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.Anime
import com.biaruuu.kiro.ui.auth.AuthGate
import com.biaruuu.kiro.ui.me.MeScreen
import com.biaruuu.kiro.ui.me.SettingsPage
import com.biaruuu.kiro.ui.components.KiroBottomBar
import com.biaruuu.kiro.ui.components.KiroSideRail
import com.biaruuu.kiro.ui.components.NavDestination
import com.biaruuu.kiro.ui.detail.DetailScreen
import com.biaruuu.kiro.ui.detail.MoreDetailScreen
import com.biaruuu.kiro.ui.home.HomeScreen
import com.biaruuu.kiro.ui.library.LibraryScreen
import com.biaruuu.kiro.ui.player.WatchScreen
import com.biaruuu.kiro.ui.theme.KiroBackground
import com.biaruuu.kiro.ui.theme.KiroAccent
import com.biaruuu.kiro.ui.theme.LocalDimens
import com.biaruuu.kiro.ui.theme.WindowClass
import com.biaruuu.kiro.ui.theme.dimensFor
import kotlinx.coroutines.delay

private const val TAB_HOME = 0
private const val TAB_SEARCH = 1
private const val TAB_COMMUNITY = 2
private const val TAB_LIBRARY = 3
private const val TAB_ME = 4
private const val TAB_SIMULCAST = 5

/** Bottom bar order: tab ids from left to right. Community is reached from Account. */
private val BarTabs = listOf(TAB_HOME, TAB_LIBRARY, TAB_SEARCH, TAB_SIMULCAST, TAB_ME)

private val Destinations = listOf(
    NavDestination("Home", R.drawable.fluent_home_regular, R.drawable.fluent_home_filled),
    NavDestination("My Lists", R.drawable.ic_bookmark_outline, R.drawable.ic_bookmark_outline),
    NavDestination("Browse", R.drawable.ic_browse_grid, R.drawable.ic_browse_grid),
    NavDestination("Schedule", R.drawable.fluent_calendar_regular, R.drawable.fluent_calendar_filled),
    NavDestination("Account", R.drawable.fluent_emoji_regular, R.drawable.fluent_emoji_filled, avatar = true),
)

@Composable
fun KiroApp() {
    // Sizes are recomputed whenever the window changes (rotation, split-screen, foldables).
    val widthDp = LocalConfiguration.current.screenWidthDp
    val dims = remember(widthDp) { dimensFor(widthDp) }

    CompositionLocalProvider(LocalDimens provides dims) {
        var showSplash by rememberSaveable { mutableStateOf(true) }
        LaunchedEffect(Unit) {
            if (showSplash) {
                delay(1200)
                showSplash = false
            }
        }

        if (showSplash) SplashScreen() else Box(Modifier.fillMaxSize()) {
            AuthGate {
                Box(Modifier.fillMaxSize()) {
                    KiroScaffold()
                    com.biaruuu.kiro.ui.components.LiveAnnouncementOverlay()
                    com.biaruuu.kiro.ui.community.CommunityMentionPopup()
                    LiveChannel()
                }
            }
            // An old version cannot be used: this page covers everything until the app is updated.
            UpdateGate()
        }
    }
}

/** Keeps the live channel to the server open while the app is on screen. */
@Composable
private fun LiveChannel() {
    val context = LocalContext.current
    // The server learns who this phone is (for @mentions) as soon as the profile is known or changes.
    val me by com.biaruuu.kiro.data.ProfileRepository.profile.collectAsState()
    val auth by com.biaruuu.kiro.data.auth.AuthRepository.state.collectAsState()
    LaunchedEffect(me.username, me.avatar, me.decoration, me.nameFont, auth) { com.biaruuu.kiro.data.CommunityChat.identify() }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(owner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_START -> com.biaruuu.kiro.data.GlobalSocket.start(context)
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> com.biaruuu.kiro.data.GlobalSocket.stop()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        if (owner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
            com.biaruuu.kiro.data.GlobalSocket.start(context)
        }
        onDispose {
            owner.lifecycle.removeObserver(observer)
            com.biaruuu.kiro.data.GlobalSocket.stop()
        }
    }
}

/** Just the logo, centered on the dark background, fading in (like Laftel's launch screen). */
@Composable
private fun SplashScreen() {
    val alpha = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) { alpha.animateTo(1f, androidx.compose.animation.core.tween(450)) }
    Box(
        modifier = Modifier.fillMaxSize().background(KiroBackground),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(R.drawable.ic_kiro_logo),
            contentDescription = "Kiro",
            modifier = Modifier.width(112.dp).graphicsLayer { this.alpha = alpha.value },
        )
    }
}

@Composable
private fun KiroScaffold() {
    val context = LocalContext.current
    val dims = LocalDimens.current
    val useRail = dims.windowClass != WindowClass.Compact
    var tab by rememberSaveable { mutableIntStateOf(TAB_HOME) }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val selectTab: (Int) -> Unit = { picked ->
        if (picked != tab) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
        tab = picked
    }

    // Offline: say so, and start on the downloads when the app opens without internet.
    val online by com.biaruuu.kiro.data.Connectivity.online.collectAsState()
    var openDownloadsKey by rememberSaveable { mutableIntStateOf(0) }
    var offlineJumped by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        com.biaruuu.kiro.data.Connectivity.start(context)
        com.biaruuu.kiro.data.MyListStore.dropLegacyStatus(context)
        com.biaruuu.kiro.data.MyListStore.dropLegacyRatings(context)
        com.biaruuu.kiro.ui.i18n.I18n.init(context)
        if (!offlineJumped) {
            offlineJumped = true
            if (!com.biaruuu.kiro.data.Connectivity.isOnline(context)) {
                tab = TAB_LIBRARY
                openDownloadsKey++
            }
        }
    }

    // Hoisted so scroll position survives switching tabs.
    val homeListState: LazyListState = rememberLazyListState()
    val searchGridState = rememberLazyGridState()

    // Detail pages stack on top of the tabs: "d:ID" is a details page, "m:ID" its full Detail page.
    val backStack = rememberSaveable(
        saver = listSaver<MutableList<String>, String>(
            save = { it.toList() },
            restore = { it.toMutableStateList() },
        ),
    ) { mutableStateListOf<String>() }

    // Popping an empty stack (a second tap while a page is sliding out) must never crash.
    val popTop: () -> Unit = { if (backStack.isNotEmpty()) backStack.removeAt(backStack.lastIndex) }
    val onAnimeClick: (Anime) -> Unit = { backStack.add("d:${it.id}") }
    // In a watch party the host's choice plays in the room page, so a normal "play" is redirected there.
    val partyToastContext = LocalContext.current
    val openRoute: (String) -> Unit = { route ->
        val party = com.biaruuu.kiro.data.WatchParty.session.value
        if (route.startsWith("p:") && route.count { it == ':' } <= 2 && party != null) {
            val parts = route.split(":")
            if (party.host) {
                com.biaruuu.kiro.data.WatchParty.select(parts[1].toIntOrNull() ?: 0, parts.getOrNull(2)?.toIntOrNull() ?: 1)
                val at = backStack.indexOf("room")
                if (at >= 0) { while (backStack.size > at + 1) popTop() } else backStack.add("room")
            } else {
                com.biaruuu.kiro.ui.components.KiroToast.show("In a watch party the host picks what to watch. Leave the room to watch on your own.", com.biaruuu.kiro.ui.components.KiroToast.Kind.Info)
            }
        } else if (route == "room" && backStack.contains("room")) {
            while (backStack.lastOrNull() != "room") popTop()
        } else {
            backStack.add(route)
        }
    }
    BackHandler(enabled = backStack.isNotEmpty()) { popTop() }

    // After an update: show what changed once. From the update notification: show the new version.
    LaunchedEffect(Unit) {
        if (com.biaruuu.kiro.data.UpdateChecker.consumeJustUpdated(context)) backStack.add("s:whatsnew-current")
    }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val releaseUnread by com.biaruuu.kiro.data.UpdateChecker.unread.collectAsState()
    val announcementUnread by com.biaruuu.kiro.data.Announcements.unread.collectAsState()
    val hasUnread = releaseUnread || announcementUnread
    // Achievements: announce a badge the moment it is earned.
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            while (true) {
                val fresh = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    com.biaruuu.kiro.data.Achievements.checkNew(context)
                }
                if (fresh.isNotEmpty()) {
                    com.biaruuu.kiro.ui.components.KiroToast.show(
                        if (fresh.size == 1) "Achievement unlocked: ${fresh[0].title}" else "${fresh.size} achievements unlocked",
                        com.biaruuu.kiro.ui.components.KiroToast.Kind.Success,
                    )
                }
                delay(20_000L)
            }
        }
    }
    LaunchedEffect(Unit) {
        com.biaruuu.kiro.data.Announcements.start(context)
        com.biaruuu.kiro.data.Designs.start(context)
    }

    // Presence: while a signed-in user has Kiro open, the developer's admin panel sees them online
    // and what they watch. It is refreshed every 30 seconds and when the title changes.
    val authState by com.biaruuu.kiro.data.auth.AuthRepository.state.collectAsState()
    val signedInUid = (authState as? com.biaruuu.kiro.data.auth.AuthState.SignedIn)?.uid
    val watchingNow by com.biaruuu.kiro.data.Presence.watching.collectAsState()
    val myName by com.biaruuu.kiro.data.ProfileRepository.profile.collectAsState()
    LaunchedEffect(lifecycleOwner, signedInUid) {
        if (signedInUid.isNullOrEmpty()) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            try {
                while (true) {
                    com.biaruuu.kiro.data.Presence.write(signedInUid, true)
                    kotlinx.coroutines.delay(30_000L)
                }
            } finally {
                com.biaruuu.kiro.data.Presence.write(signedInUid, false)
            }
        }
    }
    LaunchedEffect(authState, myName.username, myName.avatar, myName.bio, myName.decoration, myName.nameFont) {
        if (com.biaruuu.kiro.data.Admin.isAdmin(authState) && myName.username.isNotBlank()) {
            com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("meta").document("admin").set(
                hashMapOf(
                    "username" to myName.username, "bio" to myName.bio, "avatar" to myName.avatar,
                    "email" to com.biaruuu.kiro.data.Admin.EMAIL,
                    "decoration" to myName.decoration, "nameFont" to myName.nameFont,
                ),
            )
        }
    }
    LaunchedEffect(watchingNow, myName.username) {
        if (!signedInUid.isNullOrEmpty()) com.biaruuu.kiro.data.Presence.write(signedInUid, true)
    }
    // A tap on a "new episode" notification opens that anime.
    val deepLink by com.biaruuu.kiro.data.DeepLink.request.collectAsState()
    LaunchedEffect(deepLink) {
        deepLink?.let {
            if (it.startsWith("t:")) {
                // App icon shortcuts open a tab.
                backStack.clear()
                when (it) {
                    "t:schedule" -> backStack.add("sched")
                    "t:downloads" -> { tab = TAB_LIBRARY; openDownloadsKey++ }
                    else -> tab = TAB_LIBRARY
                }
            } else {
                openRoute(it)
            }
            com.biaruuu.kiro.data.DeepLink.request.value = null
        }
    }
    val updateRequest by com.biaruuu.kiro.data.UpdateChecker.request.collectAsState()
    LaunchedEffect(updateRequest) {
        if (updateRequest != null) {
            backStack.add(if (updateRequest == "notifications") "s:notifications" else "s:whatsnew-$updateRequest")
            com.biaruuu.kiro.data.UpdateChecker.request.value = null
        }
    }
    // Android 13+ needs permission before the update notification can be shown; ask once.
    val askNotifications = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { }
    LaunchedEffect(Unit) {
        val prefs = context.getSharedPreferences("kiro_update", android.content.Context.MODE_PRIVATE)
        if (android.os.Build.VERSION.SDK_INT >= 33 && !prefs.getBoolean("asked_notifications", false) &&
            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            prefs.edit().putBoolean("asked_notifications", true).apply()
            askNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
    com.biaruuu.kiro.ui.party.PartyRuntime()
    // The Community tab shows a dot while a mention is waiting; open requests (from a pop-up) jump to it.
    val unreadMention by com.biaruuu.kiro.data.CommunityChat.unreadMention.collectAsState()
    val unreadCount by com.biaruuu.kiro.data.CommunityChat.unreadCount.collectAsState()
    val navItems = remember(unreadMention, unreadCount) { Destinations.mapIndexed { i, d -> if (i == BarTabs.indexOf(TAB_ME)) d.copy(badge = unreadMention, count = unreadCount) else d } }
    val openRequest by com.biaruuu.kiro.data.CommunityChat.openRequest.collectAsState()
    LaunchedEffect(openRequest) { if (openRequest > 0) { backStack.clear(); tab = TAB_COMMUNITY } }
    Scaffold(
        containerColor = KiroBackground,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            val selectBar = com.biaruuu.kiro.ui.library.HistorySelect.bar.value
            if (!useRail && tab == TAB_LIBRARY && selectBar != null) {
                com.biaruuu.kiro.ui.theme.CrunchyrollType { com.biaruuu.kiro.ui.library.HistorySelectBar(selectBar) }
            } else if (!useRail && tab != TAB_COMMUNITY) {
                com.biaruuu.kiro.ui.theme.CrunchyrollType {
                    KiroBottomBar(
                        destinations = navItems,
                        selectedIndex = BarTabs.indexOf(tab).let { if (it < 0) BarTabs.indexOf(TAB_ME) else it },
                        onSelect = { selectTab(BarTabs[it]) },
                    )
                }
            }
        },
    ) { innerPadding ->
        Row(modifier = Modifier.fillMaxSize()) {
            if (useRail) {
                KiroSideRail(
                    destinations = navItems,
                    selectedIndex = BarTabs.indexOf(tab).let { if (it < 0) BarTabs.indexOf(TAB_ME) else it },
                    onSelect = { selectTab(BarTabs[it]) },
                    width = dims.navRailWidth,
                )
            }

            // Only the bottom inset is applied here; each screen handles the status bar itself
            // so the Home hero can extend behind it.
            val contentModifier = Modifier.fillMaxSize()

            androidx.compose.animation.AnimatedContent(
                targetState = tab,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(KiroBackground)
                    .padding(bottom = innerPadding.calculateBottomPadding()),
                transitionSpec = {
                    androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)) togetherWith
                        androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120))
                },
                label = "tabs",
            ) { shownTab ->
            when (shownTab) {
                TAB_HOME -> com.biaruuu.kiro.ui.theme.CrunchyrollType { HomeScreen(
                    listState = homeListState,
                    onAnimeClick = onAnimeClick,
                    visible = backStack.isEmpty() && tab == TAB_HOME,
                    onContinue = { id, ep -> openRoute("p:$id:$ep") },
                    onNotifications = { backStack.add("s:notifications") },
                    onSchedule = { backStack.add("sched") },
                    onSearch = { backStack.clear(); com.biaruuu.kiro.ui.search.BrowseSignals.pendingSearch.value = true; selectTab(TAB_SEARCH) },
                    hasUnread = hasUnread,
                    modifier = contentModifier,
                ) }

                TAB_SEARCH -> com.biaruuu.kiro.ui.theme.CrunchyrollType { com.biaruuu.kiro.ui.search.BrowseScreen(
                    gridState = searchGridState,
                    onAnimeClick = onAnimeClick,
                    onPlay = { id, ep -> openRoute("p:$id:$ep") },
                    onOpenRoute = { backStack.add(it) },
                    refreshKey = backStack.size,
                    modifier = contentModifier,
                ) }

                TAB_COMMUNITY -> com.biaruuu.kiro.ui.community.CommunityScreen(onBack = { selectTab(TAB_ME) }, backEnabled = backStack.isEmpty(), modifier = contentModifier)

                TAB_LIBRARY -> LibraryScreen(
                    onOpenAnime = { backStack.add("d:$it") },
                    onContinue = { id, ep -> openRoute("p:$id:$ep") },
                    refreshKey = backStack.size,
                    onOpenDownloads = { backStack.add("dl:$it") },
                    onOpenQueue = { backStack.add("dq") },
                    openDownloadsKey = openDownloadsKey,
                    onOpenRoute = { backStack.add(it) },
                    onSearch = { backStack.clear(); com.biaruuu.kiro.ui.search.BrowseSignals.pendingSearch.value = true; selectTab(TAB_SEARCH) },
                    onBrowse = { backStack.clear(); selectTab(TAB_SEARCH) },
                    modifier = contentModifier,
                )
                TAB_SIMULCAST -> com.biaruuu.kiro.ui.theme.CrunchyrollType {
                    Column(contentModifier.background(KiroBackground).statusBarsPadding()) {
                        com.biaruuu.kiro.ui.schedule.ScheduleScreen(onAnimeClick = onAnimeClick, modifier = Modifier.weight(1f))
                    }
                }

                TAB_ME -> MeScreen(
                    onOpen = { backStack.add("s:$it") }, hasUnread = hasUnread,
                    communityUnread = unreadMention || unreadCount > 0,
                    onCommunity = { backStack.clear(); selectTab(TAB_COMMUNITY) },
                    modifier = contentModifier,
                )
            }
            }
        }
    }

    androidx.compose.animation.AnimatedContent(
        targetState = backStack.lastOrNull(),
        transitionSpec = {
            (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)) +
                androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(260)) { it / 10 }) togetherWith
                androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(140))
        },
        label = "pages",
    ) { top ->
    if (top == "sched") {
        Column(Modifier.fillMaxSize().background(KiroBackground).statusBarsPadding()) {
            com.biaruuu.kiro.ui.components.PageTopBar("", onBack = { popTop() })
            com.biaruuu.kiro.ui.schedule.ScheduleScreen(onAnimeClick = onAnimeClick, modifier = Modifier.weight(1f))
        }
    } else if (top == "dq") {
        com.biaruuu.kiro.ui.library.DownloadQueueScreen(onBack = { popTop() }, modifier = Modifier.fillMaxSize())
    } else if (top == "bsort") {
        com.biaruuu.kiro.ui.library.BrowseSortPage(onBack = { popTop() })
    } else if (top == "bseason") {
        com.biaruuu.kiro.ui.library.BrowseSeasonsPage(onBack = { popTop() })
    } else if (top == "bfilter") {
        com.biaruuu.kiro.ui.library.BrowseFilterPage(onBack = { popTop() })
    } else if (top == "room") {
        com.biaruuu.kiro.ui.party.PartyRoomScreen(
            onBack = { popTop() },
            onBrowse = { backStack.clear(); tab = TAB_SEARCH },
            modifier = Modifier.fillMaxSize(),
        )
    } else if (top != null) {
        val parts = top.split(":")
        val id = parts.getOrNull(1)?.toIntOrNull()
        if (parts[0] == "ls") {
            val pop = { popTop() }
            if (parts.getOrNull(1) == "filter") com.biaruuu.kiro.ui.library.FilterPage(onBack = { pop() })
            else com.biaruuu.kiro.ui.library.SortPage(onBack = { pop() })
        } else if (parts[0] == "kl") {
            val pop = { popTop() }
            when (parts.getOrNull(1)) {
                "create" -> com.biaruuu.kiro.ui.library.KirolistFormPage(renameId = null, onBack = { pop() })
                "rename" -> com.biaruuu.kiro.ui.library.KirolistFormPage(renameId = parts.getOrNull(2), onBack = { pop() })
                else -> com.biaruuu.kiro.ui.library.KirolistPage(
                    listId = parts.getOrNull(2) ?: "",
                    onBack = { pop() },
                    onOpenAnime = { backStack.add("d:$it") },
                    onSearch = { backStack.clear(); com.biaruuu.kiro.ui.search.BrowseSignals.pendingSearch.value = true; selectTab(TAB_SEARCH) },
                    onBrowse = { backStack.clear(); selectTab(TAB_SEARCH) },
                    onRename = { backStack.add("kl:rename:$it") },
                )
            }
        } else if (parts[0] == "s") {
            SettingsPage(
                page = parts.getOrNull(1) ?: "",
                onBack = { popTop() },
                onOpen = { backStack.add("s:$it") },
                modifier = Modifier.fillMaxSize(),
            )
        } else if (id != null) {
            val overlay = Modifier.fillMaxSize().background(KiroBackground)
            val pop = { popTop() }
            when (parts[0]) {
                "m" -> MoreDetailScreen(animeId = id, onBack = { pop() }, modifier = overlay)
                "dl" -> com.biaruuu.kiro.ui.library.DownloadedEpisodesScreen(
                    animeId = id,
                    onBack = { pop() },
                    onPlay = { anime, ep -> openRoute("p:$anime:$ep") },
                    onOpenAnime = { backStack.add("d:$it") },
                    modifier = overlay,
                )
                "p" -> WatchScreen(
                    animeId = id,
                    startEpisode = parts.getOrNull(2)?.toIntOrNull() ?: 1,
                    partyCode = parts.getOrNull(3),
                    onSeries = {
                        if (backStack.lastOrNull() == top) {
                            pop()
                            // Details can host a different season ID than its root route.
                            if (backStack.lastOrNull()?.startsWith("d:") != true) backStack.add("d:$id")
                        }
                    },
                    onClose = { pop() },
                    modifier = overlay,
                )
                else -> DetailScreen(
                    animeId = id,
                    stillInStack = { top in backStack },
                    onBack = { pop() },
                    onOpenAnime = { backStack.add("d:$it") },
                    onMore = { backStack.add("m:$it") },
                    onCreateKirolist = { backStack.add("kl:create") },
                    onPlay = { anime, episode -> openRoute("p:$anime:$episode") },
                    modifier = overlay,
                )
            }
        }
    }
    }
    // While you are in a watch party a small pill follows you around the app; tap it to open the room.
    val partyNow by com.biaruuu.kiro.data.WatchParty.session.collectAsState()
    val topRoute = backStack.lastOrNull()
    // The host's screen is mirrored to guests: which anime page (or tab) the host is on.
    LaunchedEffect(partyNow?.code, partyNow?.host, topRoute, tab) {
        if (partyNow?.host == true) com.biaruuu.kiro.data.WatchParty.publishBrowse(topRoute, tab)
    }
    if (partyNow != null && topRoute?.startsWith("p:") != true && topRoute != "room") {
        com.biaruuu.kiro.ui.party.PartyPill(
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = if (online) 6.dp else 48.dp),
            onOpen = { openRoute("room") },
            onWatch = { _, _, _ -> openRoute("room") },
        )
    }
    // Offline banner.
    androidx.compose.animation.AnimatedVisibility(
        visible = !online,
        modifier = Modifier.align(Alignment.TopCenter),
        enter = androidx.compose.animation.slideInVertically { -it } + androidx.compose.animation.fadeIn(),
        exit = androidx.compose.animation.slideOutVertically { -it } + androidx.compose.animation.fadeOut(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF3A2A12))
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "You're offline. Downloaded episodes still play.",
                color = KiroText, fontSize = 12.sp, modifier = Modifier.weight(1f),
            )
            if (tab != TAB_LIBRARY || backStack.isNotEmpty()) {
                Text(
                    "Downloads", color = Color(0xFFFFC857), fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable {
                        backStack.clear()
                        tab = TAB_LIBRARY
                        openDownloadsKey++
                    }.padding(start = 12.dp),
                )
            }
        }
    }
    com.biaruuu.kiro.ui.components.KiroShareHost()
    com.biaruuu.kiro.ui.components.KiroToastHost(
        bottomExtra = if (!useRail && tab != TAB_COMMUNITY && backStack.isEmpty()) 56.dp else 0.dp,
        modifier = Modifier.align(Alignment.BottomCenter),
    )
    }
}
