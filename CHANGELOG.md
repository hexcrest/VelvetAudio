# Changelog

## [3.0.1] - 2026-12-19

### Changed & Fixed
- **100% VelvetAudio Brand Marks & Clean Rebrand:**
  - Replaced `ic_logo.xml` (`app` and `sharedUi`), `ic_notification_logo.xml`, `Logo.svg`, `LogoTransparent.svg`, and `ic_launcher-playstore.png` with VelvetAudio's acoustic waveform and dual-beam note emblem.
  - Regenerated all 23 selectable Glass, Neon, Pixel, Samsung, and Monochrome launcher icon assets (`mdpi` through `xxxhdpi`) with the VelvetAudio emblem.
  - Removed all remaining references from localized `strings.xml` across all languages, Settings About links, scrobblers, backup labels, track logs, and repository documentation.

## [3.0.0] - 2026-12-19

### Added & Upgraded (Liquid-Glass & Audiophile Edition)
- **Frosted Liquid-Glass UI (`shared` + `sharedUi` + Haze + Glass Backdrop):**
  - Integrated Compose Multiplatform Liquid-Glass UI, hardware backdrop refraction shaders, `FloatingTabBar` + `GlassSelectionPill`, animated album canvas, Replay story posters, Home Speed Dial & Top Picks, Search, Library, Explore, Mixes, and Settings.
- **Audio & Native C++ Pipeline (`exclusive_output` + ONNX Automix + FFmpeg):**
  - Added C++ NDK USB DAC bit-perfect exclusive output, ONNX-powered beat-matching Automix DJ transitions, FFmpeg lossless/Hi-Res decoders (`ALAC`, `FLAC`, `AC-4`, `EAC-3`, `DTS`), SMB / WebDAV / Local Media libraries, Google Cast, and Stats for Nerds.
- **Synchronized Lyrics, Social & Sync:**
  - Multi-source word-by-word synced lyrics (`LRCLIB`, `KuGou`, `BetterLyrics`, `BiniLyrics`, `LyricsPlus`, `SimpMusic`, `Unison`, `Megalobiz`, `Genius`), on-device lyrics translation, lyrics image/video card sharing, Spotify integration, Discord Rich Presence, Last.fm, ListenBrainz, Google Drive cloud backup, and Listen Together party sync.
- **VelvetAudio Branding, Signing & GitHub Self-Updater:**
  - Branded across all UI surfaces, shares, folders (`Music/VelvetAudio`), package (`com.velvetaudio.app`), custom obsidian-magenta VelvetAudio launcher icons & brand marks, universal release APK (`VelvetAudio.apk`) signed with `velvetaudio.jks`, and `AppUpdateChecker` targeting `hexcrest/VelvetAudio`.
  - Licensed under **GNU GPLv3** ([LICENSE](LICENSE)).

## [2.4.0] - 2026-12-18

### Added
- **In-App GitHub Updater ("Check for Updates"):**
  - Added `AppUpdateManager` to check `hexcrest/VelvetAudio` GitHub Releases automatically at startup and manually via **Settings → About & App Updates → Check for Updates**.
  - Displays version comparison, release notes, APK file size, live streaming download progress, automatic SHA-256 verification against `.sha256`, `FileProvider` package installation, and `REQUEST_INSTALL_PACKAGES` permission handling, plus a dismissible **Update Available** card on the Home screen.

## [2.3.0] - 2026-12-18

### Added
- **Per-Song Lyrics Provider Picker (`LyricsRepository.probeAllProviders` + `KineticLyricsView`):**
  - Tap the **`Lyrics • <Source> ▾`** pill (or **Choose Provider** button) on any track to inspect and compare availability across **LRCLIB**, **NetEase**, **KuGou**, **YouTube Music**, **Genius**, and **Local `.lrc`** side-by-side (`Word-by-Word`, `Synced`, `Plain`, line count, and snippet preview).
  - Switching a provider updates lyrics immediately and saves your preferred provider per `trackId` in `VelvetPreferences` (with an **Auto (Best Synced)** reset option).

## [2.2.0] - 2026-12-18

### Added & Fixed
- **Search `ALL` Tab Fixed (`InnerTubeParser`):**
  - Updated `InnerTubeParser.parseSearchResults()` to parse modern `WEB_REMIX` `musicCardShelfRenderer` (Top Result hero cards) and `itemSectionRenderer` result lists alongside `musicShelfRenderer`, fixing empty Search `ALL` results while deduplicating items across `LazyColumn`/`LazyRow`.
