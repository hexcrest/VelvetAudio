<div align="center">

<img src="docs/assets/velvetaudio-icon.png" alt="VelvetAudio Logo" width="140" height="140" />

# VelvetAudio

**Aesthetic Audiophile YouTube Music Client & Hi-Res Player**

[![Platform](https://img.shields.io/badge/Android-9.0%2B%20(API%2028--35)-0A0A0F?style=for-the-badge&logo=android&logoColor=FF2D55)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.21-7C3AED?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Frosted%20Glass-FF2D55?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Media3](https://img.shields.io/badge/Media3-1.11.1%20%2B%20FFmpeg-1E293B?style=for-the-badge)](https://developer.android.com/media/media3)
[![Latest Release](https://img.shields.io/github/v/release/hexcrest/VelvetAudio?style=for-the-badge&color=34D399&label=Release)](https://github.com/hexcrest/VelvetAudio/releases/latest)
[![License: GPLv3](https://img.shields.io/badge/License-GPLv3-FDE68A?style=for-the-badge)](LICENSE)

*Built upon [kushagrasinghx/BitChord](https://github.com/kushagrasinghx/BitChord) (GPLv3) — branded cleanly as **VelvetAudio** (`com.velvetaudio.app`) with custom obsidian-magenta VelvetAudio launcher icons, ONNX Automix, bit-perfect C++ USB DAC output, frosted Liquid-Glass shaders, animated album canvas, Replay stats, Listen Together, and in-app GitHub self-updates.*

[Download APK](https://github.com/hexcrest/VelvetAudio/releases/latest) · [Features](#features) · [Upstream Attribution](#upstream-attribution--license) · [Building from Source](#building-from-source)

</div>

---

## Features

### Playback & Audiophile Audio Engine
- **YouTube Music Streaming & Pluggable Addons:** Browse Home, Explore, Speed Dial, Top Picks, Personalized Mixes, Search, Library, and offline downloads via InnerTube + NewPipeExtractor + custom Source addons.
- **Bit-Perfect USB DAC Output (C++ NDK):** Direct USB DAC exclusive output bypassing Android resampling whenever hardware supports the native sample rate and bit depth.
- **Automix & Crossfade (0–12s):** True equal-power gapless crossfade and on-device ONNX beat/downbeat Automix transitions.
- **FFmpeg Lossless Decoders & SMB/WebDAV/Local:** Native `ALAC`, `FLAC`, `AC-4`, `EAC-3`, and `DTS` decoding alongside Local Storage (`Music/VelvetAudio`), SMB shares, and WebDAV libraries.
- **Stats for Nerds & System Equalizer:** Live codec, sample rate, bit depth, output route, and audio pipeline diagnostics inside Now Playing.

### Frosted Liquid-Glass UI & Synchronized Lyrics
- **Hardware Backdrop Refraction & Haze Frosted Glass:** Floating Glass Tab Bar with `GlassSelectionPill`, artwork-driven mesh gradients, animated Apple/Spotify/Tidal release canvas, and 120Hz smooth springs.
- **Multi-Provider Word-Synced Lyrics:** Fetches syllable-by-syllable and line-synced lyrics across `LRCLIB`, `KuGou`, `BetterLyrics`, `BiniLyrics`, `LyricsPlus`, `SimpMusic`, `Unison`, `Megalobiz`, and `Genius`, with interactive provider switching, timing offset controls, on-device translation, and shareable Lyrics Cards & Videos.

### Social, Sync & Self-Updates
- **Listen Together Parties:** Share party codes (`velvetaudio://party/...`) or custom party servers with synchronized playback.
- **Spotify, Discord, Last.fm, ListenBrainz & Replay:** Import Spotify playlists, broadcast Discord Rich Presence, scrobble plays, inspect VelvetAudio Replay stories & posters, and back up libraries to Google Drive.
- **In-App GitHub Updater:** Automatically checks [`hexcrest/VelvetAudio`](https://github.com/hexcrest/VelvetAudio/releases) releases, verifies SHA-256 checksums, and launches the Android package installer cleanly.

---

## Upstream Attribution & License

VelvetAudio is an open-source fork and rebrand derived from [**BitChord**](https://github.com/kushagrasinghx/BitChord) by Kushagra Singh and contributors, distributed under the **GNU General Public License v3.0 (GPLv3)**. See [`LICENSE`](LICENSE) for full terms.

---

## Building from Source

```powershell
# Universal signed release APK (outputs app/build/outputs/apk/release/VelvetAudio.apk)
.\gradlew.bat :app:testDevDebugUnitTest :app:assembleProdRelease "-Pbitchord.bundleWear=false"
```
