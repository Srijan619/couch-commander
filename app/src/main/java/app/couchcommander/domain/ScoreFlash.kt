package app.couchcommander.domain

import app.football.FootballMatch
import app.football.MatchTimes
import java.time.Instant

/** A live update worth flashing on screen: what happened, and the match as it stands. */
data class ScoreFlash(val title: String, val line: String)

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
        ScoreFlash(title, "${match.home.name} ${match.home.score ?: 0}–${match.away.score ?: 0} ${match.away.name}$minute")
    }
}
