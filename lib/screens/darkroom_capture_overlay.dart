import 'dart:typed_data';
import 'dart:ui';

import 'package:flutter/widgets.dart';
import 'package:flutter_animate/flutter_animate.dart';
import 'package:image_picker/image_picker.dart';
import 'package:motor/motor.dart';

import '../models/moment_models.dart';
import '../services/tactile_feedback_service.dart';
import '../theme/vestige_tokens.dart';
import '../widgets/rive_interactive_stage.dart';

class _FilmPreset {
  const _FilmPreset({
    required this.label,
    required this.sceneTag,
    required this.asset,
    required this.sampleCaption,
  });

  final String label;
  final String sceneTag;
  final String asset;
  final String sampleCaption;
}

const List<_FilmPreset> _filmPresets = [
  _FilmPreset(
    label: '破晓山脊',
    sceneTag: 'mountain_dawn',
    asset: 'assets/samples/sample_mountain_dawn.png',
    sampleCaption: '今天第一次坐飞机，透过舷窗看见云海在机翼下翻涌，心跳都轻快起来。',
  ),
  _FilmPreset(
    label: '橘子海落日',
    sceneTag: 'sea_sunset',
    asset: 'assets/samples/sample_sea_sunset.png',
    sampleCaption: '坐在防波堤吹海风，看着落日把整片潮汐融成温柔的旧金色。',
  ),
  _FilmPreset(
    label: '零点列车',
    sceneTag: 'night_train',
    asset: 'assets/samples/sample_night_train.png',
    sampleCaption: '第一次坐高铁出发远行，时速三百公里把沿途山川连成了流动的电影。',
  ),
  _FilmPreset(
    label: '雨窗咖啡馆',
    sceneTag: 'rain_cafe',
    asset: 'assets/samples/sample_rain_cafe.png',
    sampleCaption: '夏天的第一口雪糕在舌尖化开，整个人瞬间被清凉甜意治愈了。',
  ),
];

/// Bespoke frameless darkroom capture + serif handwritten caption studio.
/// Zero default Material TextField/Scaffold/Button chrome is used.
class DarkroomCaptureOverlay extends StatefulWidget {
  const DarkroomCaptureOverlay({
    super.key,
    required this.isScanning,
    required this.hasApiKey,
    required this.hasEclipseDelta,
    required this.onCancel,
    required this.onOpenApiConfig,
    required this.onDevelop,
  });

  final bool isScanning;
  final bool hasApiKey;
  final bool hasEclipseDelta;
  final VoidCallback onCancel;
  final VoidCallback onOpenApiConfig;
  final Future<void> Function({
    required String caption,
    String? photoAsset,
    Uint8List? photoBytes,
    required String sceneTag,
  }) onDevelop;

  @override
  State<DarkroomCaptureOverlay> createState() => _DarkroomCaptureOverlayState();
}

class _DarkroomCaptureOverlayState extends State<DarkroomCaptureOverlay> {
  final TextEditingController _captionController = TextEditingController();
  final FocusNode _focusNode = FocusNode();
  final ImagePicker _picker = ImagePicker();

  int _selectedPreset = 0;
  Uint8List? _pickedBytes;
  bool _developPressed = false;

  @override
  void initState() {
    super.initState();
    _captionController.text = _filmPresets[0].sampleCaption;
  }

  @override
  void dispose() {
    _captionController.dispose();
    _focusNode.dispose();
    super.dispose();
  }

  Future<void> _pickRealPhoto(ImageSource source) async {
    try {
      final file = await _picker.pickImage(
        source: source,
        maxWidth: 1440,
        imageQuality: 86,
      );
      if (file == null) return;
      final bytes = await file.readAsBytes();
      if (!mounted) return;
      setState(() => _pickedBytes = bytes);
    } catch (_) {
      // Gracefully keep current darkroom plate if camera/gallery unavailable
    }
  }

