package com.biaruuu.kiro.data

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Extra AniList calls (blocking: run them off the main thread): the weekly airing schedule, which
 * episodes of given anime aired in a time window (for alerts) and "people also liked" lists.
 */
object AniListExtra {
    private const val ENDPOINT = "https://graphql.anilist.co"
    private const val MEDIA =
        "id isAdult title{romaji english native} coverImage{extraLarge large color} bannerImage description " +
            "averageScore episodes format seasonYear genres status"

    /** One episode airing at [airingAt] (epoch seconds). */
    class Airing(val anime: Anime, val episode: Int, val airingAt: Long)

    private const val STALE_MS = 7L * 24 * 60 * 60 * 1000L

    /** Every call goes through [AniListGate]; when AniList is busy the last saved answer is used. */
    private fun post(
        query: String,
        vars: JSONObject,
        priority: AniListGate.Priority = AniListGate.Priority.USER,
    ): JSONObject? {
        val payload = JSONObject().put("query", query).put("variables", vars).toString()
        val key = ApiDiskCache.key(payload)
        return try {
            val reply = AniListGate.post(payload, "extra", priority)
            if (reply.code !in 200..299) null
            else {
                ApiDiskCache.put(key, reply.body)
                JSONObject(reply.body).optJSONObject("data")
            }
        } catch (e: java.io.IOException) {
            val stale = ApiDiskCache.get(key, STALE_MS) ?: return null
            try {
                JSONObject(stale).optJSONObject("data")?.also {
                    if (e is AniListGate.RateLimitedException) AniListGate.noteStaleUsed()
                }
            } catch (_: Exception) {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    /** MyAnimeList ids for up to 50 AniList ids; null when AniList can't be asked right now. */
    fun malIds(ids: List<Int>): Map<Int, Int>? {
        val q = "query(\$i:[Int]){Page(perPage:50){media(id_in:\$i){id idMal}}}"
        val data = post(q, JSONObject().put("i", JSONArray(ids)), AniListGate.Priority.BACKGROUND) ?: return null
        val media = data.optJSONObject("Page")?.optJSONArray("media") ?: return null
        return (0 until media.length()).mapNotNull { media.optJSONObject(it) }
            .associate { it.optInt("id") to (if (it.isNull("idMal")) 0 else it.optInt("idMal")) }
    }

    private fun str(o: JSONObject?, k: String): String? = if (o == null || o.isNull(k)) null else o.optString(k)

    fun parse(o: JSONObject): Anime {
        val t = o.optJSONObject("title")
        val c = o.optJSONObject("coverImage")
        val g = o.optJSONArray("genres")
        val genres = if (g == null) emptyList() else (0 until g.length()).map { g.optString(it) }.filter { it.isNotEmpty() }
        return Anime(
            o.optInt("id"), str(t, "romaji"), str(t, "english"), str(t, "native"),
            str(c, "large"), str(c, "extraLarge"), str(c, "color"), str(o, "bannerImage"),
            str(o, "description"), o.optInt("averageScore"), o.optInt("episodes"), str(o, "format"),
            o.optInt("seasonYear"), genres, str(o, "status"),
        ).also { AnimeCache.put(it) }
    }

    private fun airings(arr: JSONArray?): List<Airing> {
        if (arr == null) return emptyList()
        val out = ArrayList<Airing>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val m = o.optJSONObject("media") ?: continue
            if (m.optBoolean("isAdult")) continue
            out.add(Airing(parse(m), o.optInt("episode"), o.optLong("airingAt")))
        }
        return out
    }

    private val scheduleCache = ConcurrentHashMap<Long, Pair<Long, List<Airing>>>()

    fun lastSchedule(startSec:Long,endSec:Long) = scheduleCache[startSec / 3600 * 100000 + endSec / 3600]?.second

    /** Everything airing between [startSec] and [endSec], earliest first; null if AniList can't be reached. */
    fun schedule(startSec: Long, endSec: Long): List<Airing>? {
        val key = startSec / 3600 * 100000 + endSec / 3600
        scheduleCache[key]?.let { if (System.currentTimeMillis() - it.first < 10 * 60_000L) return it.second }
        val q = "query(\$s:Int,\$e:Int,\$p:Int){Page(page:\$p,perPage:50){pageInfo{hasNextPage} " +
            "airingSchedules(airingAt_greater:\$s,airingAt_lesser:\$e,sort:TIME){episode airingAt media{$MEDIA}}}}"
        val all = ArrayList<Airing>()
        var page = 1
        while (page <= 8) {
            val data = post(q, JSONObject().put("s", startSec - 1).put("e", endSec).put("p", page))?.optJSONObject("Page")
                ?: return if (all.isEmpty()) null else all.sortedBy { it.airingAt }
            all.addAll(airings(data.optJSONArray("airingSchedules")))
            if (!(data.optJSONObject("pageInfo")?.optBoolean("hasNextPage") ?: false)) break
            page++
        }
        val sorted = all.sortedBy { it.airingAt }
        scheduleCache[key] = System.currentTimeMillis() to sorted
        return sorted
    }

    /** Episodes of the given anime that aired in the window, or null if AniList can't be reached. */
    /** AniList format ("MOVIE" or "SERIES") and last-updated time (ms) for each id; null when offline. */
    private val metaTried = ConcurrentHashMap.newKeySet<Int>()

    fun meta(allIds: List<Int>): Map<Int, Pair<String, Long>>? {
        // Ask once per session: ids AniList has no format for would otherwise be re-asked on every list change.
        val ids = allIds.filter { metaTried.add(it) }
        if (ids.isEmpty()) return emptyMap()
        val out = HashMap<Int, Pair<String, Long>>()
        val q = "query(\$ids:[Int]){Page(perPage:50){media(id_in:\$ids,type:ANIME){id format updatedAt}}}"
        for (chunk in ids.chunked(50)) {
            val page = post(q, JSONObject().put("ids", JSONArray(chunk)), AniListGate.Priority.BACKGROUND)?.optJSONObject("Page")
                ?: run { metaTried.removeAll(ids.toSet()); return null }
            val arr = page.optJSONArray("media") ?: continue
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val f = str(o, "format").orEmpty()
                out[o.optInt("id")] = (if (f.equals("MOVIE", true)) "MOVIE" else if (f.isEmpty()) "SERIES" else "SERIES") to o.optLong("updatedAt") * 1000L
            }
        }
        return out
    }

    private val titles = ConcurrentHashMap<Int, Anime>()

    /** These titles, in the order asked for: Kiro's database first, AniList only for the ones it lacks. */
    fun byIds(ids: List<Int>): List<Anime> {
        if (ids.isEmpty()) return emptyList()
        val q = "query(\$ids:[Int]){Page(perPage:50){media(id_in:\$ids,type:ANIME){$MEDIA}}}"
        val found = HashMap<Int, Anime>()
        for (id in ids) titles[id]?.let { found[id] = it }
        Catalog.byIds(ids.filter { it !in found }).forEach { (id, anime) ->
            found[id] = anime
            titles[id] = anime
            AnimeCache.put(anime)
        }
        for (chunk in ids.distinct().filter { it !in found }.sorted().chunked(50)) {
            val arr = post(q, JSONObject().put("ids", JSONArray(chunk)), AniListGate.Priority.BACKGROUND)
                ?.optJSONObject("Page")?.optJSONArray("media") ?: continue
            for (i in 0 until arr.length()) {
                val m = arr.optJSONObject(i) ?: continue
                if (!m.optBoolean("isAdult")) parse(m).let { found[it.id] = it; titles[it.id] = it }
            }
        }
        return ids.mapNotNull { found[it] }
    }

    fun aired(ids: List<Int>, fromSec: Long, toSec: Long): List<Airing>? {
        val out = ArrayList<Airing>()
        val q = "query(\$ids:[Int],\$s:Int,\$e:Int){Page(perPage:50){airingSchedules(mediaId_in:\$ids,airingAt_greater:\$s," +
            "airingAt_lesser:\$e,sort:TIME){episode airingAt media{$MEDIA}}}}"
        for (chunk in ids.chunked(40)) {
            val data = post(q, JSONObject().put("ids", JSONArray(chunk)).put("s", fromSec).put("e", toSec), AniListGate.Priority.BACKGROUND)?.optJSONObject("Page")
                ?: return null
            out.addAll(airings(data.optJSONArray("airingSchedules")))
        }
        return out
    }

    private val recCache = ConcurrentHashMap<Int, Pair<Long, List<Anime>>>()

    /** Anime people who liked [id] also liked, best first; empty if none or offline. */
    fun recommendations(id: Int): List<Anime> {
        recCache[id]?.let { if (System.currentTimeMillis() - it.first < 30 * 60_000L) return it.second }
        val q = "query(\$id:Int){Media(id:\$id){recommendations(sort:RATING_DESC,perPage:16){nodes{rating mediaRecommendation{$MEDIA}}}}}"
        val nodes = post(q, JSONObject().put("id", id), AniListGate.Priority.BACKGROUND)?.optJSONObject("Media")?.optJSONObject("recommendations")?.optJSONArray("nodes")
            ?: return emptyList()
        val out = ArrayList<Anime>()
        for (i in 0 until nodes.length()) {
            val m = nodes.optJSONObject(i)?.optJSONObject("mediaRecommendation") ?: continue
            if (m.optBoolean("isAdult")) continue
            out.add(parse(m))
        }
        recCache[id] = System.currentTimeMillis() to out
        return out
    }
}
