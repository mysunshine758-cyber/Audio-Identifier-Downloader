import 'dart:async';
import 'dart:io';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:spotiflac/l10n/l10n.dart';
import 'package:spotiflac/models/track.dart';
import 'package:spotiflac/providers/default_extension_setup_provider.dart';
import 'package:spotiflac/providers/download_queue_provider.dart';
import 'package:spotiflac/providers/extension_provider.dart';
import 'package:spotiflac/providers/settings_provider.dart';
import 'package:spotiflac/services/overlay_download_bridge.dart';
import 'package:spotiflac/services/platform_bridge.dart';
import 'package:spotiflac/theme/spotiflac_theme.dart';
import 'package:spotiflac/utils/extension_auth_launcher.dart';
import 'package:spotiflac/utils/extension_session_callback.dart';
import 'package:spotiflac/utils/logger.dart';
import 'package:spotiflac/widgets/app_bottom_sheet.dart';
import 'package:spotiflac/widgets/app_loading_indicator.dart';
import 'package:spotiflac/widgets/download_service_picker.dart';
import 'package:spotiflac/widgets/expressive_button.dart';
import 'package:spotiflac/widgets/spotiflac_chrome.dart';

final _log = AppLogger('FloatingDownloadOverlay');

class FloatingDownloadOverlayHost extends ConsumerStatefulWidget {
  final OverlayDownloadRequest request;

  const FloatingDownloadOverlayHost({super.key, required this.request});

  @override
  ConsumerState<FloatingDownloadOverlayHost> createState() =>
      _FloatingDownloadOverlayHostState();
}

