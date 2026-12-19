package com.biaruuu.kiro.data

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

/**
 * Kiro's own shared "EN mic / EN captions" notes, one Firestore document per title (`langFacts/{anilistId}`).
 *
 * What is stored: for each episode, three yes/no marks (English audio, English captions, Japanese audio) and the
 * day it was checked. Never a stream link. The marks come only from what the player's own stream lookup found
 * ([LangFacts.record], complete lookups only), so every phone that opens a title teaches the next one.
 * Reading it first means the details page shows its chips at once instead of waiting for stream lookups.
 *
 * Each episode is one number: (day shl 3) or mask, with mask 1 = English audio, 2 = English captions, 4 = Japanese audio.
 * A mark older than a week is ignored and checked again, because an English dub often arrives after the subs.
 */
object SharedLangs {
    private const val COLLECTION = "langFacts"
    private const val RECHECK_MS = 10 * 60_000L
    private const val WAIT_MS = 1_200L
    private const val FLUSH_MS = 4_000L
    private const val REFRESH_DAYS = 3
    private const val MAX_WRITES = 150
    private const val DAY_MS = 86_400_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val loadedAt = ConcurrentHashMap<Int, Long>()
    private val inFlight = ConcurrentHashMap<Int, Deferred<Unit>>()
    /** Completes as soon as the phone's own copy was read (milliseconds); the server answer follows in the background. */
    private val first = ConcurrentHashMap<Int, CompletableDeferred<Unit>>()

    /** What the shared document already holds (encoded), so unchanged marks are not written again. */
    private val known = ConcurrentHashMap<Int, ConcurrentHashMap<Int, Int>>()
    private val queue = HashMap<Int, HashMap<Int, Int>>()
    private var flushJob: Job? = null
    private var writes = 0

    private fun today(): Int = (System.currentTimeMillis() / DAY_MS).toInt()
    private fun mask(f: EpFact) = (if (f.enAudio) 1 else 0) or (if (f.enSubs) 2 else 0) or (if (f.ja) 4 else 0)

    /** Reads the title's shared marks (once per 10 minutes) and waits at most 1.2 s (usually milliseconds, from the phone's own copy). Never throws. */
    suspend fun ensureLoaded(context: Context, animeId: Int) {
        if (System.currentTimeMillis() - (loadedAt[animeId] ?: 0L) < RECHECK_MS) return
        val app = context.applicationContext
        val gate = first.computeIfAbsent(animeId) { CompletableDeferred() }
        inFlight.computeIfAbsent(animeId) {
            scope.async {
                try { fetch(app, animeId, gate) } catch (_: Exception) { } finally {
                    loadedAt[animeId] = System.currentTimeMillis()
                    gate.complete(Unit)
                    first.remove(animeId)
                    inFlight.remove(animeId)
                }
            }
        }
        withTimeoutOrNull(WAIT_MS) { gate.await() } // later server answers still arrive in the background
    }

    private suspend fun fetch(app: Context, animeId: Int, gate: CompletableDeferred<Unit>) {
        val ref = FirebaseFirestore.getInstance().collection(COLLECTION).document(animeId.toString())
        // Phone's own copy first: it answers in milliseconds, so the chips never wait on the network.
        val cached = suspendCancellableCoroutine<DocumentSnapshot?> { c ->
            ref.get(Source.CACHE)
                .addOnSuccessListener { if (c.isActive) c.resume(it) }
                .addOnFailureListener { if (c.isActive) c.resume(null) }
        }
        if (cached != null && cached.exists()) { apply(app, animeId, cached); gate.complete(Unit) }
        // Then the newest from the server (new episodes, new dubs). Late answers still update the page.
        val fresh = suspendCancellableCoroutine<DocumentSnapshot?> { c ->
            ref.get(Source.SERVER)
                .addOnSuccessListener { if (c.isActive) c.resume(it) }
                .addOnFailureListener { if (c.isActive) c.resume(null) }
        } ?: return
        if (fresh.exists()) apply(app, animeId, fresh)
    }

    private fun apply(app: Context, animeId: Int, snap: DocumentSnapshot) {
        val eps = snap.get("eps") as? Map<*, *> ?: return
        val now = today()
        val parsed = HashMap<Int, Pair<Int, Long>>()
        val encoded = ConcurrentHashMap<Int, Int>()
        for ((k, v) in eps) {
            val ep = (k as? String)?.toIntOrNull()?.takeIf { it in 1..5000 } ?: continue
            val value = (v as? Number)?.toInt() ?: continue
            val m = value and 7
            val day = (value shr 3).coerceAtMost(now)
            if (m == 0 || day <= 0) continue
            encoded[ep] = value
            parsed[ep] = m to day * DAY_MS
        }
        if (parsed.isEmpty()) return
        known.computeIfAbsent(animeId) { ConcurrentHashMap() }.putAll(encoded)
        LangFacts.seedShared(app, animeId, parsed)
    }

    /** Called with a COMPLETE stream lookup for one episode; queues the marks for the shared document. */
    fun contribute(animeId: Int, episode: Int, fact: EpFact) {
        val m = mask(fact)
        if (m == 0 || episode !in 1..5000) return
        val user = FirebaseAuth.getInstance().currentUser ?: return
        if (!user.isEmailVerified) return // the rules need a verified account
        val day = today()
        val old = known[animeId]?.get(episode)
        if (old != null && (old and 7) == m && day - (old shr 3) < REFRESH_DAYS) return
        synchronized(this) {
            queue.getOrPut(animeId) { HashMap() }[episode] = (day shl 3) or m
            if (flushJob?.isActive != true) {
                flushJob = scope.launch { delay(FLUSH_MS); flush() }
            }
        }
    }

    private fun flush() {
        val batch = synchronized(this) { val copy = HashMap(queue); queue.clear(); copy }
        val db = FirebaseFirestore.getInstance()
        for ((animeId, eps) in batch) {
            if (writes >= MAX_WRITES) return
            writes++
            val data = hashMapOf<String, Any>(
                "eps" to eps.mapKeys { it.key.toString() },
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            db.collection(COLLECTION).document(animeId.toString()).set(data, SetOptions.merge())
                .addOnSuccessListener { known.computeIfAbsent(animeId) { ConcurrentHashMap() }.putAll(eps) }
        }
    }
}
