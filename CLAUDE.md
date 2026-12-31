# Couch Commander: notes for agents

## Sibling modules

Four included builds sit beside this repo (`settings.gradle.kts`). A change there also ships in the other apps
that include them, so build those too. Read the file you need by name, not the whole module.

- `../player-core` (`app.player`, Android + Compose; also in garbled): the players. `VodPlayerActivity` and
  `LivePlayerActivity`, the shared `PlayerScreen` chrome, `PlayerTouch`, `TrackChoices` (audio and subtitles),
  `StreamFacts`. An app hands over its data by having its Application implement `PlayerHostProvider` (`PlayerHost`:
  playlist, VOD, Continue, Trakt scrobble, now playing) and `LiveHostProvider` (`LiveHost`: channel health, fallback
  feeds, quick switch, logos). Ours are in `LauncherApp.kt` and `player/TvLiveHost.kt`.
- `../iptv-core` (`app.iptv`, plain JVM, tested; also in garbled): playlists, guides and VOD. Parsers `M3u`,
  `Xtream`, `Xmltv`; `IptvRepository` (live channels and guide); `WatchFinder`, `MatchChannels`, `ChannelsGuide`,
  `PopularChannels`, `Sports` (which channel shows what); `ChannelHealth`, `LiveSwitch` (feed order, fallbacks,
  quick switch); `XtreamVod`, `VodRepository`, `VodNames`, `VodPlay` (films and series); `ContinueWatching`,
  `TraktContinue`. Its README lists each file.
- `../media-core` (`app.media`, Kotlin Multiplatform, tested; also in garbled): TMDB. `MovieRepository`,
  `MovieDetails`, `Episodes`, `Search`, `People`, `Credits`, `TitleExtras`, `Images`, `TmdbAccount`, and
  `trakt/Trakt.kt` with `trakt/TraktAuth.kt`. README covers the tokens and sign-in flows.
- `../football-core` (`app.football`, plain JVM; also in focus-launcher and garbled): fixtures and live scores.
  `GoalApi` (GOAL API through our relay), `FootballRepository` (followed teams), `LeagueRepository`, `FootballBoard`, `CrestColor`.

`../garbled` (phone app) and `../focus-launcher` (phone launcher) are separate apps, not dependencies.

## Installing on the TV

- Hand the build and install to the `tv-install` agent (`.claude/agents/tv-install.md`): it runs the steps below on
  a cheaper model in its own small context. Do it inline only if that agent isn't available.

- Always install the **release** build: `./gradlew :app:assembleRelease`, then
  `adb install -r app/build/outputs/apk/release/app-release.apk`. Never install `app-debug.apk` on the TV:
  the debug build is several times slower to navigate there, which makes any change look like a slowdown.
- Release is signed with the debug key, so it installs over an existing build without uninstalling.
- After installing, compile it with its baseline profile, or the first hours run uncompiled (`adb install` leaves
  it at `status=verify` until the TV's overnight maintenance) and every page stutters on a cold start:
  `adb shell am broadcast -a androidx.profileinstaller.action.INSTALL_PROFILE app.couchcommander/androidx.profileinstaller.ProfileInstallReceiver`,
  then `adb shell cmd package compile -m speed-profile -f app.couchcommander` (restarts the app). Check with
  `adb shell dumpsys package dexopt | grep -A2 couchcommander`: it should say `status=speed-profile`.
- Installing kills the running app. Check what's in front first
  (`adb shell dumpsys activity activities | grep -m1 mResumedActivity`) and don't install over a playing
  `LivePlayerActivity` or `VodPlayerActivity` (player-core's) unless the user says to; afterwards bring the launcher back with
  `adb shell am start -a android.intent.action.MAIN -c android.intent.category.HOME`.
- Measure on the release build too: a trace of the debug build mostly shows interpreted code.
