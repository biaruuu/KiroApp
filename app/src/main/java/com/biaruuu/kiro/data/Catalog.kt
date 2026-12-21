package com.biaruuu.kiro.data

import com.biaruuu.kiro.data.stream.StreamSource
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

/**
 * Kiro's own anime catalog in Firebase (`catalog/{anilistId}`, `catalogSections/{key}`).
 *
 * Public anime facts, TMDB artwork links (the title logo) and yes/no provider marks. Never stream links.
 * A scheduled job (tools/catalog-sync) keeps it fresh and adds new anime; phones top it up.
 * Phones read the copy saved on the phone first (milliseconds), then the server, and listen live to the Home rows.
 */
object Catalog {
    private const val DOCS = "catalog"
    private const val SECTIONS = "catalogSections"
    private const val FLUSH_MS = 4_000L
    private const val MAX_WRITES = 120
    private const val MAX_EXISTENCE_CHECKS = 90
    private const val RETRY_MISSING_MS = 5 * 60_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val docs = ConcurrentHashMap<Int, Map<String, Any?>>()
    private val missingAt = ConcurrentHashMap<Int, Long>()

    /** Where this session's card data came from, for the admin Diagnostics card. */
    data class Stats(val phone: Int = 0, val database: Int = 0, val reads: Int = 0, val writes: Int = 0)
    val stats = MutableStateFlow(Stats())

    private fun db(): FirebaseFirestore? = try { FirebaseFirestore.getInstance() } catch (_: Exception) { null }
    private fun canWrite() = try { FirebaseAuth.getInstance().currentUser?.isEmailVerified == true } catch (_: Exception) { false }

    // ---- reading card data ------------------------------------------------------------------------------

    private val pending = HashMap<Int, CompletableDeferred<Map<String, Any?>?>>()
    private var draining = false

    private fun request(id: Int): CompletableDeferred<Map<String, Any?>?> = synchronized(pending) {
        val d = pending.getOrPut(id) { CompletableDeferred() }
        if (!draining) { draining = true; scope.launch { delay(40); drain() } }
        d
    }

    private suspend fun query(ids: List<Int>, source: Source): List<Pair<Int, Map<String, Any?>>>? {
        val store = db() ?: return null
        return suspendCancellableCoroutine { c ->
            try {
                store.collection(DOCS).whereIn(FieldPath.documentId(), ids.map { it.toString() }).get(source)
                    .addOnSuccessListener { snap ->
                        if (c.isActive) c.resume(snap.documents.mapNotNull { d -> d.data?.let { (d.id.toIntOrNull() ?: return@mapNotNull null) to it } })
                    }
                    .addOnFailureListener { if (c.isActive) c.resume(null) }
            } catch (_: Exception) { if (c.isActive) c.resume(null) }
        }
    }

    private suspend fun drain() {
        val batch = synchronized(pending) { val copy = HashMap(pending); pending.clear(); draining = false; copy }
        for (chunk in batch.keys.chunked(30)) {
            val found = HashMap<Int, Map<String, Any?>>()
            try {
                query(chunk, Source.CACHE)?.forEach { found[it.first] = it.second }
                val phone = found.size
                if (phone > 0) stats.update { it.copy(phone = it.phone + phone) }
                // Anything the phone has no useful copy of is asked from the database.
                val ask = chunk.filter { found[it]?.let(::hasMeta) != true }
                if (ask.isNotEmpty()) {
                    stats.update { it.copy(reads = it.reads + ask.size) }
                    query(ask, Source.SERVER)?.forEach { found[it.first] = it.second; stats.update { s -> s.copy(database = s.database + 1) } }
                }
            } catch (_: Exception) { }
            val now = System.currentTimeMillis()
            for (id in chunk) {
                val d = found[id]
                if (d != null) { docs[id] = d; missingAt.remove(id) } else missingAt[id] = now
                batch[id]?.complete(d)
            }
        }
    }