class _FloatingDownloadOverlayHostState
    extends ConsumerState<FloatingDownloadOverlayHost> {
  final GlobalKey<NavigatorState> _overlayNavKey = GlobalKey<NavigatorState>();
  String? _presentedRequestId;
  int _presentationSerial = 0;
  bool _sheetOpen = false;
  Future<void>? _pendingQueueConfirm;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addPostFrameCallback((_) {
      unawaited(_presentForRequest(widget.request));
    });
  }

  @override
  void didUpdateWidget(covariant FloatingDownloadOverlayHost oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (widget.request.requestId != oldWidget.request.requestId) {
      WidgetsBinding.instance.addPostFrameCallback((_) {
        unawaited(_presentForRequest(widget.request));
      });
    }
  }

  Future<void> _submitQueueAndStartService(
    ProviderContainer container,
    Track track,
    String quality,
    String service,
  ) async {
    try {
      final queueNotifier = container.read(downloadQueueProvider.notifier);
      queueNotifier.addToQueue(track, service, qualityOverride: quality);
      // Keep SpotiFLACFloatingSheetActivity alive briefly while Android
      // DownloadService starts in the foreground; afterwards background download
      // continues safely once the overlay Activity finishes.
      if (Platform.isAndroid) {
        final deadline = DateTime.now().add(const Duration(milliseconds: 1000));
        while (DateTime.now().isBefore(deadline)) {
          try {
            if (await PlatformBridge.isDownloadServiceRunning()) break;
          } catch (_) {}
          await Future<void>.delayed(const Duration(milliseconds: 30));
        }
      }
    } catch (e) {
      _log.w('Failed waiting for foreground download handoff: $e');
    }
  }

  Future<void> _presentForRequest(OverlayDownloadRequest request) async {
    if (!mounted || _presentedRequestId == request.requestId) return;
    final localSerial = ++_presentationSerial;
    _presentedRequestId = request.requestId;

    var navContext = _overlayNavKey.currentContext;
    var navState = _overlayNavKey.currentState;
    for (
      var attempt = 0;
      attempt < 10 && (navContext == null || navState == null);
      attempt++
    ) {
      await WidgetsBinding.instance.endOfFrame;
      if (!mounted || localSerial != _presentationSerial) return;
      navContext = _overlayNavKey.currentContext;
      navState = _overlayNavKey.currentState;
    }
    if (navContext == null || navState == null) {
      _log.w(
        'Overlay navigator unavailable for ${request.requestId}; closing sheet',
      );
      await OverlayDownloadBridge.closeNativeOverlay(
        requestId: request.requestId,
      );
      return;
    }

    if (_sheetOpen) {
      navState.popUntil((route) => route.isFirst);
      await WidgetsBinding.instance.endOfFrame;
      if (!mounted || localSerial != _presentationSerial) return;
      navContext = _overlayNavKey.currentContext;
      if (navContext == null) {
        await OverlayDownloadBridge.closeNativeOverlay(
          requestId: request.requestId,
        );
        return;
      }
    }

    _sheetOpen = true;
    _pendingQueueConfirm = null;

    final container = ProviderScope.containerOf(context, listen: false);

    try {
      await showAppModalBottomSheet<void>(
        context: navContext,
        useRootNavigator: true,
        isScrollControlled: true,
        showDragHandle: !navContext.isSpotiFLAC,
        spotiflacGlass: false,
        constraints: BoxConstraints(
          maxWidth: 640,
          maxHeight: MediaQuery.sizeOf(navContext).height * 0.90,
        ),
        builder: (sheetCtx) {
          final sheetBody = _FloatingDownloadSheetFlow(
            request: request,
            onQueueSelected: (track, quality, service) {
              _pendingQueueConfirm = _submitQueueAndStartService(
                container,
                track,
                quality,
                service,
              );
            },
          );
          if (!sheetCtx.isSpotiFLAC) return sheetBody;
          return Padding(
            padding: const EdgeInsets.fromLTRB(12, 0, 12, 12),
            child: SpotiFLACGlassPanel.overlay(
              // Behind a transparent overlay Activity there is no Flutter scene to blur;
              // skip the expensive offscreen BackdropFilter pass for fluid sheet slides.
              blurEnabled: false,
              tintOpacity: 0.96,
              child: Column(
                mainAxisSize: MainAxisSize.min,
                children: [
                  const AppSheetHandle(),
                  Flexible(child: sheetBody),
                ],
              ),
            ),
          );
        },
      );
      if (localSerial == _presentationSerial && _pendingQueueConfirm != null) {
        await _pendingQueueConfirm;
      }
    } catch (e, stack) {
      _log.e('Error presenting overlay download sheet: $e', e, stack);
    } finally {
      if (localSerial == _presentationSerial) {
        _sheetOpen = false;
        _pendingQueueConfirm = null;
        await OverlayDownloadBridge.closeNativeOverlay(
          requestId: request.requestId,
        );
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    return Navigator(
      key: _overlayNavKey,
      onGenerateRoute: (_) => PageRouteBuilder<void>(
        opaque: false,
        barrierColor: Colors.transparent,
        pageBuilder: (_, _, _) => const Scaffold(
          backgroundColor: Colors.transparent,
          body: SizedBox.expand(),
        ),
      ),
    );
  }
}

enum _FlowStage { resolving, ambiguous, picker, checkingAuth, verification, error }

class _PendingVerifiedDownload {
  final Track track;
  final String quality;
  final String service;
  final Uri authUri;
  final String? expectedState;

  const _PendingVerifiedDownload({
    required this.track,
    required this.quality,
    required this.service,
    required this.authUri,
    required this.expectedState,
  });
}

class _WebViewBounds {
  final double left;
  final double top;
  final double width;
  final double height;
  final double cornerRadiusPx;
  final bool visible;

  const _WebViewBounds({
    required this.left,
    required this.top,
    required this.width,
    required this.height,
    required this.cornerRadiusPx,
    required this.visible,
  });

  bool matches(_WebViewBounds? other) {
    if (other == null) return false;
    return (left - other.left).abs() < 1.0 &&
        (top - other.top).abs() < 1.0 &&
        (width - other.width).abs() < 1.0 &&
        (height - other.height).abs() < 1.0 &&
        (cornerRadiusPx - other.cornerRadiusPx).abs() < 0.5 &&
        visible == other.visible;
  }
}

class _ScoredCandidate {
  final Track track;
  final int score;
  final bool isrcMatched;

  const _ScoredCandidate({
    required this.track,
    required this.score,
    required this.isrcMatched,
  });
}

class _FloatingDownloadSheetFlow extends ConsumerStatefulWidget {
  final OverlayDownloadRequest request;
  final void Function(Track track, String quality, String service)
  onQueueSelected;

  const _FloatingDownloadSheetFlow({
    required this.request,
    required this.onQueueSelected,
  });

  @override
  ConsumerState<_FloatingDownloadSheetFlow> createState() =>
      _FloatingDownloadSheetFlowState();
}

class _FloatingDownloadSheetFlowState
    extends ConsumerState<_FloatingDownloadSheetFlow>
    with WidgetsBindingObserver {
  _FlowStage _stage = _FlowStage.resolving;
  String _statusMessage = 'Preparing providers...';
  String? _errorMessage;
  bool _retryPendingDownloadSelection = false;
  List<_ScoredCandidate> _candidates = const [];
  Track? _resolvedTrack;
  int _resolveGeneration = 0;

  // Integrated verification state
  final GlobalKey _webViewSlotKey = GlobalKey();
  final TextEditingController _manualGrantController = TextEditingController();
  _PendingVerifiedDownload? _pendingVerifiedDownload;
  StreamSubscription<String>? _webViewGrantSub;
  StreamSubscription<VerificationWebViewStateEvent>? _webViewStateSub;
  StreamSubscription<ExtensionSessionGrantEvent>? _platformGrantSub;
  Timer? _verificationTimeoutTimer;
  Timer? _fallbackHintTimer;
  Timer? _boundsResyncTimer;
  _WebViewBounds? _lastSyncedBounds;
  bool _webViewStarted = false;
  bool _webViewReady = false;
  int _webViewProgress = 0;
  String? _verificationErrorMessage;
  bool _completingVerification = false;
  bool _verificationCompleted = false;
  bool _showFallbackPanel = false;
  bool _showQuietFallbackHint = false;
  bool _usedBrowserFallback = false;
  List<Map<String, String>> _competingCallbackHandlers = const [];

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    unawaited(_resolveTrack());
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    _teardownVerificationResources();
    _manualGrantController.dispose();
    super.dispose();
  }

  @override
  void didChangeMetrics() {
    if (_stage == _FlowStage.verification) {
      _scheduleWebViewBoundsSync(burstResync: true);
    }
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed &&
        _stage == _FlowStage.verification &&
        _usedBrowserFallback &&
        !_verificationCompleted) {
      unawaited(PlatformBridge.processPendingExtensionCallbacks());
    }
  }

  @override
  void didUpdateWidget(covariant _FloatingDownloadSheetFlow oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (widget.request.requestId != oldWidget.request.requestId) {
      _teardownVerificationResources();
      _pendingVerifiedDownload = null;
      _retryPendingDownloadSelection = false;
      unawaited(_resolveTrack());
    }
  }

  Future<void> _resolveTrack({bool retrySetup = false}) async {
    final generation = ++_resolveGeneration;
    setState(() {
      _stage = _FlowStage.resolving;
      _statusMessage = 'Preparing providers...';
      _errorMessage = null;
      _candidates = const [];
      _resolvedTrack = null;
    });

    try {
      await ref
          .read(extensionProvider.notifier)
          .ensureInitialized()
          .timeout(const Duration(seconds: 12));
      if (retrySetup) {
        await ref
            .read(defaultExtensionSetupProvider.notifier)
            .retrySetup()
            .timeout(const Duration(seconds: 15), onTimeout: () {});
      } else {
        await ref
            .read(defaultExtensionSetupProvider.notifier)
            .waitIfRunning()
            .timeout(const Duration(seconds: 8), onTimeout: () {});
      }
      if (!mounted || generation != _resolveGeneration) return;

      final extState = ref.read(extensionProvider);
      final enabledDownloads = extState.extensions
          .where((e) => e.enabled && e.hasDownloadProvider)
          .toList(growable: false);

      setState(() {
        _statusMessage = 'Resolving track metadata...';
      });

      final resolvedByUrl = await _tryResolveByUrls(widget.request);
      if (!mounted || generation != _resolveGeneration) return;
      if (resolvedByUrl != null) {
        setState(() {
          _resolvedTrack = resolvedByUrl;
          _stage = _FlowStage.picker;
        });
        return;
      }

      final metadataProviders = _selectMetadataProviders(extState);
      if (metadataProviders.isEmpty) {
        setState(() {
          _stage = _FlowStage.error;
          _errorMessage = enabledDownloads.isEmpty
              ? 'No metadata or download providers are installed and enabled.'
              : 'No metadata search provider (such as Spotify Web) is installed or enabled.';
        });
        return;
      }

      final candidates = await _searchCandidates(
        widget.request,
        metadataProviders,
      );
      if (!mounted || generation != _resolveGeneration) return;

      if (candidates.isEmpty) {
        setState(() {
          _stage = _FlowStage.error;
          _errorMessage =
              'No matching track found for "${widget.request.title}" by ${widget.request.artist}.';
        });
        return;
      }

      final scored = _scoreCandidates(widget.request, candidates);
      final top = scored.first;
      final second = scored.length > 1 ? scored[1] : null;

      final isClearMatch =
          top.isrcMatched ||
          (scored.length == 1 && top.score >= 160) ||
          (top.score >= 320 &&
              (second == null || top.score - second.score >= 90));

      if (isClearMatch) {
        setState(() {
          _resolvedTrack = _mergeRecognizedMetadata(top.track, widget.request);
          _stage = _FlowStage.picker;
        });
      } else {
        setState(() {
          _candidates = scored.take(6).toList(growable: false);
          _stage = _FlowStage.ambiguous;
        });
      }
    } catch (e, stack) {
      _log.e('Failed resolving recognized track for download sheet: $e', e, stack);
      if (!mounted || generation != _resolveGeneration) return;
      setState(() {
        _stage = _FlowStage.error;
        _errorMessage = context.friendlyError(
          e.toString(),
          fallback: 'Could not resolve matching track.',
        );
      });
    }
  }

  Future<Track?> _tryResolveByUrls(OverlayDownloadRequest req) async {
    final urls = <String?>[req.spotifyUrl, req.deezerUrl, req.tidalUrl]
        .whereType<String>()
        .where((u) => u.trim().isNotEmpty);
    for (final url in urls) {
      try {
        final handlerId = await PlatformBridge.findURLHandler(
          url,
        ).timeout(const Duration(seconds: 6));
        if (handlerId == null) continue;
        final result = await PlatformBridge.handleURLWithExtension(
          url,
        ).timeout(const Duration(seconds: 8));
        if (result != null &&
            result['type'] == 'track' &&
            result['track'] is Map) {
          final trackMap = Map<String, dynamic>.from(result['track'] as Map);
          final extId = result['extension_id']?.toString() ?? handlerId;
          final parsed = Track.fromBackendMap(trackMap, source: extId);
          if (parsed.name.isNotEmpty) {
            return _mergeRecognizedMetadata(parsed, req);
          }
        }
      } catch (e) {
        _log.d('URL resolution skipped for $url: $e');
      }
    }
    return null;
  }

  List<Extension> _selectMetadataProviders(ExtensionState extState) {
    final enabled = extState.extensions.where((e) => e.enabled).toList();
    final ordered = <Extension>[];
    void addIfMissing(Extension ext) {
      if (!ordered.any((item) => item.id == ext.id)) {
        ordered.add(ext);
      }
    }

    for (final ext in enabled) {
      if (ext.id == 'spotify-web') addIfMissing(ext);
    }
    for (final ext in enabled) {
      if (ext.hasCustomSearch) addIfMissing(ext);
    }
    for (final ext in enabled) {
      if (ext.hasMetadataProvider) addIfMissing(ext);
    }
    return ordered;
  }

  Future<List<Track>> _searchCandidates(
    OverlayDownloadRequest req,
    List<Extension> providers,
  ) async {
    final seenKeys = <String>{};
    final collected = <Track>[];
    final queries = _buildSearchQueries(req);

    for (final provider in providers) {
      for (final query in queries) {
        try {
          List<Map<String, dynamic>> rawMaps = const [];
          if (provider.hasCustomSearch) {
            final filter =
                provider.searchBehavior?.filterIdForKind('track') ??
                provider.searchBehavior?.filters.firstOrNull?.id ??
                'tracks';
            rawMaps = await PlatformBridge.customSearchWithExtension(
              provider.id,
              query,
              options: {'filter': filter, 'limit': 15},
            ).timeout(const Duration(seconds: 10));
          } else {
            rawMaps = await PlatformBridge.searchTracksWithMetadataProvider(
              provider.id,
              query,
              limit: 15,
            ).timeout(const Duration(seconds: 10));
          }
          for (final map in rawMaps) {
            final track = Track.fromBackendMap(map, source: provider.id);
            if (track.isCollection || track.name.trim().isEmpty) continue;
            final dedupeKey = '${track.source ?? ""}:${track.id}'.toLowerCase();
            if (seenKeys.add(dedupeKey)) {
              collected.add(track);
            }
          }
          if (collected.isNotEmpty) break;
        } catch (e) {
          _log.w('Search with ${provider.id} failed for "$query": $e');
        }
      }
      if (collected.isNotEmpty) break;
    }

    return collected;
  }

  Future<List<Map<String, dynamic>>> _withVerificationRetry(
    String extensionId,
    Future<List<Map<String, dynamic>>> Function() action,
  ) async {
    try {
      return await action();
    } catch (e) {
      if (isExtensionVerificationRequired(e)) {
        final verified = await openVerificationAndAwaitGrant(
          extensionId,
          browserMode: ref
              .read(settingsProvider)
              .extensionVerificationBrowserMode,
        );
        if (verified) {
          return await action();
        }
      }
      rethrow;
    }
  }

  List<String> _buildSearchQueries(OverlayDownloadRequest req) {
    final queries = <String>[];
    final base = '${req.title} ${req.artist}'.trim();
    if (base.isNotEmpty) queries.add(base);
    final cleanedTitle = req.title
        .replaceAll(RegExp(r'\s*[\(\[].*?[\)\]]'), '')
        .trim();
    final primaryArtist = req.artist
        .split(RegExp(r'\s*(?:,|&|feat\.?|ft\.?)\s*', caseSensitive: false))
        .first
        .trim();
    final simplified = '$cleanedTitle $primaryArtist'.trim();
    if (simplified.isNotEmpty && simplified != base) {
      queries.add(simplified);
    }
    return queries;
  }

  List<_ScoredCandidate> _scoreCandidates(
    OverlayDownloadRequest req,
    List<Track> candidates,
  ) {
    final reqTitle = _norm(req.title);
    final reqArtist = _norm(req.artist);
    final reqAlbum = _norm(req.album ?? '');
    final reqIsrc = (req.isrc ?? '').trim().toUpperCase();
    final expectedDurationSec = req.durationMs != null
        ? (req.durationMs! / 1000).round()
        : null;

    const variantPenaltyWords = ['karaoke', 'instrumental', 'tribute', 'cover'];

    final scored = candidates.map((track) {
      var score = 0;
      final trackIsrc = (track.isrc ?? '').trim().toUpperCase();
      final isrcMatched = reqIsrc.isNotEmpty && trackIsrc == reqIsrc;
      if (isrcMatched) score += 1000;

      final candTitle = _norm(track.name);
      if (candTitle == reqTitle) {
        score += 250;
      } else if (candTitle.contains(reqTitle) || reqTitle.contains(candTitle)) {
        score += 120;
      } else {
        score += (_tokenOverlap(reqTitle, candTitle) * 120).round();
      }

      final candArtist = _norm(track.artistName);
      if (candArtist == reqArtist) {
        score += 200;
      } else if (candArtist.contains(reqArtist) ||
          reqArtist.contains(candArtist)) {
        score += 110;
      } else {
        score += (_tokenOverlap(reqArtist, candArtist) * 110).round();
      }

      if (reqAlbum.isNotEmpty) {
        final candAlbum = _norm(track.albumName);
        if (candAlbum == reqAlbum) {
          score += 60;
        } else if (candAlbum.contains(reqAlbum) ||
            reqAlbum.contains(candAlbum)) {
          score += 30;
        }
      }

      if (expectedDurationSec != null &&
          expectedDurationSec > 0 &&
          track.duration > 0) {
        final diff = (track.duration - expectedDurationSec).abs();
        if (diff <= 4) {
          score += 80;
        } else if (diff <= 10) {
          score += 35;
        } else if (diff > 30) {
          score -= 70;
        }
      }

      for (final word in variantPenaltyWords) {
        if (candTitle.contains(word) && !reqTitle.contains(word)) {
          score -= 120;
        }
      }

      return _ScoredCandidate(
        track: track,
        score: score,
        isrcMatched: isrcMatched,
      );
    }).toList();

    scored.sort((a, b) => b.score.compareTo(a.score));
    return scored;
  }

  Track _mergeRecognizedMetadata(Track candidate, OverlayDownloadRequest req) {
    return candidate.copyWith(
      isrc: (candidate.isrc?.isNotEmpty == true) ? candidate.isrc : req.isrc,
      coverUrl: (candidate.coverUrl?.isNotEmpty == true)
          ? candidate.coverUrl
          : req.artworkUrl,
      albumName: candidate.albumName.isNotEmpty
          ? candidate.albumName
          : (req.album ?? ''),
      duration: candidate.duration > 0
          ? candidate.duration
          : ((req.durationMs ?? 0) / 1000).round(),
    );
  }

  String _norm(String s) => s
      .toLowerCase()
      .replaceAll(RegExp(r'[^\p{L}\p{N}\s]', unicode: true), ' ')
      .replaceAll(RegExp(r'\s+'), ' ')
      .trim();

  double _tokenOverlap(String a, String b) {
    final ta = a.split(' ').where((t) => t.isNotEmpty).toSet();
    final tb = b.split(' ').where((t) => t.isNotEmpty).toSet();
    if (ta.isEmpty || tb.isEmpty) return 0;
    final intersection = ta.intersection(tb).length;
    final union = ta.union(tb).length;
    return union == 0 ? 0 : intersection / union;
  }

  String _formatSeconds(int seconds) {
    final m = seconds ~/ 60;
    final s = seconds % 60;
    return '$m:${s.toString().padLeft(2, '0')}';
  }

  void _teardownVerificationResources() {
    _verificationTimeoutTimer?.cancel();
    _verificationTimeoutTimer = null;
    _fallbackHintTimer?.cancel();
    _fallbackHintTimer = null;
    _boundsResyncTimer?.cancel();
    _boundsResyncTimer = null;
    _webViewGrantSub?.cancel();
    _webViewGrantSub = null;
    _webViewStateSub?.cancel();
    _webViewStateSub = null;
    _platformGrantSub?.cancel();
    _platformGrantSub = null;
    _webViewStarted = false;
    _webViewReady = false;
    _lastSyncedBounds = null;
    unawaited(OverlayDownloadBridge.stopVerificationWebView());
  }

  Future<void> _handleQualitySelected(
    Track track,
    String quality,
    String service,
  ) async {
    if (_stage == _FlowStage.checkingAuth ||
        _stage == _FlowStage.verification ||
        _completingVerification ||
        _verificationCompleted) {
      return;
    }
    final generation = ++_resolveGeneration;
    _teardownVerificationResources();
    setState(() {
      _stage = _FlowStage.checkingAuth;
      _statusMessage = 'Checking download availability...';
      _errorMessage = null;
      _retryPendingDownloadSelection = false;
      _pendingVerifiedDownload = _PendingVerifiedDownload(
        track: track,
        quality: quality,
        service: service,
        authUri: Uri(),
        expectedState: null,
      );
    });

    try {
      final pending = await PlatformBridge.getExtensionPendingAuth(
        service,
      ).timeout(const Duration(seconds: 20));
      if (!mounted || generation != _resolveGeneration) return;

      final authUrl = pending?['auth_url']?.toString().trim() ?? '';
      if (authUrl.isEmpty) {
        widget.onQueueSelected(track, quality, service);
        if (mounted) {
          Navigator.of(context).pop();
        }
        return;
      }

      final authUri = Uri.tryParse(authUrl);
      if (authUri == null || authUri.scheme.toLowerCase() != 'https') {
        setState(() {
          _stage = _FlowStage.error;
          _errorMessage = 'Invalid verification URL returned by provider.';
          _retryPendingDownloadSelection = true;
        });
        return;
      }

      final expectedState =
          extensionCallbackStateFromVerificationUri(authUri) ??
          pending?['state']?.toString().trim();

      _startVerificationFlow(
        _PendingVerifiedDownload(
          track: track,
          quality: quality,
          service: service,
          authUri: authUri,
          expectedState: (expectedState != null && expectedState.isNotEmpty)
              ? expectedState
              : null,
        ),
      );
    } catch (e) {
      if (!mounted || generation != _resolveGeneration) return;
      _log.w('Verification preflight check failed for $service: $e');
      setState(() {
        _stage = _FlowStage.error;
        _errorMessage =
            'Could not check verification requirements. Check your connection and try again.';
        _retryPendingDownloadSelection = true;
      });
    }
  }

  void _startVerificationFlow(_PendingVerifiedDownload pending) {
    _teardownVerificationResources();
    _manualGrantController.clear();

    setState(() {
      _pendingVerifiedDownload = pending;
      _stage = _FlowStage.verification;
      _webViewStarted = false;
      _webViewReady = false;
      _webViewProgress = 10;
      _verificationErrorMessage = null;
      _completingVerification = false;
      _verificationCompleted = false;
      _showFallbackPanel = false;
      _showQuietFallbackHint = false;
      _usedBrowserFallback = false;
      _lastSyncedBounds = null;
    });

    _webViewGrantSub = OverlayDownloadBridge.verificationGrantEvents().listen((
      payload,
    ) {
      unawaited(_handleRawVerificationPayload(payload));
    });

    _webViewStateSub = OverlayDownloadBridge.verificationWebViewStateEvents()
        .listen(_handleWebViewStateEvent);

    _platformGrantSub = PlatformBridge.extensionSessionGrantEvents()
        .where(
          (event) =>
              event.extensionId.trim().toLowerCase() ==
              pending.service.trim().toLowerCase(),
        )
        .listen((event) {
          unawaited(_handlePlatformSessionGrantEvent(event));
        });

    _verificationTimeoutTimer = Timer(
      extensionVerificationGrantTimeout,
      _handleVerificationTimeout,
    );

    _fallbackHintTimer = Timer(const Duration(seconds: 12), () {
      if (!mounted ||
          _stage != _FlowStage.verification ||
          _verificationCompleted) {
        return;
      }
      setState(() {
        _showQuietFallbackHint = true;
      });
      _scheduleWebViewBoundsSync(burstResync: true);
    });

    unawaited(
      PlatformBridge.getCompetingCallbackHandlers().then((handlers) {
        if (!mounted) return;
        setState(() {
          _competingCallbackHandlers = handlers;
        });
      }),
    );

    _scheduleWebViewBoundsSync(burstResync: true);
  }

  void _handleWebViewStateEvent(VerificationWebViewStateEvent event) {
    if (!mounted ||
        _stage != _FlowStage.verification ||
        _verificationCompleted) {
      return;
    }
    switch (event.state) {
      case 'loading':
        setState(() {
          _webViewReady = false;
          _webViewProgress = (event.progress ?? 15).clamp(5, 95);
        });
        break;
      case 'progress':
        final p = (event.progress ?? 0).clamp(0, 100);
        setState(() {
          _webViewProgress = p;
          if (p >= 90) {
            _webViewReady = true;
          }
        });
        break;
      case 'ready':
        setState(() {
          _webViewReady = true;
          _webViewProgress = 100;
        });
        _scheduleWebViewBoundsSync();
        break;
      case 'error':
        final msg = (event.errorMessage?.trim().isNotEmpty == true)
            ? event.errorMessage!.trim()
            : 'Unable to load the security check inside the sheet.';
        setState(() {
          _verificationErrorMessage = msg;
          _showFallbackPanel = true;
        });
        _scheduleWebViewBoundsSync();
        break;
    }
  }

  void _handleVerificationTimeout() {
    if (!mounted ||
        _stage != _FlowStage.verification ||
        _verificationCompleted) {
      return;
    }
    unawaited(OverlayDownloadBridge.stopVerificationWebView());
    setState(() {
      _webViewStarted = false;
      _webViewReady = false;
      _verificationErrorMessage =
          'Security verification timed out before finishing.';
      _showFallbackPanel = true;
    });
  }

  Future<void> _handleRawVerificationPayload(
    String rawPayload, {
    bool allowManualError = false,
  }) async {
    final pending = _pendingVerifiedDownload;
    if (!mounted ||
        pending == null ||
        _verificationCompleted ||
        _completingVerification) {
      return;
    }

    final parsed = parseExtensionSessionGrantCallback(rawPayload);
    if (parsed == null) {
      if (allowManualError && mounted) {
        setState(() {
          _verificationErrorMessage =
              'Paste the full spotiflac://session-grant link returned after verification.';
          _showFallbackPanel = true;
        });
      }
      return;
    }

    if (pending.expectedState != null &&
        parsed.state != pending.expectedState) {
      _log.w(
        'Rejected verification callback with mismatched state for ${pending.service}',
      );
      if (allowManualError && mounted) {
        setState(() {
          _verificationErrorMessage =
              'Verification link does not match this session. Please retry.';
          _showFallbackPanel = true;
        });
      }
      return;
    }

    setState(() {
      _completingVerification = true;
      _verificationErrorMessage = null;
    });
    _scheduleWebViewBoundsSync();
    await OverlayDownloadBridge.stopVerificationWebView();

    try {
      final accepted = await PlatformBridge.completeExtensionSessionGrant(
        pending.service,
        parsed.grant,
      );
      if (!mounted) return;
      if (accepted) {
        _completeVerifiedDownload(pending);
      } else {
        setState(() {
          _completingVerification = false;
          _webViewStarted = false;
          _webViewReady = false;
          _verificationErrorMessage =
              'Verification grant could not be confirmed. Please try again.';
          _showFallbackPanel = true;
        });
      }
    } catch (e) {
      if (!mounted) return;
      _log.w('completeExtensionSessionGrant failed for ${pending.service}: $e');
      setState(() {
        _completingVerification = false;
        _webViewStarted = false;
        _webViewReady = false;
        _verificationErrorMessage =
            'Verification could not be completed. Check your connection and retry.';
        _showFallbackPanel = true;
      });
    }
  }

  Future<void> _handlePlatformSessionGrantEvent(
    ExtensionSessionGrantEvent event,
  ) async {
    final pending = _pendingVerifiedDownload;
    if (!mounted ||
        pending == null ||
        _stage != _FlowStage.verification ||
        _verificationCompleted) {
      return;
    }
    if (event.success) {
      await OverlayDownloadBridge.stopVerificationWebView();
      if (!mounted) return;
      _completeVerifiedDownload(pending);
    } else if (_usedBrowserFallback) {
      setState(() {
        _completingVerification = false;
        _verificationErrorMessage =
            'Browser verification did not complete. Please retry or paste the link.';
        _showFallbackPanel = true;
      });
    }
  }

  void _completeVerifiedDownload(_PendingVerifiedDownload pending) {
    if (_verificationCompleted) return;
    _verificationCompleted = true;
    _teardownVerificationResources();
    widget.onQueueSelected(pending.track, pending.quality, pending.service);
    if (mounted) {
      Navigator.of(context).pop();
    }
  }

  Future<void> _retryVerificationInSheet() async {
    final pending = _pendingVerifiedDownload;
    if (pending == null || !mounted) return;
    setState(() {
      _completingVerification = true;
      _verificationErrorMessage = null;
    });
    try {
      final fresh = await PlatformBridge.getExtensionPendingAuth(
        pending.service,
      ).timeout(const Duration(seconds: 20));
      if (!mounted) return;

      final authUrl = fresh?['auth_url']?.toString().trim() ?? '';
      if (authUrl.isEmpty) {
        _completeVerifiedDownload(pending);
        return;
      }

      final freshUri = Uri.tryParse(authUrl);
      if (freshUri == null || freshUri.scheme.toLowerCase() != 'https') {
        setState(() {
          _completingVerification = false;
          _verificationErrorMessage =
              'Could not refresh verification challenge. Please retry.';
          _showFallbackPanel = true;
        });
        return;
      }

      final freshState =
          extensionCallbackStateFromVerificationUri(freshUri) ??
          fresh?['state']?.toString().trim();

      _startVerificationFlow(
        _PendingVerifiedDownload(
          track: pending.track,
          quality: pending.quality,
          service: pending.service,
          authUri: freshUri,
          expectedState: (freshState != null && freshState.isNotEmpty)
              ? freshState
              : pending.expectedState,
        ),
      );
    } catch (e) {
      if (!mounted) return;
      setState(() {
        _completingVerification = false;
        _verificationErrorMessage =
            'Unable to refresh verification challenge. Check your connection and try again.';
        _showFallbackPanel = true;
      });
    }
  }

  Future<void> _openVerificationInBrowser() async {
    final pending = _pendingVerifiedDownload;
    if (pending == null || !mounted) return;

    await OverlayDownloadBridge.stopVerificationWebView();
    if (!mounted) return;
    setState(() {
      _usedBrowserFallback = true;
      _webViewStarted = false;
      _webViewReady = false;
      _showFallbackPanel = true;
      _verificationErrorMessage = null;
    });

    final browserMode = ref.read(settingsProvider).extensionVerificationBrowserMode;
    final launched = await launchExtensionAuthUrl(
      pending.authUri,
      browserMode: browserMode,
    );
    if (!launched && mounted) {
      setState(() {
        _verificationErrorMessage =
            'Could not open browser for verification. Please try again.';
      });
    }
  }

  Future<void> _dismissVerificationSheet() async {
    await OverlayDownloadBridge.stopVerificationWebView();
    if (mounted) {
      Navigator.of(context).pop();
    }
  }

  void _scheduleWebViewBoundsSync({bool burstResync = false}) {
    WidgetsBinding.instance.addPostFrameCallback((_) {
      unawaited(_syncNativeWebViewBoundsNow());
    });
    if (!burstResync) return;
    _boundsResyncTimer?.cancel();
    var ticks = 0;
    _boundsResyncTimer = Timer.periodic(const Duration(milliseconds: 65), (
      timer,
    ) {
      ticks++;
      if (!mounted || _stage != _FlowStage.verification || ticks > 6) {
        timer.cancel();
        return;
      }
      unawaited(_syncNativeWebViewBoundsNow());
    });
  }

  Future<void> _syncNativeWebViewBoundsNow() async {
    if (!mounted || _stage != _FlowStage.verification) return;
    final pending = _pendingVerifiedDownload;
    if (pending == null) return;

    final shouldShowWebView =
        !_showFallbackPanel &&
        _verificationErrorMessage == null &&
        !_completingVerification &&
        !_verificationCompleted;

    if (!shouldShowWebView) {
      if (_webViewStarted) {
        final hidden = _WebViewBounds(
          left: _lastSyncedBounds?.left ?? 0,
          top: _lastSyncedBounds?.top ?? 0,
          width: _lastSyncedBounds?.width ?? 0,
          height: _lastSyncedBounds?.height ?? 0,
          cornerRadiusPx: _lastSyncedBounds?.cornerRadiusPx ?? 0,
          visible: false,
        );
        if (!hidden.matches(_lastSyncedBounds)) {
          _lastSyncedBounds = hidden;
          await OverlayDownloadBridge.updateVerificationWebViewBounds(
            left: hidden.left,
            top: hidden.top,
            width: hidden.width,
            height: hidden.height,
            cornerRadiusPx: hidden.cornerRadiusPx,
            visible: false,
          );
        }
      }
      return;
    }

    final slotCtx = _webViewSlotKey.currentContext;
    final renderObj = slotCtx?.findRenderObject();
    if (renderObj is! RenderBox || !renderObj.hasSize) return;

    final size = renderObj.size;
    if (size.width < 40 || size.height < 40) return;

    final topLeft = renderObj.localToGlobal(Offset.zero);
    final dpr = MediaQuery.devicePixelRatioOf(context);
    final inset = 1.0 * dpr;
    final bounds = _WebViewBounds(
      left: (topLeft.dx * dpr) + inset,
      top: (topLeft.dy * dpr) + inset,
      width: (size.width * dpr) - (inset * 2),
      height: (size.height * dpr) - (inset * 2),
      cornerRadiusPx: 15.0 * dpr,
      visible: true,
    );
    if (bounds.width <= 10 || bounds.height <= 10) return;

    if (!_webViewStarted) {
      _webViewStarted = true;
      _lastSyncedBounds = bounds;
      final started = await OverlayDownloadBridge.startVerificationWebView(
        url: pending.authUri.toString(),
        left: bounds.left,
        top: bounds.top,
        width: bounds.width,
        height: bounds.height,
        cornerRadiusPx: bounds.cornerRadiusPx,
      );
      if (!started && mounted && _stage == _FlowStage.verification) {
        setState(() {
          _webViewStarted = false;
          _verificationErrorMessage =
              'Could not load the integrated security check.';
          _showFallbackPanel = true;
        });
      }
      return;
    }

    if (!bounds.matches(_lastSyncedBounds)) {
      _lastSyncedBounds = bounds;
      await OverlayDownloadBridge.updateVerificationWebViewBounds(
        left: bounds.left,
        top: bounds.top,
        width: bounds.width,
        height: bounds.height,
        cornerRadiusPx: bounds.cornerRadiusPx,
        visible: true,
      );
    }
  }

  @override
  Widget build(BuildContext context) {
    final child = switch (_stage) {
      _FlowStage.picker => DownloadServicePicker(
        trackName: _resolvedTrack!.name,
        artistName: _resolvedTrack!.artistName,
        coverUrl: _resolvedTrack!.coverUrl,
        popOnSelect: false,
        onSelect: (quality, service) {
          unawaited(_handleQualitySelected(_resolvedTrack!, quality, service));
        },
      ),
      _FlowStage.resolving => _buildResolvingBody(context),
      _FlowStage.checkingAuth => _buildResolvingBody(context),
      _FlowStage.ambiguous => _buildAmbiguousBody(context),
      _FlowStage.verification => _buildVerificationBody(context),
      _FlowStage.error => _buildErrorBody(context),
    };

    return PopScope(
      canPop: true,
      onPopInvokedWithResult: (didPop, _) {
        if (didPop) {
          _teardownVerificationResources();
        }
      },
      child: child,
    );
  }

  Widget _buildHeader(BuildContext context) {
    final colorScheme = Theme.of(context).colorScheme;
    final art = widget.request.artworkUrl;
    return Padding(
      padding: const EdgeInsets.fromLTRB(20, 12, 20, 12),
      child: Row(
        children: [
          ClipRRect(
            borderRadius: BorderRadius.circular(10),
            child: art != null && art.isNotEmpty
                ? Image.network(
                    art,
                    width: 48,
                    height: 48,
                    fit: BoxFit.cover,
                    errorBuilder: (_, _, _) => _fallbackCover(colorScheme),
                  )
                : _fallbackCover(colorScheme),
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  widget.request.title,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: Theme.of(context).textTheme.titleMedium?.copyWith(
                    fontWeight: FontWeight.w600,
                  ),
                ),
                const SizedBox(height: 2),
                Text(
                  widget.request.artist,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: Theme.of(context).textTheme.bodySmall?.copyWith(
                    color: colorScheme.onSurfaceVariant,
                  ),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }

  Widget _fallbackCover(ColorScheme colorScheme) {
    return Container(
      width: 48,
      height: 48,
      color: colorScheme.surfaceContainerHighest,
      child: Icon(Icons.music_note, color: colorScheme.onSurfaceVariant),
    );
  }

  Widget _buildResolvingBody(BuildContext context) {
    return SafeArea(
      top: false,
      child: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          _buildHeader(context),
          const Divider(height: 1),
          Padding(
            padding: const EdgeInsets.fromLTRB(20, 20, 20, 24),
            child: Row(
              children: [
                const AppLoadingIndicator(),
                const SizedBox(width: 16),
                Expanded(
                  child: Text(
                    _statusMessage,
                    style: Theme.of(context).textTheme.bodyMedium,
                  ),
                ),
                TextButton(
                  onPressed: () => Navigator.of(context).pop(),
                  child: Text(context.l10n.dialogCancel),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildAmbiguousBody(BuildContext context) {
    final colorScheme = Theme.of(context).colorScheme;
    return SafeArea(
      top: false,
      child: SingleChildScrollView(
        physics: const ClampingScrollPhysics(),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            _buildHeader(context),
            const Divider(height: 1),
            Padding(
              padding: const EdgeInsets.fromLTRB(20, 14, 20, 6),
              child: Text(
                'Select matching track',
                style: Theme.of(context).textTheme.titleSmall?.copyWith(
                  fontWeight: FontWeight.bold,
                ),
              ),
            ),
            for (final item in _candidates)
              ListTile(
                leading: ClipRRect(
                  borderRadius: BorderRadius.circular(8),
                  child: item.track.coverUrl != null &&
                          item.track.coverUrl!.isNotEmpty
                      ? Image.network(
                          item.track.coverUrl!,
                          width: 44,
                          height: 44,
                          fit: BoxFit.cover,
                          errorBuilder: (_, _, _) => _fallbackCover(colorScheme),
                        )
                      : _fallbackCover(colorScheme),
                ),
                title: Text(
                  item.track.name,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                ),
                subtitle: Text(
                  [
                    item.track.artistName,
                    if (item.track.albumName.isNotEmpty) item.track.albumName,
                    if (item.track.duration > 0)
                      _formatSeconds(item.track.duration),
                  ].join(' · '),
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                ),
                trailing: const Icon(Icons.chevron_right),
                onTap: () {
                  setState(() {
                    _resolvedTrack = _mergeRecognizedMetadata(
                      item.track,
                      widget.request,
                    );
                    _stage = _FlowStage.picker;
                  });
                },
              ),
            Padding(
              padding: const EdgeInsets.fromLTRB(20, 8, 20, 16),
              child: Align(
                alignment: Alignment.centerRight,
                child: TextButton(
                  onPressed: () => Navigator.of(context).pop(),
                  child: Text(context.l10n.dialogCancel),
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }

  Widget _buildErrorBody(BuildContext context) {
    final colorScheme = Theme.of(context).colorScheme;
    final hasFailureSetup =
        ref.watch(defaultExtensionSetupProvider).hasFailure;
    return SafeArea(
      top: false,
      child: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          _buildHeader(context),
          const Divider(height: 1),
          Padding(
            padding: const EdgeInsets.all(20),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Container(
                  padding: const EdgeInsets.all(14),
                  decoration: BoxDecoration(
                    color: colorScheme.errorContainer.withValues(alpha: 0.7),
                    borderRadius: BorderRadius.circular(14),
                  ),
                  child: Row(
                    children: [
                      Icon(
                        Icons.error_outline,
                        color: colorScheme.onErrorContainer,
                      ),
                      const SizedBox(width: 12),
                      Expanded(
                        child: Text(
                          _errorMessage ?? 'Could not prepare download.',
                          style: TextStyle(color: colorScheme.onErrorContainer),
                        ),
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: 16),
                Row(
                  mainAxisAlignment: MainAxisAlignment.end,
                  children: [
                    TextButton(
                      onPressed: () => Navigator.of(context).pop(),
                      child: Text(context.l10n.dialogCancel),
                    ),
                    const SizedBox(width: 8),
                    ExpressiveButton(
                      onPressed: () {
                        final pending = _pendingVerifiedDownload;
                        if (_retryPendingDownloadSelection && pending != null) {
                          unawaited(
                            _handleQualitySelected(
                              pending.track,
                              pending.quality,
                              pending.service,
                            ),
                          );
                          return;
                        }
                        unawaited(_resolveTrack(retrySetup: hasFailureSetup));
                      },
                      icon: const Icon(Icons.refresh),
                      child: Text(context.l10n.dialogRetry),
                    ),
                  ],
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildVerificationBody(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;
    final isDark = theme.brightness == Brightness.dark;

    final headerIconBg =
        isDark ? colorScheme.primaryContainer : const Color(0xFFE1F3FE);
    final headerIconFg =
        isDark ? colorScheme.onPrimaryContainer : const Color(0xFF0277BD);
    final headingColor = isDark ? colorScheme.onSurface : const Color(0xFF0F172A);
    final bodyColor =
        isDark ? colorScheme.onSurfaceVariant : const Color(0xFF475569);
    final cardBg =
        isDark ? colorScheme.surfaceContainerLow : const Color(0xFFFFFFFF);
    final cardBorder =
        isDark ? colorScheme.outlineVariant : const Color(0xFFDDE7EE);
    final primaryCta = isDark ? colorScheme.primary : const Color(0xFF005B7F);

    final screenHeight = MediaQuery.sizeOf(context).height;
    final webViewHeight = (screenHeight * 0.48).clamp(320.0, 440.0).toDouble();

    final showWebView =
        !_showFallbackPanel &&
        _verificationErrorMessage == null &&
        !_completingVerification;

    if (showWebView) {
      _scheduleWebViewBoundsSync();
    }

    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      // Prevent vertical sheet drags from desyncing native WebView placement.
      onVerticalDragStart: (_) {},
      onVerticalDragUpdate: (_) {},
      child: SafeArea(
        top: false,
        child: NotificationListener<SizeChangedLayoutNotification>(
          onNotification: (_) {
            if (showWebView) {
              _scheduleWebViewBoundsSync();
            }
            return false;
          },
          child: SizeChangedLayoutNotifier(
            child: SingleChildScrollView(
              physics: const ClampingScrollPhysics(),
              padding: const EdgeInsets.fromLTRB(20, 8, 20, 18),
              child: Column(
                mainAxisSize: MainAxisSize.min,
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  Row(
                    children: [
                      Container(
                        width: 38,
                        height: 38,
                        decoration: BoxDecoration(
                          color: headerIconBg,
                          borderRadius: BorderRadius.circular(11),
                        ),
                        child: Icon(
                          Icons.verified_user_outlined,
                          size: 20,
                          color: headerIconFg,
                        ),
                      ),
                      const SizedBox(width: 12),
                      Expanded(
                        child: Text(
                          'Verification',
                          style: theme.textTheme.titleMedium?.copyWith(
                            fontWeight: FontWeight.w700,
                            color: headingColor,
                          ),
                        ),
                      ),
                      IconButton(
                        tooltip: context.l10n.dialogCancel,
                        onPressed: () => unawaited(_dismissVerificationSheet()),
                        icon: Icon(
                          Icons.close_rounded,
                          color: bodyColor,
                        ),
                      ),
                    ],
                  ),
                  const SizedBox(height: 10),
                  Text(
                    'Complete this security check to continue your download.',
                    style: theme.textTheme.bodyMedium?.copyWith(
                      color: bodyColor,
                      height: 1.35,
                    ),
                  ),
                  const SizedBox(height: 12),
                  Container(
                    key: _webViewSlotKey,
                    height: webViewHeight,
                    decoration: BoxDecoration(
                      color: cardBg,
                      borderRadius: BorderRadius.circular(16),
                      border: Border.all(color: cardBorder, width: 1),
                    ),
                    clipBehavior: Clip.antiAlias,
                    child: _completingVerification
                        ? Center(
                            child: Column(
                              mainAxisSize: MainAxisSize.min,
                              children: [
                                const AppLoadingIndicator(),
                                const SizedBox(height: 14),
                                Text(
                                  'Starting download...',
                                  style: theme.textTheme.bodyMedium?.copyWith(
                                    color: headingColor,
                                    fontWeight: FontWeight.w600,
                                  ),
                                ),
                              ],
                            ),
                          )
                        : (_showFallbackPanel ||
                              _verificationErrorMessage != null)
                        ? _buildVerificationFallbackContent(
                            context,
                            headingColor: headingColor,
                            bodyColor: bodyColor,
                            primaryCta: primaryCta,
                          )
                        : Column(
                            children: [
                              if (!_webViewReady)
                                LinearProgressIndicator(
                                  value: _webViewProgress > 0 &&
                                          _webViewProgress < 100
                                      ? _webViewProgress / 100.0
                                      : null,
                                  minHeight: 2.5,
                                  color: primaryCta,
                                ),
                              Expanded(
                                child: !_webViewReady
                                    ? Center(
                                        child: Column(
                                          mainAxisSize: MainAxisSize.min,
                                          children: [
                                            const AppLoadingIndicator(),
                                            const SizedBox(height: 12),
                                            Text(
                                              'Loading security check...',
                                              style: theme.textTheme.bodySmall
                                                  ?.copyWith(color: bodyColor),
                                            ),
                                          ],
                                        ),
                                      )
                                    : const SizedBox.expand(),
                              ),
                            ],
                          ),
                  ),
                  const SizedBox(height: 12),
                  Text(
                    'Your download will start automatically after verification.',
                    textAlign: TextAlign.center,
                    style: theme.textTheme.bodySmall?.copyWith(
                      color: bodyColor,
                    ),
                  ),
                  if (_showQuietFallbackHint &&
                      !_showFallbackPanel &&
                      _verificationErrorMessage == null &&
                      !_completingVerification) ...[
                    const SizedBox(height: 6),
                    Center(
                      child: TextButton(
                        onPressed: () => unawaited(_openVerificationInBrowser()),
                        style: TextButton.styleFrom(
                          foregroundColor: primaryCta,
                          visualDensity: VisualDensity.compact,
                        ),
                        child: const Text('Having trouble? Open in browser'),
                      ),
                    ),
                  ],
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }

  Widget _buildVerificationFallbackContent(
    BuildContext context, {
    required Color headingColor,
    required Color bodyColor,
    required Color primaryCta,
  }) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;
    final competingLabel = _competingCallbackHandlers
        .map((e) => e['label']?.trim() ?? '')
        .where((label) => label.isNotEmpty)
        .join(', ');

    return SingleChildScrollView(
      padding: const EdgeInsets.all(16),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          if (_verificationErrorMessage != null) ...[
            Container(
              padding: const EdgeInsets.all(12),
              decoration: BoxDecoration(
                color: colorScheme.errorContainer.withValues(alpha: 0.7),
                borderRadius: BorderRadius.circular(12),
              ),
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Icon(
                    Icons.error_outline_rounded,
                    size: 18,
                    color: colorScheme.onErrorContainer,
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: Text(
                      _verificationErrorMessage!,
                      style: theme.textTheme.bodySmall?.copyWith(
                        color: colorScheme.onErrorContainer,
                      ),
                    ),
                  ),
                ],
              ),
            ),
            const SizedBox(height: 12),
          ] else if (_usedBrowserFallback) ...[
            Text(
              'Complete the check in your browser to resume automatically.',
              style: theme.textTheme.bodyMedium?.copyWith(
                color: headingColor,
                fontWeight: FontWeight.w600,
              ),
            ),
            const SizedBox(height: 6),
          ],
          if (competingLabel.isNotEmpty) ...[
            Text(
              'If Android asks which app should open the verification link (also claimed by $competingLabel), choose AID or copy and paste the link below.',
              style: theme.textTheme.bodySmall?.copyWith(color: bodyColor),
            ),
            const SizedBox(height: 12),
          ],
          TextField(
            controller: _manualGrantController,
            decoration: InputDecoration(
              labelText: 'Paste verification link',
              hintText: 'spotiflac://session-grant?...',
              border: OutlineInputBorder(
                borderRadius: BorderRadius.circular(12),
              ),
              isDense: true,
            ),
            maxLines: 2,
            minLines: 1,
          ),
          const SizedBox(height: 10),
          ExpressiveButton(
            onPressed: () {
              final text = _manualGrantController.text.trim();
              if (text.isEmpty) return;
              unawaited(
                _handleRawVerificationPayload(text, allowManualError: true),
              );
            },
            style: FilledButton.styleFrom(backgroundColor: primaryCta),
            child: const Text('Verify link & Download'),
          ),
          const SizedBox(height: 10),
          Wrap(
            spacing: 8,
            runSpacing: 8,
            alignment: WrapAlignment.spaceBetween,
            children: [
              OutlinedButton.icon(
                onPressed: () => unawaited(_retryVerificationInSheet()),
                icon: const Icon(Icons.refresh_rounded, size: 18),
                label: const Text('Retry in sheet'),
              ),
              TextButton.icon(
                onPressed: () => unawaited(_openVerificationInBrowser()),
                icon: const Icon(Icons.open_in_browser_rounded, size: 18),
                label: const Text('Open in browser'),
              ),
            ],
          ),
        ],
      ),
    );
  }
}
