package app.couchcommander.ui.media

import androidx.compose.foundation.focusable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import app.couchcommander.data.media.Seen
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import android.view.KeyEvent
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.couchcommander.LauncherApp
import app.couchcommander.data.art.ArtFrame
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.couchcommander.data.media.MediaRepository
import app.couchcommander.data.media.MediaSearch
import app.iptv.ContinueWatching
import app.iptv.VodPlays
import app.iptv.IptvSource
import app.iptv.Watching
import app.couchcommander.data.media.TmdbAccount
import app.couchcommander.data.media.ForYou
import app.couchcommander.data.media.Pick
import app.couchcommander.data.media.Shelf
import app.couchcommander.data.media.suggestions
import app.couchcommander.data.media.Shelves
import app.player.VodPlayerActivity
import app.couchcommander.ui.Icons
import app.couchcommander.ui.home.confirmKeys
import app.couchcommander.ui.page.ActionPill
import app.couchcommander.ui.page.RowCard
import app.couchcommander.ui.page.TabPill
import app.couchcommander.ui.page.rememberBlurred
import app.couchcommander.ui.rememberClock
import app.couchcommander.ui.theme.Palette
import app.media.AccountList
import app.media.MediaKind
import app.media.trakt.Trakt
import app.media.MovieDetails
import app.media.SearchScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest

/**
 * Design H: the full-screen page Left on home's "Apps" handle slides in, the football page's mirror. Tabs for
 * Home, Movies and TV, each a few lists as shelves of posters under a hero. Home has films and series together:
 * Continue (what was played, as wide cards with progress), the account's lists and what's trending; Movies and TV
 * are for browsing one kind. The hero shows the focused title's still, name and plot, its trailer playing muted
 * once focus rests on it. OK on a poster opens its page over this one, and "More like this" there opens the next
 * on top, so Back walks back through them; OK on a Continue card plays it from where it was left, without the
 * page in between. Back from the shelves goes home. The account pill at the end of the
 * tabs signs in to TMDB from a phone; signed in, the watchlist and favourites come before TMDB's lists. The search
 * pill, first on the tabs' line, opens [SearchScreen] over the shelves, starting on the open tab's kind.
 */
