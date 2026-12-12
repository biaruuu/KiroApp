package com.biaruuu.kiro.data

import android.content.Context
import com.biaruuu.kiro.data.stream.StreamSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Language facts Kiro has actually SEEN, never guessed. AniList and TMDB do not say whether an
 * English dub or English subtitles exist, so there are two proofs:
 *  - Kitsu: the streaming links of a show list the subtitle and dub languages each service offers
 *    (looked up once per title through its AniList id, then saved on the phone).
 *  - A resolved stream: a stream filed as a dub (not from the Filipino library) is English audio, and a subtitle
 *    track tagged "en" is English subtitles.
 * Kitsu answers per show, so an episode shows the show's chips unless a stream proved something for that episode.
 */
object LangFacts {
    private const val PREFS = "lang_facts"
    private const val KEY = "seen"
    private val seen = HashSet<String>()
    private var loaded = false
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version

    private fun load(context: Context) {
        if (loaded) return
        loaded = true
        seen.addAll(context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(KEY, emptySet()).orEmpty())
    }

    /** Records what one resolve call proved for [animeId] episode [episode]. */
    @Synchronized
    fun record(context: Context, animeId: Int, episode: Int, sources: List<StreamSource>) {
        load(context)
        var changed = false
        for (s in sources) {
            // The Filipino library is also filed as "dub"; it is not English audio.
            if (s.isDub && !s.providerName.contains("Filipino", ignoreCase = true)) {
                changed = seen.add("a:$animeId") or changed
                changed = seen.add("a:$animeId:$episode") or changed
            }
            if (s.subtitles.any { it.language == "en" }) {
                changed = seen.add("s:$animeId") or changed
                changed = seen.add("s:$animeId:$episode") or changed
            }
        }
        if (changed) persist(context)
    }

    private fun persist(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet(KEY, HashSet(seen)).apply()
        _version.value++
    }

    private val inFlight = HashSet<Int>()
    private val gate = Semaphore(3)

    /** Asks Kitsu once per title which English audio / subtitles exist; the answer is saved. Errors change nothing. */
    suspend fun ensure(context: Context, animeId: Int) {
        val app = context.applicationContext
        val go = synchronized(this) {
            load(app)
            !seen.contains("k:$animeId") && inFlight.add(animeId)
        }
        if (!go) return
        try {
            val found = gate.withPermit { withContext(Dispatchers.IO) { fetchKitsu(animeId) } } ?: return
            synchronized(this) {
                seen.add("k:$animeId")
                if (found.first) seen.add("a:$animeId")
                if (found.second) seen.add("s:$animeId")
                persist(app)
            }
        } finally {
            synchronized(this) { inFlight.remove(animeId) }
        }
    }

    private fun get(url: String): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        return try {
            c.connectTimeout = 8000
            c.readTimeout = 8000
            c.setRequestProperty("Accept", "application/vnd.api+json")
            c.setRequestProperty("User-Agent", "Kiro")
            if (c.responseCode in 200..299) c.inputStream.bufferedReader().use { it.readText() } else null
        } finally {
            c.disconnect()
        }
    }

    private fun isEnglish(code: String): Boolean {
        val l = code.trim().lowercase()
        return l == "en" || l.startsWith("en-") || l.startsWith("en_") || l == "eng" || l == "english"
    }

    /** (English audio, English subtitles) from Kitsu; null on a network error, (false, false) when Kitsu has nothing. */
    private fun fetchKitsu(animeId: Int): Pair<Boolean, Boolean>? = try {
        val mapping = get("https://kitsu.io/api/edge/mappings?filter%5BexternalSite%5D=anilist%2Fanime&filter%5BexternalId%5D=$animeId&include=item")
        if (mapping == null) null else {
            val data = JSONObject(mapping).optJSONArray("data")
            val kitsuId = data?.optJSONObject(0)?.optJSONObject("relationships")?.optJSONObject("item")
                ?.optJSONObject("data")?.optString("id").orEmpty()
            if (kitsuId.isEmpty()) {
                false to false
            } else {
                val links = get("https://kitsu.io/api/edge/anime/$kitsuId/streaming-links?page%5Blimit%5D=20")
                if (links == null) null else {
                    var audio = false
                    var subs = false
                    val arr = JSONObject(links).optJSONArray("data")
                    for (i in 0 until (arr?.length() ?: 0)) {
                        val attrs = arr?.optJSONObject(i)?.optJSONObject("attributes") ?: continue
                        val dubs = attrs.optJSONArray("dubs")
                        val subtitles = attrs.optJSONArray("subs")
                        for (j in 0 until (dubs?.length() ?: 0)) if (isEnglish(dubs!!.optString(j))) audio = true
                        for (j in 0 until (subtitles?.length() ?: 0)) if (isEnglish(subtitles!!.optString(j))) subs = true
                    }
                    audio to subs
                }
            }
        }
    } catch (_: Exception) {
        null
    }

    @Synchronized
    fun enAudio(context: Context, animeId: Int, episode: Int = 0): Boolean {
        load(context)
        return seen.contains("a:$animeId") || (episode > 0 && seen.contains("a:$animeId:$episode"))
    }

    @Synchronized
    fun enSubs(context: Context, animeId: Int, episode: Int = 0): Boolean {
        load(context)
        return seen.contains("s:$animeId") || (episode > 0 && seen.contains("s:$animeId:$episode"))
    }
}
