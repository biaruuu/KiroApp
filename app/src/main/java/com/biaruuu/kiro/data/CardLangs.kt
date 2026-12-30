package com.biaruuu.kiro.data

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * The EN marks on anime cards. Cards are too many to look each one up on ani.zip, so:
 *  - subtitles: any title that has started airing (an estimate);
 *  - English audio: AnimeSchedule or a stream check saw a dub, or MyDubList lists one (fully or partly).
 * MyDubList is keyed by MyAnimeList id, asked from AniList once per title, 50 at a time, and remembered.
 */
object CardLangs {
    data class Marks(val enAudio: Boolean, val enSubs: Boolean)

    private const val PREFS = "mal_ids"
    private val versionState = MutableStateFlow(0)
    /** Changes when more is known, so cards redraw their marks. */
    val version: StateFlow<Int> = versionState

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queued = LinkedHashSet<Int>()
    private val asked = HashSet<Int>()
    private val mal = java.util.concurrent.ConcurrentHashMap<Int, Int>()
    private var working = false
    @Volatile private var dubs: AniZip.DubList? = null
    @Volatile private var dubsAt = 0L
    @Volatile private var app: Context? = null

    fun warm(context: Context) {
        val c = context.applicationContext
        app = c
        scope.launch {
            for ((k, v) in c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all) {
                val id = k.toIntOrNull() ?: continue
                if (v is Int) mal[id] = v
            }
            versionState.value++
        }
    }

    fun marks(id: Int, status: String?): Marks {
        if (status == "NOT_YET_RELEASED") return Marks(enAudio = false, enSubs = false)
        val malId = mal[id] ?: AnimeCache.malId(id)
        val list = dubs
        if (list == null || System.currentTimeMillis() - dubsAt > AniZip.DUBS_FRESH_MS || (malId <= 0 && !mal.containsKey(id))) want(id)
        val dubbed = (ReleaseTimes.released(id, ReleaseTimes.DUB) ?: 0) > 0 || ReleaseTimes.allDubbed(id) ||
            LangFacts.sawEnglishAudio(id) || (malId > 0 && list != null && list.of(malId) != AniZip.Dub.NONE)
        return Marks(enAudio = dubbed, enSubs = true)
    }

    private fun want(id: Int) {
        synchronized(queued) {
            if (id <= 0 || app == null) return
            if (AnimeCache.malId(id) <= 0 && !mal.containsKey(id) && id !in asked) queued.add(id)
            if (working) return
            working = true
        }
        scope.launch {
            var retryLater = false
            try {
                val list = AniZip.dubList()
                if (list != null) {
                    dubs = list
                    dubsAt = System.currentTimeMillis()
                    versionState.value++
                } else {
                    retryLater = true
                }
                while (true) {
                    delay(250) // let a screenful of cards ask together
                    val ids = synchronized(queued) { queued.take(50).also { queued.removeAll(it.toSet()); asked.addAll(it) } }
                    if (ids.isEmpty()) break
                    val found = AniListExtra.malIds(ids)
                    if (found == null) {
                        synchronized(queued) { asked.removeAll(ids.toSet()) }
                        retryLater = true
                        break
                    }
                    val edit = app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()
                    for (i in ids) {
                        mal[i] = found[i] ?: 0
                        edit?.putInt(i.toString(), found[i] ?: 0)
                    }
                    edit?.apply()
                    versionState.value++
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                retryLater = true
            } finally {
                if (retryLater) delay(60_000L) // don't hammer a service that just failed
                synchronized(queued) { working = false }
            }
        }
    }
}
