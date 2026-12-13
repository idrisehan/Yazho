# Yazho

Minimalist, offline-first audiophile music player for Android built with Kotlin, Jetpack Compose, and Media3.

## Screenshots

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="210" alt="Now Playing" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="210" alt="Parametric EQ" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="210" alt="Library" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="210" alt="Audio Settings" />
</p>

## Features
- **Wide Codec & Hi-Res Support:** FLAC, ALAC, WAV, AIFF, DSD (DSF/DFF), APE, WavPack (WV), Opus, Ogg Vorbis, AAC, and MP3 via Media3 and FFmpeg decoders.
- **64-Bit Biquad Parametric EQ:** Switch between a 10-band graphic equalizer and up to 20 customizable parametric filter bands (Peaking, Low Shelf, High Shelf, Low-Pass, High-Pass, Notch, All-Pass).
- **AutoEQ & Headphone Targets:** Built-in Harman Over-Ear and Harman IEM target curves plus one-tap import/export of EqualizerAPO `.txt` profiles.
- **Per-Device Audio Profiles:** Automatically saves separate EQ curves, preamp headroom, and soft-limiter settings for wired headphones, Bluetooth earbuds, USB DACs, and phone speakers.
- **Live Bluetooth Codec Telemetry:** Displays active codec (LDAC, LHDC, aptX Lossless/Adaptive/HD, AAC, SBC, LC3), sample rate, bit depth, and bitrate.
- **Synced Lyrics & Privacy:** Supports embedded and local `.lrc` synced lyrics, phonetic romanization, and an optional online lyrics lookup toggle (disabled by default; no ads or tracking).

## License
Licensed under the [MIT License](LICENSE).
