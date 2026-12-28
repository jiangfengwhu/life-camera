import 'dart:async';
import 'dart:ui' as ui;

import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';

import '../services/decision_engine.dart';
import '../state/vestige_store.dart';
import '../theme/vestige_tokens.dart';

/// 「云控星谱与引擎面板 · Cloud Manifest Sheet」
/// Frosted obsidian drawer providing:
///   - Live manifest version & one-tap 「云端热更新」 (`triggerCloudHotSync`)
///   - Remote Manifest URL configuration & sync (`syncFromRemoteManifestUrl`)
///   - Google Gemini Decision 2 API Key & Endpoint configuration
///   - Connectivity test (`testGeminiDecision2Connection`) with latency feedback
class CloudManifestSheet extends StatefulWidget {
  const CloudManifestSheet({
    super.key,
    required this.store,
    required this.onClose,
  });

  final VestigeStore store;
  final VoidCallback onClose;

  @override
  State<CloudManifestSheet> createState() => _CloudManifestSheetState();
}

class _CloudManifestSheetState extends State<CloudManifestSheet> {
  late final TextEditingController _manifestUrlController;
  late final TextEditingController _apiKeyController;
  late final TextEditingController _endpointController;
  final FocusNode _manifestFocus = FocusNode();
  final FocusNode _apiKeyFocus = FocusNode();
  final FocusNode _endpointFocus = FocusNode();

  bool _isTestingPing = false;
  bool _isSavingConfig = false;
  DecisionPingResult? _pingResult;
  String? _actionFeedback;

  @override
  void initState() {
    super.initState();
    _manifestUrlController = TextEditingController(
      text: widget.store.apiConfig.remoteManifestUrl,
    );
    _apiKeyController = TextEditingController(
      text: widget.store.apiConfig.apiKey,
    );
    _endpointController = TextEditingController(
      text: widget.store.apiConfig.decisionsEndpoint,
    );
  }

  @override
  void dispose() {
    _manifestUrlController.dispose();
    _apiKeyController.dispose();
    _endpointController.dispose();
    _manifestFocus.dispose();
    _apiKeyFocus.dispose();
    _endpointFocus.dispose();
    super.dispose();
  }

  Future<void> _triggerHotSync() async {
    HapticFeedback.mediumImpact();
    setState(() => _actionFeedback = null);
    final injected = await widget.store.triggerCloudHotSync();
    if (!mounted) return;
    setState(() {
      _actionFeedback = injected
          ? '已热更新云端星谱（${widget.store.manifest?.version ?? ""}）'
          : '当前星谱已是最新版本（${widget.store.manifest?.version ?? ""}）';
    });
  }

  Future<void> _syncFromCustomUrl() async {
    final url = _manifestUrlController.text.trim();
    if (url.isEmpty) return;
    HapticFeedback.selectionClick();
    setState(() => _actionFeedback = null);
    try {
      await widget.store.syncFromRemoteManifestUrl(url);
      if (!mounted) return;
      setState(() {
        _actionFeedback = '远端星谱同步成功（${widget.store.manifest?.version ?? ""}）';
      });
    } catch (e) {
      if (!mounted) return;
      setState(() => _actionFeedback = '远端同步失败：$e');
    }
  }

  Future<void> _saveEngineConfig() async {
    if (_isSavingConfig) return;
    HapticFeedback.selectionClick();
    setState(() => _isSavingConfig = true);
    await widget.store.updateApiKey(_apiKeyController.text);
    await widget.store.updateDecisionsEndpoint(_endpointController.text);
    if (!mounted) return;
    setState(() {
      _isSavingConfig = false;
      _actionFeedback = 'Decision 2 凭证与端点已保存至本机';
    });
  }

  Future<void> _testConnection() async {
    if (_isTestingPing) return;
    HapticFeedback.selectionClick();
    await widget.store.updateApiKey(_apiKeyController.text);
    await widget.store.updateDecisionsEndpoint(_endpointController.text);
    if (!mounted) return;

    setState(() {
      _isTestingPing = true;
      _pingResult = null;
    });
    final res = await widget.store.testGeminiDecision2Connection();
    if (!mounted) return;
    setState(() {
      _isTestingPing = false;
      _pingResult = res;
    });
  }

