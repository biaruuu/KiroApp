package com.biaruuu.kiro.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The real name of an episode ("Asta and Yuno") for the History cards. Same sources, in the same
 * order, as the Details episode list: TMDB, then MyAnimeList, then AniList.
 */
object EpisodeTitles {

    private val prefix = Regex("""^\s*(?:episode|ep\.?|e)?\s*\d+\s*[-–—:.·]\s*""", RegexOption.IGNORE_CASE)
    private val justNumber = Regex("""^\s*(?:episode|ep\.?|e)?\s*\d+\s*$""", RegexOption.IGNORE_CASE)

    /** The name without a leading "Episode N" / "N." and null when nothing real is left. */
    fun clean(raw: String?, ep: Int): String? {
        var s = raw?.trim().orEmpty()
        if (s.isEmpty() || justNumber.matches(s)) return null
        s = prefix.replace(s, "").trim()
        if (s.isEmpty() || justNumber.matches(s)) return null
        return s
    }

    private fun pick(list: List<EpisodeInfo>?, ep: Int): String? =
        list?.firstOrNull { it.number == ep }?.let { clean(it.title, ep) }

    fun cached(animeId: Int, ep: Int): String? {
        pick(AniListRepository.cachedTmdbEpisodes(animeId), ep)?.let { return it }
        val detail = AniListRepository.cachedDetail(animeId)
        if (detail != null && detail.malId > 0) {
            pick(AniListRepository.cachedEpisodes(detail.malId), ep)?.let { return it }
        }
        return pick(detail?.episodes, ep)
    }

    /** Looks the name up (network if needed). Null when no source has one. Never throws. */
    suspend fun load(animeId: Int, ep: Int): String? {
        cached(animeId, ep)?.let { return it }
        return try {
            withTimeoutOrNull(6_000L) {
                val detail = AniListRepository.loadDetail(animeId)
                try {
                    pick(AniListRepository.tmdbEpisodes(detail.anime, detail.startDate), ep)?.let { return@withTimeoutOrNull it }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
                if (detail.malId > 0) {
                    try {
                        pick(AniListRepository.episodes(detail.malId), ep)?.let { return@withTimeoutOrNull it }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                    }
                }
                pick(detail.episodes, ep)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
}
