package com.biaruuu.kiro.data

import android.content.Context
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * When episodes come out with Japanese audio, English captions (sub) and English audio (dub), from
 * AnimeSchedule.net through Kiro's `anime-schedule` function. It covers about three weeks back and one
 * ahead; anything outside that is left to what the app already knew.
 */
object ReleaseTimes {
    const val RAW = 0
    const val SUB = 1
    const val DUB = 2
    private const val PREFS = "release_times"
    private const val KEY = "board"
    private const val FRESH_MS = 15 * 60_000L
    private const val RETRY_MS = 60_000L

    /** [at] is epoch seconds; 0 means delayed with no new date. */
    data class Release(val id: Int, val air: Int, val episode: Int, val at: Long)

    private val state = MutableStateFlow<Map<Int, List<Release>>>(emptyMap())
    val board: StateFlow<Map<Int, List<Release>>> = state

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private var nextFetch = 0L
    private val http = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(40, TimeUnit.SECONDS).build()

    // Shows outside the timetable: id -> [sub, dub], 1 when the whole show has it, -1 when unknown.
    private val whole = java.util.concurrent.ConcurrentHashMap<Int, IntArray>()
    private val asked = java.util.concurrent.ConcurrentHashMap<Int, Long>()
    private val queued = LinkedHashSet<Int>()
    private var asking = false
    @Volatile private var appContext: Context? = null
    private const val INFO = "info"
    private const val ASK_AGAIN_MS = 6 * 3_600_000L

    fun allSubbed(id: Int) = whole[id]?.get(0) == 1
    fun allDubbed(id: Int) = whole[id]?.get(1) == 1

    /** Queues a title to be looked up; titles asked together go in one request. */
    fun want(id: Int) {
        if (id <= 0 || System.currentTimeMillis() - (asked[id] ?: 0L) < ASK_AGAIN_MS) return
        synchronized(queued) {
            asked[id] = System.currentTimeMillis()
            queued.add(id)
            if (asking) return
            asking = true
        }
        scope.launch {
            while (true) {
                kotlinx.coroutines.delay(150)
                val ids = synchronized(queued) {
                    queued.take(30).also { queued.removeAll(it.toSet()); if (it.isEmpty()) asking = false }
                }
                if (ids.isEmpty()) break
                lookUp(ids)
            }
        }
    }

    private fun lookUp(ids: List<Int>) {
        try {
            val request = Request.Builder().url("${Catalog.URL}/functions/v1/anime-schedule?ids=${ids.joinToString(",")}")
                .header("apikey", Catalog.KEY).build()
            http.newCall(request).execute().use {
                if (!it.isSuccessful) throw java.io.IOException("HTTP ${it.code}")
                keep(JSONObject(it.body?.string().orEmpty()).getJSONArray("info"))
            }
            appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()
                ?.putString(INFO, org.json.JSONArray(whole.map { (id, v) -> org.json.JSONArray(listOf(id, v[0], v[1])) }).toString())
                ?.apply()
            LangFacts.releasesChanged(ids.toSet())
        } catch (_: Exception) {
            // Ask again in a minute.
            ids.forEach { asked[it] = System.currentTimeMillis() - ASK_AGAIN_MS + RETRY_MS }
        }
    }

    private fun keep(rows: org.json.JSONArray) {
        for (i in 0 until rows.length()) {
            val r = rows.getJSONArray(i)
            whole[r.getInt(0)] = intArrayOf(r.getInt(1), r.getInt(2))
        }
    }

    fun warm(context: Context) {
        val app = context.applicationContext
        scope.launch { ensure(app) }
    }

    /** Loads the saved copy, then fetches a newer one when due. Never throws for a network problem. */
    suspend fun ensure(context: Context? = null): Unit = withContext(Dispatchers.IO) {
        lock.withLock {
            val prefs = context?.applicationContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (context != null) appContext = context.applicationContext
            if (whole.isEmpty()) prefs?.getString(INFO, null)?.let { runCatching { keep(org.json.JSONArray(it)) } }
            if (state.value.isEmpty()) prefs?.getString(KEY, null)?.let { publish(it) }
            val now = System.currentTimeMillis()
            if (now < nextFetch) return@withLock
            nextFetch = now + RETRY_MS
            try {
                val request = Request.Builder().url("${Catalog.URL}/functions/v1/anime-schedule")
                    .header("apikey", Catalog.KEY).build()
                http.newCall(request).execute().use {
                    val body = if (it.isSuccessful) it.body?.string() else null
                    if (body != null && publish(body)) {
                        prefs?.edit()?.putString(KEY, body)?.apply()
                        if (!JSONObject(body).optBoolean("partial")) nextFetch = now + FRESH_MS
                    }
                }
            } catch (_: Exception) {
                // Keep what we have and try again in a minute.
            }
        }
    }

    private fun publish(body: String): Boolean = try {
        val json = JSONObject(body)
        json.optJSONArray("info")?.let { keep(it) }
        val rows = json.getJSONArray("shows")
        val out = HashMap<Int, ArrayList<Release>>()
        for (i in 0 until rows.length()) {
            val r = rows.getJSONArray(i)
            val release = Release(r.getInt(0), r.getInt(1), r.getInt(2), r.getLong(3))
            out.getOrPut(release.id) { ArrayList() }.add(release)
        }
        if (out.isNotEmpty()) {
            state.value = out
            LangFacts.releasesChanged()
        }
        out.isNotEmpty()
    } catch (_: org.json.JSONException) {
        false
    }

    private fun of(id: Int, air: Int) = state.value[id].orEmpty().filter { it.air == air }

    private fun nowSeconds() = System.currentTimeMillis() / 1000

    /** The newest episode that is out, or null when the schedule says nothing about this title. */
    fun released(id: Int, air: Int): Int? {
        val now = nowSeconds()
        val rows = of(id, air)
        val out = rows.filter { it.at in 1..now }.maxOfOrNull { it.episode }
        val pending = rows.filter { it.at == 0L || it.at > now }.minOfOrNull { it.episode }?.minus(1)
        return listOfNotNull(out, pending).maxOrNull()
    }

    /** When [episode] comes out (or came out), in epoch seconds; null if unknown. */
    fun at(id: Int, air: Int, episode: Int): Long? =
        of(id, air).firstOrNull { it.episode == episode && it.at > 0 }?.at

    /** The earliest time any copy of this episode could exist, in epoch seconds; null if unknown. */
    fun firstRelease(id: Int, episode: Int): Long? =
        listOfNotNull(at(id, RAW, episode), at(id, SUB, episode)).minOrNull()

    fun delayed(id: Int, air: Int, episode: Int): Boolean =
        of(id, air).any { it.episode == episode && it.at == 0L }

    fun upcoming(id: Int, air: Int): Release? {
        val now = nowSeconds()
        return of(id, air).filter { it.at > now }.minByOrNull { it.at }
    }

    fun between(air: Int, fromSeconds: Long, toSeconds: Long): List<Release> =
        state.value.values.flatten().filter { it.air == air && it.at >= fromSeconds && it.at < toSeconds }

    /** Titles with a subbed episode out in the last week, newest first. */
    fun latestIds(): List<Int> {
        val now = nowSeconds()
        return between(SUB, now - 7 * 86_400, now + 1).sortedByDescending { it.at }.map { it.id }.distinct()
    }
}
