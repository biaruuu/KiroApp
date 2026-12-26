package com.biaruuu.kiro.ui.me

import com.biaruuu.kiro.ui.theme.KiroText
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import com.biaruuu.kiro.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.Admin
import com.biaruuu.kiro.data.Announcements
import com.biaruuu.kiro.data.UpdateChecker
import com.biaruuu.kiro.ui.auth.Avatar
import com.biaruuu.kiro.ui.theme.KiroAccent
import com.biaruuu.kiro.ui.theme.KiroBlue
import com.biaruuu.kiro.ui.theme.CrBody
import com.biaruuu.kiro.ui.theme.CrBrand
import com.biaruuu.kiro.ui.library.ListDivider
import com.biaruuu.kiro.ui.library.ListMuted

private val Muted = com.biaruuu.kiro.ui.theme.KiroOnSurfaceMuted
private val Card = com.biaruuu.kiro.ui.theme.KiroSurface
private val VerifiedBlue = Color(0xFF1D9BF0)

/** One row of the list: a message from the developer, or a published version. */
private class Entry(val key: String, val time: Long, val announcement: Announcement?, val release: UpdateChecker.Release?)
private typealias Announcement = com.biaruuu.kiro.data.Announcement

/** Set when an update notification is tapped, so the page opens on the news. */
internal var openNewsNext = false

/** New episodes (sub and dub) on one tab, the developer's news and new versions on the other. */
@Composable
fun NotificationsPage(onOpen: (String) -> Unit, onRoute: (String) -> Unit) {
    var tab by rememberSaveable { mutableStateOf(if (openNewsNext) 1 else 0) }
    LaunchedEffect(Unit) { openNewsNext = false }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            listOf("Episodes", "News").forEachIndexed { i, label ->
                Column(
                    Modifier.weight(1f).clickable { tab = i }.padding(top = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(label, color = if (tab == i) Color.White else ListMuted, fontSize = 14.sp, fontFamily = CrBrand, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.fillMaxWidth().height(2.dp).background(if (tab == i) KiroBlue else ListDivider))
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (tab == 0) EpisodeNotices(onRoute) else NewsList(onOpen)
        }
    }
}

/** Messages and new versions, newest first, each shown as coming from the verified developer. */
@Composable
private fun NewsList(onOpen: (String) -> Unit) {
    val context = LocalContext.current
    var releases by remember { mutableStateOf<List<UpdateChecker.Release>?>(null) }
    val announcements by Announcements.list.collectAsState()
    val publicCard by Announcements.admin.collectAsState()
    val authState by com.biaruuu.kiro.data.auth.AuthRepository.state.collectAsState()
    val myProfile by com.biaruuu.kiro.data.ProfileRepository.profile.collectAsState()
    // When the developer looks, their own live profile is used; everyone else reads the public card.
    val admin = if (Admin.isAdmin(authState) && myProfile.username.isNotBlank()) {
        com.biaruuu.kiro.data.AdminCard(myProfile.username, myProfile.bio, myProfile.avatar, Admin.EMAIL, myProfile.decoration, myProfile.nameFont)
    } else publicCard
    // What counts as new is decided before this visit clears it.
    val seenVersion = remember { UpdateChecker.seenVersion(context) }
    val seenAnnouncement = remember { context.getSharedPreferences("kiro_update", android.content.Context.MODE_PRIVATE).getLong("ann_seen", Long.MAX_VALUE) }
    val expanded = remember { mutableStateListOf<String>() }

    LaunchedEffect(Unit) {
        val list = UpdateChecker.recent().take(2)
        releases = list
        list.firstOrNull()?.let { UpdateChecker.onLatest(context, it) }
        UpdateChecker.markSeen(context)
        Announcements.markSeen(context)
    }

    val rel = releases
    if (rel == null && announcements.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = KiroAccent, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
        }
        return
    }
    val entries = remember(rel, announcements) {
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        (announcements.map { Entry("a:${it.id}", it.createdAt, it, null) } +
            rel.orEmpty().map { r -> Entry("r:${r.version}", runCatching { fmt.parse(r.published)?.time }.getOrNull() ?: 0L, null, r) })
            .sortedByDescending { it.time }
    }
    if (entries.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            EmptyNotificationsArt()
            Spacer(Modifier.height(20.dp))
            Text("No notifications right now", color = Color.White, fontSize = 18.sp, fontFamily = CrBrand, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                "News from the developer and new versions of Kiro show up here. Check your connection and try again.",
                color = ListMuted, fontSize = 14.sp, lineHeight = 20.sp, fontFamily = CrBody, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
        return
    }

    val (fresh, earlier) = entries.partition { e ->
        val a = e.announcement
        val r = e.release
        if (a != null) a.createdAt > seenAnnouncement else r != null && UpdateChecker.isNewer(r) && r.version != seenVersion
    }

    @Composable
    fun NotificationRow(e: Entry, unread: Boolean) {
        val a = e.announcement
        val r = e.release
        val newer = r != null && UpdateChecker.isNewer(r)
        val open = a != null && e.key in expanded
        NoticeRow(
            admin = admin,
            title = a?.title ?: if (newer) "Kiro ${r?.version} is available" else "Kiro ${r?.version}",
            body = a?.body ?: r?.let { preview(it.notes) }.orEmpty(),
            time = ago(e.time),
            unread = unread,
            bodyLines = if (open) Int.MAX_VALUE else 2,
            onClick = {
                if (r != null) onOpen("release-${r.version}")
                else if (e.key in expanded) expanded.remove(e.key) else expanded.add(e.key)
            },
        ) {
            if (r != null && newer) {
                Spacer(Modifier.height(10.dp))
                Text(
                    "Update", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(KiroBlue)
                        .clickable { onOpen("release-${r.version}") }.padding(horizontal = 18.dp, vertical = 8.dp),
                )
            }
        }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(modifier = Modifier.widthIn(max = 720.dp).fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        if (fresh.isNotEmpty()) {
            item(key = "h:new") { SectionHeader("New") }
            items(fresh, key = { it.key }) { e -> NotificationRow(e, true) }
        }
        if (earlier.isNotEmpty()) {
            item(key = "h:earlier") { SectionHeader("Earlier") }
            items(earlier, key = { it.key }) { e -> NotificationRow(e, false) }
        }
    }
    }
}

/** One message row, shared by the user's Notifications page and the admin's Announce screen (preview and sent list). */
@Composable
internal fun NoticeRow(
    admin: com.biaruuu.kiro.data.AdminCard?,
    title: String,
    body: String,
    time: String,
    unread: Boolean,
    bodyLines: Int,
    inset: androidx.compose.ui.unit.Dp = 16.dp,
    onClick: (() -> Unit)? = null,
    extra: @Composable () -> Unit = {},
) {
    Column(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)) {
        androidx.compose.foundation.layout.Row(
            Modifier.fillMaxWidth().padding(horizontal = inset, vertical = 14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            com.biaruuu.kiro.ui.components.DecoratedAvatar(admin?.avatar.orEmpty(), admin?.username?.ifBlank { null } ?: "Developer", 40.dp, admin?.decoration)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        admin?.username?.ifBlank { null } ?: "Developer", color = ListMuted, fontSize = 12.sp, fontFamily = CrBody,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(5.dp))
                    VerifiedBadge(13.dp)
                }
                Spacer(Modifier.height(2.dp))
                if (title.isNotBlank()) Text(title, color = Color.White, fontSize = 16.sp, fontFamily = CrBrand, fontWeight = FontWeight.Bold)
                Text(
                    body, color = ListMuted, fontSize = 13.sp, lineHeight = 19.sp, fontFamily = CrBody,
                    maxLines = bodyLines, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp),
                )
                extra()
            }
            Spacer(Modifier.width(10.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(time, color = ListMuted, fontSize = 12.sp, fontFamily = CrBody)
                if (unread) {
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.size(8.dp).clip(CircleShape).background(KiroBlue))
                }
            }
        }
        Box(Modifier.fillMaxWidth().padding(start = inset + 52.dp).height(1.dp).background(ListDivider))
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(text, color = Color.White, fontSize = 16.sp, fontFamily = CrBrand, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 18.dp, bottom = 2.dp))
}

