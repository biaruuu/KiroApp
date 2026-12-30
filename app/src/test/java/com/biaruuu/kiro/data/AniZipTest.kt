package com.biaruuu.kiro.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class AniZipTest {
    private val answer = JSONObject(
        """{"episodeCount":3,"mappings":{"mal_id":1},"episodes":{
        "2":{"title":{"en":"Episode 2"},"airdate":"2020-01-08"},
        "1":{"title":{"en":"Start"},"airDateUtc":"2020-01-01T15:00:00Z","runtime":24,"image":"https://x/1.jpg","overview":"Plot"},
        "3":{"title":{"x-jat":"Owari"},"airDate":"2020-01-15"},
        "S1":{"title":{"en":"Special"},"airdate":"2020-02-01"}}}""",
    )

    @Test
    fun readsEpisodesAndLeavesOutSpecials() {
        val show = AniZip.parse(7, answer)
        assertEquals(1, show.malId)
        assertEquals(listOf(1, 2, 3), show.episodes.map { it.number })
        assertEquals(listOf("Start", null, "Owari"), show.episodes.map { it.title })
        assertEquals("2020.01.01", show.info()[0].airDate)
        assertEquals("Plot", show.info()[0].overview)
        assertEquals(24, show.info()[0].durationMinutes)
    }

    @Test
    fun countsOnlyAiredEpisodes() {
        val show = AniZip.parse(7, answer)
        val secondWeek = java.time.OffsetDateTime.parse("2020-01-09T00:00:00Z").toEpochSecond()
        assertEquals(2, show.aired(secondWeek))
        assertFalse(show.settled(secondWeek))
        assertTrue(show.settled(secondWeek + 200 * 86_400L))
    }

    @Test
    fun partialDubsAreNotCalledFull() {
        val list = AniZip.parseDubs("""{"dubbed":[1,2]}""", """{"1":6,"partial":[2,3]}""")
        assertEquals(AniZip.Dub.ALL, list.of(1))
        assertEquals(AniZip.Dub.SOME, list.of(2))
        assertEquals(AniZip.Dub.SOME, list.of(3))
        assertEquals(AniZip.Dub.NONE, list.of(4))
    }
}