  @override
  Widget build(BuildContext context) {
    final bottomInset = MediaQuery.paddingOf(context).bottom;
    final keyboardInset = MediaQuery.viewInsetsOf(context).bottom;
    final version = widget.store.manifest?.version ?? '未加载';

    return Stack(
      fit: StackFit.expand,
      children: [
        // Dimmed backdrop tap-to-close
        GestureDetector(
          onTap: widget.onClose,
          child: BackdropFilter(
            filter: ui.ImageFilter.blur(sigmaX: 12, sigmaY: 12),
            child: const ColoredBox(color: Color(0xA8050507)),
          ),
        ),

        // Bottom Frosted Obsidian Drawer
        Align(
          alignment: Alignment.bottomCenter,
          child: ConstrainedBox(
            constraints: BoxConstraints(
              maxHeight: MediaQuery.sizeOf(context).height * 0.86,
            ),
            child: Container(
              decoration: BoxDecoration(
                color: VestigeTokens.velvetStage,
                borderRadius: const BorderRadius.vertical(
                  top: Radius.circular(24),
                ),
                border: Border.all(
                  color: VestigeTokens.hairlineGold,
                  width: 0.9,
                ),
                boxShadow: const [
                  BoxShadow(
                    color: Color(0x99000000),
                    blurRadius: 36,
                    offset: Offset(0, -10),
                  ),
                ],
              ),
              child: Column(
                mainAxisSize: MainAxisSize.min,
                children: [
                  // Drawer Grab Handle
                  const SizedBox(height: 10),
                  Container(
                    width: 38,
                    height: 3.5,
                    decoration: BoxDecoration(
                      color: VestigeTokens.hairlineLight,
                      borderRadius: BorderRadius.circular(2),
                    ),
                  ),

                  // Header Row
                  Padding(
                    padding: const EdgeInsets.fromLTRB(22, 14, 22, 12),
                    child: Row(
                      children: [
                        Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text(
                                'CLOUD MANIFEST & ENGINE',
                                style: VestigeTokens.darkArchivalMeta.copyWith(
                                  fontSize: 9.5,
                                  color: VestigeTokens.shimmerGold,
                                  letterSpacing: 2.6,
                                ),
                              ),
                              const SizedBox(height: 3),
                              const Text(
                                '云控星谱与引擎',
                                style: VestigeTokens.darkSectionTitle,
                              ),
                            ],
                          ),
                        ),
                        GestureDetector(
                          key: const Key('cloud_sheet_close_btn'),
                          onTap: () {
                            HapticFeedback.selectionClick();
                            widget.onClose();
                          },
                          child: Container(
                            padding: const EdgeInsets.symmetric(
                              horizontal: 13,
                              vertical: 7,
                            ),
                            decoration: BoxDecoration(
                              color: VestigeTokens.frostedSurface,
                              borderRadius: BorderRadius.circular(18),
                              border: Border.all(
                                color: VestigeTokens.hairlineLight,
                                width: 0.8,
                              ),
                            ),
                            child: Text(
                              '完成',
                              style: VestigeTokens.darkMicroLabel.copyWith(
                                color: VestigeTokens.shimmerGold,
                              ),
                            ),
                          ),
                        ),
                      ],
                    ),
                  ),

                  Container(
                    height: 0.75,
                    color: VestigeTokens.hairlineLight,
                  ),

                  // Scrollable Settings Body
                  Flexible(
                    child: SingleChildScrollView(
                      physics: const BouncingScrollPhysics(),
                      padding: EdgeInsets.fromLTRB(
                        22,
                        16,
                        22,
                        (keyboardInset > 0 ? keyboardInset : bottomInset) + 22,
                      ),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.stretch,
                        children: [
                          // Section 1: Cloud Manifest Version & One-Tap Hot Sync
                          _SheetSectionCard(
                            title: '星谱版本',
                            trailing: Text(
                              version,
                              key: const Key('cloud_manifest_version'),
                              style: VestigeTokens.darkArchivalMeta.copyWith(
                                color: VestigeTokens.shimmerGold,
                              ),
                            ),
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.stretch,
                              children: [
                                Text(
                                  widget.store.cloudStatusBanner ??
                                      '当前引擎：${widget.store.activeEngineTrace}',
                                  style: VestigeTokens.darkMicroLabel.copyWith(
                                    color: VestigeTokens.parchmentMuted,
                                  ),
                                ),
                                const SizedBox(height: 12),
                                _SheetActionButton(
                                  key: const Key('cloud_hot_sync_btn'),
                                  label: widget.store.isSyncingCloud
                                      ? '正在同步云端星谱…'
                                      : '云端热更新',
                                  isPrimary: true,
                                  onTap: widget.store.isSyncingCloud
                                      ? null
                                      : () => unawaited(_triggerHotSync()),
                                ),
                                const SizedBox(height: 14),
                                _SheetInputField(
                                  key: const Key('cloud_manifest_url_input'),
                                  label: '远端 Manifest URL',
                                  controller: _manifestUrlController,
                                  focusNode: _manifestFocus,
                                  placeholder: 'https://.../api/v1/moments',
                                ),
                                const SizedBox(height: 10),
                                _SheetActionButton(
                                  key: const Key('cloud_url_sync_btn'),
                                  label: '从远端 URL 拉取星谱',
                                  onTap: widget.store.isSyncingCloud
                                      ? null
                                      : () => unawaited(_syncFromCustomUrl()),
                                ),
                              ],
                            ),
                          ),

                          const SizedBox(height: 14),

                          // Section 2: Google Gemini Decision 2 Configuration
                          _SheetSectionCard(
                            title: 'Gemini Decision 2 引擎',
                            trailing: Text(
                              widget.store.apiConfig.hasApiKey ? '已配置' : '离线兜底',
                              style: VestigeTokens.darkArchivalMeta.copyWith(
                                color: widget.store.apiConfig.hasApiKey
                                    ? VestigeTokens.emeraldLive
                                    : VestigeTokens.ashLabel,
                              ),
                            ),
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.stretch,
                              children: [
                                _SheetInputField(
                                  key: const Key('cloud_api_key_input'),
                                  label: 'API Key（仅存本机）',
                                  controller: _apiKeyController,
                                  focusNode: _apiKeyFocus,
                                  placeholder: '粘贴 Google Gemini API Key',
                                  obscureText: true,
                                ),
                                const SizedBox(height: 12),
                                _SheetInputField(
                                  key: const Key('cloud_endpoint_input'),
                                  label: 'Decisions Endpoint',
                                  controller: _endpointController,
                                  focusNode: _endpointFocus,
                                  placeholder:
                                      'https://generativelanguage.googleapis.com/v1beta/decisions',
                                ),
                                const SizedBox(height: 12),
                                Row(
                                  children: [
                                    Expanded(
                                      child: _SheetActionButton(
                                        key: const Key('cloud_save_config_btn'),
                                        label: _isSavingConfig
                                            ? '保存中…'
                                            : '保存配置',
                                        onTap: () =>
                                            unawaited(_saveEngineConfig()),
                                      ),
                                    ),
                                    const SizedBox(width: 10),
                                    Expanded(
                                      child: _SheetActionButton(
                                        key: const Key('cloud_test_conn_btn'),
                                        label: _isTestingPing
                                            ? '检测中…'
                                            : '测试连接',
                                        isPrimary: true,
                                        onTap: _isTestingPing
                                            ? null
                                            : () =>
                                                unawaited(_testConnection()),
                                      ),
                                    ),
                                  ],
                                ),
                              ],
                            ),
                          ),

                          // Status & Connectivity Feedback Banner
                          if (_actionFeedback != null ||
                              _pingResult != null) ...[
                            const SizedBox(height: 14),
                            Container(
                              padding: const EdgeInsets.symmetric(
                                horizontal: 14,
                                vertical: 11,
                              ),
                              decoration: BoxDecoration(
                                color: VestigeTokens.frostedSurface,
                                borderRadius: BorderRadius.circular(10),
                                border: Border.all(
                                  color: (_pingResult?.ok ?? true)
                                      ? VestigeTokens.emeraldLive
                                          .withValues(alpha: 0.55)
                                      : VestigeTokens.cinnabarSeal
                                          .withValues(alpha: 0.65),
                                  width: 0.85,
                                ),
                              ),
                              child: Text(
                                _pingResult?.message ?? _actionFeedback!,
                                key: const Key('cloud_status_feedback'),
                                style: VestigeTokens.darkMicroLabel.copyWith(
                                  fontSize: 11.5,
                                  color: VestigeTokens.ivoryText,
                                ),
                              ),
                            ),
                          ],
                        ],
                      ),
                    ),
                  ),
                ],
              ),
            ),
          ),
        ),
      ],
    );
  }
}

