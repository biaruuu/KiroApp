package com.biaruuu.kiro.ui.me

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.biaruuu.kiro.BuildConfig
import com.biaruuu.kiro.data.GlobalSocket
import com.biaruuu.kiro.data.Rollout
import com.biaruuu.kiro.data.UpdateChecker
import com.biaruuu.kiro.ui.auth.UnderlineField
import com.biaruuu.kiro.ui.components.DecoratedAvatar
import com.biaruuu.kiro.ui.components.KiroToast
import com.biaruuu.kiro.ui.i18n.Text
import com.biaruuu.kiro.ui.library.ListDivider
import com.biaruuu.kiro.ui.library.ListMuted
import com.biaruuu.kiro.ui.theme.CrBody
import com.biaruuu.kiro.ui.theme.CrBrand
import com.biaruuu.kiro.ui.theme.KiroBlue
import com.biaruuu.kiro.ui.theme.KiroText
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException

private val UsrGreen = Color(0xFF3DDC84)
private val UsrAmber = Color(0xFFFFB84D)
private val UsrRed = Color(0xFFFF6B6B)

/** Builds older than this one (1.0.19) have no "Please update" page, so the app cannot force them. */
internal const val GATE_SINCE_CODE = 243
internal const val GATE_SINCE_NAME = "1.0.19"

/** Two heartbeats (45 s) plus a margin. Older builds beat every 2 minutes and write no server time, so they get the old window. */
private const val FRESH_MS = 100_000L
private const val FRESH_LEGACY_MS = 165_000L

/** One person's saved presence entry. [seenMs] is the server's clock when the phone sent it (the phone's clock for old builds). */
internal class PresenceDoc(
    val uid: String, val name: String, val online: Boolean, val seenMs: Long, val serverTime: Boolean,
    val version: String, val code: Int, val title: String, val episode: Int, val hidden: Boolean,
) {
    fun fresh(now: Long) = online && now - seenMs < (if (serverTime) FRESH_MS else FRESH_LEGACY_MS)
}

