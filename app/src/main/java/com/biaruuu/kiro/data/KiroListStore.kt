package com.biaruuu.kiro.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** The user's own named lists ("Kirolists"). Stored on this phone only. */
object KiroListStore {
    const val MAX_LISTS = 10
    const val MAX_ITEMS = 100
    const val NAME_MAX = 40

    data class Item(val id: Int, val title: String, val poster: String, val addedAt: Long)
    data class KiroList(val id: String, val name: String, val updatedAt: Long, val items: List<Item>)

    private val _version = MutableStateFlow(0)
    /** Changes every time a list is created, renamed, deleted or edited, so screens can reload. */
    val version: StateFlow<Int> = _version

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(if (Household.scope.value.endsWith("/main") || Household.scope.value.isEmpty()) "kiro_lists" else "kiro_lists_" + Household.scope.value.replace('/','_'), Context.MODE_PRIVATE)

    fun all(c: Context): List<KiroList> {
        val arr = try { JSONArray(prefs(c).getString("lists", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        val out = ArrayList<KiroList>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val items = ArrayList<Item>()
            val ia = o.optJSONArray("items") ?: JSONArray()
            for (j in 0 until ia.length()) {
                val it = ia.optJSONObject(j) ?: continue
                items.add(Item(it.optInt("id"), it.optString("title"), it.optString("poster"), it.optLong("at")))
            }
            out.add(KiroList(o.optString("id"), o.optString("name"), o.optLong("updated"), items))
        }
        return out
    }

    fun get(c: Context, id: String): KiroList? = all(c).firstOrNull { it.id == id }

    private fun save(c: Context, lists: List<KiroList>) {
        val arr = JSONArray()
        lists.forEach { l ->
            arr.put(JSONObject().apply {
                put("id", l.id); put("name", l.name); put("updated", l.updatedAt)
                put("items", JSONArray().also { ia ->
                    l.items.forEach { ia.put(JSONObject().put("id", it.id).put("title", it.title).put("poster", it.poster).put("at", it.addedAt)) }
                })
            })
        }
        prefs(c).edit().putString("lists", arr.toString()).apply()
        _version.value = _version.value + 1
    }

    /** Creates a list; null when the name is blank or the limit is reached. */
    fun create(c: Context, name: String): KiroList? {
        val n = name.trim().take(NAME_MAX)
        val lists = all(c)
        if (n.isEmpty() || lists.size >= MAX_LISTS) return null
        val l = KiroList(java.util.UUID.randomUUID().toString(), n, System.currentTimeMillis(), emptyList())
        save(c, lists + l)
        return l
    }

    fun rename(c: Context, id: String, name: String): Boolean {
        val n = name.trim().take(NAME_MAX)
        if (n.isEmpty()) return false
        val lists = all(c)
        if (lists.none { it.id == id }) return false
        save(c, lists.map { if (it.id == id) it.copy(name = n, updatedAt = System.currentTimeMillis()) else it })
        return true
    }

    fun delete(c: Context, id: String) = save(c, all(c).filter { it.id != id })

    fun contains(c: Context, listId: String, animeId: Int): Boolean = get(c, listId)?.items?.any { it.id == animeId } == true

    /** Adds the title; false when the list is full or missing. Does nothing when it is already there. */
    fun add(c: Context, listId: String, item: Item): Boolean {
        val lists = all(c)
        val l = lists.firstOrNull { it.id == listId } ?: return false
        if (l.items.any { it.id == item.id }) return true
        if (l.items.size >= MAX_ITEMS) return false
        save(c, lists.map { if (it.id == listId) it.copy(items = listOf(item) + it.items, updatedAt = System.currentTimeMillis()) else it })
        return true
    }

    fun remove(c: Context, listId: String, animeId: Int) {
        val lists = all(c)
        save(c, lists.map {
            if (it.id == listId) it.copy(items = it.items.filter { i -> i.id != animeId }, updatedAt = System.currentTimeMillis()) else it
        })
    }
}
