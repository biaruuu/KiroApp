package com.biaruuu.kiro.data

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Staged releases. A new build is visible only to the developer until they make it live; the number in
 * Firestore `config/rollout` is the newest build everyone may be offered. Everyone can read it, only the developer writes it.
 */
object Rollout {
    private var value = 0
    private var at = 0L

    private var prefs: android.content.SharedPreferences? = null

    /** Lets the background check know the developer is signed in even before Firebase has restored the session. */
    fun attach(context: android.content.Context) {
        if (prefs == null) prefs = context.applicationContext.getSharedPreferences("kiro_update", android.content.Context.MODE_PRIVATE)
    }

    /** Called while the app is open with the signed-in account's state. */
    fun remember(context: android.content.Context, admin: Boolean, signedOut: Boolean) {
        attach(context)
        if (admin) prefs?.edit()?.putBoolean("admin", true)?.apply()
        else if (signedOut) prefs?.edit()?.putBoolean("admin", false)?.apply()
    }

    fun isAdminNow(): Boolean =
        FirebaseAuth.getInstance().currentUser?.email.equals(Admin.EMAIL, ignoreCase = true) || prefs?.getBoolean("admin", false) == true

    /** The newest build number that is live for everyone. */
    suspend fun allowed(force: Boolean = false): Int {
        val now = System.currentTimeMillis()
        if (!force && now - at < 45_000L) return value
        val v = withTimeoutOrNull(6_000L) {
            suspendCancellableCoroutine<Int?> { c ->
                FirebaseFirestore.getInstance().document("config/rollout").get()
                    .addOnSuccessListener { if (c.isActive) c.resume((it.getLong("code") ?: 0L).toInt()) }
                    .addOnFailureListener { if (c.isActive) c.resume(null) }
            }
        }
        if (v != null) { value = v; at = now } else at = now - 30_000L // couldn't ask: keep the last answer, try again soon
        return value
    }

    /** Developer only (the rules check it too). [done] gets null on success or the reason. */
    fun set(code: Int, done: (String?) -> Unit) {
        FirebaseFirestore.getInstance().document("config/rollout")
            .set(hashMapOf<String, Any>("code" to code, "at" to System.currentTimeMillis()))
            .addOnSuccessListener { value = code; at = System.currentTimeMillis(); done(null) }
            .addOnFailureListener { done(it.message ?: "Couldn't save") }
    }
}
