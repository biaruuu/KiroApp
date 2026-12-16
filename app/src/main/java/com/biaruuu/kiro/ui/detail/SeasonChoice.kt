package com.biaruuu.kiro.ui.detail

import com.biaruuu.kiro.data.Anime
import com.biaruuu.kiro.data.EpisodeInfo
import com.biaruuu.kiro.data.SeasonEntry

/** The media ID and absolute episode number remain the storage and stream keys.
 * A provider season within a continuous media entry changes only the visible range and numbering. */
internal data class SeasonKey(val animeId: Int, val providerSeason: Int = 0, val first: Int = 1)

internal data class SeasonChoice(
    val key: SeasonKey,
    val name: String,
    val count: Int,
    val last: Int = Int.MAX_VALUE,
) {
    fun contains(number: Int) = number in key.first..last
    fun display(number: Int) = number - key.first + 1
}

private val seasonNumber = Regex("""(?i)\b(?:season\s*(\d+)|(\d+)(?:st|nd|rd|th)\s+season|s(\d+))\b""")
private val partNumber = Regex("""(?i)\b(?:part|cour)\s*(\d+)\b""")
private val finalSeason = Regex("""(?i)\b(?:the\s+)?final season\b""")
private val recap = Regex("""(?i)\b(?:recap|summary|compilation)\b""")

private fun seasonLabel(title: String, format: String?, first: Boolean): String {
    val number = seasonNumber.find(title)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }
    val part = partNumber.find(title)?.groupValues?.get(1)
    val label = when {
        recap.containsMatchIn(title) -> return "Recap · $title"
        format == "MOVIE" -> return "Movie · $title"
        format == "OVA" -> return "SP: OVA · $title"
        format == "SPECIAL" -> return "SP: Special · $title"
        finalSeason.containsMatchIn(title) -> "Final Season"
        number != null -> "Season $number"
        first && format in listOf("TV", "TV_SHORT", "ONA") -> "Season 1"
        else -> return title
    }
    return if (part != null) "$label Part $part" else label
}

internal fun seasonChoices(
    anime: Anime, entries: List<SeasonEntry>, episodes: List<EpisodeInfo>,
    previous: List<SeasonChoice>,
): List<SeasonChoice> {
    val currentCount = episodes.size
    val parts = episodes.groupBy { it.providerSeason }
    val ranges = if (parts.size > 1 && 0 !in parts && currentCount == anime.episodes &&
        episodes.withIndex().all { (i, ep) -> ep.number == i + 1 } &&
        parts.values.all { group -> group.withIndex().all { (i, ep) -> ep.providerNumber == i + 1 } }
    ) {
        parts.map { (season, group) ->
            SeasonChoice(SeasonKey(anime.id, season, group.first().number), "Season $season",
                group.size, group.last().number)
        }
    } else emptyList()

    val known = previous.groupBy { it.key.animeId }
    val source = if (entries.any { it.id == anime.id }) entries else entries +
        SeasonEntry(anime.id, anime.displayTitle, 0, currentCount, anime.format.orEmpty())
    val first = source.firstOrNull { it.format in listOf("TV", "TV_SHORT", "ONA") && !recap.containsMatchIn(it.title) }
    val options = source.flatMap { entry ->
        val prior = known[entry.id].orEmpty()
        when {
            entry.id == anime.id && ranges.isNotEmpty() -> ranges
            prior.size > 1 -> prior
            prior.isNotEmpty() && (entry.id != anime.id || entries.isEmpty()) ->
                if (entry.id == anime.id && currentCount > 0) listOf(prior.first().copy(count = currentCount)) else prior
            else -> listOf(SeasonChoice(SeasonKey(entry.id),
                seasonLabel(entry.title, entry.format, first == entry && (entries.isNotEmpty() || previous.isEmpty())),
                if (entry.id == anime.id && currentCount > 0) currentCount else entry.episodes))
        }
    }
    // Reopening an OVA can yield fewer links than the original franchise traversal.
    val byId = known + options.groupBy { it.key.animeId }
    val order = if (source.size >= known.size) source.map { it.id } else known.keys.toList()
    val sorted = (order + byId.keys).distinct().flatMap { byId[it].orEmpty() }
    val duplicates = sorted.groupingBy { it.name }.eachCount()
    return sorted.map { choice ->
        val title = entries.firstOrNull { it.id == choice.key.animeId }?.title
        if (duplicates[choice.name] == 1 || title == null) choice else choice.copy(name = "${choice.name} · $title")
    }
}
