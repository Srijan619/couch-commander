package app.couchcommander.domain

import app.football.FootballMatch
import app.football.MatchSide
import app.football.MatchTimes
import java.time.Instant

/** A live update worth flashing on screen: what happened, and the match as it stands. */
data class ScoreFlash(
    val title: String,
    val line: String,
    /** The two clubs and their scores, for the card; null for a plain message. */
    val home: FlashSide? = null,
    val away: FlashSide? = null,
    val minute: String? = null,
    /** The match it's about, so news of the one being watched can be left out. */
    val matchId: Long? = null,
)

/** A club on the card. [was] is its score at the last reading, so a change can be shown. */
data class FlashSide(val name: String, val badge: String?, val score: Int, val was: Int) {
    val changed: Boolean get() = score != was
}

/** What changed between two readings of the followed teams' matches. */
fun scoreFlashes(before: List<FootballMatch>, after: List<FootballMatch>, now: Instant): List<ScoreFlash> {
    val was = before.associateBy { it.id }
    return after.mapNotNull { match ->
        val old = was[match.id] ?: return@mapNotNull null
        // A result that only arrives long afterwards (the TV was off) is no longer news.
        if (!match.started || now > match.kickoff.plus(MatchTimes.STALE_AFTER)) return@mapNotNull null
        val goals = (match.home.score ?: 0) + (match.away.score ?: 0)
        val had = (old.home.score ?: 0) + (old.away.score ?: 0)
        val title = when {
            match.finished && !old.finished -> "Full time"
            !old.started -> "Kick-off"
            goals > had -> "Goal!"
            goals < had -> "Score corrected"
            match.liveTime == "HT" && old.liveTime != "HT" -> "Half-time"
            else -> return@mapNotNull null
        }
        val minute = match.liveTime?.takeIf { title == "Goal!" }?.let { " · $it" }.orEmpty()
        ScoreFlash(
            title,
            "${match.home.name} ${match.home.score ?: 0}–${match.away.score ?: 0} ${match.away.name}$minute",
            side(old.home, match.home),
            side(old.away, match.away),
            match.liveTime?.takeIf { title == "Goal!" },
            match.id,
        )
    }
}

/** The news of the followed teams' matches, leaving out those where every followed side is in [muted]. */
fun teamFlashes(
    before: List<FootballMatch>,
    after: List<FootballMatch>,
    followed: Set<Int>,
    muted: Set<Int>,
    now: Instant,
): List<ScoreFlash> {
    val wanted = followed - muted
    return scoreFlashes(before, after.filter { it.home.id in wanted || it.away.id in wanted }, now)
}

/**
 * Goals (and goals taken back) in the leagues [wanted]. A followed team's match, in [own], has its news already, and
 * one in two leagues is told once.
 */
fun leagueFlashes(
    before: Map<Int, List<FootballMatch>>,
    after: Map<Int, List<FootballMatch>>,
    wanted: Set<Int>,
    own: Set<Long>,
    now: Instant,
): List<ScoreFlash> = scoreFlashes(
    before.values.flatten().distinctBy { it.id },
    after.filterKeys { it in wanted }.values.flatten().distinctBy { it.id }.filter { it.id !in own },
    now,
).filter { it.title == "Goal!" || it.title == "Score corrected" }

private fun side(old: MatchSide, new: MatchSide) = FlashSide(new.name, new.badge, new.score ?: 0, old.score ?: 0)