/** Our own small drawing for "nothing here yet": an envelope with a blue dot. */
@Composable
private fun EmptyNotificationsArt() {
    androidx.compose.foundation.Canvas(Modifier.size(96.dp)) {
        val w = size.width
        val h = size.height
        drawCircle(Color(0xFF141519), radius = w / 2)
        val l = w * 0.22f
        val r = w * 0.78f
        val t = h * 0.32f
        val b = h * 0.68f
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
        drawRoundRect(ListMuted, androidx.compose.ui.geometry.Offset(l, t), androidx.compose.ui.geometry.Size(r - l, b - t), androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()), style = stroke)
        val flap = androidx.compose.ui.graphics.Path().apply {
            moveTo(l + 2.dp.toPx(), t + 3.dp.toPx())
            lineTo(w / 2, h * 0.52f)
            lineTo(r - 2.dp.toPx(), t + 3.dp.toPx())
        }
        drawPath(flap, ListMuted, style = stroke)
        drawCircle(KiroBlue, radius = 7.dp.toPx(), center = androidx.compose.ui.geometry.Offset(r, t))
    }
}

@Composable
internal fun VerifiedBadge(size: androidx.compose.ui.unit.Dp = 16.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(VerifiedBlue), contentAlignment = Alignment.Center) {
        Icon(
            painter = painterResource(R.drawable.fluent_checkmark_regular),
            contentDescription = "Verified",
            tint = Color.White,
            modifier = Modifier.size(size * 0.7f),
        )
    }
}

internal fun ago(time: Long): String {
    if (time <= 0L) return ""
    val s = (System.currentTimeMillis() - time) / 1000
    return when {
        s < 60 -> "just now"
        s < 3600 -> "${s / 60} min ago"
        s < 86400 -> "${s / 3600} h ago"
        s < 86400 * 30 -> "${s / 86400} d ago"
        else -> java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.US).format(java.util.Date(time))
    }
}

/** The first bullet of the release notes, without markdown marks. */
private fun preview(notes: String): String {
    val line = notes.lines().map { it.trim() }.firstOrNull { it.startsWith("- ") } ?: return "See what's new in this version."
    return line.removePrefix("- ").replace("**", "").replace("`", "")
}