  void _selectPreset(int idx) {
    TactileFeedbackService.instance.playDetentTick();
    setState(() {
      _selectedPreset = idx;
      _pickedBytes = null;
      _captionController.text = _filmPresets[idx].sampleCaption;
    });
  }

  void _applyInspiration(String text, {int? presetIndex}) {
    TactileFeedbackService.instance.playDetentTick();
    setState(() {
      if (presetIndex != null) {
        _selectedPreset = presetIndex;
        _pickedBytes = null;
      }
      _captionController.text = text;
    });
  }

  Future<void> _submit() async {
    if (widget.isScanning) return;
    final caption = _captionController.text.trim();
    if (caption.isEmpty) return;
    _focusNode.unfocus();
    TactileFeedbackService.instance.playShutterRelease();
    final preset = _filmPresets[_selectedPreset];
    await widget.onDevelop(
      caption: caption,
      photoAsset: _pickedBytes == null ? preset.asset : null,
      photoBytes: _pickedBytes,
      sceneTag: _pickedBytes == null ? preset.sceneTag : '',
    );
  }

  @override
  Widget build(BuildContext context) {
    final preset = _filmPresets[_selectedPreset];

    return BackdropFilter(
      filter: ImageFilter.blur(sigmaX: 24, sigmaY: 24),
      child: Container(
        color: const Color(0xE80B0A09),
        child: SafeArea(
          child: Stack(
            children: [
              SingleChildScrollView(
                padding: const EdgeInsets.fromLTRB(24, 14, 24, 42),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    // Minimalist top action row
                    Row(
                      children: [
                        GestureDetector(
                          onTap: widget.isScanning
                              ? null
                              : () {
                                  TactileFeedbackService.instance
                                      .playDetentTick();
                                  widget.onCancel();
                                },
                          child: Text(
                            '返回相册',
                            style: VestigeTokens.microMono.copyWith(
                              fontSize: 11,
                              color: VestigeTokens.softParchment,
                            ),
                          ),
                        ),
                        const Spacer(),
                        GestureDetector(
                          onTap: () {
                            TactileFeedbackService.instance.playGlassChime();
                            widget.onOpenApiConfig();
                          },
                          child: Container(
                            padding: const EdgeInsets.symmetric(
                              horizontal: 10,
                              vertical: 5,
                            ),
                            decoration: BoxDecoration(
                              borderRadius: BorderRadius.circular(16),
                              color: const Color(0x88171513),
                              border: Border.all(
                                color: widget.hasApiKey
                                    ? VestigeTokens.obsidianGlow
                                        .withValues(alpha: 0.55)
                                    : VestigeTokens.hairlineBrass,
                                width: 0.7,
                              ),
                            ),
                            child: Text(
                              widget.hasApiKey
                                  ? 'DECISION 2 · 在线'
                                  : '填写 API KEY',
                              style: VestigeTokens.microMono.copyWith(
                                fontSize: 9,
                                letterSpacing: 1.4,
                                color: widget.hasApiKey
                                    ? VestigeTokens.obsidianGlow
                                    : VestigeTokens.gildedGlow,
                              ),
                            ),
                          ),
                        ),
                      ],
                    ),
                    const SizedBox(height: 16),

                    // Frameless optical viewfinder with Leica corner framelines
                    AspectRatio(
                      aspectRatio: 4 / 3,
                      child: Container(
                        padding: const EdgeInsets.all(6),
                        decoration: BoxDecoration(
                          color: const Color(0xFF151311),
                          border: Border.all(
                            color: VestigeTokens.hairlineBrass,
                            width: 0.8,
                          ),
                        ),
                        child: Stack(
                          fit: StackFit.expand,
                          children: [
                            if (_pickedBytes != null)
                              Image.memory(_pickedBytes!, fit: BoxFit.cover)
                            else
                              Image.asset(preset.asset, fit: BoxFit.cover),
                            CustomPaint(painter: _ViewfinderReticlePainter()),
                            Positioned(
                              left: 12,
                              bottom: 12,
                              child: IgnorePointer(
                                child: Container(
                                  padding: const EdgeInsets.symmetric(
                                    horizontal: 7,
                                    vertical: 3,
                                  ),
                                  decoration: BoxDecoration(
                                    color: const Color(0x990D0B09),
                                    border: Border.all(
                                      color: VestigeTokens.ticketBorderDark,
                                      width: VestigeTokens.hairlineWidth,
                                    ),
                                  ),
                                  child: Text(
                                    _pickedBytes != null
                                        ? 'RAW · LIVE PLATE'
                                        : '35MM · ${preset.sceneTag.toUpperCase()}',
                                    style: VestigeTokens.ticketSerial.copyWith(
                                      fontSize: 8.2,
                                      color: VestigeTokens.archivalPaper
                                          .withValues(alpha: 0.78),
                                    ),
                                  ),
                                ),
                              ),
                            ),
                            Positioned(
                              right: 10,
                              bottom: 10,
                              child: Row(
                                children: [
                                  _MiniGlassChip(
                                    label: '相册选片',
                                    onTap: () {
                                      TactileFeedbackService.instance
                                          .playDetentTick();
                                      _pickRealPhoto(ImageSource.gallery);
                                    },
                                  ),
                                  const SizedBox(width: 8),
                                  _MiniGlassChip(
                                    label: '实时拍摄',
                                    onTap: () {
                                      TactileFeedbackService.instance
                                          .playShutterPress();
                                      _pickRealPhoto(ImageSource.camera);
                                    },
                                  ),
                                ],
                              ),
                            ),
                          ],
                        ),
                      ),
                    ),

                    const SizedBox(height: 12),

                    SizedBox(
                      height: 34,
                      child: ListView.separated(
                        scrollDirection: Axis.horizontal,
                        itemCount: _filmPresets.length,
                        separatorBuilder: (_, _) => const SizedBox(width: 8),
                        itemBuilder: (context, idx) {
                          final active =
                              _pickedBytes == null && _selectedPreset == idx;
                          return GestureDetector(
                            onTap: () => _selectPreset(idx),
                            child: Container(
                              padding: const EdgeInsets.symmetric(
                                horizontal: 12,
                                vertical: 7,
                              ),
                              decoration: BoxDecoration(
                                color: active
                                    ? const Color(0x30E2BD72)
                                    : const Color(0x55181614),
                                borderRadius: BorderRadius.circular(18),
                                border: Border.all(
                                  color: active
                                      ? VestigeTokens.gildedGlow
                                      : VestigeTokens.hairlineLight,
                                  width: 0.75,
                                ),
                              ),
                              child: Text(
                                _filmPresets[idx].label,
                                style: VestigeTokens.microMono.copyWith(
                                  fontSize: 10,
                                  letterSpacing: 1.4,
                                  color: active
                                      ? VestigeTokens.archivalPaper
                                      : VestigeTokens.mutedPewter,
                                ),
                              ),
                            ),
                          );
                        },
                      ),
                    ),

                    const SizedBox(height: 20),

                    Text(
                      '相纸手记',
                      style: VestigeTokens.microMono.copyWith(
                        letterSpacing: 2.6,
                        color: VestigeTokens.mutedPewter,
                      ),
                    ),
                    const SizedBox(height: 10),
                    Container(
                      padding: const EdgeInsets.all(16),
                      constraints: const BoxConstraints(minHeight: 100),
                      decoration: BoxDecoration(
                        color: const Color(0x88151311),
                        borderRadius: BorderRadius.circular(4),
                        border: Border.all(
                          color: VestigeTokens.hairlineLight,
                          width: 0.75,
                        ),
                      ),
                      child: EditableText(
                        controller: _captionController,
                        focusNode: _focusNode,
                        maxLines: 4,
                        minLines: 3,
                        style: VestigeTokens.poeticBody.copyWith(
                          color: VestigeTokens.archivalPaper,
                        ),
                        cursorColor: VestigeTokens.gildedGlow,
                        backgroundCursorColor: VestigeTokens.whisperAsh,
                      ),
                    ),

                    const SizedBox(height: 12),

                    // Curated quick test prompts across the 100 life experiences
                    Wrap(
                      spacing: 8,
                      runSpacing: 8,
                      children: [
                        _MiniGlassChip(
                          label: '第一次学会走路',
                          onTap: () => _applyInspiration(
                            '小家伙今天终于松开手，摇摇晃晃自己迈出了人生第一步！',
                            presetIndex: 3,
                          ),
                        ),
                        _MiniGlassChip(
                          label: '第一次坐飞机',
                          onTap: () => _applyInspiration(
                            '人生第一次坐飞机，在舷窗边看见机翼切开金色云海。',
                            presetIndex: 0,
                          ),
                        ),
                        _MiniGlassChip(
                          label: '第一次坐高铁',
                          onTap: () => _applyInspiration(
                            '第一次坐高铁出远门，三百公里时速把山川掠成流动的画卷。',
                            presetIndex: 2,
                          ),
                        ),
                        _MiniGlassChip(
                          label: '第一次吃雪糕',
                          onTap: () => _applyInspiration(
                            '炎热午后第一次吃雪糕，清甜的冰意瞬间化开在舌尖。',
                            presetIndex: 3,
                          ),
                        ),
                        _MiniGlassChip(
                          label: '第一次到故宫',
                          onTap: () => _applyInspiration(
                            '第一次走进故宫红墙，在午后日光里触摸六百年的石阶。',
                            presetIndex: 1,
                          ),
                        ),
                        _MiniGlassChip(
                          label: '寻常日常',
                          onTap: () => _applyInspiration(
                            '今天顺路买了半斤青提，把桌上的书重新理顺了。',
                            presetIndex: 3,
                          ),
                        ),
                        if (widget.hasEclipseDelta)
                          _MiniGlassChip(
                            label: '云控新印 · 环食天幕',
                            highlight: true,
                            onTap: () => _applyInspiration(
                              '亲眼目睹日环食金环挂在天穹中央，整个白昼瞬间安静下来。',
                              presetIndex: 0,
                            ),
                          ),
                      ],
                    ),

                    const SizedBox(height: 26),

                    SingleMotionBuilder(
                      value: (widget.isScanning || _developPressed) ? 0.96 : 1.0,
                      motion: VestigeTokens.tactilePress,
                      builder: (context, scale, child) =>
                          Transform.scale(scale: scale, child: child),
                      child: GestureDetector(
                        key: const Key('darkroom_develop_cta'),
                        onTapDown: (_) {
                          if (!widget.isScanning) {
                            setState(() => _developPressed = true);
                            TactileFeedbackService.instance.playShutterPress();
                          }
                        },
                        onTapUp: (_) {
                          setState(() => _developPressed = false);
                          _submit();
                        },
                        onTapCancel: () =>
                            setState(() => _developPressed = false),
                        child: Container(
                          height: 54,
                          alignment: Alignment.center,
                          decoration: BoxDecoration(
                            borderRadius: BorderRadius.circular(32),
                            gradient: const LinearGradient(
                              colors: [
                                Color(0xFF2B241C),
                                Color(0xFF1F1B16),
                              ],
                            ),
                            border: Border.all(
                              color: VestigeTokens.gildedGlow
                                  .withValues(alpha: 0.65),
                              width: 0.9,
                            ),
                            boxShadow: VestigeTokens.obsidianPlateShadow,
                          ),
                          child: Text(
                            widget.isScanning
                                ? 'Decision 2 共振判定中...'
                                : '显影并装订入册',
                            style: VestigeTokens.titleSerif.copyWith(
                              fontSize: 15,
                              letterSpacing: 4.0,
                              color: VestigeTokens.archivalPaper,
                            ),
                          ),
                        ),
                      ),
                    ),
                  ],
                ),
              ),

              // Decision Model Semantic Resonance Scanning Veil
              if (widget.isScanning)
                Positioned.fill(
                  child: Container(
                    color: const Color(0xCC0A0908),
                    alignment: Alignment.center,
                    child: Column(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        const RiveInteractiveStage(
                          kind: RiveStageKind.resonanceAstrolabe,
                          size: 164,
                          phase: 1,
                          rarity: RarityTier.gilded,
                        ),
                        const SizedBox(height: 28),
                        Text(
                          '正在暗房显影',
                          style: VestigeTokens.titleSerif.copyWith(
                            letterSpacing: 5,
                          ),
                        )
                            .animate(onPlay: (c) => c.repeat(reverse: true))
                            .fade(begin: 0.45, end: 1.0, duration: 950.ms),
                        const SizedBox(height: 10),
                        Text(
                          widget.hasApiKey
                              ? 'GEMINI DECISION 2 · SINGLE-PASS MULTIMODAL SCORING'
                              : 'LOCAL SEMANTIC ENGINE · RESONATING WITH ARCHIVE',
                          style: VestigeTokens.microMono.copyWith(
                            fontSize: 9.2,
                            letterSpacing: 1.8,
                            color: VestigeTokens.gildedGlow
                                .withValues(alpha: 0.82),
                          ),
                        ),
                      ],
                    ),
                  ).animate().fadeIn(duration: 300.ms),
                ),
            ],
          ),
        ),
      ),
    );
  }
}

