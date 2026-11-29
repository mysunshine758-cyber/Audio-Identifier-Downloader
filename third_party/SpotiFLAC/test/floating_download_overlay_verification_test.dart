import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:spotiflac/l10n/app_localizations.dart';
import 'package:spotiflac/models/download_item.dart';
import 'package:spotiflac/models/settings.dart';
import 'package:spotiflac/models/track.dart';
import 'package:spotiflac/providers/default_extension_setup_provider.dart';
import 'package:spotiflac/providers/download_queue_provider.dart';
import 'package:spotiflac/providers/extension_provider.dart';
import 'package:spotiflac/providers/settings_provider.dart';
import 'package:spotiflac/services/overlay_download_bridge.dart';
import 'package:spotiflac/widgets/floating_download_overlay.dart';

class _TestSettings extends SettingsNotifier {
  @override
  AppSettings build() => const AppSettings(defaultService: 'tidal');
}

class _TestExtensions extends ExtensionNotifier {
  @override
  ExtensionState build() => const ExtensionState(
    isInitialized: true,
    extensions: [
      Extension(
        id: 'spotify-web',
        name: 'spotify-web',
        displayName: 'Spotify Web',
        version: '1.0.0',
        description: '',
        enabled: true,
        status: 'loaded',
        hasMetadataProvider: true,
      ),
      Extension(
        id: 'tidal',
        name: 'tidal',
        displayName: 'Tidal',
        version: '1.2.5',
        description: '',
        enabled: true,
        status: 'loaded',
        hasDownloadProvider: true,
        qualityOptions: [
          QualityOption(id: 'LOSSLESS', label: 'FLAC'),
          QualityOption(id: 'HIGH', label: '320 kbps'),
        ],
      ),
    ],
  );

  @override
  Future<void> ensureInitialized() async {}

  @override
  void refreshEnabledExtensionHealth({bool force = false}) {}
}

class _TestSetup extends DefaultExtensionSetupNotifier {
  @override
  DefaultExtensionSetupState build() => const DefaultExtensionSetupState(
    status: DefaultExtensionSetupStatus.completed,
  );

  @override
  Future<void> waitIfRunning() async {}
}

class _RecordedEnqueue {
  final Track track;
  final String service;
  final String? qualityOverride;

  const _RecordedEnqueue({
    required this.track,
    required this.service,
    required this.qualityOverride,
  });
}

class _RecordingQueueNotifier extends DownloadQueueNotifier {
  final List<_RecordedEnqueue> enqueued = [];

  @override
  DownloadQueueState build() => const DownloadQueueState();

  @override
  String addToQueue(
    Track track,
    String service, {
    String? qualityOverride,
    String? playlistName,
    int? playlistPosition,
  }) {
    enqueued.add(
      _RecordedEnqueue(
        track: track,
        service: service,
        qualityOverride: qualityOverride,
      ),
    );
    return 'item-${enqueued.length}';
  }
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  const backendChannel = MethodChannel('com.spotiflac.app/backend');
  const overlayChannel = MethodChannel('com.spotiflac.app/overlay_download');
  final messenger =
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;

  late List<MethodCall> overlayCalls;
  late List<MethodCall> backendCalls;
  late _RecordingQueueNotifier queueNotifier;

  OverlayDownloadRequest sampleRequest(String id) => OverlayDownloadRequest(
    requestId: id,
    title: 'Sample Song',
    artist: 'Sample Artist',
    spotifyUrl: 'https://open.spotify.com/track/123',
  );