// LocalBringIntoViewSpec: the standard way to pin focus on TV, still marked experimental.
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaScreen(
    /** False while it waits off screen: kept composed so opening it is only a slide. */
    active: Boolean,
    frame: ArtFrame?,
    accent: Color,
    movies: Shelves,
    tv: Shelves,
    media: MediaRepository,
    account: TmdbAccount,
    trakt: Trakt,
    /** Trakt's recommendations and what's been watched. */
    picks: ForYou.State,
    onNotInterested: (Pick) -> Unit,
    played: ContinueWatching,
    /** The viewer's country (a code such as "FI") for where to watch; null when unknown. */
    country: String?,
    onClose: () -> Unit,
) {
    val clock = rememberClock()
    val backdrop = rememberBlurred(frame)

    var tab by remember { mutableIntStateOf(0) }
    // Home (null) has both kinds.
    val kinds = listOf(null, MediaKind.Movie, MediaKind.Tv)
    val names = listOf("Home", "Movies", "TV")
    val tabFocus = remember { List(names.size) { FocusRequester() } }
    val kind = kinds[tab]
    val session by account.session.collectAsStateWithLifecycle()
    val signIn by account.signIn.collectAsStateWithLifecycle()
    val traktUser by trakt.username.collectAsStateWithLifecycle()
    // Asked again each time the page opens, so a picture changed on Trakt (or missed while offline) shows.
    val traktAvatar by produceState<String?>(null, traktUser, active) { value = traktUser?.let { trakt.avatarUrl() ?: value } }
    val myFilms by account.lists(MediaKind.Movie).collectAsStateWithLifecycle()
    val mySeries by account.lists(MediaKind.Tv).collectAsStateWithLifecycle()
    val lately by played.all.collectAsStateWithLifecycle()
    // Searches, Continue's plays and fetching more of a shelf.
    val searchScope = rememberCoroutineScope()
    // Each tab's shelves, kept while what they're built from stays the same: the hidden tabs' shelves below get the
    // same list after a switch, so they skip recomposing.
    // How many of the other countries each tab shows: none until asked for, then more as focus nears the last.
    val countriesShown = remember { mutableStateListOf(0, 0, 0) }
    kinds.forEachIndexed { t, k ->
        val shown = countriesShown[t]
        val fetchedAt = if (k == MediaKind.Movie) movies.fetchedAt else tv.fetchedAt
        // Again after a refresh, which drops them.
        LaunchedEffect(shown, fetchedAt) {
            if (k != null) Shelf.moreCountries.take(shown).forEach { searchScope.launch { media.load(k, it) } }
        }
    }
    val watched = kinds.map { k -> watchedShelf(picks.history(k), media, active && k == kinds[tab]) }
    var countriesOpen by remember { mutableStateOf(false) }
    val rowsByTab = kinds.mapIndexed { t, k ->
        remember(k, lately, session != null, myFilms, mySeries, picks, movies, tv, watched[t]) {
            shelfRows(k, lately, session != null, myFilms, mySeries, picks, movies, tv, watched[t], {
                countriesShown[t] = maxOf(countriesShown[t], COUNTRIES_AT_ONCE)
                countriesOpen = true
            }) { grow, shelf -> searchScope.launch { media.more(grow, shelf) } }
        }
    }
    val rows = rowsByTab[tab]
    val countryRows = remember(kind, countriesShown[tab], movies, tv) {
        Shelf.moreCountries.take(countriesShown[tab])
            .map { tmdbRow(it, kind, movies, tv) { grow, shelf -> searchScope.launch { media.more(grow, shelf) } } }
            .filter { it.titles.isNotEmpty() || it.loading }
    }
    // Some shelf has a title to show (and to focus); until then the hero says what's coming.
    val ready = rows.any { it.titles.isNotEmpty() }
    var accountOpen by remember { mutableStateOf(false) }
    // Which account the panel is on: the list of both, or one's own page.
    var accountView by remember { mutableStateOf(AccountView.List) }
    val accountFocus = remember { FocusRequester() }
    // Closing the panel puts focus back on the pill, not on the shelves.
    var backToAccount by remember { mutableStateOf(false) }
    val search = remember(media) { MediaSearch(searchScope, media::search, media::person) }
    var searchOpen by remember { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }
    var backToSearch by remember { mutableStateOf(false) }

    // The titles opened from the shelves, the one on screen last.
    var opened by remember { mutableStateOf(listOf<MovieDetails>()) }
    val context = LocalContext.current
    // OK on a Continue card plays it at once; a second press while it starts does nothing.
    var resuming by remember { mutableStateOf<Job?>(null) }
    fun resume(left: Watching) {
        if (resuming?.isActive == true) return
        resuming = searchScope.launch {
            val source = (context.applicationContext as LauncherApp).container.iptvSource.source.value as? IptvSource.Xtream
            val play = source?.let { VodPlays.resume(it, left) }
            // Without an Xtream playlist, the title's page opens instead.
            if (play != null) VodPlayerActivity.start(context, play) else opened = listOf(left.title)
        }
    }
    // A Continue card's page was opened by holding OK, which is still down: its repeats and release are kept from
    // the page, so they don't press Play there.
    var okHeld by remember { mutableStateOf(false) }
    // The shelf shown as a grid ("tab/shelf"), and the title that was held to open it.
    var gridOf by remember { mutableStateOf<String?>(null) }
    var gridStart by remember { mutableStateOf<MovieDetails?>(null) }
    // Each shelf's scroll, so closing the grid can bring the title it was left on back into its row.
    val rowStates = remember { HashMap<String, LazyListState>() }
    var returnTo by remember { mutableStateOf<Pair<String, Int>?>(null) }
    // Where focus was on the shelves, to go back to when the last page closes.
    val posterFocus = remember { HashMap<String, FocusRequester>() }
    val requester = remember { { key: String -> posterFocus.getOrPut(key) { FocusRequester() } } }
    var lastPoster by remember { mutableStateOf<String?>(null) }
    // Each shelf's last focused title, by tab and shelf: Up or Down back onto a shelf returns to it.
    val shelfPoster = remember { HashMap<String, String>() }
    // The title the hero shows: the focused poster's, a moment after focus lands, so scrolling past doesn't load
    // every still on the way. Both are held as State and only read inside the hero's own composables: read here,
    // every arrow press would recompose the whole page, every shelf and poster (30 ms frames on the TV).
    val hovered = remember { mutableStateOf<MovieDetails?>(null) }
    val hero = remember { mutableStateOf<MovieDetails?>(null) }
    LaunchedEffect(Unit) {
        snapshotFlow { hovered.value }.collectLatest {
            if (hero.value != null) delay(HERO_SETTLE_MS)
            hero.value = it
        }
    }
    val firstTitle = rows.firstOrNull { it.titles.isNotEmpty() }?.titles?.first()
    LaunchedEffect(tab, firstTitle?.id) {
        val now = hovered.value
        if (now == null || (kind != null && now.kind != kind)) hovered.value = firstTitle
    }

    LaunchedEffect(active) {
        if (!active) {
            opened = emptyList()
            lastPoster = null
            accountOpen = false
            searchOpen = false
            // Each visit opens on Home.
            tab = 0
            gridOf = null
            countriesOpen = false
            countriesShown.indices.forEach { countriesShown[it] = 0 }
        }
    }
    // A tab opens back at its first shelf rather than as far down as it was left.
    val shelfScrolls = remember { List(names.size) { ScrollState(0) } }
    LaunchedEffect(tab, active) { shelfScrolls[tab].scrollTo(0) }
    // The tabs visited, kept composed while hidden: built again on every switch (focus landing on a tab opens it),
    // each switch held a frame while all of its shelves and posters were made.
    val visitedTabs = remember { mutableStateListOf<Int>() }
    LaunchedEffect(tab) { if (tab !in visitedTabs) visitedTabs += tab }
    LaunchedEffect(accountOpen && accountView == AccountView.Tmdb && active) {
        if (accountOpen && accountView == AccountView.Tmdb && active) account.startSignIn() else account.stopSignIn()
    }

    // The first time the page opens, every tab's shelves and the trailers' web player are made behind a notice while
    // the remote waits: made on the first switch instead, they held the TV for up to a second. Kept for as long as
    // the app runs, like the tabs.
    // In performance mode none of it is made ahead: no trailer plays by itself, so the web player may never be needed,
    // and each tab makes its shelves when it's first opened. The page is ready as soon as it's there.
    val performance = LocalPerformanceMode.current
    var warmed by remember { mutableStateOf(false) }
    val warm = warmed || performance
    LaunchedEffect(active, performance) {
        if (!active || warm) return@LaunchedEffect
        // Once the page has slid in: made during the slide, it would stutter.
        delay(WARM_AFTER_MS)
        kinds.indices.forEach { t ->
            if (t !in visitedTabs) visitedTabs += t
            repeat(2) { withFrameNanos { } }
        }
        // The first WebView loads the browser engine, about a quarter of a second on the TV.
        WebView(context).destroy()
        withFrameNanos { }
        warmed = true
    }
    val shelvesActive = active && warm && opened.isEmpty() && !accountOpen && !searchOpen && gridOf == null && !countriesOpen
    // The page hides around the hero's trailer while nobody presses a key.
    val immersion = rememberImmersion()
    // The search has its own Back while it's on top.
    BackHandler(enabled = active && opened.isEmpty() && !searchOpen && gridOf == null && !countriesOpen, onBack = onClose)
    BackHandler(enabled = active && opened.isNotEmpty()) { opened = opened.dropLast(1) }

    // Focus on the open tab when the page opens, and back on the poster when the last title page closes.
    LaunchedEffect(shelvesActive) {
        if (!shelvesActive) return@LaunchedEffect
        withFrameNanos { }
        if (backToAccount) {
            backToAccount = false
            if (runCatching { accountFocus.requestFocus() }.isSuccess) return@LaunchedEffect
        }
        if (backToSearch) {
            backToSearch = false
            if (runCatching { searchFocus.requestFocus() }.isSuccess) return@LaunchedEffect
        }
        returnTo?.let { (shelf, index) ->
            returnTo = null
            rowStates[shelf]?.scrollToItem(index)
            withFrameNanos { }
        }
        val target = lastPoster?.let { posterFocus[it] } ?: tabFocus[tab]
        runCatching { target.requestFocus() }.onFailure { runCatching { tabFocus[tab].requestFocus() } }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Palette.Ground)
            .onPreviewKeyEvent { e ->
                // Getting ready: everything but Back waits.
                if (!warm && e.nativeKeyEvent.keyCode != KeyEvent.KEYCODE_BACK) return@onPreviewKeyEvent true
                if (immersion.onKey(e)) return@onPreviewKeyEvent true
                val k = e.nativeKeyEvent
                if (!okHeld || k.keyCode !in confirmKeys) return@onPreviewKeyEvent false
                if (k.action == KeyEvent.ACTION_DOWN && k.repeatCount == 0) {
                    // A fresh press: the hold has ended without its release reaching here.
                    okHeld = false
                    false
                } else {
                    if (k.action == KeyEvent.ACTION_UP) okHeld = false
                    true
                }
            },
    ) {
        Deferred { HeroBackdrop(hero.value, media, trailers = shelvesActive, fallback = backdrop, immersion = immersion) }

        // The bottom padding keeps the shelves clear of the footer's hints.
        Column(Modifier.fillMaxSize().graphicsLayer { alpha = immersion.shown.value }.padding(start = 48.dp, end = 48.dp, top = 30.dp, bottom = BOTTOM_SPACE)) {
            // The tabs share the title's line, leaving the height below to the hero.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Movies & TV", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 18.dp))
                AccountButton(
                    tmdb = session != null, trakt = traktUser != null, avatarUrl = traktAvatar.takeIf { traktUser != null }, accent = accent, active = shelvesActive, focus = accountFocus,
                    modifier = Modifier.padding(end = 8.dp),
                ) {
                    accountView = AccountView.List
                    accountOpen = true
                }
                // One Left from the tabs, where the page opens.
                ActionPill(
                    Icons.Search, null, accent, shelvesActive, searchFocus,
                    modifier = Modifier.padding(end = 8.dp), description = "Search",
                ) {
                    search.reset(when (kind) { null -> SearchScope.All; MediaKind.Movie -> SearchScope.Movies; MediaKind.Tv -> SearchScope.Tv })
                    searchOpen = true
                }
            Row(
                Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState())
                    // Up from anywhere on the shelves lands on the open tab.
                    .focusProperties {
                        onEnter = { tabFocus[tab].requestFocus() }
                        // Down goes back to the title Up came from: the shelves stay where they were, so it's the one
                        // in view. With none yet on this tab, the first shelf's first title.
                        onExit = {
                            if (requestedFocusDirection == FocusDirection.Down) {
                                val back = lastPoster?.takeIf { it.startsWith("$tab/") }
                                if (back == null || !requester(back).requestFocus()) {
                                    rows.firstOrNull { it.titles.isNotEmpty() }?.let { requester(key(tab, it.id, it.titles.first())).requestFocus() }
                                }
                            }
                        }
                    }
                    .focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                names.forEachIndexed { i, name ->
                    TabPill(name, i == tab, accent, shelvesActive, tabFocus[i]) {
                        if (tab != i) lastPoster = null
                        tab = i
                    }
                }
            }
                Text(clock.time, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            if (ready) {
                Deferred { HeroText(hero.value, accent, Modifier.padding(top = 4.dp)) }
            } else {
                // In the hero's place and height, so the shelves' placeholders sit where the shelves will.
                Column(Modifier.padding(top = 4.dp).height(HERO_TEXT_HEIGHT), verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.Bottom)) {
                    Text(when (kind) { null -> "Getting films and series…"; MediaKind.Movie -> "Getting films…"; MediaKind.Tv -> "Getting series…" }, fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)
                    Text("From TMDB.", fontSize = 15.sp, color = Palette.Muted)
                }
            }

            // Moving to another shelf scrolls it to the top, so every Up or Down moves the shelves the same
            // amount; the posters' own rows scroll as usual.
            val rowScrolling = LocalBringIntoViewSpec.current
            // Still while something covers them: opening a title moved them up a shelf behind it, and closing it
            // scrolled them back down in view.
            val covered by rememberUpdatedState(!shelvesActive)
            val pivot = with(LocalDensity.current) { remember(this) { ShelfPivot(SHELF_PIVOT.toPx()) { covered } } }
            val justInView = with(LocalDensity.current) { remember(this) { JustInView(CARD_MARGIN.toPx()) } }
            val onFocused = remember {
                { k: String, shelf: String, title: MovieDetails ->
                    lastPoster = k
                    shelfPoster[shelf] = k
                    hovered.value = title
                }
            }
            val onOpen = remember { { title: MovieDetails -> opened = listOf(title) } }
            val onHold = remember { { title: MovieDetails -> okHeld = true; opened = listOf(title) } }
            val onResume = remember { { left: Watching -> resume(left) } }
            val onGrid = remember { { shelf: String, title: MovieDetails -> okHeld = true; gridStart = title; gridOf = shelf } }
            Box(Modifier.padding(top = 20.dp)) {
                (visitedTabs + tab).distinct().forEach { t ->
                    key(t) {
                        val shown = t == tab
                        val focusable = rememberUpdatedState(shelvesActive && shown)
                        Box(Modifier.graphicsLayer { alpha = if (shown) 1f else 0f }) {
                            TabShelves(
                                t, rowsByTab[t], shelfScrolls[t], focusable, pivot, rowScrolling, justInView, requester, shelfPoster,
                                onFocused, onOpen, onHold, onResume, onGrid, rowStates, picks.watchedFilms, allAtOnce = !warm,
                            )
                        }
                    }
                }
            }
        }

        if (searchOpen && active) {
            SearchScreen(
                search = search,
                active = opened.isEmpty(),
                backdrop = backdrop,
                accent = accent,
                media = media,
                onTitleOpen = { opened = listOf(it) },
                onClose = {
                    backToSearch = true
                    searchOpen = false
                },
            )
        }

        if (countriesOpen) {
            CountriesScreen(
                tab = tab,
                rows = countryRows,
                title = if (kind == MediaKind.Tv) "Series by country" else "Films by country",
                active = active && opened.isEmpty() && gridOf == null,
                requester = requester,
                last = { lastPoster },
                onFocused = { k, shelf, title ->
                    lastPoster = k
                    shelfPoster[shelf] = k
                    // A shelf or two from the end, the next countries are asked for.
                    val at = Shelf.moreCountries.indexOfFirst { it.name == shelf.substringAfter('/') }
                    if (at >= 0 && at >= countriesShown[tab] - 2) countriesShown[tab] = at + 1 + COUNTRIES_AT_ONCE
                },
                shelfPoster = shelfPoster,
                onOpen = { opened = listOf(it) },
                onHold = { okHeld = true; opened = listOf(it) },
                onGrid = { shelf, title -> okHeld = true; gridStart = title; gridOf = shelf },
                rowStates = rowStates,
                returnTo = {
                    returnTo?.also { returnTo = null }
                },
                onClose = {
                    lastPoster = "$tab/$ALL_COUNTRIES"
                    countriesOpen = false
                },
            )
        }

        val gridRow = gridOf?.let { shelf -> (rows + countryRows).firstOrNull { "$tab/${it.id}" == shelf } }
        val start = gridStart
        if (gridRow != null && start != null && gridRow.titles.isNotEmpty()) {
            val shelf = "$tab/${gridRow.id}"
            ShelfGrid(
                name = gridRow.title,
                note = gridRow.note,
                titles = gridRow.titles,
                start = start,
                media = media,
                accent = accent,
                active = active && opened.isEmpty(),
                watched = { gridRow.id in WATCHED_MARKED && it.kind == MediaKind.Movie && it.id in picks.watchedFilms },
                more = gridRow.more,
                about = { gridRow.about?.invoke(it) },
                onOpen = { opened = listOf(it) },
                onClose = { left, index ->
                    lastPoster = key(tab, gridRow.id, left)
                    returnTo = shelf to index
                    gridOf = null
                },
            )
        } else if (gridOf != null) {
            // The shelf emptied under the grid (its last pick hidden, say).
            SideEffect { gridOf = null }
        }

        // The open title covers the shelves and the search; only the top one is drawn.
        opened.lastOrNull()?.let { title ->
            TitleScreen(
                title = title,
                media = media,
                accent = accent,
                active = active,
                country = country,
                account = account,
                watchedFilms = picks.watchedFilms,
                onNotInterested = (if (title.kind == MediaKind.Movie) picks.films else picks.series)
                    .firstOrNull { it.title.id == title.id }
                    ?.let { pick -> { onNotInterested(pick) } },
                onOpen = { opened = opened + it },
            )
        }

        if (active && !warm) WarmingUp()

        if (accountOpen && active) {
            val settings = remember { (context.applicationContext as LauncherApp).container.config }
            val config by settings.config.collectAsStateWithLifecycle()
            AccountsPanel(
                session = session,
                signIn = signIn,
                trakt = trakt,
                accent = accent,
                view = accountView,
                onView = { accountView = it },
                onRetry = account::startSignIn,
                onSignOut = account::signOut,
                audioLanguage = config.audioLanguage,
                subtitleLanguage = config.subtitleLanguage,
                onAudioLanguage = { code -> settings.update { it.copy(audioLanguage = code) } },
                onSubtitleLanguage = { code -> settings.update { it.copy(subtitleLanguage = code) } },
                onDismiss = {
                    backToAccount = true
                    accountOpen = false
                },
            )
        }
    }
}

