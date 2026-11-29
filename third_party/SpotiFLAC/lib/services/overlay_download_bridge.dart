import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:spotiflac/utils/logger.dart';

final _log = AppLogger('OverlayDownloadBridge');

class OverlayDownloadRequest {
  final String requestId;
  final String title;
  final String artist;
  final String? album;
  final String? isrc;
  final int? durationMs;
  final String? artworkUrl;
  final String? spotifyUrl;
  final String? tidalUrl;
  final String? deezerUrl;
  final String? appleMusicUrl;

  const OverlayDownloadRequest({
    required this.requestId,
    required this.title,
    required this.artist,
    this.album,
    this.isrc,
    this.durationMs,
    this.artworkUrl,
    this.spotifyUrl,
    this.tidalUrl,
    this.deezerUrl,
    this.appleMusicUrl,
  });

  static OverlayDownloadRequest? fromMap(Map<dynamic, dynamic>? raw) {
    if (raw == null) return null;
    final title = raw['title']?.toString().trim() ?? '';
    final artist = raw['artist']?.toString().trim() ?? '';
    if (title.isEmpty && artist.isEmpty) return null;
    final durationRaw = raw['durationMs'];
    final durationMs = durationRaw is num ? durationRaw.toInt() : null;
    String? nonEmpty(dynamic value) {
      final s = value?.toString().trim();
      return (s == null || s.isEmpty) ? null : s;
    }

    return OverlayDownloadRequest(
      requestId:
          nonEmpty(raw['requestId']) ??
          DateTime.now().microsecondsSinceEpoch.toString(),
      title: title,
      artist: artist,
      album: nonEmpty(raw['album']),
      isrc: nonEmpty(raw['isrc']),
      durationMs: durationMs,
      artworkUrl: nonEmpty(raw['artworkUrl']),
      spotifyUrl: nonEmpty(raw['spotifyUrl']),
      tidalUrl: nonEmpty(raw['tidalUrl']),
      deezerUrl: nonEmpty(raw['deezerUrl']),
      appleMusicUrl: nonEmpty(raw['appleMusicUrl']),
    );
  }
}

class OverlayDownloadSessionNotifier extends Notifier<OverlayDownloadRequest?> {
  @override
  OverlayDownloadRequest? build() => null;

  void show(OverlayDownloadRequest request) {
    state = request;
  }

  void clear({String? requestId}) {
    if (requestId != null && state != null && state!.requestId != requestId) {
      return;
    }
    state = null;
  }
}

final overlayDownloadSessionProvider =
    NotifierProvider<OverlayDownloadSessionNotifier, OverlayDownloadRequest?>(
      OverlayDownloadSessionNotifier.new,
    );

class VerificationWebViewStateEvent {
  final String state;
  final int? progress;
  final String? errorMessage;
  final int? errorCode;
  final String? url;

  const VerificationWebViewStateEvent({
    required this.state,
    this.progress,
    this.errorMessage,
    this.errorCode,
    this.url,
  });

  factory VerificationWebViewStateEvent.fromMap(Map<dynamic, dynamic>? raw) {
    final progressRaw = raw?['progress'];
    final errorCodeRaw = raw?['errorCode'];
    return VerificationWebViewStateEvent(
      state: raw?['state']?.toString() ?? 'loading',
      progress: progressRaw is num ? progressRaw.toInt() : null,
      errorMessage: raw?['errorMessage']?.toString(),
      errorCode: errorCodeRaw is num ? errorCodeRaw.toInt() : null,
      url: raw?['url']?.toString(),
    );
  }
}

class OverlayDownloadBridge {
  OverlayDownloadBridge._();

  static const MethodChannel _channel = MethodChannel(
    'com.spotiflac.app/overlay_download',
  );

  static bool _initialized = false;
  static ProviderContainer? _container;
  static final StreamController<String> _verificationGrantController =
      StreamController<String>.broadcast();
  static final StreamController<VerificationWebViewStateEvent>
  _verificationStateController =
      StreamController<VerificationWebViewStateEvent>.broadcast();

