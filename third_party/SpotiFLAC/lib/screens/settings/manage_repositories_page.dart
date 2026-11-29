import 'package:flutter/cupertino.dart' show CupertinoTextField;
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:path_provider/path_provider.dart';
import 'package:spotiflac/l10n/l10n.dart';
import 'package:spotiflac/providers/repo_provider.dart';
import 'package:spotiflac/theme/spotiflac_theme.dart';
import 'package:spotiflac/utils/adaptive_layout.dart';
import 'package:spotiflac/widgets/app_action_button.dart';
import 'package:spotiflac/widgets/app_alert_dialog.dart';
import 'package:spotiflac/widgets/app_icon.dart';
import 'package:spotiflac/widgets/app_icon_button.dart';
import 'package:spotiflac/widgets/app_loading_indicator.dart';
import 'package:spotiflac/widgets/app_sliver_header.dart';
import 'package:spotiflac/widgets/app_snack_bar.dart';
import 'package:spotiflac/widgets/app_text_field.dart';
import 'package:spotiflac/widgets/settings_group.dart';
import 'package:spotiflac/widgets/spotiflac_chrome.dart';

class ManageRepositoriesPage extends ConsumerStatefulWidget {
  const ManageRepositoriesPage({super.key});

  @override
  ConsumerState<ManageRepositoriesPage> createState() =>
      _ManageRepositoriesPageState();
}

