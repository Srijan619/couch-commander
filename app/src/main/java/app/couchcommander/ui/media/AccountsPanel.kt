package app.couchcommander.ui.media

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.couchcommander.R
import app.couchcommander.data.media.SignIn
import app.couchcommander.ui.PanelRow
import app.couchcommander.ui.settings.TraktPanel
import app.couchcommander.ui.theme.Palette
import app.media.TmdbSession
import app.media.trakt.Trakt

/** Which page of the accounts panel is showing: both accounts, or one's own. */
enum class AccountView { List, Tmdb, Trakt }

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
    onDismiss: () -> Unit,
) {
    when (view) {
        AccountView.Tmdb -> AccountPanel(session, signIn, accent, onRetry, onSignOut, onDismiss = { onView(AccountView.List) })
        AccountView.Trakt -> TraktPanel(trakt, accent, onDismiss = { onView(AccountView.List) })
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
                    PanelRow("Done", accent, onDismiss)
                }
            }
        }
    }
}

/**
 * Which accounts are signed in, as two small marks beside the account pill, each its own icon (a speech bubble for
 * TMDB, a ring with a toppling T for Trakt): green when connected, red when not. Each says so to a screen reader too,
 * and the icons differ in shape, so the state never rests on colour alone.
 */
@Composable
fun ConnectionBadges(tmdb: Boolean, trakt: Boolean, onLight: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Badge(R.drawable.ic_account_tmdb, "TMDB", tmdb, onLight)
        Badge(R.drawable.ic_account_trakt, "Trakt", trakt, onLight)
    }
}

// Bright on the pill's dark ground over the blurred painting, deeper on the white one it turns when it has focus.
private val Connected = Color(0xFF4ADE80)
private val Disconnected = Color(0xFFFF6B6B)
private val ConnectedOnLight = Color(0xFF15803D)
private val DisconnectedOnLight = Color(0xFFB91C1C)

@Composable
private fun Badge(icon: Int, name: String, connected: Boolean, onLight: Boolean) {
    Icon(
        painterResource(icon),
        contentDescription = if (connected) "$name connected" else "$name not connected",
        tint = when {
            connected -> if (onLight) ConnectedOnLight else Connected
            else -> if (onLight) DisconnectedOnLight else Disconnected
        },
        modifier = Modifier.size(22.dp),
    )
}
