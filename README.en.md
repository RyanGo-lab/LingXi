<p align="center">
  <img src="docs/gallery/banner.png" alt="Lingxi · Hear the ocean breathe" width="100%">
</p>

<p align="center"><strong>Put on your headphones. Dive into your own record collection.</strong></p>
<p align="center">Lingxi is a local music player for Android. Pick a track and watch the light move with it.</p>
<p align="center"><a href="#listen"><strong>Get started</strong></a>　·　<a href="docs/BUILD.md">Build notes (中文)</a>　·　<a href="README.md">简体中文</a></p>

## From daylight to deep water

The home screen opens in pale morning blue. Tap the jellyfish and the light fades to midnight. Bass notes lift the bell. A shimmer runs down the tentacles. Switch to vinyl and drag across the waveform to revisit a favorite few seconds.

[![Home, the jellyfish in motion, and a record with its sleeve](docs/gallery/showcase.png)](docs/gallery/showcase.png)

<p align="center"><a href="docs/gallery/home.png">Home</a>　 ·　 <a href="docs/gallery/life.png">Now playing</a>　 ·　 <a href="docs/gallery/vinyl.png">Vinyl</a></p>

## Four companions

[![Lumi the jellyfish, Nami the whale, Liora the seahorse and Delfi the dolphin](docs/gallery/ocean.png)](docs/gallery/ocean.png)

Touch a companion or guide it across the screen, then let go and watch it drift back. By default, movement follows the audio signal. Pause the song and the waves settle. An independent color cycle is available too. Each mode remembers its own palette and motion settings.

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

1. Download the signed APK from **Releases**. You need Android 9 or newer, ARM64 and OpenGL ES 3.0. The app interface is in Chinese.
2. Open **设置 → 导入音乐 → 授权文件夹** to grant access to a music folder. Lingxi looks for tracks, matching LRC files and local artwork.
3. Choose a song and try **伙伴** (companions), **歌词** (lyrics) or **黑胶** (vinyl).

**Coming from a debug build?** The release uses a different signing certificate. Switching requires uninstalling the debug build, which clears private app data. Playlist exports contain local file references. They cannot restore your entire library, favorites or settings. Postpone the switch if you need to keep those records.

<details>
<summary><strong>Privacy, artwork and development</strong></summary>

Local playback works offline. Optional lookups send details such as track titles and artist names to external services. Audio files stay on the device. Translation models require a separate download. See [third-party notices](NOTICE.md).

The gallery combines Android UI renders with companions drawn offscreen by the project's OpenGL ES shaders. Track names, artwork and playback states are illustrative.

The [Android app](android/) uses Kotlin, Jetpack Compose, Media3 and Room. Keep [art](art/) and [motion](motion/) beside the Android directory when building. See the [build guide](docs/BUILD.md) for signing and tests.

</details>

---

<p align="center"><sub>L I N G X I　　／　　Hear the ocean breathe</sub></p>