- **Two-Way YouTube Music Playlist Creation & Track Additions:**
  - Wired `InnerTubeClient.addVideoToYouTubePlaylist()` (`browse/edit_playlist`) and added `createYouTubePlaylist()` (`playlist/create`) so signed-in users can add tracks directly to their real YouTube Music playlists (including Liked Music `VLLM`) and create synced playlists in both VelvetAudio and YouTube Music.
- **Keep Screen Awake in Lyrics Mode Only:**
  - Added `DisposableEffect(hostView)` inside `KineticLyricsView` setting `view.keepScreenOn = true` strictly while Lyrics Mode is open and restoring the normal screen timeout when switching back to Artwork or leaving Now Playing.
- **Lyrics Sync Stability, Offset Adjuster & Desync Fixes:**
  - Cancelled stale concurrent `lyricsJob` fetches in `MainViewModel` and prevented plain/unsynced fallback results from overwriting active synced lyrics a few seconds into playback.
  - Added `pendingSeekTargetMs` buffering hold in `PlaybackController.seekTo()` so tapping a lyric line never bounces `positionMs` back to pre-seek buffer time.
  - Added `[offset:+/-ms]` header parsing in `LrcParser`, rejected mismatched `Slowed`/`Remix`/`Live`/`Acoustic`/`Karaoke` versions in `LyricsQueryCleaner`, and added a live `-0.5s / Sync / +0.5s` per-track offset pill in `KineticLyricsView`.
- **Personalized Music Taste Engine (`TasteRecommendationEngine`):**
  - Added an on-device taste analyzer that studies liked songs, listening history, offline tracks, and YouTube Music activity to curate a **"For You • Velvet Taste"** shelf and one-tap **Taste Mix** right on the Home screen.

## [2.1.1] - 2026-12-18

### Fixed
- **Shuffle Mode Metadata, Artwork & Lyrics Sync (`PlaybackController` + `MainViewModel`):**
  - Fixed `PlaybackController.onMediaItemTransition()` reading `mc.currentMediaItemIndex` (which was always `0` because `ExoPlayer` receives a single resolved `MediaItem` at a time), which caused skipping tracks in Shuffle mode (or beyond queue index `0`) to play the new audio while snapping the title, artist, album art, and lyrics back to track `0`.
  - Resolved transitions by `mediaItem?.mediaId`, added `shuffleHistory` for `skipPrevious()`, unified `pickNextIndex()` so AutoMix crossfade honors Shuffle mode, and cleared stale lyrics immediately when switching tracks.
- **Smooth Apple Music–Style Word-by-Word Lyrics Pacing (`KineticLyricsView` + `LrcParser`):**
  - Replaced the fixed `length * 68ms` cap in `synthesizeWordTimings()` that rushed through words and stopped mid-line; standard synced `.lrc` lines now illuminate evenly across ~94% of each line's full sung span with syllable/punctuation sustain weights.
  - Replaced the `80ms` resetting timer inside `KineticLyricsView` with a continuous 120Hz `SystemClock.uptimeMillis()` + `withFrameMillis` phase-locked clock so word wipes, radial halo glow, and subtle singing lift glide smoothly without step jitter.
  - Fixed `LrcParser` overlapping-timestamp end-time resolution and aligned interlude dot start thresholds with the final sung word.

## [2.1.0] - 2026-12-18

### Added & Fixed
- **Worldwide Listen Together Parties (`MqttGlobalRelayClient`):**
  - Replaced same-Wi-Fi-only LAN defaults with **Global Party (Worldwide)** mode (`ListenTogetherMode.GLOBAL_RELAY`, TLS MQTT 3.1.1 over `broker.emqx.io:8883` with automatic `broker.hivemq.com:8883` fallback and HTTPS UTC clock-offset calibration).
  - Create a party anywhere on the internet and share the generated 6-character room code (`K4M9P2`) with 2+ friends worldwide — no LAN IP, port forwarding, or external WebSocket server required.
  - Fixed the Create Room button appearing unresponsive by surfacing immediate `isConnecting` progress indicators, visible error banners, socket reuse (`reuseAddress = true`) on LAN parties, and cleaner Join UI.
