package app.couchcommander.domain

import app.football.FootballMatch
import app.football.MatchSide
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class ScoreFlashTest {
    private val kickoff = Instant.parse("2026-10-17T13:00:00Z")
    private val now = kickoff.plusSeconds(1_800)

    private fun match(home: Int?, started: Boolean = home != null, finished: Boolean = false, time: String? = null) = FootballMatch(
        id = 1,
        home = MatchSide(1, "HJK", home),
        away = MatchSide(2, "KTP", home?.let { 0 }),
        kickoffEpochMillis = kickoff.toEpochMilli(),
        started = started,
        finished = finished,
        liveTime = time,
    )

    private fun titles(before: FootballMatch, after: FootballMatch, at: Instant = now) =
        scoreFlashes(listOf(before), listOf(after), at).map { it.title }

    @Test
    fun `what happened is named`() {
        assertEquals(listOf("Kick-off"), titles(match(null), match(0)))
        assertEquals(listOf("Goal!"), titles(match(0), match(1)))
        assertEquals(listOf("Score corrected"), titles(match(1), match(0)))
        assertEquals(listOf("Half-time"), titles(match(1, time = "45′"), match(1, time = "HT")))
        assertEquals(listOf("Full time"), titles(match(1), match(1, finished = true)))
        assertEquals(emptyList<String>(), titles(match(1, time = "10′"), match(1, time = "11′")))
    }

    @Test
    fun `the goal line gives the score and minute`() {
        assertEquals("HJK 1–0 KTP · 23′", scoreFlashes(listOf(match(0)), listOf(match(1, time = "23′")), now).single().line)
    }

    @Test
    fun `old news and newly listed matches stay quiet`() {
        assertEquals(emptyList<String>(), titles(match(0), match(2, finished = true), kickoff.plusSeconds(86_400)))
        assertEquals(emptyList<ScoreFlash>(), scoreFlashes(emptyList(), listOf(match(1)), now))
    }
}
