package com.biaruuu.kiro.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.biaruuu.kiro.data.AniListRepository
import com.biaruuu.kiro.data.Anime
import com.biaruuu.kiro.data.AnimeCache
import com.biaruuu.kiro.data.AnimeDetail
import com.biaruuu.kiro.data.ApiErrors
import com.biaruuu.kiro.data.EpisodeInfo
import com.biaruuu.kiro.data.SeasonEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext

/**
 * [base] is whatever we already knew from the list the user tapped on, so the page has a title and
 * artwork on the first frame. [detail] arrives once the full data has downloaded, and [trailers]
 * (YouTube ids, best first) fill in as each source answers.
 */
data class DetailUiState(
    val base: Anime? = null,
    val detail: AnimeDetail? = null,
    val trailers: List<String> = emptyList(),
    val episodes: List<EpisodeInfo> = emptyList(),
    val seasons: List<SeasonEntry> = emptyList(),
    val similar: List<Anime> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
)

class DetailViewModel(private val animeId: Int) : ViewModel() {

    private val cachedDetail = AniListRepository.cachedDetail(animeId)
    private val _state = MutableStateFlow(
        DetailUiState(
            base = cachedDetail?.anime ?: AnimeCache.get(animeId),
            detail = cachedDetail,
            loading = cachedDetail == null,
            episodes = cachedDetail?.episodes.orEmpty(),
            seasons = AniListRepository.cachedSeasons(animeId).orEmpty(),
            similar = cachedDetail?.similar.orEmpty(),
        ),
    )
    val state: StateFlow<DetailUiState> = _state.asStateFlow()

    /** Where the page was scrolled to, so coming back from More Details lands in the same spot. */
    var savedIndex: Int = 0
    var savedOffset: Int = 0
    var savedTab: Int = 0
    internal var selected = SeasonKey(animeId)
    internal var picker: List<SeasonChoice> = emptyList()
    internal var jumpToEpisodes = false
    private var interrupted = false
    private var jikanStarted = false
    private var mergeJob: Job? = null
    private var namesJob: Job? = null
    private var namesId = 0

    internal fun resetPage() {
        selected = SeasonKey(animeId)
        picker = emptyList()
        jumpToEpisodes = false
        savedTab = 0
        savedIndex = 0
        savedOffset = 0
    }

    fun leaveSeason() {
        viewModelScope.coroutineContext.cancelChildren()
        interrupted = true
    }

    fun ensureLoaded() {
        if (interrupted) load()
    }

    private var tmdb: List<String> = AniListRepository.cachedTmdbTrailers(animeId).orEmpty()
    private var anilist: List<String> = cachedDetail?.trailerIds.orEmpty()
    private var jikan: List<String> = emptyList()
    private var mal: List<EpisodeInfo> = cachedDetail?.let { AniListRepository.cachedEpisodes(it.malId) }.orEmpty()
    private var tmdbEps: List<EpisodeInfo> = AniListRepository.cachedTmdbEpisodes(animeId).orEmpty()
    private var zip: List<EpisodeInfo> = emptyList()
    private var zipReady = CompletableDeferred<Unit>()

    /**
     * ani.zip is the main source for the episode list and needs only the anime's id, so it runs beside the
     * details request and can fill the list even when that one fails.
     */
    private fun loadAniZip() {
        val ready = CompletableDeferred<Unit>().also { zipReady = it }
        viewModelScope.launch {
            try {
                zip = com.biaruuu.kiro.data.AniZip.load(animeId)?.info().orEmpty()
                if (zip.isEmpty()) return@launch
                val detail = _state.value.detail
                if (detail != null) {
                    publishEpisodes(detail)
                } else {
                    val base = _state.value.base ?: withContext(Dispatchers.IO) {
                        runCatching { com.biaruuu.kiro.data.Catalog.byIds(listOf(animeId))[animeId] }.getOrNull()
                    }
                    _state.update {
                        if (it.detail != null) it
                        else {
                            val known = it.base ?: base
                            val limit = known?.episodes?.takeIf { n -> n > 0 } ?: Int.MAX_VALUE
                            it.copy(base = known, episodes = releasedEpisodes(zip.filter { e -> e.number <= limit }, 0, known?.status))
                        }
                    }
                }
            } finally {
                ready.complete(Unit)
            }
        }
    }

    init {
        publishTrailers()
        cachedDetail?.let(::publishEpisodes)
        load()
    }