/**
 * One tab's shelves. Every parameter stays the same object while the tab is hidden and the lists don't change, so a
 * switch to another tab doesn't recompose these; [active] is read only when focus moves.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TabShelves(
    tab: Int,
    rows: List<ShelfRow>,
    scroll: ScrollState,
    active: State<Boolean>,
    pivot: BringIntoViewSpec,
    rowScrolling: BringIntoViewSpec,
    justInView: BringIntoViewSpec,
    requester: (String) -> FocusRequester,
    /** Each shelf's last focused title, by "tab/shelf". */
    shelfPoster: Map<String, String>,
    onFocused: (key: String, shelf: String, title: MovieDetails) -> Unit,
    onOpen: (MovieDetails) -> Unit,
    onHold: (MovieDetails) -> Unit,
    onResume: (Watching) -> Unit,
    /** Holding OK on a poster: its shelf ("tab/shelf") as a grid. */
    onGrid: (shelf: String, title: MovieDetails) -> Unit,
    rowStates: HashMap<String, LazyListState>,
    /** Marked as watched on the shelves in [WATCHED_MARKED]. */
    watchedFilms: Set<Int>,
    /** Behind the getting-ready notice, where nobody waits on a frame: every shelf straight away. */
    allAtOnce: Boolean = false,
) {
    if (rows.isEmpty()) return
    // A tab's first visit makes every shelf and poster at once, which held the switch half a second on the TV: the
    // shelves in view come first, the rest one a frame after, well before Down can reach them.
    var made by remember { mutableIntStateOf(if (allAtOnce) Int.MAX_VALUE else SHELVES_AT_ONCE) }
    // Again when shelves are added.
    LaunchedEffect(rows.size) {
        while (made < rows.size) {
            withFrameNanos { }
            made++
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides pivot) {
    Column(Modifier.verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    CompositionLocalProvider(LocalBringIntoViewSpec provides rowScrolling) {
        rows.take(made).forEach { row ->
            key(row.id) {
            if (row.action != null) {
                ShelfBanner(row.title, active, requester("$tab/${row.id}"), row.action)
            } else {
            val shelf = "$tab/${row.id}"
            RowCard(live = false, verticalAlignment = Alignment.Top, padding = PaddingValues(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)) {
                // Wide enough for the longest name, "Documentary", on one line.
                Column(Modifier.width(112.dp).padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    shelfMark(row.id)?.let { (icon, tint) ->
                        Box(Modifier.padding(bottom = 6.dp).size(32.dp).clip(CircleShape).background(tint.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                        }
                    }
                    Text(row.title, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                    Text(row.note, fontSize = 11.sp, color = Palette.Muted, maxLines = 1)
                }
                if (row.titles.isEmpty()) {
                    SkeletonPosterRow(rememberPulse(), modifier = Modifier.weight(1f).padding(horizontal = 6.dp, vertical = 8.dp))
                } else {
                val rowState = remember { rowStates.getOrPut(shelf) { LazyListState() } }
                // A few titles from the end, the next page is fetched, so it's usually in before the end.
                val more by rememberUpdatedState(row.more)
                LaunchedEffect(rowState) {
                    snapshotFlow { rowState.layoutInfo.let { it.totalItemsCount - (it.visibleItemsInfo.lastOrNull()?.index ?: 0) } }
                        .collect { left -> if (left <= GROW_WHEN_LEFT) more?.invoke() }
                }
                // Continue's wide cards nearly all fit: its row moves only to show one in full, not to put
                // the focused card a third of the way in, which cut the one before it in half.
                CompositionLocalProvider(LocalBringIntoViewSpec provides if (row.continued.isEmpty()) rowScrolling else justInView) {
                LazyRow(
                    Modifier
                        .weight(1f)
                        // Up or Down onto a shelf goes back to the title last focused on it, else its
                        // leftmost title in view. Left to itself, focus goes to the title nearest the
                        // middle of the one it left, which under a wide Continue card is the second
                        // poster. Always the leftmost in view drifted: landing scrolls the title a third
                        // of the way in, bringing the one before it into view for the next time.
                        .focusProperties {
                            onEnter = {
                                if (requestedFocusDirection == FocusDirection.Down || requestedFocusDirection == FocusDirection.Up) {
                                    val back = shelfPoster[shelf]?.takeIf { k -> row.titles.any { key(tab, row.id, it) == k } }
                                    if (back == null || !requester(back).requestFocus()) {
                                        val seen = rowState.layoutInfo.visibleItemsInfo
                                        val first = seen.firstOrNull { it.offset >= 0 } ?: seen.firstOrNull()
                                        row.titles.getOrNull(first?.index ?: 0)?.let { requester(key(tab, row.id, it)).requestFocus() }
                                    }
                                }
                            }
                        }
                        .focusGroup(),
                    state = rowState,
                    // Room for a focused poster to grow without being clipped.
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(row.titles, key = { it.ref }) { title ->
                        val k = key(tab, row.id, title)
                        val left = row.continued[title.ref]
                        if (left != null) {
                            ContinueTile(left, active, requester(k), onFocused = { onFocused(k, shelf, title) }, onLongClick = { onHold(title) }) { onResume(left) }
                        } else {
                            val watched = row.id in WATCHED_MARKED && title.kind == MediaKind.Movie && title.id in watchedFilms
                            PosterTile(title, active, requester(k), onFocused = { onFocused(k, shelf, title) }, watched = watched, onLongClick = { onGrid(shelf, title) }) { onOpen(title) }
                        }
                    }
                    if (row.growing) items(GROWING_PLACEHOLDERS) { SkeletonPoster(rememberPulse()) }
                }
                }
                }
            }
            }
            }
        }
    }
    }
    }
}

/**
 * The shelves of the tab showing [kind] (null for Home). Home: what was played, the account's lists and what's
 * trending, films and series together. Movies and TV: the account's lists, then TMDB's. Empty ones left out; one
 * not fetched yet stays as a placeholder, so the shelves below don't move down when it arrives.
 */
private fun shelfRows(
    kind: MediaKind?,
    lately: List<Watching>,
    signedIn: Boolean,
    myFilms: Map<AccountList, List<MovieDetails>>,
    mySeries: Map<AccountList, List<MovieDetails>>,
    picks: ForYou.State,
    movies: Shelves,
    tv: Shelves,
    /** What has been watched of [kind], as far as it has been fetched. */
    watched: Watched,
    openCountries: () -> Unit,
    more: (MediaKind, Shelf) -> Unit,
): List<ShelfRow> = buildList {
    fun pick(films: List<MovieDetails>, series: List<MovieDetails>) = when (kind) {
        null -> mix(films, series)
        MediaKind.Movie -> films
        MediaKind.Tv -> series
    }
    fun pending(films: Boolean, series: Boolean) = when (kind) {
        null -> films || series
        MediaKind.Movie -> films
        MediaKind.Tv -> series
    }
    if (kind == null) add(ShelfRow(CONTINUE, "Continue", "Where you left off", lately.map { it.title }, lately.associateBy { it.title.ref }))
    if (signedIn) TmdbAccount.SHELVES.forEach {
        add(ShelfRow(it.name, it.title, it.note, pick(myFilms[it].orEmpty(), mySeries[it].orEmpty()), loading = pending(it !in myFilms, it !in mySeries)))
    }
    val shelves = if (kind == null) listOf(Shelf.Trending) else Shelf.of(kind)
    shelves.forEach { add(tmdbRow(it, kind, movies, tv, more)) }
    add(ShelfRow(WATCHED, "Watched", "Latest first", watched.titles, loading = watched.loading, more = watched.more, about = watched.about))
    // Last on the page: the other countries have a screen of their own.
    if (kind != null) add(ShelfRow(ALL_COUNTRIES, "Explore all countries", "", emptyList(), action = openCountries))
}.filter { it.titles.isNotEmpty() || it.loading || it.action != null }.toMutableList().apply {
    // Second, after Continue on Home and the Watchlist elsewhere; nothing already on either is suggested.
    val known = myFilms[AccountList.Watchlist].orEmpty() + mySeries[AccountList.Watchlist].orEmpty() + lately.map { it.title }
    val films = suggestions(picks.films, picks.watchedFilms, known)
    val series = suggestions(picks.series, picks.watchedSeries, known)
    val titles = when (kind) {
        null -> mix(films, series)
        MediaKind.Movie -> films
        MediaKind.Tv -> series
    }
    if (titles.isNotEmpty()) add(minOf(1, size), ShelfRow(FOR_YOU, "For you", "From Trakt", titles))
}

/** One of TMDB's shelves on the page showing [kind] (null for Home). */
private fun tmdbRow(shelf: Shelf, kind: MediaKind?, movies: Shelves, tv: Shelves, more: (MediaKind, Shelf) -> Unit): ShelfRow {
    fun pending(films: Boolean, series: Boolean) = when (kind) {
        null -> films || series
        MediaKind.Movie -> films
        MediaKind.Tv -> series
    }
    val films = movies.rows[shelf].orEmpty()
    val series = tv.rows[shelf].orEmpty()
    // Home's Trending grows both kinds together, so films and series keep taking turns.
    val grow = listOfNotNull(MediaKind.Movie.takeIf { kind != MediaKind.Tv && movies.canGrow(shelf) }, MediaKind.Tv.takeIf { kind != MediaKind.Movie && tv.canGrow(shelf) })
    return ShelfRow(
        shelf.name, shelf.title, shelf.note,
        when (kind) { null -> mix(films, series); MediaKind.Movie -> films; MediaKind.Tv -> series },
        // A country asked for later has no row until its first page is in.
        loading = pending(movies.fetchedAt == null || shelf !in movies.rows, tv.fetchedAt == null || shelf !in tv.rows),
        growing = pending(shelf in movies.busy, shelf in tv.busy),
        more = if (grow.isEmpty()) null else { -> grow.forEach { k -> more(k, shelf) } },
    )
}

/** The icon and colour that tell a shelf apart at a glance; null for the genres and countries, which their names do. */
private fun shelfMark(id: String): Pair<ImageVector, Color>? = when (id) {
    CONTINUE -> Icons.Play to Color(0xFF60A5FA)
    FOR_YOU -> Icons.Sparkle to Color(0xFFC084FC)
    AccountList.Watchlist.name -> Icons.Bookmark to Color(0xFFFACC15)
    AccountList.Favorites.name -> Icons.Heart to Color(0xFFF472B6)
    WATCHED -> Icons.Check to Color(0xFF4ADE80)
    Shelf.Trending.name -> Icons.Trending to Color(0xFFFB923C)
    Shelf.TopRated.name -> Icons.Star to Color(0xFFFDE68A)
    Shelf.Newest.name -> Icons.Clock to Color(0xFF67E8F9)
    else -> null
}

/**
 * The countries without a shelf on the page, on a screen of their own: the same shelves, the next few asked for as
 * focus nears the last. Back returns to the banner that opened it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CountriesScreen(
    tab: Int,
    rows: List<ShelfRow>,
    title: String,
    /** False while a title or a grid is over it. */
    active: Boolean,
    requester: (String) -> FocusRequester,
    /** The last focused key, to come back to. */
    last: () -> String?,
    onFocused: (key: String, shelf: String, title: MovieDetails) -> Unit,
    shelfPoster: Map<String, String>,
    onOpen: (MovieDetails) -> Unit,
    onHold: (MovieDetails) -> Unit,
    onGrid: (shelf: String, title: MovieDetails) -> Unit,
    rowStates: HashMap<String, LazyListState>,
    /** Where a closed grid left off, to scroll its shelf there; asked once. */
    returnTo: () -> Pair<String, Int>?,
    onClose: () -> Unit,
) {
    BackHandler(enabled = active, onBack = onClose)
    val isActive = rememberUpdatedState(active)
    val scroll = remember { ScrollState(0) }
    val waiting = remember { FocusRequester() }
    val first = rows.firstOrNull { it.titles.isNotEmpty() }
    LaunchedEffect(active, first?.id) {
        if (!active) return@LaunchedEffect
        returnTo()?.let { (shelf, index) -> rowStates[shelf]?.scrollToItem(index) }
        withFrameNanos { }
        val back = last()?.takeIf { it.startsWith("$tab/Country") }
        if (back != null && runCatching { requester(back).requestFocus() }.getOrDefault(false)) return@LaunchedEffect
        runCatching { if (first != null) requester(key(tab, first.id, first.titles.first())).requestFocus() else waiting.requestFocus() }
    }
    val rowScrolling = LocalBringIntoViewSpec.current
    val covered by rememberUpdatedState(!active)
    val pivot = with(LocalDensity.current) { remember(this) { ShelfPivot(SHELF_PIVOT.toPx()) { covered } } }
    val justInView = with(LocalDensity.current) { remember(this) { JustInView(CARD_MARGIN.toPx()) } }
    Column(Modifier.fillMaxSize().background(Palette.Ground).padding(start = 48.dp, end = 48.dp, top = 30.dp)) {
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 16.dp))
        if (first == null) {
            // Holds the focus until there is a poster to give it to.
            Box(Modifier.fillMaxSize().focusRequester(waiting).focusable(), contentAlignment = Alignment.Center) {
                Text("Getting the countries…", fontSize = 16.sp, color = Palette.Muted)
            }
        } else {
            TabShelves(
                tab, rows, scroll, isActive, pivot, rowScrolling, justInView, requester, shelfPoster,
                onFocused, onOpen, onHold, onResume = {}, onGrid, rowStates, watchedFilms = emptySet(),
            )
        }
    }
}

