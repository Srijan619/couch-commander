package app.couchcommander.ui.media

import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.couchcommander.data.media.SignIn
import app.couchcommander.ui.Icons
import app.couchcommander.ui.PanelRow
import app.couchcommander.ui.settings.TraktPanel
import app.couchcommander.ui.theme.Palette
import app.media.TmdbSession
import app.media.trakt.Trakt

/** Which page of the accounts panel is showing: both accounts, or one's own. */
enum class AccountView { List, Tmdb, Trakt, Info, Audio, Subtitles }

/** The languages offered for audio and subtitles, by two-letter code. */
private val LANGUAGES = listOf(
    "en" to "English", "fi" to "Finnish", "sv" to "Swedish", "de" to "German",
    "fr" to "French", "es" to "Spanish", "hi" to "Hindi",
)

private fun languageName(code: String?): String? = LANGUAGES.firstOrNull { it.first == code }?.second

/**
 * Both accounts in one place, from the account pill on the Movies and TV page: a row each with who is signed in (or
 * "Connect"), and a row opens that account's own page (QR code to sign in, or Sign out). Back from an account's page
 * returns here; Back here closes the panel.
 */
@Composable
fun AccountsPanel(
    session: TmdbSession?,
    signIn: SignIn,
    trakt: Trakt,
    accent: Color,
    view: AccountView,
    onView: (AccountView) -> Unit,
    onRetry: () -> Unit,
    onSignOut: () -> Unit,
    /** The usual audio and subtitle languages; null is English audio and no subtitles. */
    audioLanguage: String?,
    subtitleLanguage: String?,
    onAudioLanguage: (String?) -> Unit,
    onSubtitleLanguage: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    when (view) {
        AccountView.Tmdb -> AccountPanel(session, signIn, accent, onRetry, onSignOut, onDismiss = { onView(AccountView.List) })
        AccountView.Trakt -> TraktPanel(trakt, accent, onDismiss = { onView(AccountView.List) })
        AccountView.Info -> InfoPanel(accent, onDismiss = { onView(AccountView.List) })
        AccountView.Audio -> LanguagePanel(
            "Audio language", "Used when a film or series has it, unless you picked another track for that title.",
            // English is what plays with nothing chosen, so it is stored as that.
            LANGUAGES.map { (code, name) -> code.takeIf { it != "en" } to name }, audioLanguage, accent,
            onPick = onAudioLanguage, onDismiss = { onView(AccountView.List) },
        )
        AccountView.Subtitles -> LanguagePanel(
            "Subtitle language", "Turned on by itself when the file has it; otherwise the best online match is downloaded, using one of the day's downloads.",
            listOf<Pair<String?, String>>(null to "Off") + LANGUAGES, subtitleLanguage, accent,
            onPick = onSubtitleLanguage, onDismiss = { onView(AccountView.List) },
        )
        AccountView.List -> {
            BackHandler(onBack = onDismiss)
            val traktUser by trakt.username.collectAsStateWithLifecycle()
            val first = remember { FocusRequester() }
            LaunchedEffect(Unit) {
                withFrameNanos { }
                runCatching { first.requestFocus() }
            }
            Box(Modifier.fillMaxSize().background(Color(0x59000000))) {
                Column(
                    Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .width(400.dp)
                        .background(Palette.Panel)
                        .padding(horizontal = 24.dp, vertical = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text("Accounts", fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 14.dp, bottom = 6.dp))
                    Text(
                        "TMDB gives you your watchlist and favourites. Trakt keeps your resume points and watch history in sync.",
                        fontSize = 14.sp, color = Palette.Muted, modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp),
                    )
                    PanelRow("TMDB", accent, { onView(AccountView.Tmdb) }, Modifier.focusRequester(first), value = session?.username ?: "Connect")
                    PanelRow("Trakt", accent, { onView(AccountView.Trakt) }, value = traktUser ?: "Connect")
                    PanelRow("Audio language", accent, { onView(AccountView.Audio) }, value = languageName(audioLanguage) ?: "English")
                    PanelRow("Subtitles", accent, { onView(AccountView.Subtitles) }, value = languageName(subtitleLanguage) ?: "Off")
                    PanelRow("Info", accent, { onView(AccountView.Info) })
                    PanelRow("Done", accent, onDismiss)
                }
            }
        }
    }
}

private const val FOCUS_TRIES = 30

