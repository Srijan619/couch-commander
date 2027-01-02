package app.couchcommander

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.provider.Settings
import android.util.Xml
import androidx.compose.ui.graphics.asAndroidBitmap
import app.couchcommander.data.ConfigRepository
import app.couchcommander.data.apps.AppRepository
import app.couchcommander.data.art.ArtRepository
import app.couchcommander.data.inputs.InputRepository
import app.couchcommander.data.iptv.ChannelLogos
import app.couchcommander.data.iptv.IptvSourceStore
import app.couchcommander.data.media.ForYou
import app.couchcommander.data.media.KeystoreSessionStore
import app.couchcommander.data.media.KeystoreTraktTokenStore
import app.couchcommander.data.media.MediaRepository
import app.couchcommander.data.media.RemoteImages
import app.couchcommander.data.media.TmdbAccount
import app.couchcommander.data.media.TraktScrobbler
import app.couchcommander.domain.FlashSide
import app.couchcommander.domain.ScoreFlash
import app.couchcommander.domain.Streaming
import app.couchcommander.domain.leagueFlashes
import app.couchcommander.domain.matchesOn
import app.couchcommander.domain.teamFlashes
import app.couchcommander.player.TvLiveHost
import app.couchcommander.player.TvPlayerHost
import app.couchcommander.remote.PairActivity
import app.couchcommander.remote.Pairing
import app.couchcommander.remote.RemoteApi
import app.couchcommander.remote.RemoteLibrary
import app.couchcommander.remote.RemoteServer
import app.couchcommander.remote.RemoteTokens
import app.couchcommander.system.FlashOverlay
import app.football.FootballRepository
import app.football.FootballTeam
import app.football.LeagueRepository
import app.iptv.ChannelHealthStore
import app.iptv.ContinueWatching
import app.iptv.IptvRepository
import app.iptv.OnAir
import app.iptv.IptvSource
import app.iptv.IptvState
import app.iptv.TraktContinue
import app.iptv.VodRepository
import app.iptv.WatchFinder
import app.iptv.WatchOption
import app.iptv.matchNumbers
import app.media.MediaKind
import app.media.TmdbAccountRepository
import app.media.subtitles.OpenSubtitles
import app.media.trakt.Trakt
import app.player.LiveHost
import app.player.LiveHostProvider
import app.player.PlayerHost
import app.player.PlayerHostProvider
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Hand-written dependency container, shared by the launcher and the screensaver (same process). */
class AppContainer(val app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val config = ConfigRepository(app.filesDir, scope)
    val apps = AppRepository(app, scope)
    val art = ArtRepository(app, config.config, scope)
    // Live scores come only from the relay's pushes: a missed one is left missed rather than polled for.
    val football = FootballRepository(app.filesDir, poll = false)
    val leagues = LeagueRepository(app.filesDir, poll = false)
    /** True while the football page is on screen: league scores are only kept live for someone looking. */
    val footballPageOpen = MutableStateFlow(false)
    val inputs = InputRepository(app)
    val iptvSource = IptvSourceStore(app.filesDir)
    val iptv = IptvRepository(app.filesDir, newParser = { Xml.newPullParser() })
    /** The panel's films and series, for Play on the Movies and TV page. */
    val vod = VodRepository(app.filesDir, onLoaded = { ms -> android.util.Log.i("Iptv", "vod catalogue loaded in $ms ms") }, seasonsOf = { media.details(it)?.seasonList })
    val channelHealth = ChannelHealthStore(app.filesDir)
    val logos = ChannelLogos(app.cacheDir)
    private val http = HttpClient(OkHttp) {
        install(HttpTimeout) {
            requestTimeoutMillis = 60_000
            connectTimeoutMillis = 15_000
        }
    }
    val media = MediaRepository(app.filesDir, http, BuildConfig.TMDB_API_KEY)
    /** Subtitles for the player's "Search online"; null without an API key, which leaves that out. */
    val subtitles = BuildConfig.OPENSUBTITLES_API_KEY.takeIf { it.isNotBlank() }
        ?.let { OpenSubtitles(http, it, "CouchCommander/0.1.0") }
    val images = RemoteImages(app.cacheDir)
    /** Films and series played lately, for the Movies and TV page's Continue shelf. */
    val played = ContinueWatching(app.filesDir)
    /** The user's TMDB account (watchlist, favourites, ratings), signed in from a phone. */
    val tmdb = TmdbAccount(TmdbAccountRepository(http, BuildConfig.TMDB_API_KEY), KeystoreSessionStore(app.filesDir), scope)
    val traktStore = KeystoreTraktTokenStore(app.filesDir)
    val trakt = Trakt(http, BuildConfig.TRAKT_CLIENT_ID, traktStore, userAgent = "CouchCommander/0.1.0")
    val traktScrobbler = TraktScrobbler(app.filesDir, trakt, scope)
    /** Films and episodes left partway on the phone (or anywhere on the Trakt account), onto [played]. */
    val traktContinue = TraktContinue(trakt, played, vod, { iptvSource.source.value }, media::details, media::episodes)
    /** Trakt's recommendations, for the "For you" shelf, and what's been watched. */
    val forYou = ForYou(app.filesDir, trakt, { kind, id -> media.details(kind, id) })
    /** Phones paired to play on the TV (see RemoteApi). */
    val remoteTokens = RemoteTokens(app.filesDir)
    val pairing = Pairing(remoteTokens)
    /** True while the Movies and TV page is on screen: its shelves are refreshed then if they're old. */
    val mediaPageOpen = MutableStateFlow(false)

    /** What each Channels tab channel shows now and next; built again only when a sync brings a new guide. */
    val onAir: StateFlow<OnAir> = iptv.state.map { it.schedule }.distinctUntilChanged().map { OnAir(it) }
        .stateIn(scope, SharingStarted.Eagerly, OnAir(emptyList()))

    /** The live channel being watched, so the flash doesn't give away its match. */
    val streaming = Streaming()

    /** Where each upcoming match of a followed team or league is on, by match id; empty without a playlist. */
    val watch: StateFlow<Map<Long, List<WatchOption>>> =
        combine(football.matches, leagues.matches, iptv.state) { matches, byLeague, state ->
            // A league page holds two months of fixtures; only the next couple of days can be in the guide's window.
            val soon = Instant.now().plus(LEAGUE_WATCH_AHEAD)
            val leagueMatches = byLeague.values.flatten().filter { it.kickoff.isBefore(soon) }
            WatchFinder.find((matches + leagueMatches).distinctBy { it.id }, state.channels, state.programmes)
        }.stateIn(scope, SharingStarted.Eagerly, emptyMap())

    /** The guide is searched for the followed teams and every team in the followed leagues. */
    private val guideTeams: Flow<List<FootballTeam>> =
        combine(config.config.map { it.footballTeams }, leagues.teams) { own, inLeagues -> (own + inLeagues).distinctBy { it.id } }
            .distinctUntilChanged()

    /** Sets (or with null, forgets) the playlist and syncs straight away; from settings and the adb receiver. */
    /** The followed leagues whose goals should pop up. */
    private fun alertLeagues(): Set<Int> = config.config.value.let { c ->
        if (c.flashScores) c.footballLeagues.map { it.id }.toSet() - c.mutedLeagues else emptySet()
    }

    fun setPlaylist(source: IptvSource?) {
        scope.launch {
            withContext(Dispatchers.IO) { iptvSource.set(source) }
            syncPlaylist()
        }
    }

    suspend fun syncPlaylist(): IptvState =
        iptv.refresh(iptvSource.source.value, (config.config.value.footballTeams + leagues.teams.value).distinctBy { it.id }, Instant.now(), force = true)

    init {
        scope.launch {
            trakt.load()
            traktScrobbler.flush()
            traktContinue.pull()
        }
        scope.launch { traktContinue.followRemovals() }
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        runCatching {
            cm?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    scope.launch { traktScrobbler.flush() }
                }
            })
        }
        // Both pages' shelves at start and each time the page opens or closes; the repository only fetches them
        // when they're more than a few hours old.
        scope.launch {
            mediaPageOpen.collect { open ->
                MediaKind.entries.forEach { kind -> launch { media.refresh(kind, Instant.now()) } }
                if (open) launch { traktContinue.pull() }
            }
        }
        // The playlist's catalogue is read once the page is up, so Play doesn't wait for it on the first title opened.
        scope.launch {
            combine(mediaPageOpen, iptvSource.source) { open, source -> open && source is IptvSource.Xtream }.collectLatest { wanted ->
                if (!wanted) return@collectLatest
                delay(CATALOGUE_WARM_DELAY_MS)
                vod.warm()
            }
        }
        // Picks and watched films each time the page opens, after signing in or out of Trakt, and when something joins
        // or leaves Continue (played to the end, say). The picks themselves are only asked for once a day.
        scope.launch {
            val continued = played.all.map { all -> all.map { it.title.kind to it.title.id }.toSet() }.distinctUntilChanged()
            combine(mediaPageOpen, trakt.username, continued) { open, user, titles -> Triple(open, user, titles) }
                .collect { forYou.refresh(Instant.now()) }
        }
        // The account's watchlist and favourites each time the page opens while signed in (a phone or another app
        // may have changed them), and as soon as the saved session is read.
        scope.launch {
            tmdb.load()
            combine(mediaPageOpen, tmdb.session) { open, session -> open && session != null }.collectLatest { refresh ->
                if (refresh) MediaKind.entries.forEach { kind -> launch { tmdb.refreshLists(kind) } }
            }
        }
        // Checks once a minute; the repository only goes to the network when fixtures are due, so this costs nothing
        // between times.
        scope.launch {
            config.config.map { it.footballTeams }.distinctUntilChanged().collectLatest { teams ->
                if (teams.isEmpty()) {
                    // Forgets the old teams' matches, so they don't keep the live connection open.
                    football.refresh(teams, Instant.now())
                    return@collectLatest
                }
                while (true) {
                    football.refresh(teams, Instant.now())
                    delay(FOOTBALL_TICK_MS)
                }
            }
        }
        // Goals as they happen: one connection, for the followed teams, the leagues whose goals are wanted and, while
        // the football page is open, every followed league.
        scope.launch {
            football.listen(
                alsoWanted = { now ->
                    val shown = if (footballPageOpen.value) config.config.value.footballLeagues.map { it.id }.toSet() else emptySet()
                    leagues.playing(alertLeagues() + shown, now)
                },
                also = leagues::push,
            )
        }
        // Live news over whatever is on screen. Switching it on shows a sample, so it's plain what will appear.
        scope.launch {
            val overlay = FlashOverlay(app) { logos.load(it)?.image?.asAndroidBitmap() }
            config.config.map { it.flashScores }.distinctUntilChanged().drop(1).filter { it }
                .collect { overlay.show(
                    ScoreFlash(
                        "Flash live updates is on", "Goals will appear like this",
                        FlashSide("Home side", null, score = 1, was = 0), FlashSide("Away side", null, score = 0, was = 0),
                    ),
                ) }
        }
        scope.launch {
            val overlay = FlashOverlay(app) { logos.load(it)?.image?.asAndroidBitmap() }
            var before = football.matches.value
            var leaguesBefore = leagues.matches.value
            combine(football.matches, leagues.matches) { own, inLeagues -> own to inLeagues }.collect { (own, inLeagues) ->
                val now = Instant.now()
                val c = config.config.value
                val news = teamFlashes(before, own, c.footballTeams.map { it.id }.toSet(), c.mutedTeams, now) +
                    leagueFlashes(leaguesBefore, inLeagues, alertLeagues(), own.map { it.id }.toSet(), now)
                before = own
                leaguesBefore = inLeagues
                val watching = matchesOn(streaming.channel.value, watch.value)
                if (c.flashScores) news.filter { it.matchId !in watching }.forEach { overlay.show(it) }
            }
        }
        // League pages every 12 hours, sooner with the football page open once a result is due. With no leagues, one pass forgets the old ones (and their teams in the guide).
        scope.launch {
            val followed = config.config.map { it.footballLeagues }.distinctUntilChanged()
            combine(followed, footballPageOpen) { l, open -> l to open }.collectLatest { (l, open) ->
                while (true) {
                    leagues.refresh(l, Instant.now(), ZoneId.systemDefault(), live = open)
                    if (l.isEmpty()) break
                    delay(FOOTBALL_TICK_MS)
                }
            }
        }
        // The repository syncs only when due (twice a day, or when the source or teams change); a team change
        // matters because only guide entries naming the followed teams (and the followed leagues' teams) are kept.
        scope.launch {
            combine(iptvSource.source, guideTeams) { source, t -> source to t }.collectLatest { (source, t) ->
                while (true) {
                    iptv.refresh(source, t, Instant.now())
                    if (source == null) break
                    delay(IPTV_TICK_MS)
                }
            }
        }
        // The film and series catalogue once a day; it only changes with the playlist, not with the teams. The first
        // check waits a few minutes: a sync keeps a core and the garbage collector busy for a minute or more, which
        // would make the pages stutter just as someone starts using them. A new playlist syncs at once.
        scope.launch {
            var starting = true
            iptvSource.source.collectLatest { source ->
                if (starting) {
                    starting = false
                    delay(VOD_START_DELAY_MS)
                    played.matchNumbers(vod, source)
                }
                while (true) {
                    vod.refresh(source, Instant.now())
                    if (source == null) break
                    delay(IPTV_TICK_MS)
                }
            }
        }
    }
}