    private fun str(m: Map<String, Any?>, k: String): String? = (m[k] as? String)?.takeIf { it.isNotBlank() }
    private fun hasMeta(m: Map<String, Any?>) = str(m, "logoUrl") != null || m["tmdbBy"] == "app"

    private fun metaOf(m: Map<String, Any?>) = TmdbMeta(
        str(m, "logoUrl"), (m["rating"] as? Number)?.toDouble() ?: 0.0, str(m, "certification"),
        str(m, "posterUrl"), str(m, "cardPosterUrl"), str(m, "textlessCardUrl"),
    )

    /** Already-read title logo / score / age rating, or null. Safe to call while drawing. */
    @JvmStatic
    fun cachedMeta(animeId: Int): TmdbMeta? = docs[animeId]?.takeIf(::hasMeta)?.let(::metaOf)

    /** The title logo / score / age rating saved in the database, or null (ask TMDB then). Waits at most 1.5 s. */
    suspend fun metaFor(animeId: Int): TmdbMeta? {
        cachedMeta(animeId)?.let { return it }
        val missed = missingAt[animeId]
        if (missed != null && System.currentTimeMillis() - missed < RETRY_MISSING_MS) return null
        val d = withTimeoutOrNull(1_500L) { request(animeId).await() } ?: return null
        return d.takeIf(::hasMeta)?.let(::metaOf)
    }

    // ---- topping the catalog up from this phone ---------------------------------------------------------

    private val seenAnime = ConcurrentHashMap.newKeySet<Int>()
    private val offeredAnime = LinkedHashMap<Int, Anime>()
    private val offeredMeta = LinkedHashMap<Int, TmdbMeta>()
    private val offeredProviders = LinkedHashMap<Int, MutableMap<String, Map<String, Any>>>()
    private val sentProviders = HashMap<String, String>()
    private var flushQueued = false
    private var writes = 0
    private var checks = 0

    /** Every anime AniList returns is offered here; only titles the database does not have yet get saved. */
    @JvmStatic
    fun noteAnime(anime: Anime) {
        if (anime.id <= 0 || !seenAnime.add(anime.id)) return
        synchronized(offeredAnime) { if (offeredAnime.size < 300) offeredAnime[anime.id] = anime }
        scheduleFlush()
    }

    /** A title logo / score / rating TMDB just gave this phone. */
    @JvmStatic
    fun noteMeta(animeId: Int, meta: TmdbMeta) {
        if (animeId <= 0 || meta === TmdbMeta.EMPTY) return
        synchronized(offeredMeta) { offeredMeta[animeId] = meta }
        scheduleFlush()
    }

    /** Which providers had this title after a COMPLETE stream lookup: names and yes/no marks only. */
    fun noteProviders(animeId: Int, episode: Int, sources: List<StreamSource>) {
        if (animeId <= 0 || sources.isEmpty()) return
        val byName = HashMap<String, Pair<Boolean, Boolean>>()
        for (s in sources) {
            val name = s.providerName.filter { it.isLetterOrDigit() || it == ' ' || it == '-' || it == '_' }.trim().take(30)
            if (name.isEmpty()) continue
            val old = byName[name] ?: (false to false)
            byName[name] = if (s.isDub) old.first to true else true to old.second
        }
        synchronized(offeredProviders) {
            val mine = offeredProviders.getOrPut(animeId) { HashMap() }
            for ((name, v) in byName) {
                val entry = mapOf<String, Any>("sub" to v.first, "dub" to v.second, "maxEpisode" to episode, "checkedAt" to System.currentTimeMillis())
                val key = "$animeId/$name"
                val sig = "${v.first}${v.second}$episode"
                if (sentProviders[key] == sig) continue
                sentProviders[key] = sig
                mine[name] = entry
            }
            if (mine.isEmpty()) offeredProviders.remove(animeId)
        }
        scheduleFlush()
    }

