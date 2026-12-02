package com.biaruuu.kiro.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * The Senpai Tambayan Tagalog-dub library. Built from traffic captured with HTTP Toolkit:
 *  - the whole catalog is one REST call on the site's own public "SenapaiViews" table;
 *  - every anime page is static HTML where each episode is an <option> carrying its video addresses.
 * The catalog titles are matched to AniList once (and remembered), so the Home row, Search and the normal
 * details page all work for them; the player then asks [com.biaruuu.kiro.data.stream.SenpaiDubProvider] for the video.
 */
object SenpaiDub {
    const val SITE = "https://senpaitambayan.com"
    private const val REST = "https://vmkldvrxrbleqexadwdl.supabase.co/rest/v1/SenapaiViews"
    // The public read-only "anon" key the site itself ships in /js/supabaseClient.js.
    private const val ANON =
        "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6InZta2xkdnJ4cmJsZXFleGFkd2RsIiwicm9sZSI6ImFub24iLCJpYXQiOjE3Njk3ODEyMzIsImV4cCI6MjA4NTM1NzIzMn0.JW-qwVjmdyWWLexjZbHT4yfdelahzV34kK_lwW-g18g"
    const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/158.0.0.0 Safari/537.36"
    private const val INDEX_TTL = 2 * 60 * 60 * 1000L
    private const val PAGE_TTL = 30 * 60 * 1000L

    class Title(
        val name: String, val weblink: String, val views: Int, val image: String?,
        val genres: List<String>, val date: String?, val rating: Double?,
    ) {
        val slug: String get() = weblink.removeSuffix(".html")
    }

    class Episode(val number: Int, val title: String, val server1: String?, val server2: String?)

    class Page(
        val title: String, val description: String, val genres: List<String>, val released: String?,
        val episodeInfo: String?, val episodes: List<Episode>, val defaultServer: String,
    )

    /** One card per anime that has Tagalog-dubbed episodes and was matched to AniList, most watched first. */
    val shows = MutableStateFlow<List<Anime>>(emptyList())

    @Volatile private var ctx: Context? = null
    @Volatile private var catalogCache: List<Title>? = null
    @Volatile private var catalogAt = 0L
    private val byWeblink = ConcurrentHashMap<String, Anime>()      // weblink -> AniList anime
    private val pageCache = ConcurrentHashMap<String, Pair<Long, Page>>()
    @Volatile private var started = false

    private fun prefs() = ctx?.getSharedPreferences("senpai_dub", Context.MODE_PRIVATE)

    // ------------------------------------------------------------------ catalog

    private fun get(url: String, extra: Map<String, String> = emptyMap()): String {
        val b = Request.Builder().url(url).header("User-Agent", UA)
        extra.forEach { (k, v) -> b.header(k, v) }
        HttpClientProvider.get().newCall(b.build()).execute().use { r ->
            if (!r.isSuccessful) throw java.io.IOException("HTTP ${r.code}")
            return r.body?.string().orEmpty()
        }
    }

