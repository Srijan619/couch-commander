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
    fun `only the side that scored is marked as changed`() {
        val flash = scoreFlashes(listOf(match(0)), listOf(match(1, time = "23′")), now).single()
        assertEquals(FlashSide("HJK", null, score = 1, was = 0), flash.home)
        assertEquals(false, flash.away?.changed)
        assertEquals("23′", flash.minute)
    }

    @Test
    fun `followed leagues give goals only, unless muted or already a followed team's`() {
        fun titles(before: FootballMatch, after: FootballMatch, wanted: Set<Int> = setOf(7), own: Set<Long> = emptySet()) =
            leagueFlashes(mapOf(7 to listOf(before)), mapOf(7 to listOf(after)), wanted, own, now).map { it.title }

        assertEquals(listOf("Goal!"), titles(match(0), match(1)))
        assertEquals(emptyList<String>(), titles(match(null), match(0)))
        assertEquals(emptyList<String>(), titles(match(1), match(1, finished = true)))
        assertEquals(emptyList<String>(), titles(match(0), match(1), wanted = emptySet()))
        assertEquals(emptyList<String>(), titles(match(0), match(1), own = setOf(1L)))
    }

    @Test
    fun `a muted team stays quiet unless it plays another followed team`() {
        fun titles(followed: Set<Int>, muted: Set<Int>) =
            teamFlashes(listOf(match(0)), listOf(match(1)), followed, muted, now).map { it.title }

        assertEquals(listOf("Goal!"), titles(followed = setOf(1), muted = emptySet()))
        assertEquals(emptyList<String>(), titles(followed = setOf(1), muted = setOf(1)))
        assertEquals(listOf("Goal!"), titles(followed = setOf(1, 2), muted = setOf(1)))
    }

    @Test
    fun `old news and newly listed matches stay quiet`() {
        assertEquals(emptyList<String>(), titles(match(0), match(2, finished = true), kickoff.plusSeconds(86_400)))
        assertEquals(emptyList<ScoreFlash>(), scoreFlashes(emptyList(), listOf(match(1)), now))
    }
}
