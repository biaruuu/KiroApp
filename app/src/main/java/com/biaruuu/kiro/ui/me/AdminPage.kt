package com.biaruuu.kiro.ui.me

import com.biaruuu.kiro.ui.theme.KiroText
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.minimumInteractiveComponentSize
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

private class Letter(val id: String, val name: String, val message: String, val version: String, val createdAt: Long, val topic: String)
private class Report(val id: String, val title: String, val episode: Int, val provider: String, val tried: String, val quality: String, val problem: String, val device: String, val version: String, val createdAt: Long)

// ---- shared pieces ----

/** Every tab sits in a centred column so it reads well on tablets and landscape too. */
@Composable
internal fun AdmTabFrame(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = 720.dp).fillMaxSize()) { content() }
    }
}

@Composable
internal fun AdmSectionTitle(title: String, hint: String? = null, count: Int? = null) {
    Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = KiroText, fontSize = 16.sp, fontWeight = FontWeight.Bold, fontFamily = com.biaruuu.kiro.ui.theme.CrBrand)
            if (count != null) {
                Spacer(Modifier.width(8.dp))
                Text(count.toString(), color = Muted, fontSize = 12.sp, modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(AdmChip).padding(horizontal = 8.dp, vertical = 2.dp))
            }
        }
        if (hint != null) Text(hint, color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
    }
}

@Composable
internal fun AdmLabel(text: String) {
    Text(text.uppercase(), color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 12.dp, bottom = 2.dp))
}

@Composable
internal fun AdmCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    // A flat full-width block closed by a 1 dp divider, like the app's own lists.
    Column(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) { content() }
        Box(Modifier.fillMaxWidth().height(1.dp).background(com.biaruuu.kiro.ui.library.ListDivider))
    }
}

@Composable
internal fun AdmEmpty(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = Muted, fontSize = 14.sp)
    }
}

