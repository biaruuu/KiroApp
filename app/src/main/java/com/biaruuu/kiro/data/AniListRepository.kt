package com.biaruuu.kiro.data

import com.biaruuu.kiro.core.NativeCore
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.Flow
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class NewEpisode(val anime: Anime, val airedAtSec: Long, val episode: Int, val tags: List<String>)
data class NewEpisodesPage(val items: List<NewEpisode>, val hasNext: Boolean)

/**
 * Coroutine adapter over the Java [AniListApi]. All networking and JSON parsing lives in Java;
 * this file only turns its callbacks into suspend functions for the Kotlin UI layer.
 */
object AniListRepository {

    suspend fun loadHome(): HomeContent {
        val (season, year) = NativeCore.currentSeason()
        return await<HomeContent> { callback -> AniListApi.loadHome(season, year, callback) }
    }

    suspend fun loadHomeGroup(group: Int): List<HomeSection> =
        await { callback -> AniListApi.loadHomeMore(group, callback) }

    suspend fun search(
        query: String, genre: String?, sort: SortOrder, page: Int,
        formats: List<String>? = null, statuses: List<String>? = null,
        season: String? = null, seasonYear: Int = 0, perPage: Int = 0,
    ): SearchResult =
        await<SearchResult> { callback -> AniListApi.search(query, genre, sort, page, formats, statuses, season, seasonYear, perPage, callback) }

    suspend fun genrePage(
        page: Int, genres: List<String>, tags: List<String>, sort: SortOrder,
        formats: List<String>, ids: List<Int>,
    ): SearchResult = await { callback ->
        AniListApi.genrePage(page, genres, tags, sort, formats, ids, callback)
    }

    // Reuse the exact time bounds for the list cache lifetime. The POST body is the disk cache key.
    private var lastWindowEnd = 0L

    @Synchronized
    fun episodeWindowEnd(): Long {
        val now = System.currentTimeMillis() / 1000
        if (now - lastWindowEnd !in 0L until AniListApi.LIST_TTL_MS / 1000) lastWindowEnd = now
        return lastWindowEnd
    }

    suspend fun newEpisodes(page: Int, toEpochSec: Long): NewEpisodesPage =
        await { callback -> AniListApi.newEpisodes(page, toEpochSec - 30 * 86400L, toEpochSec, callback) }

    // Kept for the whole session: reopening an anime shows instantly, then refreshes.
    private val detailCache = java.util.concurrent.ConcurrentHashMap<Int, AnimeDetail>()
    private val tmdbCache = java.util.concurrent.ConcurrentHashMap<Int, List<String>>()

    fun cachedDetail(id: Int): AnimeDetail? = detailCache[id]
    fun cachedTmdbTrailers(id: Int): List<String>? = tmdbCache[id]

    suspend fun loadDetail(id: Int): AnimeDetail =
        await<AnimeDetail> { callback -> AniListApi.loadDetail(id, callback) }
            .also { detailCache[id] = it }

    private val seasonCache = java.util.concurrent.ConcurrentHashMap<Int, List<SeasonEntry>>()
    private val episodeCache = java.util.concurrent.ConcurrentHashMap<Int, List<EpisodeInfo>>()

    fun cachedSeasons(id: Int): List<SeasonEntry>? = seasonCache[id]
    fun cachedEpisodes(malId: Int): List<EpisodeInfo>? = episodeCache[malId]

    suspend fun similar(id: Int): List<Anime> =
        await<List<Anime>> { callback -> AniListApi.loadSimilar(id, callback) }

    suspend fun seasons(id: Int, seedIds: List<Int>? = null): List<SeasonEntry> =
        await<List<SeasonEntry>> { callback -> FranchiseApi.load(id, seedIds, callback) }
            .also { seasonCache[id] = it }

    suspend fun episodes(malId: Int): List<EpisodeInfo> =
        await<List<EpisodeInfo>> { callback -> EpisodeApi.load(malId, callback) }
            .also { if (it.isNotEmpty()) episodeCache[malId] = it }

    /** Show the first page while the remaining names and artwork load. Only cache the final list. */
    fun episodeUpdates(malId: Int): Flow<List<EpisodeInfo>> = callbackFlow {
        val handle = EpisodeApi.load(malId, { trySend(it) }, object : AniListApi.Callback<List<EpisodeInfo>> {
            override fun onSuccess(result: List<EpisodeInfo>) {
                if (result.isNotEmpty()) episodeCache[malId] = result
                trySend(result)
                close()
            }

            override fun onError(error: Exception) { close(error) }
        })
        awaitClose { handle.cancel() }
    }

    private val tmdbEpisodeCache = java.util.concurrent.ConcurrentHashMap<Int, List<EpisodeInfo>>()

    fun cachedTmdbEpisodes(id: Int): List<EpisodeInfo>? = tmdbEpisodeCache[id]

    suspend fun tmdbEpisodes(anime: Anime, startDate: String): List<EpisodeInfo> =
        await<List<EpisodeInfo>> { callback -> TrailerApi.findTmdbEpisodes(anime, startDate, callback) }
            .also { if (it.isNotEmpty()) tmdbEpisodeCache[anime.id] = it }

    suspend fun tmdbTrailers(anime: Anime): List<String> =
        await<List<String>> { callback -> TrailerApi.findTmdb(anime, callback) }
            .also { if (it.isNotEmpty()) tmdbCache[anime.id] = it }

    private val metaCache = java.util.concurrent.ConcurrentHashMap<Int, TmdbMeta>()

    /** Cached title logo / score / age rating of an anime. */
    fun cachedMeta(animeId: Int): TmdbMeta? = metaCache[animeId] ?: Catalog.cachedMeta(animeId)

    /** Kiro's own database first (title logo already saved there), then TMDB. Whatever TMDB gives is saved for everyone. */
    suspend fun tmdbMeta(anime: Anime): TmdbMeta =
        metaCache[anime.id] ?: Catalog.metaFor(anime.id)?.also { metaCache[anime.id] = it }
            ?: await<TmdbMeta> { callback -> TrailerApi.findTmdbMeta(anime, callback) }
                .also { if (it !== TmdbMeta.EMPTY) metaCache[anime.id] = it }

    suspend fun jikanTrailers(malId: Int): List<String> =
        await<List<String>> { callback -> TrailerApi.findJikan(malId, callback) }

    private suspend fun <T : Any> await(
        start: (AniListApi.Callback<T>) -> AniListApi.Cancelable,
    ): T = suspendCancellableCoroutine { cont ->
        val handle = start(object : AniListApi.Callback<T> {
            override fun onSuccess(result: T) {
                if (cont.isActive) cont.resume(result)
            }

            override fun onError(error: Exception) {
                if (cont.isActive) cont.resumeWithException(error)
            }
        })
        cont.invokeOnCancellation { handle.cancel() }
    }
}
