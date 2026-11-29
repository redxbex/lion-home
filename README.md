# Lion Home

A home screen (launcher) for Android TV / Google TV, built as one WebView page (`assets/`) on a small Java shell (`src/`).

## Build

No Gradle: `build.sh` runs aapt2, javac, d8, zipalign and apksigner from the Android SDK (build-tools 34, platform 34) and JDK 17.

```
./build.sh            # -> build/lion-home.apk
```

API keys are not built into release APKs (they are public): the Gemini, TMDB, Highlightly and Movie Paradise keys are
pasted on each TV's phone page (open it from Settings on the TV) and shared between TVs with "Send settings".
A private build can still carry a Highlightly key in `keys.properties` (not in the repo): `HL_KEY=...`.

The first build creates `lion.keystore`. Keep it safe and out of git: a TV only installs updates signed with the key it was first installed with.

## Updates

`release.sh "notes"` builds and publishes a GitHub release with `lion-home-<versionCode>.apk`.
Each TV checks the latest release (Settings > Check for updates, and every 6 hours), plus any other Lion Home TV on the same network, and installs the newest one only if its signature matches.
