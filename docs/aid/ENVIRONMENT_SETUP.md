# Environment setup

## Verified environment

- **Git**: `2.55.0.windows.3` (`.git` directory writes remain blocked inside agent sandboxes).
- **Java/JDK**: Android Studio bundled JBR OpenJDK `25.0.3` at `C:\Program Files\Android\Android Studio\jbr`.
- **Android SDK**: `C:\Users\Admin\AppData\Local\Android\Sdk` (platforms `35`, `36`, `37.0`, `37.2`; build-tools `36.0.0`; NDK `28.2.13676358`; ADB `37.0.1-15733141`).
- **Gradle**: Wrapper `gradlew.bat` (`9.9.3`), AGP `9.5.3`, Kotlin `2.4.21`, Compose BOM `2026.11.01`.
- **Rust / Cargo**: `1.95.0-x86_64-pc-windows-msvc` pinned via `core/recognition/native/songrecfp/rust-toolchain.toml` with Android targets; `cargo-ndk 4.1.2`.
- **MSVC & Windows SDK**: Visual Studio Build Tools 2022 (`14.44.35207`) + Windows SDK `10.0.26100.0`.

## Development scripts

- `scripts/aid-build.ps1`: Sets JDK, Android SDK, Rust/Cargo, MSVC, and Windows SDK environment variables and runs Gradle.
- `scripts/aid-install.ps1`: Verifies `com.aid.audioidentifier.debug`, selects target device (`-Device <serial>` when multiple devices exist), and performs streamed ADB install (`-Launch` optional).
- `scripts/aid-build-install.ps1`: Builds `assembleDebug` and installs onto the selected device.
- `scripts/aid-logcat.ps1`: Streams or dumps Logcat (`-Dump`, `-Clear`, `-Device <serial>`) for `com.aid.audioidentifier.debug`.
