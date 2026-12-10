# 09 - Test plan on the phone

Install the debug APK and try these in order. Note down anything that does not match; send me the
**Settings -> Diagnostics -> Copy** text for anything about decoding, subtitles or crashes.

## First start
1. Open NOVA. Home asks to allow videos. Allow. Your videos appear with pictures, length and size.
   - Choose "only some videos" instead: a banner offers "Allow" for all.
2. Folders: your folders are listed; open one; "Play all" and "Shuffle" work.
3. Add a folder with the folder button (e.g. a folder on an SD card), see its videos in Home, remove it again.

## Player
4. Tap a video: it plays with picture and sound. Tap the screen: controls show, then hide by themselves.
5. Swipe left/right: seeks (preview time shown). Left half up/down: brightness. Right half up/down: volume.
6. Double tap the right/left side: skip 10 s. Double tap the middle: pause.
7. Lock button: controls and gestures stop; tap the screen, press the unlock button.
8. Subtitle button: list tracks; "Add a subtitle file" with an .srt; text appears, not as empty boxes (font check).
9. Audio button: switch tracks. Speed: try 0.5x and 2x. Picture size: Fill and Stretch.
10. Rotate the phone, press Home while playing (should shrink to a small window if PiP is on, or pause), come back:
    the picture must be there, also when it was paused (this was a bug in the first test build).
11. Close the small window with its X: playback should stop and the notification disappear.
12. Lock the screen with background playback ON: audio continues, notification shows pause/next/previous.
13. Pull down the notification; use pause and next. Plug/unplug headphones while playing (pauses on unplug).
14. Start a call or another audio app: NOVA pauses and, for a short interruption, continues afterwards.

## Resume and library
15. Stop a video halfway, leave, open it again: it continues where it stopped; the Home row "Continue watching" shows it.
16. Add videos to a playlist from the "..." menu; reorder, remove, rename and delete a playlist; play it.

## Settings
17. Change "Hardware decoding" (Video section) and play the 10-bit HEVC file; Diagnostics shows the decoder in use.
18. Settings marked "Applies next video" only change the next video. Reset restores the defaults.

## Open with
19. In a file manager, open a video with NOVA: it plays; Back returns to the file manager.
