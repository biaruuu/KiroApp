package com.biaruuu.kiro.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.function.BooleanSupplier

/**
 * The only door to graphql.anilist.co. Every AniList request in the app goes through [post], which
 *  - paces requests (sliding window, at most 2 in flight) and reads AniList's own X-RateLimit headers,
 *  - waits out a 429 using Retry-After instead of failing at once (taps) or fails fast (background work),
 *  - shares one network call between identical requests made at the same time,
 *  - counts traffic so the Admin page can show it.
 *
 * It does not hide, spread or disguise traffic: it only sends less, and sends it slower.
 * Blocking: call from a worker thread.
 */
object AniListGate {
    private const val ENDPOINT = "https://graphql.anilist.co"
    private const val WINDOW_MS = 60_000L
    private const val BASE_PER_MINUTE = 50
    private const val MAX_IN_FLIGHT = 2
    private const val USER_QUEUE_MS = 20_000L
    private const val BACKGROUND_QUEUE_MS = 8_000L
    private const val DEFAULT_RETRY_AFTER_S = 30L
    private const val BUSY_TOAST_GAP_MS = 60_000L

    enum class Priority { USER, BACKGROUND }

    /** HTTP status and body of an answer that is not a rate limit or a server failure. */
    class Reply(@JvmField val code: Int, @JvmField val body: String)

    /** AniList asked us to wait (HTTP 429), or the gate is paused because it did. */
    class RateLimitedException(@JvmField val retryAtMs: Long) :
        IOException("AniList is rate limiting requests. Wait a moment and retry.") {
        fun secondsLeft(): Int = ((retryAtMs - System.currentTimeMillis() + 999) / 1000).toInt().coerceAtLeast(1)
    }

    data class GateState(
        val pausedUntilMs: Long = 0L,
        val requestsLastMinute: Int = 0,
        val queued: Int = 0,
        val rateLimited429Today: Int = 0,
        val bySource: Map<String, Int> = emptyMap(),
        val cacheHits: Int = 0,
        val networkCalls: Int = 0,
        val coalesced: Int = 0,
    )

    private val JSON = "application/json; charset=utf-8".toMediaType()
    private val lock = Any()
    private val stamps = ArrayDeque<Long>()
    private val slots = Semaphore(MAX_IN_FLIGHT, true)
    private val inflight = ConcurrentHashMap<String, FutureTask<Reply>>()

    private val userQueued = AtomicInteger(0)
    private val queuedNow = AtomicInteger(0)

    // Guarded by `lock`.
    private var pausedUntil = 0L
    private var headerLimit = 90
    private var headerRemaining = Int.MAX_VALUE
    private var headerResetAt = 0L

    // Counters (memory only, reset when the calendar day changes).
    private val sources = ConcurrentHashMap<String, AtomicInteger>()
    private val count429 = AtomicInteger(0)
    private val cacheHitCount = AtomicInteger(0)
    private val networkCount = AtomicInteger(0)
    private val coalescedCount = AtomicInteger(0)
    @Volatile private var dayKey = System.currentTimeMillis() / 86_400_000L
    @Volatile private var lastBusyToast = 0L

    private val _state = MutableStateFlow(GateState())
    @JvmStatic val state: StateFlow<GateState> get() = _state.asStateFlow()

    /** Milliseconds the gate is paused for (0 when it is not). */
    @JvmStatic
    fun pausedForMs(): Long = synchronized(lock) { (pausedUntil - System.currentTimeMillis()).coerceAtLeast(0L) }

    @JvmStatic
    fun noteCacheHit() {
        rollDay()
        cacheHitCount.incrementAndGet()
        publish()
    }

    /** Call when saved data was shown because AniList was busy. Shows the toast at most once a minute. */
    @JvmStatic
    fun noteStaleUsed() {
        val now = System.currentTimeMillis()
        if (now - lastBusyToast < BUSY_TOAST_GAP_MS) return
        lastBusyToast = now
        com.biaruuu.kiro.ui.components.KiroToast.show(
            "AniList is busy, showing saved data",
            com.biaruuu.kiro.ui.components.KiroToast.Kind.Info,
        )
    }