private const val FOOTBALL_TICK_MS = 60_000L
private const val IPTV_TICK_MS = 30 * 60_000L
private const val VOD_START_DELAY_MS = 3 * 60_000L
private val LEAGUE_WATCH_AHEAD: Duration = Duration.ofDays(2)

class LauncherApp : Application(), PlayerHostProvider, LiveHostProvider {
    lateinit var container: AppContainer
        private set

    /** What the shared player (player-core) plays from, and who it tells what's playing. */
    override val playerHost: PlayerHost by lazy { TvPlayerHost(container) }

    /** What the shared live player falls back on and offers to switch to. */
    override val liveHost: LiveHost by lazy { TvLiveHost(container) }

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        startRemote()
    }

    /** Lets a paired phone (Garbled) play a title here: see RemoteApi. */
    private fun startRemote() {
        val name = { Settings.Global.getString(contentResolver, Settings.Global.DEVICE_NAME)?.takeIf { it.isNotBlank() } ?: Build.MODEL }
        val api = RemoteApi(RemoteLibrary(this, container), container.pairing, container.remoteTokens, name) {
            startActivity(Intent(this, PairActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        RemoteServer(this, api, name).start()
    }
}

/** Lets the page draw and settle first: reading the catalogue keeps the TV busy. */
private const val CATALOGUE_WARM_DELAY_MS = 1_500L