internal fun parsePresence(d: DocumentSnapshot): PresenceDoc {
    val w = d.get("watching") as? Map<*, *>
    val server = d.getTimestamp("seenAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time
    return PresenceDoc(
        d.id, d.getString("username").orEmpty().ifBlank { "User" }, d.getBoolean("online") == true,
        server ?: (d.getLong("lastSeen") ?: 0L), server != null,
        d.getString("version").orEmpty(), (d.getLong("versionCode") ?: 0L).toInt(),
        (w?.get("title") as? String).orEmpty(), (w?.get("episode") as? Number)?.toInt() ?: 0,
        d.getBoolean("hidden") == true,
    )
}

/** Live list of every saved presence entry (realtime Firestore listener). Null until the first answer. */
@Composable
internal fun rememberPresenceDocs(): androidx.compose.runtime.State<List<PresenceDoc>?> {
    val state = remember { mutableStateOf<List<PresenceDoc>?>(null) }
    DisposableEffect(Unit) {
        val reg = FirebaseFirestore.getInstance().collection("presence").addSnapshotListener { snap, err ->
            if (err != null && state.value == null) state.value = emptyList()
            if (snap != null) state.value = snap.documents.map(::parsePresence)
        }
        onDispose { reg.remove() }
    }
    return state
}

/** uid -> "blocked" / "removed" for every account the developer acted on. */
@Composable
internal fun rememberBlocked(): androidx.compose.runtime.State<Map<String, String>> {
    val state = remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    DisposableEffect(Unit) {
        val reg = FirebaseFirestore.getInstance().collection("blocked").addSnapshotListener { snap, _ ->
            if (snap != null) state.value = snap.documents.associate { it.id to (it.getString("kind") ?: "blocked") }
        }
        onDispose { reg.remove() }
    }
    return state
}

/** The newest build that is live for everyone: (code, version name). */
@Composable
internal fun rememberLiveBuild(): androidx.compose.runtime.State<Pair<Int, String>> =
    produceState(0 to "") {
        val code = Rollout.allowed()
        val name = UpdateChecker.all().firstOrNull { it.code == code }?.version.orEmpty()
        value = code to name
    }

internal fun isOutdated(d: PresenceDoc, liveCode: Int, liveName: String): Boolean =
    if (d.code > 0) liveCode > 0 && d.code < liveCode
    else liveName.isNotEmpty() && d.version.isNotEmpty() && UpdateChecker.isNewer(liveName, d.version)

/** True when this build has no "Please update" page, so the app cannot make it update. */
internal fun cannotForce(d: PresenceDoc): Boolean =
    if (d.code > 0) d.code < GATE_SINCE_CODE else d.version.isNotEmpty() && UpdateChecker.isNewer(GATE_SINCE_NAME, d.version)

// ---------------------------------------------------------------------------------------------------
// Account actions
// ---------------------------------------------------------------------------------------------------

private fun removeFromList(uid: String) {
    FirebaseFirestore.getInstance().collection("presence").document(uid).delete()
        .addOnSuccessListener { KiroToast.show("Removed from the list.", KiroToast.Kind.Success) }
        .addOnFailureListener { KiroToast.show("Couldn't remove: ${it.message}", KiroToast.Kind.Error) }
}

private fun setBlocked(uid: String, blocked: Boolean) {
    val db = FirebaseFirestore.getInstance()
    val task = if (blocked) db.collection("blocked").document(uid)
        .set(hashMapOf("kind" to "blocked", "at" to System.currentTimeMillis()))
    else db.collection("blocked").document(uid).delete()
    task.addOnSuccessListener { KiroToast.show(if (blocked) "Account blocked." else "Account unblocked.", KiroToast.Kind.Success) }
        .addOnFailureListener { KiroToast.show("Couldn't save: ${it.message}", KiroToast.Kind.Error) }
}

private fun removeAccount(uid: String, done: () -> Unit) {
    FirebaseFunctions.getInstance().getHttpsCallable("kiroAdminRemove").call(hashMapOf("uid" to uid))
        .addOnSuccessListener {
            KiroToast.show("Account removed. Their data is being deleted.", KiroToast.Kind.Success)
            done()
        }
        .addOnFailureListener { e ->
            val code = (e as? FirebaseFunctionsException)?.code
            val msg = when (code) {
                FirebaseFunctionsException.Code.NOT_FOUND -> "Server function is not deployed yet."
                FirebaseFunctionsException.Code.PERMISSION_DENIED -> "Only the developer account can do this."
                FirebaseFunctionsException.Code.RESOURCE_EXHAUSTED -> "Limit reached: 10 removals per hour."
                else -> e.message ?: "Couldn't remove the account."
            }
            KiroToast.show(msg, KiroToast.Kind.Error)
            done()
        }
}

/** The "..." menu of a person: tidy the list, block (reversible) or remove the account (permanent). */
@Composable
private fun UserMenu(uid: String, name: String, blocked: String?) {
    var open by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var ask by remember { mutableIntStateOf(0) } // 1 = remove from list, 2 = block
    Box {
        Box(Modifier.size(48.dp).clickable { open = true }, contentAlignment = Alignment.Center) {
            Text("⋮", color = ListMuted, fontSize = 20.sp)
        }
        androidx.compose.material3.DropdownMenu(
            expanded = open, onDismissRequest = { open = false }, modifier = Modifier.background(Color(0xFF23252B)),
        ) {
            androidx.compose.material3.DropdownMenuItem(
                text = { Text("Remove from list", color = KiroText, fontSize = 14.sp) },
                onClick = { open = false; ask = 1 },
            )
            androidx.compose.material3.DropdownMenuItem(
                text = { Text(if (blocked == "blocked") "Unblock" else "Block", color = KiroText, fontSize = 14.sp) },
                onClick = { open = false; if (blocked == "blocked") setBlocked(uid, false) else ask = 2 },
            )
            androidx.compose.material3.DropdownMenuItem(
                text = { Text("Remove account", color = UsrRed, fontSize = 14.sp) },
                onClick = { open = false; confirm = true },
            )
        }
    }
    if (confirm) RemoveAccountDialog(uid, name) { confirm = false }
    ListOrBlockDialog(uid, name, ask) { ask = 0 }
}

/** Confirmation for the two reversible actions. [ask]: 0 = closed, 1 = remove from list, 2 = block. */
@Composable
private fun ListOrBlockDialog(uid: String, name: String, ask: Int, onClose: () -> Unit) {
    if (ask == 1) AdmConfirm(
        "Remove $name from the list?", "Only the entry in this list is deleted. The account stays.", "Remove",
        danger = true, onDismiss = onClose, onConfirm = { removeFromList(uid) },
    )
    if (ask == 2) AdmConfirm(
        "Block $name?", "Their account is blocked until you unblock it.", "Block",
        danger = true, onDismiss = onClose, onConfirm = { setBlocked(uid, true) },
    )
}

/** Permanent removal: the username has to be typed first. */
@Composable
private fun RemoveAccountDialog(uid: String, name: String, onClose: () -> Unit) {
    var typed by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        containerColor = Color(0xFF141519),
        title = { Text("Remove $name?", color = KiroText, fontSize = 18.sp, fontFamily = CrBrand, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text(
                    "Their account and data will be deleted and they will be signed out. This cannot be undone.",
                    color = Color(0xFFD0D0D4), fontSize = 14.sp, lineHeight = 20.sp,
                )
                Spacer(Modifier.height(12.dp))
                UnderlineField(
                    value = typed, onChange = { typed = it }, hint = "Type \"$name\" to confirm",
                    keyboardType = KeyboardType.Text, imeAction = ImeAction.Done, onImeAction = {}, autoFocus = false,
                )
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(
                enabled = !busy && typed.trim().equals(name.trim(), ignoreCase = true),
                onClick = { busy = true; removeAccount(uid) { busy = false; onClose() } },
            ) { Text(if (busy) "Removing…" else "Remove account", color = UsrRed) }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(enabled = !busy, onClick = onClose) { Text("Cancel", color = ListMuted) }
        },
    )
}

// ---------------------------------------------------------------------------------------------------
// Online tab
// ---------------------------------------------------------------------------------------------------

/** One line of the list: who they are, what they are doing, which build they run. */
private class OnlineRow(
    val uid: String, val name: String, val avatar: String, val decoration: String, val version: String, val code: Int,
    val title: String, val episode: Int, val hidden: Boolean, val online: Boolean, val seenMs: Long, val since: Long,
    val outdated: Boolean,
)

private fun agoShort(ms: Long, now: Long): String {
    if (ms <= 0L) return ""
    val s = ((now - ms) / 1000).coerceAtLeast(0)
    return when {
        s < 60 -> "now"
        s < 3600 -> "${s / 60} min ago"
        s < 86400 -> "${s / 3600} h ago"
        else -> "${s / 86400} d ago"
    }
}

@Composable
internal fun OnlineTab(initialFilter: Int = 0) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("kiro_global", android.content.Context.MODE_PRIVATE) }
    var token by remember { mutableStateOf(prefs.getString("admin_token", "").orEmpty().trim()) }
    var draft by remember { mutableStateOf("") }
    val roster by GlobalSocket.roster.collectAsState()
    val rosterError by GlobalSocket.rosterError.collectAsState()
    val connected by GlobalSocket.connected.collectAsState()
    // The server pushes the list the moment someone arrives, leaves or starts a video.
    DisposableEffect(token) {
        if (token.isNotBlank()) GlobalSocket.adminWatch(token)
        onDispose { GlobalSocket.adminStop() }
    }
    LaunchedEffect(connected) { if (connected && token.isNotBlank()) GlobalSocket.adminWatch(token) }

    val docs by rememberPresenceDocs()
    val blocked by rememberBlocked()
    val (liveCode, liveName) = rememberLiveBuild().value
    val me = remember { FirebaseAuth.getInstance().currentUser?.uid }

    // "Online" fades on its own, so the clock ticks every 10 s (rows keep stable keys; only changed rows redraw).
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(10_000L); now = System.currentTimeMillis() } }
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(token, connected) { waited = false; kotlinx.coroutines.delay(8_000L); waited = true }

    var filter by remember { mutableIntStateOf(initialFilter) }
    var sort by remember { mutableIntStateOf(0) } // 0 = most recent, 1 = name, 2 = version
    var selected by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }

    val built by remember(docs, roster, liveCode, liveName, now / 10_000L) {
        derivedStateOf {
            val saved = docs.orEmpty()
            val byUid = saved.associateBy { it.uid }
            val socketUsers = roster?.users.orEmpty()
            val socketIds = socketUsers.map { it.uid }.toSet()
            val fromSocket = socketUsers.map { p ->
                val d = byUid[p.uid]
                OnlineRow(
                    p.uid, p.name.ifBlank { d?.name ?: "User" }, p.avatar, p.decoration, p.version.ifBlank { d?.version.orEmpty() }, d?.code ?: 0,
                    p.title, p.episode, p.title.isEmpty() && d?.hidden == true, true, now, p.since,
                    d?.let { isOutdated(it, liveCode, liveName) } ?: (liveName.isNotEmpty() && p.version.isNotEmpty() && UpdateChecker.isNewer(liveName, p.version)),
                )
            }
            val fromSaved = saved.filter { it.fresh(now) && it.uid !in socketIds }.map {
                OnlineRow(it.uid, it.name, "", "", it.version, it.code, it.title, it.episode, it.hidden, true, it.seenMs, 0L, isOutdated(it, liveCode, liveName))
            }
            val online = (fromSocket + fromSaved).sortedWith(
                compareByDescending<OnlineRow> { it.title.isNotEmpty() }.thenByDescending { it.hidden }.thenBy { it.name.lowercase() },
            )
            val onlineIds = online.map { it.uid }.toSet()
            val earlier = saved.filter { it.uid !in onlineIds }.sortedByDescending { it.seenMs }.map {
                OnlineRow(it.uid, it.name, "", "", it.version, it.code, "", 0, false, false, it.seenMs, 0L, isOutdated(it, liveCode, liveName))
            }
            Triple(online, earlier, maxOf(roster?.total ?: 0, online.size))
        }
    }
    val (onlineAll, earlierAll, total) = built
    val q = query.trim().lowercase()
    fun keep(r: OnlineRow) = (q.isEmpty() || r.name.lowercase().contains(q)) && when (filter) {
        1 -> r.title.isNotEmpty() || r.hidden
        2 -> r.outdated
        3 -> blocked[r.uid] == "blocked"
        else -> true
    }
    fun order(list: List<OnlineRow>) = when (sort) {
        1 -> list.sortedBy { it.name.lowercase() }
        2 -> list.sortedWith(compareByDescending<OnlineRow> { it.code }.thenByDescending { it.version })
        else -> list
    }
    val onlineShown = order(onlineAll.filter(::keep).filter { blocked[it.uid] != "removed" })
    // The plain list keeps "Earlier" short; a search or filter looks through everyone.
    val earlierShown = order(earlierAll.filter(::keep).filter { blocked[it.uid] != "removed" }.take(if (filter == 0 && q.isEmpty()) 60 else 300))
    val watching = onlineAll.count { it.title.isNotEmpty() || it.hidden }
    val signedOut = (total - onlineAll.size).coerceAtLeast(0)

    val live = connected && roster != null
    val statusText = when {
        live -> "Live"
        !connected && !waited -> "Connecting…"
        !connected -> "Reconnecting… showing the saved list"
        !waited -> "Waking up the live server…"
        else -> "Reconnecting… showing the saved list"
    }
    val person = (onlineAll + earlierAll).firstOrNull { it.uid == selected }

    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
    val wide = maxWidth >= 840.dp
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.Center) {
        LazyColumn(modifier = Modifier.widthIn(max = if (wide) 480.dp else 720.dp).weight(1f, fill = false).fillMaxSize().imePadding(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 32.dp)) {
        item {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(if (live) KiroBlue else UsrAmber))
                    Spacer(Modifier.width(8.dp))
                    Text(statusText, color = if (live) ListMuted else UsrAmber, fontSize = 12.sp, fontFamily = CrBody)
                }
                Spacer(Modifier.height(6.dp))
                Text("${onlineAll.size} online · $watching watching", color = Color.White, fontSize = 22.sp, fontFamily = CrBrand, fontWeight = FontWeight.Bold)
                Text(
                    "${docs?.size ?: 0} users saved" + if (signedOut > 0) " · $signedOut signed out" else "",
                    color = ListMuted, fontSize = 13.sp, fontFamily = CrBody,
                )
            }
        }
        if (token.isBlank() || rosterError != null) {
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text("Connect the live server", color = Color.White, fontSize = 16.sp, fontFamily = CrBrand, fontWeight = FontWeight.Bold)
                    Text(
                        rosterError ?: "Enter your admin token once to see who is online, live. It is the same one used for live prompts.",
                        color = ListMuted, fontSize = 13.sp, lineHeight = 18.sp, fontFamily = CrBody, modifier = Modifier.padding(top = 2.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    UnderlineField(
                        value = draft, onChange = { draft = it }, hint = "Admin token (ADMIN_TOKEN on the server)",
                        keyboardType = KeyboardType.Password, imeAction = ImeAction.Done, onImeAction = {}, autoFocus = false,
                        transformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    )
                    AdmTextAction("Connect", KiroBlue) {
                        val t = draft.trim()
                        if (t.isNotEmpty()) { prefs.edit().putString("admin_token", t).apply(); token = t; draft = "" }
                    }
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AdmPill("All", filter == 0) { filter = 0 }
                    AdmPill("Watching $watching", filter == 1) { filter = 1 }
                    AdmPill("Outdated ${(onlineAll + earlierAll).count { it.outdated }}", filter == 2) { filter = 2 }
                    AdmPill("Blocked ${(onlineAll + earlierAll).count { blocked[it.uid] == "blocked" }}", filter == 3) { filter = 3 }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    Text("Sort", color = ListMuted, fontSize = 12.sp, fontFamily = CrBody)
                    listOf("Recent", "Name", "Version").forEachIndexed { i, label ->
                        AdmTextAction(label, if (sort == i) KiroBlue else ListMuted) { sort = i }
                    }
                }
                UnderlineField(
                    value = query, onChange = { query = it }, hint = "Search by name",
                    keyboardType = KeyboardType.Text, imeAction = ImeAction.Search, onImeAction = {}, autoFocus = false, minHeight = 52.dp,
                )
            }
        }
        if (docs == null) {
            item { AdmLoading(4) }
        } else {
            if (onlineShown.isEmpty()) item {
                Text(if (filter == 3) "No blocked user is online." else if (q.isNotEmpty() || filter != 0) "Nobody online matches." else "Nobody is online right now.", color = ListMuted, fontSize = 13.sp, fontFamily = CrBody, modifier = Modifier.padding(16.dp))
            }
            items(onlineShown, key = { "o:" + it.uid }) { r -> UserLine(r, now, blocked[r.uid], r.uid == me, wide && r.uid == selected) { selected = r.uid } }
            if (earlierShown.isNotEmpty()) {
                item { Text("Earlier", color = Color.White, fontSize = 16.sp, fontFamily = CrBrand, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 4.dp)) }
                items(earlierShown, key = { "e:" + it.uid }) { r -> UserLine(r, now, blocked[r.uid], r.uid == me, wide && r.uid == selected) { selected = r.uid } }
            }
        }
    }
    if (wide) {
        Box(Modifier.width(1.dp).fillMaxHeight().background(ListDivider))
        Box(Modifier.widthIn(max = 420.dp).weight(1f, fill = false).fillMaxSize()) {
            if (person == null) AdmEmpty("Pick someone to see details.")
            else androidx.compose.runtime.key(person.uid) { UserDetail(person, now, blocked[person.uid], person.uid == me) }
        }
    }
    }
    if (!wide && person != null) {
        @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
        androidx.compose.material3.ModalBottomSheet(onDismissRequest = { selected = null }, containerColor = Color(0xFF141519)) {
            UserDetail(person, now, blocked[person.uid], person.uid == me)
        }
    }
    }
}

