# 05 - Roadmap

Each phase ends with a build the user can install and the report format from the brief.
A phase starts only after the previous one is verified on the real phone.

| Phase | Content | Exit criterion |
|---|---|---|
| **0 - PoC (done, works on the phone)** | build libmpv for arm64, JNI bridge, engine with tests, test screen with diagnostics | a local video plays with picture and sound on the Infinix Note 30, and the diagnostics report is pasted back |
| 1 - Foundation (written; not yet run on a phone) | Compose + Material 3 theme (cinematic dark), navigation, DI (manual first), Room + DataStore skeleton, logging | app starts, theme and navigation work, engine unchanged |
| 2 - Playback (written; not yet run on a phone) | the engine in a real player screen: SAF picker, resume position, audio focus, lifecycle, PiP, MediaSession + notification, errors shown honestly | plays, pauses, seeks, survives rotation, background and call interruption |
| 3 - Player UI (written; not yet run on a phone) | gestures, controls, brightness/volume, orientation, aspect modes, speed | no jank at 60 fps during gestures |
| 4 - Library (written; not yet run on a phone) | MediaStore scan, folders, thumbnails, history, continue watching, search | 1000-file library stays smooth |
| 5 - Advanced settings (written; not yet run on a phone) | hwdec choice, `gpu-next` experiment, scaling, deband, subtitles (fonts, delay, size), audio (tracks, delay, normalisation) - each setting only after its mpv property is verified | every toggle changes behaviour as documented |
| 6 - Optimization / release (R8 rules, CI release build, docs written; profiling and licence decision open) | R8 + keep rules, ARM32 decision, startup and memory profiling, licence decision, signed release | profile numbers recorded, licence resolved |

Phase 0 explicitly does **not** include: Compose, Room, DataStore, subtitles, library, PiP, MediaSession.
