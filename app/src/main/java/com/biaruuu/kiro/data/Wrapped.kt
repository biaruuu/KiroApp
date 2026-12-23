package com.biaruuu.kiro.data

import android.content.Context
import java.time.LocalDate

/** Puts together one year's Kiro Wrapped from what is already saved for this profile. */
object Wrapped {
    /** The profile the story is about. Pictures are the saved Base64 text, or "". */
    class Who(val name: String, val avatar: String, val banner: String)

    private fun who(): Who {
        val viewer = Household.active.value
        val account = ProfileRepository.profile.value
        val main = viewer.id == "main"
        return Who(
            viewer.name.ifBlank { if (main) account.username.ifBlank { "Account" } else "Profile" },
            viewer.avatar.ifBlank { if (main) account.avatar else "" },
            viewer.banner,
        )
    }

    class Show(val id: Int, val title: String, val poster: String, val detail: String)

    class Data(
        val year: Int,
        val summary: WrappedStats.Summary,
        val shows: List<Show>,
        val completed: Int,
        val persona: String,
        val viewer: Who,
        /** Different shows with a finished episode last watched this year. */
        val showCount: Int,
    ) {
        val isEmpty get() = summary.minutes < 30 && summary.episodes == 0
    }

    /** The year to offer today, or 0 when Wrapped is not in season. */
    fun season(): Int = WrappedStats.season(LocalDate.now())

    fun load(c: Context, year: Int): Data {
        val s = WrappedStats.of(WatchStats.wrappedDays(c), year)
        val zone = java.time.ZoneId.systemDefault()
        fun inYear(at: Long) = at > 0 && java.time.Instant.ofEpochMilli(at).atZone(zone).year == year
        val completed = WatchedStore.completed(c).count { inYear(it.at) }
        val titles = WatchStats.titles(c)
        // Time per show has only been recorded since 1.0.98. Until it covers half the year,
        // rank by finished episodes instead.
        val byTime = s.animeSeconds * 2 >= s.seconds && s.anime.isNotEmpty()
        val shows = if (byTime) {
            s.anime.mapNotNull { (id, sec) ->
                titles[id]?.let { Show(id, it.first, it.second, "${maxOf(1, sec / 60)} minutes") }
            }
        } else {
            WatchedStore.watchedIn(c, ::inYear).take(5)
                .map { Show(it.id, it.title, it.poster, if (it.episodes == 1) "1 episode" else "${it.episodes} episodes") }
        }
        return Data(year, s, shows, completed, WrappedStats.persona(s), who(), maxOf(WatchedStore.watchedIn(c, ::inYear).size, shows.size))
    }

    /** Made-up numbers, so the developer can check every card without a year of history. */
    fun sample(year: Int): Data {
        val days = (0 until 164).map { i ->
            WrappedStats.Day(
                // Two weeks in a row, then every other day.
                LocalDate.of(year, 1, 1).toEpochDay() + if (i < 14) i else 14 + (i - 14) * 2,
                2000 + (i * 977) % 5200, 3, mapOf("Action" to 1500, "Fantasy" to 1100, "Comedy" to 800, "Drama" to 600, "Romance" to 400), emptyMap(),
            )
        }
        val s = WrappedStats.of(days, year)
        // Well-known shows by AniList id, so the preview has real posters and title logos from the catalog.
        val shows = listOf(
            154587 to "Frieren: Beyond Journey's End", 101922 to "Demon Slayer: Kimetsu no Yaiba", 113415 to "JUJUTSU KAISEN",
            16498 to "Attack on Titan", 21 to "ONE PIECE",
        ).mapIndexed { i, (id, t) -> Show(id, t, "", "${48 - i * 7} episodes") }
        return Data(year, s, shows, 23, WrappedStats.persona(s), who(), 37)
    }
}
