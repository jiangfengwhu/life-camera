import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:image_picker/image_picker.dart';
import 'package:motor/motor.dart';

import '../theme/vestige_tokens.dart';
import '../widgets/atmosphere_canvas.dart';

class _FilmSample {
  const _FilmSample({
    required this.title,
    required this.asset,
    required this.sceneTag,
    required this.defaultLocation,
  });

  final String title;
  final String asset;
  final String sceneTag;
  final String defaultLocation;
}

const List<_FilmSample> _kFilmSamples = [
  _FilmSample(
    title: '山巅破晓',
    asset: 'assets/samples/sample_mountain_dawn.png',
    sceneTag: 'mountain_dawn',
    defaultLocation: '云海东麓',
  ),
  _FilmSample(
    title: '橘子海岸',
    asset: 'assets/samples/sample_sea_sunset.png',
    sceneTag: 'sea_sunset',
    defaultLocation: '东岸灯塔',
  ),
  _FilmSample(
    title: '雨窗咖啡',
    asset: 'assets/samples/sample_rain_cafe.png',
    sceneTag: 'rain_cafe',
    defaultLocation: '旧街南窗',
  ),
  _FilmSample(
    title: '夜行列车',
    asset: 'assets/samples/sample_night_train.png',
    sceneTag: 'night_train',
    defaultLocation: '旧线北站',
  ),
];

/// 「暗房显影 · Darkroom Capture」
/// Leica / Halide inspired obsidian darkroom overlay for selecting real photos
/// (gallery / camera) or curated film samples, composing a poetic note, and
/// developing the memory through Gemini Decision 2 / local engine.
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
    required String locationLabel,
  }) onDevelop;

  @override
  State<DarkroomCaptureOverlay> createState() => _DarkroomCaptureOverlayState();
}