/** One shelf on the page: Continue, one of the account's lists or one of TMDB's. */
private class ShelfRow(
    val id: String,
    val title: String,
    val note: String,
    val titles: List<MovieDetails>,
    /** Where each title was left, by [ref]: Continue's wide cards. */
    val continued: Map<String, Watching> = emptyMap(),
    /** Not fetched yet: placeholders hold its place while [titles] is empty. */
    val loading: Boolean = false,
    /** Getting its next page: placeholders follow its last title. */
    val growing: Boolean = false,
    /** Fetches its next page; null when there's no more, or one is on its way. */
    val more: (() -> Unit)? = null,
    /** A button in place of a shelf. */
    val action: (() -> Unit)? = null,
    /** An extra line about a title, for the grid. */
    val about: ((MovieDetails) -> String?)? = null,
)

/** The Watched shelf as far as it has been fetched. */
private data class Watched(
    val titles: List<MovieDetails>,
    val loading: Boolean,
    val more: (() -> Unit)?,
    val about: (MovieDetails) -> String?,
)

/**
 * A history can run to hundreds, so TMDB is asked for a page of them at a time, the next as focus nears the end. Only
 * while [wanted]; one taken out of the history drops off, a newly watched one comes in at the front.
 */
@Composable
private fun watchedShelf(history: List<Seen>, media: MediaRepository, wanted: Boolean): Watched {
    var count by remember { mutableIntStateOf(WATCHED_PAGE) }
    var titles by remember { mutableStateOf<List<MovieDetails>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    LaunchedEffect(history, count, wanted) {
        if (!wanted) return@LaunchedEffect
        loading = true
        val gate = Semaphore(WATCHED_PARALLEL)
        // The repository keeps what it has fetched, so asking again for the earlier pages costs nothing.
        titles = coroutineScope {
            history.take(count).map { seen -> async { gate.withPermit { media.details(seen.kind, seen.id) } } }.awaitAll()
        }.filterNotNull()
        loading = false
    }
    val dates = remember(history) { history.associate { (it.kind to it.id) to it.at } }
    val more: (() -> Unit)? = if (count < history.size && !loading) { -> count += WATCHED_PAGE } else null
    return Watched(titles, loading && titles.isEmpty(), more) { watchedOn(dates[it.kind to it.id]) }
}

private fun watchedOn(at: String?): String? = runCatching {
    "Last watched " + DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH).withZone(ZoneId.systemDefault()).format(Instant.parse(at))
}.getOrNull()