class _ManageRepositoriesPageState
    extends ConsumerState<ManageRepositoriesPage> {
  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addPostFrameCallback((_) async {
      final cacheDir = await getApplicationCacheDirectory();
      if (!mounted) return;
      await ref.read(repoProvider.notifier).initialize(cacheDir.path);
    });
  }

  @override
  Widget build(BuildContext context) {
    final repoState = ref.watch(repoProvider);
    final colorScheme = Theme.of(context).colorScheme;
    final activeUrl = repoState.registryUrl.trim();
    final savedRepos = repoState.savedRepositories;
    final hasDefaultMornye = savedRepos.any(
      (u) => u.trim() == defaultMornyeRegistryUrl,
    );

    final addButton = AppActionButton(
      onPressed: repoState.isLoading ? null : () => _showRepoEditorDialog(),
      icon: const AppIcon(Icons.add),
      label: Text(context.l10n.storeAddRepoButton),
      outlined: context.isSpotiFLAC,
      glass: false,
      style: FilledButton.styleFrom(
        padding: const EdgeInsets.symmetric(vertical: 16),
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16)),
      ),
    );

    return Scaffold(
      body: CustomScrollView(
        slivers: [
          const AppSliverHeader.page(title: 'Manage repositories'),
          if (repoState.isLoading)
            const SliverToBoxAdapter(
              child: Padding(
                padding: EdgeInsets.all(24),
                child: Center(child: AppLoadingIndicator()),
              ),
            ),
          if (repoState.error != null)
            SliverToBoxAdapter(
              child: Padding(
                padding: const EdgeInsets.fromLTRB(16, 8, 16, 8),
                child: Container(
                  padding: const EdgeInsets.all(12),
                  decoration: BoxDecoration(
                    color: colorScheme.errorContainer,
                    borderRadius: BorderRadius.circular(12),
                  ),
                  child: Row(
                    children: [
                      AppIcon(
                        Icons.error_outline,
                        color: colorScheme.onErrorContainer,
                      ),
                      const SizedBox(width: 12),
                      Expanded(
                        child: Text(
                          context.friendlyError(repoState.error),
                          style: TextStyle(color: colorScheme.onErrorContainer),
                        ),
                      ),
                    ],
                  ),
                ),
              ),
            ),
          SliverToBoxAdapter(
            child: SettingsSectionHeader(
              title: context.l10n.storeRepoDialogTitle,
            ),
          ),
          if (savedRepos.isEmpty)
            SliverToBoxAdapter(
              child: Padding(
                padding: const EdgeInsets.symmetric(horizontal: 16),
                child: Container(
                  padding: const EdgeInsets.all(24),
                  decoration: BoxDecoration(
                    color: colorScheme.surfaceContainerHighest.withValues(
                      alpha: 0.3,
                    ),
                    borderRadius: BorderRadius.circular(16),
                  ),
                  child: Column(
                    children: [
                      AppIcon(
                        Icons.link_off,
                        size: 40,
                        color: colorScheme.onSurfaceVariant,
                      ),
                      const SizedBox(height: 12),
                      Text(
                        'No extension repositories configured',
                        style: Theme.of(context).textTheme.titleMedium
                            ?.copyWith(color: colorScheme.onSurfaceVariant),
                      ),
                      const SizedBox(height: 4),
                      Text(
                        context.l10n.storeAddRepoDescription,
                        style: Theme.of(context).textTheme.bodySmall?.copyWith(
                          color: colorScheme.onSurfaceVariant,
                        ),
                        textAlign: TextAlign.center,
                      ),
                    ],
                  ),
                ),
              ),
            )
          else
            SliverToBoxAdapter(
              child: SettingsGroup(
                connected: true,
                children: [
                  for (var i = 0; i < savedRepos.length; i++)
                    _RepositoryRow(
                      url: savedRepos[i],
                      isActive: savedRepos[i].trim() == activeUrl,
                      isBusy: repoState.isLoading,
                      showDivider: i < savedRepos.length - 1,
                      onSelect: () => _selectRepo(savedRepos[i]),
                      onEdit: () => _showRepoEditorDialog(
                        existingUrl: savedRepos[i],
                      ),
                      onRemove: () => _confirmRemoveRepo(savedRepos[i]),
                    ),
                ],
              ),
            ),
          SliverToBoxAdapter(
            child: LayoutBuilder(
              builder: (context, constraints) {
                final inset = settingsHorizontalInset(constraints.maxWidth);
                return Padding(
                  padding: EdgeInsets.fromLTRB(inset, 16, inset, 8),
                  child: context.isSpotiFLAC
                      ? SpotiFLACGlassPanel.overlay(radius: 28, child: addButton)
                      : addButton,
                );
              },
            ),
          ),
          if (!hasDefaultMornye)
            SliverToBoxAdapter(
              child: LayoutBuilder(
                builder: (context, constraints) {
                  final inset = settingsHorizontalInset(constraints.maxWidth);
                  return Padding(
                    padding: EdgeInsets.fromLTRB(inset, 4, inset, 16),
                    child: TextButton.icon(
                      onPressed: repoState.isLoading
                          ? null
                          : () => _selectRepo(defaultMornyeRegistryUrl),
                      icon: const AppIcon(Icons.restore),
                      label: const Text('Restore Mornye default repository'),
                    ),
                  );
                },
              ),
            ),
          const SliverToBoxAdapter(child: SizedBox(height: 24)),
        ],
      ),
    );
  }

  Future<void> _selectRepo(String url) async {
    final ok = await ref.read(repoProvider.notifier).setRegistryUrl(url);
    if (!mounted) return;
    if (ok) {
      showAppSnackBar(
        context,
        content: const Text('Active extension repository updated'),
      );
    }
  }

  void _confirmRemoveRepo(String url) {
    showAppDialog<void>(
      context: context,
      builder: (dialogContext) => AppAlertDialog(
        title: Text(context.l10n.dialogRemove),
        content: Text(url),
        actions: [
          AppDialogAction(
            onPressed: () => Navigator.of(dialogContext).pop(),
            child: Text(context.l10n.dialogCancel),
          ),
          AppDialogAction(
            isDestructive: true,
            onPressed: () async {
              Navigator.of(dialogContext).pop();
              await ref.read(repoProvider.notifier).removeSavedRepository(url);
              if (!mounted) return;
              showAppSnackBar(
                context,
                content: const Text('Repository removed'),
              );
            },
            child: Text(context.l10n.dialogRemove),
          ),
        ],
      ),
    );
  }

  Future<void> _showRepoEditorDialog({String? existingUrl}) async {
    final url = await showAppDialog<String>(
      context: context,
      builder: (_) => _RepoEditorDialog(existingUrl: existingUrl),
    );
    if (!mounted || url == null || url.isEmpty) return;

    final ok = existingUrl != null
        ? await ref
              .read(repoProvider.notifier)
              .replaceSavedRepository(existingUrl, url)
        : await ref.read(repoProvider.notifier).setRegistryUrl(url);
    if (!mounted) return;
    if (ok) {
      showAppSnackBar(
        context,
        content: const Text('Extension repository saved'),
      );
    }
  }
}

class _RepoEditorDialog extends StatefulWidget {
  final String? existingUrl;

  const _RepoEditorDialog({this.existingUrl});

  @override
  State<_RepoEditorDialog> createState() => _RepoEditorDialogState();
}

class _RepoEditorDialogState extends State<_RepoEditorDialog> {
  late final TextEditingController _controller = TextEditingController(
    text: widget.existingUrl ?? '',
  );

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  void _submit() {
    Navigator.of(context).pop(_controller.text.trim());
  }

