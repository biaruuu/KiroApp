package com.biaruuu.kiro.data

import android.content.Context
import com.biaruuu.kiro.data.stream.StreamSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Language facts Kiro has actually SEEN, never guessed. AniList and TMDB do not say whether an
 * English dub or English subtitles exist, so the only proof is a resolved stream: a stream filed as a dub
 * (not from the Filipino library) is English audio, and a subtitle track tagged "en" is English subtitles.
 * Facts are saved on the phone and fill in as episodes are played or downloaded.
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
        if (changed) {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet(KEY, HashSet(seen)).apply()
            _version.value++
        }
    }

    @Synchronized
    fun enAudio(context: Context, animeId: Int, episode: Int = 0): Boolean {
        load(context)
        return seen.contains(if (episode > 0) "a:$animeId:$episode" else "a:$animeId")
    }

    @Synchronized
    fun enSubs(context: Context, animeId: Int, episode: Int = 0): Boolean {
        load(context)
        return seen.contains(if (episode > 0) "s:$animeId:$episode" else "s:$animeId")
    }
}
