# JPlayer

JPlayer is an open-source video player for Android, Windows, and macOS. The library and player follow the layout people know from local players such as MX Player: folders, an all-videos list, gesture or mouse controls, and a dark playback screen. The code, name, and artwork are original. This project is not affiliated with MX Player.

Developed by Jyotirmoy Mondal.

The Android release is tuned for the OnePlus 10 Pro and ships arm64-v8a only. Desktop builds are Windows x64 and macOS on Apple Silicon.

## Features

- Library of folders and all videos, with resume positions.
- Dark, black AMOLED, and light themes, plus an accent colour.
- Player controls for speed, audio tracks, subtitle tracks, external subtitles, aspect modes, A-B repeat, and a sleep timer.
- Settings on every platform. Android opens Settings from the library menu or gear entry. Desktop uses the Settings button or Ctrl+, / Cmd+,.
- Network streams: Ctrl+N on Windows and Android hardware keyboards, Cmd+N on Mac, and a Network stream / + Link action in the library. The dialog focuses the URL field and pastes a clipboard URL when one is present. Recent links are kept until cleared.
- Android also accepts shared text and VIEW intents for http, https, rtsp, and rtmp links.
- Supported stream types where the backend allows: http/https progressive files (mp4/mkv/webm), HLS (.m3u8), DASH (.mpd), and RTSP/RTMP. An unplayable link shows an error.

## Network use

JPlayer uses the network only when you open or share a stream link. There are no ads, analytics, telemetry, update checks, or other automatic network calls.

Android requests `INTERNET` for that user-initiated playback. It does not request `ACCESS_NETWORK_STATE`.

## Desktop controls

- Mouse wheel on the left half changes brightness. Mouse wheel on the right half changes volume.
- Drag the seek bar or use the arrow keys to seek. The seek bar shows the target time while dragging.
- Space plays or pauses. F or a fullscreen button toggles fullscreen.
- Drop a video file onto the window, or use Open.
- Windows and macOS packages register JPlayer as a viewer for common video files.

Desktop playback uses libmpv through JNA. libmpv was chosen because one engine covers local files, unusual codecs, HLS, DASH, RTSP, and RTMP, and the native libraries can be bundled so the app runs without a separate mpv or VLC install. The Windows package includes `libmpv-2.dll`. The macOS package includes arm64 libmpv dylibs. The window opens before the library scan, and startup failures are written to `%LOCALAPPDATA%\JPlayer\jplayer.log` on Windows.

## Android

```bash
./scripts/generate-keystore.sh
./gradlew assembleRelease
```

The signed APK is `app/build/outputs/apk/release/app-release.apk`.

`scripts/generate-keystore.sh` creates `keystore/jplayer-release.jks` and `keystore.properties`. Both stay out of git. Updates install over an existing JPlayer install only when they use the same key.

### Android permissions

| Permission | Why |
| --- | --- |
| `INTERNET` | Play a stream link the user opened or shared |
| `READ_MEDIA_VIDEO` | List videos on Android 13+ |
| `READ_EXTERNAL_STORAGE` | List videos on Android 12 and older |
| `WRITE_EXTERNAL_STORAGE` | Rename or delete on Android 9 and older |
| `POST_NOTIFICATIONS` | Playback notification |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Background audio |
| `WAKE_LOCK` | Keep playback timing stable while the screen is off |

Android playback uses AndroidX Media3. Extra audio formats use the LGPL Media3 FFmpeg decoder described in [NOTICE](NOTICE).

## Desktop packages

```bash
./scripts/fetch-natives.sh
./gradlew :desktop:packageMsi :desktop:packageExe :desktop:packageDmg
```

`packageMsi` and `packageExe` must run on Windows. The Mac app is built on Apple Silicon with `./scripts/package-macos.sh`. That script builds an arm64 libmpv with MoltenVK, packages an arm64 jlink runtime, and ad-hoc signs the bundle with the hardened runtime off. Playback on the Mac uses VideoToolbox hardware decoding and mpv `gpu-next` on a Metal-backed `CAMetalLayer`. HDR/EDR is requested with `target-colorspace-hint` and appears on XDR-capable displays. The JVM is limited with `-Xmx512m` and G1. If macOS blocks the first launch, right-click JPlayer and choose Open.

A portable Windows zip is the unpacked application image plus the bundled runtime and `libmpv-2.dll`.

## License

Copyright 2027 Jyotirmoy Mondal.

JPlayer application code is licensed under the [Apache License 2.0](LICENSE). Desktop packages that bundle libmpv are distributed under GPL-3.0 because libmpv is GPL-2.0-or-later.

## Tests

```bash
./gradlew :core:test :app:testDebugUnitTest
```