/** One language to pick from [options]; the current one has the focus, and picking goes back to the list. */
@Composable
private fun LanguagePanel(
    title: String,
    about: String,
    options: List<Pair<String?, String>>,
    selected: String?,
    accent: Color,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val current = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val at = options.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    LaunchedEffect(Unit) {
        repeat(FOCUS_TRIES) {
            withFrameNanos { }
            if (focused) return@LaunchedEffect
            runCatching { current.requestFocus() }
        }
    }
    Box(Modifier.fillMaxSize().background(Color(0x59000000))) {
        Column(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(400.dp)
                .background(Palette.Panel)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(title, fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 14.dp, bottom = 6.dp))
            Text(about, fontSize = 14.sp, color = Palette.Muted, modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp))
            options.forEachIndexed { i, (code, name) ->
                PanelRow(
                    name, accent, { onPick(code); onDismiss() },
                    if (i == at) Modifier.focusRequester(current).onFocusChanged { focused = it.isFocused } else Modifier,
                    value = if (i == at) "✓" else null,
                )
            }
        }
    }
}

/** How to get around the page with the remote, and where its data comes from. */
@Composable
private fun InfoPanel(accent: Color, onDismiss: () -> Unit) {
    BackHandler(onBack = onDismiss)
    val done = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    // Asked again for a few frames until it lands: one request, as the list's row leaves, has been seen to be lost.
    LaunchedEffect(Unit) {
        repeat(FOCUS_TRIES) {
            withFrameNanos { }
            if (focused) return@LaunchedEffect
            runCatching { done.requestFocus() }
        }
    }
    Box(Modifier.fillMaxSize().background(Color(0x59000000))) {
        Column(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(400.dp)
                .background(Palette.Panel)
                .padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            val inset = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp)
            Text("Info", fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 14.dp, bottom = 6.dp))
            Text("Remote", fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = inset)
            Text("Up from the shelves goes to Home, Movies and TV, with Search and Accounts beside them. Down goes back to the titles. Back returns to the home screen.", fontSize = 14.sp, color = Palette.Muted, modifier = inset)
            Text("Grid view", fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = inset)
            Text("Hold OK on a poster to see its whole shelf as a grid, with each title's picture, rating and description. OK opens a title; Back closes the grid. On Continue, holding OK opens the title's page. The Watched shelf, near the bottom of each tab, has what you have seen.", fontSize = 14.sp, color = Palette.Muted, modifier = inset)
            Text("Data", fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = inset)
            Text("Films and series: TMDB. This product uses the TMDB API but is not endorsed or certified by TMDB.", fontSize = 14.sp, color = Palette.Muted, modifier = inset)
            Text("For you and watch history: Trakt. Where to watch: JustWatch.", fontSize = 14.sp, color = Palette.Muted, modifier = inset)
            Text("Intro and credits times: contains data from IntroDB (introdb.app), available under the ODbL.", fontSize = 14.sp, color = Palette.Muted, modifier = inset)
            PanelRow("Done", accent, onDismiss, Modifier.focusRequester(done).onFocusChanged { focused = it.isFocused })
        }
    }
}

/**
 * The accounts button: the Trakt profile picture, or a person when there's none, in a ring, the left half for TMDB and the right for Trakt. Each half is green when
 * that account is connected and yellow when it isn't. A screen reader hears the same in words.
 */
@Composable
fun AccountButton(
    tmdb: Boolean,
    trakt: Boolean,
    avatarUrl: String?,
    accent: Color,
    active: Boolean,
    focus: FocusRequester,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    // Deeper on the white the button turns when it has focus.
    fun ring(connected: Boolean) = when {
        connected -> if (focused) Color(0xFF15803D) else Color(0xFF4ADE80)
        else -> if (focused) Color(0xFFA16207) else Color(0xFFFACC15)
    }
    val avatar = rememberRemoteImage(avatarUrl, 34.dp)
    fun said(connected: Boolean) = if (connected) "connected" else "not connected"
    Box(
        modifier
            .focusRequester(focus)
            .scale(if (focused) 1.06f else 1f)
            .clip(CircleShape)
            .background(if (focused) Palette.White else Palette.Raised)
            .focusProperties { canFocus = active }
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Accounts. TMDB ${said(tmdb)}, Trakt ${said(trakt)}" }
            .size(34.dp)
            .drawBehind {
                val width = 2.dp.toPx()
                val inset = Offset(width / 2, width / 2)
                val oval = Size(size.width - width, size.height - width)
                // Angles run clockwise from three o'clock: the left half starts at the bottom, the right at the top.
                drawArc(ring(tmdb), 90f, 180f, useCenter = false, topLeft = inset, size = oval, style = Stroke(width))
                drawArc(ring(trakt), 270f, 180f, useCenter = false, topLeft = inset, size = oval, style = Stroke(width))
            },
        contentAlignment = Alignment.Center,
    ) {
        if (avatar != null) {
            // Inside the ring, with a sliver of the button's ground between them.
            Image(avatar, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(27.dp).clip(CircleShape))
        } else {
            Icon(Icons.Person, contentDescription = null, tint = if (focused) Palette.Ink else Palette.White, modifier = Modifier.size(16.dp))
        }
    }
}

