package com.biaruuu.kiro.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.biaruuu.kiro.core.NativeCore
import com.biaruuu.kiro.data.AniListRepository
import com.biaruuu.kiro.data.AnimeCache
import com.biaruuu.kiro.data.Anime
import com.biaruuu.kiro.data.ApiErrors
import com.biaruuu.kiro.data.SortOrder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchUiState(
    val query: String = "",
    val genre: String? = null,
    val sort: SortOrder = SortOrder.POPULARITY,
    val total: Int = 0,
    val results: List<Anime> = emptyList(),
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val hasNext: Boolean = false,
    val page: Int = 1,
    val loaded: Boolean = false,
    /** 0 = all, 1 = series, 2 = movies. */
    val format: Int = 0,
    /** 0 = all, 1 = subtitled, 2 = dubbed (Filipino dub list). */
    val language: Int = 0,
)

/** A plain paged list (the Simulcasts tab: what is airing now, most popular first). */
data class FeedState(
    val items: List<Anime> = emptyList(),
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val hasNext: Boolean = false,
    val page: Int = 1,
    val error: String? = null,
    val loaded: Boolean = false,
)

/** A title with a new episode: when it aired and which episode (the "New" list). */
data class NewItem(val anime: Anime, val airedAtSec: Long, val episode: Int)

data class NewFeedState(
    val items: List<NewItem> = emptyList(),
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val hasNext: Boolean = false,
    val page: Int = 1,
    val error: String? = null,
    val loaded: Boolean = false,
    val loadedAt: Long = 0L,
    val fromSec: Long = 0L,
    val toSec: Long = 0L,
)

private val SERIES_FORMATS = listOf("TV", "TV_SHORT", "ONA", "OVA", "SPECIAL")
private val MOVIE_FORMATS = listOf("MOVIE")

class SearchViewModel : ViewModel() {

    private val _state = MutableStateFlow(SearchUiState())
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    private var job: Job? = null

    init {
        // Empty query shows what's trending so the screen is never blank.
        schedule(debounce = false)
    }

    fun onQueryChange(query: String) {
        _state.update { it.copy(query = query) }
        showLocalMatches(query)
        schedule(debounce = true)
    }

    fun onGenreToggle(genre: String) {
        _state.update { it.copy(genre = if (it.genre == genre) null else genre) }
        schedule(debounce = false)
    }

    /** Sets (or clears, with null) the genre, as the Anime Genres tab does. */
    fun setGenre(genre: String?) {
        if (_state.value.genre == genre) return
        _state.update { it.copy(genre = genre) }
        schedule(debounce = false)
    }

    /** Applies the Filter page. Only the series/movies part needs a new request; language is applied on screen. */
    fun applyFilters(format: Int, language: Int) {
        val refetch = _state.value.format != format
        _state.update { it.copy(format = format, language = language) }
        if (refetch) schedule(debounce = false)
    }

    private val _new = MutableStateFlow(NewFeedState())
    val newFeed: StateFlow<NewFeedState> = _new.asStateFlow()
    private var newJob: Job? = null

    /** The last 30 days of new episodes. Reloads when the list is older than 10 minutes. */
    fun loadNew(force: Boolean = false) {
        val cur = _new.value
        val stale = System.currentTimeMillis() - cur.loadedAt > 10 * 60_000L
        if (!force && cur.loading) return
        if (!force && cur.loaded && cur.error == null && !stale) return
        // Rounded down to 10 minutes so repeated requests can share the response cache.
        val to = System.currentTimeMillis() / 1000L / 600L * 600L
        _new.update { it.copy(fromSec = to - 30L * 24 * 3600, toSec = to) }
        fetchNew(1)
    }

    fun loadMoreNew() {
        val cur = _new.value
        if (cur.loading || cur.loadingMore || !cur.hasNext || cur.items.isEmpty()) return
        fetchNew(cur.page + 1)
    }