    private fun publishTrailers() {
        val ids = (tmdb + anilist + jikan).distinct()
        _state.update { it.copy(trailers = ids) }
    }

    /**
     * AniList knows how many episodes there are (and some names); MyAnimeList adds the real
     * names, air dates and thumbnails. Both are merged by episode number.
     */
    private fun publishEpisodes(detail: AnimeDetail) {
        mergeJob?.cancel()
        if (zip.isEmpty() && mal.isEmpty() && tmdbEps.isEmpty()) {
            _state.update { it.copy(episodes = detail.episodes) }
            return
        }
        val names = mal
        val stills = tmdbEps
        mergeJob = viewModelScope.launch {
            val episodes = withContext(Dispatchers.Default) { mergeEpisodes(detail, names, stills) }
            _state.update { it.copy(episodes = episodes) }
        }
    }

    private fun mergeEpisodes(
        detail: AnimeDetail, mal: List<EpisodeInfo>, tmdbEps: List<EpisodeInfo>,
    ): List<EpisodeInfo> {
        val base = detail.episodes
        val malBy = mal.associateBy { it.number }
        val tmdbBy = tmdbEps.associateBy { it.number }
        val baseBy = base.associateBy { it.number }
        val zipBy = zip.associateBy { it.number }
        val numbers = (zip.map { it.number } + base.map { it.number } + mal.map { it.number } + tmdbEps.map { it.number })
            .distinct().filter { n ->
                n > 0 && (detail.anime.episodes <= 0 || n <= detail.anime.episodes) &&
                    (n in baseBy || detail.anime.status == "FINISHED" ||
                        (detail.nextEpisode > n) || (zipBy[n]?.airDate ?: tmdbBy[n]?.airDate ?: malBy[n]?.airDate) != null)
            }.sorted()
        // ani.zip first; TMDB, MyAnimeList and AniList fill what it lacks. TMDB's season numbers stay for playback.
        val merged = numbers.map { n ->
            val z = zipBy[n]
            val t = tmdbBy[n]
            val m = malBy[n]
            val a = baseBy[n]
            EpisodeInfo(
                n,
                z?.title ?: t?.title ?: m?.title ?: a?.title,
                z?.thumbnailUrl ?: t?.thumbnailUrl ?: a?.thumbnailUrl ?: m?.thumbnailUrl,
                z?.durationMinutes?.takeIf { it > 0 } ?: t?.durationMinutes?.takeIf { it > 0 } ?: detail.durationMinutes,
                z?.airDate ?: a?.airDate ?: t?.airDate ?: m?.airDate,
                z?.overview ?: t?.overview, t?.providerSeason ?: 0, t?.providerEpisodeId ?: 0, t?.providerNumber ?: n,
            )
        }
        return releasedEpisodes(merged, detail.nextEpisode, detail.anime.status)
    }

    private fun loadTmdbEpisodes(detail: AnimeDetail) {
        if (tmdbEps.isNotEmpty()) return
        viewModelScope.launch {
            try {
                tmdbEps = AniListRepository.tmdbEpisodes(detail.anime, detail.startDate)
                publishEpisodes(detail)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Falls back to MyAnimeList / AniList names.
            }
        }
    }

