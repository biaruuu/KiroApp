package com.biaruuu.kiro.ui.search

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import com.biaruuu.kiro.data.AniListRepository
import com.biaruuu.kiro.data.Anime
import com.biaruuu.kiro.data.ApiErrors
import com.biaruuu.kiro.data.NewEpisode
import com.biaruuu.kiro.data.NewEpisodesPage
import com.biaruuu.kiro.data.SortOrder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class GenreRequest(
    val parent: String,
    val related: String? = null,
    val sort: SortOrder = SortOrder.POPULARITY,
    val format: Int = 0,
    val language: Int = 0,
    val dubIds: Set<Int> = emptySet(),
) {
    private val names = listOfNotNull(parent, related)
    val genres = names.filterNot { it in genreTags }
    val tags = names.mapNotNull { genreTags[it] }
    val formats = when (format) {
        1 -> SERIES_FORMATS
        2 -> MOVIE_FORMATS
        else -> emptyList()
    }

    fun accepts(item: NewEpisode): Boolean =
        item.anime.genres.containsAll(genres) && item.tags.containsAll(tags) &&
            (formats.isEmpty() || item.anime.format.orEmpty() in formats) &&
            (language != 2 || item.anime.id in dubIds)
}

internal fun GenreDefinition.shelves() = listOf(
    GenreRequest(name), GenreRequest(name, sort = SortOrder.RECENT),
) + related.map { GenreRequest(name, it) }

internal data class GenreFeed(
    val items: List<Anime> = emptyList(),
    val episodes: List<NewEpisode> = emptyList(),
    val page: Int = 0,
    val hasNext: Boolean = true,
    val loading: Boolean = false,
    val error: String? = null,
    val windowEnd: Long = 0L,
)

/** Loads run in the calling screen's coroutine scope, so leaving a genre cancels outstanding calls. */
internal class GenreDiscoveryViewModel : ViewModel() {
    private val _feeds = MutableStateFlow<Map<GenreRequest, GenreFeed>>(emptyMap())
    val feeds = _feeds.asStateFlow()
    private val schedulePages = mutableMapOf<Pair<Long, Int>, NewEpisodesPage>()
    private val pacing = Mutex()
    private val active = mutableMapOf<GenreRequest, Mutex>()
    private var nextStart = 0L

    // Pace uncached pages, including long scans for rare tags.
    private suspend fun awaitSlot() = pacing.withLock {
        while (nextStart > SystemClock.elapsedRealtime()) delay(nextStart - SystemClock.elapsedRealtime())
        nextStart = SystemClock.elapsedRealtime() + 2100L
    }

    private fun publish(request: GenreRequest, feed: GenreFeed) {
        val updated = _feeds.value.toMutableMap()
        updated.remove(request)
        updated[request] = feed
        if (updated.size > 36) updated.entries.firstOrNull { !it.value.loading }?.let { updated.remove(it.key) }
        _feeds.value = updated
    }

    suspend fun load(request: GenreRequest, more: Boolean = false) {
        // A View All screen can take over a shelf while its cancelled job is unwinding.
        val lock = active.getOrPut(request) { Mutex() }
        try {
            lock.withLock { loadPages(request, more) }
        } finally {
            if (!lock.isLocked) active.remove(request, lock)
        }
    }

    private suspend fun loadPages(request: GenreRequest, more: Boolean) {
        var feed = _feeds.value[request] ?: GenreFeed()
        val recent = request.sort == SortOrder.RECENT
        val end = AniListRepository.episodeWindowEnd()
        if (feed.windowEnd == 0L || (!more && feed.windowEnd != end)) feed = GenreFeed(windowEnd = end)
        if (!feed.hasNext || (!more && feed.items.size >= 12 && feed.error == null)) return
        if (request.language == 2 && request.dubIds.isEmpty()) {
            publish(request, feed.copy(hasNext = false))
            return
        }
        val target = if (more) feed.items.size + 12 else 12
        val seen = feed.items.mapTo(HashSet()) { it.id }
        feed = feed.copy(loading = true, error = null)
        publish(request, feed)
        try {
            while (feed.hasNext && feed.items.size < target) {
                val page = feed.page + 1
                feed = if (recent) {
                    val key = feed.windowEnd to page
                    val result = schedulePages[key] ?: run {
                        awaitSlot()
                        AniListRepository.newEpisodes(page, feed.windowEnd).also { response ->
                            schedulePages.keys.removeAll { it.first != feed.windowEnd }
                            schedulePages[key] = response
                        }
                    }
                    val matches = result.items.filter { request.accepts(it) && seen.add(it.anime.id) }
                    feed.copy(page = page, hasNext = result.hasNext,
                        items = feed.items + matches.map { it.anime }, episodes = feed.episodes + matches)
                } else {
                    awaitSlot()
                    val result = AniListRepository.genrePage(page, request.genres, request.tags,
                        request.sort, request.formats, request.dubIds.sorted())
                    feed.copy(page = page, hasNext = result.hasNext(),
                        items = feed.items + result.items.filter { seen.add(it.id) })
                }
                publish(request, feed)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (error.message?.contains("rate limiting") == true) nextStart = SystemClock.elapsedRealtime() + 60_000L
            feed = feed.copy(error = ApiErrors.userMessage(error))
        } finally {
            publish(request, feed.copy(loading = false))
        }
    }
}
