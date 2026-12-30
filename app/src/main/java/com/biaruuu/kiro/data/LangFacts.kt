package com.biaruuu.kiro.data

import android.content.Context
import com.biaruuu.kiro.data.stream.StreamRepository
import com.biaruuu.kiro.data.stream.StreamRequest
import com.biaruuu.kiro.data.stream.StreamSource
import com.biaruuu.kiro.data.stream.SubtitleTrack
import com.biaruuu.kiro.data.stream.audioName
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

/** Only report tracks identified by the same stream sources as the player. */
data class EpFact(val enAudio: Boolean, val enSubs: Boolean, val ja: Boolean) {
    fun union(other: EpFact) = EpFact(enAudio || other.enAudio, enSubs || other.enSubs, ja || other.ja)
}

internal fun SubtitleTrack.isEnglish(): Boolean {
    val code = language.trim().lowercase().substringBefore('-').substringBefore('_')
    return code == "en" || code == "eng" || label.trim().startsWith("English", ignoreCase = true)
}

object LangFacts {
    private const val PREFS = "lang_facts"
    private const val KEY = "episodes"
    private const val WEEK_MS = 7L * 24 * 3600 * 1000
    private const val MISS_MS = 5 * 60_000L
    private val none = EpFact(false, false, false)

    private data class Entry(val savedAt: Long, val fact: EpFact, val empty: Boolean, val partial: Boolean = false) {
        fun fresh(now: Long) = now - savedAt in 0L until (if (empty || partial) MISS_MS else WEEK_MS)
    }

    // Group by title so a single new language never scans the entire library.
    private val entries = HashMap<Int, MutableMap<Int, Entry>>()
    private val flows = HashMap<Pair<Int, Int>, MutableStateFlow<EpFact?>>()
    private val summaries = HashMap<Int, MutableStateFlow<Pair<Int, EpFact>>>()
    private val inFlight = HashSet<Pair<Int, Int>>()
    private val gate = Semaphore(2)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var saveJob: Job? = null
    private val diskLock = Any()
    @Volatile private var loaded = false

    fun warm(context: Context) {
        val app = context.applicationContext
        AniZip.warm(app)
        ioScope.launch { load(app) }
    }

    // Disk I/O and parsing never hold the lock used by Compose to subscribe.
    private fun load(context: Context) {
        if (loaded) return
        synchronized(diskLock) {
            if (loaded) return
            val raw = try {
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getStringSet(KEY, emptySet()).orEmpty()
            } catch (_: ClassCastException) {
                emptySet<String>()
            }
            val saved = HashMap<Int, MutableMap<Int, Entry>>()
            val now = System.currentTimeMillis()
            for (line in raw) {
                val p = line.split('|')
                if (p.size != 6) continue
                val id = p[0].substringBefore(':').toIntOrNull() ?: continue
                val ep = p[0].substringAfter(':').toIntOrNull() ?: continue
                val e = Entry(p[1].toLongOrNull() ?: continue, EpFact(p[2] == "1", p[3] == "1", p[4] == "1"), p[5] == "1")
                if (e.fresh(now)) saved.getOrPut(id) { HashMap() }[ep] = e
            }
            synchronized(this) {
                entries.putAll(saved)
                loaded = true
                for ((k, flow) in flows) flow.value = shown(k.first, k.second, entries[k.first]?.get(k.second)?.fact)
                for ((id, flow) in summaries) flow.value = summarize(id, now)
            }
        }
    }

    private fun summarize(id: Int, now: Long): Pair<Int, EpFact> {
        var count = 0
        var facts = none
        for (entry in entries[id]?.values.orEmpty()) {
            if (entry.empty || !entry.fresh(now)) continue
            count++
            facts = facts.union(entry.fact)
        }
        val sub = ReleaseTimes.released(id, ReleaseTimes.SUB)
        val dub = ReleaseTimes.released(id, ReleaseTimes.DUB)
        return count to EpFact(
            enAudio = dub?.let { it > 0 } ?: (facts.enAudio || ReleaseTimes.allDubbed(id) || (AniZip.dubbed(id) ?: 0) > 0),
            enSubs = sub?.let { it > 0 } ?: (facts.enSubs || ReleaseTimes.allSubbed(id) || AniZip.aired(id) > 0),
            ja = facts.ja || (sub ?: 0) > 0,
        )
    }

