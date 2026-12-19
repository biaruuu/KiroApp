package com.biaruuu.kiro.data

import com.biaruuu.kiro.BuildConfig
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.MutableStateFlow

/** Tells the developer (and only the developer) that a signed-in user is online and what they are watching. */
object Presence {
    data class Watching(val animeId: Int, val title: String, val episode: Int)

    val watching = MutableStateFlow<Watching?>(null)

    fun write(uid: String, online: Boolean) {
        val playing = watching.value
        val share = Household.active.value.share
        val w = playing.takeIf { share }
        val data = hashMapOf<String, Any?>(
            "username" to ProfileRepository.profile.value.username.ifBlank { "User" }.take(60),
            "online" to online,
            // The phone's clock can be wrong, so the admin panel trusts seenAt (the server's time).
            "lastSeen" to System.currentTimeMillis(),
            "seenAt" to com.google.firebase.firestore.FieldValue.serverTimestamp(),
            "version" to BuildConfig.VERSION_NAME.take(20),
            "versionCode" to BuildConfig.VERSION_CODE,
            "watching" to if (online && w != null) {
                mapOf("animeId" to w.animeId, "title" to w.title.take(200), "episode" to w.episode)
            } else null,
            // Watching, but the person keeps it private: the title is never sent, only that it is hidden.
            "hidden" to (online && playing != null && !share),
        )
        FirebaseFirestore.getInstance().collection("presence").document(uid).set(data)
            .addOnFailureListener { /* best effort: the live socket still tells the developer */ }
        // The same news goes over the live socket, so the developer sees it the moment it happens.
        val p = ProfileRepository.profile.value
        GlobalSocket.sendPresence(
            if (!online || p.username.isBlank()) null else org.json.JSONObject()
                .put("type", "presence_set").put("uid", uid).put("name", p.username).put("avatar", p.avatar)
                .put("decoration", p.decoration).put("version", BuildConfig.VERSION_NAME)
                .put("watching", if (w != null) org.json.JSONObject().put("title", w.title).put("episode", w.episode) else null),
        )
    }
}
