package com.biaruuu.kiro.data

import android.content.Context
import com.biaruuu.kiro.data.stream.StreamRepository
import com.biaruuu.kiro.data.stream.StreamRequest
import com.biaruuu.kiro.data.stream.StreamSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * What the stream sources of one episode really offer, as seen by Kiro's own resolver (the one the player uses).
 *  - [enAudio]: a dub stream that is not from the Filipino library.
 *  - [enSubs]: a subtitle track tagged "en". Hard-subbed streams carry no track, so they are not counted.
 *  - [ja]: a non-dub (original audio) stream exists.
 * Facts are saved on the phone for 7 days; a resolve that found no sources at all is remembered for 1 day only.
 */
data class EpFact(val enAudio: Boolean, val enSubs: Boolean, val ja: Boolean)

object LangFacts {
    private const val PREFS = "lang_facts"
    private const val KEY = "episodes"
    private const val WEEK_MS = 7L * 24 * 3600 * 1000
    private const val DAY_MS = 24L * 3600 * 1000

    private class Entry(val savedAt: Long, val fact: EpFact, val empty: Boolean)

    private val entries = HashMap<String, Entry>()
    private var loaded = false
    private val inFlight = HashSet<String>()
    private val gate = Semaphore(1)
    private val flows = HashMap<String, MutableStateFlow<EpFact?>>()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var saveJob: Job? = null
    /** Bumped on every change; only the More Details page reads it. Episode rows read their own [flow]. */
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version

    private fun key(animeId: Int, episode: Int) = "$animeId:$episode"

    @Synchronized
    private fun load(context: Context) {
        if (loaded) return
        loaded = true
        val raw = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(KEY, emptySet()).orEmpty()
        for (line in raw) {
            // animeId:episode|savedAt|audio|subs|ja|empty
            val p = line.split('|')
            if (p.size != 6) continue
            val at = p[1].toLongOrNull() ?: continue
            entries[p[0]] = Entry(at, EpFact(p[2] == "1", p[3] == "1", p[4] == "1"), p[5] == "1")
        }
        val now = System.currentTimeMillis()
        for ((k, f) in flows) {
            val e = entries[k]
            if (e != null && fresh(e, now)) f.value = e.fact
        }
    }

    /** Reads the saved facts; call it off the main thread before rows are shown. */
    fun preload(context: Context) = load(context)

    /** The fact of one episode as a flow, so only that row recomposes when it changes. Never blocks. */
    @Synchronized
    fun flow(animeId: Int, episode: Int): StateFlow<EpFact?> {
        val k = key(animeId, episode)
        return flows.getOrPut(k) {
            val e = entries[k]
            MutableStateFlow(if (loaded && e != null && fresh(e, System.currentTimeMillis())) e.fact else null)
        }
    }

    /** Saves the facts about a second after the last change, on a background thread. */
    private fun persist(context: Context) {
        _version.value++
        val app = context.applicationContext
        saveJob?.cancel()
        saveJob = ioScope.launch {
            delay(1000)
            val lines = synchronized(this@LangFacts) {
                val now = System.currentTimeMillis()
                entries.entries.filter { now - it.value.savedAt < WEEK_MS }.map {
                    val e = it.value
                    "${it.key}|${e.savedAt}|${if (e.fact.enAudio) 1 else 0}|${if (e.fact.enSubs) 1 else 0}|${if (e.fact.ja) 1 else 0}|${if (e.empty) 1 else 0}"
                }.toSet()
            }
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet(KEY, lines).apply()
        }
    }

    private fun fresh(e: Entry, now: Long) = now - e.savedAt < (if (e.empty) DAY_MS else WEEK_MS)

    /** The saved fact for one episode, or null when unknown or expired. */
    @Synchronized
    fun episode(context: Context, animeId: Int, episode: Int): EpFact? {
        load(context)
        val e = entries[key(animeId, episode)] ?: return null
        return if (fresh(e, System.currentTimeMillis())) e.fact else null
    }

    /** Everything proven so far for a title: how many episodes were checked and which languages were seen. */
    @Synchronized
    fun summary(context: Context, animeId: Int): Pair<Int, EpFact> {
        load(context)
        val now = System.currentTimeMillis()
        var count = 0
        var a = false
        var s = false
        var j = false
        for ((k, e) in entries) {
            if (!k.startsWith("$animeId:") || !fresh(e, now) || e.empty) continue
            count++
            a = a || e.fact.enAudio
            s = s || e.fact.enSubs
            j = j || e.fact.ja
        }
        return count to EpFact(a, s, j)
    }

    /** Records what one resolve call proved. Called for every resolve: the player, downloads and the details page. */
    @Synchronized
    fun record(context: Context, animeId: Int, episode: Int, sources: List<StreamSource>) {
        load(context)
        val fact = EpFact(
            enAudio = sources.any { it.isDub && !it.providerName.contains("Filipino", ignoreCase = true) },
            enSubs = sources.any { s -> s.subtitles.any { it.language == "en" } },
            ja = sources.any { !it.isDub },
        )
        val now = System.currentTimeMillis()
        // Nothing found can be a flaky provider, so it only counts for a day and never overwrites real proof.
        val old = entries[key(animeId, episode)]
        if (sources.isEmpty() && old != null && !old.empty && fresh(old, now)) return
        entries[key(animeId, episode)] = Entry(now, fact, sources.isEmpty())
        val f = flows[key(animeId, episode)]
        if (f != null && f.value != fact) f.value = fact
        persist(context)
    }

    /** Resolves one episode in the background unless a fresh fact exists. Network errors save nothing. At most 2 at a time. */
    suspend fun ensureEpisode(context: Context, request: StreamRequest) {
        val app = context.applicationContext
        val k = key(request.animeId, request.episode)
        withContext(Dispatchers.IO) { load(app) }
        val go = synchronized(this) {
            val e = entries[k]
            !(e != null && fresh(e, System.currentTimeMillis())) && inFlight.add(k)
        }
        if (!go) return
        try {
            gate.withPermit {
                withContext(Dispatchers.IO) {
                    try {
                        StreamRepository.resolve(app, request) // records the result itself
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        // A provider failure or low memory must never take the page down.
                    }
                }
            }
        } finally {
            synchronized(this) { inFlight.remove(k) }
        }
    }
}