    /**
     * AnimeSchedule's release times decide English audio and captions. Where it says nothing, aired episodes
     * (ani.zip) count as captioned and full dubs (MyDubList) as dubbed; stream lookups fill in the rest.
     */
    private fun shown(id: Int, episode: Int, found: EpFact?): EpFact? {
        val sub = ReleaseTimes.released(id, ReleaseTimes.SUB)
        val dub = ReleaseTimes.released(id, ReleaseTimes.DUB)
        val subbed = ReleaseTimes.allSubbed(id)
        val dubbed = ReleaseTimes.allDubbed(id)
        val aired = AniZip.aired(id)
        val full = AniZip.dubbed(id) ?: 0
        if (sub == null && dub == null && !subbed && !dubbed && aired == 0 && full == 0) return found
        val base = found ?: none
        return EpFact(
            enAudio = dub?.let { episode <= it } ?: (base.enAudio || dubbed || episode <= full),
            enSubs = sub?.let { episode <= it } ?: (base.enSubs || subbed || episode <= aired),
            ja = base.ja || (sub?.let { episode <= it } ?: subbed),
        )
    }

    /** Episode counts for a title. [dub] is null when no source knows the number; [partDub] then says one exists. */
    data class Counts(val sub: Int, val dub: Int?, val partDub: Boolean)

    fun counts(id: Int): Counts {
        val dub = ReleaseTimes.released(id, ReleaseTimes.DUB) ?: AniZip.dubbed(id)
        return Counts(
            sub = ReleaseTimes.released(id, ReleaseTimes.SUB) ?: AniZip.aired(id),
            dub = dub,
            partDub = dub == null && AniZip.dubKind(id).let { it == AniZip.Dub.SOME || it == AniZip.Dub.ALL },
        )
    }

    private fun askSchedule(id: Int) {
        AniZip.want(id) { releasesChanged(setOf(id)) }
        if (ReleaseTimes.released(id, ReleaseTimes.SUB) == null || ReleaseTimes.released(id, ReleaseTimes.DUB) == null) {
            ReleaseTimes.want(id)
        }
    }

    @Synchronized
    fun releasesChanged(only: Set<Int>? = null) {
        val now = System.currentTimeMillis()
        for ((k, flow) in flows) {
            if (only != null && k.first !in only) continue
            flow.value = shown(k.first, k.second, entries[k.first]?.get(k.second)?.takeIf { it.fresh(now) }?.fact)
        }
        for ((id, flow) in summaries) if (only == null || id in only) flow.value = summarize(id, now)
    }

    @Synchronized
    fun title(id: Int): StateFlow<Pair<Int, EpFact>> {
        askSchedule(id)
        val current = summarize(id, System.currentTimeMillis())
        return summaries.getOrPut(id) { MutableStateFlow(current) }.also { it.value = current }
    }

    @Synchronized
    fun flow(animeId: Int, episode: Int): StateFlow<EpFact?> {
        askSchedule(animeId)
        val current = shown(animeId, episode, entries[animeId]?.get(episode)?.takeIf { it.fresh(System.currentTimeMillis()) }?.fact)
        return flows.getOrPut(animeId to episode) { MutableStateFlow(current) }.also { it.value = current }
    }

    private fun persist(context: Context) {
        saveJob?.cancel()
        saveJob = ioScope.launch {
            delay(500)
            val snapshot = synchronized(this@LangFacts) { entries.mapValues { it.value.toMap() } }
            val now = System.currentTimeMillis()
            val lines = buildSet<String> {
                for ((id, episodes) in snapshot) for ((ep, entry) in episodes) {
                    if (entry.partial || !entry.fresh(now)) continue
                    val f = entry.fact
                    add("$id:$ep|${entry.savedAt}|${if (f.enAudio) 1 else 0}|${if (f.enSubs) 1 else 0}|${if (f.ja) 1 else 0}|${if (entry.empty) 1 else 0}")
                }
            }
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet(KEY, lines).apply()
        }
    }