    @JvmStatic
    fun post(payload: String, source: String, priority: Priority): Reply = post(payload, source, priority, null)

    /** [cancelled] is polled while the request waits in line so abandoned requests are never sent. */
    @JvmStatic
    @Throws(IOException::class)
    fun post(payload: String, source: String, priority: Priority, cancelled: BooleanSupplier?): Reply {
        val task = FutureTask<Reply>(java.util.concurrent.Callable { send(payload, source, priority, cancelled) })
        val existing = inflight.putIfAbsent(payload, task)
        if (existing != null) {
            coalescedCount.incrementAndGet()
            publish()
            return unwrap(existing)
        }
        try {
            task.run()
            return unwrap(task)
        } finally {
            inflight.remove(payload, task)
        }
    }

    private fun unwrap(task: FutureTask<Reply>): Reply = try {
        task.get()
    } catch (e: ExecutionException) {
        throw (e.cause as? IOException) ?: IOException(e.cause?.message ?: "AniList request failed", e.cause)
    } catch (e: InterruptedException) {
        Thread.currentThread().interrupt()
        throw IOException("Interrupted")
    }

    private fun send(payload: String, source: String, priority: Priority, cancelled: BooleanSupplier?): Reply {
        rollDay()
        val user = priority == Priority.USER
        if (user) userQueued.incrementAndGet()
        queuedNow.incrementAndGet()
        publish()
        var userCounted = user
        var retries429 = 0
        var retries5xx = 0
        try {
            while (true) {
                waitForTurn(priority, cancelled)
                if (!slots.tryAcquire(if (user) USER_QUEUE_MS else BACKGROUND_QUEUE_MS, TimeUnit.MILLISECONDS)) {
                    throw IOException("AniList is busy. Please try again.")
                }
                if (userCounted) { userQueued.decrementAndGet(); userCounted = false }
                var code = 0
                var text = ""
                var retryAfterS = -1L
                try {
                    sources.getOrPut(source) { AtomicInteger(0) }.incrementAndGet()
                    networkCount.incrementAndGet()
                    publish()
                    val req = Request.Builder().url(ENDPOINT).header("Accept", "application/json")
                        .post(payload.toRequestBody(JSON)).build()
                    HttpClientProvider.get().newCall(req).execute().use { r ->
                        code = r.code
                        text = r.body?.string().orEmpty()
                        retryAfterS = r.header("Retry-After")?.trim()?.toLongOrNull() ?: -1L
                        readLimits(r.header("X-RateLimit-Limit"), r.header("X-RateLimit-Remaining"), r.header("X-RateLimit-Reset"))
                    }
                } catch (e: UnknownHostException) {
                    throw e
                } catch (e: IOException) {
                    // Timeout or dropped connection: one more try after a second.
                    if (e is SocketTimeoutException || e.message?.contains("reset", true) == true) {
                        if (retries5xx < 1 && !isCancelled(cancelled)) {
                            retries5xx++
                            sleep(1_000L)
                            continue
                        }
                    }
                    throw e
                } finally {
                    slots.release()
                }

                when {
                    code == 429 -> {
                        val until = System.currentTimeMillis() + (if (retryAfterS > 0) retryAfterS else DEFAULT_RETRY_AFTER_S) * 1000L
                        synchronized(lock) { if (until > pausedUntil) pausedUntil = until }
                        count429.incrementAndGet()
                        publish()
                        if (!user || retries429 >= 2) throw RateLimitedException(until)
                        val wait = until - System.currentTimeMillis()
                        if (wait > USER_QUEUE_MS) throw RateLimitedException(until)
                        sleep(wait.coerceAtLeast(0L) + 250L + (Math.random() * 500).toLong())
                        retries429++
                        continue
                    }
                    code >= 500 -> {
                        if (retries5xx < 1 && user && !isCancelled(cancelled)) {
                            retries5xx++
                            sleep(1_000L)
                            continue
                        }
                        throw IOException("AniList error (HTTP $code)")
                    }
                    else -> return Reply(code, text)
                }
            }
        } finally {
            if (userCounted) userQueued.decrementAndGet()
            queuedNow.decrementAndGet()
            publish()
        }
    }

