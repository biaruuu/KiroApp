package com.biaruuu.kiro.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Which episodes the user has finished, per anime. An anime counts as Completed once every
 * episode (1..total) is watched. Saved with the account like the rest of the library.
 */
object WatchedStore {

    private const val PREFS = "kiro_user_data"
    private const val KEY = "watched"

    private val _version = MutableStateFlow(0)

    /** Bumps on every change, from this phone or from the cloud. */
    val version: StateFlow<Int> = _version.asStateFlow()

    class Done(val id: Int, val title: String, val poster: String, val at: Long)

    @JvmStatic
    fun notifyChanged() {
        _version.value++
    }

    private fun prefs(c: Context) = Household.library(c)

    private fun read(c: Context): JSONObject = try {
        JSONObject(prefs(c).getString(KEY, "{}") ?: "{}")
    } catch (_: Exception) {
        JSONObject()
    }

    private fun episodes(o: JSONObject): Set<Int> {
        val arr = o.optJSONArray("eps") ?: return emptySet()
        return (0 until arr.length()).map { arr.optInt(it) }.toSet()
    }

    private fun isDone(o: JSONObject): Boolean {
        val total = o.optInt("total")
        if (total <= 0) return false
        val eps = episodes(o)
        return (1..total).all { it in eps }
    }

    /** [total] is the number of episodes the anime has, or 0 when that isn't known yet. */
    fun markWatched(c: Context, id: Int, title: String, poster: String, episode: Int, total: Int) {
        if (!CloudSync.allowed(c)) return
        val all = read(c)
        val o = all.optJSONObject(id.toString()) ?: JSONObject()
        val eps = episodes(o).toMutableSet()
        val before = eps.size
        eps.add(episode)
        if (eps.size == before && o.optInt("total") == total) return
        o.put("t", title)
        o.put("p", poster)
        if (total > 0) o.put("total", total)
        o.put("at", System.currentTimeMillis())
        o.put("eps", JSONArray(eps.sorted()))
        all.put(id.toString(), o)
        prefs(c).edit().putString(KEY, all.toString()).apply()
        if (eps.size > before) WatchStats.episodeFinished(c)
        CloudSync.libraryChanged(c)
        notifyChanged()
    }

    fun watchedEpisodes(c: Context, id: Int): Set<Int> =
        read(c).optJSONObject(id.toString())?.let { episodes(it) } ?: emptySet()

    fun watchedByTitle(c: Context): Map<Int, Set<Int>> {
        val all = read(c)
        return buildMap {
            for (key in all.keys()) {
                val id = key.toIntOrNull() ?: continue
                val seen = episodes(all.optJSONObject(key) ?: continue)
                if (seen.isNotEmpty()) put(id, seen)
            }
        }
    }

    /** Title and poster of every show with a finished episode. */
    fun titles(c: Context): Map<Int, Pair<String, String>> {
        val all = read(c)
        val out = HashMap<Int, Pair<String, String>>()
        for (key in all.keys()) {
            val id = key.toIntOrNull() ?: continue
            val o = all.optJSONObject(key) ?: continue
            out[id] = o.optString("t") to o.optString("p")
        }
        return out
    }

    class Seen(val id: Int, val title: String, val poster: String, val episodes: Int)

    /** Shows last watched when [inRange] says so, most episodes first. */
    fun watchedIn(c: Context, inRange: (Long) -> Boolean): List<Seen> {
        val all = read(c)
        val out = ArrayList<Seen>()
        for (key in all.keys()) {
            val o = all.optJSONObject(key) ?: continue
            val n = episodes(o).size
            if (n > 0 && inRange(o.optLong("at"))) out.add(Seen(key.toIntOrNull() ?: 0, o.optString("t"), o.optString("p"), n))
        }
        return out.sortedByDescending { it.episodes }
    }

    /** Every episode ever finished, over all anime. */
    fun totalEpisodes(c: Context): Int {
        val all = read(c)
        var n = 0
        val keys = all.keys()
        while (keys.hasNext()) n += all.optJSONObject(keys.next())?.let { episodes(it).size } ?: 0
        return n
    }

    fun isCompleted(c: Context, id: Int): Boolean =
        read(c).optJSONObject(id.toString())?.let { isDone(it) } ?: false

    /** Finished anime, most recently finished first. */
    fun completed(c: Context): List<Done> {
        val all = read(c)
        val out = ArrayList<Done>()
        val keys = all.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val o = all.optJSONObject(k) ?: continue
            val id = k.toIntOrNull() ?: continue
            if (isDone(o)) out.add(Done(id, o.optString("t"), o.optString("p"), o.optLong("at")))
        }
        return out.sortedByDescending { it.at }
    }

    /** Forgets every watched episode of this anime. */
    fun clear(c: Context, id: Int) {
        val all = read(c)
        all.remove(id.toString())
        prefs(c).edit().putString(KEY, all.toString()).apply()
        CloudSync.libraryChanged(c)
        notifyChanged()
    }

    /** What an anime's watched data looked like before a bulk change, so UNDO can put it back. */
    class Snapshot(val before: String?)

    private fun snapshotOf(all: JSONObject, id: Int) = Snapshot(all.optJSONObject(id.toString())?.toString())

    /** Marks episodes 1..[released] as watched. Returns null when nothing could be saved (logged out). */
    fun markAllWatched(c: Context, id: Int, title: String, poster: String, released: Int): Snapshot? {
        if (released <= 0 || !CloudSync.allowed(c)) return null
        val all = read(c)
        val snap = snapshotOf(all, id)
        val o = all.optJSONObject(id.toString()) ?: JSONObject()
        val eps = episodes(o).toMutableSet()
        val before = eps.size
        for (e in 1..released) eps.add(e)
        o.put("t", title)
        o.put("p", poster)
        o.put("total", released)
        o.put("at", System.currentTimeMillis())
        o.put("eps", JSONArray(eps.sorted()))
        all.put(id.toString(), o)
        prefs(c).edit().putString(KEY, all.toString()).apply()
        repeat(eps.size - before) { WatchStats.episodeFinished(c) }
        CloudSync.libraryChanged(c)
        notifyChanged()
        return snap
    }

    /** Puts one anime's watched data back the way [snapshot] recorded it. */
    fun restore(c: Context, id: Int, snapshot: Snapshot) {
        val all = read(c)
        if (snapshot.before == null) all.remove(id.toString())
        else all.put(id.toString(), JSONObject(snapshot.before))
        prefs(c).edit().putString(KEY, all.toString()).apply()
        CloudSync.libraryChanged(c)
        notifyChanged()
    }

    /** Marks one episode as watched ([watched] = true) or unwatched. Returns a snapshot for UNDO, or null when nothing was saved. */
    fun setEpisodeWatched(c: Context, id: Int, title: String, poster: String, episode: Int, total: Int, watched: Boolean): Snapshot? {
        if (!CloudSync.allowed(c)) return null
        val all = read(c)
        val snap = snapshotOf(all, id)
        val o = all.optJSONObject(id.toString()) ?: JSONObject()
        val eps = episodes(o).toMutableSet()
        val changed = if (watched) eps.add(episode) else eps.remove(episode)
        if (!changed) return snap
        o.put("t", title)
        o.put("p", poster)
        if (total > 0) o.put("total", total)
        o.put("at", System.currentTimeMillis())
        o.put("eps", JSONArray(eps.sorted()))
        all.put(id.toString(), o)
        prefs(c).edit().putString(KEY, all.toString()).apply()
        if (watched) WatchStats.episodeFinished(c)
        CloudSync.libraryChanged(c)
        notifyChanged()
        return snap
    }
}
