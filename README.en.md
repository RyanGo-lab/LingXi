<p align="center">
  <img src="docs/gallery/banner.png" alt="Lingxi · 1.3.0" width="100%">
</p>

<p align="center"><strong>Put on your headphones. Dive into your own record collection.</strong></p>
<p align="center">Lingxi is a local music player for Android. Pick a track and watch the light move with it.</p>
<p align="center"><a href="#listen"><strong>Get started</strong></a>　·　<a href="docs/BUILD.md">Build notes (中文)</a>　·　<a href="README.md">简体中文</a></p>

## New in 1.3.0

Import TXT, CSV, XLSX, M3U and M3U8 playlists and match them to local tracks. Keep missing entries for later. Compare cover and release candidates across four sources, or fill gaps automatically without replacing existing artwork.

Analyze loudness on demand for ReplayGain, control playback from the 4×2 home screen widget and choose what appears on the lock screen. See the [release notes](docs/RELEASES.md) for supported formats and upgrade details.

## Three ways to see the sea

<p align="center">
<img src="docs/gallery/first-tide.png" width="31%" alt="First Tide" />
<img src="docs/gallery/shallow.png" width="31%" alt="Shallow Reef" />
<img src="docs/gallery/deep.png" width="31%" alt="Deep Sea" />
</p>

The default **初汐** theme uses a lightweight gradient and fine ripples. Open **设置** and choose **初汐**, **浅海** or **深海** below the companion. In all three themes, tap the full cover to open the player. The companion stays anchored to the glass on Home. Tap or double-tap it for a response, or touch the water to light it up. Bass accents the glass, sustained notes bend the light shafts, and high frequencies catch the coral. Find the visual controls under **设置 → 互动与场景**.

Previews use demo tracks and offscreen companion renders. Performance depends on your device.

## Four companions

[![Lumi the jellyfish, Nami the whale, Liora the seahorse and Delfi the dolphin](docs/gallery/ocean.png)](docs/gallery/ocean.png)

In the full player, touch a companion or guide it across the screen, then let go and watch it drift back. By default, movement follows the audio signal. Pause the song and the waves settle. An independent color cycle is available too. Each mode remembers its own palette and motion settings.

### Below the surface

Tap the open water in the companion player to hide the controls. The light on the seabed stays in place as the music plays. Tap the upper right to bring the controls back.

<p align="center">
  <img src="docs/gallery/reef-controls.png" width="31%" alt="Seahorse palette in shallow water" />
  <img src="docs/gallery/immersive.png" width="31%" alt="Dolphin in full screen" />
  <img src="docs/gallery/record.png" width="31%" alt="Vinyl in the shallows" />
</p>

The companion keeps its size and moves to the center when controls disappear. Previews use sample tracks and simulated audio features. Lyric search prefers bilingual lyrics for equally matched results. Optional on-device translation fills missing Chinese lines.

## A closer listen

<p align="center">
  <a href="docs/gallery/library.png"><img width="31%" src="docs/gallery/library.png" alt="Local library"></a>
  <a href="docs/gallery/equalizer.png"><img width="31%" src="docs/gallery/equalizer.png" alt="Equalizer and presets"></a>
  <a href="docs/gallery/sea.png"><img width="31%" src="docs/gallery/sea.png" alt="Liora and the palette picker"></a>
</p>

**Rediscover an album.** Browse by folder or tap the sort icon to cycle through ascending, descending and shuffled order. The shuffled list stays in place while you browse.

**Tune by ear.** Start with a preset for vocals, piano or late-night listening. A ten-band equalizer, parametric controls and AutoEQ import are available for finer adjustments.

**Catch the first syllable.** Preview lyrics by tapping a result, or apply them with the icon on the right. If every line is late by the same amount, align one timed line to shift the whole song.

<a name="listen"></a>

## Get started

1. [Download 1.3.0 for ARM64](https://github.com/RyanGo-lab/LingXi/releases/download/v1.3.0/Lingxi-1.3.0-arm64-v8a-release.apk) from **Releases**. You need Android 9 or newer, ARM64 and OpenGL ES 3.0. The app interface is in Chinese.
2. Open **设置 → 曲库管理 → 导入音乐 → 授权文件夹** to grant access to a music folder. Lingxi looks for tracks, matching LRC files and local artwork.
3. Choose a song and try **伙伴** (companions), **歌词** (lyrics) or **黑胶** (vinyl).

**File edits.** Library corrections stay in the app by default. Explicit writeback can change MP3 and FLAC tags, lyrics and artwork. Grant access to the containing folder if prompted. Keep a separate backup of important files. Undoing a library edit does not undo file changes.

**Coming from a debug build?** The release uses a different signing certificate. Switching requires uninstalling the debug build, which clears private app data. Playlist exports contain local file references. They cannot restore your entire library, favorites or settings. Postpone the switch if you need to keep those records.

<details>
<summary><strong>Privacy, artwork and development</strong></summary>

Local playback works offline. Optional lookups send details such as track titles and artist names to external services. Audio files stay on the device. Translation models require a separate download. See [third-party notices](NOTICE.md).

The gallery combines Android UI renders with companions drawn offscreen by the project's OpenGL ES shaders. Track names, artwork and playback states are illustrative.

The [Android app](android/) uses Kotlin, Jetpack Compose, Media3 and Room. Keep [art](art/) and [motion](motion/) beside the Android directory when building. See the [build guide](docs/BUILD.md) for signing and tests.

</details>

---

<p align="center"><sub>L I N G X I　　／　　1.3.0</sub></p>

### Optional fingerprint lookup

Regular tagging requires no account. Advanced fingerprint lookup can run independently or after ordinary matching for unidentified tracks without artwork. Only fingerprints and durations go to AcoustID. Credentials are encrypted locally using Android Keystore and can be removed in settings.
