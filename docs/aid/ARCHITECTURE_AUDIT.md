# Architecture audit

## Application structure

- `app`: application entry point, navigation, manifest, build configuration and app-level dependency injection.
- `core/domain`: domain models and repository/use-case contracts.
- `core/data`: repository implementations, preference mapping and persistence orchestration.
- `core/database`: Room database entities and DAOs for tracks and enqueued recognitions.
- `core/datastore`: Proto DataStore schemas and serializers for user preferences, providers and capture mode.
- `core/audio`: microphone and internal-device audio capture, recording sessions and WAV/MP4 encoders.
- `core/recognition`: provider implementations, response mapping and native fingerprint bridge.
- `core/metadata`: artwork, lyrics and external track-link metadata.
- `core/network`: Ktor/HTTP networking configuration.
- `feature/recognition`: recognition UI, history/queue, workers, notifications, Quick Settings and overlay services.
- `feature/preferences`: provider and permission-related settings UI.

## Recognition path

The main flow is `feature/recognition/.../domain/RecognitionInteractorImpl.kt` -> `core/recognition/.../RecognitionServiceFactoryImpl.kt` -> the selected provider service. Providers are selected through `RecognitionProvider` and persisted by Proto DataStore.

### Shazam

`core/recognition/.../shazam/ShazamRecognitionService.kt` sends a Shazam-compatible request. `ShazamSignatureGeneratorSongRec.kt` calls the Rust/JNI bridge in `SongRecSignature.kt`; the native implementation is in `core/recognition/native/songrecfp`. Response mapping is in `ShazamResponseJsonMapper.kt`. This path is the no-app-supplied-credential provider, but it depends on an external service and is not a contractual guarantee of permanent or authorized access.

### Other providers

- AudD: `core/recognition/.../audd/AuddRecognitionService.kt`; configuration and response fixtures exist under `core/recognition/src/test`.
- ACRCloud: `core/recognition/.../acrcloud/AcrCloudRecognitionService.kt`; requires user-supplied ACRCloud configuration.

## Audio capture

`core/audio/.../audiorecord/AudioRecordingControllerFactory.kt` selects recording controllers. Microphone capture uses Android recording APIs. Internal audio capture uses `MediaProjection` where supported and permitted. The app requests `RECORD_AUDIO`, foreground-service microphone/media-projection permissions and related runtime permissions.

## Floating overlay and system integration

- Controller/service: `feature/recognition/.../service/RecognitionControlService.kt` and `RecognitionControlActivity.kt`.
- Window implementation: `.../service/floating/FloatingWindowController.kt`.
- Drag/positioning: `.../service/floating/core/Dragger.kt`, `WindowPosition.kt`, `LayoutParams.kt`.
- Overlay UI: `.../service/floating/ui/MainWindow.kt`, `ExtraWindow.kt`, `DismissWindow.kt`.
- Quick Settings: `OneTimeRecognitionTileService.kt` and `AutoRecognitionTileService.kt`.
- Background/automatic recognition: `AutoRecognitionService.kt`, scheduler workers and notification helpers.
- Manifest permissions include `SYSTEM_ALERT_WINDOW`, foreground-service permissions, boot, notification, wake-lock and battery-optimization related permissions.

## Persistence and extension points

Track and recognition history are already represented by `core/database` and `core/data/enqueued`. Future AID download actions can attach at the recognition result/track action layer without altering the provider or fingerprinting code. A source-adapter interface, priority policy, authorized-source validation, progress state and a separate download-history table should be added later.

## Important limitations

The repository contains network-dependent recognition providers. “Free” in the tested Shazam path means no configured paid API key in this app; it does not establish service authorization, availability, rate limits or long-term compatibility.