/** A line across the page that does something: its words in the middle. */
@Composable
private fun ShelfBanner(label: String, active: State<Boolean>, focus: FocusRequester, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        Modifier
            .padding(vertical = 8.dp)
            .fillMaxWidth()
            .focusRequester(focus)
            .clip(RoundedCornerShape(14.dp))
            .background(if (focused) Palette.White else Palette.Raised)
            .focusProperties { canFocus = active.value }
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(vertical = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Globe, contentDescription = null, tint = if (focused) Palette.Ink else Palette.White, modifier = Modifier.size(20.dp))
        Text(label, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = if (focused) Palette.Ink else Palette.White)
    }
}

private val AccountList.title get() = if (this == AccountList.Favorites) "Favourites" else name
private val AccountList.note get() = if (this == AccountList.Favorites) "Yours" else "To watch"

private const val CONTINUE = "Continue"
private const val FOR_YOU = "ForYou"
private const val WATCHED = "Watched"
private const val WATCHED_PAGE = 20
private const val WATCHED_PARALLEL = 6
/** The shelves whose watched films are marked: Trending, the Watchlist and Favourites. */
private val WATCHED_MARKED = setOf(Shelf.Trending.name, AccountList.Watchlist.name, AccountList.Favorites.name)
private const val ALL_COUNTRIES = "AllCountries"
/** Country shelves added at a time, so showing them all doesn't ask TMDB for fifty at once. */
private const val COUNTRIES_AT_ONCE = 5

