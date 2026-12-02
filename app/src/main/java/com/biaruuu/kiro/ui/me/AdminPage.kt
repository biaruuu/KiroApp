package com.biaruuu.kiro.ui.me

import zed.rainxch.rikkaui.components.ui.card.Card as RikkaCard
import zed.rainxch.rikkaui.components.ui.card.CardAnimation as RikkaCardAnimation
import zed.rainxch.rikkaui.components.ui.badge.Badge as RikkaBadge
import zed.rainxch.rikkaui.components.ui.badge.BadgeSize as RikkaBadgeSize
import zed.rainxch.rikkaui.components.ui.badge.BadgeVariant as RikkaBadgeVariant
import com.biaruuu.kiro.ui.theme.KiroText
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.biaruuu.kiro.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.biaruuu.kiro.data.Admin
import com.biaruuu.kiro.data.Announcements
import com.biaruuu.kiro.data.ProfileRepository
import com.biaruuu.kiro.data.auth.AuthRepository
import com.biaruuu.kiro.ui.auth.PrimaryButton
import com.biaruuu.kiro.ui.auth.UnderlineField
import com.biaruuu.kiro.ui.theme.KiroAccent
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query

private val Muted = com.biaruuu.kiro.ui.theme.KiroOnSurfaceMuted
private val Card = com.biaruuu.kiro.ui.theme.KiroSurface
private val AdmHair = com.biaruuu.kiro.ui.theme.KiroSurfaceHigh
private val AdmChip = com.biaruuu.kiro.ui.theme.KiroOutline
private val AdmSoft = Color(0xFFD0D0D4)
private val AdmRed = Color(0xFFFF6B6B)
private val Green = Color(0xFF3DDC84)
private const val ONLINE_WINDOW_MS = 90_000L

private class PresenceUser(val uid: String, val name: String, val online: Boolean, val lastSeen: Long, val version: String, val watching: String?, val title: String = "", val episode: Int = 0)
private class Letter(val id: String, val name: String, val message: String, val version: String, val createdAt: Long, val topic: String)
private class Report(val id: String, val title: String, val episode: Int, val provider: String, val tried: String, val quality: String, val problem: String, val device: String, val version: String, val createdAt: Long)

// ---- shared pieces ----

/** Every tab sits in a centred column so it reads well on tablets and landscape too. */
@Composable
private fun AdmTabFrame(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = 640.dp).fillMaxSize()) { content() }
    }
}

@Composable
private fun AdmSectionTitle(title: String, hint: String? = null, count: Int? = null) {
    Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = KiroText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            if (count != null) {
                Spacer(Modifier.width(8.dp))
                Text(count.toString(), color = Muted, fontSize = 12.sp, modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(AdmChip).padding(horizontal = 8.dp, vertical = 2.dp))
            }
        }
        if (hint != null) Text(hint, color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
    }
}

@Composable
private fun AdmLabel(text: String) {
    Text(text.uppercase(), color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 12.dp, bottom = 2.dp))
}

@Composable
private fun AdmCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    RikkaCard(modifier = modifier.fillMaxWidth(), animation = RikkaCardAnimation.None) {
        Column(Modifier.padding(14.dp)) { content() }
    }
}

@Composable
private fun AdmEmpty(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = Muted, fontSize = 14.sp)
    }
}

@Composable
private fun AdmTag(text: String, strong: Boolean = false) {
    RikkaBadge(text = text, variant = if (strong) RikkaBadgeVariant.Default else RikkaBadgeVariant.Secondary, size = RikkaBadgeSize.Sm)
}

/** A pill the admin can tap to pick one option. */
@Composable
private fun AdmPill(label: String, on: Boolean, onClick: () -> Unit) {
    Text(
        label, color = if (on) Color.Black else Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(if (on) Color.White else AdmChip).clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
private fun AdmTextAction(label: String, color: Color = Color.White, onClick: () -> Unit) {
    Text(
        label, color = color, fontSize = 13.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp),
    )
}

/** Delete with a confirmation, so one stray tap never removes something. */
@Composable
private fun AdmDeleteAction(label: String = "Delete", what: String, onConfirm: () -> Unit) {
    var ask by remember { mutableStateOf(false) }
    AdmTextAction(label, AdmRed) { ask = true }
    if (ask) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { ask = false },
            containerColor = Card,
            title = { Text("$label?", color = KiroText, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
            text = { Text(what, color = AdmSoft, fontSize = 14.sp) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { ask = false; onConfirm() }) { Text(label, color = AdmRed) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { ask = false }) { Text("Cancel", color = Muted) }
            },
        )
    }
}

