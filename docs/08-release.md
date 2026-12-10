# 08 - Release notes and checklist

## Builds
* **Debug** (`app.nova.player.debug`, name "NOVA Debug"): unminified; use it for testing.
* **Release** (`app.nova.player`, name "NOVA"): R8 minify + resource shrinking, rules in `app/proguard-rules.pro`.
  R8 keeps `MpvLib` completely because the native code finds it by name. If the release build starts but
  shows "native libraries could not be loaded" or crashes in native code while debug works, the rules are the first suspect.
* Both are signed with the committed key `app/nova.keystore` (password `novaplayer`). It is **not secret** and only
  exists so that new builds install over old ones. **Replace it before publishing anywhere**: anyone can sign an
  update to your app with it.
* Keep `r8-mapping` (CI artifact) of every release you hand out; without it crash traces are unreadable.

## Before giving the APK to other people
1. Licence: libmpv and FFmpeg are built as GPL. Either publish the NOVA source under a GPL-compatible licence and offer the
   corresponding source of the native libraries, or rebuild with LGPL settings (see NOTICE.md) and accept the lost features.
2. New signing key (see above); do not lose it, updates must be signed with the same key.
3. Check the three open device questions in `docs/06-risks.md` (hardware decoding, PiP window close, notification).
4. Add SHA-256 pins for the downloaded dependency tarballs (risk #8 in docs/06-risks.md).
5. 32-bit phones are not supported (arm64 only).

## Not done on purpose
* No network permission, so no streaming, no subtitle download.
* No MediaStore change observer: the library refreshes on app start, on the refresh button and after permission changes.
* No database migrations yet: schema version 1; the first schema change must come with a real migration.
