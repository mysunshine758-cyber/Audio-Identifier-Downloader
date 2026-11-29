# AID — Audio Identifier & Downloader

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/icon.png" alt="AID logo" width="144">
</p>

<p align="center">Identify music around you, keep a private library of discoveries, and save audio only when you are authorized to do so.</p>

<p align="center">
  <a href="https://github.com/mysunshine758-cyber/Audio-Identifier-Downloader/releases/latest/download/AID-Android-arm64.apk"><img src="https://img.shields.io/badge/Download%20Latest%20APK-Coming%20soon-3B82F6?style=for-the-badge" alt="Download Latest APK — coming soon"></a>
</p>

> The first verified public release is being prepared. The button above will work once that release is published.

## What AID does

* Recognizes music with supported recognition providers.
* Keeps recognized tracks together in a searchable library.
* Lets you start recognition from the app, notification, widget, floating button, or Quick Settings tile.
* Supports background and automatic recognition options.
* Provides track links, lyrics, backups, and CSV export where available.
* Includes an optional download workflow. Only download audio you are authorized to save, and respect the source service's terms.

## Install AID

1. Open the **Download Latest APK** button once a release is available.
2. Download `AID-Android-arm64.apk` on your Android phone.
3. Open the downloaded file and allow your browser or file manager to install apps if Android asks.
4. Tap **Install**, then open AID.

No computer or USB debugging is needed. AID supports Android 8.0 and newer on 64-bit ARM devices. Existing Audile installs are not replaced because AID uses its own application ID.

## Use AID

1. Give microphone permission when requested.
2. Tap the recognition button while music is playing nearby, or choose device audio when supported by your phone.
3. Open a result to see track information and links.
4. Use the download option only for audio you may legally save.

## Screenshots

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/00.png" alt="AID recognition screen" width="180">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/01.png" alt="AID track screen" width="180">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/02.png" alt="AID library screen" width="180">
</p>

## Known limitations

* Recognition quality and availability depend on the selected provider, network connection, and the audio sample.
* Some music services can ask for browser verification before a download can continue.
* Download availability depends on source-service access and authorization; it is not guaranteed for every track.
* The first public release is not published yet.

## For developers

Build guidance is in [BUILDING.md](BUILDING.md). The reusable release helper is [scripts/publish-release.ps1](scripts/publish-release.ps1); it requires an explicit `-Publish` switch before it can create a GitHub Release.

## Credits and licenses

AID is based on [Audile](https://github.com/AudileTeam/Audile) and retains its GPL-3.0-or-later licensing and notices. The integrated SpotiFLAC components are licensed under LGPL-3.0-only; their notices remain in `third_party/SpotiFLAC/`. Third-party components retain their own licenses and notices. See [LICENSE.md](LICENSE.md), `third_party/SpotiFLAC/LICENSE`, and `third_party/SpotiFLAC/NOTICE`.