@Composable
internal fun AdmTag(text: String, strong: Boolean = false) {
    Text(
        text, color = if (strong) Color.White else AdmSoft, fontSize = 11.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(if (strong) com.biaruuu.kiro.ui.theme.KiroBlue else Color(0xFF23252B)).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** A pill the admin can tap to pick one option. */
@Composable
internal fun AdmPill(label: String, on: Boolean, onClick: () -> Unit) {
    Text(
        label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.minimumInteractiveComponentSize().heightIn(min = 36.dp).clip(RoundedCornerShape(20.dp)).background(if (on) com.biaruuu.kiro.ui.theme.KiroBlue else Color(0xFF23252B)).clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
internal fun AdmTextAction(label: String, color: Color = com.biaruuu.kiro.ui.theme.KiroBlue, onClick: () -> Unit) {
    Text(
        label, color = color, fontSize = 13.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.minimumInteractiveComponentSize().clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp),
    )
}

/** Delete with a confirmation, so one stray tap never removes something. */
@Composable
private fun AdmDeleteAction(label: String = "Delete", what: String, onConfirm: () -> Unit) {
    var ask by remember { mutableStateOf(false) }
    AdmTextAction(label, AdmRed) { ask = true }
    if (ask) AdmConfirm("$label?", what, label, danger = true, onDismiss = { ask = false }, onConfirm = onConfirm)
}

internal val AdmListPad = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp)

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
                com.biaruuu.kiro.ui.components.KiroToast.show("Couldn't save your developer card: ${it.message}", com.biaruuu.kiro.ui.components.KiroToast.Kind.Error)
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
    val presence by rememberPresenceDocs()
    val (liveCode, liveName) = rememberLiveBuild().value
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(10_000L); now = System.currentTimeMillis() } }
    val onlineDocs = presence.orEmpty().filter { it.fresh(now) }
    val onlineCount = onlineDocs.size
    val watchingCount = onlineDocs.count { it.title.isNotEmpty() || it.hidden }
    val outdatedCount = presence.orEmpty().count { isOutdated(it, liveCode, liveName) }
    var usersFilter by remember { mutableIntStateOf(0) }
    val liveOnline by com.biaruuu.kiro.data.GlobalSocket.roster.collectAsState()
    var section by remember { mutableStateOf<Int?>(null) }
    androidx.activity.compose.BackHandler(enabled = section != null) { section = null }
    fun openUsers(filter: Int) { usersFilter = filter; section = 0 }
    val tools = listOf(
        AdmTool(0, "Online", "Who is using Kiro right now and what they are watching", maxOf(onlineCount, liveOnline?.users?.size ?: 0), "Users", com.biaruuu.kiro.R.drawable.fluent_people_regular),
        AdmTool(7, "Versions", "Who runs an older build, and require updates", 0, "Users", com.biaruuu.kiro.R.drawable.fluent_arrow_up_filled),
        AdmTool(1, "Letters", "Messages users sent from the app", letterCount, "Inbox", com.biaruuu.kiro.R.drawable.fluent_inbox_regular),
        AdmTool(2, "Reports", "Broken episode reports from the player", reportCount, "Inbox", com.biaruuu.kiro.R.drawable.fluent_dismiss_circle_regular),
        AdmTool(3, "Announce", "Send news to every user's Notifications", 0, "Publish", com.biaruuu.kiro.R.drawable.fluent_send_regular),
        AdmTool(5, "Filipino dub", "Add Filipino dub episodes", 0, "Publish", com.biaruuu.kiro.R.drawable.fluent_mic_regular),
        AdmTool(8, "Wrapped preview", "Test the yearly recap", 0, "Publish", com.biaruuu.kiro.R.drawable.fluent_video_clip_multiple_regular),
        AdmTool(6, "Release", "Test a new version first, then make it live for everyone", 0, "Publish", com.biaruuu.kiro.R.drawable.fluent_arrow_download_regular),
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
        val tool = tools.firstOrNull { it.index == current }
        if (tool == null) {
            AdmTabFrame {
                LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 32.dp)) {
                    item(key = "summary") {
                        AdmSummary(
                            listOf(
                                AdmNumber("Online now", maxOf(onlineCount, liveOnline?.users?.size ?: 0)) { openUsers(0) },
                                AdmNumber("Watching", maxOf(watchingCount, liveOnline?.users?.count { it.title.isNotEmpty() } ?: 0)) { openUsers(1) },
                                AdmNumber("Outdated", outdatedCount) { openUsers(2) },
                                AdmNumber("Letters", letterCount) { section = 1 },
                                AdmNumber("Reports", reportCount) { section = 2 },
                            ),
                        )
                    }
                    tools.groupBy { it.group }.forEach { (group, rows) ->
                        item(key = "h:$group") {
                            Text(
                                group.uppercase(), color = com.biaruuu.kiro.ui.library.ListMuted, fontSize = 11.sp, fontFamily = com.biaruuu.kiro.ui.theme.CrBody, fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp),
                            )
                        }
                        items(rows, key = { "t:${it.index}" }) { t -> AdmRow(t.name, t.hint, t.count, t.icon) { if (t.index == 0) openUsers(0) else section = t.index } }
                    }
                }
            }
        } else {
            com.biaruuu.kiro.ui.library.ListsPageHeader(title = tool.name, back = true, onClose = { section = null })
            // Users uses the whole width, so wide screens can show the list and one person side by side.
            if (tool.index == 0) OnlineTab(usersFilter) else AdmTabFrame {
                when (tool.index) {
                    1 -> LettersTab()
                    2 -> ReportsTab()
                    3 -> AnnounceTab()
                    5 -> TagalogTab()
                    7 -> VersionsTab()
                    8 -> WrappedPreviewTab()
                    else -> ReleaseTab()
                }
            }
        }
    }
}

private class AdmTool(val index: Int, val name: String, val hint: String, val count: Int, val group: String, val icon: Int)

/** One flat row of the admin home: title, one line of help, a blue count when something is waiting. */
@Composable
private fun AdmRow(title: String, hint: String, count: Int, icon: Int, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(icon), null, tint = Color.White, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontSize = 16.sp, fontFamily = com.biaruuu.kiro.ui.theme.CrBrand, fontWeight = FontWeight.Bold)
                Text(hint, color = com.biaruuu.kiro.ui.library.ListMuted, fontSize = 13.sp, lineHeight = 18.sp, fontFamily = com.biaruuu.kiro.ui.theme.CrBody)
            }
            if (count > 0) {
                Text(
                    if (count > 99) "99+" else count.toString(), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(com.biaruuu.kiro.ui.theme.KiroBlue).padding(horizontal = 8.dp, vertical = 2.dp),
                )
                Spacer(Modifier.width(8.dp))
            }
            Text("›", color = com.biaruuu.kiro.ui.library.ListMuted, fontSize = 22.sp)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(com.biaruuu.kiro.ui.library.ListDivider))
    }
}

