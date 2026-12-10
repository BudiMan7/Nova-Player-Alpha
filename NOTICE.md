# Notices

## Derived work

* **mpv-android** (https://github.com/mpv-android/mpv-android), MIT licence. `native/` (build scripts) and `app/src/main/jni` are derived from it and changed. Its licence text is in `native/UPSTREAM_LICENSE_mpv-android.txt`; its README is kept as `native/UPSTREAM_README.md`.

## Native libraries the CI builds and bundles (versions: `native/include/depinfo.sh`)

| Library | Licence (as configured here) |
|---|---|
| mpv / libmpv | **GPLv2 or later** (built with the default `gpl=true`; an LGPLv2.1+ build needs `-Dgpl=false`) |
| FFmpeg | **GPLv3** (`--enable-gpl --enable-version3`) |
| libass, dav1d, libplacebo | ISC / BSD-2 / LGPL-2.1+ (check each tag before shipping) |
| mbedtls 3.6, curl, libxml2, freetype, harfbuzz, libunibreak, fontconfig, lua | permissive licences (MIT, BSD, Apache-2.0, FreeType licence, zlib-style) as published by each project |
| fribidi | LGPL-2.1+ |

This table is my reading of each project's published licence, not legal advice, and it has not been
checked against the exact source trees. The licence of the combined libmpv + FFmpeg build is GPL.

## What that means

* Using the APK yourself: no obligation.
* Giving the APK to others: you must offer the corresponding source of the GPL parts and the NOVA source under a GPL-compatible licence, **or** rebuild with LGPL settings (no `--enable-gpl`, mpv `-Dgpl=false`), accepting that some filters/codecs disappear.
* NOVA's own code has no licence assigned yet; that decision is open until distribution is planned.

## App libraries and assets

* AndroidX (Compose, Material 3, Lifecycle, Navigation, Room, DataStore), Kotlin, kotlinx.coroutines: Apache-2.0.
* Icons in `app/src/main/res/drawable` (`ic_*.xml`, except the launcher foreground) are from Google's **Material Design Icons**, Apache-2.0.
* `tools/stubs/` are small hand-written stand-ins of library signatures used only for checking on the authoring machine; they are not part of the app.