  @override
  Widget build(BuildContext context) {
    final existingUrl = widget.existingUrl;
    final isEdit = existingUrl != null;

    return AppAlertDialog(
      title: Text(
        isEdit
            ? context.l10n.storeRepoDialogTitle
            : context.l10n.storeAddRepoTitle,
      ),
      content: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          if (isEdit) ...[
            Text(
              context.l10n.storeRepoDialogCurrent,
              style: Theme.of(context).textTheme.bodySmall?.copyWith(
                color: Theme.of(context).colorScheme.onSurfaceVariant,
              ),
            ),
            const SizedBox(height: 4),
            Text(
              existingUrl,
              style: Theme.of(context).textTheme.bodySmall?.copyWith(
                fontFamily: 'monospace',
                fontSize: 11,
              ),
              maxLines: 3,
              overflow: TextOverflow.ellipsis,
            ),
            const SizedBox(height: 16),
          ] else ...[
            Text(
              context.l10n.storeAddRepoDescription,
              style: Theme.of(context).textTheme.bodySmall?.copyWith(
                color: Theme.of(context).colorScheme.onSurfaceVariant,
              ),
            ),
            const SizedBox(height: 12),
          ],
          if (context.isSpotiFLAC)
            CupertinoTextField(
              controller: _controller,
              placeholder: isEdit
                  ? context.l10n.storeNewRepoUrlLabel
                  : context.l10n.storeRepoUrlHint,
              keyboardType: TextInputType.url,
              textInputAction: TextInputAction.done,
              autocorrect: false,
              padding: const EdgeInsets.all(12),
              onSubmitted: (_) => _submit(),
            )
          else
            AppTextField(
              controller: _controller,
              outlined: true,
              label: isEdit
                  ? context.l10n.storeNewRepoUrlLabel
                  : context.l10n.storeRepoUrlLabel,
              hint: context.l10n.storeRepoUrlHint,
              leading: const Icon(Icons.link),
              keyboardType: TextInputType.url,
              textInputAction: TextInputAction.done,
              autocorrect: false,
              onSubmitted: (_) => _submit(),
            ),
        ],
      ),
      actions: [
        AppDialogAction(
          onPressed: () => Navigator.of(context).pop(),
          child: Text(context.l10n.dialogCancel),
        ),
        AppDialogAction(
          filled: true,
          isDefault: true,
          onPressed: _submit,
          child: Text(
            isEdit ? context.l10n.dialogSave : context.l10n.storeAddRepoButton,
          ),
        ),
      ],
    );
  }
}

class _RepositoryRow extends StatelessWidget {
  final String url;
  final bool isActive;
  final bool isBusy;
  final bool showDivider;
  final VoidCallback onSelect;
  final VoidCallback onEdit;
  final VoidCallback onRemove;

  const _RepositoryRow({
    required this.url,
    required this.isActive,
    required this.isBusy,
    required this.showDivider,
    required this.onSelect,
    required this.onEdit,
    required this.onRemove,
  });

  @override
  Widget build(BuildContext context) {
    final colorScheme = Theme.of(context).colorScheme;
    final title = url == defaultMornyeRegistryUrl
        ? 'Mornye Extension Repository (Default)'
        : _displayRepoHost(url);

    return Column(
      mainAxisSize: MainAxisSize.min,
      children: [
        ListTile(
          onTap: isBusy ? null : onSelect,
          leading: AppIcon(
            isActive ? Icons.check_circle : Icons.link,
            color: isActive
                ? colorScheme.primary
                : colorScheme.onSurfaceVariant,
          ),
          title: Text(
            title,
            style: TextStyle(
              fontWeight: isActive ? FontWeight.w600 : FontWeight.w500,
            ),
          ),
          subtitle: Text(
            url,
            maxLines: 2,
            overflow: TextOverflow.ellipsis,
            style: Theme.of(context).textTheme.bodySmall?.copyWith(
              color: colorScheme.onSurfaceVariant,
              fontFamily: 'monospace',
              fontSize: 11,
            ),
          ),
          trailing: Row(
            mainAxisSize: MainAxisSize.min,
            children: [
              AppIconButton(
                icon: const Icon(Icons.edit_outlined),
                tooltip: context.l10n.storeChangeRepoTooltip,
                onPressed: isBusy ? null : onEdit,
              ),
              AppIconButton(
                icon: Icon(Icons.delete_outline, color: colorScheme.error),
                tooltip: context.l10n.dialogRemove,
                onPressed: isBusy ? null : onRemove,
              ),
            ],
          ),
        ),
        if (showDivider)
          Divider(
            height: 0.5,
            indent: 56,
            endIndent: 16,
            color: colorScheme.outlineVariant.withValues(alpha: 0.35),
          ),
      ],
    );
  }

  String _displayRepoHost(String rawUrl) {
    final uri = Uri.tryParse(rawUrl);
    if (uri == null) return rawUrl;
    final segments = uri.pathSegments.where((s) => s.isNotEmpty).take(2).toList();
    if (segments.length >= 2) {
      return '${segments[0]}/${segments[1]}';
    }
    return uri.host.isNotEmpty ? uri.host : rawUrl;
  }
}