    private fun scheduleFlush() {
        synchronized(this) {
            if (flushQueued) return
            flushQueued = true
        }
        scope.launch { delay(FLUSH_MS); synchronized(this@Catalog) { flushQueued = false }; try { flush() } catch (_: Exception) { } }
    }

    private suspend fun flush() {
        val store = db() ?: return
        if (!canWrite()) return
        val metas = synchronized(offeredMeta) { val c = LinkedHashMap(offeredMeta); offeredMeta.clear(); c }
        val provs = synchronized(offeredProviders) { val c = LinkedHashMap(offeredProviders); offeredProviders.clear(); c }
        val now = System.currentTimeMillis()
        val batch = store.batch()
        var n = 0
        fun base(id: Int) = hashMapOf<String, Any?>("id" to id, "schema" to 1, "fetchedAt" to FieldValue.serverTimestamp())
        for ((id, meta) in metas) {
            if (writes >= MAX_WRITES) break
            val d = base(id)
            d["tmdbBy"] = "app"; d["tmdbCheckedAt"] = now; d["tmdbHasLogo"] = !meta.logoUrl.isNullOrBlank()
            d["logoUrl"] = meta.logoUrl.orEmpty(); d["rating"] = meta.rating; d["certification"] = meta.certification.orEmpty()
            d["posterUrl"] = meta.posterUrl.orEmpty(); d["cardPosterUrl"] = meta.cardPosterUrl.orEmpty()
            d["textlessCardUrl"] = meta.textlessCardUrl.orEmpty()
            batch.set(store.collection(DOCS).document(id.toString()), d, SetOptions.merge()); n++; writes++
        }
        for ((id, p) in provs) {
            if (writes >= MAX_WRITES) break
            val d = base(id); d["providers"] = p
            batch.set(store.collection(DOCS).document(id.toString()), d, SetOptions.merge()); n++; writes++
        }
        // Titles the database does not know yet: ask first (30 at a time), then save only the missing ones.
        val offered = synchronized(offeredAnime) { val c = LinkedHashMap(offeredAnime); offeredAnime.clear(); c }
        for (chunk in offered.keys.chunked(30)) {
            if (checks >= MAX_EXISTENCE_CHECKS || writes >= MAX_WRITES) break
            checks += chunk.size
            stats.update { it.copy(reads = it.reads + chunk.size) }
            val have = query(chunk, Source.SERVER)?.map { it.first }?.toSet() ?: continue
            for (id in chunk) {
                if (id in have || writes >= MAX_WRITES) continue
                val a = offered[id] ?: continue
                val d = base(id)
                d["titleRomaji"] = a.titleRomaji.orEmpty().take(300); d["titleEnglish"] = a.titleEnglish.orEmpty().take(300)
                d["titleNative"] = a.titleNative.orEmpty().take(300); d["format"] = a.format.orEmpty(); d["status"] = a.status.orEmpty()
                d["episodes"] = a.episodes; d["seasonYear"] = a.seasonYear; d["genres"] = a.genres.take(30)
                d["averageScore"] = a.averageScore; d["description"] = a.description.orEmpty().take(2000)
                d["coverLarge"] = (a.posterUrl ?: "").take(500); d["coverExtraLarge"] = (a.heroUrl ?: "").take(500)
                d["coverColor"] = a.coverColor.orEmpty().take(20); d["bannerImage"] = a.bannerUrl.orEmpty().take(500)
                d["tmdbCheckedAt"] = 0L
                batch.set(store.collection(DOCS).document(id.toString()), d, SetOptions.merge()); n++; writes++
            }
        }
        if (n > 0) {
            stats.update { it.copy(writes = it.writes + n) }
            try { batch.commit() } catch (_: Exception) { }
        }
    }

    // ---- Home rows, live ---------------------------------------------------------------------------------

