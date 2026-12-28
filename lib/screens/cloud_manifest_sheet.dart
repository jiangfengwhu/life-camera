import 'dart:ui';

import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:motor/motor.dart';

import '../services/api_config_store.dart';
import '../services/decision_engine.dart';
import '../services/tactile_feedback_service.dart';
import '../state/vestige_store.dart';
import '../theme/vestige_tokens.dart';

/// Bespoke obsidian settings & ops drawer tucked behind the quiet spine icon.
///
/// Tab 0: Google `gemini-decision-2` API Key on-device configuration & live ping test
/// Tab 1: 100-experience Cloud-Config catalog inspector & live delta hot-sync
/// (Note: End-user album & Velvet Folio NEVER reveal total count or locked slots.)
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
  int _section = 0; // 0 = Model & API Key, 1 = Cloud 100-Experience Manifest

  late final TextEditingController _apiKeyCtrl;
  late final TextEditingController _endpointCtrl;
  late final TextEditingController _searchCtrl;
  final FocusNode _apiKeyFocus = FocusNode();
  final FocusNode _endpointFocus = FocusNode();
  final FocusNode _searchFocus = FocusNode();

  bool _obscureKey = true;
  bool _isTesting = false;
  DecisionPingResult? _pingResult;
  String? _saveNotice;
  String _searchQuery = '';

  @override
  void initState() {
    super.initState();
    _apiKeyCtrl = TextEditingController(text: widget.store.apiConfig.apiKey);
    _endpointCtrl =
        TextEditingController(text: widget.store.apiConfig.decisionsEndpoint);
    _searchCtrl = TextEditingController();
    _searchCtrl.addListener(() {
      if (mounted) setState(() => _searchQuery = _searchCtrl.text.trim());
    });
  }

  @override
  void dispose() {
    _apiKeyCtrl.dispose();
    _endpointCtrl.dispose();
    _searchCtrl.dispose();
    _apiKeyFocus.dispose();
    _endpointFocus.dispose();
    _searchFocus.dispose();
    super.dispose();
  }

  Future<void> _saveCredentials() async {
    TactileFeedbackService.instance.playGlassChime();
    await widget.store.updateApiKey(_apiKeyCtrl.text);
    await widget.store.updateDecisionsEndpoint(_endpointCtrl.text);
    if (!mounted) return;
    setState(() {
      _saveNotice = widget.store.apiConfig.hasApiKey
          ? 'API Key 已安全保存在本机，下次显影将直连 gemini-decision-2'
          : '已清空 API Key，当前使用离线语义兜底';
    });
  }

  Future<void> _pasteFromClipboard() async {
    final data = await Clipboard.getData(Clipboard.kTextPlain);
    final text = data?.text?.trim() ?? '';
    if (text.isEmpty || !mounted) return;
    TactileFeedbackService.instance.playDetentTick();
    setState(() {
      _apiKeyCtrl.text = text;
    });
  }

  Future<void> _testConnection() async {
    if (_isTesting) return;
    TactileFeedbackService.instance.playDetentTick();
    await widget.store.updateApiKey(_apiKeyCtrl.text);
    await widget.store.updateDecisionsEndpoint(_endpointCtrl.text);
    setState(() {
      _isTesting = true;
      _pingResult = null;
      _saveNotice = null;
    });
    final res = await widget.store.testGeminiDecision2Connection();
    if (!mounted) return;
    if (res.ok) {
      TactileFeedbackService.instance.playGlassChime(pitch: 1.1);
    }
    setState(() {
      _isTesting = false;
      _pingResult = res;
    });
  }

  @override
  Widget build(BuildContext context) {
    final manifest = widget.store.manifest;
    final hasDelta = manifest?.moments
            .any((m) => m.id == 'exp_101_solar_eclipse') ??
        false;

    return GestureDetector(
      onTap: widget.onClose,
      child: BackdropFilter(
        filter: ImageFilter.blur(sigmaX: 20, sigmaY: 20),
        child: Container(
          color: const Color(0xC8080706),
          alignment: Alignment.bottomCenter,
          child: GestureDetector(
            onTap: () {},
            child: SingleMotionBuilder(
              value: 0.0,
              from: 36.0,
              motion: VestigeTokens.sheetGlide,
              builder: (context, offsetY, child) => Transform.translate(
                offset: Offset(0, offsetY),
                child: child,
              ),
              child: Container(
                width: double.infinity,
                constraints: const BoxConstraints(maxHeight: 620),
                padding: const EdgeInsets.fromLTRB(22, 12, 22, 24),
                decoration: const BoxDecoration(
                  color: Color(0xFF13110F),
                  borderRadius: BorderRadius.vertical(top: Radius.circular(24)),
                  border: Border(
                    top: BorderSide(
                      color: VestigeTokens.hairlineBrass,
                      width: 0.8,
                    ),
                  ),
                  boxShadow: VestigeTokens.obsidianPlateShadow,
                ),
                child: SafeArea(
                  top: false,
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      // Minimalist brass sheet grabber handle
                      Center(
                        child: Container(
                          width: 34,
                          height: 3,
                          margin: const EdgeInsets.only(bottom: 14),
                          decoration: BoxDecoration(
                            borderRadius: BorderRadius.circular(2),
                            color: VestigeTokens.goldFoilMuted,
                          ),
                        ),
                      ),
                      // Header row
                    Row(
                      children: [
                        Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(
                              '模型与云控配置',
                              style: VestigeTokens.titleSerif.copyWith(
                                fontSize: 16.5,
                                letterSpacing: 3,
                              ),
                            ),
                            const SizedBox(height: 3),
                            Text(
                              'GOOGLE GEMINI DECISION 2 · ${manifest?.version ?? "LOADING"}',
                              style: VestigeTokens.microMono.copyWith(
                                fontSize: 9,
                                color: VestigeTokens.mutedPewter,
                              ),
                            ),
                          ],
                        ),
                        const Spacer(),
                        GestureDetector(
                          onTap: widget.onClose,
                          child: Container(
                            padding: const EdgeInsets.symmetric(
                              horizontal: 12,
                              vertical: 6,
                            ),
                            decoration: BoxDecoration(
                              borderRadius: BorderRadius.circular(16),
                              border: Border.all(
                                color: VestigeTokens.hairlineLight,
                                width: 0.7,
                              ),
                            ),
                            child: Text(
                              '关闭',
                              style: VestigeTokens.microMono.copyWith(
                                color: VestigeTokens.softParchment,
                              ),
                            ),
                          ),
                        ),
                      ],
                    ),

                    const SizedBox(height: 16),

                      // Segmented tab switcher
                      Row(
                        children: [
                          Expanded(
                            child: _SegmentPill(
                              label: 'Decision 2 密钥',
                              active: _section == 0,
                              onTap: () {
                                TactileFeedbackService.instance
                                    .playDetentTick();
                                setState(() => _section = 0);
                              },
                            ),
                          ),
                          const SizedBox(width: 10),
                          Expanded(
                            child: _SegmentPill(
                              label: '云控星谱 (${manifest?.moments.length ?? 0})',
                              active: _section == 1,
                              onTap: () {
                                TactileFeedbackService.instance
                                    .playDetentTick();
                                setState(() => _section = 1);
                              },
                            ),
                          ),
                        ],
                      ),

                      const SizedBox(height: 16),

                      if (_section == 0)
                        Flexible(child: _buildApiKeyPanel())
                      else
                        Flexible(child: _buildManifestPanel(manifest, hasDelta)),
                    ],
                  ),
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }

  Widget _buildApiKeyPanel() {
    final hasKey = widget.store.apiConfig.hasApiKey;
    return SingleChildScrollView(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          // Current live status box
          Container(
            padding: const EdgeInsets.all(12),
            decoration: BoxDecoration(
              color: const Color(0x771A1714),
              borderRadius: BorderRadius.circular(8),
              border: Border.all(
                color: hasKey
                    ? VestigeTokens.obsidianGlow.withValues(alpha: 0.45)
                    : VestigeTokens.hairlineLight,
                width: 0.75,
              ),
            ),
            child: Row(
              children: [
                Container(
                  width: 7,
                  height: 7,
                  decoration: BoxDecoration(
                    shape: BoxShape.circle,
                    color: hasKey
                        ? VestigeTokens.obsidianGlow
                        : VestigeTokens.gildedGlow,
                  ),
                ),
                const SizedBox(width: 10),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        hasKey
                            ? '已启用 Google gemini-decision-2 多模态直连'
                            : '未填写 API Key（当前使用离线语义兜底）',
                        style: VestigeTokens.poeticBody.copyWith(
                          fontSize: 12.5,
                          color: VestigeTokens.archivalPaper,
                        ),
                      ),
                      const SizedBox(height: 2),
                      Text(
                        '密钥状态: ${widget.store.apiConfig.maskedApiKey}',
                        style: VestigeTokens.microMono.copyWith(
                          fontSize: 9.5,
                          color: VestigeTokens.mutedPewter,
                        ),
                      ),
                    ],
                  ),
                ),
              ],
            ),
          ),

          const SizedBox(height: 16),

          Row(
            children: [
              Text(
                'GOOGLE GEMINI API KEY',
                style: VestigeTokens.microMono.copyWith(fontSize: 9.5),
              ),
              const Spacer(),
              GestureDetector(
                onTap: _pasteFromClipboard,
                child: Text(
                  '从剪贴板粘贴',
                  style: VestigeTokens.microMono.copyWith(
                    fontSize: 9.5,
                    color: VestigeTokens.gildedGlow,
                  ),
                ),
              ),
              const SizedBox(width: 14),
              GestureDetector(
                onTap: () => setState(() => _obscureKey = !_obscureKey),
                child: Text(
                  _obscureKey ? '显示' : '隐藏',
                  style: VestigeTokens.microMono.copyWith(
                    fontSize: 9.5,
                    color: VestigeTokens.softParchment,
                  ),
                ),
              ),
            ],
          ),
          const SizedBox(height: 8),
          Container(
            padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
            decoration: BoxDecoration(
              color: const Color(0xFF191614),
              borderRadius: BorderRadius.circular(8),
              border: Border.all(
                color: VestigeTokens.hairlineBrass,
                width: 0.8,
              ),
            ),
            child: EditableText(
              controller: _apiKeyCtrl,
              focusNode: _apiKeyFocus,
              obscureText: _obscureKey,
              maxLines: 1,
              style: VestigeTokens.microMono.copyWith(
                fontSize: 12,
                letterSpacing: 0.6,
                color: VestigeTokens.archivalPaper,
              ),
              cursorColor: VestigeTokens.gildedGlow,
              backgroundCursorColor: VestigeTokens.whisperAsh,
            ),
          ),

          const SizedBox(height: 14),
          Text(
            'DECISIONS 网关 / 端点 (默认已接入 Cloud Run)',
            style: VestigeTokens.microMono.copyWith(fontSize: 9.5),
          ),
          const SizedBox(height: 8),
          Container(
            padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 11),
            decoration: BoxDecoration(
              color: const Color(0xFF191614),
              borderRadius: BorderRadius.circular(8),
              border: Border.all(
                color: VestigeTokens.hairlineLight,
                width: 0.7,
              ),
            ),
            child: EditableText(
              controller: _endpointCtrl,
              focusNode: _endpointFocus,
              maxLines: 1,
              style: VestigeTokens.microMono.copyWith(
                fontSize: 11,
                letterSpacing: 0.4,
                color: VestigeTokens.softParchment,
              ),
              cursorColor: VestigeTokens.gildedGlow,
              backgroundCursorColor: VestigeTokens.whisperAsh,
            ),
          ),

          const SizedBox(height: 16),

          // Save + Live Ping buttons
          Row(
            children: [
              Expanded(
                child: GestureDetector(
                  onTap: _saveCredentials,
                  child: Container(
                    height: 44,
                    alignment: Alignment.center,
                    decoration: BoxDecoration(
                      borderRadius: BorderRadius.circular(24),
                      color: const Color(0x28E2BD72),
                      border: Border.all(
                        color: VestigeTokens.gildedGlow.withValues(alpha: 0.65),
                        width: 0.85,
                      ),
                    ),
                    child: Text(
                      '保存至本机',
                      style: VestigeTokens.microMono.copyWith(
                        fontSize: 11,
                        letterSpacing: 1.8,
                        color: VestigeTokens.archivalPaper,
                      ),
                    ),
                  ),
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: GestureDetector(
                  onTap: _isTesting ? null : _testConnection,
                  child: Container(
                    height: 44,
                    alignment: Alignment.center,
                    decoration: BoxDecoration(
                      borderRadius: BorderRadius.circular(24),
                      color: const Color(0x226DD5C9),
                      border: Border.all(
                        color:
                            VestigeTokens.obsidianGlow.withValues(alpha: 0.6),
                        width: 0.85,
                      ),
                    ),
                    child: Text(
                      _isTesting ? '探测中...' : '测试连通性',
                      style: VestigeTokens.microMono.copyWith(
                        fontSize: 11,
                        letterSpacing: 1.6,
                        color: VestigeTokens.obsidianGlow,
                      ),
                    ),
                  ),
                ),
              ),
            ],
          ),

          if (_saveNotice != null) ...[
            const SizedBox(height: 12),
            Text(
              _saveNotice!,
              style: VestigeTokens.microMono.copyWith(
                fontSize: 10.5,
                letterSpacing: 0.6,
                color: VestigeTokens.gildedGlow,
              ),
            ),
          ],

          if (_pingResult != null) ...[
            const SizedBox(height: 12),
            Container(
              padding: const EdgeInsets.all(11),
              decoration: BoxDecoration(
                color: _pingResult!.ok
                    ? const Color(0x1E6DD5C9)
                    : const Color(0x24B85A52),
                borderRadius: BorderRadius.circular(6),
                border: Border.all(
                  color: _pingResult!.ok
                      ? VestigeTokens.obsidianGlow.withValues(alpha: 0.5)
                      : const Color(0x88D4746A),
                  width: 0.7,
                ),
              ),
              child: Text(
                _pingResult!.message,
                style: VestigeTokens.microMono.copyWith(
                  fontSize: 10.5,
                  height: 1.5,
                  letterSpacing: 0.4,
                  color: _pingResult!.ok
                      ? VestigeTokens.obsidianGlow
                      : const Color(0xFFF0ABA4),
                ),
              ),
            ),
          ],

          const SizedBox(height: 14),
          Text(
            '云端与安全说明：已默认连接 Google Cloud Run 云控与决策网关（自动拉取最新云控人生体验，经 HTTPS 转发至 ${ApiConfigStore.defaultModelId}）。API Key 仅加密保存在本机（SharedPreferences），绝不写入代码仓库或明文环境变量。',
            style: VestigeTokens.poeticBody.copyWith(
              fontSize: 11.5,
              height: 1.65,
              color: VestigeTokens.mutedPewter,
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildManifestPanel(dynamic manifest, bool hasDelta) {
    final allMoments = manifest?.moments ?? const [];
    final q = _searchQuery.toLowerCase();
    final filtered = q.isEmpty
        ? allMoments
        : allMoments
            .where(
              (m) =>
                  m.title.toLowerCase().contains(q) ||
                  m.semanticPrompt.toLowerCase().contains(q) ||
                  m.keywords.any((k) => k.toLowerCase().contains(q)),
            )
            .toList();

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        // Simulate live cloud delta hot-sync (#101)
        GestureDetector(
          onTap: widget.store.isSyncingCloud
              ? null
              : () async {
                  TactileFeedbackService.instance.playGlassChime(pitch: 1.08);
                  await widget.store.triggerCloudHotSync();
                },
          child: Container(
            height: 42,
            alignment: Alignment.center,
            decoration: BoxDecoration(
              borderRadius: BorderRadius.circular(22),
              color: hasDelta
                  ? const Color(0x226DD5C9)
                  : const Color(0x26E2BD72),
              border: Border.all(
                color: hasDelta
                    ? VestigeTokens.obsidianGlow.withValues(alpha: 0.55)
                    : VestigeTokens.gildedGlow.withValues(alpha: 0.65),
                width: 0.85,
              ),
            ),
            child: Text(
              widget.store.isSyncingCloud
                  ? '正在拉取云端增量配置...'
                  : hasDelta
                      ? '已热注入第 101 款稀世天象「环食天幕」'
                      : '模拟云控热更新 · 注入新体验「环食天幕」',
              style: VestigeTokens.microMono.copyWith(
                fontSize: 10.5,
                letterSpacing: 1.2,
                color: hasDelta
                    ? VestigeTokens.obsidianGlow
                    : VestigeTokens.archivalPaper,
              ),
            ),
          ),
        ),

        const SizedBox(height: 10),

        // Quick search across the 100 experiences (ops panel only!)
        Container(
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 9),
          decoration: BoxDecoration(
            color: const Color(0xFF191614),
            borderRadius: BorderRadius.circular(8),
            border: Border.all(color: VestigeTokens.hairlineLight, width: 0.7),
          ),
          child: Row(
            children: [
              Text(
                '检索',
                style: VestigeTokens.microMono.copyWith(
                  fontSize: 10,
                  color: VestigeTokens.whisperAsh,
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: EditableText(
                  controller: _searchCtrl,
                  focusNode: _searchFocus,
                  maxLines: 1,
                  style: VestigeTokens.poeticBody.copyWith(
                    fontSize: 12.5,
                    color: VestigeTokens.archivalPaper,
                  ),
                  cursorColor: VestigeTokens.gildedGlow,
                  backgroundCursorColor: VestigeTokens.whisperAsh,
                ),
              ),
              Text(
                '${filtered.length} 项',
                style: VestigeTokens.microMono.copyWith(fontSize: 9.5),
              ),
            ],
          ),
        ),

        const SizedBox(height: 10),

        Expanded(
          child: ListView.separated(
            itemCount: filtered.length,
            separatorBuilder: (_, _) => const SizedBox(height: 7),
            itemBuilder: (context, idx) {
              final m = filtered[idx];
              final owned = widget.store.findRelicByMomentId(m.id) != null;
              return Container(
                padding:
                    const EdgeInsets.symmetric(horizontal: 13, vertical: 9),
                decoration: BoxDecoration(
                  color: const Color(0x771A1714),
                  borderRadius: BorderRadius.circular(6),
                  border: Border.all(
                    color: m.isCloudInjected
                        ? VestigeTokens.obsidianGlow.withValues(alpha: 0.45)
                        : VestigeTokens.hairlineLight,
                    width: 0.65,
                  ),
                ),
                child: Row(
                  children: [
                    Container(
                      width: 6.5,
                      height: 6.5,
                      decoration: BoxDecoration(
                        shape: BoxShape.circle,
                        color: m.rarity.glowColor,
                      ),
                    ),
                    const SizedBox(width: 10),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            '${m.title}  ·  ${m.rarity.shortTag}${m.isCloudInjected ? " [云端热注入]" : ""}',
                            style: VestigeTokens.poeticBody.copyWith(
                              fontSize: 12.5,
                              color: VestigeTokens.archivalPaper,
                            ),
                          ),
                          Text(
                            m.semanticPrompt,
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            style: VestigeTokens.microMono.copyWith(
                              fontSize: 9.5,
                              letterSpacing: 0.4,
                              color: VestigeTokens.mutedPewter,
                            ),
                          ),
                        ],
                      ),
                    ),
                    const SizedBox(width: 8),
                    Text(
                      owned ? '已印刻' : '待偶遇',
                      style: VestigeTokens.microMono.copyWith(
                        fontSize: 9.5,
                        color: owned
                            ? m.rarity.glowColor
                            : VestigeTokens.whisperAsh,
                      ),
                    ),
                  ],
                ),
              );
            },
          ),
        ),
      ],
    );
  }
}

