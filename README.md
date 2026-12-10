# NOVA Player

A dark, minimal Android video player built on **libmpv**. Library (Home, Folders, Playlists),
a full player screen (gestures, tracks, subtitles, speed, picture-in-picture, background playback)
and a settings page generated from verified mpv options.

**Status honesty.** Everything that can run on a normal computer was run: 236 automatic checks
(settings-to-mpv mapping, player logic, database SQL on real SQLite, scanning, gestures).
**Not yet run by anyone:** the Gradle build of the screens, the app on a phone, the media notification,
picture-in-picture and the new settings. The first GitHub Actions run is the first real test of all of that,
so expect to send me an error log once or twice. See `docs/09-test-plan.md` for what to try on the phone.

## Build it (from your phone)

1. Upload this folder's contents to your GitHub repository (include the hidden `.github` folder and `gradle/wrapper/gradle-wrapper.jar`).
2. **Actions** tab -> **build** -> **Run workflow**. First run 40-80 minutes (native libraries), later runs about 10.
3. When green, download **nova-debug-apk** (and **build-report**). Install it. The debug build is called *NOVA Debug* and installs next to the release build.
4. If red: open the failing step, copy the last ~40 lines of the log and send them to me.

The workflow also makes `nova-release-apk` (smaller, minified) and `r8-mapping` (needed to read crash traces of the release build).

## What is in the box

| Path | What |
|---|---|
| `app/src/main/jni` | C++ bridge to libmpv (derived from mpv-android, MIT) |
| `.../playback`, `.../mpv` | engine-neutral player logic and the libmpv engine |
| `.../settings` | the settings schema (single source for the UI and the mpv mapping) |
| `.../data`, `.../domain` | Room database, repositories, library scanning, pure logic |
| `.../platform` | audio focus, media notification and service, MediaStore/SAF scanners, thumbnails |
| `.../ui`, `.../player` | Compose screens and the player screen |
| `native/` | scripts that build libmpv and FFmpeg for arm64 |
| `tools/` | verification scripts used on the authoring machine and in CI |
| `docs/` | environment, architecture, roadmap, risks, release and test plan |

## Licence note

The bundled libraries are **GPL**. Fine on your own phone. Read `NOTICE.md` and `docs/08-release.md` before sharing the APK.
