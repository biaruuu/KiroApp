package com.biaruuu.kiro.data

import android.content.Context
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The Top Watchers board on Home. Each signed-in user keeps one small public card in
 * `leaderboard/{uid}` (name, picture, look, level and trophies); Home reads the ten with the most XP, live.
 */
object Leaderboard {
    class Entry(
        val uid: String,
        val name: String,
        val avatar: String,
        val decoration: String,
        val nameFont: String,
        val level: Int,
        val xp: Long,
        val trophies: Int,
    )

    private val _top = MutableStateFlow<List<Entry>>(emptyList())
    val top: StateFlow<List<Entry>> = _top.asStateFlow()

    private var reg: ListenerRegistration? = null
    private var lastKey = ""
    private var lastAt = 0L

    /** Starts the live list; safe to call again. */
    fun listen() {
        if (reg != null) return
        reg = FirebaseFirestore.getInstance().collection("leaderboard")
            .orderBy("xp", Query.Direction.DESCENDING).limit(10)
            .addSnapshotListener { snap, err ->
                if (err != null || snap == null) return@addSnapshotListener
                _top.value = snap.documents.mapNotNull { d ->
                    val xp = d.getLong("xp") ?: return@mapNotNull null
                    if (xp <= 0L) return@mapNotNull null
                    Entry(
                        uid = d.id,
                        name = d.getString("username").orEmpty().ifBlank { "Kiro user" },
                        avatar = d.getString("avatar").orEmpty(),
                        decoration = d.getString("decoration").orEmpty(),
                        nameFont = d.getString("nameFont").orEmpty(),
                        level = (d.getLong("level") ?: 1L).toInt(),
                        xp = xp,
                        trophies = (d.getLong("trophies") ?: 0L).toInt(),
                    )
                }
            }
    }

    fun stop() {
        reg?.remove()
        reg = null
    }

    /** Badges reached right now, worked out from what is on the phone. */
    fun trophyCount(c: Context): Int {
        val counts = HashMap<Achievements.Metric, Int>()
        return Achievements.ALL.count { a ->
            counts.getOrPut(a.metric) { Achievements.count(c, a.metric) } >= a.target
        }
    }

    /** Updates the signed-in user's own card. Skips the write when nothing changed (or it was done a moment ago). Call off the main thread. */
    fun publish(c: Context, uid: String, profile: Profile) {
        if (uid.isBlank() || profile.username.isBlank()) return
        val level = WatchStats.level(c)
        val trophies = trophyCount(c)
        val key = "$uid|${profile.username}|${profile.avatar.hashCode()}|${profile.decoration}|${profile.nameFont}|${level.totalXp}|$trophies"
        val now = System.currentTimeMillis()
        if (key == lastKey && now - lastAt < 30 * 60_000L) return
        if (key != lastKey && now - lastAt < 15_000L) return
        lastKey = key
        lastAt = now
        FirebaseFirestore.getInstance().collection("leaderboard").document(uid).set(
            hashMapOf(
                "username" to profile.username,
                "avatar" to profile.avatar,
                "decoration" to profile.decoration,
                "nameFont" to profile.nameFont,
                "level" to level.level,
                "xp" to level.totalXp,
                "trophies" to trophies,
                "updatedAt" to now,
            ),
        )
    }
}
