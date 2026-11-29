import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:path_provider/path_provider.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:spotiflac/providers/extension_provider.dart';
import 'package:spotiflac/providers/repo_provider.dart';
import 'package:spotiflac/utils/logger.dart';

final _log = AppLogger('DefaultExtensionSetup');
const _defaultSetupAttemptedPrefKey = 'aid_v3_default_ext_setup_attempted_v1';

enum DefaultExtensionSetupStatus { idle, running, completed, failed }

class DefaultExtensionSetupState {
  final DefaultExtensionSetupStatus status;
  final String? currentExtensionId;
  final String? error;
  final List<String> missingExtensionIds;
  final bool bannerDismissed;

  const DefaultExtensionSetupState({
    this.status = DefaultExtensionSetupStatus.idle,
    this.currentExtensionId,
    this.error,
    this.missingExtensionIds = const [],
    this.bannerDismissed = false,
  });

  bool get isRunning => status == DefaultExtensionSetupStatus.running;
  bool get hasFailure => status == DefaultExtensionSetupStatus.failed;

  DefaultExtensionSetupState copyWith({
    DefaultExtensionSetupStatus? status,
    String? currentExtensionId,
    bool clearCurrentExtensionId = false,
    String? error,
    bool clearError = false,
    List<String>? missingExtensionIds,
    bool? bannerDismissed,
  }) {
    return DefaultExtensionSetupState(
      status: status ?? this.status,
      currentExtensionId: clearCurrentExtensionId
          ? null
          : (currentExtensionId ?? this.currentExtensionId),
      error: clearError ? null : (error ?? this.error),
      missingExtensionIds: missingExtensionIds ?? this.missingExtensionIds,
      bannerDismissed: bannerDismissed ?? this.bannerDismissed,
    );
  }
}

class DefaultExtensionSetupNotifier extends Notifier<DefaultExtensionSetupState> {
  Future<void>? _activeRun;

  @override
  DefaultExtensionSetupState build() {
    return const DefaultExtensionSetupState();
  }

  Future<void> runFirstLaunchSetupIfNeeded() {
    return _activeRun ??= _runSetup(forceRetry: false).whenComplete(() {
      _activeRun = null;
    });
  }

  Future<void> retrySetup() {
    return _activeRun ??= _runSetup(forceRetry: true).whenComplete(() {
      _activeRun = null;
    });
  }

  Future<void> waitIfRunning() async {
    final pending = _activeRun;
    if (pending != null) {
      await pending;
    }
  }

  void dismissBanner() {
    state = state.copyWith(bannerDismissed: true);
  }

  Future<void> _runSetup({required bool forceRetry}) async {
    final prefs = await SharedPreferences.getInstance();
    final alreadyAttempted =
        prefs.getBool(_defaultSetupAttemptedPrefKey) ?? false;
    if (!forceRetry && alreadyAttempted) {
      return;
    }

    state = state.copyWith(
      status: DefaultExtensionSetupStatus.running,
      clearError: true,
      bannerDismissed: false,
      clearCurrentExtensionId: true,
    );

    final errors = <String>[];
    final missing = <String>[];
    try {
      await ref.read(extensionProvider.notifier).ensureInitialized();
      final cacheDir = (await getApplicationCacheDirectory()).path;
      await ref.read(repoProvider.notifier).initialize(cacheDir);

      // Compute which defaults are not yet installed to avoid duplicates.
      var installedIds = ref
          .read(extensionProvider)
          .extensions
          .map((e) => e.id.trim().toLowerCase())
          .toSet();
      var toInstall = defaultInstalledExtensionIds
          .where((id) => !installedIds.contains(id))
          .toList(growable: false);

      if (toInstall.isEmpty) {
        await prefs.setBool(_defaultSetupAttemptedPrefKey, true);
        state = state.copyWith(
          status: DefaultExtensionSetupStatus.completed,
          clearCurrentExtensionId: true,
          missingExtensionIds: const [],
        );
        return;
      }

      var repoState = ref.read(repoProvider);
      if (repoState.extensions.isEmpty && repoState.hasRegistryUrl) {
        await ref.read(repoProvider.notifier).refresh(forceRefresh: true);
        repoState = ref.read(repoProvider);
      }

      if (repoState.extensions.isEmpty) {
        final msg =
            repoState.error ??
            'Could not load Mornye extension repository. Check internet connection.';
        _log.w('Default extension setup deferred/failed: $msg');
        await prefs.setBool(_defaultSetupAttemptedPrefKey, true);
        state = state.copyWith(
          status: DefaultExtensionSetupStatus.failed,
          clearCurrentExtensionId: true,
          error: msg,
          missingExtensionIds: toInstall,
        );
        return;
      }

      for (final extId in toInstall) {
        installedIds = ref
            .read(extensionProvider)
            .extensions
            .map((e) => e.id.trim().toLowerCase())
            .toSet();
        if (installedIds.contains(extId)) continue;

        final entry = repoState.extensions
            .where((e) => e.id.trim().toLowerCase() == extId)
            .firstOrNull;
        if (entry == null) {
          errors.add('Missing $extId in repository catalogue');
          missing.add(extId);
          continue;
        }
        if (entry.requiresNewerApp) {
          errors.add('$extId requires a newer app version');
          missing.add(extId);
          continue;
        }

        state = state.copyWith(currentExtensionId: extId);
        final ok = await ref
            .read(repoProvider.notifier)
            .installExtensionToDefaultPaths(entry.id);
        if (!ok) {
          final repoErr = ref.read(repoProvider).error;
          errors.add(repoErr ?? 'Failed to install ${entry.displayName}');
          missing.add(extId);
        }
      }

      await prefs.setBool(_defaultSetupAttemptedPrefKey, true);
      if (missing.isEmpty) {
        _log.i('Default Mornye extensions installed successfully');
        state = state.copyWith(
          status: DefaultExtensionSetupStatus.completed,
          clearCurrentExtensionId: true,
          missingExtensionIds: const [],
          clearError: true,
        );
      } else {
        state = state.copyWith(
          status: DefaultExtensionSetupStatus.failed,
          clearCurrentExtensionId: true,
          error: errors.join('\n'),
          missingExtensionIds: missing,
        );
      }
    } catch (e) {
      _log.w('First-launch default extension setup failed: $e');
      await prefs.setBool(_defaultSetupAttemptedPrefKey, true);
      state = state.copyWith(
        status: DefaultExtensionSetupStatus.failed,
        clearCurrentExtensionId: true,
        error: e.toString(),
        missingExtensionIds: missing.isNotEmpty
            ? missing
            : defaultInstalledExtensionIds,
      );
    }
  }
}

final defaultExtensionSetupProvider =
    NotifierProvider<DefaultExtensionSetupNotifier, DefaultExtensionSetupState>(
      DefaultExtensionSetupNotifier.new,
    );
