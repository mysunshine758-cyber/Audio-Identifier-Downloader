<p align="center">
  <img src="assets/branding/aid-logo-horizontal.svg" alt="AID — Audio Identifier & Downloader" width="620">
</p>

<p align="center"><em>Every sound. Every discovery.</em></p>

<p align="center">
  <a href="https://github.com/mysunshine758-cyber/Audio-Identifier-Downloader/releases/latest/download/AID-Android-arm64.apk"><strong>Download Latest APK</strong></a>
</p>

> **Prepared release: v0.9.2 Experimental Preview.** Publication is pending approval. This debug-signed build has outstanding security hardening work and is intended for controlled testing on secondary devices. Bugs and compatibility issues may occur.

## What AID does

AID identifies music and provides a focused workspace for authorized audio downloads. Use it only with audio you are legally permitted to save.

## Features

- Music recognition from nearby audio, Bluetooth earbuds and wired headphones.
- Internal audio recognition uses Android's mandatory MediaProjection consent and captures audio only; it does not capture the screen.
- Background recognition through notifications, widgets, floating controls and Quick Settings.
- Track details, lyrics and supported music-service links.
- SpotiFLAC workspace for supported, authorized downloads.
- Android 8.0+ support, with ARM64 as the current release target.

## Screenshots

<p>
  <img src="assets/screenshots/01-recognition.jpeg" alt="Tap to recognize" width="190">
  <img src="assets/screenshots/02-music-discovery.jpeg" alt="SpotiFLAC Home" width="190">
  <img src="assets/screenshots/03-setup.jpeg" alt="Set up AID" width="190">
  <img src="assets/screenshots/04-quick-settings.jpeg" alt="Music in one tap" width="190">
</p>

## Installation

1. Download the verified APK from the button above.
2. If Android asks, allow installations from the browser or file manager you used.
3. Open the downloaded APK and follow Android's installation prompts.
4. Grant only the permissions needed for the features you use.

For internal audio recognition, Android displays a required capture-consent dialog before each session. USB DAC compatibility has not been verified.

## Credits and license

AID preserves the attribution, modification notices and license terms of the Audile recognition foundation and integrated SpotiFLAC components. Required notices and source-distribution materials remain in [LICENSE.md](LICENSE.md), the repository's license files and the in-app library notices.

The original Audile work is copyright © 2023–2026 Aleksey Saenko and is distributed under the GNU General Public License v3. See [LICENSE.md](LICENSE.md) for the complete terms and upstream attribution.

For build instructions, contribution guidance, security information and project history, see the [developer documentation](BUILDING.md), [CONTRIBUTING.md](CONTRIBUTING.md), [SECURITY.md](SECURITY.md) and [`docs/aid`](docs/aid/).
