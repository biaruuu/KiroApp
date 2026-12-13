package com.biaruuu.kiro.ui.library

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** How the Watchlist is sorted and filtered. Saved on this phone. */
object LibraryPrefs {
    const val SORT_RECENT = 0
    const val SORT_WATCHED = 1
    const val SORT_ADDED = 2
    const val SORT_ALPHA = 3
    const val SORT_RATING = 4

    val sortTitles = listOf("Recent Activity", "Date Watched", "Date Added", "Alphabetical", "Average Rating")
    val sortSubtitles = listOf(
        "Watched or added most recently",
        "When you last watched an episode",
        "When you added it to your Watchlist",
        "By title",
        "By community rating",
    )
    /** The two order choices for each sort; the first one is the default. */
    val orderLabels = listOf(
        emptyList(),
        listOf("Newest", "Oldest"),
        listOf("Newest", "Oldest"),
        listOf("A-Z", "Z-A"),
        listOf("Highest", "Lowest"),
    )
    val filterTitles = listOf("All", "Favourites", "Watching", "Plan to watch", "On hold", "Dropped")

    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("kiro_library_view", Context.MODE_PRIVATE)

    fun sort(c: Context): Int = prefs(c).getInt("sort", SORT_RECENT).coerceIn(0, 4)
    fun order(c: Context): Int = prefs(c).getInt("order", 0).coerceIn(0, 1)
    fun filter(c: Context): Int = prefs(c).getInt("filter", 0).coerceIn(0, 5)

    fun saveSort(c: Context, sort: Int, order: Int) {
        prefs(c).edit().putInt("sort", sort).putInt("order", order).apply()
        _version.value = _version.value + 1
    }

    fun saveFilter(c: Context, filter: Int) {
        prefs(c).edit().putInt("filter", filter).apply()
        _version.value = _version.value + 1
    }
}
