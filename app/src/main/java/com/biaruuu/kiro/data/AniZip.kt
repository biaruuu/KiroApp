package com.biaruuu.kiro.data

import android.content.Context
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/**
 * Episode lists from ani.zip (names, pictures, air dates) and English dub availability from MyDubList.
 * ani.zip knows nothing about subtitles or dubs, so the counts are:
 *  - sub: episodes that have aired in Japan (an estimate of what has English captions);
 *  - dub: all of them when MyDubList lists a finished show as fully dubbed, none when it doesn't list it,
 *    and unknown for partial dubs and shows still airing (AnimeSchedule or a stream check decides those).
 * When ani.zip can't answer, callers fall back to what they used before.
 */
object AniZip {
    private const val DAY = 86_400L
    private const val SETTLED_DAYS = 90L
    /** How old an answer may get before it is asked again. */
    const val DUBS_FRESH_MS = 6 * 3_600_000L
    private const val AIRING_FRESH_MS = 30 * 60_000L
    private const val SETTLED_FRESH_MS = 7 * DAY * 1000
    private const val LOOK_AGAIN_MS = 10 * 60_000L
    private const val DUBS = "https://raw.githubusercontent.com/Joelis57/MyDubList/main/dubs/"

    data class Episode(
        val number: Int, val title: String?, val image: String?, val minutes: Int, val airedAt: Long, val overview: String?,
    )

    data class Show(val id: Int, val malId: Int, val total: Int, val episodes: List<Episode>) {
        /** The newest episode that has aired; 0 when no air date is known. */
        fun aired(now: Long): Int = episodes.filter { it.airedAt in 1..now }.maxOfOrNull { it.number } ?: 0

        /** Every listed episode has aired, the last one long enough ago that a dub has caught up if it ever will. */
        fun settled(now: Long): Boolean {
            val last = episodes.maxByOrNull { it.number } ?: return false
            return aired(now) >= maxOf(total, last.number) && last.airedAt in 1..(now - SETTLED_DAYS * DAY)
        }

        fun info(): List<EpisodeInfo> = episodes.map {
            val date = it.airedAt.takeIf { at -> at > 0 }?.let { at ->
                java.time.Instant.ofEpochSecond(at).atZone(java.time.ZoneOffset.UTC).toLocalDate().toString().replace('-', '.')
            }
            EpisodeInfo(it.number, it.title, it.image, it.minutes, date, it.overview)
        }
    }

    enum class Dub { ALL, SOME, NONE }

    class DubList(private val full: Set<Int>, private val partial: Set<Int>) {
        fun of(malId: Int): Dub = when (malId) {
            in partial -> Dub.SOME
            in full -> Dub.ALL
            else -> Dub.NONE
        }
    }

    private val shows = ConcurrentHashMap<Int, Show>()
    private val dubs = ConcurrentHashMap<Int, Dub>()
    private val loadedAt = ConcurrentHashMap<Int, Long>()
    private val wanted = ConcurrentHashMap<Int, Long>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gate = Semaphore(3)
    private val dubLock = Mutex()
    private var dubList: DubList? = null
    private var dubListAt = 0L
    private var dubRetryAt = 0L
    @Volatile private var dir: File? = null

    fun warm(context: Context) {
        dir = File(context.applicationContext.cacheDir, "anizip").apply { mkdirs() }
    }

    fun aired(id: Int): Int = shows[id]?.aired(now()) ?: 0

    /** Dubbed episodes when certain: all aired ones, or 0 for a show with no English dub. Null when unsure. */
    fun dubbed(id: Int): Int? {
        val show = shows[id]?.takeIf { it.settled(now()) } ?: return null
        return when (dubs[id]) {
            Dub.ALL -> show.aired(now())
            Dub.NONE -> 0
            else -> null
        }
    }

    /** Looks a title up in the background, at most every ten minutes, then calls [done]. */
    fun want(id: Int, done: () -> Unit) {
        val now = System.currentTimeMillis()
        if (id <= 0 || dir == null || now - (wanted[id] ?: 0L) < LOOK_AGAIN_MS) return
        wanted[id] = now
        scope.launch {
            if (load(id) == null) wanted.remove(id) else done()
        }
    }

    /** The show from memory, disk or ani.zip; null when it can't be had. Never throws for a network problem. */
    suspend fun load(id: Int): Show? = withContext(Dispatchers.IO) {
        if (id <= 0) return@withContext null
        fun current() = shows[id]?.takeIf {
            System.currentTimeMillis() - (loadedAt[id] ?: 0L) < (if (it.settled(now())) SETTLED_FRESH_MS else AIRING_FRESH_MS)
        }
        val show = current() ?: gate.withPermit {
            current() ?: fetch(id)?.also { shows[id] = it; loadedAt[id] = System.currentTimeMillis() }
        } ?: return@withContext null
        if (show.malId > 0) dubList()?.let { dubs[id] = it.of(show.malId) }
        show
    }

