# SpotiFLAC Build & F01 Feasibility Handoff (to Codex)

Handoff created: `2026-11-28`  
Workspace: `C:\Users\Admin\Downloads\Projects\SpotiFLAC`  
Source commit: `db1e3ff6e34247515829453eada2d22d41c7b3b0` (`db1e3ff`, `5.2.7+166`)  
Published release ref: `spotiflac-app/spotiflac-releases` `v5.2.7` (`2026-11-08T21:59:42Z`; upstream repo has no Git tags)

> `C:\Users\Admin\Downloads\Projects\AID` was **not modified**. Pre-F01 AID backup remains intact at `C:\Users\Admin\Downloads\Projects\AID\backups\poc-direct-download\`.

---

## 1. Current Task Status

- **SpotiFLAC Lite ARM64 release APK build (`assembleRelease`)**: **Completed (`exit code 0`, `2818.1s`)** right during handoff inspection.
- **No build/install tasks remain running.**
- **ADB device (`ZD2225HF8Q`, Motorola Edge 30)**: Connected over USB in `unauthorized` state; APK installation and device launch were not executed.

---

## 2. Completed Work

1. **Dependencies & SDKs installed/verified on Windows**:
   - Rust `1.99.0-x86_64-pc-windows-msvc` (pinned by `rust_backend\rust-toolchain.toml`, target `aarch64-linux-android` added)
   - `LLVM 23.1.6`, `Python 3.13.17` (user scope)
   - Android SDK `ndk/30.0.16248370`, `cmake/4.1.2`, `build-tools/37.0.0`
   - Flutter SDK semantics geometry patch applied via `prepare_flutter_sdk.dart`
2. **Rust backend & bindings compiled and staged**:
   - Host DLL: `rust_backend\target\release\spotiflac_mobile.dll`
   - UniFFI Kotlin bindings: `rust_backend\target\bindings\kotlin\com\spotiflac\backend\spotiflac_mobile.kt` (+ Swift bindings in `rust_backend\target\bindings\swift\`)
   - Android ARM64 library: `rust_backend\target\android\jniLibs\arm64-v8a\libspotiflac_mobile.so`
3. **C++ native audio engine compiled**:
   - `build\app\intermediates\cxx\RelWithDebInfo\2l3t1m35\obj\arm64-v8a\libspotiflac_audio.so`
4. **Standalone SpotiFLAC Lite ARM64 release APK built & verified**:
   - APK: `C:\Users\Admin\Downloads\Projects\SpotiFLAC\build\app\outputs\flutter-apk\app-arm64-v8a-release.apk`
   - Size: `74,064,140` bytes (`70.6 MB`)
   - SHA-256: `2A6ACA95A64DA2015575B63661B69E1C866C6FA602B5D542FE6FB227A7C57A02`
   - Also emitted `build\app\outputs\flutter-apk\app-release.apk` (`74,064,140` bytes, SHA-256 `9EA249278CF8D643B726A41FA607B89F1E3A69902DF6D1A817E1EDD2E3107814`)
   - Symbols: `build\symbols\android\app.android-arm64.symbols` (`11,733,856` bytes)
   - `scripts\check_backend_apk.py ... --backend rust --abis arm64-v8a`: **OK (`exit 0`)**
   - `aapt2 dump badging`: `package: name='com.spotiflac.app' versionCode='2166' versionName='5.2.7' compileSdkVersion='37' minSdkVersion:'24' targetSdkVersion:'37'`
   - `apksigner verify --verbose`: **Verifies** (APK Signature Scheme v2, 1 signer)
   - Verified 19 `arm64-v8a` `.so` libraries in `mergeReleaseNativeLibs\out\lib\arm64-v8a`: includes `libspotiflac_mobile.so`, `libspotiflac_audio.so`, `libflutter.so`, `libapp.so`, `libjnidispatch.so`, `libsmb2.so`, FFmpegKit (`libffmpegkit.so`, `libav*`, `libsw*`), `libc++_shared.so`, `libdartjni.so`, `libdatastore_shared_counter.so`, and `libspotiflac_discord.so` (`8,960` B Lite stub).

---

## 3. Modified & Generated Files

### Tracked modification in SpotiFLAC
- `scripts/build_rust_backend.sh`: Patched for Windows Git Bash (`MINGW*|MSYS*|CYGWIN*`) so Gradle `buildRustBackend` and standalone invocations work without WSL:
  - Maps Windows host library to `$CARGO_TARGET_DIR/release/spotiflac_mobile.dll` with `cygpath -m` paths
  - Uses `NDK_HOST="windows-x86_64"`, `.cmd` clang wrappers, `.exe` `llvm-ar`, and `-f` linker existence checks for `.cmd`
  - Points `LIBCLANG_PATH` and `-resource-dir` to NDK 30's bundled `libclang.dll` / Clang 21 resource headers (fixing `rquickjs-sys` `stdbool.h` bindgen errors)

### Modified outside repo
- `C:\src\flutter\packages\flutter\lib\src\rendering\object.dart` (via SpotiFLAC's `prepare_flutter_sdk.dart`)

### Preserved generated/untracked files in SpotiFLAC (gitignored)
- `.release-defines.json`, `android/local.properties`, `.dart_tool/`, `.flutter-plugins-dependencies`
- `lib/l10n/app_localizations*.dart`
- `rust_backend/target/` (host DLL, Kotlin/Swift bindings, `arm64-v8a` `.so`, Cargo caches)
- `build/` and `android/.gradle/`, `android/app/.cxx/`, `third_party/spotiflac_discord/android/.cxx/`

---

## 4. Toolchain Paths

- **Flutter / Dart**: `C:\src\flutter\bin` (`Flutter 3.47.7`, `Dart 3.13.5`)
- **Java (Android Studio JBR)**: `C:\Program Files\Android\Android Studio\jbr` (`OpenJDK 25.0.3`)
- **Android SDK**: `C:\Users\Admin\AppData\Local\Android\Sdk`
- **Android NDK**: `C:\Users\Admin\AppData\Local\Android\Sdk\ndk\30.0.16248370`
- **CMake**: `C:\Users\Admin\AppData\Local\Android\Sdk\cmake\4.1.2`
- **Build Tools**: `C:\Users\Admin\AppData\Local\Android\Sdk\build-tools\37.0.0` (`aapt2.exe`, `apksigner.bat`)
- **ADB**: `C:\Users\Admin\AppData\Local\Android\Sdk\platform-tools\adb.exe`
- **Rust / Cargo**: `C:\Users\Admin\.cargo\bin` (`rustc 1.99.0` inside `rust_backend`; system default `1.100.1`)
- **LLVM**: `C:\Program Files\LLVM\bin` (`23.1.6`)
- **MSVC Build Tools**: `C:\Program Files (x86)\Microsoft Visual Studio\2022\BuildTools` (`MSVC 14.44.35207`)
- **Python**: `C:\Users\Admin\AppData\Local\Programs\Python\Python313\python.exe` (`3.13.17`)
- **Git Bash**: `C:\Program Files\Git\bin\bash.exe`

---

## 5. Exact Build Command & Required Environment Variables

> Note: Ensure `Python313` precedes `%LOCALAPPDATA%\Microsoft\WindowsApps` on `PATH` (otherwise the Windows Store alias shadows `python`), and include `C:\Program Files\Git\bin` on `PATH` for Gradle's `buildRustBackend` task.

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:ANDROID_HOME = "C:\Users\Admin\AppData\Local\Android\Sdk"
$env:ANDROID_NDK_HOME = "C:\Users\Admin\AppData\Local\Android\Sdk\ndk\30.0.16248370"
$env:SPOTIFLAC_DISCORD_SDK = "0"
$env:SPOTIFLAC_RUST_ANDROID_ABIS = "arm64-v8a"
$env:PATH = "$env:USERPROFILE\.cargo\bin;C:\Users\Admin\AppData\Local\Programs\Python\Python313;C:\Program Files\Git\bin;C:\Program Files\Android\Android Studio\jbr\bin;C:\src\flutter\bin;$env:PATH"

Set-Location "C:\Users\Admin\Downloads\Projects\SpotiFLAC"

# 1. Optional standalone Rust backend rebuild:
& "C:\Program Files\Git\bin\bash.exe" scripts/build_rust_backend.sh android

# 2. Prepare public release dart-defines:
& python scripts\prepare_release_config.py --repository spotiflac-app/spotiflac-releases

# 3. Build Lite ARM64 release APK:
C:\src\flutter\bin\flutter.bat build apk --release --obfuscate --split-debug-info build/symbols/android --split-per-abi --target-platform android-arm64 --dart-define="GIT_COMMIT=db1e3ff" --dart-define-from-file=.release-defines.json

# 4. Verify APK backend & ABI payload:
& python scripts\check_backend_apk.py build\app\outputs\flutter-apk\app-arm64-v8a-release.apk --backend rust --abis arm64-v8a
```

