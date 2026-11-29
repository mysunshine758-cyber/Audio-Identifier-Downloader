# Physical device test checklist

## Phase 1 Baseline Verification (Motorola Edge 30 — Passed)

Baseline APK (`com.mrsep.musicrecognizer.debug`, `backups/phase1-baseline/audile-v1.21.0-debug-baseline.apk`) passed all 10 manual tests on Motorola Edge 30:

- [x] Application opens without crashing.
- [x] Required permissions are enabled.
- [x] Shazam recognition works without an API key.
- [x] External music recognition works.
- [x] Instagram Reels music recognition works.
- [x] Floating bubble appears and moves.
- [x] Listening animations work.
- [x] Floating song result appears.
- [x] Quick Settings shortcut works.
- [x] Recognition history is saved.

## Phase 2.1 AID Identity Build (Motorola Edge 30 — Passed)

Target package: `com.aid.audioidentifier.debug` (`AID[Debug]`), installed side-by-side via streamed ADB install on `ZD2225HF8Q` (`motorola_edge_30`) without uninstalling `com.mrsep.musicrecognizer` or `com.mrsep.musicrecognizer.debug`.

Automated launch check: App installed, launched (`MainActivity`), stayed alive (`pidof com.aid.audioidentifier.debug` verified), with 0 `AndroidRuntime` errors.

Physical device regression checklist (10/10 passed on Motorola Edge 30):

- [x] Application opens without crashing and shows `AID` / `Audio Identifier & Downloader` in About with Audile upstream attribution.
- [x] Required permissions (microphone, notifications, overlay) can be enabled.
- [x] Shazam recognition works without an API key.
- [x] External music recognition works.
- [x] Instagram Reels music recognition works.
- [x] Floating bubble appears and moves.
- [x] Listening animations work.
- [x] Floating song result appears.
- [x] Quick Settings shortcut (`AID Recognize` / `AID Auto`) works.
- [x] Recognition history is saved.
