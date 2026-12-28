import 'dart:async';
import 'dart:math' as math;

import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';

import '../services/decision_engine.dart';
import '../state/vestige_store.dart';
import '../theme/vestige_tokens.dart';

/// 「星谱」星盘怀表面板
/// 连续可逆的物理开合：表冠轻按 → 黄铜顶盖沿左侧铰链 3D 旋开（rotateY）→ 星盘指针阻尼落位
class CloudManifestSheet extends StatefulWidget {
  const CloudManifestSheet({
    super.key,
    required this.store,
    required this.onClose,
    this.openProgress = 1.0,
  });

  final VestigeStore store;
  final VoidCallback onClose;
  final double openProgress;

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
      _actionFeedback = injected ? '已同步' : '已是最新';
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
        _actionFeedback = '已同步';
      });
    } catch (_) {
      if (!mounted) return;
      setState(() => _actionFeedback = '同步失败');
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
      _actionFeedback = '已保存';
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
    final p = widget.openProgress.clamp(0.0, 1.0);
    final screenSize = MediaQuery.sizeOf(context);

    // Stage 1 (0.0 -> 0.16): Watch crown press
    final crownPress = (p / 0.16).clamp(0.0, 1.0);
    // Stage 2 (0.08 -> 0.78): Brass watch lid swings open along LEFT hinge (rotateY)
    final lidSwingT = Curves.easeOutCubic.transform(
      ((p - 0.08) / 0.70).clamp(0.0, 1.0),
    );
    final lidAngleY = -lidSwingT * (math.pi * 0.54);
    // Stage 3 (0.14 -> 1.0): Watch body rises from bottom-right astrolabe position & unfolds
    final bodyRiseT = Curves.easeOutCubic.transform(
      ((p - 0.06) / 0.94).clamp(0.0, 1.0),
    );
    final invBody = 1.0 - bodyRiseT;
    final sheetMatrix = Matrix4.identity()
      ..setEntry(3, 2, 0.0014)
      ..translateByDouble(
        invBody * screenSize.width * 0.24,
        invBody * screenSize.height * 0.44,
        0.0,
        1.0,
      )
      ..rotateY(invBody * -0.58)
      ..scaleByDouble(
        0.42 + bodyRiseT * 0.58,
        0.42 + bodyRiseT * 0.58,
        1.0,
        1.0,
      );

    // Astrolabe needle damped rotation settling into resting angle
    final needleAngle = (1.0 - p) * -math.pi * 1.35 +
        math.sin(p * math.pi * 2.5) * (1.0 - p) * 0.25;

    return Stack(
      fit: StackFit.expand,
      children: [
        // Physical scrim tightening as pocket watch opens (no fade-in wrapper)
        GestureDetector(
          onTap: widget.onClose,
          child: ColoredBox(
            color: Color.fromARGB((p * 172).round().clamp(0, 172), 6, 4, 3),
          ),
        ),

        // Pocket-Watch Astrolabe Sheet with 3D left-hinge brass lid
        Align(
          alignment: Alignment.bottomCenter,
          child: Transform(
            key: const Key('astrolabe_watch_3d_transform'),
            alignment: Alignment.centerLeft,
            transform: sheetMatrix,
            child: ConstrainedBox(
              constraints: BoxConstraints(
                maxHeight: screenSize.height * 0.84,
              ),
              child: Stack(
                clipBehavior: Clip.none,
                children: [
                  // Interior Astrolabe Watch Case
                  Container(
                    decoration: BoxDecoration(
                      color: VestigeTokens.velvetStage,
                      borderRadius: const BorderRadius.vertical(
                        top: Radius.circular(24),
                      ),
                      border: Border.all(
                        color: VestigeTokens.brassPlaqueMid.withValues(alpha: 0.72),
                        width: 1.2,
                      ),
                      boxShadow: const [
                        BoxShadow(
                          color: Color(0xBB000000),
                          blurRadius: 34,
                          offset: Offset(0, -10),
                        ),
                      ],
                    ),
                    child: Column(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        // Watch Crown Top Knob (compresses during stage 1)
                        Transform.translate(
                          offset: Offset(0, crownPress * 2.5),
                          child: Padding(
                            padding: const EdgeInsets.only(top: 10),
                            child: Container(
                              width: 38,
                              height: 4,
                              decoration: BoxDecoration(
                                borderRadius: BorderRadius.circular(2),
                                gradient: const LinearGradient(
                                  colors: [
                                    VestigeTokens.brassPlaqueDark,
                                    VestigeTokens.brassPlaqueLight,
                                    VestigeTokens.brassPlaqueDark,
                                  ],
                                ),
                              ),
                            ),
                          ),
                        ),

                        // Header Row with Damped Rotating Astrolabe Dial Emblem
                        Padding(
                          padding: const EdgeInsets.fromLTRB(22, 12, 22, 12),
                          child: Row(
                            children: [
                              SizedBox(
                                key: const Key('astrolabe_dial_emblem'),
                                width: 32,
                                height: 32,
                                child: CustomPaint(
                                  painter: _AstrolabeDialPainter(
                                    needleAngle: needleAngle,
                                  ),
                                ),
                              ),
                              const SizedBox(width: 10),
                              const Expanded(
                                child: Text(
                                  '星谱',
                                  style: VestigeTokens.darkSectionTitle,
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
                                    horizontal: 14,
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
                                  title: '版本',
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
                                      _SheetActionButton(
                                        key: const Key('cloud_hot_sync_btn'),
                                        label: widget.store.isSyncingCloud
                                            ? '同步中'
                                            : '同步',
                                        isPrimary: true,
                                        onTap: widget.store.isSyncingCloud
                                            ? null
                                            : () => unawaited(_triggerHotSync()),
                                      ),
                                      const SizedBox(height: 12),
                                      _SheetInputField(
                                        key: const Key('cloud_manifest_url_input'),
                                        label: '地址',
                                        controller: _manifestUrlController,
                                        focusNode: _manifestFocus,
                                        placeholder: 'https://.../api/v1/moments',
                                      ),
                                      const SizedBox(height: 10),
                                      _SheetActionButton(
                                        key: const Key('cloud_url_sync_btn'),
                                        label: '拉取',
                                        onTap: widget.store.isSyncingCloud
                                            ? null
                                            : () => unawaited(_syncFromCustomUrl()),
                                      ),
                                    ],
                                  ),
                                ),

                                const SizedBox(height: 14),

                                // Section 2: Decision Engine Configuration
                                _SheetSectionCard(
                                  title: '引擎',
                                  trailing: Text(
                                    widget.store.apiConfig.hasApiKey ? '在线' : '本地',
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
                                        label: 'API Key',
                                        controller: _apiKeyController,
                                        focusNode: _apiKeyFocus,
                                        placeholder: '输入 Key',
                                        obscureText: true,
                                      ),
                                      const SizedBox(height: 12),
                                      _SheetInputField(
                                        key: const Key('cloud_endpoint_input'),
                                        label: '接口地址',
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
                                              label: _isSavingConfig ? '保存中' : '保存',
                                              onTap: () =>
                                                  unawaited(_saveEngineConfig()),
                                            ),
                                          ),
                                          const SizedBox(width: 10),
                                          Expanded(
                                            child: _SheetActionButton(
                                              key: const Key('cloud_test_conn_btn'),
                                              label: _isTestingPing ? '测试中' : '测试',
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

                                if (_actionFeedback != null ||
                                    _pingResult != null) ...[
                                  const SizedBox(height: 14),
                                  Container(
                                    padding: const EdgeInsets.symmetric(
                                      horizontal: 14,
                                      vertical: 10,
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

                  // Brass Pocket-Watch Top Lid swinging along LEFT hinge (rotateY)
                  if (lidSwingT < 0.98)
                    Positioned.fill(
                      child: IgnorePointer(
                        child: Transform(
                          key: const Key('astrolabe_watch_brass_lid'),
                          alignment: Alignment.centerLeft,
                          transform: Matrix4.identity()
                            ..setEntry(3, 2, 0.0014)
                            ..rotateY(lidAngleY),
                          child: Container(
                            decoration: BoxDecoration(
                              borderRadius: const BorderRadius.vertical(
                                top: Radius.circular(24),
                              ),
                              gradient: const LinearGradient(
                                begin: Alignment.topLeft,
                                end: Alignment.bottomRight,
                                colors: [
                                  VestigeTokens.brassPlaqueLight,
                                  VestigeTokens.brassPlaqueMid,
                                  VestigeTokens.brassPlaqueDark,
                                ],
                              ),
                              border: Border.all(
                                color: const Color(0xCCFFF0C4),
                                width: 1.2,
                              ),
                            ),
                            child: Center(
                              child: SizedBox(
                                width: 88,
                                height: 88,
                                child: CustomPaint(
                                  painter: _AstrolabeDialPainter(
                                    needleAngle: needleAngle * 0.4,
                                  ),
                                ),
                              ),
                            ),
                          ),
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

class _AstrolabeDialPainter extends CustomPainter {
  const _AstrolabeDialPainter({required this.needleAngle});

  final double needleAngle;

  @override
  void paint(Canvas canvas, Size size) {
    final center = Offset(size.width / 2, size.height / 2);
    final r = size.shortestSide / 2 - 2;

    canvas.drawCircle(
      center,
      r,
      Paint()
        ..color = const Color(0xFF1A1410)
        ..style = PaintingStyle.fill,
    );
    canvas.drawCircle(
      center,
      r,
      Paint()
        ..color = VestigeTokens.brassPlaqueLight
        ..style = PaintingStyle.stroke
        ..strokeWidth = 1.4,
    );
    canvas.drawCircle(
      center,
      r * 0.62,
      Paint()
        ..color = VestigeTokens.brassPlaqueMid.withValues(alpha: 0.45)
        ..style = PaintingStyle.stroke
        ..strokeWidth = 0.8,
    );

    // 12 dial ticks
    final tickPaint = Paint()
      ..color = VestigeTokens.shimmerGold.withValues(alpha: 0.7)
      ..strokeWidth = 0.9;
    for (int i = 0; i < 12; i++) {
      final a = (i / 12) * math.pi * 2;
      canvas.drawLine(
        Offset(center.dx + math.cos(a) * (r * 0.78),
            center.dy + math.sin(a) * (r * 0.78)),
        Offset(center.dx + math.cos(a) * (r * 0.94),
            center.dy + math.sin(a) * (r * 0.94)),
        tickPaint,
      );
    }

    // Damped rotating brass astrolabe needle
    canvas.save();
    canvas.translate(center.dx, center.dy);
    canvas.rotate(needleAngle);
    canvas.drawLine(
      Offset(0, r * 0.35),
      Offset(0, -r * 0.72),
      Paint()
        ..color = VestigeTokens.brassPlaqueLight
        ..strokeWidth = 1.8
        ..strokeCap = StrokeCap.round,
    );
    canvas.drawCircle(
      Offset.zero,
      2.4,
      Paint()..color = const Color(0xFFFFF2C8),
    );
    canvas.restore();
  }

  @override
  bool shouldRepaint(covariant _AstrolabeDialPainter oldDelegate) {
    return (oldDelegate.needleAngle - needleAngle).abs() > 0.002;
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
