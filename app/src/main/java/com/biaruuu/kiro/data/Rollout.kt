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
        runCatching { FirebaseAuth.getInstance().currentUser?.email }.getOrNull()
            .equals(Admin.EMAIL, ignoreCase = true) || prefs?.getBoolean("admin", false) == true

    /** Null in a build made without the Firebase config, where there is nothing to ask. */
    private fun store(): FirebaseFirestore? = runCatching { FirebaseFirestore.getInstance() }.getOrNull()

    /** The newest build number that is live for everyone. */
    suspend fun allowed(force: Boolean = false): Int {
        val now = System.currentTimeMillis()
        if (!force && now - at < 45_000L) return value
        val db = store() ?: return value
        val v = withTimeoutOrNull(6_000L) {
            suspendCancellableCoroutine<Int?> { c ->
                db.document("config/rollout").get()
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

    /**
     * The oldest build allowed to run (Firestore `config/minimum`). It carries its own download link and notes,
     * so the "Please update" page still works when GitHub cannot be asked.
     */
    class Minimum(val code: Int, val version: String, val apkUrl: String, val notes: String)

    private var minimumValue: Minimum? = null
    private var minimumAt = 0L

    suspend fun minimum(force: Boolean = false): Minimum? {
        val now = System.currentTimeMillis()
        if (!force && now - minimumAt < 45_000L) return minimumValue
        val db = store() ?: return minimumValue
        val r = withTimeoutOrNull(6_000L) {
            suspendCancellableCoroutine<Result<Minimum?>> { c ->
                db.document("config/minimum").get()
                    .addOnSuccessListener {
                        val code = (it.getLong("code") ?: 0L).toInt()
                        val m = if (!it.exists() || code <= 0) null
                        else Minimum(code, it.getString("version").orEmpty(), it.getString("apkUrl").orEmpty(), it.getString("notes").orEmpty())
                        if (c.isActive) c.resume(Result.success(m))
                    }
                    .addOnFailureListener { if (c.isActive) c.resume(Result.failure(it)) }
            }
        }
        val got = r?.getOrNull()
        if (r != null && r.isSuccess) { minimumValue = got; minimumAt = now } else minimumAt = now - 30_000L // keep the last answer, retry soon
        return minimumValue
    }

    /** Developer only (the rules check it too). */
    fun setMinimum(m: Minimum?, done: (String?) -> Unit) {
        val ref = FirebaseFirestore.getInstance().document("config/minimum")
        val task = if (m == null) ref.delete() else ref.set(
            hashMapOf<String, Any>("code" to m.code, "version" to m.version, "apkUrl" to m.apkUrl, "notes" to m.notes.take(3000), "at" to System.currentTimeMillis()),
        )
        task.addOnSuccessListener { minimumValue = m; minimumAt = System.currentTimeMillis(); done(null) }
            .addOnFailureListener { done(it.message ?: "Couldn't save") }
    }
}
