package com.biaruuu.kiro.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.biaruuu.kiro.MainActivity
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.auth.AuthRepository
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * [maxBuild] > 0 means "only phones running a build older than this"; [liveOnly] means "only people who have
 * Kiro open when it is sent" (others see it only within 10 minutes of sending).
 */
data class Announcement(
    val id: String, val title: String, val body: String, val createdAt: Long,
    val maxBuild: Int = 0, val liveOnly: Boolean = false,
)

/** The developer's public card shown on every notification. */
data class AdminCard(
    val username: String, val bio: String, val avatar: String, val email: String,
    val decoration: String = "", val nameFont: String = "",
)

/**
 * Messages from the developer, listened to live: one published in the admin panel reaches every
 * open app within a moment, as a system notification and an entry on the Notifications page.
 */
object Announcements {
    val list = MutableStateFlow<List<Announcement>>(emptyList())
    val admin = MutableStateFlow<AdminCard?>(null)
    val unread = MutableStateFlow(false)

    /** Set when Firestore refuses the read (usually: the security rules have not been published). */
    val error = MutableStateFlow<String?>(null)

    private const val PREFS = "kiro_update"
    private const val CHANNEL = "announcements"
    private const val GROUP = "kiro_announcements"
    private var started = false
    private var firstSnapshot = true
    private val receivedLive = HashSet<String>()

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun start(context: Context) {
        if (started || !AuthRepository.isConfigured(context)) return
        started = true
        val ctx = context.applicationContext
        val p = prefs(ctx)
        // A fresh install starts "caught up", so old announcements never arrive as new ones.
        if (!p.contains("ann_seen")) p.edit().putLong("ann_seen", System.currentTimeMillis()).putLong("ann_notified", System.currentTimeMillis()).apply()

        val db = FirebaseFirestore.getInstance()
        db.collection("announcements").orderBy("createdAt", Query.Direction.DESCENDING).limit(30)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    error.value = err.message
                    return@addSnapshotListener
                }
                if (snap == null) return@addSnapshotListener
                error.value = null
                val now = System.currentTimeMillis()
                // Ones added while this app is open count as "received live".
                for (change in snap.documentChanges) if (change.type == DocumentChange.Type.ADDED && !firstSnapshot) receivedLive.add(change.document.id)
                firstSnapshot = false
                val items = snap.documents.map {
                    Announcement(
                        it.id, it.getString("title").orEmpty(), it.getString("body").orEmpty(), it.getLong("createdAt") ?: 0L,
                        (it.getLong("maxBuild") ?: 0L).toInt(), it.getBoolean("liveOnly") == true,
                    )
                }.filter { a ->
                    Rollout.isAdminNow() ||
                        ((a.maxBuild <= 0 || com.biaruuu.kiro.BuildConfig.VERSION_CODE < a.maxBuild) &&
                            (!a.liveOnly || a.id in receivedLive || now - a.createdAt < 10 * 60_000L))
                }
                list.value = items
                unread.value = (items.maxOfOrNull { it.createdAt } ?: 0L) > p.getLong("ann_seen", 0L)
                val notified = p.getLong("ann_notified", 0L)
                for (change in snap.documentChanges) {
                    if (change.type != DocumentChange.Type.ADDED) continue
                    val a = items.firstOrNull { it.id == change.document.id } ?: continue // hidden ones never notify
                    if (a.createdAt > notified) {
                        p.edit().putLong("ann_notified", maxOf(a.createdAt, p.getLong("ann_notified", 0L))).apply()
                        post(ctx, a)
                    }
                }
            }
        db.collection("meta").document("admin").addSnapshotListener { snap, _ ->
            if (snap == null || !snap.exists()) return@addSnapshotListener
            admin.value = AdminCard(
                snap.getString("username").orEmpty(),
                snap.getString("bio").orEmpty(),
                snap.getString("avatar").orEmpty(),
                snap.getString("email").orEmpty(),
                snap.getString("decoration").orEmpty(),
                snap.getString("nameFont").orEmpty(),
            )
        }
    }

    fun markSeen(context: Context) {
        val newest = list.value.maxOfOrNull { it.createdAt } ?: System.currentTimeMillis()
        prefs(context).edit().putLong("ann_seen", maxOf(newest, prefs(context).getLong("ann_seen", 0L))).apply()
        unread.value = false
    }

    private fun post(ctx: Context, a: Announcement) {
        if (!NotificationManagerCompat.from(ctx).areNotificationsEnabled()) return
        val manager = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "Developer messages", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "News and messages from the Kiro developer"
                },
            )
        }
        val open = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(UpdateWorker.EXTRA_OPEN, "notifications")
        }
        val pending = PendingIntent.getActivity(ctx, 2, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_kiro_mark)
            .setColor(0xFF3D8BFF.toInt())
            .setGroup(GROUP)
            .setContentTitle(a.title.ifBlank { com.biaruuu.kiro.ui.i18n.I18n.tr("Message from the Kiro developer") })
            .setContentText(a.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(a.body))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        try {
            manager.notify(5000 + (a.id.hashCode() and 0xFFFF), n)
            // A summary lets Android fold several developer messages into one stack.
            val summary = NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_kiro_mark).setColor(0xFF3D8BFF.toInt())
                .setContentTitle("Kiro").setGroup(GROUP).setGroupSummary(true).setAutoCancel(true)
                .setContentIntent(pending).build()
            manager.notify(4999, summary)
        } catch (_: SecurityException) {
        }
    }
}
