package app.couchcommander.ui.media

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import app.couchcommander.data.media.MediaRepository
import app.couchcommander.data.media.Seen
import app.couchcommander.ui.theme.Palette
import app.media.MovieDetails
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * What has been watched, as a grid, the latest first. A history can run to hundreds, so TMDB is asked for a page of
 * them at a time, the next as focus nears the end. One taken out of the history meanwhile drops off.
 */
@Composable
fun WatchedGrid(
    note: String,
    history: List<Seen>,
    media: MediaRepository,
    accent: Color,
    active: Boolean,
    onOpen: (MovieDetails) -> Unit,
    onClose: () -> Unit,
) {
    // As it was when opened: the pages are cut from it.
    val entries = remember { history }
    var loaded by remember { mutableStateOf<List<MovieDetails>>(emptyList()) }
    var next by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun load() {
        if (loading || next >= entries.size) return
        loading = true
        scope.launch {
            val page = entries.subList(next, minOf(next + PAGE, entries.size))
            val gate = Semaphore(PARALLEL)
            val found = coroutineScope {
                page.map { seen -> async { gate.withPermit { media.details(seen.kind, seen.id) } } }.awaitAll()
            }.filterNotNull()
            loaded = loaded + found
            // A page that got nothing is asked for again, not skipped.
            if (found.isNotEmpty()) next += page.size
            loading = false
        }
    }
    LaunchedEffect(Unit) { load() }

    val still = history.mapTo(HashSet()) { it.kind to it.id }
    val titles = loaded.filter { (it.kind to it.id) in still }
    val dates = remember { entries.associate { (it.kind to it.id) to it.at } }

    if (titles.isNotEmpty()) {
        ShelfGrid(
            name = "Watched",
            note = note,
            titles = titles,
            start = titles.first(),
            media = media,
            accent = accent,
            active = active,
            // Everything here is; a banner on each would say nothing.
            watched = { false },
            more = if (next < entries.size && !loading) ::load else null,
            about = { watchedOn(dates[it.kind to it.id]) },
            onOpen = onOpen,
            onClose = { _, _ -> onClose() },
        )
    } else {
        BackHandler(enabled = active, onBack = onClose)
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            withFrameNanos { }
            runCatching { focus.requestFocus() }
        }
        Box(Modifier.fillMaxSize().background(Palette.Ground).focusRequester(focus).focusable(), contentAlignment = Alignment.Center) {
            Text(if (loading) "Getting what you've watched…" else "Nothing to show. Back returns.", fontSize = 20.sp, color = Palette.Muted)
        }
    }
}

private fun watchedOn(at: String?): String? = runCatching {
    "Last watched " + DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH).withZone(ZoneId.systemDefault()).format(Instant.parse(at))
}.getOrNull()

private const val PAGE = 40
private const val PARALLEL = 6