class _MiniGlassChip extends StatefulWidget {
  const _MiniGlassChip({
    required this.label,
    required this.onTap,
    this.highlight = false,
  });

  final String label;
  final VoidCallback onTap;
  final bool highlight;

  @override
  State<_MiniGlassChip> createState() => _MiniGlassChipState();
}

class _MiniGlassChipState extends State<_MiniGlassChip> {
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
        value: _pressed ? 0.94 : 1.0,
        motion: VestigeTokens.tactilePress,
        builder: (context, scale, child) =>
            Transform.scale(scale: scale, child: child),
        child: Container(
          padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
          decoration: BoxDecoration(
            color: widget.highlight
                ? const Color(0x336DD5C9)
                : const Color(0xAA12100E),
            borderRadius: BorderRadius.circular(16),
            border: Border.all(
              color: widget.highlight
                  ? VestigeTokens.obsidianGlow.withValues(alpha: 0.75)
                  : VestigeTokens.ticketBorderDark,
              width: VestigeTokens.hairlineWidth,
            ),
          ),
          child: Text(
            widget.label,
            style: VestigeTokens.microMono.copyWith(
              fontSize: 9.5,
              letterSpacing: 0.9,
              color: widget.highlight
                  ? VestigeTokens.obsidianGlow
                  : VestigeTokens.softParchment,
            ),
          ),
        ),
      ),
    );
  }
}

class _ViewfinderReticlePainter extends CustomPainter {
  @override
  void paint(Canvas canvas, Size size) {
    final p = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = 0.8
      ..color = const Color(0x55EFE7D8);

    const len = 14.0;
    const inset = 12.0;

    canvas.drawPath(
      Path()
        ..moveTo(inset, inset + len)
        ..lineTo(inset, inset)
        ..lineTo(inset + len, inset)
        ..moveTo(size.width - inset - len, inset)
        ..lineTo(size.width - inset, inset)
        ..lineTo(size.width - inset, inset + len)
        ..moveTo(inset, size.height - inset - len)
        ..lineTo(inset, size.height - inset)
        ..lineTo(inset + len, size.height - inset)
        ..moveTo(size.width - inset - len, size.height - inset)
        ..lineTo(size.width - inset, size.height - inset)
        ..lineTo(size.width - inset, size.height - inset - len),
      p,
    );

    final c = size.center(Offset.zero);
    p.color = const Color(0x35EFE7D8);
    canvas.drawLine(c - const Offset(8, 0), c + const Offset(8, 0), p);
    canvas.drawLine(c - const Offset(0, 8), c + const Offset(0, 8), p);
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}