- **Strict Lyrics Candidate Matching & Stale Cache Cleanup:**
  - Added `LyricsQueryCleaner.scoreMatch()` / `isLikelyMatch()` across **LRCLIB**, **NetEase**, **KuGou**, and **Genius** to enforce normalized title, artist-name, and duration (±6–8 s) validation before accepting or caching lyrics — preventing completely different songs from matching by partial title.
  - Added Room DB `Migration(1, 2)` (`velvet_audio.db` v2) to purge stale wrongly matched rows from `lyrics_cache` while preserving all playlists, likes, history, downloads, and IEM EQ profiles.

## [2.0.5] - 2026-12-18

### Fixed
- **Synced Lyrics Resolution & Auto-Enrichment:**
  - Fixed `InnerTubeParser.parseTwoRowItem()` setting `artist = "Song"` or `"Video"` on YouTube Music Home cards (`"Song • Artist"`), which caused LRCLIB, NetEase, and KuGou to miss synced lyrics and fall back to plain text.
  - Enriched `ResolvedStream` with real `resolvedTitle`, `resolvedArtist`, and `resolvedDurationMs` from InnerTube `videoDetails` / `NewPipeExtractor`, automatically re-triggering synced lyrics lookup in `MainViewModel` when generic artist or `0` duration is enriched.
  - Updated `InnerTubeParser.extractLyricsText()` to preserve YouTube Music `timedLyricsRenderer` `cueRange.startTimeMilliseconds` as synced `[mm:ss.xx]` timestamps instead of discarding them.
  - Added title-only fallback in `KuGouLyricsProvider` and lowered `NetEase` timeout to `1.6s` so unreachable NetEase servers outside China don't delay `KuGou` word-synced `.krc` lyrics.
  - Improved `KineticLyricsView` initial scroll centering when opening lyrics mid-song.

## [2.0.4] - 2026-12-18

### Fixed
- **Fixed `NetworkOnMainThreadException` in `NewPipeStreamResolver` (Android Seek Fix):**
  - `NewPipeStreamResolver.resolve()` and `probeStreamUrl()` now run on `Dispatchers.IO` (`withContext(Dispatchers.IO)`), preventing Android from throwing `NetworkOnMainThreadException` inside `runCatching` and silently falling back to 1MB-capped `IOS` streams.
- **Switched ExoPlayer HTTP Stack to `OkHttpDataSource`:**
  - Replaced `DefaultHttpDataSource` (`HttpURLConnection`) with `OkHttpDataSource.Factory` (`media3-datasource-okhttp`) inside `VelvetPlaybackService` so ExoPlayer and `ChunkedDataSource` use the exact same OkHttp stack verified for full-track seeking.
- **Fixed Auto-Scrolling Synced Lyrics Self-Cancellation:**
  - Replaced `listState.isScrollInProgress` (which treated programmatic `animateScrollBy` as manual user scrolling and paused auto-scroll for 3 seconds on every line) with `Modifier.nestedScroll` filtering strictly for `NestedScrollSource.UserInput`.
  - Fixed zero-width gradient stop edge cases in `SweepGlowText` for smooth 120Hz Apple Music–style word illumination.

## [2.0.3] - 2026-12-18

### Fixed
- **Seek Forward Playback Stall Fixed:**
  - Enabled Mozilla Rhino interpreted mode (`ContextFactory.initGlobal` with `cx.setInterpretedMode(true)`) so `NewPipeExtractor` signature/`n`-parameter JavaScript evaluation works reliably on Android ART instead of silently falling back to 1MB-capped `IOS` URLs.
  - Added explicit `VISIONOS` User-Agent mapping in `StreamClientHeaders`, clean chunk closure on `ChunkedDataSource.open()`, automatic stream-cache invalidation + one-shot retry in `PlaybackController.onPlayerError`, and safe seek bounds.
- **Apple Music–Style Kinetic Synced Lyrics:**
  - Fixed LRCLIB search picking plain lyrics ahead of synced results, added `LyricsQueryCleaner` to strip `(Official Video)` / `- Topic` noise, and re-queries synced lyrics once ExoPlayer resolves actual track duration.
  - Fixed LazyColumn item index offset during intro interludes, added **120Hz frame-interpolated playhead** (`withFrameMillis`), and synthesized proportional word timings for line-level `.lrc` files so every synced song glows word-by-word and auto-scrolls smoothly.
- **Playlist Play, Shuffle & Remix Buttons:**
  - Added **Play**, **Shuffle**, and **Remix** (AutoMix DJ + Personalized Radio blend) action buttons to every playlist, album, and collection screen.