    private fun isCancelled(c: BooleanSupplier?) = c != null && c.asBoolean

    private fun sleep(ms: Long) {
        try {
            Thread.sleep(ms)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw IOException("Interrupted")
        }
    }

    /** Blocks until the pacing rules allow one more request, then records it. */
    private fun waitForTurn(priority: Priority, cancelled: BooleanSupplier?) {
        val user = priority == Priority.USER
        val deadline = System.currentTimeMillis() + if (user) USER_QUEUE_MS else BACKGROUND_QUEUE_MS
        while (true) {
            if (isCancelled(cancelled)) throw IOException("Cancelled")
            val now = System.currentTimeMillis()
            var wait = 0L
            synchronized(lock) {
                while (stamps.isNotEmpty() && now - stamps.peekFirst()!! > WINDOW_MS) stamps.pollFirst()
                if (headerResetAt in 1..now) { headerResetAt = 0L; headerRemaining = Int.MAX_VALUE }
                val paused = pausedUntil - now
                if (paused > 0) {
                    if (!user) throw RateLimitedException(pausedUntil)
                    if (now + paused > deadline) throw RateLimitedException(pausedUntil)
                    wait = paused
                } else if (!user && userQueued.get() > 0) {
                    wait = 250L
                } else {
                    val cap = if (headerLimit < 90) (headerLimit * 6 / 10).coerceAtLeast(5) else BASE_PER_MINUTE
                    if (stamps.size >= cap) {
                        wait = stamps.peekFirst()!! + WINDOW_MS - now + 5L
                    } else if (headerRemaining <= 3 && headerResetAt > now) {
                        wait = headerResetAt - now
                    } else {
                        stamps.addLast(now)
                    }
                }
            }
            if (wait <= 0L) return
            if (System.currentTimeMillis() + wait > deadline && !user) throw RateLimitedException(System.currentTimeMillis() + wait)
            if (System.currentTimeMillis() + wait > deadline + 1_000L) throw RateLimitedException(System.currentTimeMillis() + wait)
            sleep(wait.coerceAtMost(1_000L))
        }
    }

    private fun readLimits(limit: String?, remaining: String?, reset: String?) {
        synchronized(lock) {
            limit?.trim()?.toIntOrNull()?.let { headerLimit = it }
            remaining?.trim()?.toIntOrNull()?.let { headerRemaining = it }
            reset?.trim()?.toLongOrNull()?.let { headerResetAt = it * 1000L }
        }
        publish()
    }

    private fun rollDay() {
        val today = System.currentTimeMillis() / 86_400_000L
        if (today != dayKey) {
            dayKey = today
            sources.clear(); count429.set(0); cacheHitCount.set(0); networkCount.set(0); coalescedCount.set(0)
        }
    }

    private fun publish() {
        val now = System.currentTimeMillis()
        val (paused, recent) = synchronized(lock) {
            while (stamps.isNotEmpty() && now - stamps.peekFirst()!! > WINDOW_MS) stamps.pollFirst()
            pausedUntil to stamps.size
        }
        _state.value = GateState(
            pausedUntilMs = if (paused > now) paused else 0L,
            requestsLastMinute = recent,
            queued = queuedNow.get(),
            rateLimited429Today = count429.get(),
            bySource = sources.mapValues { it.value.get() },
            cacheHits = cacheHitCount.get(),
            networkCalls = networkCount.get(),
            coalesced = coalescedCount.get(),
        )
    }
}
