package com.biaruuu.kiro.data

import com.biaruuu.kiro.BuildConfig
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.MutableStateFlow

/** Tells the developer (and only the developer) that a signed-in user is online and what they are watching. */
object Presence {
    data class Watching(val animeId: Int, val title: String, val episode: Int)

    val watching = MutableStateFlow<Watching?>(null)

    fun write(uid: String, online: Boolean) {
        val w = watching.value.takeIf { Household.active.value.share }
        val data = hashMapOf<String, Any?>(
            "username" to ProfileRepository.profile.value.username.ifBlank { "User" },
            "online" to online,
            "lastSeen" to System.currentTimeMillis(),
            "version" to BuildConfig.VERSION_NAME,
            "watching" to if (online && w != null) {
                mapOf("animeId" to w.animeId, "title" to w.title, "episode" to w.episode)
            } else null,
        )
        FirebaseFirestore.getInstance().collection("presence").document(uid).set(data)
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
