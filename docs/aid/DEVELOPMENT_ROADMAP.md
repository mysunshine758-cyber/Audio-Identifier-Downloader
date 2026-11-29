# Development roadmap

## Phase 1: foundation (Complete)

- Audited upstream Audile, established Windows native/Gradle build (`scripts/aid-build.ps1`), generated verified baseline APK, passed 36/36 unit tests, and passed all 10 manual baseline checks on Motorola Edge 30.
- Baseline APK and pre-Phase-2.1 workspace state backed up under `backups/phase1-baseline/`.

## Phase 2.1: application identity and branding (Complete)

- Configured `com.aid.audioidentifier` / `com.aid.audioidentifier.debug`, `AID` / `Audio Identifier & Downloader` branding, `app://aid.audioidentifier.com` deep links, Quick Settings / notification branding, and Audile GPL-3.0 attribution.
- Retained existing visual assets, animations, and recognition engine unchanged.
- Built, verified (`36/36` unit tests, `:app:lintDebug` 0 errors/warnings), installed via streamed ADB to Motorola Edge 30 (`ZD2225HF8Q`), and passed all 10 manual device regression tests.
- Verified checkpoint backed up under `backups/phase2.1-branding/`.

## Phase 2.2+: design, download architecture, and integrations (Pending Visual Design)

- Waiting for approved visual design before starting Phase 2.2.
- Final visual identity & launcher logo.
- Authorized download action boundary, source adapters (Telegram / supported websites), quality selection, native storage, and download history.
