package app.couchcommander.data.media

import app.media.MediaKind
import app.media.MovieDetails
import org.junit.Test
import kotlin.test.assertEquals

class ForYouTest {
    private fun title(id: Int, kind: MediaKind = MediaKind.Movie) = MovieDetails(id = id, title = "T$id", year = 2020, rating = 7.0, kind = kind)

    @Test
    fun leavesOutWhatIsWatchedOrAlreadyListed() {
        val picks = (1..4).map { Pick(it.toLong(), title(it)) }

        val left = suggestions(picks, watched = setOf(2), known = listOf(title(3), title(4, MediaKind.Tv)))

        // 4 is listed as a series, which is another title than film 4.
        assertEquals(listOf(1, 4), left.map { it.id })
    }
}
