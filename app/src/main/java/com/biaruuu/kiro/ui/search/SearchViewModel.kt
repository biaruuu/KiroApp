package com.biaruuu.kiro.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.biaruuu.kiro.core.NativeCore
import com.biaruuu.kiro.data.AniListRepository
import com.biaruuu.kiro.data.AnimeCache
import com.biaruuu.kiro.data.Anime
import com.biaruuu.kiro.data.ApiErrors
import com.biaruuu.kiro.data.NewEpisode
import com.biaruuu.kiro.data.SortOrder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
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
) {
    val showingNew: Boolean get() = sort == SortOrder.RECENT && query.isBlank()
}

data class NewEpisodesState(
    val items: List<NewEpisode> = emptyList(),
    val page: Int = 0,
    val hasNext: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val windowEndSec: Long = 0L,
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

/** One anime season, e.g. WINTER 2027. */
data class SimSeason(val season: String, val year: Int) {
    val label: String get() = season.lowercase().replaceFirstChar { it.uppercase() } + " " + year

    /** The season after this one. */
    fun next(): SimSeason = when (season) {
        "WINTER" -> SimSeason("SPRING", year)
        "SPRING" -> SimSeason("SUMMER", year)
        "SUMMER" -> SimSeason("FALL", year)
        else -> SimSeason("WINTER", year + 1)
    }

    fun previous(): SimSeason = when (season) {
        "WINTER" -> SimSeason("FALL", year - 1)
        "SPRING" -> SimSeason("WINTER", year)
        "SUMMER" -> SimSeason("SPRING", year)
        else -> SimSeason("SUMMER", year)
    }

    companion object {
        /** The season that today falls in (Jan-Mar winter, Apr-Jun spring, Jul-Sep summer, Oct-Dec fall). */
        fun current(today: java.time.LocalDate = java.time.LocalDate.now()): SimSeason = SimSeason(
            when (today.monthValue) { in 1..3 -> "WINTER"; in 4..6 -> "SPRING"; in 7..9 -> "SUMMER"; else -> "FALL" },
            today.year,
        )

        /** Next season first, then the current one and back to Winter 2020. */
        fun options(today: java.time.LocalDate = java.time.LocalDate.now()): List<SimSeason> {
            val out = ArrayList<SimSeason>()
            var s = current(today).next()
            while (s.year >= 2020) {
                out.add(s)
                s = s.previous()
            }
            return out
        }
    }
}

/** Live search results grouped like the Search page: best matches, series and movies. */
data class SearchSections(
    val query: String = "",
    val top: List<Anime> = emptyList(),
    val series: List<Anime> = emptyList(),
    val seriesMore: Boolean = false,
    val movies: List<Anime> = emptyList(),
    val moviesMore: Boolean = false,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
)

internal val SEARCH_SERIES_FORMATS = listOf("TV", "TV_SHORT", "ONA", "OVA")

internal val SERIES_FORMATS = listOf("TV", "TV_SHORT", "ONA", "OVA", "SPECIAL")
internal val MOVIE_FORMATS = listOf("MOVIE")

internal fun SearchUiState.matchesEpisode(anime: Anime, dubIds: Set<Int>): Boolean =
    (genre == null || genre in anime.genres) &&
        (language != 2 || anime.id in dubIds) &&
        when (format) {
            1 -> anime.format.orEmpty() in SERIES_FORMATS
            2 -> anime.format.orEmpty() in MOVIE_FORMATS
            else -> true
        }

class SearchViewModel : ViewModel() {

    private val _state = MutableStateFlow(SearchUiState())
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    private var job: Job? = null

    // ---- Search page: sections that appear while you type ----
    private val _sections = MutableStateFlow(SearchSections())
    val sections: StateFlow<SearchSections> = _sections.asStateFlow()
    private var sectionsJob: Job? = null
    private var moreJob: Job? = null
    private var seriesPage = 1
    private var moviesPage = 1
    private val sectionCache = object : LinkedHashMap<String, SearchSections>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SearchSections>?) = size > 10
    }
    private val sectionPages = HashMap<String, Pair<Int, Int>>()

    /** Called on every keystroke of the Search page. */
    fun onSearchText(text: String) {
        _sections.update { it.copy(query = text) }
        sectionsJob?.cancel()
        moreJob?.cancel()
        val q = text.trim()
        if (q.isEmpty()) {
            _sections.value = SearchSections(query = text)
            return
        }
        sectionCache[q.lowercase()]?.let {
            val pages = sectionPages[q.lowercase()] ?: (1 to 1)
            seriesPage = pages.first; moviesPage = pages.second
            _sections.value = it.copy(query = text, loading = false, loadingMore = false)
            return
        }
        sectionsJob = viewModelScope.launch {
            delay(300)
            runSections(text)
        }
    }

    fun retrySections() {
        val q = _sections.value.query
        if (q.isBlank()) return
        sectionsJob?.cancel()
        sectionsJob = viewModelScope.launch { runSections(q) }
    }

    fun clearSections() {
        sectionsJob?.cancel()
        moreJob?.cancel()
        _sections.value = SearchSections()
    }

    private suspend fun <T> safe(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    private suspend fun runSections(raw: String) {
        val q = raw.trim()
        _sections.update { it.copy(loading = true, error = null) }
        val (all, ser, mov) = kotlinx.coroutines.coroutineScope {
            val a = async { safe { AniListRepository.search(q, null, SortOrder.POPULARITY, 1, null, null) } }
            val s = async { safe { AniListRepository.search(q, null, SortOrder.POPULARITY, 1, SEARCH_SERIES_FORMATS, null) } }
            val m = async { safe { AniListRepository.search(q, null, SortOrder.POPULARITY, 1, MOVIE_FORMATS, null) } }
            Triple(a.await(), s.await(), m.await())
        }
        if (_sections.value.query.trim() != q) return
        val failed = listOf(all, ser, mov).all { it.isFailure }
        val next = SearchSections(
            query = raw,
            top = all.getOrNull()?.items.orEmpty(),
            series = ser.getOrNull()?.items.orEmpty(),
            seriesMore = ser.getOrNull()?.hasNext() ?: false,
            movies = mov.getOrNull()?.items.orEmpty(),
            moviesMore = mov.getOrNull()?.hasNext() ?: false,
            loading = false,
            loaded = true,
            error = if (failed) ApiErrors.userMessage(all.exceptionOrNull() ?: Exception()) else null,
        )
        seriesPage = 1
        moviesPage = 1
        _sections.value = next
        if (!failed) {
            sectionCache[q.lowercase()] = next
            sectionPages[q.lowercase()] = 1 to 1
        }
    }

    /** View All pages: the next page of series (or movies) for the current search text. */
    fun loadMoreSection(movies: Boolean) {
        val cur = _sections.value
        if (cur.loadingMore || cur.loading || !(if (movies) cur.moviesMore else cur.seriesMore)) return
        val q = cur.query.trim()
        if (q.isEmpty()) return
        moreJob?.cancel()
        moreJob = viewModelScope.launch {
            _sections.update { it.copy(loadingMore = true) }
            val page = (if (movies) moviesPage else seriesPage) + 1
            val r = safe {
                AniListRepository.search(q, null, SortOrder.POPULARITY, page, if (movies) MOVIE_FORMATS else SEARCH_SERIES_FORMATS, null)
            }
            val res = r.getOrNull()
            _sections.update { c ->
                if (c.query.trim() != q) c
                else if (res == null) c.copy(loadingMore = false)
                else if (movies) {
                    moviesPage = page
                    val seen = c.movies.mapTo(HashSet()) { it.id }
                    c.copy(movies = c.movies + res.items.filter { it.id !in seen }, moviesMore = res.hasNext(), loadingMore = false)
                } else {
                    seriesPage = page
                    val seen = c.series.mapTo(HashSet()) { it.id }
                    c.copy(series = c.series + res.items.filter { it.id !in seen }, seriesMore = res.hasNext(), loadingMore = false)
                }
            }
        }
    }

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

    private val _newEpisodes = MutableStateFlow(NewEpisodesState())
    val newEpisodes = _newEpisodes.asStateFlow()

    fun loadNewEpisodes() {
        val end = AniListRepository.episodeWindowEnd()
        if (!_state.value.showingNew || _newEpisodes.value.windowEndSec == end) return
        _newEpisodes.value = NewEpisodesState(windowEndSec = end)
        loadMoreNewEpisodes()
    }

    fun loadMoreNewEpisodes() {
        val current = _newEpisodes.value
        if (!_state.value.showingNew || current.loading || (current.page > 0 && !current.hasNext)) return
        val page = current.page + 1
        _newEpisodes.value = current.copy(loading = true, error = null)
        viewModelScope.launch {
            try {
                val result = AniListRepository.newEpisodes(page, current.windowEndSec)
                // TIME_DESC puts the latest episode first, including across page boundaries.
                val seen = current.items.mapTo(HashSet()) { it.anime.id }
                val merged = current.items + result.items.filter { seen.add(it.anime.id) }
                if (_newEpisodes.value.windowEndSec == current.windowEndSec) {
                    _newEpisodes.value = current.copy(items = merged, page = page, hasNext = result.hasNext, error = null)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (_newEpisodes.value.windowEndSec == current.windowEndSec) {
                    _newEpisodes.value = current.copy(error = ApiErrors.userMessage(e))
                }
            }
        }
    }

    private val _sim = MutableStateFlow(FeedState())
    val simulcasts: StateFlow<FeedState> = _sim.asStateFlow()
    private var simJob: Job? = null

    private val _simSeason = MutableStateFlow(SimSeason.current().next())
    /** The season shown in the Simulcasts tab (the next season by default, like the reference). */
    val simSeason: StateFlow<SimSeason> = _simSeason.asStateFlow()
    private var simAutoFallbackDone = false

    fun setSimSeason(s: SimSeason) {
        simAutoFallbackDone = true
        if (_simSeason.value == s) return
        _simSeason.value = s
        _sim.value = FeedState()
        fetchSimulcasts(1)
    }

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
                val s = _simSeason.value
                val r = AniListRepository.search(
                    "", null, SortOrder.POPULARITY, page, listOf("TV", "TV_SHORT", "ONA"), null, s.season, s.year,
                )
                // The next season can still be empty: fall back to the current one once.
                if (page == 1 && r.items.isEmpty() && !simAutoFallbackDone) {
                    simAutoFallbackDone = true
                    _simSeason.value = SimSeason.current()
                    fetchSimulcasts(1)
                    return@launch
                }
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
        if (current.showingNew || current.loading || current.loadingMore || !current.hasNext || current.results.isEmpty()) return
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
        if (_state.value.showingNew) {
            _state.update { it.copy(results = emptyList(), loading = false, loadingMore = false, hasNext = false, error = null, loaded = false) }
            return
        }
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