/**
 * Its own recompose scope: a State read in [content] recomposes only this, not the caller (a plain lambda passed
 * to an inline layout like Column would be part of the caller's scope).
 */
@Composable
private fun Deferred(content: @Composable () -> Unit) = content()

private fun key(tab: Int, row: String, title: MovieDetails) = "$tab/$row/${title.ref}"

/** A title's key where films and series share a shelf: their TMDB ids can be the same. */
private val MovieDetails.ref get() = "${kind.name}/$id"

/** Films and series taken in turn, each keeping its own order. */
private fun mix(films: List<MovieDetails>, series: List<MovieDetails>): List<MovieDetails> =
    (0 until maxOf(films.size, series.size)).flatMap { listOfNotNull(films.getOrNull(it), series.getOrNull(it)) }

/** Titles still to the right of the last one in view when a shelf fetches its next page. */
private const val GROW_WHEN_LEFT = 6
/** The page's slide in from home, a little over MainActivity's 380 ms. */
private const val WARM_AFTER_MS = 420L
/** The shelves a tab's first visit makes straight away: more than the screen shows below the hero. */
private const val SHELVES_AT_ONCE = 3
/** Posters standing in for a shelf's next page while it comes. */
private const val GROWING_PLACEHOLDERS = 3

/** How long focus stays on a poster before the hero changes to it. */
private const val HERO_SETTLE_MS = 250L
/** Room under the shelves. */
private val BOTTOM_SPACE = 18.dp
/** How far below the top of the shelves the focused poster sits: its card's padding and the room it grows into. */
private val SHELF_PIVOT = 14.dp

/** Room left beside a card scrolled into view, for it to grow into when focused. */
private val CARD_MARGIN = 10.dp

/** Scrolls only as far as it takes to show what took focus in full, [marginPx] clear of the edge. */
private class JustInView(private val marginPx: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = when {
        offset < marginPx -> offset - marginPx
        offset + size > containerSize - marginPx -> offset + size - containerSize + marginPx
        else -> 0f
    }
}

/** Scrolls whatever takes focus to [pivotPx] below the top, not just into view; not at all while [frozen]. */
private class ShelfPivot(private val pivotPx: Float, private val frozen: () -> Boolean) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        if (frozen()) 0f else offset - pivotPx
}

/** Over the page the first time it opens, while [MediaScreen] makes its tabs and the trailer player. */
@Composable
private fun WarmingUp() {
    Box(Modifier.fillMaxSize().background(Palette.Ground), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Getting Movies & TV ready…", fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)
            Text("Putting the shelves and trailers together. Just a moment.", fontSize = 15.sp, color = Palette.Muted)
        }
    }
}
