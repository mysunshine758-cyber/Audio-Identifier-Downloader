# AID Project Overview

## Scope

AID — Audio Identifier & Downloader is a personal-use Android application based on Audile (GPL-3.0-or-later).

## Upstream & Phase 1 Baseline

- Upstream repository: https://github.com/AudileTeam/Audile
- Checked-out branch/commit: `master` @ `12ce80f2894248918efa4b1a68a198fc87d80314` (`v1.20.0` tag available; source version `1.21.0`)
- Phase 1 baseline backup: `backups/phase1-baseline/audile-v1.21.0-debug-baseline.apk` (SHA-256 `6D29C11F71896F2476990DE3DC0CB6D4A1BC036744D1CA3F2C9A31DC5B1B006C`)
- License: preserved in `LICENSE.md` and `app/src/main/res/raw/aboutlibraries.json`, with Audile upstream attribution in the About screen.

## Phase 2.1 Application Identity

- Display name: `AID` (`AID[Debug]` for debug build)
- Full name: `Audio Identifier & Downloader`
- Application ID: `com.aid.audioidentifier`
- Debug Application ID: `com.aid.audioidentifier.debug`
- Deep link base URI: `app://aid.audioidentifier.com`
- Preserved: `core/recognition`, Rust/SongRec fingerprinting (`libsongrecfp.so`), audio capture, animations, transitions, theme, and launcher assets.