    /**
     * Marks other phones already found (see [SharedLangs]): chips show at once and those episodes need no stream lookup.
     * Only fills episodes this phone has no fresher answer for. [eps] maps episode -> (mask, day it was checked in ms).
     */
    fun seedShared(context: Context, animeId: Int, eps: Map<Int, Pair<Int, Long>>) {
        val app = context.applicationContext
        load(app)
        var changed = false
        synchronized(this) {
            val now = System.currentTimeMillis()
            val episodes = entries.getOrPut(animeId) { HashMap() }
            for ((ep, v) in eps) {
                val (m, day) = v
                val savedAt = minOf(day, now)
                if (m == 0 || now - savedAt >= WEEK_MS) continue
                val old = episodes[ep]
                if (old != null && old.fresh(now) && !old.empty && old.savedAt >= savedAt) continue
                val fact = EpFact(m and 1 != 0, m and 2 != 0, m and 4 != 0)
                episodes[ep] = Entry(savedAt, fact, empty = false, partial = false)
                flows[animeId to ep]?.value = shown(animeId, ep, fact)
                changed = true
            }
            if (changed) summaries[animeId]?.value = summarize(animeId, now)
        }
        if (changed) persist(app)
    }

    /** Early provider results only add confirmed tracks. A complete lookup replaces the preview. */
    fun record(context: Context, animeId: Int, episode: Int, sources: List<StreamSource>, partial: Boolean = false) {
        val app = context.applicationContext
        load(app)
        val found = EpFact(
            enAudio = sources.any { it.audioName() == "English" },
            enSubs = sources.any { it.subtitles.any { track -> track.isEnglish() } },
            ja = sources.any { !it.isDub },
        )
        if (partial && !found.enAudio && !found.enSubs) return
        synchronized(this) {
            val now = System.currentTimeMillis()
            val episodes = entries.getOrPut(animeId) { HashMap() }
            val old = episodes[episode]?.takeIf { it.fresh(now) && !it.empty }
            if (sources.isEmpty() && old != null) return
            val fact = if (partial && old != null) old.fact.union(found) else found
            if (old != null && old.fact == fact && (partial || (!old.partial && now - old.savedAt < 60_000L))) return
            episodes[episode] = Entry(now, fact, sources.isEmpty(), partial)
            flows[animeId to episode]?.value = shown(animeId, episode, fact)
            summaries[animeId]?.value = summarize(animeId, now)
            if (!partial) persist(app)
        }
        // A finished lookup that found streams is shared, so the next phone needs no lookup of its own.
        if (!partial && sources.isNotEmpty()) SharedLangs.contribute(animeId, episode, found)
    }

    /** Queue only visible episodes. Recheck after waiting in case the player already provided the answer. */
    suspend fun ensureEpisode(context: Context, request: StreamRequest): Unit = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        load(app)
        // AnimeSchedule lists this show's releases, so mark from those without asking any stream provider.
        ReleaseTimes.ensure(app)
        if (ReleaseTimes.released(request.animeId, ReleaseTimes.SUB) != null ||
            ReleaseTimes.released(request.animeId, ReleaseTimes.DUB) != null ||
            (ReleaseTimes.allSubbed(request.animeId) && ReleaseTimes.allDubbed(request.animeId))) return@withContext
        // A long-finished show that is fully dubbed or not dubbed at all needs no stream lookup either.
        if (AniZip.load(request.animeId) != null) {
            releasesChanged(setOf(request.animeId))
            if (AniZip.dubbed(request.animeId) != null) return@withContext
        }
        // Marks other phones already shared arrive first (at most 2.5 s), so most episodes need no stream lookup.
        SharedLangs.ensureLoaded(app, request.animeId)
        val k = request.animeId to request.episode
        fun cached() = entries[k.first]?.get(k.second)?.let { !it.partial && it.fresh(System.currentTimeMillis()) } == true
        if (!synchronized(this@LangFacts) { !cached() && inFlight.add(k) }) return@withContext
        try {
            gate.withPermit {
                if (synchronized(this@LangFacts) { cached() }) return@withPermit
                StreamRepository.resolve(app, request, languagesOnly = true)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            // An unavailable source should leave other episodes free to load.
        } finally {
            synchronized(this@LangFacts) { inFlight.remove(k) }
        }
        Unit
    }
}
