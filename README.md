<div align="center">

<img src="fastlane/metadata/android/en-US/images/icon.png" alt="Yazho Logo" width="110" />

# Yazho

**A minimalist, pure-black OLED offline audiophile music player for Android.**

[![License](https://img.shields.io/badge/License-GPL--3.0-black.svg?style=flat-square)](LICENSE)
[![Release](https://img.shields.io/github/v/release/idrisehan/Yazho?color=black&style=flat-square)](https://github.com/idrisehan/Yazho/releases)
[![Platform](https://img.shields.io/badge/Platform-Android_8.0%2B-black.svg?style=flat-square)](https://github.com/idrisehan/Yazho/releases)

</div>

---

## Overview

**Yazho** is an ad-free, open-source local music player crafted for audiophile playback on AMOLED/OLED displays. Built with **Kotlin** and **Jetpack Compose**, it pairs a zero-clutter monochrome interface with high-resolution lossless format support, precision DSP controls, and time-synced lyrics—operating completely offline without telemetry or network permissions.

---

## Features

* **Pure-Black OLED Interface:** True `#000000` monochrome dark theme designed to eliminate visual clutter and conserve battery on OLED screens.
* **High-Resolution Lossless Playback:** Supports **FLAC**, **ALAC**, **AIFF**, **WAV**, **Opus**, **AAC**, and **MP3** up to **24-bit / 96 kHz+** with gapless playback.
* **Audiophile DSP & Equalizer:** Built-in precision parametric/multi-band equalizer, preamp gain, bass boost, and balance controls for wired IEMs, USB-C DACs, and wireless headphones.
* **Bluetooth Codec & Audio Output Info:** Displays active Bluetooth audio codecs (LDAC, aptX HD, aptX, AAC, SBC), sample rates, and bit depth directly in the player.
* **Time-Synced Lyrics:** Automatically loads embedded and external `.lrc` lyric files with smooth line-by-line scrolling.
* **Offline & Private:** Zero ads, zero analytics, and zero internet permissions—your local music library stays strictly on your device.

---

## Screenshots

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="23%" alt="Library View" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="23%" alt="Now Playing" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="23%" alt="Equalizer & DSP" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="23%" alt="Synced Lyrics" />
</p>

---

## Download & Installation

### GitHub Releases (Direct APK)
Download the latest release APK (`v1.0.1`) directly from the [**Releases**](https://github.com/idrisehan/Yazho/releases/latest) page.

### F-Droid
Official F-Droid inclusion is currently in review ([`rfp#5000`](https://gitlab.com/fdroid/rfp/-/work_items/5000)).

---

## Tech Stack

* **Language:** Kotlin
* **UI Toolkit:** Jetpack Compose (Material 3 monochrome theme)
* **Audio Engine:** AndroidX Media3 (`ExoPlayer`) + custom DSP / Equalizer pipeline
* **Architecture:** Clean single-activity MVVM with local MediaStore indexing

---

## Building from Source

```bash
git clone [https://github.com/idrisehan/Yazho.git](https://github.com/idrisehan/Yazho.git)
cd Yazho
./gradlew assembleRelease
```

The compiled release APK will be generated at:
`app/build/outputs/apk/release/app-release.apk`

---

## License

Yazho is free and open-source software licensed under the **GNU General Public License v3.0 (GPL-3.0)**. See the [LICENSE](LICENSE) file for details.