/** Everything already known about one person, with the same actions as the menu. No email, IP or id is shown. */
@Composable
private fun UserDetail(r: OnlineRow, now: Long, blocked: String?, isMe: Boolean) {
    var remove by remember { mutableStateOf(false) }
    var ask by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DecoratedAvatar(r.avatar, r.name, 56.dp, r.decoration)
            Spacer(Modifier.width(16.dp))
            Text(r.name, color = Color.White, fontSize = 18.sp, fontFamily = CrBrand, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(16.dp))
        AdmKeyValue("Status", if (r.online) "Online" else "Last seen ${agoShort(r.seenMs, now)}")
        if (r.title.isNotEmpty()) {
            AdmKeyValue("Watching", r.title)
            if (r.episode > 0) AdmKeyValue("Episode", "${r.episode}")
        } else if (r.hidden) AdmKeyValue("Watching", "Hidden by user")
        AdmKeyValue("Version", if (r.version.isEmpty()) "unknown" else "v${r.version}${if (r.outdated) " (outdated)" else ""}", alert = r.outdated)
        if (blocked == "blocked") AdmKeyValue("Account", "Blocked", alert = true)
        if (!isMe) {
            Spacer(Modifier.height(8.dp))
            AdmTextAction(if (blocked == "blocked") "Unblock" else "Block", KiroBlue) { if (blocked == "blocked") setBlocked(r.uid, false) else ask = 2 }
            AdmTextAction("Remove from list", KiroBlue) { ask = 1 }
            AdmTextAction("Remove account", UsrRed) { remove = true }
        }
    }
    if (remove) RemoveAccountDialog(r.uid, r.name) { remove = false }
    ListOrBlockDialog(r.uid, r.name, ask) { ask = 0 }
}