class _SheetSectionCard extends StatelessWidget {
  const _SheetSectionCard({
    required this.title,
    required this.child,
    this.trailing,
  });

  final String title;
  final Widget child;
  final Widget? trailing;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(15),
      decoration: BoxDecoration(
        color: VestigeTokens.frostedSurface.withValues(alpha: 0.85),
        borderRadius: BorderRadius.circular(14),
        border: Border.all(
          color: VestigeTokens.hairlineLight,
          width: 0.8,
        ),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              Text(
                title,
                style: VestigeTokens.darkMicroLabel.copyWith(
                  fontSize: 12,
                  letterSpacing: 1.8,
                  color: VestigeTokens.ivoryText,
                ),
              ),
              const Spacer(),
              ?trailing,
            ],
          ),
          const SizedBox(height: 12),
          child,
        ],
      ),
    );
  }
}

class _SheetInputField extends StatelessWidget {
  const _SheetInputField({
    super.key,
    required this.label,
    required this.controller,
    required this.focusNode,
    required this.placeholder,
    this.obscureText = false,
  });

  final String label;
  final TextEditingController controller;
  final FocusNode focusNode;
  final String placeholder;
  final bool obscureText;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(
          label,
          style: VestigeTokens.darkArchivalMeta.copyWith(
            fontSize: 9.5,
            color: VestigeTokens.ashLabel,
          ),
        ),
        const SizedBox(height: 6),
        Container(
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
          decoration: BoxDecoration(
            color: VestigeTokens.obsidianVoid.withValues(alpha: 0.85),
            borderRadius: BorderRadius.circular(8),
            border: Border.all(
              color: VestigeTokens.hairlineLight,
              width: 0.8,
            ),
          ),
          child: ValueListenableBuilder<TextEditingValue>(
            valueListenable: controller,
            builder: (context, value, _) {
              return Stack(
                children: [
                  if (value.text.isEmpty)
                    IgnorePointer(
                      child: Text(
                        placeholder,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: VestigeTokens.darkArchivalMeta.copyWith(
                          fontSize: 11,
                          letterSpacing: 0.4,
                          color: VestigeTokens.ashLabel,
                        ),
                      ),
                    ),
                  EditableText(
                    controller: controller,
                    focusNode: focusNode,
                    obscureText: obscureText,
                    maxLines: 1,
                    style: VestigeTokens.darkArchivalMeta.copyWith(
                      fontSize: 11,
                      letterSpacing: 0.4,
                      color: VestigeTokens.ivoryText,
                    ),
                    cursorColor: VestigeTokens.shimmerGold,
                    backgroundCursorColor: VestigeTokens.velvetStage,
                  ),
                ],
              );
            },
          ),
        ),
      ],
    );
  }
}

class _SheetActionButton extends StatelessWidget {
  const _SheetActionButton({
    super.key,
    required this.label,
    required this.onTap,
    this.isPrimary = false,
  });

  final String label;
  final VoidCallback? onTap;
  final bool isPrimary;

  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      onTap: onTap,
      child: Container(
        height: 42,
        decoration: BoxDecoration(
          borderRadius: BorderRadius.circular(22),
          color: isPrimary
              ? VestigeTokens.shimmerGold
              : VestigeTokens.velvetStage,
          border: Border.all(
            color: isPrimary
                ? VestigeTokens.shimmerGold
                : VestigeTokens.hairlineGold,
            width: 0.85,
          ),
        ),
        child: Center(
          child: Text(
            label,
            style: VestigeTokens.darkMicroLabel.copyWith(
              fontSize: 11.5,
              letterSpacing: 1.6,
              color: isPrimary
                  ? VestigeTokens.obsidianVoid
                  : VestigeTokens.ivoryText,
            ),
          ),
        ),
      ),
    );
  }
}
