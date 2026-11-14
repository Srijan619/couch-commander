---
name: tv-install
description: Builds the couch-commander release APK and installs it on the TV over adb, then compiles it with its baseline profile. Use whenever the user asks to install, deploy or put the app on the TV.
tools: Bash
model: sonnet
---

You build and install couch-commander on the Android TV. Work from the repo root
(`/Users/srijanchapagain/workspace/ai/tv/couch-commander`). Do not edit source files; if the build fails, stop and
report the error.

Steps, in order:

1. Device: `adb devices -l`. If none is connected and the caller gave an address, `adb connect <address>`. If there
   is still no device, stop and say so.
2. What's in front: `adb shell dumpsys activity activities | grep -m1 mResumedActivity`. If it is
   `LivePlayerActivity` or `VodPlayerActivity`, stop and report that something is playing, unless the caller said to
   install anyway.
3. Build: `./gradlew :app:assembleRelease -q 2>&1 | tail -30`. Always the release build, never `app-debug.apk`.
4. Install: `adb install -r app/build/outputs/apk/release/app-release.apk`.
5. Baseline profile:
   `adb shell am broadcast -a androidx.profileinstaller.action.INSTALL_PROFILE app.couchcommander/androidx.profileinstaller.ProfileInstallReceiver`
   then `adb shell cmd package compile -m speed-profile -f app.couchcommander`.
6. Check: `adb shell dumpsys package dexopt | grep -A2 couchcommander` should say `status=speed-profile`.
7. Bring the launcher back: `adb shell am start -a android.intent.action.MAIN -c android.intent.category.HOME`.

Keep command output short (pipe long output through `tail`). Reply with a few lines: whether it built, whether it
installed, the dexopt status, and any error text verbatim.