    /** key -> (row title, ranked "Top 10" style). The same rows, in the same order, the Home screen has always had. */
    private val mainRows = listOf(
        "trending" to ("Trending Now" to true), "season" to ("Airing This Season" to false),
        "popular" to ("Popular Right Now" to false), "romance" to ("Can't Hide My Feelings for You!" to false),
        "sports" to ("Fierce Competition in a Match" to false), "scifi" to ("It's Beyond Imagination" to false),
        "fantasy" to ("Magical Worlds You Can't Resist" to false), "topRated" to ("Top Rated of All Time" to false),
        "upcoming" to ("Coming Soon" to false),
    )
    private val moreRows = listOf(
        "fresh" to "Start Something New", "binge" to "Binge-worthy Anime", "action" to "Action-Packed Battles",
        "comedy" to "Laugh Out Loud", "adventure" to "Epic Adventures", "drama" to "Heartfelt Drama",
        "mystery" to "Mind-Bending Mysteries", "slice" to "Cozy Slice of Life", "supernatural" to "Supernatural Thrills",
        "mecha" to "Mecha Madness", "music" to "Music & Idols", "isekai" to "Isekai Escapes",
        "psych" to "Psychological Twists", "horror" to "Spine-Chilling Horror",
    )

    private fun cardToAnime(c: Map<*, *>): Anime? {
        val id = (c["id"] as? Number)?.toInt() ?: return null
        fun s(k: String) = (c[k] as? String)?.takeIf { it.isNotBlank() }
        if (s("te") == null && s("tr") == null && s("tn") == null) return null
        return Anime(
            id, s("tr"), s("te"), s("tn"), s("cl"), s("cx"), s("cc"), s("b"), s("d"),
            (c["s"] as? Number)?.toInt() ?: 0, (c["e"] as? Number)?.toInt() ?: 0, s("f"), (c["y"] as? Number)?.toInt() ?: 0,
            (c["g"] as? List<*>)?.filterIsInstance<String>() ?: emptyList(), s("st"),
        )
    }

    private fun itemsOf(data: Map<String, Any?>?): List<Anime> =
        (data?.get("items") as? List<*>)?.mapNotNull { (it as? Map<*, *>)?.let(::cardToAnime) }.orEmpty()

    /** The main Home rows from the database. Emits at once from the phone's copy, then again whenever a row changes. */
    fun homeContent(): Flow<HomeContent?> = callbackFlow {
        val store = db()
        if (store == null) { trySend(null); close(); return@callbackFlow }
        val rows = ConcurrentHashMap<String, List<Anime>>()
        val regs = mainRows.map { (key, _) ->
            store.collection(SECTIONS).document(key).addSnapshotListener { snap, _ ->
                if (snap == null || !snap.exists()) return@addSnapshotListener
                stats.update { it.copy(reads = it.reads + 1) }
                rows[key] = itemsOf(snap.data)
                val trending = rows["trending"].orEmpty()
                if (trending.isEmpty()) return@addSnapshotListener
                val hero = trending.filter { it.heroUrl != null }.take(6)
                val sections = mainRows.mapNotNull { (k, meta) ->
                    rows[k]?.takeIf { it.isNotEmpty() }?.let { HomeSection(meta.first, it, meta.second) }
                }
                trySend(HomeContent(hero, sections, emptyMap()))
            }
        }
        awaitClose { regs.forEach { it.remove() } }
    }

    /** The extra genre rows, live. */
    fun moreSections(): Flow<List<HomeSection>> = callbackFlow {
        val store = db()
        if (store == null) { close(); return@callbackFlow }
        val rows = ConcurrentHashMap<String, List<Anime>>()
        val regs = moreRows.map { (key, _) ->
            store.collection(SECTIONS).document(key).addSnapshotListener { snap, _ ->
                if (snap == null || !snap.exists()) return@addSnapshotListener
                rows[key] = itemsOf(snap.data)
                trySend(moreRows.mapNotNull { (k, title) -> rows[k]?.takeIf { it.isNotEmpty() }?.let { HomeSection(title, it) } })
            }
        }
        awaitClose { regs.forEach { it.remove() } }
    }
}
