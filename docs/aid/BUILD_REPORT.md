# Phase 2.1 Build Report

## Baseline Backup & Git Status

- **Baseline APK backup**: `backups/phase1-baseline/audile-v1.21.0-debug-baseline.apk`
- **Baseline APK SHA-256**: `6D29C11F71896F2476990DE3DC0CB6D4A1BC036744D1CA3F2C9A31DC5B1B006C`
- **Baseline workspace backup**: `backups/phase1-baseline/` (`phase1.patch`, `docs/aid/`, `scripts/`, `SHA256SUMS.txt`)
- **Git checkpoint status**: `.git` writes remain denied by sandbox permissions (`fatal: cannot lock ref 'refs/heads/aid-phase1-baseline': ... Permission denied`); upstream history on `master` (`12ce80f2894248918efa4b1a68a198fc87d80314`) is preserved.

## Application Identity & Branding Changes

- **Application ID**: `com.aid.audioidentifier` (`com.aid.audioidentifier.debug` for debug)
- **Display name**: `AID` (`AID[Debug]` for debug launcher label; `Audio Identifier & Downloader` full name shown in About)
- **Deep links**: `app://aid.audioidentifier.com` (`AndroidManifest.xml`, `AppDeepLink.kt`)
- **Launch action**: `com.aid.audioidentifier.intent.action.RECOGNIZE` (`MainActivity.kt`)
- **User-Agent**: `AID/<version> (Android <release>)` (`NetworkModule.kt`)
- **User-facing branding & attribution**: Updated `app_name`, `app_full_name`, notification titles, Quick Settings labels (`AID Recognize`, `AID Auto`, `AID Now playing`), audio source dialog, crash dialog title, and About screen with Audile upstream attribution and GPL-3.0-or-later license references (`strings.xml`, `AboutScreen.kt`).
- **Preserved**: Internal Kotlin package namespaces, Shazam/SongRec fingerprinting (`libsongrecfp.so`), launcher icon/visual assets, animations, and theme.

## Generated APK Verification

- **APK path**: `C:\Users\Admin\Downloads\Projects\AID\app\build\outputs\apk\debug\app-debug.apk`
- **File size**: `54,272,663` bytes
- **SHA-256**: `ADE678E49C79877EBB1FB25CECDAB2EC76D793FBE6AE5ACE931CE06110A04696`
- **Badging (`aapt2 dump badging`)**: `package: name='com.aid.audioidentifier.debug' versionCode='52' versionName='1.21.0-debug'`, `application-label:'AID[Debug]'`, `minSdkVersion:'26'`, `targetSdkVersion:'37'`, `native-code: 'arm64-v8a' 'armeabi-v7a' 'x86' 'x86_64'`
- **Signing (`apksigner verify`)**: Verified using v2 scheme (`CN=Android Debug`, SHA-256 `79737870bb502bee4444ed7daf4403e90cc111124e0db7ef24f7a7f2af588d76`)
- **Native libraries packaged**: `libsongrecfp.so` (`arm64-v8a`: `5,998,872` bytes, `armeabi-v7a`: `2,287,832` bytes, `x86`: `4,321,660` bytes, `x86_64`: `14,074,456` bytes), `libandroidx.graphics.path.so`, and `libdatastore_shared_counter.so`.

## Device Installation & Launch

- **Target device**: Motorola Edge 30 (`ZD2225HF8Q`)
- **Install**: `scripts/aid-install.ps1 -Device ZD2225HF8Q -Launch` (`Performing Streamed Install` -> `Success`)
- **Coexistence**: Both `com.mrsep.musicrecognizer.debug` and `com.aid.audioidentifier.debug` are installed concurrently.
- **Launch & Logcat**: `MainActivity` launched cleanly (`pidof com.aid.audioidentifier.debug` = `27718`), `arm64-v8a` native libraries configured, 0 `AndroidRuntime:E` errors.

## Regression Checks

- **`testDebugUnitTest`**: `BUILD SUCCESSFUL` — 36 tests passed across 5 suites (`0` failures, `0` errors, `0` skipped).
- **`:app:lintDebug`**: `BUILD SUCCESSFUL` — `0` errors, `0` warnings, `1` pre-existing hint (`ReportShortcutUsage` in `MusicRecognizerApp.kt`).
- **Pre-existing upstream findings (unchanged from Phase 1)**: `:core:strings:lintDebug` has 2 pre-existing translation errors (`ExtraTranslation` in `values-sv`, `ImpliedQuantity` in `values-fr`) and 5 warnings; `detekt` has 82 pre-existing style issues across upstream modules.

## Remaining Limitations

- Local Git branch creation remains blocked by sandbox `.git` permissions.
- Physical regression testing of the 10 checklist items on `com.aid.audioidentifier.debug` requires user confirmation on Motorola Edge 30.