class _SegmentPill extends StatefulWidget {
  const _SegmentPill({
    required this.label,
    required this.active,
    required this.onTap,
  });

  final String label;
  final bool active;
  final VoidCallback onTap;

  @override
  State<_SegmentPill> createState() => _SegmentPillState();
}

class _SegmentPillState extends State<_SegmentPill> {
  bool _pressed = false;

  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      onTapDown: (_) => setState(() => _pressed = true),
      onTapUp: (_) {
        setState(() => _pressed = false);
        widget.onTap();
      },
      onTapCancel: () => setState(() => _pressed = false),
      child: SingleMotionBuilder(
        value: _pressed ? 0.96 : 1.0,
        motion: VestigeTokens.tactilePress,
        builder: (context, scale, child) =>
            Transform.scale(scale: scale, child: child),
        child: Container(
          height: 36,
          alignment: Alignment.center,
          decoration: BoxDecoration(
            borderRadius: BorderRadius.circular(18),
            color: widget.active
                ? const Color(0x28E2BD72)
                : const Color(0x66191614),
            border: Border.all(
              color: widget.active
                  ? VestigeTokens.gildedGlow.withValues(alpha: 0.7)
                  : VestigeTokens.ticketBorderDark,
              width: VestigeTokens.hairlineWidth,
            ),
          ),
          child: Text(
            widget.label,
            style: VestigeTokens.microMono.copyWith(
              fontSize: 10.5,
              letterSpacing: 1.2,
              color: widget.active
                  ? VestigeTokens.archivalPaper
                  : VestigeTokens.mutedPewter,
            ),
          ),
        ),
      ),
    );
  }
}
