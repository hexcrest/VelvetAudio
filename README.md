<div align="center">

<img src="docs/assets/velvetaudio-icon.png" alt="VelvetAudio Logo" width="128" height="128" />

# VelvetAudio

**Audiophile Android Music Streaming & Hi-Res Local Player**

[![Platform](https://img.shields.io/badge/Android-9.0%2B%20(API%2028--35)-0A0A0F?style=for-the-badge&logo=android&logoColor=FF2D55)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7C3AED?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-FF2D55?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Media3](https://img.shields.io/badge/Media3-ExoPlayer%201.5.1-1E293B?style=for-the-badge)](https://developer.android.com/media/media3)
[![Latest Release](https://img.shields.io/github/v/release/hexcrest/VelvetAudio?style=for-the-badge&color=34D399&label=Release)](https://github.com/hexcrest/VelvetAudio/releases/latest)
[![License: MIT](https://img.shields.io/badge/License-MIT-FDE68A?style=for-the-badge)](LICENSE)

*YouTube Music InnerTube streaming, bit-perfect USB-C DAC & local Hi-Res FLAC playback, 64-bit 10-band Parametric EQ + AutoEq import, 6-source synced lyrics fallback, and an Apple Music–inspired Liquid-Glass Compose UI.*

[Download APK](https://github.com/hexcrest/VelvetAudio/releases/latest) · [Features](#features) · [DSP & Audio Engine](#audiophile-dsp--usb-c-dac-suite) · [Lyrics Engine](#multi-source-lyrics-fallback-chain) · [Build from Source](#building-from-source)

</div>

---

## Philosophy: Zero Fake "Hi-Res" Badges

VelvetAudio is strictly transparent about your audio signal path:

| Source | Displayed Badge | Actual Pipeline |
| :--- | :--- | :--- |
| **YouTube Music (InnerTube)** | `Opus • 160 kbps` / `AAC • 256 kbps` / `M4A • 128 kbps` | Reports the actual `adaptiveFormats` codec & bitrate returned by InnerTube |
| **Local Lossless Audio** | `LOSSLESS 24-bit/192 kHz FLAC` (exact header values) | Parsed directly from FLAC `STREAMINFO` / WAV `fmt ` headers & `MediaExtractor` |
| **Local Lossy Audio** | `MP3 • 320 kbps` / `AAC • 256 kbps` | Reports exact container codec and bitrate |

---

## Features

### YouTube Music Streaming Engine (InnerTube)
- **Full Library & Discovery:** Home feed with continuation pagination, Explore (**New Releases**, **Charts**, **Moods & Genres**), Personalized Radio (`RDAMVM...`), Collection & Artist pages, and filtered Search (**All**, **Songs**, **Albums**, **Artists**, **Playlists**).
- **Complete YouTube Music Sync:** Sign in via an embedded 2FA/Passkey-compatible WebView (`SAPISIDHASH` + `visitorData`) to pull **all** your YT Music playlists, Liked Music (`VLLM`), Saved Albums, Subscribed Artists, and YouTube History — plus two-way Like sync and Guest Mode.
- **Per-Network Stream Selection:** Separate quality caps for **Wi-Fi** and **Mobile Data** (`Auto Highest`, `High`, `Normal`, `Data Saver`), preferring `Opus 774` / `AAC 141` (256 kbps Premium) → `Opus 251` → `M4A 140` while avoiding 48/64 kbps unless Data Saver is chosen.
- **Spotify Playlist Importer & YouTube Sync:** Paste any public Spotify playlist URL to import tracks into VelvetAudio, and add or create playlists synced directly to your YouTube Music account when signed in.
- **Velvet Taste AI & In-App Self-Updater:** On-device listening taste analyzer (**For You • Velvet Taste** mixes) plus built-in **Check for Updates** from GitHub Releases with SHA-256 verification and one-tap APK installation.
- **Offline Downloads:** Saves audio streams, high-res cover artwork, and sidecar `.lrc` lyrics locally for seamless offline playback.

### Listen Together & Social Integrations
- **Listen Together Parties (Worldwide + LAN + Custom):** Host or join synchronized listening sessions across the world using only a **6-character room code** over the **Global Worldwide Party Relay** (TLS MQTT 3.1.1 with UTC clock-offset calibration, RTT latency telemetry, live emoji reactions, and shared queue/transport controls) — plus a **Built-in LAN / Hotspot WebSocket Server** and any **Custom WebSocket Server**.
- **Discord Rich Presence:** Real-time Discord Gateway WebSocket activity broadcasting track title, artist, and live timestamps.
- **Last.fm & ListenBrainz:** Automatic Now Playing and scrobbling support.

### 120Hz iOS Frosted Liquid-Glass UI & Kinetic Lyrics
- **120Hz Display & iOS Glass:** Dynamically requests the display's highest refresh rate (`preferredDisplayModeId`), multi-layer frosted glass surfaces with specular top-rim refraction (`Subtle`, `Rich iOS Glass`, `Ultra Frosted`), optional **AMOLED Pitch Black** canvas, and spring-physics transitions.

### Audiophile DSP & USB-C DAC Suite
- **Media3 Background Engine:** `MediaSessionService` with lock-screen & Bluetooth AVRCP controls, gapless transitions, Sleep Timer, Playback Speed/Pitch control, and **AutoMix / DJ Crossfade (1–12s)** using an equal-power curve.
- **Local Hi-Res Lossless Scanner:** Scans device storage for `.flac`, `.alac`, `.wav`, `.aiff`, `.mp3`, and `.m4a` files so local Hi-Res tracks play inside the exact same queue as YouTube Music streams.
- **USB-C DAC & IEM Auto-Detection:** Uses `AudioManager.registerAudioDeviceCallback` to detect USB-C DACs and wired IEMs (`TYPE_USB_DEVICE` / `TYPE_USB_HEADSET`) and displays a live chip with device name, bit depth, and active sample rate.
- **Bit-Perfect & Float PCM Output:** Configures `DefaultAudioSink` with 32-bit float PCM output and requests `AudioManager.setPreferredMixerAttributes` (`MIXER_BEHAVIOR_BIT_PERFECT`) on Android 14+ (API 34+) when supported by the connected USB DAC.
- **10-Band 64-Bit Biquad Parametric EQ:** Real-time RBJ cookbook Peak, Low-Shelf, and High-Shelf filters processed in 64-bit `Double` precision with negative **Pre-Amp headroom** and a live frequency-response curve preview.
- **AutoEq / Squiglink Import & Per-IEM Profiles:** Import `.txt` Parametric EQ files directly from AutoEq or Squiglink. Ships with starter presets (*Flat*, *Neutral-Warm*, *Vocal Forward*, *Deep Bass*, *Studio Reference*) plus saveable **Per-IEM / Nozzle Profiles** (*Kefine Klean SV – Silver Nozzle* & *Black Nozzle*) that auto-apply when your Type-C DAC/IEM connects.
- **IEM Utilities:**
  - Fine **Software Volume Attenuator** (`0–100%` / `-40 dB to 0 dB` perceptual taper) for ultra-sensitive IEMs.
  - **L/R Channel Balance** (`±6 dB`).
  - **Headphone Crossfeed** (~700 Hz Meier-style low-pass cross-bleed).
  - **One-Tap A/B EQ Compare** toggle to bypass/engage the DSP chain cleanly.
- **Signal Specs Sheet:** Tap the quality badge on Now Playing to inspect codec, bitrate, sample rate, bit depth, USB DAC capabilities, float PCM pipeline, and active DSP chain.

### Multi-Source Lyrics Fallback Chain
`LyricsRepository` sequentially queries 6 providers with a **3.8-second timeout per provider**, returning the first valid synced result while holding the best plain-text fallback:

1. **Local Cache / Sidecar `.lrc`** (Room DB + downloaded `.lrc`)
2. **LRCLIB** (`/api/get` → `/api/search`, strict title, artist & duration validation, `Lrclib-Client: VelvetAudio/2.1.0`)
3. **NetEase Cloud Music** (track search + synced `.lrc` + toggleable translation lines)
4. **KuGou Music** (duration-matched search + `.krc` XOR/zlib decryption for word-level timing & `.lrc`)
5. **YouTube Music InnerTube** (`next` → `browse` lyrics tab)
6. **Genius** (plain lyrics fallback)

### Liquid-Glass UI & Kinetic Glowing Lyrics
- **Dynamic Mesh Gradient:** Extracts dominant & vibrant artwork colors via the Android `Palette` API and drives a fluid multi-blob animated mesh background.
- **Apple Music Sing–Style Kinetic Lyrics:**
  - **Word-by-Word Karaoke Glow:** Uses `BlendMode.SrcIn` horizontal linear gradient masking to sweep words smoothly from translucent white (`35%`) to luminous white (`100%`) with album-colored halo glow (plus smooth line-sweep shimmer fallback for standard `.lrc`).
  - **Spring-Physics Scroll & Depth-of-Field:** Damped spring (`Spring.DampingRatioLowBouncy`, `Spring.StiffnessLow`) centers active lyrics in the upper-middle focal area (`1.06f` scale) while stepping down inactive opacity (`0.35f` → `0.15f`) and applying progressive `Modifier.blur()` (`2.dp` → `6.dp` on Android 12+).
  - **Bouncing Interlude Dots:** Displays 3 sequential pulsing dots (`• • •`) during instrumental breaks longer than 4 seconds.
  - **Tap-to-Seek, Per-Song Provider Picker & Awake Mode:** Tapping any line seeks cleanly; tap `Lyrics • Source ▾` to choose between LRCLIB, NetEase, KuGou, YouTube Music, Genius, or Local `.lrc` per song, nudge `-0.5s / +0.5s` sync offset, and keep the screen awake exclusively while Lyrics Mode is open.

---

## Architecture & Tech Stack

```mermaid
flowchart LR
    UI["Jetpack Compose UI<br/>(Liquid-Glass + Kinetic Lyrics)"] --> VM["MainViewModel<br/>(StateFlow)"]
    VM --> PC["PlaybackController"]
    VM --> YT["YouTubeMusicRepository<br/>(InnerTube / Ktor)"]
    VM --> LY["LyricsRepository<br/>(6-Source Fallback)"]
    VM --> LIB["LibraryRepository &<br/>LocalMusicScanner"]
    VM --> DSP["DspProfileRepository"]
    PC --> SVC["VelvetPlaybackService<br/>(Media3 ExoPlayer)"]
    DSP --> PROC["AudiophileDspAudioProcessor<br/>(64-bit Biquad PEQ / Crossfeed)"]
    PROC --> SVC
    SVC --> DAC["AudioDeviceMonitor<br/>(USB-C DAC / Bit-Perfect API 34+)"]
    LIB --> DB["Room Database &<br/>Jetpack DataStore"]
```

- **Architecture:** Clean MVVM + Repository pattern
- **DI:** Hilt (`2.52`)
- **UI:** Jetpack Compose (`BOM 2024.12.01`), Material 3, Navigation Compose, Coil (`2.7.0`), Palette KTX
- **Audio:** AndroidX Media3 (`1.5.1` ExoPlayer + `MediaSessionService`), Custom 64-bit Float/PCM `BaseAudioProcessor`, Android `AudioManager` API 34+ Bit-Perfect Mixer
- **Networking:** Ktor (`3.0.2` OkHttp engine) + `kotlinx.serialization` (`1.7.3`)
- **Persistence:** Room (`2.6.1`) + Jetpack DataStore (`1.1.1`)

---

## Installation

1. Download **`VelvetAudio.apk`** from the [Latest Release](https://github.com/hexcrest/VelvetAudio/releases/latest).
2. Enable **Install unknown apps** if prompted by Android.
3. Install and launch **VelvetAudio** (Android 9.0+ / API 28+, universal APK supporting `arm64-v8a`, `armeabi-v7a`, and `x86_64`).

---

## Building from Source

### Prerequisites
- JDK 17
- Android SDK Platform 35 (`compileSdk = 35`, `minSdk = 28`, `targetSdk = 35`)

### Steps
```bash
git clone https://github.com/hexcrest/VelvetAudio.git
cd VelvetAudio

# Optional: configure release signing
cp keystore.properties.example keystore.properties
# Edit keystore.properties with your keystore path & passwords

# Build Debug APK -> app/build/outputs/apk/debug/VelvetAudio-debug.apk
./gradlew assembleDebug

# Build Release APK -> app/build/outputs/apk/release/VelvetAudio.apk
./gradlew assembleRelease
```

---

## License

Released under the [MIT License](LICENSE).
