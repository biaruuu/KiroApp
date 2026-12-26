package com.biaruuu.kiro.data

import android.content.Context
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Kiro's own anime catalog in Supabase (tables `catalog`, `catalog_sections`, `catalog_meta`).
 *
 * Public anime facts and TMDB artwork links (the title logo), never stream links, nothing about users.
 * Phones only READ it: the key below is Supabase's publishable key, which is meant to ship inside apps, and
 * Row Level Security gives it no write access. A scheduled job (tools/catalog-sync) does all the writing.
 * The phone's saved copy is shown first, then the database, and the Home rows change live (Supabase Realtime).
 */
object Catalog {
    internal const val URL = "https://zfbkthxyvpqyckredjbo.supabase.co"
    internal const val KEY = "sb_publishable_x8ijQVNksToPhSpIKrfxng_0uOPONFS"
    private const val RETRY_MISSING_MS = 5 * 60_000L
    private const val RECHECK_MS = 5 * 60_000L
    private const val MAX_SAVED_LOGOS = 1500

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).build()
    private val socketHttp = OkHttpClient.Builder().pingInterval(30, TimeUnit.SECONDS).readTimeout(0, TimeUnit.SECONDS).build()

    /** Where this session's card data came from, for the admin Diagnostics card. */
    data class Stats(val phone: Int = 0, val database: Int = 0, val requests: Int = 0)
    val stats = MutableStateFlow(Stats())

    private var dir: File? = null
    private val metas = ConcurrentHashMap<Int, TmdbMeta>()
    private val missingAt = ConcurrentHashMap<Int, Long>()

    /** Called once from the Application: loads the logos this phone already knows. */
    @JvmStatic
    fun init(context: Context) {
        val folder = context.applicationContext.filesDir
        dir = folder
        scope.launch {
            try {
                val saved = JSONObject(File(folder, "catalog_logos.json").readText())
                for (k in saved.keys()) {
                    val id = k.toIntOrNull() ?: continue
                    metas.putIfAbsent(id, metaOf(saved.getJSONObject(k)))
                }
                stats.update { it.copy(phone = it.phone + saved.length()) }
            } catch (_: Exception) { }
        }
    }

    private fun get(path: String): String? = try {
        stats.update { it.copy(requests = it.requests + 1) }
        http.newCall(Request.Builder().url("$URL/rest/v1/$path").header("apikey", KEY).build()).execute().use {
            if (it.isSuccessful) it.body?.string() else null
        }
    } catch (_: Exception) { null }

    // ---- title logo, score, age rating -------------------------------------------------------------------

    private fun JSONObject.text(k: String): String? = if (isNull(k)) null else optString(k).takeIf { it.isNotBlank() }

    private fun metaOf(o: JSONObject) = TmdbMeta(
        o.text("logo_url"), o.optDouble("rating", 0.0), o.text("certification"),
        o.text("poster_url"), o.text("card_poster_url"), o.text("textless_card_url"),
    )

    private val pending = HashMap<Int, CompletableDeferred<TmdbMeta?>>()
    private var draining = false

    /** Cards asking at the same moment are answered by one request. */
    private fun request(id: Int): CompletableDeferred<TmdbMeta?> = synchronized(pending) {
        val d = pending.getOrPut(id) { CompletableDeferred() }
        if (!draining) { draining = true; scope.launch { delay(40); drain() } }
        d
    }

    private fun drain() {
        val batch = synchronized(pending) { val copy = HashMap(pending); pending.clear(); draining = false; copy }
        for (chunk in batch.keys.chunked(60)) {
            val body = get(
                "catalog?select=id,logo_url,rating,certification,poster_url,card_poster_url,textless_card_url" +
                    "&tmdb_has_logo=is.true&id=in.(${chunk.joinToString(",")})",
            )
            try {
                val rows = body?.let { JSONArray(it) }
                for (i in 0 until (rows?.length() ?: 0)) {
                    val row = rows!!.getJSONObject(i)
                    val id = row.getInt("id")
                    metas[id] = metaOf(row)
                    stats.update { it.copy(database = it.database + 1) }
                }
            } catch (_: Exception) { }
            val now = System.currentTimeMillis()
            for (id in chunk) {
                val found = metas[id]
                if (found == null) missingAt[id] = now
                batch[id]?.complete(found)
            }
        }
        saveLogos()
    }

    private fun saveLogos() {
        val folder = dir ?: return
        try {
            val out = JSONObject()
            metas.entries.take(MAX_SAVED_LOGOS).forEach { (id, m) ->
                out.put(
                    id.toString(),
                    JSONObject().put("logo_url", m.logoUrl ?: "").put("rating", m.rating).put("certification", m.certification ?: "")
                        .put("poster_url", m.posterUrl ?: "").put("card_poster_url", m.cardPosterUrl ?: "")
                        .put("textless_card_url", m.textlessCardUrl ?: ""),
                )
            }
            File(folder, "catalog_logos.json").writeText(out.toString())
        } catch (_: Exception) { }
    }

    /** Already-known title logo / score / age rating, or null. Safe to call while drawing. */
    @JvmStatic
    fun cachedMeta(animeId: Int): TmdbMeta? = metas[animeId]

    /** The title logo saved in the database, or null (ask TMDB then). Waits at most 1.5 s. */
    suspend fun metaFor(animeId: Int): TmdbMeta? {
        metas[animeId]?.let { return it }
        val missed = missingAt[animeId]
        if (missed != null && System.currentTimeMillis() - missed < RETRY_MISSING_MS) return null
        return withTimeoutOrNull(1_500L) { request(animeId).await() }
    }

    /** The sync job's last run, for the admin card. Null when it cannot be read. */
    fun syncStatus(): JSONObject? = get("catalog_meta?key=eq.sync")?.let {
        try { JSONArray(it).optJSONObject(0) ?: JSONObject() } catch (_: Exception) { null }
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

    private fun cardToAnime(c: JSONObject): Anime? {
        val id = c.optInt("id")
        if (id <= 0 || (c.text("te") == null && c.text("tr") == null && c.text("tn") == null)) return null
        val genres = c.optJSONArray("g")?.let { a -> List(a.length()) { a.optString(it) } } ?: emptyList()
        return Anime(
            id, c.text("tr"), c.text("te"), c.text("tn"), c.text("cl"), c.text("cx"), c.text("cc"), c.text("b"), c.text("d"),
            c.optInt("s"), c.optInt("e"), c.text("f"), c.optInt("y"), genres, c.text("st"),
        )
    }

    /**
     * Titles for these ids from Kiro's database, so lists don't have to ask for them elsewhere.
     * Blocking; ids it does not have (or when it can't be read) are simply left out.
     */
    fun byIds(ids: List<Int>): Map<Int, Anime> {
        val out = HashMap<Int, Anime>()
        for (chunk in ids.distinct().chunked(60)) {
            val body = get(
                "catalog?select=id,title_romaji,title_english,title_native,cover_large,cover_extra_large,cover_color," +
                    "banner_image,description,average_score,episodes,format,season_year,genres,status" +
                    "&id=in.(${chunk.joinToString(",")})",
            ) ?: continue
            try {
                val rows = JSONArray(body)
                for (i in 0 until rows.length()) {
                    val r = rows.getJSONObject(i)
                    val g = r.optJSONArray("genres")
                    val genres = if (g == null) emptyList() else List(g.length()) { g.optString(it) }
                    if ("Hentai" in genres) continue
                    val anime = Anime(
                        r.getInt("id"), r.text("title_romaji"), r.text("title_english"), r.text("title_native"),
                        r.text("cover_large"), r.text("cover_extra_large"), r.text("cover_color"), r.text("banner_image"),
                        r.text("description"), r.optInt("average_score"), r.optInt("episodes"), r.text("format"),
                        r.optInt("season_year"), genres, r.text("status"),
                    )
                    if (r.text("title_romaji") != null || r.text("title_english") != null) out[anime.id] = anime
                }
            } catch (_: Exception) { }
        }
        return out
    }

    private fun parseItems(items: JSONArray?): List<Anime> =
        if (items == null) emptyList() else (0 until items.length()).mapNotNull { items.optJSONObject(it)?.let(::cardToAnime) }

    /** Saved rows on the phone: { key: { at: updated_at, items: [...] } }. */
    private fun readSaved(): JSONObject = try {
        JSONObject(File(dir!!, "catalog_rows.json").readText())
    } catch (_: Exception) { JSONObject() }

    private fun rowsOf(saved: JSONObject): Map<String, List<Anime>> =
        saved.keys().asSequence().associateWith { parseItems(saved.optJSONObject(it)?.optJSONArray("items")) }

    /** Downloads only the rows whose date changed. Returns true when something did. */
    private fun refreshRows(saved: JSONObject): Boolean {
        val dates = get("catalog_sections?select=key,updated_at")?.let { JSONArray(it) } ?: return false
        val changed = (0 until dates.length()).map { dates.getJSONObject(it) }
            .filter { saved.optJSONObject(it.getString("key"))?.optString("at") != it.getString("updated_at") }
            .map { it.getString("key") }
        if (changed.isEmpty()) return false
        val rows = get("catalog_sections?select=key,updated_at,items&key=in.(${changed.joinToString(",")})")?.let { JSONArray(it) } ?: return false
        for (i in 0 until rows.length()) {
            val r = rows.getJSONObject(i)
            saved.put(r.getString("key"), JSONObject().put("at", r.getString("updated_at")).put("items", r.getJSONArray("items")))
        }
        dir?.let { try { File(it, "catalog_rows.json").writeText(saved.toString()) } catch (_: Exception) { } }
        return rows.length() > 0
    }

    /** Listens for row changes (Supabase Realtime, Phoenix protocol) and calls [onChange]. */
    private fun listen(onChange: () -> Unit, onClosed: () -> Unit): WebSocket {
        val request = Request.Builder().url("$URL/realtime/v1/websocket?apikey=$KEY&vsn=1.0.0").build()
        return socketHttp.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val change = JSONObject().put("event", "*").put("schema", "public").put("table", "catalog_sections")
                val config = JSONObject().put("postgres_changes", JSONArray().put(change))
                webSocket.send(
                    JSONObject().put("topic", "realtime:kiro-catalog").put("event", "phx_join")
                        .put("payload", JSONObject().put("config", config)).put("ref", "1").put("join_ref", "1").toString(),
                )
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                if (text.contains("\"event\":\"postgres_changes\"")) onChange()
            }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null); onClosed() }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = onClosed()
        })
    }

    private val liveRows: Flow<Map<String, List<Anime>>> = callbackFlow {
        val saved = readSaved()
        if (saved.length() > 0) trySend(rowsOf(saved))
        val wake = Channel<Unit>(Channel.CONFLATED)
        var socket: WebSocket? = null
        var closed = true
        var beat = 2
        val worker = launch {
            var lastCheck = 0L
            var due = true
            while (isActive) {
                if (due || System.currentTimeMillis() - lastCheck >= RECHECK_MS) {
                    lastCheck = System.currentTimeMillis()
                    try { if (refreshRows(saved)) trySend(rowsOf(saved)) } catch (_: Exception) { }
                }
                if (closed) {
                    closed = false
                    socket?.cancel()
                    socket = listen(onChange = { wake.trySend(Unit) }, onClosed = { closed = true })
                } else {
                    socket?.send(
                        JSONObject().put("topic", "phoenix").put("event", "heartbeat")
                            .put("payload", JSONObject()).put("ref", (beat++).toString()).toString(),
                    )
                }
                // Sleep until the next heartbeat, or wake early when a row changed.
                due = withTimeoutOrNull(25_000L) { wake.receive() } != null
                if (due) delay(1_500L) // the job writes several rows together
            }
        }
        awaitClose { worker.cancel(); socket?.close(1000, null) }
    }.shareIn(scope, SharingStarted.WhileSubscribed(5_000L), replay = 1)

    /** The main Home rows. Emits at once from the phone's copy, then again whenever a row changes. */
    fun homeContent(): Flow<HomeContent?> = liveRows.mapNotNull { rows ->
        val trending = rows["trending"].orEmpty()
        if (trending.isEmpty()) return@mapNotNull null
        val sections = mainRows.mapNotNull { (key, meta) ->
            rows[key]?.takeIf { it.isNotEmpty() }?.let { HomeSection(meta.first, it, meta.second) }
        }
        HomeContent(trending.filter { it.heroUrl != null }.take(6), sections, emptyMap())
    }

    /** The extra genre rows. */
    fun moreSections(): Flow<List<HomeSection>> = liveRows
        .map { rows -> moreRows.mapNotNull { (key, title) -> rows[key]?.takeIf { it.isNotEmpty() }?.let { HomeSection(title, it) } } }
        .filter { it.isNotEmpty() }
}
