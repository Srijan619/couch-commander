package app.couchcommander.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.Image
import androidx.compose.ui.unit.dp
import app.couchcommander.ui.media.rememberRemoteImage
import app.media.TitleCredit
import app.couchcommander.AppContainer
import app.iptv.ContinueWatching
import app.iptv.IptvSource
import app.iptv.VodPlay
import app.iptv.VodRepository
import app.media.MovieDetails
import app.media.subtitles.OpenSubtitles
import app.media.trakt.TraktScrobble
import app.player.NowPlaying
import app.player.PlayerHost

/** The shared player's view of the TV: the playlist and Continue, TMDB's episode names, Trakt, and `/now`. */
class TvPlayerHost(private val container: AppContainer) : PlayerHost {
    override val source: IptvSource.Xtream? get() = container.iptvSource.source.value as? IptvSource.Xtream
    override val vod: VodRepository get() = container.vod
    override val played: ContinueWatching get() = container.played
    override val subtitles: OpenSubtitles? get() = container.subtitles
    override val audioLanguage: String? get() = container.config.config.value.audioLanguage
    override val subtitleLanguage: String? get() = container.config.config.value.subtitleLanguage

    override suspend fun episodeNames(title: MovieDetails, season: Int): Map<Int, String> =
        container.media.episodes(title, season)?.associate { it.number to it.title }.orEmpty()

    override suspend fun imdbId(title: MovieDetails): String? = container.media.imdbId(title)

    override suspend fun cast(title: MovieDetails, season: Int?, episode: Int?): List<TitleCredit> =
        container.media.cast(title, season, episode)

    @Composable
    override fun CastPhoto(url: String?, name: String, modifier: Modifier) {
        // The initial shows until the photo covers it, and stays when there is none.
        Box(modifier.background(Color(0xFF3A3A3C)), contentAlignment = Alignment.Center) {
            Text(name.take(1), color = Color.White)
            rememberRemoteImage(url, 40.dp)?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        }
    }

    override fun onScrobble(moment: TraktScrobble, play: VodPlay, progress: Float) =
        container.traktScrobbler.report(moment, play.traktItem, progress)

    override fun onNowPlaying(owner: Any, now: NowPlaying?) {
        if (now == null) return LivePlayback.clear(owner)
        LivePlayback.publish(LivePlayback.Snapshot(owner, now.play, now.positionMs, now.durationMs, now.playing, now.advancing, now.atElapsed))
    }
}
