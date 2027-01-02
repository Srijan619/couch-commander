package app.couchcommander.domain

import app.iptv.IptvChannel
import app.iptv.WatchOption
import kotlinx.coroutines.flow.MutableStateFlow

/** The live channel on screen, told by the player; the flash leaves out news of the match it shows. */
class Streaming {
    val channel = MutableStateFlow<IptvChannel?>(null)
    private var owner: Any? = null

    /** Only [owner]'s stop clears it: a channel opened over the one playing starts its player before the old one stops. */
    fun onChannel(owner: Any, channel: IptvChannel?) {
        when {
            channel != null -> { this.owner = owner; this.channel.value = channel }
            this.owner === owner -> { this.owner = null; this.channel.value = null }
        }
    }
}

/** The matches [channel] is where to watch, by [watch]: the ones whose news it would spoil. */
fun matchesOn(channel: IptvChannel?, watch: Map<Long, List<WatchOption>>): Set<Long> =
    if (channel == null) emptySet() else watch.filterValues { options -> options.any { it.channel.url == channel.url } }.keys