class _DarkroomCaptureOverlayState extends State<DarkroomCaptureOverlay>
    with SingleTickerProviderStateMixin {
  final TextEditingController _noteController = TextEditingController();
  final FocusNode _noteFocus = FocusNode();
  final ImagePicker _picker = ImagePicker();
  late final AnimationController _scanWaveController;

  int _selectedSampleIndex = 0;
  Uint8List? _pickedBytes;
  String _selectedLocation = '';
  bool _shutterPressed = false;

  @override
  void initState() {
    super.initState();
    _selectedLocation = _kFilmSamples.first.defaultLocation;
    _scanWaveController = AnimationController(
      vsync: this,
      duration: const Duration(milliseconds: 1700),
    )..repeat();
  }

  @override
  void dispose() {
    _scanWaveController.dispose();
    _noteController.dispose();
    _noteFocus.dispose();
    super.dispose();
  }

  Future<void> _pickPhoto(ImageSource source) async {
    if (widget.isScanning) return;
    HapticFeedback.selectionClick();
    try {
      final file = await _picker.pickImage(
        source: source,
        maxWidth: 1600,
        imageQuality: 88,
      );
      if (file == null || !mounted) return;
      final bytes = await file.readAsBytes();
      if (!mounted) return;
      setState(() => _pickedBytes = bytes);
    } catch (_) {
      // Gracefully ignore unavailable camera/gallery in simulators or tests
    }
  }

  void _applyPromptChip(String text, {String? location}) {
    HapticFeedback.selectionClick();
    setState(() {
      _noteController.text = text;
      _noteController.selection = TextSelection.collapsed(offset: text.length);
      if (location != null) {
        _selectedLocation = location;
      }
    });
  }

  Future<void> _submit() async {
    if (widget.isScanning) return;
    final caption = _noteController.text.trim();
    if (caption.isEmpty) {
      _noteFocus.requestFocus();
      HapticFeedback.lightImpact();
      return;
    }
    _noteFocus.unfocus();
    HapticFeedback.mediumImpact();

    final sample = _kFilmSamples[_selectedSampleIndex];
    final now = DateTime.now();
    final hh = now.hour.toString().padLeft(2, '0');
    final mm = now.minute.toString().padLeft(2, '0');
    final loc = _selectedLocation.isNotEmpty
        ? '$_selectedLocation · $hh:$mm'
        : '此刻坐标 · $hh:$mm';

    await widget.onDevelop(
      caption: caption,
      photoAsset: _pickedBytes == null ? sample.asset : null,
      photoBytes: _pickedBytes,
      sceneTag: _pickedBytes == null ? sample.sceneTag : '',
      locationLabel: loc,
    );
  }

  @override
  Widget build(BuildContext context) {
    final topInset = MediaQuery.paddingOf(context).top;
    final bottomInset = MediaQuery.paddingOf(context).bottom;
    final keyboardInset = MediaQuery.viewInsetsOf(context).bottom;
    final sample = _kFilmSamples[_selectedSampleIndex];

    final quickTags = <(String, String, String)>[
      ('第一次坐飞机', '人生第一次坐飞机，看着机翼外的云海心里满是辽阔与悸动。', '万米云端'),
      ('第一次到故宫', '第一次走入故宫红墙之下，六百年日光静静落在檐角。', '午门红墙'),
      ('山巅看日出', '凌晨攀上山巅，看着第一缕金色破晓点亮整片云海。', '云海东麓'),
      ('夏日雪糕', '盛夏午后第一次吃雪糕，甜筒在晚风里轻轻化开。', '梧桐巷口'),
      if (widget.hasEclipseDelta)
        ('环食天幕', '亲眼看见罕见日环食，一枚燃烧的金环高悬苍穹。', '观星台'),
    ];

    return Stack(
      fit: StackFit.expand,
      children: [
        AtmosphereCanvas(
          accentRgb: widget.isScanning
              ? VestigeTokens.ambientAccentScan
              : VestigeTokens.ambientAccentDarkroom,
          isScanning: widget.isScanning,
        ),

        Column(
          children: [
            // Top Darkroom Bar: Close + Engine Status Capsule
            Padding(
              padding: EdgeInsets.fromLTRB(20, topInset + 14, 20, 10),
              child: Row(
                children: [
                  GestureDetector(
                    key: const Key('darkroom_close_btn'),
                    onTap: widget.isScanning
                        ? null
                        : () {
                            HapticFeedback.selectionClick();
                            widget.onCancel();
                          },
                    child: Container(
                      padding: const EdgeInsets.symmetric(
                        horizontal: 13,
                        vertical: 7,
                      ),
                      decoration: BoxDecoration(
                        color: VestigeTokens.velvetStage,
                        borderRadius: BorderRadius.circular(18),
                        border: Border.all(
                          color: VestigeTokens.hairlineLight,
                          width: 0.85,
                        ),
                      ),
                      child: Text(
                        '退出暗房',
                        style: VestigeTokens.darkMicroLabel.copyWith(
                          fontSize: 11,
                          color: VestigeTokens.ivoryText,
                        ),
                      ),
                    ),
                  ),
                  const Spacer(),
                  GestureDetector(
                    key: const Key('darkroom_engine_capsule'),
                    onTap: widget.isScanning
                        ? null
                        : () {
                            HapticFeedback.selectionClick();
                            widget.onOpenApiConfig();
                          },
                    child: Container(
                      padding: const EdgeInsets.symmetric(
                        horizontal: 12,
                        vertical: 7,
                      ),
                      decoration: BoxDecoration(
                        color: VestigeTokens.velvetStage.withValues(alpha: 0.9),
                        borderRadius: BorderRadius.circular(18),
                        border: Border.all(
                          color: widget.hasApiKey
                              ? VestigeTokens.emeraldLive.withValues(alpha: 0.5)
                              : VestigeTokens.hairlineGold,
                          width: 0.85,
                        ),
                      ),
                      child: Row(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          Container(
                            width: 6.5,
                            height: 6.5,
                            decoration: BoxDecoration(
                              shape: BoxShape.circle,
                              color: widget.hasApiKey
                                  ? VestigeTokens.emeraldLive
                                  : VestigeTokens.shimmerGold,
                            ),
                          ),
                          const SizedBox(width: 7),
                          Text(
                            widget.hasApiKey ? 'Gemini Decision 2' : '本地决策引擎',
                            style: VestigeTokens.darkArchivalMeta.copyWith(
                              fontSize: 10,
                              letterSpacing: 1.0,
                              color: VestigeTokens.ivoryText,
                            ),
                          ),
                        ],
                      ),
                    ),
                  ),
                ],
              ),
            ),

            // Main Scrollable Darkroom Bench
            Expanded(
              child: SingleChildScrollView(
                physics: const BouncingScrollPhysics(),
                padding: EdgeInsets.fromLTRB(
                  20,
                  6,
                  20,
                  keyboardInset > 0 ? 16 : 20,
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    // Leica Rangefinder Viewfinder Frame
                    Container(
                      decoration: BoxDecoration(
                        color: VestigeTokens.velvetStage,
                        borderRadius: BorderRadius.circular(8),
                        border: Border.all(
                          color: VestigeTokens.hairlineGold,
                          width: 0.9,
                        ),
                        boxShadow: const [
                          BoxShadow(
                            color: Color(0x66000000),
                            blurRadius: 24,
                            offset: Offset(0, 12),
                          ),
                        ],
                      ),
                      padding: const EdgeInsets.all(10),
                      child: Column(
                        children: [
                          ClipRRect(
                            borderRadius: BorderRadius.circular(4),
                            child: AspectRatio(
                              aspectRatio: 4 / 3,
                              child: Stack(
                                fit: StackFit.expand,
                                children: [
                                  _pickedBytes != null
                                      ? Image.memory(
                                          _pickedBytes!,
                                          fit: BoxFit.cover,
                                        )
                                      : Image.asset(
                                          sample.asset,
                                          fit: BoxFit.cover,
                                        ),

                                  // Rangefinder subtle corner brackets
                                  IgnorePointer(
                                    child: CustomPaint(
                                      painter: _ViewfinderReticlePainter(),
                                    ),
                                  ),

                                  // Silver-halide developing light-wave animation while scanning
                                  if (widget.isScanning)
                                    AnimatedBuilder(
                                      animation: _scanWaveController,
                                      builder: (context, _) {
                                        final v = _scanWaveController.value;
                                        return Container(
                                          decoration: BoxDecoration(
                                            gradient: LinearGradient(
                                              begin: Alignment(0, -1.5 + v * 3.0),
                                              end: Alignment(0, -0.7 + v * 3.0),
                                              colors: [
                                                const Color(0x00D4AF6A),
                                                VestigeTokens.shimmerGold
                                                    .withValues(alpha: 0.34),
                                                const Color(0x00D4AF6A),
                                              ],
                                            ),
                                          ),
                                          child: Center(
                                            child: Container(
                                              padding:
                                                  const EdgeInsets.symmetric(
                                                horizontal: 16,
                                                vertical: 8,
                                              ),
                                              decoration: BoxDecoration(
                                                color: const Color(0xCC0B0B0D),
                                                borderRadius:
                                                    BorderRadius.circular(20),
                                                border: Border.all(
                                                  color: VestigeTokens
                                                      .hairlineGold,
                                                  width: 0.85,
                                                ),
                                              ),
                                              child: Text(
                                                '银盐显影中 · 正在感应人生印记…',
                                                style: VestigeTokens
                                                    .darkMicroLabel
                                                    .copyWith(
                                                  color:
                                                      VestigeTokens.shimmerGold,
                                                  letterSpacing: 1.6,
                                                ),
                                              ),
                                            ),
                                          ),
                                        );
                                      },
                                    ),
                                ],
                              ),
                            ),
                          ),
                          const SizedBox(height: 10),
                          // Exposure telemetry + Gallery / Camera triggers
                          Row(
                            children: [
                              const Expanded(
                                child: Text(
                                  '35MM · ISO 400 · f/2.0',
                                  style: VestigeTokens.darkArchivalMeta,
                                ),
                              ),
                              _DarkroomMiniAction(
                                label: '相册',
                                onTap: () => _pickPhoto(ImageSource.gallery),
                              ),
                              const SizedBox(width: 8),
                              _DarkroomMiniAction(
                                label: '拍摄',
                                onTap: () => _pickPhoto(ImageSource.camera),
                              ),
                            ],
                          ),
                        ],
                      ),
                    ),

                    const SizedBox(height: 14),

                    // Curated Film Sample Strip
                    SizedBox(
                      height: 54,
                      child: ListView.separated(
                        scrollDirection: Axis.horizontal,
                        itemCount: _kFilmSamples.length,
                        separatorBuilder: (_, _) => const SizedBox(width: 10),
                        itemBuilder: (context, idx) {
                          final item = _kFilmSamples[idx];
                          final isSelected = _pickedBytes == null &&
                              _selectedSampleIndex == idx;
                          return GestureDetector(
                            onTap: widget.isScanning
                                ? null
                                : () {
                                    HapticFeedback.selectionClick();
                                    setState(() {
                                      _pickedBytes = null;
                                      _selectedSampleIndex = idx;
                                      _selectedLocation = item.defaultLocation;
                                    });
                                  },
                            child: Container(
                              padding: const EdgeInsets.all(4),
                              decoration: BoxDecoration(
                                color: VestigeTokens.velvetStage,
                                borderRadius: BorderRadius.circular(8),
                                border: Border.all(
                                  color: isSelected
                                      ? VestigeTokens.shimmerGold
                                      : VestigeTokens.hairlineLight,
                                  width: isSelected ? 1.1 : 0.75,
                                ),
                              ),
                              child: Row(
                                mainAxisSize: MainAxisSize.min,
                                children: [
                                  ClipRRect(
                                    borderRadius: BorderRadius.circular(4),
                                    child: Image.asset(
                                      item.asset,
                                      width: 44,
                                      height: 44,
                                      fit: BoxFit.cover,
                                    ),
                                  ),
                                  const SizedBox(width: 8),
                                  Padding(
                                    padding: const EdgeInsets.only(right: 6),
                                    child: Text(
                                      item.title,
                                      style:
                                          VestigeTokens.darkMicroLabel.copyWith(
                                        fontSize: 11,
                                        color: isSelected
                                            ? VestigeTokens.shimmerGold
                                            : VestigeTokens.parchmentMuted,
                                      ),
                                    ),
                                  ),
                                ],
                              ),
                            ),
                          );
                        },
                      ),
                    ),

                    const SizedBox(height: 16),

                    // Darkroom Handwritten Note Input Card
                    Container(
                      padding: const EdgeInsets.fromLTRB(16, 14, 16, 14),
                      decoration: BoxDecoration(
                        color: VestigeTokens.frostedSurface
                            .withValues(alpha: 0.92),
                        borderRadius: BorderRadius.circular(10),
                        border: Border.all(
                          color: VestigeTokens.hairlineLight,
                          width: 0.85,
                        ),
                      ),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Row(
                            children: [
                              Text(
                                '暗房手记',
                                style: VestigeTokens.darkMicroLabel.copyWith(
                                  color: VestigeTokens.shimmerGold,
                                  letterSpacing: 2.0,
                                ),
                              ),
                              const Spacer(),
                              Text(
                                _selectedLocation.isNotEmpty
                                    ? _selectedLocation
                                    : '此刻坐标',
                                style: VestigeTokens.darkArchivalMeta.copyWith(
                                  fontSize: 9.5,
                                ),
                              ),
                            ],
                          ),
                          const SizedBox(height: 10),
                          Stack(
                            children: [
                              if (_noteController.text.isEmpty)
                                IgnorePointer(
                                  child: Text(
                                    '记下这一帧里的光影、气味与心绪…',
                                    style:
                                        VestigeTokens.darkPoeticBody.copyWith(
                                      color: VestigeTokens.ashLabel,
                                    ),
                                  ),
                                ),
                              EditableText(
                                key: const Key('darkroom_note_input'),
                                controller: _noteController,
                                focusNode: _noteFocus,
                                style: VestigeTokens.darkPoeticBody.copyWith(
                                  color: VestigeTokens.ivoryText,
                                ),
                                cursorColor: VestigeTokens.shimmerGold,
                                backgroundCursorColor:
                                    VestigeTokens.velvetStage,
                                maxLines: 4,
                                minLines: 3,
                                readOnly: widget.isScanning,
                                onChanged: (_) => setState(() {}),
                              ),
                            ],
                          ),
                        ],
                      ),
                    ),

                    const SizedBox(height: 12),

                    // Location / Atmosphere Quick-Tag Chips
                    Wrap(
                      spacing: 8,
                      runSpacing: 8,
                      children: [
                        for (final tag in quickTags)
                          GestureDetector(
                            onTap: widget.isScanning
                                ? null
                                : () => _applyPromptChip(
                                      tag.$2,
                                      location: tag.$3,
                                    ),
                            child: Container(
                              padding: const EdgeInsets.symmetric(
                                horizontal: 11,
                                vertical: 6,
                              ),
                              decoration: BoxDecoration(
                                color: VestigeTokens.velvetStage,
                                borderRadius: BorderRadius.circular(16),
                                border: Border.all(
                                  color: VestigeTokens.hairlineLight,
                                  width: 0.75,
                                ),
                              ),
                              child: Text(
                                tag.$1,
                                style: VestigeTokens.darkMicroLabel.copyWith(
                                  fontSize: 10.5,
                                  color: VestigeTokens.parchmentMuted,
                                ),
                              ),
                            ),
                          ),
                      ],
                    ),
                  ],
                ),
              ),
            ),

            // Bottom Prominent Shutter Trigger Bar: 「显影入册」
            Padding(
              padding: EdgeInsets.fromLTRB(
                20,
                10,
                20,
                (keyboardInset > 0 ? keyboardInset : bottomInset) + 16,
              ),
              child: GestureDetector(
                key: const Key('darkroom_develop_btn'),
                onTapDown: (_) {
                  if (!widget.isScanning) {
                    setState(() => _shutterPressed = true);
                  }
                },
                onTapUp: (_) {
                  setState(() => _shutterPressed = false);
                  unawaited(_submit());
                },
                onTapCancel: () => setState(() => _shutterPressed = false),
                child: SingleMotionBuilder(
                  value: _shutterPressed ? 0.96 : 1.0,
                  motion: VestigeTokens.shutterPress,
                  builder: (context, scale, child) =>
                      Transform.scale(scale: scale, child: child),
                  child: Container(
                    height: 54,
                    decoration: BoxDecoration(
                      borderRadius: BorderRadius.circular(28),
                      gradient: LinearGradient(
                        colors: widget.isScanning
                            ? const [Color(0xFF3A352C), Color(0xFF282520)]
                            : const [Color(0xFFD9B875), Color(0xFFB89352)],
                      ),
                      boxShadow: [
                        if (!widget.isScanning)
                          BoxShadow(
                            color: VestigeTokens.shimmerGold
                                .withValues(alpha: 0.28),
                            blurRadius: 18,
                            offset: const Offset(0, 6),
                          ),
                      ],
                    ),
                    child: Center(
                      child: Text(
                        widget.isScanning ? '正在银盐显影…' : '显影入册',
                        style: VestigeTokens.galleryBrand.copyWith(
                          fontSize: 15,
                          letterSpacing: 4.0,
                          color: widget.isScanning
                              ? VestigeTokens.shimmerGold
                              : VestigeTokens.obsidianVoid,
                        ),
                      ),
                    ),
                  ),
                ),
              ),
            ),
          ],
        ),
      ],
    );
  }
}