  static Stream<String> verificationGrantEvents() =>
      _verificationGrantController.stream;

  static Stream<VerificationWebViewStateEvent>
  verificationWebViewStateEvents() => _verificationStateController.stream;

  static Future<void> initialize(ProviderContainer container) async {
    _container = container;
    if (!_initialized) {
      _initialized = true;
      _channel.setMethodCallHandler((call) async {
        switch (call.method) {
          case 'showOverlayDownloadSheet':
            final raw = call.arguments as Map<dynamic, dynamic>?;
            final request = OverlayDownloadRequest.fromMap(raw);
            if (request != null) {
              _container
                  ?.read(overlayDownloadSessionProvider.notifier)
                  .show(request);
            }
            return null;
          case 'cancelOverlayDownloadSheet':
            final raw = call.arguments as Map<dynamic, dynamic>?;
            final requestId = raw?['requestId']?.toString();
            _container
                ?.read(overlayDownloadSessionProvider.notifier)
                .clear(requestId: requestId);
            return null;
          case 'onVerificationGrantReceived':
            final raw = call.arguments as Map<dynamic, dynamic>?;
            final payload = raw?['payload']?.toString().trim() ?? '';
            if (payload.isNotEmpty) {
              _verificationGrantController.add(payload);
            }
            return null;
          case 'onVerificationWebViewState':
            final raw = call.arguments as Map<dynamic, dynamic>?;
            _verificationStateController.add(
              VerificationWebViewStateEvent.fromMap(raw),
            );
            return null;
          default:
            throw MissingPluginException('Unsupported method ${call.method}');
        }
      });
    }

    try {
      final pending = await _channel.invokeMapMethod<dynamic, dynamic>(
        'consumePendingOverlayDownloadRequest',
      );
      final request = OverlayDownloadRequest.fromMap(pending);
      if (request != null) {
        container.read(overlayDownloadSessionProvider.notifier).show(request);
      }
    } catch (e) {
      _log.d('No pending overlay download request: $e');
    }
  }

  static Future<void> closeNativeOverlay({String? requestId}) async {
    await stopVerificationWebView();
    _container
        ?.read(overlayDownloadSessionProvider.notifier)
        .clear(requestId: requestId);
    try {
      await _channel.invokeMethod<void>(
        'closeOverlayDownloadSheet',
        requestId != null ? {'requestId': requestId} : null,
      );
    } catch (e) {
      _log.w('Failed closing native overlay download sheet: $e');
    }
  }

  static Future<bool> startVerificationWebView({
    required String url,
    required double left,
    required double top,
    required double width,
    required double height,
    required double cornerRadiusPx,
  }) async {
    try {
      final started = await _channel.invokeMethod<bool>(
        'startVerificationWebView',
        {
          'url': url,
          'left': left.round(),
          'top': top.round(),
          'width': width.round(),
          'height': height.round(),
          'cornerRadiusPx': cornerRadiusPx,
        },
      );
      return started ?? false;
    } catch (e) {
      _log.w('Failed starting embedded verification WebView: $e');
      return false;
    }
  }

  static Future<void> updateVerificationWebViewBounds({
    required double left,
    required double top,
    required double width,
    required double height,
    required double cornerRadiusPx,
    bool visible = true,
  }) async {
    try {
      await _channel.invokeMethod<void>('updateVerificationWebViewBounds', {
        'left': left.round(),
        'top': top.round(),
        'width': width.round(),
        'height': height.round(),
        'cornerRadiusPx': cornerRadiusPx,
        'visible': visible,
      });
    } catch (_) {}
  }

  static Future<void> reloadVerificationWebView() async {
    try {
      await _channel.invokeMethod<void>('reloadVerificationWebView');
    } catch (_) {}
  }

  static Future<void> stopVerificationWebView() async {
    try {
      await _channel.invokeMethod<void>('stopVerificationWebView');
    } catch (_) {}
  }
}