    private fun fetchNew(page: Int) {
        newJob?.cancel()
        newJob = viewModelScope.launch {
            _new.update { if (page == 1) it.copy(loading = true, error = null) else it.copy(loadingMore = true, error = null) }
            try {
                val range = _new.value
                val r = AniListRepository.newEpisodes(page, range.fromSec, range.toSec)
                val fresh = r.items.mapIndexed { i, a -> NewItem(a, r.airedAtSec(i), r.episode(i)) }
                _new.update { cur ->
                    val seen = cur.items.mapTo(HashSet()) { it.anime.id }
                    val merged = if (page == 1) fresh else cur.items + fresh.filter { it.anime.id !in seen }
                    cur.copy(
                        items = merged, hasNext = r.hasNext(), page = page, loading = false, loadingMore = false,
                        loaded = true, loadedAt = System.currentTimeMillis(),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _new.update { it.copy(loading = false, loadingMore = false, error = ApiErrors.userMessage(e), loaded = true) }
            }
        }
    }

    private val _sim = MutableStateFlow(FeedState())
    val simulcasts: StateFlow<FeedState> = _sim.asStateFlow()
    private var simJob: Job? = null

    fun loadSimulcasts(force: Boolean = false) {
        val cur = _sim.value
        if (!force && (cur.loaded || cur.loading)) return
        fetchSimulcasts(1)
    }

    fun loadMoreSimulcasts() {
        val cur = _sim.value
        if (cur.loading || cur.loadingMore || !cur.hasNext || cur.items.isEmpty()) return
        fetchSimulcasts(cur.page + 1)
    }

    private fun fetchSimulcasts(page: Int) {
        simJob?.cancel()
        simJob = viewModelScope.launch {
            _sim.update { if (page == 1) it.copy(loading = true, error = null) else it.copy(loadingMore = true, error = null) }
            try {
                val r = AniListRepository.search("", null, SortOrder.POPULARITY, page, null, listOf("RELEASING"))
                _sim.update { cur ->
                    val seen = cur.items.mapTo(HashSet()) { it.id }
                    val merged = if (page == 1) r.items else cur.items + r.items.filter { it.id !in seen }
                    cur.copy(items = merged, hasNext = r.hasNext(), page = page, loading = false, loadingMore = false, loaded = true)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _sim.update { it.copy(loading = false, loadingMore = false, error = ApiErrors.userMessage(e), loaded = true) }
            }
        }
    }

    fun onSortChange(sort: SortOrder) {
        if (_state.value.sort == sort) return
        _state.update { it.copy(sort = sort) }
        schedule(debounce = false)
    }

    fun clearQuery() {
        _state.update { it.copy(query = "") }
        schedule(debounce = false)
    }

    fun submit() = schedule(debounce = false)

    fun retry() = schedule(debounce = false)

    fun loadMore() {
        val current = _state.value
        if (current.loading || current.loadingMore || !current.hasNext || current.results.isEmpty()) return
        job?.cancel()
        job = viewModelScope.launch { fetch(current.page + 1) }
    }

    /**
     * Answers while you type: matches from the anime already loaded on this device, ranked in
     * Rust, appear at once; the real results replace them a moment later.
     */
    private fun showLocalMatches(query: String) {
        val q = query.trim()
        if (q.length < 2) return
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            val pool = AnimeCache.all()
            val names = pool.map { listOfNotNull(it.titleEnglish, it.titleRomaji, it.titleNative).distinct() }
            val hits = NativeCore.rankTitles(q, names, 24).mapNotNull { pool.getOrNull(it) }
            if (hits.isNotEmpty()) {
                _state.update { cur ->
                    // Only if this is still what the box says and nothing real has arrived for it.
                    if (cur.query.trim() == q) cur.copy(results = hits, loaded = true) else cur
                }
            }
        }
    }

    private fun schedule(debounce: Boolean) {
        job?.cancel()
        job = viewModelScope.launch {
            if (debounce) delay(400)
            fetch(1)
        }
    }

    private suspend fun fetch(page: Int) {
        val snapshot = _state.value
        _state.update {
            if (page == 1) it.copy(loading = true, loadingMore = false, error = null)
            else it.copy(loadingMore = true, error = null)
        }
        try {
            val formats = when (snapshot.format) { 1 -> SERIES_FORMATS; 2 -> MOVIE_FORMATS; else -> null }
            val result = AniListRepository.search(snapshot.query.trim(), snapshot.genre, snapshot.sort, page, formats, null)
            _state.update { cur ->
                val merged = if (page == 1) {
                    result.items
                } else {
                    val seen = cur.results.mapTo(HashSet()) { it.id }
                    cur.results + result.items.filter { it.id !in seen }
                }
                cur.copy(
                    results = merged,
                    hasNext = result.hasNext(),
                    total = if (page == 1) result.total else cur.total,
                    page = page,
                    loading = false,
                    loadingMore = false,
                    loaded = true,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    loading = false,
                    loadingMore = false,
                    error = ApiErrors.userMessage(e),
                    loaded = true,
                )
            }
        }
    }
}
