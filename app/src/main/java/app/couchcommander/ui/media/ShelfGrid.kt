package app.couchcommander.ui.media

import app.iptv.IptvSource
import app.couchcommander.LauncherApp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.couchcommander.data.media.MediaRepository
import app.couchcommander.ui.theme.Palette
import app.media.MovieDetails
import kotlinx.coroutines.delay

/**
 * One shelf as a grid, over the page: the focused title's name, facts and plot above them
 * over its still, as on the page. Opens on [start], the title that was held. OK opens a title's page; Back closes the grid and says which
 * title it was left on and where that is in the shelf. A shelf that grows fetches its next page near the end.
 */
@Composable
fun ShelfGrid(
    name: String,
    note: String,
    titles: List<MovieDetails>,
    start: MovieDetails,
    media: MediaRepository,
    accent: Color,
    active: Boolean,
    watched: (MovieDetails) -> Boolean,
    more: (() -> Unit)?,
    /** An extra line in the panel about the focused title. */
    about: (MovieDetails) -> String? = { null },
    onOpen: (MovieDetails) -> Unit,
    onClose: (left: MovieDetails, index: Int) -> Unit,
) {
    var focused by remember { mutableStateOf(start) }
    var focusedAt by remember { mutableIntStateOf(titles.indexOfFirst { it.sameAs(start) }.coerceAtLeast(0)) }
    val grid = rememberLazyGridState()
    val requesters = remember { HashMap<String, FocusRequester>() }
    fun requester(t: MovieDetails) = requesters.getOrPut("${t.kind}/${t.id}") { FocusRequester() }
    val isActive = rememberUpdatedState(active)

    BackHandler(enabled = active) { onClose(focused, focusedAt) }

    // On opening, and again when a title page over the grid closes. If the title has gone, the one in its place.
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        val at = titles.indexOfFirst { it.sameAs(focused) }.takeIf { it >= 0 } ?: focusedAt.coerceAtMost(titles.lastIndex)
        if (grid.layoutInfo.visibleItemsInfo.none { it.index == at }) grid.scrollToItem(at)
        withFrameNanos { }
        runCatching { requester(titles[at]).requestFocus() }
    }

    val grow by rememberUpdatedState(more)
    LaunchedEffect(grid) {
        snapshotFlow { grid.layoutInfo.let { it.totalItemsCount - (it.visibleItemsInfo.lastOrNull()?.index ?: 0) } }
            .collect { left -> if (left <= GROW_WHEN_LEFT) grow?.invoke() }
    }

    // The panel fills in what the shelf didn't have (runtime, seasons) once focus rests on a title.
    val shown by produceState(media.cachedDetails(focused) ?: focused, focused) {
        value = media.cachedDetails(focused) ?: focused
        delay(SETTLE_MS)
        media.details(focused)?.let { value = it }
    }

    // How many versions of it the IPTV playlist has, from the catalogue already on the TV; nothing is asked of the panel.
    val context = LocalContext.current
    val container = remember(context) { (context.applicationContext as LauncherApp).container }
    val source by container.iptvSource.source.collectAsStateWithLifecycle()
    val catalogue by container.vod.status.collectAsStateWithLifecycle()
    // With the title it was counted for, so the last one's count never sits under the next.
    val counted by produceState<Pair<MovieDetails, Int>?>(null, focused, catalogue.syncedAtEpochMillis) { value = focused to container.vod.find(focused).size }
    val versions = counted?.takeIf { it.first.sameAs(focused) && source is IptvSource.Xtream }?.second

    // The backdrop follows once focus rests, as on the page: browsing past doesn't load a still for each.
    val settled by produceState(media.cachedDetails(focused) ?: focused, focused) {
        delay(SETTLE_MS)
        value = media.details(focused) ?: focused
    }

    Box(Modifier.fillMaxSize().background(Palette.Ground)) {
        // The page's own backdrop and title block, so the grid reads like the page it was opened from.
        HeroBackdrop(settled, media, trailers = false)
        Column(Modifier.fillMaxSize().padding(start = 48.dp, end = 48.dp, top = 24.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(name, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(note, fontSize = 13.sp, color = Palette.Muted, modifier = Modifier.padding(start = 12.dp, bottom = 2.dp))
            }
            HeroText(shown, accent, Modifier.padding(top = 4.dp)) {
                versions?.let {
                    val line = when (it) {
                        0 -> "Not on your IPTV playlist"
                        1 -> "1 version on your playlist"
                        else -> "$it versions on your playlist"
                    }
                    Text(line, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (it == 0) Palette.Muted else accent, maxLines = 1)
                }
                about(shown)?.let { Text(it, fontSize = 13.sp, color = Palette.Muted, maxLines = 1) }
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(COLUMNS),
                state = grid,
                modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 12.dp),
                // Room for a focused poster to grow without being clipped.
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(titles, key = { _, t -> "${t.kind}/${t.id}" }) { i, t ->
                    Box(contentAlignment = Alignment.Center) {
                        PosterTile(
                            t, isActive, requester(t), onFocused = { focused = t; focusedAt = i }, watched = watched(t),
                            width = TILE_WIDTH, height = TILE_HEIGHT,
                        ) { onOpen(t) }
                    }
                }
            }
        }
    }
}

private fun MovieDetails.sameAs(other: MovieDetails) = kind == other.kind && id == other.id

private const val COLUMNS = 10
private const val GROW_WHEN_LEFT = 10
private const val SETTLE_MS = 250L
private val TILE_WIDTH = 80.dp
private val TILE_HEIGHT = 120.dp
