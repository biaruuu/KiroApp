package com.biaruuu.kiro.ui.library

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** How the Watchlist is sorted and filtered. Saved on this phone. */
object LibraryPrefs {
    const val RECENT = "recent"
    const val UPDATED = "updated"
    const val WATCHED = "watched"
    const val ADDED = "added"
    const val ALPHA = "alpha"

    class SortOption(val key: String, val title: String, val subtitle: String, val orders: List<String>)

    val sortOptions = listOf(
        SortOption(RECENT, "Recent Activity", "Sort by recently added, updated, or watched", emptyList()),
        SortOption(UPDATED, "Date Updated", "The latest stuff added to Kiro", listOf("Newest", "Oldest")),
        SortOption(WATCHED, "Date Watched", "Sort by when stuff was watched", listOf("Newest", "Oldest")),
        SortOption(ADDED, "Date Added", "Sort by when stuff was added to your watchlist", listOf("Newest", "Oldest")),
        SortOption(ALPHA, "Alphabetical", "Sort alphabetically", listOf("A-Z", "Z-A")),
    )
    fun option(key: String) = sortOptions.firstOrNull { it.key == key } ?: sortOptions[0]

    /** The Filter page's three choices. */
    data class Filters(val favoritesOnly: Boolean = false, val type: Int = 0, val language: Int = 0) {
        val active get() = favoritesOnly || type != 0 || language != 0
    }
    val typeTitles = listOf("All", "Series Only", "Movies Only")
    val languageTitles = listOf("All", "Subtitled Only", "Dubbed Only")

    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("kiro_library_view", Context.MODE_PRIVATE)

    /** The saved sort. Older builds saved a number; it is mapped once, so an unknown value means Recent Activity. */
    fun sort(c: Context): String {
        val p = prefs(c)
        p.getString("sort_key", null)?.let { return option(it).key }
        return when (p.getInt("sort", 0)) {
            1 -> WATCHED
            2 -> ADDED
            3 -> ALPHA
            else -> RECENT
        }
    }
    fun order(c: Context): Int = prefs(c).getInt("order", 0).coerceIn(0, 1)

    fun filters(c: Context): Filters {
        val p = prefs(c)
        if (!p.contains("fav_only") && p.getInt("filter", 0) == 1) return Filters(favoritesOnly = true)
        return Filters(p.getBoolean("fav_only", false), p.getInt("type", 0).coerceIn(0, 2), p.getInt("language", 0).coerceIn(0, 2))
    }

    fun saveSort(c: Context, key: String, order: Int) {
        prefs(c).edit().putString("sort_key", option(key).key).putInt("order", order).apply()
        _version.value = _version.value + 1
    }

    fun saveFilters(c: Context, f: Filters) {
        prefs(c).edit().putBoolean("fav_only", f.favoritesOnly).putInt("type", f.type).putInt("language", f.language).putInt("filter", 0).apply()
        _version.value = _version.value + 1
    }
}