@Composable
private fun UserLine(r: OnlineRow, now: Long, blocked: String?, isMe: Boolean, picked: Boolean, onOpen: () -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().background(if (picked) Color(0xFF141519) else Color.Transparent).clickable(onClick = onOpen).heightIn(min = 64.dp).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            DecoratedAvatar(r.avatar, r.name, 40.dp, r.decoration)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(r.name, color = Color.White, fontSize = 16.sp, fontFamily = CrBrand, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (blocked == "blocked") { Spacer(Modifier.width(6.dp)); AdmTag("Blocked") }
                    if (blocked == "removed") { Spacer(Modifier.width(6.dp)); AdmTag("Removing") }
                }
                when {
                    r.title.isNotEmpty() -> Text(
                        "Watching · ${r.title}${if (r.episode > 0) " · Ep ${r.episode}" else ""}",
                        color = UsrGreen, fontSize = 13.sp, fontFamily = CrBody, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    r.hidden -> Text("Watching · hidden by user", color = ListMuted, fontSize = 13.sp, fontFamily = CrBody)
                    r.online -> Text("Browsing", color = ListMuted, fontSize = 13.sp, fontFamily = CrBody)
                    else -> Text("Last seen ${agoShort(r.seenMs, now)}", color = ListMuted, fontSize = 13.sp, fontFamily = CrBody)
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                if (r.version.isNotEmpty()) {
                    Text(
                        if (r.outdated) "Outdated · v${r.version}" else "v${r.version}",
                        color = if (r.outdated) UsrRed else ListMuted, fontSize = 11.sp, fontFamily = CrBody, fontWeight = FontWeight.Medium,
                    )
                }
                if (r.online) Text(if (r.since > 0L) spanText(now - r.since) else agoShort(r.seenMs, now), color = ListMuted, fontSize = 11.sp, fontFamily = CrBody)
            }
            if (isMe || blocked == "removed") Spacer(Modifier.width(12.dp)) else UserMenu(r.uid, r.name, blocked)
        }
        Box(Modifier.fillMaxWidth().padding(start = 68.dp).height(1.dp).background(ListDivider))
    }
}