    private fun loadEpisodeNames(malId: Int) {
        if (malId <= 0 || (namesId == malId && namesJob?.isActive == true)) return
        namesJob?.cancel()
        namesId = malId
        mal = AniListRepository.cachedEpisodes(malId).orEmpty()
        if (mal.isNotEmpty()) return
        namesJob = viewModelScope.launch {
            try {
                // MyAnimeList is only the backup for when ani.zip has nothing.
                zipReady.await()
                if (zip.isNotEmpty()) return@launch
                AniListRepository.episodeUpdates(malId).collect { names ->
                    mal = names
                    _state.value.detail?.takeIf { it.malId == malId }?.let(::publishEpisodes)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep the first page if a later page or a thumbnail failed.
            }
        }
    }

    private fun loadSimilar() {
        viewModelScope.launch {
            try {
                val list = AniListRepository.similar(animeId)
                _state.update { it.copy(similar = list) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The tab just shows an empty message.
            }
        }
    }

    private var seasonsJob: Job? = null
    private var detailRetries = 0

    /**
     * The season list is walked after the details are on screen (800 ms later, so the page itself
     * is never queued behind it), unless a saved list exists. The relations the details answer
     * already holds seed the first request. When AniList asks us to wait it retries by itself.
     */
    private fun loadSeasons() {
        if (_state.value.seasons.isNotEmpty() || seasonsJob?.isActive == true) return
        seasonsJob = viewModelScope.launch {
            if (!com.biaruuu.kiro.data.FranchiseApi.hasSaved(animeId)) {
                kotlinx.coroutines.delay(800L)
            }
            val seeds = _state.value.detail?.related?.map { it.id }.orEmpty()
            repeat(3) {
                try {
                    val list = AniListRepository.seasons(animeId, seeds)
                    _state.update { it.copy(seasons = list) }
                    return@launch
                } catch (e: CancellationException) {
                    throw e
                } catch (e: com.biaruuu.kiro.data.AniListGate.RateLimitedException) {
                    kotlinx.coroutines.delay((e.retryAtMs - System.currentTimeMillis()).coerceIn(1_000L, 60_000L) + 500L)
                } catch (_: Exception) {
                    return@launch // The dropdown just stays hidden.
                }
            }
        }
    }

    /** Page data and trailer lookups run at the same time, never one after the other. */
    fun load() {
        interrupted = false
        jikanStarted = false
        viewModelScope.coroutineContext.cancelChildren()
        _state.update { it.copy(loading = it.detail == null, error = null) }
        val baseReady = CompletableDeferred<Anime?>()
        _state.value.base?.let { baseReady.complete(it) }
        loadAniZip()

        viewModelScope.launch {
            try {
                val detail = AniListRepository.loadDetail(animeId)
                anilist = detail.trailerIds
                detailRetries = 0
                _state.update {
                    it.copy(
                        base = detail.anime, detail = detail, loading = false,
                        similar = if (it.similar.isEmpty()) detail.similar else it.similar,
                    )
                }
                baseReady.complete(detail.anime)
                loadSeasons()
                // "More like this" arrives with the details answer; ask separately only if it came without.
                if (detail.similar.isEmpty() && _state.value.similar.isEmpty()) loadSimilar()
                publishTrailers()
                loadEpisodeNames(detail.malId)
                publishEpisodes(detail)
                loadTmdbEpisodes(detail)
                loadJikanIfNeeded(detail.malId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                baseReady.complete(null)
                _state.value.detail?.let { loadEpisodeNames(it.malId); publishEpisodes(it); loadTmdbEpisodes(it) }
                // Keep showing what we already have (cached page) instead of an error screen.
                _state.update {
                    it.copy(loading = false, error = if (it.detail == null) ApiErrors.userMessage(e) else null)
                }
                // AniList asked us to wait and nothing is saved: try again by itself, three times at most.
                if (e is com.biaruuu.kiro.data.AniListGate.RateLimitedException && _state.value.detail == null && detailRetries < 3) {
                    detailRetries++
                    kotlinx.coroutines.delay((e.retryAtMs - System.currentTimeMillis()).coerceIn(1_000L, 60_000L) + 500L)
                    load()
                }
            }
        }

        // Use the catalog's MAL ID to overlap the name lookup with the Details request.
        loadEpisodeNames(_state.value.detail?.malId ?: AnimeCache.malId(animeId))
        // A saved details page already knows its seasons and "more like this".
        if (_state.value.detail != null) loadSeasons()
        if (tmdb.isEmpty()) {
            viewModelScope.launch {
                val anime = baseReady.await() ?: return@launch
                repeat(2) { attempt ->
                    try {
                        tmdb = AniListRepository.tmdbTrailers(anime)
                        publishTrailers()
                        _state.value.detail?.let { loadJikanIfNeeded(it.malId) }
                        return@launch
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // TMDB unavailable: try once more, the other sources still apply.
                        kotlinx.coroutines.delay(1_500L)
                    }
                }
            }
        }
    }


    /** Last resort when TMDB and AniList have no trailer: MyAnimeList's, retried if the lookup is throttled. */
    private fun loadJikanIfNeeded(malId: Int) {
        if (jikanStarted || malId <= 0 || tmdb.isNotEmpty() || anilist.isNotEmpty() || jikan.isNotEmpty()) return
        jikanStarted = true
        viewModelScope.launch {
            repeat(3) { attempt ->
                try {
                    jikan = AniListRepository.jikanTrailers(malId)
                    if (jikan.isNotEmpty()) {
                        publishTrailers()
                        return@launch
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
                kotlinx.coroutines.delay(1_500L * (attempt + 1))
            }
        }
    }

    class Factory(private val animeId: Int) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = DetailViewModel(animeId) as T
    }
}