@Composable
private fun LettersTab() {
    var loaded by remember { mutableStateOf<List<Letter>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var topic by remember { mutableStateOf("All") }
    DisposableEffect(attempt) {
        val reg = FirebaseFirestore.getInstance().collection("feedback")
            .orderBy("createdAt", Query.Direction.DESCENDING).limit(100)
            .addSnapshotListener { snap, err ->
                failed = err != null
                if (snap == null) return@addSnapshotListener
                loaded = snap.documents.map { d ->
                    Letter(
                        d.id, d.getString("username").orEmpty().ifBlank { d.getString("uid").orEmpty().take(8) },
                        listOfNotNull(d.get("subject") as? String,d.get("message") as? String).joinToString("\n\n"),
                        d.getString("version").orEmpty(), (d.get("submittedAt") as? com.google.firebase.Timestamp)?.toDate()?.time
                            ?: (d.get("createdAt") as? Number)?.toLong() ?: 0L, d.getString("topic").orEmpty(),
                    )
                }
            }
        onDispose { reg.remove() }
    }
    if (failed) { AdmError("Letters could not be loaded.") { failed = false; loaded = null; attempt++ }; return }
    val letters = loaded
    if (letters == null) { AdmLoading(); return }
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
                    AdmDeleteAction(what = "The letter from ${l.name} will be removed for good.") {
                        FirebaseFirestore.getInstance().collection("feedback").document(l.id).delete()
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportsTab() {
    var loaded by remember { mutableStateOf<List<Report>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    DisposableEffect(attempt) {
        val reg = FirebaseFirestore.getInstance().collection("reports")
            .orderBy("createdAt", Query.Direction.DESCENDING).limit(100)
            .addSnapshotListener { snap, err ->
                failed = err != null
                if (snap == null) return@addSnapshotListener
                loaded = snap.documents.map { d ->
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
    if (failed) { AdmError("Reports could not be loaded.") { failed = false; loaded = null; attempt++ }; return }
    val reports = loaded
    if (reports == null) { AdmLoading(); return }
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
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
                    AdmDeleteAction(label = "Mark done", what = "The report for ${r.title} will be removed from the list.") {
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
    var ask by remember { mutableStateOf(false) }
    val card by Announcements.admin.collectAsState()

    fun send() {
        busy = true
        status = null
        com.biaruuu.kiro.data.GlobalSocket.announce(token.trim(), text.trim(), profile.username, seconds * 1000L) { err ->
            busy = false
            status = err ?: "Sent."
            if (err == null) text = ""
        }
    }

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
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Stays", color = Muted, fontSize = 12.sp)
            listOf(8, 12, 20, 30).forEach { sec -> AdmPill("${sec}s", sec == seconds) { seconds = sec } }
        }
        AdmLabel("Live preview · on users' screens")
        com.biaruuu.kiro.ui.components.LivePromptCard(
            name = profile.username.ifBlank { "Developer" },
            nameFont = com.biaruuu.kiro.data.NameStyles.family(context, card?.nameFont.orEmpty()),
            avatar = profile.avatar, decoration = profile.decoration,
            text = text.ifBlank { "Message" }, likes = 0, dislikes = 0, choice = null, progress = 1f,
            onClose = {}, onReact = {},
        )
        Spacer(Modifier.height(12.dp))
        PrimaryButton(
            label = "Send live prompt",
            enabled = connected && token.isNotBlank() && text.isNotBlank() && profile.username.isNotBlank(),
            busy = busy,
            onClick = { ask = true },
        )
        if (ask) AdmConfirm(
            "Send to every open phone?", "\"${text.trim()}\" appears right away for $seconds seconds.", "Send",
            onDismiss = { ask = false }, onConfirm = { send() },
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
    val announcements by Announcements.list.collectAsState()
    val card by Announcements.admin.collectAsState()
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<String?>(null) }
    // 0 = everyone, 1 = only phones on an older build than the live one, 2 = only people with Kiro open right now.
    var audience by remember { mutableIntStateOf(0) }
    // Two composers, one at a time, so the screen has a single primary button.
    var livePrompt by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val (liveCode, _) = rememberLiveBuild().value
    val olderThan = maxOf(liveCode, com.biaruuu.kiro.BuildConfig.VERSION_CODE)
    val people by rememberPresenceDocs()
    val reach = people?.let { list ->
        when (audience) {
            1 -> list.count { it.code in 1 until olderThan }
            2 -> list.count { it.fresh(System.currentTimeMillis()) }
            else -> list.size
        }
    }
    val toast = com.biaruuu.kiro.ui.components.KiroToast
    val audienceName = when (audience) { 1 -> "people on older builds"; 2 -> "people with Kiro open now"; else -> "every user" }

    fun send() {
        val col = FirebaseFirestore.getInstance().collection("announcements")
        val id = editing
        val fail = { e: Exception -> toast.show("Couldn't save: ${e.message}", com.biaruuu.kiro.ui.components.KiroToast.Kind.Error) }
        if (id == null) {
            val doc = hashMapOf<String, Any>("title" to title.trim(), "body" to body.trim(), "createdAt" to System.currentTimeMillis())
            if (audience == 1) doc["maxBuild"] = olderThan
            if (audience == 2) doc["liveOnly"] = true
            col.add(doc)
                .addOnSuccessListener { toast.show("Announcement sent.", com.biaruuu.kiro.ui.components.KiroToast.Kind.Success) }
                .addOnFailureListener(fail)
        } else {
            col.document(id).update(mapOf("title" to title.trim(), "body" to body.trim()))
                .addOnSuccessListener { toast.show("Announcement updated.", com.biaruuu.kiro.ui.components.KiroToast.Kind.Success) }
                .addOnFailureListener(fail)
        }
        title = ""; body = ""; editing = null; audience = 0
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().imePadding(),
        contentPadding = AdmListPad,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AdmPill("Announcement", !livePrompt) { livePrompt = false }
                AdmPill("Live prompt", livePrompt) { livePrompt = true }
            }
        }
        if (livePrompt) item { LiveAnnounceCard() }
        else item {
            AdmCard {
                AdmSectionTitle(if (editing == null) "New announcement" else "Edit announcement", "Appears in Notifications, and as a system notification for anyone with Kiro open.")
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
                if (editing == null) {
                    AdmLabel("Audience")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AdmPill("Everyone", audience == 0) { audience = 0 }
                        AdmPill("Older builds", audience == 1) { audience = 1 }
                        AdmPill("Online now", audience == 2) { audience = 2 }
                    }
                    Text(
                        when (audience) {
                            1 -> "Only phones running a build older than $olderThan."
                            2 -> "Only people with Kiro open now; others see it only if they open the app within 10 minutes."
                            else -> "Everyone with Kiro, now or the next time they open it."
                        },
                        color = Muted, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 6.dp),
                    )
                    Text(
                        if (reach == null) "Counting people…" else "About $reach ${if (reach == 1) "person" else "people"} from the saved list",
                        color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp),
                    )
                }
                AdmLabel("Live preview · in the app")
                NoticeRow(card, title.ifBlank { "Title" }, body.ifBlank { "Message" }, "just now", unread = true, bodyLines = 2, inset = 0.dp)
                AdmLabel("Live preview · phone notification")
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF23252B)).padding(14.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    androidx.compose.material3.Icon(
                        androidx.compose.ui.res.painterResource(com.biaruuu.kiro.R.drawable.ic_kiro_mark), null,
                        tint = com.biaruuu.kiro.ui.theme.KiroBlue, modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Kiro · now", color = com.biaruuu.kiro.ui.library.ListMuted, fontSize = 12.sp)
                        Text(title.ifBlank { "Title" }, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text(body.ifBlank { "Message" }, color = AdmSoft, fontSize = 13.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.height(12.dp))
                PrimaryButton(
                    label = if (editing == null) "Send to $audienceName" else "Save changes",
                    enabled = title.isNotBlank() && body.isNotBlank(),
                    busy = false,
                    onClick = { if (editing == null) confirm = true else send() },
                )
                if (editing != null) {
                    Spacer(Modifier.height(4.dp))
                    AdmTextAction("Cancel editing", Muted) { title = ""; body = ""; editing = null }
                }
            }
            Spacer(Modifier.height(8.dp))
            AdmSectionTitle("Sent", count = announcements.size)
        }
        if (!livePrompt && announcements.isEmpty()) {
            item { Text("Nothing sent yet.", color = Muted, fontSize = 13.sp) }
        }
        if (!livePrompt) items(announcements, key = { it.id }) { a ->
            NoticeRow(card, a.title, a.body, ago(a.createdAt), unread = false, bodyLines = 4, inset = 0.dp) {
                if (a.maxBuild > 0) { Spacer(Modifier.height(6.dp)); AdmTag("Builds below ${a.maxBuild}") }
                if (a.liveOnly) { Spacer(Modifier.height(6.dp)); AdmTag("Online only") }
                Row {
                    AdmTextAction("Edit") { title = a.title; body = a.body; editing = a.id }
                    AdmDeleteAction(what = "Users will no longer see \"${a.title}\".") {
                        FirebaseFirestore.getInstance().collection("announcements").document(a.id).delete()
                    }
                }
            }
        }
    }
    if (confirm) {
        AdmConfirm(
            "Send to $audienceName?", "\"${title.trim()}\" cannot be unsent, but you can edit or delete it afterwards.", "Send",
            onDismiss = { confirm = false }, onConfirm = { send() },
        )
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
                                        com.biaruuu.kiro.ui.components.KiroToast.show("Published $saved episodes.", com.biaruuu.kiro.ui.components.KiroToast.Kind.Success)
                                    } else {
                                        com.biaruuu.kiro.ui.components.KiroToast.show("Saved $saved, then failed: $error", com.biaruuu.kiro.ui.components.KiroToast.Kind.Error)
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
                                        com.biaruuu.kiro.ui.components.KiroToast.show("Published episode $ep.", com.biaruuu.kiro.ui.components.KiroToast.Kind.Success)
                                    } else {
                                        com.biaruuu.kiro.ui.components.KiroToast.show("Couldn't publish: $error", com.biaruuu.kiro.ui.components.KiroToast.Kind.Error)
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
    var minimum by remember { mutableStateOf<com.biaruuu.kiro.data.Rollout.Minimum?>(null) }
    var requireAsk by remember { mutableStateOf<com.biaruuu.kiro.data.UpdateChecker.Release?>(null) }
    LaunchedEffect(tick) {
        live = com.biaruuu.kiro.data.Rollout.allowed(force = true)
        minimum = com.biaruuu.kiro.data.Rollout.minimum(force = true)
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
                Text(
                    minimum?.let { "Required minimum: build ${it.code}${if (it.version.isNotBlank()) " (v${it.version})" else ""}. Older builds are blocked until they update." } ?: "No minimum required: people see the update page only for newer live builds.",
                    color = if (minimum != null) AdmSoft else Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp),
                )
                status?.let { Text(it, color = if (it.startsWith("Done") || it.startsWith("Found") || it.startsWith("No newer")) Muted else AdmRed, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)) }
                val ctx = LocalContext.current
                val scope = rememberCoroutineScope()
                if (minimum != null) AdmTextAction("Remove requirement", AdmRed) {
                    com.biaruuu.kiro.data.Rollout.setMinimum(null) { err -> status = err ?: "Done: requirement removed."; if (err == null) tick++ }
                }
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
        item {
            var diagnostics by remember { mutableStateOf(false) }
            Column {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { diagnostics = !diagnostics },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Diagnostics", color = Color.White, fontSize = 16.sp, fontFamily = com.biaruuu.kiro.ui.theme.CrBrand, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(if (diagnostics) "Hide" else "Show", color = com.biaruuu.kiro.ui.theme.KiroBlue, fontSize = 13.sp)
                }
                if (diagnostics) { AniListTrafficCard(); CatalogCard() }
            }
        }
        item {
            requireAsk?.let { r ->
                AdmConfirm(
                    "Require ${r.version}?", "Everyone on an older build will be blocked until they update.", "Require it",
                    onDismiss = { requireAsk = null }, onConfirm = { requireRelease(r, live) { tick++ } },
                )
            }
        }
        val rows = list
        if (rows == null) item { AdmLoading(4) }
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
                    }
                    if (r.code > (minimum?.code ?: 0) && r.apkUrl.isNotBlank()) {
                        AdmTextAction("Require this version") { requireAsk = r }
                    }
                    if (isLive && r.code < live) {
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

/** Live AniList request counts, so a test build can be checked on a phone. Memory only; resets daily. */
@Composable
private fun AniListTrafficCard() {
    val g by com.biaruuu.kiro.data.AniListGate.state.collectAsState()
    // The gate only publishes when something happens; tick once a second so "paused for N s" counts down.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(1_000L)
            now = System.currentTimeMillis()
        }
    }
    val pausedFor = ((g.pausedUntilMs - now + 999) / 1000).coerceAtLeast(0)
    AdmCard {
        AdmSectionTitle("AniList traffic", "This phone's requests. Counts reset each day.")
        AdmKeyValue("Last 60 seconds", "${g.requestsLastMinute} requests, ${g.queued} waiting")
        AdmKeyValue("Rate limited today", "${g.rateLimited429Today}", alert = g.rateLimited429Today > 0)
        AdmKeyValue("Pause", if (pausedFor > 0) "$pausedFor s left" else "Not paused", alert = pausedFor > 0)
        AdmKeyValue("Saved / network / shared", "${g.cacheHits} / ${g.networkCalls} / ${g.coalesced}")
        val by = g.bySource.entries.sortedByDescending { it.value }.joinToString(", ") { "${it.key} ${it.value}" }
        AdmKeyValue("By screen", if (by.isEmpty()) "nothing yet" else by)
    }
}


/** Kiro's own anime catalog: when the free sync job last ran, what it did, and where this phone's cards came from. */
@Composable
private fun CatalogCard() {
    val stats by com.biaruuu.kiro.data.Catalog.stats.collectAsState()
    var last by remember { mutableStateOf<org.json.JSONObject?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val answer = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.biaruuu.kiro.data.Catalog.syncStatus() }
        last = answer
        failed = answer == null
    }
    AdmCard {
        AdmSectionTitle("Catalog", "Kiro's own copy of anime info and title logos in Supabase. Updates every 15 minutes.")
        Spacer(Modifier.height(8.dp))
        val status = last
        when {
            failed -> AdmKeyValue("Status", "Cannot reach the database", alert = true)
            status == null -> AdmKeyValue("Status", "Loading…")
            status.isNull("last_run") -> AdmKeyValue("Last run", "Not yet")
            else -> {
                val ran = try { java.time.OffsetDateTime.parse(status.optString("last_run")).toInstant().toEpochMilli() } catch (_: Exception) { null }
                val ago = ran?.let { ((System.currentTimeMillis() - it) / 60_000L).coerceAtLeast(0) }
                AdmKeyValue("Last run", if (ago == null) "unknown" else if (ago < 1) "just now" else "$ago min ago")
                AdmKeyValue("Added / saved", "${status.optInt("last_added")} / ${status.optInt("last_written")}")
                AdmKeyValue("Titles", "${status.optInt("doc_count")}")
                val err = status.optString("last_error")
                AdmKeyValue("Last problem", err.ifEmpty { "None" }, alert = err.isNotEmpty())
            }
        }
        AdmKeyValue("Logos from this phone / database", "${stats.phone} / ${stats.database}")
        AdmKeyValue("Database requests", "${stats.requests}")
    }
}

/** Opens Kiro Wrapped at any time, so it can be checked before and outside its season. */
@Composable
private fun WrappedPreviewTab() {
    val thisYear = remember { java.time.LocalDate.now().year }
    var year by remember { mutableIntStateOf(com.biaruuu.kiro.data.Wrapped.season().takeIf { it > 0 } ?: thisYear) }
    var open by remember { mutableIntStateOf(0) } // 1 = sample numbers, 2 = my own
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(AdmListPad)) {
        AdmSectionTitle("Kiro Wrapped", "Users see it on their Me tab from 1 December to 15 January.")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(thisYear - 1, thisYear).forEach { y -> AdmPill("$y", y == year) { year = y } }
        }
        Spacer(Modifier.height(16.dp))
        PrimaryButton(label = "Open with sample data", enabled = true, busy = false, onClick = { open = 1 })
        AdmTextAction("Open with my own data") { open = 2 }
    }
    if (open > 0) com.biaruuu.kiro.ui.wrapped.WrappedStory(year, sample = open == 1) { open = 0 }
}
