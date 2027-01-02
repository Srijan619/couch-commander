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
        return LiveSwitch.quick(kept(), channel, health.records.value, matches, container.watch.value, Instant.now(), ZoneId.systemDefault())
    }

    @Composable
    override fun ChannelLogo(url: String?, name: String, size: Dp) = app.couchcommander.ui.football.ChannelLogo(url, name, onWhite = false)

    /** Every channel the sync kept, each once. */
    private fun kept(): List<IptvChannel> = container.iptv.state.value.let { (it.popular + it.channels).distinctBy { c -> c.url } }
}