## [2.0.2] - 2026-12-18

### Fixed
- **ExoPlayer "Source error" Fix (ChunkedDataSource + NewPipeExtractor v0.27.1):**
  - Added `ChunkedDataSource` with `StreamClientHeaders` to fetch `googlevideo.com` streams in bounded HTTP byte ranges (`<= 900 KB`) using per-client headers matching each URL's `c=`/`cver=` parameter (eliminating HTTP 403 rejections on unbounded `GET` / `Range: bytes=0-` requests).
  - Integrated `NewPipeExtractor v0.27.1` (`NewPipeStreamResolver`) with signature/n-parameter deciphering, `/youtubei/v1/next` short-circuiting, and pre-playback byte-range probing (at `0–32 KB` and past `1 MB`).
  - Updated `OfflineDownloadManager` to download streams using bounded chunks and per-client headers.

## [2.0.1] - 2026-12-18

### Fixed
- **Stream Resolution Fix ("Could not load stream"):** Switched InnerTube player resolution to use `https://www.youtube.com/youtubei/v1/player` with `IOS` (`20.10.4`) and `ANDROID` (`20.10.38`) client contexts for unauthenticated / fallback playback instead of `music.youtube.com` endpoints that returned `LOGIN_REQUIRED` / `UNPLAYABLE`.
- **ExoPlayer DataSource & Startup Safety:** Configured `DefaultHttpDataSource.Factory` with cross-protocol redirects and iOS YouTube User-Agent in `VelvetPlaybackService`, plus controller connection wait & explicit `onPlayerError` reporting in `PlaybackController`.

## [2.0.0] - 2026-12-18

### Added
- **120Hz High Refresh Rate & iOS Frosted Liquid-Glass UI**: Dynamically requests the highest display refresh rate mode (`preferredDisplayModeId`), multi-layer specular frosted glass surfaces (`Subtle`, `Rich iOS Glass`, `Ultra Frosted`), AMOLED pure black toggle, and spring-physics press/sheet animations.
- **Listen Together (Co-Listening Party)**: Real-time NTP-synchronized playback across devices with 6-character room codes, RTT clock-offset calculation, live emoji reactions, shared playback controls, **Built-in LAN/Hotspot WebSocket Server** (`ws://<ip>:8765`), and configurable **Custom WebSocket Server** URL.
- **Full YouTube Music Library Sync**: Continuation pagination for large playlists/Home feed, `visitorData` fetching, plus full YouTube Music tab in Library showing all YT Playlists, Liked Music (`VLLM`), Saved Albums, Subscribed Artists, YT History, and two-way Like sync.
- **Social & Scrobbling Integrations**: Discord Rich Presence (Gateway WebSocket), Last.fm scrobbling + Now Playing, ListenBrainz token submission, and public Spotify Playlist Importer (matches tracks directly onto YouTube Music).
- **Audiophile Settings Suite**: Per-network Wi-Fi vs. Mobile Data audio quality caps, Automix DJ toggle, Gapless playback, Skip Silence, Audio Normalization, Lyrics visual toggles, and HTTP/SOCKS5 Proxy support.

## [1.0.0] - 2026-12-18

### Added
- **Universal Release Build (`VelvetAudio.apk`)**: Signed universal APK (`minSdk = 28`, `targetSdk = 35`) supporting `arm64-v8a`, `armeabi-v7a`, and `x86_64`.
- **Custom Adaptive Icon**: Obsidian squircle background (`#0A0A0F`) with magenta-to-indigo dual-beam note & waveform emblem, gold/white accent ring, Android 13+ monochrome layer, and fallback density PNGs.
- **YouTube Music InnerTube Engine**: Home feed, Explore, Personalized Radio, filtered Search, Guest Mode, WebView login sync, and offline downloads.
- **Audiophile DSP & USB-C DAC Suite**: Media3 `MediaSessionService`, 10-band 64-bit biquad PEQ, AutoEq import, Per-IEM/Nozzle profiles, API 34+ Bit-Perfect USB DAC mixer support, fine software volume attenuator, L/R balance, headphone crossfeed, and one-tap A/B compare.
- **6-Source Lyrics Fallback Engine**: Local Cache/sidecar `.lrc` → LRCLIB → NetEase → KuGou → YouTube Music InnerTube → Genius.