private fun spanText(ms: Long): String {
    val m = (ms / 60_000L).coerceAtLeast(0)
    return when {
        m < 1 -> "just now"
        m < 60 -> "${m}m"
        else -> "${m / 60}h ${m % 60}m"
    }
}

// ---------------------------------------------------------------------------------------------------
// Versions tab
// ---------------------------------------------------------------------------------------------------

@Composable
internal fun VersionsTab() {
    val docs by rememberPresenceDocs()
    val (liveCode, liveName) = rememberLiveBuild().value
    val release by produceState<UpdateChecker.Release?>(null) { value = UpdateChecker.all().firstOrNull() }
    var minimum by remember { mutableStateOf<Rollout.Minimum?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(tick) { minimum = Rollout.minimum(force = true) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(15_000L); now = System.currentTimeMillis() } }
    var ask by remember { mutableStateOf(false) }

    val list = docs
    if (list == null) { AdmLoading(); return }
    val groups = list.groupBy { it.version.ifBlank { "unknown" } }.entries
        .sortedWith(compareByDescending<Map.Entry<String, List<PresenceDoc>>> { e -> e.value.maxOf { it.code } }.thenByDescending { it.key })
    val biggest = groups.maxOfOrNull { it.value.size } ?: 1
    val week = list.filter { now - it.seenMs < 7 * 86_400_000L }
    val onLatest = week.count { !isOutdated(it, liveCode, liveName) }
    val cannot = list.count { cannotForce(it) }
    val outdatedWeek = week.count { isOutdated(it, liveCode, liveName) }

    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 32.dp)) {
        item {
            Column(Modifier.padding(16.dp)) {
                Text(
                    if (week.isEmpty()) "No one seen this week" else "${onLatest * 100 / week.size}% on the latest build",
                    color = Color.White, fontSize = 22.sp, fontFamily = CrBrand, fontWeight = FontWeight.Bold,
                )
                Text(
                    "${week.size} seen in the last 7 days · $outdatedWeek on an older build" +
                        if (liveName.isNotEmpty()) " · live build v$liveName" else "",
                    color = ListMuted, fontSize = 13.sp, fontFamily = CrBody, modifier = Modifier.padding(top = 2.dp),
                )
                if (minimum != null) {
                    Text("Required minimum: build ${minimum!!.code}${if (minimum!!.version.isNotBlank()) " (v${minimum!!.version})" else ""}", color = UsrAmber, fontSize = 13.sp, fontFamily = CrBody, modifier = Modifier.padding(top = 6.dp))
                }
                Spacer(Modifier.height(10.dp))
                Column {
                    AdmTextAction("Require latest", KiroBlue) { ask = true }
                    AdmTextAction("Notify outdated users", KiroBlue) {
                        val r = release
                        if (r == null) KiroToast.show("No release found yet.", KiroToast.Kind.Error)
                        else notifyOutdated(r)
                    }
                    if (minimum != null) AdmTextAction("Remove requirement", UsrRed) {
                        Rollout.setMinimum(null) { err -> KiroToast.show(err ?: "Requirement removed.", if (err == null) KiroToast.Kind.Success else KiroToast.Kind.Error); tick++ }
                    }
                }
            }
        }
        if (cannot > 0) item {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                Text("$cannot ${if (cannot == 1) "user is" else "users are"} on builds that cannot be forced", color = UsrAmber, fontSize = 14.sp, fontFamily = CrBrand, fontWeight = FontWeight.Bold)
                Text(
                    "Builds older than v$GATE_SINCE_NAME have no \"Please update\" page. They only get the system update notification if that build had one; otherwise they have to update by hand.",
                    color = ListMuted, fontSize = 13.sp, lineHeight = 18.sp, fontFamily = CrBody, modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        item { Text("By version", color = Color.White, fontSize = 16.sp, fontFamily = CrBrand, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 6.dp)) }
        items(groups.toList(), key = { it.key }) { (version, users) ->
            val onlineNow = users.count { it.fresh(now) }
            val thisWeek = users.count { now - it.seenMs < 7 * 86_400_000L }
            val old = users.any { isOutdated(it, liveCode, liveName) }
            Column {
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("v$version", color = Color.White, fontSize = 15.sp, fontFamily = CrBrand, fontWeight = FontWeight.Bold)
                        Text("$onlineNow online · $thisWeek this week · ${users.size} total", color = ListMuted, fontSize = 13.sp, fontFamily = CrBody)
                    }
                    if (old) AdmTag("Older") else AdmTag("Latest", strong = true)
                }
                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF1C1D22))) {
                    Box(Modifier.fillMaxWidth(users.size.toFloat() / biggest).fillMaxHeight().background(if (old) ListMuted else KiroBlue))
                }
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(ListDivider))
            }
        }
    }

    if (ask) {
        val r = release
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { ask = false },
            containerColor = Color(0xFF141519),
            title = { Text("Require ${r?.version ?: "the latest build"}?", color = KiroText, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
            text = { Text("Everyone on an older build will be blocked until they update.", color = Color(0xFFD0D0D4), fontSize = 14.sp) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    ask = false
                    if (r != null) requireRelease(r, liveCode) { tick++ } else KiroToast.show("No release found yet.", KiroToast.Kind.Error)
                }) { Text("Require it", color = KiroBlue) }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { ask = false }) { Text("Cancel", color = ListMuted) } },
        )
    }
}