    private fun fetch(id: Int): Show? {
        val file = dir?.let { File(it, "$id.json") }
        val saved = try {
            file?.takeIf { it.isFile }?.let { read(JSONObject(it.readText())) }
        } catch (_: Exception) {
            null
        }
        val age = System.currentTimeMillis() - (file?.lastModified() ?: 0L)
        if (saved != null && age < (if (saved.settled(now())) SETTLED_FRESH_MS else AIRING_FRESH_MS)) return saved
        return try {
            val show = parse(id, JSONObject(get("https://api.ani.zip/mappings?anilist_id=$id")))
            if (show.episodes.isEmpty()) return saved
            file?.writeText(write(show).toString())
            show
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            saved
        }
    }

    internal suspend fun dubList(): DubList? = dubLock.withLock {
        dubList?.takeIf { System.currentTimeMillis() - dubListAt < DUBS_FRESH_MS }?.let { return it }
        if (System.currentTimeMillis() < dubRetryAt) return dubList
        val files = listOf("confidence/normal/dubbed_english.json" to "dubs.json", "counts/dubbed_english.json" to "dub_counts.json")
        val texts = files.map { (path, name) ->
            val file = dir?.let { File(it, name) }
            val fresh = file != null && file.isFile && System.currentTimeMillis() - file.lastModified() < DUBS_FRESH_MS
            val saved = file?.takeIf { it.isFile }?.readText()
            if (fresh) saved else try {
                get(DUBS + path).also { file?.writeText(it) }
            } catch (_: java.io.IOException) {
                saved
            }
        }
        val list = try {
            texts[0]?.let { full -> texts[1]?.let { counts -> parseDubs(full, counts) } }
        } catch (_: org.json.JSONException) {
            null
        }
        if (list == null) {
            dubRetryAt = System.currentTimeMillis() + 60_000L
        } else {
            dubList = list
            dubListAt = System.currentTimeMillis()
        }
        dubList
    }

    private fun get(url: String): String =
        HttpClientProvider.get().newCall(Request.Builder().url(url).header("Accept", "application/json").build()).execute().use {
            if (!it.isSuccessful) throw java.io.IOException("HTTP ${it.code}")
            it.body?.string().orEmpty()
        }

    private fun now() = System.currentTimeMillis() / 1000

    fun parseDubs(dubbed: String, counts: String): DubList {
        fun ids(a: JSONArray?) = HashSet<Int>().also { out -> for (i in 0 until (a?.length() ?: 0)) out.add(a!!.getInt(i)) }
        val full = ids(JSONObject(dubbed).getJSONArray("dubbed"))
        return DubList(full, ids(JSONObject(counts).optJSONArray("partial")))
    }

    /** ani.zip's answer. Keys such as "S1" are specials and are left out. */
    fun parse(id: Int, json: JSONObject): Show {
        fun text(o: JSONObject?, key: String) = o?.takeIf { !it.isNull(key) }?.optString(key)?.trim()?.takeIf { it.isNotEmpty() }
        val list = ArrayList<Episode>()
        val all = json.optJSONObject("episodes")
        for (key in all?.keys() ?: emptyList<String>().iterator()) {
            val number = key.toIntOrNull()?.takeIf { it > 0 } ?: continue
            val e = all!!.optJSONObject(key) ?: continue
            val titles = e.optJSONObject("title")
            val title = (text(titles, "en") ?: text(titles, "x-jat"))
                ?.takeUnless { it.matches(Regex("(?i)episode\\s*\\d+")) }
            val at = text(e, "airDateUtc")?.let { runCatching { java.time.OffsetDateTime.parse(it).toEpochSecond() }.getOrNull() }
                ?: (text(e, "airdate") ?: text(e, "airDate"))?.let {
                    runCatching { java.time.LocalDate.parse(it).atStartOfDay(java.time.ZoneOffset.UTC).toEpochSecond() }.getOrNull()
                }
            list.add(
                Episode(
                    number, title, text(e, "image"), e.optInt("runtime", e.optInt("length", 0)), at ?: 0L,
                    text(e, "overview") ?: text(e, "summary"),
                ),
            )
        }
        list.sortBy { it.number }
        val mal = json.optJSONObject("mappings")?.optInt("mal_id", 0) ?: 0
        return Show(id, mal, json.optInt("episodeCount", 0), list)
    }

    // Only what the app uses is kept: ani.zip's full answer can be over a megabyte.
    private fun write(show: Show): JSONObject = JSONObject().put("id", show.id).put("mal", show.malId).put("total", show.total)
        .put(
            "episodes",
            JSONArray().also { a ->
                for (e in show.episodes) a.put(JSONArray(listOf(e.number, e.title ?: "", e.image ?: "", e.minutes, e.airedAt, e.overview ?: "")))
            },
        )

    private fun read(json: JSONObject): Show {
        val a = json.getJSONArray("episodes")
        val list = (0 until a.length()).map { i ->
            val e = a.getJSONArray(i)
            Episode(
                e.getInt(0), e.getString(1).ifEmpty { null }, e.getString(2).ifEmpty { null }, e.getInt(3), e.getLong(4),
                e.getString(5).ifEmpty { null },
            )
        }
        return Show(json.getInt("id"), json.getInt("mal"), json.getInt("total"), list)
    }
}
