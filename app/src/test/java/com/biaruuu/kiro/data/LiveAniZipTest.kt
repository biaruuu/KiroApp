package com.biaruuu.kiro.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.HttpURLConnection
import java.net.URL

/** Asks the real ani.zip and MyDubList. Only runs with LIVE_ANIZIP=1 (the "Anime data test" workflow). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class LiveAniZipTest {
    private fun get(url: String, key: String? = null): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 20_000
        c.readTimeout = 40_000
        key?.let { c.setRequestProperty("apikey", it) }
        return c.inputStream.bufferedReader().use { it.readText() }
    }

    private fun show(id: Int) = AniZip.parse(id, JSONObject(get("https://api.ani.zip/mappings?anilist_id=$id")))

    @Test
    fun realAnswers() {
        assumeTrue(System.getenv("LIVE_ANIZIP") == "1")
        val base = "https://raw.githubusercontent.com/Joelis57/MyDubList/main/dubs/"
        val dubs = AniZip.parseDubs(get(base + "confidence/normal/dubbed_english.json"), get(base + "counts/dubbed_english.json"))
        val now = System.currentTimeMillis() / 1000

        val bebop = show(1)
        assertEquals(26, bebop.episodes.size)
        assertEquals(26, bebop.aired(now))
        assertEquals(AniZip.Dub.ALL, dubs.of(bebop.malId))
        assertTrue(show(21).aired(now) > 1100)

        fun catalog(query: String) = JSONArray(get("${Catalog.URL}/rest/v1/catalog?select=id,episodes&$query", Catalog.KEY))
            .let { a -> (0 until a.length()).map { a.getJSONObject(it).getInt("id") to a.getJSONObject(it).optInt("episodes", 0) } }
        val sample = catalog("order=popularity.desc.nullslast&limit=100") + catalog("order=id.asc&offset=9000&limit=50")

        var answered = 0
        var same = 0
        var comparable = 0
        val problems = ArrayList<String>()
        for ((id, listed) in sample) {
            val s = runCatching { show(id) }.getOrNull()
            if (s == null || s.episodes.isEmpty()) {
                problems.add("$id: no episodes")
                continue
            }
            answered++
            if (listed > 0 && s.aired(now) > 0) {
                comparable++
                if (s.episodes.size == listed) same++ else problems.add("$id: catalog $listed, ani.zip ${s.episodes.size}")
            }
            println("ANIZIP id=$id aired=${s.aired(now)} listed=$listed dub=${dubs.of(s.malId)} settled=${s.settled(now)}")
        }
        println("ANIZIP-SUMMARY asked=${sample.size} answered=$answered episodeCountMatches=$same of=$comparable")
        problems.forEach { println("ANIZIP-PROBLEM $it") }
        assertTrue("ani.zip answered only $answered of ${sample.size}", answered > sample.size * 3 / 4)
    }
}