@Composable
private fun AdmSecondaryButton(label: String, onClick: () -> Unit) {
    Text(
        label, color = KiroText, fontSize = 14.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(AdmChip).clickable(onClick = onClick).padding(vertical = 14.dp),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
}

@Composable
private fun AdmStat(value: String, label: String, modifier: Modifier = Modifier) {
    RikkaCard(modifier = modifier, animation = RikkaCardAnimation.None) {
        Column(Modifier.padding(vertical = 14.dp, horizontal = 14.dp)) {
            Text(value, color = KiroText, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
            Text(label, color = Muted, fontSize = 12.sp)
        }
    }
}

private val AdmListPad = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp)

/** The developer's tools: who is online and watching, letters from users, and announcements. */
@Composable
fun AdminPage() {
    val state by AuthRepository.state.collectAsState()
    if (!Admin.isAdmin(state)) {
        Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Text("This page is only for the Kiro developer.", color = Muted, fontSize = 14.sp)
        }
        return
    }
    // Keeps the public developer card (name, photo, bio) on every notification in step with this profile.
    val profile by ProfileRepository.profile.collectAsState()
    val context = LocalContext.current
    val rulesError by Announcements.error.collectAsState()
    LaunchedEffect(profile.username, profile.avatar, profile.bio) {
        if (profile.username.isNotBlank()) {
            FirebaseFirestore.getInstance().collection("meta").document("admin").set(
                hashMapOf(
                    "username" to profile.username, "bio" to profile.bio, "avatar" to profile.avatar, "email" to Admin.EMAIL,
                    "decoration" to profile.decoration, "nameFont" to profile.nameFont,
                ),
            ).addOnFailureListener {
                com.biaruuu.kiro.ui.i18n.I18nToast.make(context, "Couldn't save your developer card: ${it.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    // Small numbers on the Letters and Reports tabs so new things stand out.
    var letterCount by remember { mutableIntStateOf(0) }
    var reportCount by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) {
        val db = FirebaseFirestore.getInstance()
        val a = db.collection("feedback").addSnapshotListener { snap, _ -> if (snap != null) letterCount = snap.size() }
        val b = db.collection("reports").addSnapshotListener { snap, _ -> if (snap != null) reportCount = snap.size() }
        onDispose { a.remove(); b.remove() }
    }

    // A home with one card per tool; each opens its own page.
    var onlineCount by remember { mutableIntStateOf(0) }
    var totalUsers by remember { mutableIntStateOf(0) }
    var activeToday by remember { mutableIntStateOf(0) }
    var activeWeek by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) {
        val reg = FirebaseFirestore.getInstance().collection("presence").addSnapshotListener { snap, _ ->
            if (snap == null) return@addSnapshotListener
            val t = System.currentTimeMillis()
            onlineCount = snap.documents.count { it.getBoolean("online") == true && t - (it.getLong("lastSeen") ?: 0L) < ONLINE_WINDOW_MS }
            // Every signed-in person who has opened Kiro keeps one presence document: that is the user count.
            totalUsers = snap.size()
            activeToday = snap.documents.count { t - (it.getLong("lastSeen") ?: 0L) < 24 * 3_600_000L }
            activeWeek = snap.documents.count { t - (it.getLong("lastSeen") ?: 0L) < 7 * 24 * 3_600_000L }
        }
        onDispose { reg.remove() }
    }
    val liveOnline by com.biaruuu.kiro.data.GlobalSocket.roster.collectAsState()
    var section by remember { mutableStateOf<Int?>(null) }
    androidx.activity.compose.BackHandler(enabled = section != null) { section = null }
    val tools = listOf(
        Triple("Online", "Who is using Kiro right now and what they are watching", maxOf(onlineCount, liveOnline?.users?.size ?: 0)),
        Triple("Letters", "Messages users sent from the app", letterCount),
        Triple("Reports", "Broken episode reports from the player", reportCount),
        Triple("Announce", "Send news to every user's Notifications", 0),
        Triple("Designs", "Publish avatar decorations", 0),
        Triple("Filipino dub", "Add Filipino dub episodes", 0),
        Triple("Release", "Test a new version first, then make it live for everyone", 0),
    )
    Column(modifier = Modifier.fillMaxSize()) {
        if (rulesError != null) {
            Text(
                "Firestore refused access: ${rulesError}. Publish the latest firestore.rules in the Firebase Console, then reopen Kiro.",
                color = AdmRed, fontSize = 12.sp, lineHeight = 17.sp,
                modifier = Modifier.fillMaxWidth().background(Color(0xFF2A1618)).padding(12.dp),
            )
        }
        val current = section
        if (current == null) {
            AdmTabFrame {
                val liveNow = maxOf(onlineCount, liveOnline?.users?.size ?: 0)
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                    val cols = if (maxWidth >= 520.dp) 2 else 1
                    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = AdmListPad, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        item {
                            Text("Admin", color = KiroText, fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp, modifier = Modifier.padding(top = 4.dp))
                            Text("Overview of Kiro", color = Muted, fontSize = 13.sp)
                        }
                        item {
                            AdmCard {
                                Text("TOTAL USERS", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.8.sp)
                                Row(verticalAlignment = Alignment.Bottom) {
                                    Text(totalUsers.toString(), color = KiroText, fontSize = 48.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1.5).sp)
                                    Spacer(Modifier.width(10.dp))
                                    Text("signed-in people who opened Kiro", color = Muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(bottom = 10.dp).weight(1f))
                                }
                                Spacer(Modifier.height(12.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AdmStat(liveNow.toString(), "Online now", Modifier.weight(1f))
                                    AdmStat(activeToday.toString(), "Active today", Modifier.weight(1f))
                                    AdmStat(activeWeek.toString(), "Last 7 days", Modifier.weight(1f))
                                }
                            }
                        }
                        item { AdmLabel("Tools") }
                        items(tools.indices.toList().chunked(cols)) { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                row.forEach { i ->
                                    val (name, hint, n) = tools[i]
                                    Row(
                                        Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Card)
                                            .border(1.dp, AdmHair, RoundedCornerShape(14.dp)).clickable { section = i }.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(Modifier.size(36.dp).clip(CircleShape).background(AdmChip), contentAlignment = Alignment.Center) {
                                            Text(name.first().toString(), color = KiroText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(name, color = KiroText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                            Text(hint, color = Muted, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2)
                                        }
                                        if (n > 0) { Spacer(Modifier.width(8.dp)); AdmTag(if (n > 99) "99+" else n.toString(), strong = true) }
                                        Spacer(Modifier.width(6.dp))
                                        Text("›", color = Muted, fontSize = 18.sp)
                                    }
                                }
                                if (row.size < cols) Spacer(Modifier.weight((cols - row.size).toFloat()))
                            }
                        }
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "‹", color = KiroText, fontSize = 26.sp,
                    modifier = Modifier.clip(CircleShape).clickable { section = null }.padding(horizontal = 14.dp, vertical = 2.dp),
                )
                Text(tools[current].first, color = KiroText, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
            AdmTabFrame {
                when (current) {
                    0 -> OnlineTab()
                    1 -> LettersTab()
                    2 -> ReportsTab()
                    3 -> AnnounceTab()
                    4 -> DesignsTab()
                    5 -> TagalogTab()
                    else -> ReleaseTab()
                }
            }
        }
    }
}

@Composable
private fun OnlineTab() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("kiro_global", android.content.Context.MODE_PRIVATE) }
    var token by remember { mutableStateOf(prefs.getString("admin_token", "").orEmpty().trim()) }
    var draft by remember { mutableStateOf("") }
    val roster by com.biaruuu.kiro.data.GlobalSocket.roster.collectAsState()
    val rosterError by com.biaruuu.kiro.data.GlobalSocket.rosterError.collectAsState()
    val connected by com.biaruuu.kiro.data.GlobalSocket.connected.collectAsState()
    // The server pushes the list the moment someone arrives, leaves or starts a video.
    DisposableEffect(token) {
        if (token.isNotBlank()) com.biaruuu.kiro.data.GlobalSocket.adminWatch(token)
        onDispose { com.biaruuu.kiro.data.GlobalSocket.adminStop() }
    }
    LaunchedEffect(connected) { if (connected && token.isNotBlank()) com.biaruuu.kiro.data.GlobalSocket.adminWatch(token) }

    // People who were here earlier (from the saved list), shown below the live ones.
    var known by remember { mutableStateOf<List<PresenceUser>>(emptyList()) }
    DisposableEffect(Unit) {
        val reg = FirebaseFirestore.getInstance().collection("presence").addSnapshotListener { snap, _ ->
            if (snap == null) return@addSnapshotListener
            known = snap.documents.map { d ->
                val w = d.get("watching") as? Map<*, *>
                PresenceUser(
                    d.id, d.getString("username").orEmpty().ifBlank { "User" }, d.getBoolean("online") == true, d.getLong("lastSeen") ?: 0L,
                    d.getString("version").orEmpty(), null, (w?.get("title") as? String).orEmpty(), (w?.get("episode") as? Number)?.toInt() ?: 0,
                )
            }
        }
        onDispose { reg.remove() }
    }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(15_000L); now = System.currentTimeMillis() } }

    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(token, connected) { waited = false; kotlinx.coroutines.delay(8_000L); waited = true }

    var filter by remember { mutableIntStateOf(0) }
    val socketUsers = roster?.users.orEmpty()
    val socketIds = socketUsers.map { it.uid }.toSet()
    // People on older builds (or when the live feed is not answering) still show up from the saved list.
    val saved = known.filter { it.online && now - it.lastSeen < ONLINE_WINDOW_MS && it.uid !in socketIds }
        .map { com.biaruuu.kiro.data.GlobalSocket.Peer(it.uid, it.name, "", "", it.version, it.title, it.episode, 0L) }
    val live = socketUsers + saved
    val watching = live.filter { it.title.isNotEmpty() }
    val browsing = live.filter { it.title.isEmpty() }
    val total = maxOf(roster?.total ?: 0, live.size)
    val guests = (total - live.size).coerceAtLeast(0)
    val shown = when (filter) { 1 -> watching; 2 -> browsing; else -> watching + browsing }
    val liveIds = live.map { it.uid }.toSet()
    val recent = known.filter { it.uid !in liveIds }.sortedByDescending { it.lastSeen }.take(20)

    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val cols = if (maxWidth >= 520.dp) 2 else 1
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = AdmListPad, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                AdmCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val pulse by androidx.compose.animation.core.rememberInfiniteTransition(label = "pulse").animateFloat(
                            0.35f, 1f,
                            androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(900), androidx.compose.animation.core.RepeatMode.Reverse),
                            label = "pulse",
                        )
                        Box(Modifier.size(10.dp).clip(CircleShape).background(if (connected && roster != null) Green.copy(alpha = pulse) else Color(0xFF55555A)))
                        Spacer(Modifier.width(8.dp))
                        Text(if (!connected) "Connecting…" else if (roster != null) "Live" else if (waited) "Saved list · not live" else "Waiting for the live list…", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("$total", color = KiroText, fontSize = 44.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)
                        Spacer(Modifier.width(8.dp))
                        Text("online now", color = Muted, fontSize = 14.sp, modifier = Modifier.padding(bottom = 8.dp))
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AdmStat(watching.size.toString(), "Watching", Modifier.weight(1f))
                        AdmStat(browsing.size.toString(), "Browsing", Modifier.weight(1f))
                        AdmStat(guests.toString(), "Signed out", Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(8.dp))
                    AdmStat(known.size.toString(), "Total users", Modifier.fillMaxWidth())
                }
            }
            if (roster == null && waited && connected && token.isNotBlank() && rosterError == null) {
                item {
                    AdmCard {
                        Text("The live connection isn't answering yet.", color = KiroText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Redeploy the Kiro server (kirobackend) on Render and make sure ADMIN_TOKEN is set. Until then this list comes from the saved presence, which refreshes about every 30 seconds.",
                            color = Muted, fontSize = 12.sp, lineHeight = 17.sp,
                        )
                    }
                }
            }
            if (token.isBlank() || rosterError != null) {
                item {
                    AdmCard {
                        AdmSectionTitle("Connect", rosterError ?: "Enter your admin token once to see who is online, live. It is the same one used for live prompts.")
                        Spacer(Modifier.height(10.dp))
                        UnderlineField(
                            value = draft, onChange = { draft = it }, hint = "Admin token (ADMIN_TOKEN on the server)",
                            keyboardType = KeyboardType.Password, imeAction = ImeAction.Done, onImeAction = {}, autoFocus = false,
                            transformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        )
                        Spacer(Modifier.height(10.dp))
                        AdmTextAction("Connect") {
                            val t = draft.trim()
                            if (t.isNotEmpty()) { prefs.edit().putString("admin_token", t).apply(); token = t; draft = "" }
                        }
                    }
                }
            } else {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AdmPill("All ${live.size}", filter == 0) { filter = 0 }
                        AdmPill("Watching ${watching.size}", filter == 1) { filter = 1 }
                        AdmPill("Browsing ${browsing.size}", filter == 2) { filter = 2 }
                    }
                }
                if (shown.isEmpty()) {
                    item { Text(if (roster == null) "Loading…" else "Nobody here right now.", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp)) }
                }
                items(shown.chunked(cols), key = { row -> row.first().uid }) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { u -> LivePeerCard(u, now, Modifier.weight(1f)) }
                        if (row.size < cols) Spacer(Modifier.weight((cols - row.size).toFloat()))
                    }
                }
            }
            if (recent.isNotEmpty()) {
                item { AdmLabel("Earlier") }
                item {
                    AdmCard {
                        recent.forEachIndexed { i, u ->
                            if (i > 0) Box(Modifier.fillMaxWidth().height(0.5.dp).background(AdmHair))
                            Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(u.name, color = AdmSoft, fontSize = 13.sp, maxLines = 1, modifier = Modifier.weight(1f))
                                if (u.version.isNotEmpty()) { AdmTag("v${u.version}"); Spacer(Modifier.width(8.dp)) }
                                Text(ago(u.lastSeen), color = Muted, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LivePeerCard(u: com.biaruuu.kiro.data.GlobalSocket.Peer, now: Long, modifier: Modifier) {
    AdmCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            com.biaruuu.kiro.ui.components.DecoratedAvatar(u.avatar, u.name, 40.dp, u.decoration)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(u.name, color = KiroText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                if (u.title.isNotEmpty()) {
                    Text(
                        "Watching · ${u.title}${if (u.episode > 0) " · Ep ${u.episode}" else ""}",
                        color = Green, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                } else {
                    Text("Browsing", color = Muted, fontSize = 12.sp)
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                if (u.version.isNotEmpty()) AdmTag("v${u.version}")
                if (u.since > 0L) Text(span(now - u.since), color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

private fun span(ms: Long): String {
    val m = (ms / 60_000L).coerceAtLeast(0)
    return when {
        m < 1 -> "just now"
        m < 60 -> "${m}m"
        else -> "${m / 60}h ${m % 60}m"
    }
}

@Composable
private fun LettersTab() {
    var letters by remember { mutableStateOf<List<Letter>>(emptyList()) }
    var topic by remember { mutableStateOf("All") }
    DisposableEffect(Unit) {
        val reg = FirebaseFirestore.getInstance().collection("feedback")
            .orderBy("createdAt", Query.Direction.DESCENDING).limit(100)
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                letters = snap.documents.map { d ->
                    Letter(
                        d.id, d.getString("username").orEmpty().ifBlank { d.getString("uid").orEmpty().take(8) },
                        d.getString("message").orEmpty(), d.getString("version").orEmpty(), d.getLong("createdAt") ?: 0L, d.getString("topic").orEmpty(),
                    )
                }
            }
        onDispose { reg.remove() }
    }
    if (letters.isEmpty()) { AdmEmpty("No letters yet."); return }
    val topics = listOf("All") + letters.map { it.topic }.filter { it.isNotEmpty() }.distinct()
    val shown = if (topic == "All") letters else letters.filter { it.topic == topic }
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = AdmListPad, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            AdmSectionTitle("Letters", "Messages users sent from the app.", letters.size)
            if (topics.size > 2) {
                Spacer(Modifier.height(8.dp))
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(topics) { t -> AdmPill(t, topic == t) { topic = t } }
                }
            }
        }
        items(shown, key = { it.id }) { l ->
            AdmCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(l.name, color = KiroText, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                    if (l.topic.isNotEmpty()) { Spacer(Modifier.width(8.dp)); AdmTag(l.topic, strong = true) }
                    Spacer(Modifier.weight(1f))
                    Text(ago(l.createdAt), color = Muted, fontSize = 11.sp)
                }
                Spacer(Modifier.height(8.dp))
                Text(l.message, color = AdmSoft, fontSize = 13.sp, lineHeight = 19.sp)
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (l.version.isNotEmpty()) Text("v${l.version}", color = Muted, fontSize = 11.sp)
                    Spacer(Modifier.weight(1f))
                    AdmDeleteAction(what = "This letter will be removed for good.") {
                        FirebaseFirestore.getInstance().collection("feedback").document(l.id).delete()
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportsTab() {
    var reports by remember { mutableStateOf<List<Report>>(emptyList()) }
    DisposableEffect(Unit) {
        val reg = FirebaseFirestore.getInstance().collection("reports")
            .orderBy("createdAt", Query.Direction.DESCENDING).limit(100)
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                reports = snap.documents.map { d ->
                    Report(
                        d.id, d.getString("title").orEmpty(), (d.getLong("episode") ?: 0L).toInt(),
                        d.getString("provider").orEmpty(), d.getString("tried").orEmpty(), d.getString("quality").orEmpty(),
                        d.getString("problem").orEmpty(), d.getString("device").orEmpty(), d.getString("version").orEmpty(),
                        d.getLong("createdAt") ?: 0L,
                    )
                }
            }
        onDispose { reg.remove() }
    }
    if (reports.isEmpty()) { AdmEmpty("No broken episode reports."); return }
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = AdmListPad, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { AdmSectionTitle("Broken episodes", "Reports from the player. Mark one done once it is fixed.", reports.size) }
        items(reports, key = { it.id }) { r ->
            AdmCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(r.title, color = KiroText, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Text(ago(r.createdAt), color = Muted, fontSize = 11.sp)
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AdmTag("Episode ${r.episode}", strong = true)
                    if (r.provider.isNotEmpty()) AdmTag(r.provider)
                    if (r.quality.isNotEmpty()) AdmTag(r.quality)
                }
                if (r.problem.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(r.problem, color = AdmSoft, fontSize = 13.sp, lineHeight = 18.sp)
                }
                if (r.tried.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text("Tried: ${r.tried}", color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(listOf("v${r.version}", r.device).filter { it.length > 1 }.joinToString(" · "), color = Muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                    AdmDeleteAction(label = "Mark done", what = "This report will be removed from the list.") {
                        FirebaseFirestore.getInstance().collection("reports").document(r.id).delete()
                    }
                }
            }
        }
    }
}

/** The live prompt: sent over the WebSocket, it fades in on every open phone at once, with your verified name. */
@Composable
private fun LiveAnnounceCard() {
    val context = LocalContext.current
    val profile by ProfileRepository.profile.collectAsState()
    val live by com.biaruuu.kiro.data.GlobalSocket.current.collectAsState()
    val online by com.biaruuu.kiro.data.GlobalSocket.online.collectAsState()
    val connected by com.biaruuu.kiro.data.GlobalSocket.connected.collectAsState()
    val prefs = remember { context.getSharedPreferences("kiro_global", android.content.Context.MODE_PRIVATE) }
    var token by remember { mutableStateOf(prefs.getString("admin_token", "").orEmpty()) }
    var text by remember { mutableStateOf("") }
    var seconds by remember { mutableIntStateOf(12) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }

    AdmCard {
        AdmSectionTitle(
            "Live prompt",
            if (connected) "Shows on every open phone right now ($online online), with your verified name and like / dislike buttons."
            else "Connecting to the server...",
        )
        Spacer(Modifier.height(10.dp))
        UnderlineField(
            value = token, onChange = { token = it; prefs.edit().putString("admin_token", it.trim()).apply() }, hint = "Admin token (ADMIN_TOKEN on the server)",
            keyboardType = KeyboardType.Password, imeAction = ImeAction.Next, onImeAction = {}, autoFocus = false,
            transformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
        )
        Spacer(Modifier.height(10.dp))
        UnderlineField(
            value = text, onChange = { if (it.length <= 240) text = it }, hint = "Message",
            keyboardType = KeyboardType.Text, imeAction = ImeAction.Default, onImeAction = {}, autoFocus = false, singleLine = false,
        )
        Text("${text.length}/240", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Stays", color = Muted, fontSize = 12.sp)
            listOf(8, 12, 20, 30).forEach { sec ->
                Box(Modifier.clickable { seconds = sec }) {
                    AdmTag("${sec}s", strong = sec == seconds)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        PrimaryButton(
            label = "Send live prompt",
            enabled = connected && token.isNotBlank() && text.isNotBlank() && profile.username.isNotBlank(),
            busy = busy,
            onClick = {
                busy = true
                status = null
                com.biaruuu.kiro.data.GlobalSocket.announce(token.trim(), text.trim(), profile.username, seconds * 1000L) { err ->
                    busy = false
                    status = err ?: "Sent."
                    if (err == null) text = ""
                }
            },
        )
        status?.let { Text(it, color = if (it == "Sent.") Muted else AdmRed, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)) }
        live?.let { l ->
            Spacer(Modifier.height(8.dp))
            Text("Live now: ${l.likes} likes, ${l.dislikes} dislikes", color = AdmSoft, fontSize = 12.sp)
            AdmTextAction("Hide it now", Muted) { com.biaruuu.kiro.data.GlobalSocket.hide(token.trim()) }
        }
    }
}

@Composable
private fun AnnounceTab() {
    val context = LocalContext.current
    val announcements by Announcements.list.collectAsState()
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().imePadding(),
        contentPadding = AdmListPad,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { LiveAnnounceCard() }
        item {
            AdmCard {
                AdmSectionTitle(if (editing == null) "New announcement" else "Edit announcement", "Appears in every user's Notifications, right away for anyone with Kiro open.")
                Spacer(Modifier.height(10.dp))
                UnderlineField(
                    value = title, onChange = { if (it.length <= 80) title = it }, hint = "Title",
                    keyboardType = KeyboardType.Text, imeAction = ImeAction.Next, onImeAction = {}, autoFocus = false,
                )
                Spacer(Modifier.height(10.dp))
                UnderlineField(
                    value = body, onChange = { if (it.length <= 1000) body = it }, hint = "Message",
                    keyboardType = KeyboardType.Text, imeAction = ImeAction.Default, onImeAction = {}, autoFocus = false, singleLine = false,
                )
                Text("${body.length}/1000", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                Spacer(Modifier.height(12.dp))
                PrimaryButton(
                    label = if (editing == null) "Send to all users" else "Save changes",
                    enabled = title.isNotBlank() && body.isNotBlank(),
                    busy = false,
                    onClick = {
                        val col = FirebaseFirestore.getInstance().collection("announcements")
                        val id = editing
                        val fail = { e: Exception -> com.biaruuu.kiro.ui.i18n.I18nToast.make(context, "Couldn't save: ${e.message}", Toast.LENGTH_LONG).show() }
                        if (id == null) {
                            col.add(hashMapOf("title" to title.trim(), "body" to body.trim(), "createdAt" to System.currentTimeMillis()))
                                .addOnSuccessListener { com.biaruuu.kiro.ui.i18n.I18nToast.make(context, "Announcement sent.", Toast.LENGTH_SHORT).show() }
                                .addOnFailureListener(fail)
                        } else {
                            col.document(id).update(mapOf("title" to title.trim(), "body" to body.trim()))
                                .addOnSuccessListener { com.biaruuu.kiro.ui.i18n.I18nToast.make(context, "Announcement updated.", Toast.LENGTH_SHORT).show() }
                                .addOnFailureListener(fail)
                        }
                        title = ""; body = ""; editing = null
                    },
                )
                if (editing != null) {
                    Spacer(Modifier.height(4.dp))
                    AdmTextAction("Cancel editing", Muted) { title = ""; body = ""; editing = null }
                }
            }
            Spacer(Modifier.height(8.dp))
            AdmSectionTitle("Sent", count = announcements.size)
        }
        if (announcements.isEmpty()) {
            item { Text("Nothing sent yet.", color = Muted, fontSize = 13.sp) }
        }
        items(announcements, key = { it.id }) { a ->
            AdmCard {
                Text(a.title, color = KiroText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(3.dp))
                Text(a.body, color = AdmSoft, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 4)
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(ago(a.createdAt), color = Muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                    AdmTextAction("Edit") { title = a.title; body = a.body; editing = a.id }
                    AdmDeleteAction(what = "Users will no longer see \"${a.title}\".") {
                        FirebaseFirestore.getInstance().collection("announcements").document(a.id).delete()
                    }
                }
            }
        }
    }
}

/** Publish new avatar decorations and library looks (PNG, animated PNG, GIF or WebP, up to 5 MB). Users get them at once. */
@Composable
private fun DesignsTab() {
    val context = LocalContext.current
    val published by com.biaruuu.kiro.data.Designs.remote.collectAsState()
    var type by remember { mutableStateOf(com.biaruuu.kiro.data.Designs.DECORATION) }
    var name by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf<ByteArray?>(null) }
    var publishing by remember { mutableStateOf(false) }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val bytes = try { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } } catch (_: Exception) { null }
            when {
                bytes == null -> com.biaruuu.kiro.ui.i18n.I18nToast.make(context, "Couldn't read that file.", Toast.LENGTH_SHORT).show()
                bytes.size > com.biaruuu.kiro.data.Designs.MAX_BYTES ->
                    com.biaruuu.kiro.ui.i18n.I18nToast.make(context, "Too large (%.1f MB). The limit is 5 MB.".format(bytes.size / 1048576.0), Toast.LENGTH_LONG).show()
                else -> picked = bytes
            }
        }
    }
    val types = listOf(
        com.biaruuu.kiro.data.Designs.DECORATION to "Avatar Decoration",
    )

    LazyColumn(modifier = Modifier.fillMaxSize().imePadding(), contentPadding = AdmListPad, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            AdmCard {
                AdmSectionTitle("Publish a design", "Up to 5 MB. Shows up for every user right away. Animated PNG, GIF and WebP all play.")
                Spacer(Modifier.height(12.dp))
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(types) { (id, label) -> AdmPill(label, type == id) { type = id } }
                }
                Spacer(Modifier.height(10.dp))
                UnderlineField(
                    value = name, onChange = { if (it.length <= 30) name = it }, hint = "Name",
                    keyboardType = KeyboardType.Text, imeAction = ImeAction.Done, onImeAction = {}, autoFocus = false,
                )
                Spacer(Modifier.height(14.dp))
                val bytes = picked
                if (bytes != null) {
                    Box(Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF000000)), contentAlignment = Alignment.Center) {
                        com.biaruuu.kiro.ui.components.AnimatedAsset(
                            com.biaruuu.kiro.data.Design("preview", type, name, bytes = bytes),
                            if (type == com.biaruuu.kiro.data.Designs.DECORATION) Modifier.size(120.dp) else Modifier.fillMaxSize(),
                            crop = type == com.biaruuu.kiro.data.Designs.LIBRARY_EFFECT,
                        )
                    }
                    Text("%.2f MB".format(bytes.size / 1048576.0), color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
                }
                AdmSecondaryButton(if (bytes == null) "Choose image" else "Choose a different image") { pick.launch("image/*") }
                Spacer(Modifier.height(10.dp))
                PrimaryButton(
                    label = "Publish",
                    enabled = picked != null && name.isNotBlank() && !publishing,
                    busy = publishing,
                    onClick = {
                        val data = picked ?: return@PrimaryButton
                        publishing = true
                        com.biaruuu.kiro.data.Designs.publish(type, name.trim(), data) { error ->
                            publishing = false
                            if (error == null) {
                                picked = null; name = ""
                                com.biaruuu.kiro.ui.i18n.I18nToast.make(context, "Published.", Toast.LENGTH_SHORT).show()
                            } else {
                                com.biaruuu.kiro.ui.i18n.I18nToast.make(context, "Couldn't publish: $error", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                )
            }
            Spacer(Modifier.height(8.dp))
            AdmSectionTitle("Published", count = published.size)
        }
        if (published.isEmpty()) {
            item { Text("Nothing published yet.", color = Muted, fontSize = 13.sp) }
        }
        items(published, key = { it.id }) { d ->
            AdmCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    com.biaruuu.kiro.ui.components.AnimatedAsset(d, Modifier.size(52.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(d.name, color = KiroText, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                        Text(types.firstOrNull { it.first == d.type }?.second ?: d.type, color = Muted, fontSize = 12.sp)
                    }
                    AdmDeleteAction(what = "\"${d.name}\" will disappear for every user.") {
                        com.biaruuu.kiro.data.Designs.delete(d.id)
                    }
                }
            }
        }
    }
}

/** Add Filipino dub episodes: find the anime on AniList, give the episode number and a video address. */
@Composable
private fun TagalogTab() {
    val context = LocalContext.current
    val entries by com.biaruuu.kiro.data.TagalogDub.entries.collectAsState()
    DisposableEffect(Unit) {
        val stop = com.biaruuu.kiro.data.TagalogDub.listen()
        onDispose { stop() }
    }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<com.biaruuu.kiro.data.Anime>>(emptyList()) }
    var chosen by remember { mutableStateOf<com.biaruuu.kiro.data.Anime?>(null) }
    var episode by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var referer by remember { mutableStateOf("") }
    var quality by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var batch by remember { mutableStateOf(false) }
    var links by remember { mutableStateOf("") }
    var startEp by remember { mutableStateOf("1") }
    var expanded by remember { mutableStateOf(setOf<Int>()) }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val parsed = remember(links, startEp) { com.biaruuu.kiro.data.TagalogDub.parseLinks(links, startEp.toIntOrNull()?.coerceAtLeast(1) ?: 1) }
    LaunchedEffect(query) {
        val q = query.trim()
        if (q.length < 2 || chosen != null) { results = emptyList(); return@LaunchedEffect }
        kotlinx.coroutines.delay(350L)
        com.biaruuu.kiro.data.AniListApi.search(q, null, com.biaruuu.kiro.data.SortOrder.POPULARITY, 1, object : com.biaruuu.kiro.data.AniListApi.Callback<com.biaruuu.kiro.data.SearchResult> {
            override fun onSuccess(result: com.biaruuu.kiro.data.SearchResult) { results = result.items.take(6) }
            override fun onError(error: Exception) {}
        })
    }

    var importing by remember { mutableStateOf(false) }
    var importNote by remember { mutableStateOf("") }
    val mainHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    val uploadPicker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && !importing) {
            importing = true
            importNote = "Reading file…"
            Thread {
                try {
                    val text = context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
                    val list = com.biaruuu.kiro.data.SenpaiDub.parseUploadJson(text)
                    if (list.isEmpty()) {
                        mainHandler.post { importing = false; importNote = "No valid episodes in that file." }
                    } else {
                        mainHandler.post { importNote = "Uploading ${list.size} episodes…" }
                        com.biaruuu.kiro.data.TagalogDub.publishAll(list) { n, err ->
                            mainHandler.post { importing = false; importNote = (if (err != null) "Stopped: $err. " else "Done. ") + "$n of ${list.size} episodes saved." }
                        }
                    }
                } catch (e: Exception) {
                    mainHandler.post { importing = false; importNote = "That file could not be read: ${e.message}" }
                }
            }.start()
        }
    }
    LazyColumn(modifier = Modifier.fillMaxSize().imePadding(), contentPadding = AdmListPad, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            AdmCard {
                AdmSectionTitle("Senpai Tambayan data", "Reads every Tagalog-dubbed anime on senpaitambayan.com with all its episodes and video links. Export gives you the files to keep or edit; Upload puts an upload file into your Filipino dub library; Import all does both in one go.")
                Spacer(Modifier.height(10.dp))
                if (importNote.isNotBlank()) {
                    Text(importNote, color = Muted, fontSize = 12.sp)
                    Spacer(Modifier.height(8.dp))
                }
                Row {
                    AdmTextAction(if (importing) "Working…" else "Export files") {
                        if (!importing) {
                            importing = true
                            importNote = "Starting…"
                            Thread {
                                try {
                                    val r = com.biaruuu.kiro.data.SenpaiDub.collectAll(context) { line -> mainHandler.post { importNote = line } }
                                    val dir = java.io.File(context.cacheDir, "export").apply { mkdirs() }
                                    val up = java.io.File(dir, "tagalog-dub-upload.json").apply { writeText(com.biaruuu.kiro.data.SenpaiDub.toUploadJson(r.entries)) }
                                    val all = java.io.File(dir, "senpaitambayan-all-sources.json").apply { writeText(r.rows.toString(1)) }
                                    val uris = ArrayList<android.net.Uri>(listOf(up, all).map {
                                        androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", it)
                                    })
                                    mainHandler.post {
                                        importing = false
                                        importNote = "${r.entries.size} episodes ready, ${r.skipped} titles not matched."
                                        val send = android.content.Intent(android.content.Intent.ACTION_SEND_MULTIPLE).apply {
                                            type = "application/json"
                                            putParcelableArrayListExtra(android.content.Intent.EXTRA_STREAM, uris)
                                            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(android.content.Intent.createChooser(send, "Export Senpai Tambayan data"))
                                    }
                                } catch (e: Exception) {
                                    mainHandler.post { importing = false; importNote = "Failed: ${e.message}" }
                                }
                            }.start()
                        }
                    }
                    AdmTextAction("Upload file") { if (!importing) uploadPicker.launch("*/*") }
                    AdmTextAction("Import all") {
                        if (!importing) {
                            importing = true
                            importNote = "Starting…"
                            Thread {
                                try {
                                    val r = com.biaruuu.kiro.data.SenpaiDub.collectAll(context) { line -> mainHandler.post { importNote = line } }
                                    mainHandler.post { importNote = "Uploading ${r.entries.size} episodes…" }
                                    com.biaruuu.kiro.data.TagalogDub.publishAll(r.entries) { n, err ->
                                        mainHandler.post { importing = false; importNote = (if (err != null) "Stopped: $err. " else "Done. ") + "$n episodes saved, ${r.skipped} titles not matched." }
                                    }
                                } catch (e: Exception) {
                                    mainHandler.post { importing = false; importNote = "Failed: ${e.message}" }
                                }
                            }.start()
                        }
                    }
                }
            }
        }
        item {
            AdmCard {
                AdmSectionTitle("Add a Filipino dub episode", "Played as a \"Filipino Dub\" source for that anime and episode. Use a direct video link (.m3u8 or .mp4) that opens without signing in.")
                Spacer(Modifier.height(12.dp))
                AdmLabel("1 · Anime")
                val c = chosen
                if (c == null) {
                    UnderlineField(
                        value = query, onChange = { query = it }, hint = "Search AniList by title",
                        keyboardType = KeyboardType.Text, imeAction = ImeAction.Search, onImeAction = {}, autoFocus = false,
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(AdmChip).padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        coil.compose.AsyncImage(
                            model = c.posterUrl, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier.size(width = 40.dp, height = 56.dp).clip(RoundedCornerShape(6.dp)),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(c.displayTitle, color = KiroText, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2)
                            Text("AniList ${c.id}" + if (c.episodes > 0) " · ${c.episodes} episodes" else "", color = Muted, fontSize = 12.sp)
                        }
                        AdmTextAction("Change") { chosen = null; query = "" }
                    }
                }
                if (c != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                        AdmPill("One episode", !batch) { batch = false }
                        AdmPill("Batch · paste links", batch) { batch = true }
                    }
                    if (batch) {
                        AdmLabel("2 · Paste the links, one per line")
                        Text(
                            "The episode number is read from each link (\"Episode 001\"). A link without one continues from the previous episode.",
                            color = Muted, fontSize = 12.sp, lineHeight = 17.sp,
                        )
                        Spacer(Modifier.height(10.dp))
                        Box(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 150.dp, max = 260.dp)
                                .clip(RoundedCornerShape(12.dp)).background(AdmChip).padding(12.dp),
                        ) {
                            androidx.compose.foundation.text.BasicTextField(
                                value = links,
                                onValueChange = { links = it },
                                textStyle = androidx.compose.ui.text.TextStyle(color = KiroText, fontSize = 12.sp, lineHeight = 17.sp),
                                cursorBrush = androidx.compose.ui.graphics.SolidColor(KiroAccent),
                                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Uri),
                                modifier = Modifier.fillMaxWidth(),
                                decorationBox = { inner ->
                                    if (links.isEmpty()) Text("https://…/Episode 001 Tagalog Dubbed.mp4\nhttps://…/Episode 002 Tagalog Dubbed.mp4", color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
                                    inner()
                                },
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            AdmTextAction("Paste") { clipboard.getText()?.text?.let { links = if (links.isBlank()) it else links.trimEnd() + "\n" + it } }
                            Spacer(Modifier.width(16.dp))
                            AdmTextAction("Clear") { links = "" }
                            Spacer(Modifier.weight(1f))
                            Text("Start at", color = Muted, fontSize = 12.sp)
                            Spacer(Modifier.width(8.dp))
                            Box(Modifier.width(56.dp)) {
                                UnderlineField(
                                    value = startEp, onChange = { if (it.length <= 4 && it.all(Char::isDigit)) startEp = it }, hint = "1",
                                    keyboardType = KeyboardType.Number, imeAction = ImeAction.Done, onImeAction = {}, autoFocus = false,
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        UnderlineField(
                            value = referer, onChange = { referer = it.trim() }, hint = "Referer (only if the host needs one)",
                            keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done, onImeAction = {}, autoFocus = false,
                        )
                        AdmLabel("Quality")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            listOf(0 to "Auto", 480 to "480p", 720 to "720p", 1080 to "1080p").forEach { (h, label) ->
                                AdmPill(label, quality == h) { quality = h }
                            }
                        }
                        val items = parsed.items
                        if (items.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            Text(
                                "${items.size} episodes · ${items.first().episode}–${items.last().episode}",
                                color = KiroText, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                            )
                            val notes = buildList {
                                if (parsed.gaps.isNotEmpty()) add("Missing: " + parsed.gaps.take(8).joinToString(", ") + if (parsed.gaps.size > 8) " …" else "")
                                if (parsed.duplicates > 0) add("${parsed.duplicates} duplicate link(s) skipped")
                                if (parsed.invalid > 0) add("${parsed.invalid} line(s) ignored (not a link)")
                            }
                            notes.forEach { Text(it, color = Color(0xFFFFB74D), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp)) }
                        }
                        Spacer(Modifier.height(14.dp))
                        PrimaryButton(
                            label = if (items.isEmpty()) "Publish" else "Publish ${items.size} episodes",
                            enabled = items.isNotEmpty() && !busy,
                            busy = busy,
                            onClick = {
                                busy = true
                                val list = items.map { com.biaruuu.kiro.data.TagalogDub.Entry("", c.id, c.displayTitle, c.posterUrl.orEmpty(), it.episode, it.url, quality, referer, 0L) }
                                com.biaruuu.kiro.data.TagalogDub.publishAll(list) { saved, error ->
                                    busy = false
                                    if (error == null) {
                                        links = ""
                                        com.biaruuu.kiro.ui.i18n.I18nToast.make(context, "Published $saved episodes.", Toast.LENGTH_SHORT).show()
                                    } else {
                                        com.biaruuu.kiro.ui.i18n.I18nToast.make(context, "Saved $saved, then failed: $error", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                        )
                    } else {
                        AdmLabel("2 · Episode and video")
                        UnderlineField(
                            value = episode, onChange = { if (it.length <= 4 && it.all(Char::isDigit)) episode = it }, hint = "Episode number",
                            keyboardType = KeyboardType.Number, imeAction = ImeAction.Next, onImeAction = {}, autoFocus = false,
                        )
                        Spacer(Modifier.height(10.dp))
                        UnderlineField(
                            value = url, onChange = { url = it.trim() }, hint = "Video link (.m3u8 or .mp4)",
                            keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next, onImeAction = {}, autoFocus = false,
                        )
                        Spacer(Modifier.height(10.dp))
                        UnderlineField(
                            value = referer, onChange = { referer = it.trim() }, hint = "Referer (only if the host needs one)",
                            keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done, onImeAction = {}, autoFocus = false,
                        )
                        AdmLabel("Quality")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            listOf(0 to "Auto", 480 to "480p", 720 to "720p", 1080 to "1080p").forEach { (h, label) ->
                                AdmPill(label, quality == h) { quality = h }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        val ep = episode.toIntOrNull() ?: 0
                        PrimaryButton(
                            label = "Publish",
                            enabled = ep > 0 && url.startsWith("http") && !busy,
                            busy = busy,
                            onClick = {
                                busy = true
                                com.biaruuu.kiro.data.TagalogDub.publish(
                                    com.biaruuu.kiro.data.TagalogDub.Entry("", c.id, c.displayTitle, c.posterUrl.orEmpty(), ep, url, quality, referer, 0L),
                                ) { error ->
                                    busy = false
                                    if (error == null) {
                                        episode = (ep + 1).toString(); url = ""
                                        com.biaruuu.kiro.ui.i18n.I18nToast.make(context, "Published episode $ep.", Toast.LENGTH_SHORT).show()
                                    } else {
                                        com.biaruuu.kiro.ui.i18n.I18nToast.make(context, "Couldn't publish: $error", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
        if (chosen == null) {
            items(results, key = { "r:" + it.id }) { a ->
                AdmCard(Modifier.clickable { chosen = a; results = emptyList() }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        coil.compose.AsyncImage(
                            model = a.posterUrl, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier.size(width = 36.dp, height = 50.dp).clip(RoundedCornerShape(6.dp)),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(a.displayTitle, color = KiroText, fontSize = 14.sp, maxLines = 2)
                            Text(listOf(a.format, if (a.seasonYear > 0) a.seasonYear.toString() else "").filter { !it.isNullOrEmpty() }.joinToString(" · "), color = Muted, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        item {
            Spacer(Modifier.height(8.dp))
            AdmSectionTitle("Published", count = entries.size)
        }
        if (entries.isEmpty()) {
            item { Text("Nothing published yet.", color = Muted, fontSize = 13.sp) }
        }
        entries.groupBy { it.anilistId }.forEach { (animeId, list) ->
            val sorted = list.sortedBy { it.episode }
            val open = animeId in expanded
            item(key = "g:$animeId") {
                AdmCard(Modifier.clickable { expanded = if (open) expanded - animeId else expanded + animeId }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        coil.compose.AsyncImage(
                            model = sorted.firstOrNull { it.poster.isNotBlank() }?.poster, contentDescription = null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier.size(width = 36.dp, height = 50.dp).clip(RoundedCornerShape(6.dp)),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(sorted.first().title.ifBlank { "AniList $animeId" }, color = KiroText, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                            val eps = sorted.map { it.episode }.toSet()
                            val gaps = (sorted.first().episode..sorted.last().episode).filter { it !in eps }
                            Text(
                                "${sorted.size} episodes · ${sorted.first().episode}–${sorted.last().episode}" +
                                    if (gaps.isNotEmpty()) " · missing ${gaps.size}" else "",
                                color = if (gaps.isNotEmpty()) Color(0xFFFFB74D) else Muted, fontSize = 12.sp,
                            )
                        }
                        AdmDeleteAction(what = "All ${sorted.size} Filipino dub episodes of ${sorted.first().title.ifBlank { "this anime" }} will be removed.") {
                            com.biaruuu.kiro.data.TagalogDub.deleteAll(sorted.map { it.id })
                        }
                    }
                }
            }
            if (open) {
                items(sorted, key = { it.id }) { e ->
                    Row(modifier = Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Episode ${e.episode}", color = KiroText, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Text("${if (e.quality > 0) "${e.quality}p" else "Auto"} · ${ago(e.createdAt)}", color = Muted, fontSize = 12.sp)
                        Spacer(Modifier.width(8.dp))
                        AdmDeleteAction(what = "Episode ${e.episode} will no longer appear as a Filipino Dub source.") {
                            com.biaruuu.kiro.data.TagalogDub.delete(e.id)
                        }
                    }
                }
            }
        }
    }
}


/** Staged releases: a new build reaches only the developer until it is made live here. */
@Composable
private fun ReleaseTab() {
    var list by remember { mutableStateOf<List<com.biaruuu.kiro.data.UpdateChecker.Release>?>(null) }
    var live by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(tick) {
        live = com.biaruuu.kiro.data.Rollout.allowed(force = true)
        list = com.biaruuu.kiro.data.UpdateChecker.all()
    }
    val mine = com.biaruuu.kiro.BuildConfig.VERSION_CODE
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = AdmListPad, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            AdmCard {
                AdmSectionTitle(
                    "Staged releases",
                    "A new build is offered only to you until you make it live. You get the update to test it; everyone else keeps the version they have.",
                )
                Spacer(Modifier.height(8.dp))
                Text("This phone: build $mine  ·  live for everyone: build ${if (live > 0) live else "none yet"}", color = AdmSoft, fontSize = 12.sp)
                status?.let { Text(it, color = if (it.startsWith("Done") || it.startsWith("Found") || it.startsWith("No newer")) Muted else AdmRed, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)) }
                val ctx = LocalContext.current
                val scope = rememberCoroutineScope()
                AdmTextAction("Check for a new build now") {
                    scope.launch {
                        com.biaruuu.kiro.data.Rollout.allowed(force = true)
                        val r = com.biaruuu.kiro.data.UpdateChecker.latest()
                        if (r != null && com.biaruuu.kiro.data.UpdateChecker.isNewer(r)) {
                            com.biaruuu.kiro.data.UpdateChecker.onLatest(ctx, r)
                            com.biaruuu.kiro.data.UpdateChecker.resetNotified(ctx)
                            val shown = com.biaruuu.kiro.data.UpdateWorker.notifyIfNew(ctx, r)
                            status = "Found ${r.version}${if (r.testing) " (test build)" else ""}." + if (shown) " Notification sent." else " Turn on Kiro notifications in system settings to get the alert."
                        } else status = "No newer build visible to this account yet."
                    }
                }
            }
        }
        val rows = list
        if (rows == null) item { AdmEmpty("Loading…") }
        else if (rows.isEmpty()) item { AdmEmpty("No builds found.") }
        else items(rows.size) { i ->
            val r = rows[i]
            val isLive = r.code <= live
            AdmCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Kiro ${r.version}", color = KiroText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text("build ${r.code}  ·  ${r.published}", color = Muted, fontSize = 12.sp)
                    }
                    AdmTag(if (isLive) "Live" else "Testing", strong = !isLive)
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!isLive) {
                        AdmTextAction(if (busy) "Saving…" else "Make live for everyone") {
                            if (!busy) {
                                busy = true; status = null
                                com.biaruuu.kiro.data.Rollout.set(r.code) { err -> busy = false; status = err ?: "Done: ${r.version} is live."; if (err == null) tick++ }
                            }
                        }
                    } else if (r.code < live) {
                        AdmTextAction("Pull back to this", Muted) {
                            if (!busy) {
                                busy = true; status = null
                                com.biaruuu.kiro.data.Rollout.set(r.code) { err -> busy = false; status = err ?: "Done: back to ${r.version}."; if (err == null) tick++ }
                            }
                        }
                    }
                }
            }
        }
    }
}