class _DarkroomMiniAction extends StatelessWidget {
  const _DarkroomMiniAction({
    required this.label,
    required this.onTap,
  });

  final String label;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      onTap: onTap,
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 5),
        decoration: BoxDecoration(
          color: VestigeTokens.frostedSurface,
          borderRadius: BorderRadius.circular(14),
          border: Border.all(
            color: VestigeTokens.hairlineGold,
            width: 0.75,
          ),
        ),
        child: Text(
          label,
          style: VestigeTokens.darkMicroLabel.copyWith(
            fontSize: 10.5,
            color: VestigeTokens.shimmerGold,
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
      ..color = const Color(0x66F2EDE4)
      ..strokeWidth = 1.1
      ..style = PaintingStyle.stroke;

    const m = 12.0;
    const len = 14.0;
    // Top-left
    canvas.drawLine(const Offset(m, m), const Offset(m + len, m), p);
    canvas.drawLine(const Offset(m, m), const Offset(m, m + len), p);
    // Top-right
    canvas.drawLine(
      Offset(size.width - m, m),
      Offset(size.width - m - len, m),
      p,
    );
    canvas.drawLine(
      Offset(size.width - m, m),
      Offset(size.width - m, m + len),
      p,
    );
    // Bottom-left
    canvas.drawLine(
      Offset(m, size.height - m),
      Offset(m + len, size.height - m),
      p,
    );
    canvas.drawLine(
      Offset(m, size.height - m),
      Offset(m, size.height - m - len),
      p,
    );
    // Bottom-right
    canvas.drawLine(
      Offset(size.width - m, size.height - m),
      Offset(size.width - m - len, size.height - m),
      p,
    );
    canvas.drawLine(
      Offset(size.width - m, size.height - m),
      Offset(size.width - m, size.height - m - len),
      p,
    );
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}
