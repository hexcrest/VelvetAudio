# Changelog

## [1.0.0] - 2026-12-18

### Added
- **Universal Release Build (`VelvetAudio.apk`)**: Signed universal APK (`minSdk = 28`, `targetSdk = 35`) supporting `arm64-v8a`, `armeabi-v7a`, and `x86_64`.
- **Custom Adaptive Icon**: Obsidian squircle background (`#0A0A0F`) with magenta-to-indigo dual-beam note & waveform emblem, gold/white accent ring, Android 13+ monochrome layer, and fallback density PNGs.
- **YouTube Music InnerTube Engine**: Home, Explore (New Releases, Charts, Moods & Genres), Personalized Radio, filtered Search, Guest Mode, optional WebView login sync, and offline downloads (audio + artwork + `.lrc`).
- **Audiophile DSP & USB-C DAC Suite**: Media3 `MediaSessionService`, AutoMix/DJ crossfade (1–12s), local Hi-Res lossless scanner (FLAC/ALAC/WAV/AIFF/MP3/M4A), USB-C DAC detection & API 34+ Bit-Perfect mixer support, 10-band 64-bit biquad PEQ, AutoEq/Squiglink `.txt` import, Per-IEM/Nozzle auto-apply profiles, fine software volume attenuator, L/R balance, headphone crossfeed, and one-tap A/B compare.
- **6-Source Lyrics Fallback Engine**: Local Cache/sidecar `.lrc` → LRCLIB → NetEase (with translations) → KuGou (`.krc`/`.lrc`) → YouTube Music InnerTube → Genius, with 3.8s per-provider timeout and Room caching.
- **Liquid-Glass Compose UI**: Dynamic `Palette` mesh background, word-by-word/shimmer kinetic glowing lyrics, spring-physics scroll, depth-of-field blur, >4s interlude dots, tap-to-seek haptics, and 3-second manual scroll pause.
