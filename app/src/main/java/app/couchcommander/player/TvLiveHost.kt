package app.couchcommander.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import app.couchcommander.AppContainer
import app.iptv.ChannelHealthStore
import app.iptv.IptvChannel
import app.iptv.LiveAttempt
import app.iptv.LiveSwitch
import app.iptv.QuickChannel
import app.player.LiveHost
import app.football.FootballBoards
import android.text.format.DateFormat
import java.time.Instant
import java.time.ZoneId

/** The shared live player's view of the TV: the playlist's channels, how each has played, and the football page's logos. */
class TvLiveHost(private val container: AppContainer) : LiveHost {
    override val health: ChannelHealthStore get() = container.channelHealth

    override fun attemptsFor(channel: IptvChannel, label: String): List<LiveAttempt> =
        LiveSwitch.attempts(kept(), channel, label, health.records.value, Instant.now())

    override fun onLiveChannel(owner: Any, channel: IptvChannel?) = container.streaming.onChannel(owner, channel)

    override fun quickSwitch(channel: IptvChannel): List<QuickChannel> {
        // The followed teams' matches, then each league's, as the Channels tab marks them.
        val matches = (container.football.matches.value + container.leagues.matches.value.values.flatten()).distinctBy { it.id }
        return LiveSwitch.quick(kept(), channel, health.records.value, matches, container.watch.value, Instant.now(), ZoneId.systemDefault(), container.onAir.value)
    }

    override fun onAir(channel: IptvChannel): String? {
        // The playing feed may carry no guide id of its own; the Channels tab's copy of it, linked by name, may.
        val linked = channel.takeIf { it.epgId != null } ?: kept().firstOrNull { it.url == channel.url }
        val air = container.onAir.value.at(linked ?: return null, Instant.now()) ?: return null
        val zone = ZoneId.systemDefault()
        fun time(millis: Long) = FootballBoards.timeLabel(Instant.ofEpochMilli(millis), zone, DateFormat.is24HourFormat(container.app))
        val now = air.now?.let { "Now: ${it.title}, until ${time(it.stopEpochMillis)}" }
        val next = air.next?.let { "Next ${time(it.startEpochMillis)}: ${it.title}" }
        return listOfNotNull(now, next).joinToString(" · ").ifEmpty { null }
    }

    @Composable
    override fun ChannelLogo(url: String?, name: String, size: Dp) = app.couchcommander.ui.football.ChannelLogo(url, name, onWhite = false)

    /** Every channel the sync kept, each once. */
    private fun kept(): List<IptvChannel> = container.iptv.state.value.let { (it.popular + it.channels).distinctBy { c -> c.url } }
}
