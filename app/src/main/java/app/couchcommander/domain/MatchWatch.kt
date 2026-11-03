package app.couchcommander.domain

import app.couchcommander.player.WatchAttempt
import app.iptv.ChannelRecord
import app.iptv.MatchChannels
import app.iptv.MatchChips
import app.iptv.WatchOption
import java.time.Instant

/**
 * Which channels to offer for a match and in what order (iptv-core's [MatchChannels], shared with the phone), as the
 * player's attempts.
 */
object MatchWatch {
    /** How many channels the player works through before giving up (15 s each at worst). */
    const val MAX_ATTEMPTS = MatchChannels.MAX_ATTEMPTS

    fun chips(options: List<WatchOption>, health: Map<String, ChannelRecord>, home: String?, now: Instant): MatchChips =
        MatchChannels.chips(options, health, home, now)

    /** Pressing a channel tries it first, then the other providers, then every other feed for the match. */
    fun attempts(chips: MatchChips, first: WatchOption): List<WatchAttempt> =
        MatchChannels.attempts(chips, first).map { WatchAttempt(MatchChannels.label(it), it.channel, event = it.score == 3) }
}