/** Makes [r] live for everyone and sets it as the oldest build allowed to run. */
internal fun requireRelease(r: UpdateChecker.Release, liveCode: Int, done: () -> Unit) {
    if (r.apkUrl.isBlank() || r.code <= 0) {
        KiroToast.show("That release has no download link.", KiroToast.Kind.Error)
        return
    }
    val bullets = r.notes.lines().map { it.trim() }.filter { it.startsWith("- ") || it.startsWith("* ") }
        .take(6).joinToString("\n") { "- " + it.drop(2).replace("**", "").replace("`", "") }
    val finish = {
        Rollout.setMinimum(Rollout.Minimum(r.code, r.version, r.apkUrl, bullets)) { err ->
            KiroToast.show(err ?: "Required: everyone must update to ${r.version}.", if (err == null) KiroToast.Kind.Success else KiroToast.Kind.Error)
            done()
        }
    }
    if (r.code > liveCode) Rollout.set(r.code) { err -> if (err == null) finish() else KiroToast.show(err, KiroToast.Kind.Error) } else finish()
}

/** An announcement only phones on older builds receive. */
private fun notifyOutdated(r: UpdateChecker.Release) {
    FirebaseFirestore.getInstance().collection("announcements").add(
        hashMapOf(
            "title" to "Please update Kiro",
            "body" to "Kiro ${r.version} is available with improvements and fixes. Update to keep using Kiro.",
            "createdAt" to System.currentTimeMillis(),
            "maxBuild" to maxOf(r.code, BuildConfig.VERSION_CODE),
        ),
    ).addOnSuccessListener { KiroToast.show("Sent to people on older builds.", KiroToast.Kind.Success) }
        .addOnFailureListener { KiroToast.show("Couldn't send: ${it.message}", KiroToast.Kind.Error) }
}