---

## 6. Remaining Steps (F01)

1. Authorize USB debugging on Motorola Edge 30 (`ZD2225HF8Q`) and confirm `com.aid.audioidentifier.debug` and `com.mrsep.musicrecognizer.debug` remain installed.
2. Stream-install `build\app\outputs\flutter-apk\app-arm64-v8a-release.apk` (`adb -s ZD2225HF8Q install -r ...`), launch `com.spotiflac.app`, and check Logcat for startup/JNI/Flutter errors.
3. Run manual verification on device: search, authorized download, FLAC playback/validation, SAF folder selection, and local library persistence.
4. Complete the written F01 feasibility evaluation before modifying AID:
   - Intent/deep-link bridge (`ACTION_SEND` / `ACTION_VIEW` / custom search action routing into `TrackNotifier.search`)
   - Flutter Add-to-App compatibility vs AID host (`ComponentActivity` vs `AudioServicePlugin` cached engine, `FAIL_ON_PROJECT_REPOS` in `AID/settings.gradle.kts`, conflicting `tools:node="remove"` on `RECORD_AUDIO`/`FOREGROUND_SERVICE_MICROPHONE` in SpotiFLAC's manifest, ABI alignment to `arm64-v8a`/`armeabi-v7a`)
   - Combined licensing obligations (`AID` `GPL-3.0-or-later` + `SpotiFLAC` `LGPL-3.0-only` / FFmpegKit LGPL-3.0 / third-party notices)
