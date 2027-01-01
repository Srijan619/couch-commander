package app.couchcommander.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** The few line icons the settings panel uses, drawn on a 24-unit grid with a 2-unit stroke. Tint them when drawn. */
private const val BELL = "M6 16v-5a6 6 0 0 1 12 0v5l2 2H4z"
private const val CLAPPER = "M10 21h4"

object Icons {
    /** An HDMI plug, seen end on. */
    val Hdmi: ImageVector = stroke("hdmi", "M3 8h18v6l-3 3H6l-3-3z", "M8 11h8")

    /** A TV on a stand: the TV's own settings. */
    val Tv: ImageVector = stroke("tv", "M3 5h18v12H3z", "M8 21h8", "M12 17v4")

    /** A plain up arrow: "press Up" for the launcher's settings. */
    val ArrowUp: ImageVector = stroke("arrowUp", "M12 19V5", "M6 11l6-6 6 6")

    /** A plain down chevron: "press Down" for the app dock. */
    val ChevronDown: ImageVector = stroke("chevronDown", "M6 9l6 6 6-6")

    /** "Press Right" for the football page, and its "Left: home" hint. */
    val ChevronRight: ImageVector = stroke("chevronRight", "M9 6l6 6-6 6")
    val ChevronLeft: ImageVector = stroke("chevronLeft", "M15 6l-6 6 6 6")

    /** Watch. */
    val Play: ImageVector = stroke("play", "M8 5.5v13l11-6.5z")

    /** A title's trailer, beside Play. */
    val Film: ImageVector = stroke("film", "M4 4h16v16H4z", "M8 4v16", "M16 4v16", "M4 9h4", "M4 15h4", "M16 9h4", "M16 15h4")

    /** The football page's last tab: choose leagues. */
    val Plus: ImageVector = stroke("plus", "M12 5v14", "M5 12h14")

    /** A league's notifications: on, and (struck through) off. */
    val Bell: ImageVector = stroke("bell", BELL, CLAPPER)
    val BellOff: ImageVector = stroke("bellOff", BELL, CLAPPER, "M4 4l16 16")

    /** Stop following: a bin. */
    val Trash: ImageVector = stroke("trash", "M4 7h16", "M9 7V4h6v3", "M6 7l1 13h10l1-13", "M10 11v5", "M14 11v5")

    /** The TMDB account on the Movies and TV page. */
    val Person: ImageVector = stroke("person", "M8 8a4 4 0 1 0 8 0a4 4 0 1 0-8 0", "M4 21c0-4.4 3.6-7 8-7s8 2.6 8 7")

    /** Search on the Movies and TV page: a magnifier. */
    val Search: ImageVector = stroke("search", "M4 11a7 7 0 1 0 14 0a7 7 0 1 0-14 0", "M20 20l-4-4")

    /** On the watchlist, a favourite: done. */
    val Check: ImageVector = stroke("check", "M5 12.5l4.5 4.5L19 7")

    /** Favourite. */
    val Heart: ImageVector = stroke("heart", "M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10z")

    /** Rate. */
    val Star: ImageVector = stroke("star", "M12 3.5l2.6 5.3 5.9.9-4.25 4.1 1 5.8L12 16.9l-5.25 2.7 1-5.8L3.5 9.7l5.9-.9z")

    /** The shelves of the Movies and TV page: the watchlist, trending, picks for you, new releases, the countries. */
    val Bookmark: ImageVector = stroke("bookmark", "M6 4h12v17l-6-4-6 4z")
    val Trending: ImageVector = stroke("trending", "M3 17l6-6 4 4 8-8", "M15 7h6v6")
    val Sparkle: ImageVector = stroke("sparkle", "M12 3l2 7 7 2-7 2-2 7-2-7-7-2 7-2z")
    val Clock: ImageVector = stroke("clock", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0", "M12 7v5l3 3")
    val Globe: ImageVector = stroke("globe", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0", "M3 12h18", "M12 3c3 2.5 3 15.5 0 18c-3-2.5-3-15.5 0-18")

    private fun stroke(name: String, vararg paths: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            paths.forEach { d ->
                addPath(
                    pathData = PathParser().parsePathString(d).toNodes(),
                    fill = null,
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = 2f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()
}