  void setupChannels({
    required Future<Object?> Function(MethodCall call) onBackend,
    Future<Object?> Function(MethodCall call)? onOverlay,
  }) {
    overlayCalls = [];
    backendCalls = [];
    messenger.setMockMethodCallHandler(backendChannel, (call) async {
      backendCalls.add(call);
      switch (call.method) {
        case 'findURLHandler':
          return 'spotify-web';
        case 'handleURLWithExtension':
          return {
            'type': 'track',
            'extension_id': 'spotify-web',
            'track': {
              'id': 'sp-123',
              'name': 'Sample Song',
              'artists': 'Sample Artist',
              'album': 'Sample Album',
              'duration_ms': 185000,
            },
          };
        case 'checkExtensionHealth':
          return {'healthy': true};
        case 'getCompetingCallbackHandlers':
          return const <Map<String, String>>[];
        case 'isDownloadServiceRunning':
          return true;
        default:
          return onBackend(call);
      }
    });
    messenger.setMockMethodCallHandler(overlayChannel, (call) async {
      overlayCalls.add(call);
      if (onOverlay != null) {
        return onOverlay(call);
      }
      if (call.method == 'startVerificationWebView') return true;
      return null;
    });
  }

  tearDown(() {
    messenger.setMockMethodCallHandler(backendChannel, null);
    messenger.setMockMethodCallHandler(overlayChannel, null);
  });

  Future<ProviderContainer> pumpHost(
    WidgetTester tester,
    OverlayDownloadRequest request,
  ) async {
    queueNotifier = _RecordingQueueNotifier();
    final container = ProviderContainer(
      overrides: [
        settingsProvider.overrideWith(_TestSettings.new),
        extensionProvider.overrideWith(_TestExtensions.new),
        defaultExtensionSetupProvider.overrideWith(_TestSetup.new),
        downloadQueueProvider.overrideWith(() => queueNotifier),
      ],
    );
    addTearDown(container.dispose);

    await OverlayDownloadBridge.initialize(container);
    await tester.pumpWidget(
      UncontrolledProviderScope(
        container: container,
        child: MaterialApp(
          localizationsDelegates: AppLocalizations.localizationsDelegates,
          supportedLocales: AppLocalizations.supportedLocales,
          home: FloatingDownloadOverlayHost(request: request),
        ),
      ),
    );
    await tester.pumpAndSettle();
    return container;
  }

  testWidgets('normal flow enqueues immediately and closes when unchallenged', (
    tester,
  ) async {
    setupChannels(
      onBackend: (call) async {
        if (call.method == 'getExtensionPendingAuth') return null;
        return null;
      },
    );

    await pumpHost(tester, sampleRequest('req-normal'));

    expect(find.byType(FloatingDownloadOverlayHost), findsOneWidget);
    expect(find.text('320 kbps'), findsOneWidget);
    await tester.tap(find.text('320 kbps'));
    await tester.pumpAndSettle();

    expect(queueNotifier.enqueued, hasLength(1));
    expect(queueNotifier.enqueued.single.service, 'tidal');
    expect(queueNotifier.enqueued.single.qualityOverride, 'HIGH');
    expect(find.text('Verification'), findsNothing);
    expect(
      overlayCalls.any((c) => c.method == 'startVerificationWebView'),
      isFalse,
    );
    expect(
      overlayCalls.any((c) => c.method == 'closeOverlayDownloadSheet'),
      isTrue,
    );
  });

