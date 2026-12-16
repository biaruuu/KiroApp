package com.biaruuu.kiro.data

import android.content.Context
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.flow.MutableStateFlow

data class Viewer(
    val id: String = "main", val name: String = "", val avatar: String = "", val banner: String = "",
    val ad: Boolean = false, val cc: Boolean = false, val cellular: Boolean = true, val share: Boolean = false,
    val rating: Int = 18, val locked: Boolean = false, val revision: String = "",
)

object Household {
    val active = MutableStateFlow(Viewer())
    val viewers = MutableStateFlow(listOf(Viewer()))
    val locked = MutableStateFlow(false)
    val ready = MutableStateFlow(true)
    val backend = MutableStateFlow(false)
    val scope = MutableStateFlow("")
    private var owner = ""
    private var selected = "main"
    private val listeners = mutableListOf<ListenerRegistration>()
    private var profiles = emptyList<Viewer>()
    private var guards = emptyMap<String,Viewer>()
    private var unlocked = ""
    private var app: Context? = null
    private val root get() = FirebaseFirestore.getInstance().collection("users").document(owner)
    private fun settings() = app!!.getSharedPreferences("kiro_viewers",0)

    // Leave the original library in place. Isolate every additional library on disk and in Firestore.
    @JvmStatic fun library(c: Context) = c.applicationContext.getSharedPreferences(
        if (selected == "main") "kiro_user_data" else "kiro_library_${owner}_$selected",0)

    fun start(context: Context, uid: String) {
        if (owner == uid) return
        if(owner.isNotEmpty()) stop()
        app = context.applicationContext
        owner = uid
        selected = settings().getString(uid,"main") ?: "main"
        scope.value = "$owner/$selected"
        ready.value = false
        CloudSync.start(context,uid,selected)
        val db = FirebaseFirestore.getInstance()
        listeners += db.document("kiroBackend/status").addSnapshotListener { snap,_ ->
            if (owner == uid) backend.value = snap?.getBoolean("account") == true
        }
        listeners += root.collection("viewers").addSnapshotListener { snap,_ ->
            if (owner != uid || snap == null) return@addSnapshotListener
            profiles = snap.documents.map { d ->
                Viewer(d.id,d.getString("name").orEmpty(),d.getString("avatar").orEmpty(),
                    d.getString("banner").orEmpty(),d.getBoolean("ad")==true,d.getBoolean("cc")==true,
                    d.getBoolean("cellular")!=false,d.getBoolean("share")==true)
            }
            publish()
        }
        listeners += root.collection("guards").addSnapshotListener(com.google.firebase.firestore.MetadataChanges.INCLUDE) { snap,_ ->
            if (owner != uid || snap == null) return@addSnapshotListener
            if (snap.metadata.isFromCache && snap.isEmpty && !settings().getBoolean("seen_$uid",false)) return@addSnapshotListener
            if (!snap.metadata.isFromCache) settings().edit().putBoolean("seen_$uid",true).apply()
            guards = snap.documents.associate { d -> d.id to Viewer(id=d.id,
                rating=d.getLong("rating")?.toInt() ?: 18, locked=d.getBoolean("locked")==true,
                revision=d.getString("revision").orEmpty()) }
            publish()
            ready.value = true
        }
    }

    fun retryAccess() {
        val uid = owner
        val context = app ?: return
        if(uid.isBlank() || ready.value) return
        CloudSync.stop()
        listeners.forEach { it.remove() }
        listeners.clear()
        owner = ""
        start(context,uid)
    }

    private fun publish() {
        val list = (listOf(Viewer()) + profiles.filter { it.id != "main" }).map { base ->
            val v = profiles.firstOrNull { it.id == base.id } ?: base
            val g = guards[v.id] ?: return@map v
            v.copy(locked=g.locked, rating=g.rating, revision=g.revision)
        }
        viewers.value = list
        val v = list.firstOrNull { it.id == selected } ?: guards[selected] ?: Viewer(id=selected)
        locked.value = v.locked && unlocked != v.id + "/" + v.revision
        active.value = v
    }

    fun stop() {
        listeners.forEach { it.remove() }
        listeners.clear()
        owner = ""
        selected = "main"
        unlocked = ""
        scope.value = ""
        profiles = emptyList()
        guards = emptyMap()
        backend.value = false
        ready.value = true
        publish()
    }

    fun switchTo(viewer: Viewer) {
        val target = viewers.value.firstOrNull { it.id == viewer.id } ?: return
        if (target.id == selected || owner.isEmpty()) return
        val c = app ?: return
        CloudSync.stop()
        selected = target.id
        unlocked = ""
        settings().edit().putString(owner,selected).apply()
        CloudSync.start(c,owner,selected)
        publish()
        scope.value = "$owner/$selected"
        WatchedStore.notifyChanged()
        WatchStats.notifyChanged()
    }

    fun save(id: String, values: Map<String,Any>, done: (String?) -> Unit) {
        if (owner.isEmpty()) return done("Sign in to edit profiles.")
        root.collection("viewers").document(id).set(values,SetOptions.merge())
            .addOnCompleteListener { done(if (it.isSuccessful) null else "Couldn’t save the profile. Try again.") }
    }

    fun secure(v: Viewer, action: String, pin: String = "", replacement: String = "", rating: Int = 18,
               done: (String?) -> Unit) {
        val uid = owner
        FirebaseFunctions.getInstance().getHttpsCallable("kiroProfile")
            .call(mapOf("id" to v.id, "action" to action, "pin" to pin, "replacement" to replacement, "rating" to rating))
            .addOnCompleteListener { t ->
                if (uid != owner) return@addOnCompleteListener
                if (!t.isSuccessful) done("Couldn’t verify. Check your PIN and connection, wait a moment and try again.")
                else {
                    if (action == "verify" && selected == v.id) {
                        unlocked = v.id + "/" + v.revision
                        publish()
                    }
                    done(null)
                }
            }
    }

    fun cleanup(context: Context, uid: String) {
        val prefs = settings()
        prefs.edit().remove(uid).remove("seen_$uid").apply()
        context.getSharedPreferences("kiro_lists",0).edit().clear().apply()
        context.getSharedPreferences("kiro_user_data",0).edit().remove("profile_done_$uid").apply()
        java.io.File(context.applicationInfo.dataDir,"shared_prefs").listFiles()?.filter {
            (it.name.startsWith("kiro_library_${uid}_") || it.name.startsWith("kiro_lists_${uid}_")) && it.extension == "xml"
        }?.forEach { context.getSharedPreferences(it.nameWithoutExtension,0).edit().clear().apply() }
    }
}