    private fun parseCatalog(json: String): List<Title> {
        val arr = JSONArray(json)
        val out = ArrayList<Title>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = o.optString("names").trim()
            val link = o.optString("weblink")
            if (name.isEmpty() || link.isEmpty()) continue
            val g = o.optJSONArray("genre")
            val genres = ArrayList<String>()
            if (g != null) for (k in 0 until g.length()) g.optString(k).trim().takeIf { it.isNotEmpty() }?.let { genres.add(it) }
            val img = o.optString("imagelink").takeIf { it.isNotEmpty() }
                ?.let { "$SITE/assets/images/" + android.net.Uri.encode(it) }
            out.add(Title(name, link, o.optInt("views"), img, genres, o.optString("datecreated").takeIf { it.isNotEmpty() }, o.optString("ratings").toDoubleOrNull()))
        }
        return out
    }

    /** The full catalog (one request, kept for 2 hours; the last good copy is used when the site is unreachable). Blocking. */
    fun catalog(force: Boolean = false): List<Title> {
        catalogCache?.let { if (!force && System.currentTimeMillis() - catalogAt < INDEX_TTL) return it }
        return try {
            val sel = java.net.URLEncoder.encode("names,views,weblink,imagelink,ratings,datecreated,genre", "UTF-8")
            val raw = get(
                "$REST?select=$sel",
                mapOf("apikey" to ANON, "Authorization" to "Bearer $ANON", "Accept-Profile" to "public", "Accept" to "application/json"),
            )
            val list = parseCatalog(raw)
            if (list.isNotEmpty()) {
                catalogCache = list; catalogAt = System.currentTimeMillis()
                prefs()?.edit()?.putString("catalog", raw)?.apply()
            }
            list
        } catch (e: Exception) {
            catalogCache ?: prefs()?.getString("catalog", null)?.let { runCatching { parseCatalog(it) }.getOrNull() } ?: emptyList()
        }
    }

    // ------------------------------------------------------------------ anime page

    private fun decode(s: String) = s.replace(Regex("&#(\\d+);")) { it.groupValues[1].toInt().toChar().toString() }
        .replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")

    private fun strip(html: String) = decode(html.replace(Regex("<[^>]*>"), " ").replace(Regex("\\s+"), " ")).trim()

    private fun httpUrl(v: String?): String? = v?.takeIf { it.startsWith("http://") || it.startsWith("https://") }

    internal fun parsePage(html: String): Page {
        val text = html.removePrefix("\uFEFF")
        val info = HashMap<String, String>()
        Regex("<div>\\s*<strong>([^<:]+):</strong>([\\s\\S]*?)</div>").findAll(text).forEach { info[it.groupValues[1].trim().lowercase()] = strip(it.groupValues[2]) }
        val select = Regex("<select[^>]*id=\"episode-select\"[^>]*>([\\s\\S]*?)</select>").find(text)?.groupValues?.get(1).orEmpty()
        val episodes = ArrayList<Episode>()
        Regex("<option\\b([^>]*)>([\\s\\S]*?)</option>").findAll(select).forEach { m ->
            val attrs = HashMap<String, String>()
            Regex("([\\w-]+)\\s*=\\s*\"([^\"]*)\"").findAll(m.groupValues[1]).forEach { attrs[it.groupValues[1].lowercase()] = decode(it.groupValues[2]) }
            val n = attrs["value"]?.toIntOrNull() ?: return@forEach
            episodes.add(Episode(n, strip(m.groupValues[2]).ifEmpty { "Episode $n" }, httpUrl(attrs["data-server1"]), httpUrl(attrs["data-server2"])))
        }
        return Page(
            title = strip(Regex("<h1[^>]*id=\"main-anime-title\"[^>]*>([\\s\\S]*?)</h1>").find(text)?.groupValues?.get(1).orEmpty()),
            description = strip(Regex("<div class=\"description\">([\\s\\S]*?)</div>").find(text)?.groupValues?.get(1).orEmpty()),
            genres = info["genre"]?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(),
            released = info["released"],
            episodeInfo = info["episodes"],
            episodes = episodes,
            defaultServer = Regex("let\\s+currentServer\\s*=\\s*['\"](server\\d)['\"]").find(text)?.groupValues?.get(1) ?: "server1",
        )
    }

    /** Details and the episode list for one title. Blocking. */
    fun page(weblink: String): Page? {
        val key = weblink.removeSuffix(".html")
        pageCache[key]?.let { if (System.currentTimeMillis() - it.first < PAGE_TTL) return it.second }
        return try {
            val p = parsePage(get("$SITE/anime/" + android.net.Uri.encode(key), mapOf("Accept" to "text/html,application/xhtml+xml")))
            if (p.episodes.isEmpty()) null else p.also { pageCache[key] = System.currentTimeMillis() to it }
        } catch (e: Exception) { null }
    }

    /** "mp4" / "hls" for a direct file, "embed" for a page that has to be shown in a web view. */
    fun kind(url: String): String {
        val path = try { java.net.URLDecoder.decode(java.net.URI(url).path.orEmpty(), "UTF-8") } catch (_: Exception) { return "embed" }
        return when {
            path.endsWith(".m3u8", true) -> "hls"
            Regex("(?i)\\.(mp4|m4v|webm|mkv|mov|mpd)$").containsMatchIn(path) -> "mp4"
            else -> "embed"
        }
    }

    /** Blogger "video.g" embeds carry their real video files (itag 22 = 720p, 18 = 360p) inside the page. Blocking. */
    fun bloggerFiles(embed: String): List<Pair<String, Int>> {
        if (!embed.contains("blogger.com/video.g")) return emptyList()
        return try {
            val html = get(embed, mapOf("Accept" to "text/html", "Referer" to "$SITE/"))
            val out = LinkedHashMap<String, Int>()
            Regex("(https://[\\w.-]+googlevideo\\.com/videoplayback\\?(?:(?!&quot;)[^\"\\s])+?)&quot;,\\[(\\d+)\\]").findAll(html).forEach { m ->
                val url = m.groupValues[1].replace("\\u003d", "=").replace("\\u0026", "&").replace("&amp;", "&")
                val h = when (m.groupValues[2].toInt()) { 37 -> 1080; 22 -> 720; 59 -> 480; 18 -> 360; else -> 0 }
                if (h > 0) out[url] = h
            }
            out.entries.map { it.key to it.value }.sortedByDescending { it.second }
        } catch (e: Exception) { emptyList() }
    }

    // ------------------------------------------------------------------ matching to AniList

    private fun norm(s: String?) = s.orEmpty().lowercase().replace(Regex("[^a-z0-9]"), "")

    private class Parsed(val base: String, val season: Int, val year: Int)

    private fun parseName(name: String): Parsed {
        var n = name.trim()
        var season = 1
        var year = 0
        Regex("(?i)\\s*(?:\\bS(\\d{1,2})|season\\s*(\\d{1,2}))\\s*$").find(n)?.let { m ->
            season = (m.groupValues[1].ifEmpty { m.groupValues[2] }).toInt(); n = n.removeRange(m.range).trim()
        }
        Regex("\\s*\\(?((?:19|20)\\d\\d)\\)?\\s*$").find(n)?.let { m -> year = m.groupValues[1].toInt(); n = n.removeRange(m.range).trim() }
        return Parsed(n, season, year)
    }

    private fun hasSeason(a: Anime, season: Int): Boolean {
        val ord = when (season) { 2 -> "2nd"; 3 -> "3rd"; else -> "${season}th" }
        val re = Regex("(?i)(season\\s*$season\\b|\\b$ord\\s+season|\\b$season$)")
        return listOfNotNull(a.titleEnglish, a.titleRomaji).any { re.containsMatchIn(it.trim()) }
    }

    private fun resolve(t: Title): Anime? {
        val p = parseName(t.name)
        val q = if (p.season > 1) "${p.base} season ${p.season}" else p.base
        val found = runBlocking(Dispatchers.IO) { AniListRepository.search(q, null, SortOrder.POPULARITY, 1) }.items
        val want = norm(p.base)
        if (want.length < 3) return null
        val ok = found.filter { a ->
            listOfNotNull(a.titleEnglish, a.titleRomaji).any { val x = norm(it); x.contains(want) || (x.length >= 5 && want.contains(x)) }
        }
        if (p.season > 1) return ok.firstOrNull { hasSeason(it, p.season) }
        if (p.year > 0) ok.firstOrNull { it.seasonYear == p.year }?.let { return it }
        // Season 1 / unnumbered: prefer an exact title, then the most popular match.
        return ok.firstOrNull { listOfNotNull(it.titleEnglish, it.titleRomaji).any { x -> norm(x) == want } } ?: ok.firstOrNull()
    }

    private fun rebuildShows() {
        val cat = catalogCache ?: return
        val seen = HashSet<Int>()
        shows.value = cat.sortedByDescending { it.views }.mapNotNull { t ->
            byWeblink[t.weblink]?.takeIf { seen.add(it.id) }
        }
    }

    private fun saveMap() {
        val o = JSONObject()
        byWeblink.forEach { (k, a) ->
            o.put(k, JSONObject().put("id", a.id).put("r", a.titleRomaji ?: "").put("e", a.titleEnglish ?: "")
                .put("c", a.posterUrl ?: "").put("n", a.episodes).put("y", a.seasonYear).put("f", a.format ?: ""))
        }
        prefs()?.edit()?.putString("map", o.toString())?.apply()
    }

    private fun loadMap() {
        val raw = prefs()?.getString("map", null) ?: return
        runCatching {
            val o = JSONObject(raw)
            o.keys().forEach { k ->
                val j = o.getJSONObject(k)
                val cover = j.optString("c").ifEmpty { null }
                byWeblink[k] = Anime(
                    j.getInt("id"), j.optString("r").ifEmpty { null }, j.optString("e").ifEmpty { null }, null,
                    cover, cover, null, null, null, 0, j.optInt("n"), j.optString("f").ifEmpty { null }, j.optInt("y"), emptyList(), null,
                )
            }
        }
    }

    /** Loads the catalog and, in the background, matches its titles to AniList (remembered between launches). Safe to call again. */
    fun start(context: Context) {
        ctx = context.applicationContext
        if (started) return
        started = true
        Thread {
            loadMap()
            val cat = catalog()
            rebuildShows()
            var tries = 0
            for (t in cat.sortedByDescending { it.views }) {
                if (byWeblink.containsKey(t.weblink)) continue
                try {
                    resolve(t)?.let { byWeblink[t.weblink] = it; rebuildShows(); saveMap() }
                    Thread.sleep(700) // AniList allows about 90 requests a minute
                } catch (e: Exception) {
                    if (++tries > 4) break
                    Thread.sleep(2500)
                }
            }
            rebuildShows()
            saveMap()
        }.apply { isDaemon = true; name = "senpai-match" }.start()
    }

    // ------------------------------------------------------------------ collecting the whole site

    class Collected(val entries: List<TagalogDub.Entry>, val rows: JSONArray, val skipped: Int)

    /**
     * Reads the whole site: every catalog title (matched to AniList) with every episode and every video address it lists.
     * [entries] is one playable link per episode in the admin panel's upload format; [rows] also keeps both servers.
     * Blocking: run it off the main thread. [progress] gets a line per title.
     */
    fun collectAll(context: Context, progress: (String) -> Unit): Collected {
        ctx = context.applicationContext
        loadMap()
        val cat = catalog(true).sortedByDescending { it.views }
        val seen = HashSet<String>()
        val entries = ArrayList<TagalogDub.Entry>()
        val rows = JSONArray()
        var skipped = 0
        cat.forEachIndexed { i, t ->
            progress("${i + 1}/${cat.size} · ${t.name.trim()}")
            val anime = byWeblink[t.weblink] ?: try {
                resolve(t)?.also { byWeblink[t.weblink] = it; saveMap(); Thread.sleep(700) }
            } catch (e: Exception) { null }
            val pg = page(t.weblink)
            if (pg == null) { skipped++; return@forEachIndexed }
            for (ep in pg.episodes) {
                val play = listOf(ep.server1, ep.server2).firstOrNull { it != null && kind(it) != "embed" }
                rows.put(JSONObject()
                    .put("site", t.name.trim()).put("page", "$SITE/anime/${t.slug}").put("anilistId", anime?.id ?: JSONObject.NULL)
                    .put("episode", ep.number).put("server1", ep.server1 ?: JSONObject.NULL).put("server2", ep.server2 ?: JSONObject.NULL))
                if (anime != null && play != null && seen.add("${anime.id}_${ep.number}")) {
                    entries.add(TagalogDub.Entry("", anime.id, anime.displayTitle, anime.posterUrl.orEmpty(), ep.number, play, 0, "$SITE/", 0L))
                }
            }
            if (anime == null) skipped++
        }
        return Collected(entries, rows, skipped)
    }

    /** The upload file: a JSON list the admin panel can take back in ("anilistId","title","poster","episode","url","quality","referer"). */
    fun toUploadJson(entries: List<TagalogDub.Entry>): String {
        val a = JSONArray()
        entries.forEach { e ->
            a.put(JSONObject().put("anilistId", e.anilistId).put("title", e.title).put("poster", e.poster).put("episode", e.episode)
                .put("url", e.url).put("quality", e.quality).put("referer", e.referer))
        }
        return a.toString(1)
    }

    /** Reads an upload file (see [toUploadJson]) back into episodes; lines that are not valid are dropped. */
    fun parseUploadJson(text: String): List<TagalogDub.Entry> {
        val a = JSONArray(text.trim().removePrefix("\uFEFF"))
        val out = LinkedHashMap<String, TagalogDub.Entry>()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            val id = o.optInt("anilistId"); val ep = o.optInt("episode"); val url = o.optString("url")
            if (id <= 0 || ep <= 0 || !url.startsWith("http")) continue
            out["${id}_$ep"] = TagalogDub.Entry("", id, o.optString("title"), o.optString("poster"), ep, url, o.optInt("quality"), o.optString("referer"), 0L)
        }
        return out.values.toList()
    }

    // ------------------------------------------------------------------ lookups

    /** Catalog entries for an AniList anime: the matched ones first, then same-title entries as a fallback. Blocking (may load the catalog). */
    fun weblinksFor(animeId: Int, titles: List<String>): List<String> {
        val cat = catalog()
        val exact = cat.filter { byWeblink[it.weblink]?.id == animeId }.map { it.weblink }
        if (exact.isNotEmpty()) return exact
        val wanted = titles.map { norm(it) }.filter { it.length >= 4 }
        if (wanted.isEmpty()) return emptyList()
        return cat.filter { t ->
            val p = parseName(t.name)
            val n = norm(p.base)
            p.season == 1 && n.isNotEmpty() && wanted.any { it == n }
        }.map { it.weblink }
    }

    /** Titles of the Tagalog-dub library matching a typed search, for the Search screen. */
    fun search(query: String): List<Anime> {
        val q = norm(query)
        if (q.length < 2) return emptyList()
        val cat = catalogCache ?: return emptyList()
        val seen = HashSet<Int>()
        return cat.filter { norm(it.name).contains(q) }.sortedByDescending { it.views }
            .mapNotNull { byWeblink[it.weblink]?.takeIf { a -> seen.add(a.id) } }
    }
}
