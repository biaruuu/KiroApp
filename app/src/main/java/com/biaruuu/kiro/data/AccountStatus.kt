package com.biaruuu.kiro.data

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Whether the developer removed or blocked this account ("removed" / "blocked"), listened to live so the
 * person sees a clear message at once instead of failing saves. Rules let each person read only their own entry.
 */
object AccountStatus {
    val kind = MutableStateFlow<String?>(null)
    private var reg: ListenerRegistration? = null
    private var watched: String? = null

    @Synchronized
    fun watch(uid: String?) {
        if (uid == watched) return
        reg?.remove()
        reg = null
        watched = uid
        kind.value = null
        if (uid.isNullOrEmpty()) return
        reg = FirebaseFirestore.getInstance().document("blocked/$uid").addSnapshotListener { snap, _ ->
            if (snap == null) return@addSnapshotListener
            kind.value = if (snap.exists()) (snap.getString("kind") ?: "blocked") else null
        }
    }
}