  testWidgets('verification flow expands sheet and resumes download on grant', (
    tester,
  ) async {
    setupChannels(
      onBackend: (call) async {
        if (call.method == 'getExtensionPendingAuth') {
          return {
            'extension_id': 'tidal',
            'auth_url':
                'https://api.zarz.moe/v2/challenge?id=ch_1&state=nonce-abc&cb=spotiflac://session-grant?state=nonce-abc',
            'state': 'nonce-abc',
          };
        }
        if (call.method == 'completeExtensionSessionGrant') {
          return true;
        }
        return null;
      },
    );

    await pumpHost(tester, sampleRequest('req-verify'));

    await tester.tap(find.text('320 kbps'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 50));

    // Sheet remains open in verification state; nothing enqueued prematurely.
    expect(find.text('Verification'), findsOneWidget);
    expect(
      find.text('Complete this security check to continue your download.'),
      findsOneWidget,
    );
    expect(
      find.text('Your download will start automatically after verification.'),
      findsOneWidget,
    );
    expect(queueNotifier.enqueued, isEmpty);
    expect(
      overlayCalls.any((c) => c.method == 'startVerificationWebView'),
      isTrue,
    );

    // Simulate in-WebView MornyeGrant callback via native overlay channel.
    await messenger.handlePlatformMessage(
      overlayChannel.name,
      const StandardMethodCodec().encodeMethodCall(
        const MethodCall('onVerificationGrantReceived', {
          'payload': 'spotiflac://session-grant?state=nonce-abc&grant=tok-999',
        }),
      ),
      (_) {},
    );
    await tester.pumpAndSettle();

    final grantCall = backendCalls.singleWhere(
      (c) => c.method == 'completeExtensionSessionGrant',
    );
    expect(grantCall.arguments, {'extension_id': 'tidal', 'grant': 'tok-999'});
    expect(queueNotifier.enqueued, hasLength(1));
    expect(queueNotifier.enqueued.single.service, 'tidal');
    expect(queueNotifier.enqueued.single.qualityOverride, 'HIGH');
    expect(
      overlayCalls.any((c) => c.method == 'stopVerificationWebView'),
      isTrue,
    );
    expect(
      overlayCalls.any((c) => c.method == 'closeOverlayDownloadSheet'),
      isTrue,
    );
  });

  testWidgets('mismatched state rejected and cancel leaves queue empty', (
    tester,
  ) async {
    setupChannels(
      onBackend: (call) async {
        if (call.method == 'getExtensionPendingAuth') {
          return {
            'extension_id': 'tidal',
            'auth_url':
                'https://api.zarz.moe/v2/challenge?id=ch_2&state=expected-state',
            'state': 'expected-state',
          };
        }
        return null;
      },
    );

    await pumpHost(tester, sampleRequest('req-cancel'));

    await tester.tap(find.text('320 kbps'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 50));

    // Wrong state grant must not be accepted or queued.
    await messenger.handlePlatformMessage(
      overlayChannel.name,
      const StandardMethodCodec().encodeMethodCall(
        const MethodCall('onVerificationGrantReceived', {
          'payload':
              'spotiflac://session-grant?state=tampered-state&grant=tok-bad',
        }),
      ),
      (_) {},
    );
    await tester.pump();

    expect(
      backendCalls.any((c) => c.method == 'completeExtensionSessionGrant'),
      isFalse,
    );
    expect(queueNotifier.enqueued, isEmpty);
    expect(find.text('Verification'), findsOneWidget);

    // User cancels verification via close button.
    await tester.tap(find.byIcon(Icons.close_rounded));
    await tester.pumpAndSettle();

    expect(queueNotifier.enqueued, isEmpty);
    expect(
      overlayCalls.any((c) => c.method == 'stopVerificationWebView'),
      isTrue,
    );
    expect(
      overlayCalls.any((c) => c.method == 'closeOverlayDownloadSheet'),
      isTrue,
    );
  });

  testWidgets('preflight error shows retry without enqueueing duplicate', (
    tester,
  ) async {
    var failPreflight = true;
    setupChannels(
      onBackend: (call) async {
        if (call.method == 'getExtensionPendingAuth') {
          if (failPreflight) {
            throw PlatformException(code: 'ERR', message: 'Network unreachable');
          }
          return null;
        }
        return null;
      },
    );

    await pumpHost(tester, sampleRequest('req-err'));

    await tester.tap(find.text('320 kbps'));
    await tester.pumpAndSettle();

    expect(queueNotifier.enqueued, isEmpty);
    expect(find.text('Retry'), findsOneWidget);

    failPreflight = false;
    await tester.tap(find.text('Retry'));
    await tester.pumpAndSettle();

    expect(queueNotifier.enqueued, hasLength(1));
    expect(
      overlayCalls.any((c) => c.method == 'closeOverlayDownloadSheet'),
      isTrue,
    );
  });
}
