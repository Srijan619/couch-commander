package app.couchcommander.data.media

import app.media.MediaKind
import app.media.MovieDetails
import app.media.trakt.Trakt
import app.media.trakt.TraktItem
import app.media.trakt.TraktRecommendation
import java.io.File
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A title Trakt suggests, with what TMDB knows of it; [traktId] is what hiding it takes. */
@Serializable
data class Pick(val traktId: Long, val title: MovieDetails)

/**
 * The "For you" shelf: Trakt's recommendations for the signed-in account, shown with TMDB's posters and facts.
 * Kept on disk so it shows at once, and asked for at most once every [MAX_AGE]. Also which films the account has
 * watched, asked for on each [refresh], so one watched since drops off the shelf and gets its tick.
 */
class ForYou(
    dir: File,
    private val trakt: Trakt,
    private val lookUp: suspend (MediaKind, Int) -> MovieDetails?,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    @Serializable
    private data class Saved(val user: String = "", val fetchedAt: Long = 0, val films: List<Pick> = emptyList(), val series: List<Pick> = emptyList()) {
        fun of(kind: MediaKind) = if (kind == MediaKind.Movie) films else series
        fun without(title: MovieDetails) = copy(
            films = films.filterNot { it.title.kind == title.kind && it.title.id == title.id },
            series = series.filterNot { it.title.kind == title.kind && it.title.id == title.id },
        )
    }

    /** What the pages show: picks by kind, best first, and the TMDB ids of watched films and series. */
    data class State(
        val films: List<Pick> = emptyList(),
        val series: List<Pick> = emptyList(),
        val watchedFilms: Set<Int> = emptySet(),
        val watchedSeries: Set<Int> = emptySet(),
        /** When each was last watched (ISO), for the Watched grid. */
        val filmDates: Map<Int, String> = emptyMap(),
        val seriesDates: Map<Int, String> = emptyMap(),
    ) {
        /** Everything watched of [kind] (null for both), the latest first. */
        fun history(kind: MediaKind?): List<Seen> {
            val films = watchedFilms.map { Seen(MediaKind.Movie, it, filmDates[it].orEmpty()) }
            val series = watchedSeries.map { Seen(MediaKind.Tv, it, seriesDates[it].orEmpty()) }
            val all = when (kind) {
                MediaKind.Movie -> films
                MediaKind.Tv -> series
                null -> films + series
            }
            // ISO times in one zone sort as text.
            return all.sortedByDescending { it.at }
        }
    }

    private val file = File(dir, "media-for-you.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private var saved = runCatching { json.decodeFromString<Saved>(file.readText()) }.getOrDefault(Saved())

    private val _state = MutableStateFlow(State(saved.films, saved.series))
    val state: StateFlow<State> = _state.asStateFlow()

    suspend fun refresh(now: Instant) = mutex.withLock {
        withContext(dispatcher) {
            trakt.load()
            val user = trakt.username.value
            if (user == null || (saved.user.isNotEmpty() && saved.user != user)) {
                // Signed out, or someone else: these picks aren't theirs.
                keep(Saved())
                _state.value = State()
                if (user == null) return@withContext
            }
            val films = trakt.watchedMovieDates()
            val series = trakt.watchedShows()?.associate { it.tmdb to it.watchedAt }
            _state.update {
                it.copy(
                    watchedFilms = films?.keys ?: it.watchedFilms, filmDates = films ?: it.filmDates,
                    watchedSeries = series?.keys ?: it.watchedSeries, seriesDates = series ?: it.seriesDates,
                )
            }

            if (Duration.between(Instant.ofEpochMilli(saved.fetchedAt), now) < MAX_AGE) return@withContext
            val fresh = MediaKind.entries.associateWith { kind -> trakt.recommendations(kind)?.let { titles(kind, it) } }
            if (fresh.values.all { it == null }) return@withContext // offline: keep what's there
            keep(
                Saved(
                    user,
                    // A kind that failed is asked for again next time.
                    if (fresh.values.any { it == null }) saved.fetchedAt else now.toEpochMilli(),
                    fresh[MediaKind.Movie] ?: saved.of(MediaKind.Movie),
                    fresh[MediaKind.Tv] ?: saved.of(MediaKind.Tv),
                ),
            )
            _state.update { it.copy(films = saved.films, series = saved.series) }
        }
    }

    /** Records on Trakt that the whole film or series was watched, or takes it out of the history. True once saved. */
    suspend fun setWatched(title: MovieDetails, watched: Boolean): Boolean = withContext(dispatcher) {
        val film = title.kind == MediaKind.Movie
        val saved = if (film) {
            val items = listOf(TraktItem.Movie(title.id))
            if (watched) trakt.markWatched(items) else trakt.unmarkWatched(items)
        } else {
            trakt.setShowWatched(title.id, watched)
        }
        if (saved) _state.update {
            fun Set<Int>.with() = if (watched) this + title.id else this - title.id
            val now = Instant.now().toString()
            if (film) {
                it.copy(watchedFilms = it.watchedFilms.with(), filmDates = it.filmDates + (title.id to now))
            } else {
                it.copy(watchedSeries = it.watchedSeries.with(), seriesDates = it.seriesDates + (title.id to now))
            }
        }
        saved
    }

    /** "Not interested": off the shelf at once, and back if Trakt doesn't take it. */
    suspend fun hide(pick: Pick) = mutex.withLock {
        withContext(dispatcher) {
            val before = saved
            keep(saved.without(pick.title))
            _state.update { it.copy(films = saved.films, series = saved.series) }
            if (!trakt.hideRecommendation(pick.title.kind, pick.traktId)) {
                keep(before)
                _state.update { it.copy(films = before.films, series = before.series) }
            }
        }
    }

    /** TMDB's details for each, a few at a time, in Trakt's order; null when TMDB answered for none of them. */
    private suspend fun titles(kind: MediaKind, picks: List<TraktRecommendation>): List<Pick>? = coroutineScope {
        val gate = Semaphore(PARALLEL)
        val found = picks.map { p -> async { gate.withPermit { lookUp(kind, p.tmdb)?.let { Pick(p.traktId, it) } } } }.awaitAll()
        found.filterNotNull().takeIf { it.isNotEmpty() || picks.isEmpty() }
    }

    private fun keep(new: Saved) {
        saved = new
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(json.encodeToString(Saved.serializer(), new))
        tmp.renameTo(file)
    }

    companion object {
        val MAX_AGE: Duration = Duration.ofHours(24)
        private const val PARALLEL = 6
    }
}

/** One watched film or series, and when it was last watched (ISO; empty when Trakt didn't say). */
data class Seen(val kind: MediaKind, val id: Int, val at: String)

/** The titles of [picks] still worth suggesting: not [watched], and not among [known] (Watchlist, Continue). */
fun suggestions(picks: List<Pick>, watched: Set<Int>, known: List<MovieDetails>): List<MovieDetails> {
    val skip = known.mapTo(HashSet()) { it.kind to it.id }
    return picks.map { it.title }.filter { it.id !in watched && (it.kind to it.id) !in skip }
}
