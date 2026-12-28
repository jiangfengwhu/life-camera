import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:image_picker/image_picker.dart';
import 'package:motor/motor.dart';

import '../theme/vestige_tokens.dart';
import '../widgets/atmosphere_canvas.dart';

class _FilmSample {
  const _FilmSample({
    required this.frameCode,
    required this.title,
    required this.asset,
    required this.sceneTag,
    required this.defaultLocation,
  });

  final String frameCode;
  final String title;
  final String asset;
  final String sceneTag;
  final String defaultLocation;
}

const List<_FilmSample> _kFilmSamples = [
  _FilmSample(
    frameCode: '01A',
    title: '山巅破晓',
    asset: 'assets/samples/sample_mountain_dawn.png',
    sceneTag: 'mountain_dawn',
    defaultLocation: '云海东麓',
  ),
  _FilmSample(
    frameCode: '02A',
    title: '橘子海岸',
    asset: 'assets/samples/sample_sea_sunset.png',
    sceneTag: 'sea_sunset',
    defaultLocation: '东岸灯塔',
  ),
  _FilmSample(
    frameCode: '03A',
    title: '雨窗咖啡',
    asset: 'assets/samples/sample_rain_cafe.png',
    sceneTag: 'rain_cafe',
    defaultLocation: '旧街南窗',
  ),
  _FilmSample(
    frameCode: '04A',
    title: '夜行列车',
    asset: 'assets/samples/sample_night_train.png',
    sceneTag: 'night_train',
    defaultLocation: '旧线北站',
  ),
];

/// 「暗房显影 · Darkroom Capture」
/// Leica Rangefinder optical viewfinder & 35mm film darkroom bench:
///   - Frameless top bar
///   - Enlarged de-framed optical viewfinder with brass rangefinder framelines,
///     luminous center crosshair, amber safelight vignette & integrated
///     `35MM · ISO 400 · 相册 / 拍摄` parameter bar
///   - 35mm perforated film negative contact strip (`01A / 02A / 03A / 04A`)
///   - Frameless darkroom light-table handwritten note area & slash-separated
///     inspiration prompts
///   - Sculptural brass mechanical shutter release bar + silver-halide liquid
///     developing wave synchronized with `atmosphere_veil.frag` (`uScanIntensity`)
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
            // Frameless Top Darkroom Bar
            Padding(
              padding: EdgeInsets.fromLTRB(22, topInset + 14, 22, 10),
              child: Row(
                children: [
                  GestureDetector(
                    key: const Key('darkroom_close_btn'),
                    behavior: HitTestBehavior.opaque,
                    onTap: widget.isScanning
                        ? null
                        : () {
                            HapticFeedback.selectionClick();
                            widget.onCancel();
                          },
                    child: Padding(
                      padding: const EdgeInsets.symmetric(
                        horizontal: 2,
                        vertical: 6,
                      ),
                      child: Text(
                        '退出暗房',
                        style: VestigeTokens.darkMicroLabel.copyWith(
                          fontSize: 11.5,
                          letterSpacing: 2.0,
                          color: VestigeTokens.ivoryText.withValues(alpha: 0.85),
                        ),
                      ),
                    ),
                  ),
                  const Spacer(),
                  GestureDetector(
                    key: const Key('darkroom_engine_capsule'),
                    behavior: HitTestBehavior.opaque,
                    onTap: widget.isScanning
                        ? null
                        : () {
                            HapticFeedback.selectionClick();
                            widget.onOpenApiConfig();
                          },
                    child: Padding(
                      padding: const EdgeInsets.symmetric(
                        horizontal: 2,
                        vertical: 6,
                      ),
                      child: Row(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          Container(
                            width: 6,
                            height: 6,
                            decoration: BoxDecoration(
                              shape: BoxShape.circle,
                              color: widget.hasApiKey
                                  ? VestigeTokens.emeraldLive
                                  : VestigeTokens.shimmerGold,
                              boxShadow: [
                                BoxShadow(
                                  color: (widget.hasApiKey
                                          ? VestigeTokens.emeraldLive
                                          : VestigeTokens.shimmerGold)
                                      .withValues(alpha: 0.55),
                                  blurRadius: 6,
                                ),
                              ],
                            ),
                          ),
                          const SizedBox(width: 8),
                          Text(
                            widget.hasApiKey ? 'Gemini Decision 2' : '本地决策引擎',
                            style: VestigeTokens.darkArchivalMeta.copyWith(
                              fontSize: 10,
                              letterSpacing: 1.2,
                              color: VestigeTokens.parchmentMuted,
                            ),
                          ),
                        ],
                      ),
                    ),
                  ),
                ],
              ),
            ),

            // Main Scrollable Darkroom Optical Bench
            Expanded(
              child: SingleChildScrollView(
                physics: const BouncingScrollPhysics(),
                padding: EdgeInsets.fromLTRB(
                  0,
                  4,
                  0,
                  keyboardInset > 0 ? 16 : 20,
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    // Immersive De-framed Leica Rangefinder Optical Viewfinder
                    Padding(
                      padding: const EdgeInsets.symmetric(horizontal: 12),
                      child: AspectRatio(
                        aspectRatio: 4 / 3,
                        child: Stack(
                          fit: StackFit.expand,
                          children: [
                            // Optical photograph aperture
                            _pickedBytes != null
                                ? Image.memory(
                                    _pickedBytes!,
                                    fit: BoxFit.cover,
                                  )
                                : Image.asset(
                                    sample.asset,
                                    fit: BoxFit.cover,
                                  ),

                            // Subtle amber darkroom safelight vignette + grain wash
                            IgnorePointer(
                              child: DecoratedBox(
                                decoration: BoxDecoration(
                                  gradient: RadialGradient(
                                    center: Alignment.center,
                                    radius: 0.92,
                                    colors: [
                                      const Color(0x00000000),
                                      const Color(0x18B87D3B),
                                      const Color(0x8A0B0B0D),
                                    ],
                                    stops: const [0.45, 0.80, 1.0],
                                  ),
                                ),
                              ),
                            ),

                            // Brass Leica Rangefinder Framelines + Center Focus Crosshair
                            IgnorePointer(
                              child: CustomPaint(
                                painter: _RangefinderOpticsPainter(),
                              ),
                            ),

                            // Full-screen silver-halide liquid developing light-wave
                            if (widget.isScanning)
                              AnimatedBuilder(
                                animation: _scanWaveController,
                                builder: (context, _) {
                                  final v = _scanWaveController.value;
                                  return Container(
                                    decoration: BoxDecoration(
                                      gradient: LinearGradient(
                                        begin: Alignment(0, -1.6 + v * 3.2),
                                        end: Alignment(0, -0.5 + v * 3.2),
                                        colors: [
                                          const Color(0x00D4AF6A),
                                          VestigeTokens.shimmerGold
                                              .withValues(alpha: 0.42),
                                          const Color(0x22F2EDE4),
                                          const Color(0x00D4AF6A),
                                        ],
                                      ),
                                    ),
                                    child: Center(
                                      child: Text(
                                        '银盐显影中 · 正在感应人生印记…',
                                        style: VestigeTokens.darkMicroLabel
                                            .copyWith(
                                          fontSize: 11.5,
                                          color: VestigeTokens.shimmerGold,
                                          letterSpacing: 2.2,
                                          shadows: const [
                                            Shadow(
                                              color: Color(0xCC0B0B0D),
                                              blurRadius: 12,
                                            ),
                                          ],
                                        ),
                                      ),
                                    ),
                                  );
                                },
                              ),

                            // Integrated Bottom Optical Parameter Dial Strip
                            Positioned(
                              left: 0,
                              right: 0,
                              bottom: 0,
                              child: Container(
                                decoration: const BoxDecoration(
                                  gradient: LinearGradient(
                                    begin: Alignment.topCenter,
                                    end: Alignment.bottomCenter,
                                    colors: [
                                      Color(0x000B0B0D),
                                      Color(0xC80B0B0D),
                                    ],
                                  ),
                                ),
                                padding: const EdgeInsets.fromLTRB(
                                  14,
                                  18,
                                  14,
                                  10,
                                ),
                                child: Row(
                                  children: [
                                    Text(
                                      '35MM · ISO 400',
                                      style: VestigeTokens.darkArchivalMeta
                                          .copyWith(
                                        fontSize: 9.5,
                                        letterSpacing: 1.8,
                                        color: VestigeTokens.parchmentMuted
                                            .withValues(alpha: 0.82),
                                      ),
                                    ),
                                    const Spacer(),
                                    GestureDetector(
                                      behavior: HitTestBehavior.opaque,
                                      onTap: () =>
                                          _pickPhoto(ImageSource.gallery),
                                      child: Padding(
                                        padding: const EdgeInsets.symmetric(
                                          horizontal: 6,
                                          vertical: 2,
                                        ),
                                        child: Text(
                                          '相册',
                                          style: VestigeTokens.darkMicroLabel
                                              .copyWith(
                                            fontSize: 11,
                                            letterSpacing: 1.8,
                                            color: VestigeTokens.shimmerGold,
                                          ),
                                        ),
                                      ),
                                    ),
                                    Text(
                                      ' / ',
                                      style: VestigeTokens.darkArchivalMeta
                                          .copyWith(
                                        fontSize: 10,
                                        color: VestigeTokens.ashLabel,
                                      ),
                                    ),
                                    GestureDetector(
                                      behavior: HitTestBehavior.opaque,
                                      onTap: () =>
                                          _pickPhoto(ImageSource.camera),
                                      child: Padding(
                                        padding: const EdgeInsets.symmetric(
                                          horizontal: 6,
                                          vertical: 2,
                                        ),
                                        child: Text(
                                          '拍摄',
                                          style: VestigeTokens.darkMicroLabel
                                              .copyWith(
                                            fontSize: 11,
                                            letterSpacing: 1.8,
                                            color: VestigeTokens.shimmerGold,
                                          ),
                                        ),
                                      ),
                                    ),
                                  ],
                                ),
                              ),
                            ),
                          ],
                        ),
                      ),
                    ),

                    const SizedBox(height: 16),

                    // 35mm Perforated Film Negative Contact Strip (01A / 02A / 03A / 04A)
                    _FilmContactStrip(
                      samples: _kFilmSamples,
                      selectedIndex:
                          _pickedBytes == null ? _selectedSampleIndex : -1,
                      isScanning: widget.isScanning,
                      onSelect: (idx) {
                        HapticFeedback.selectionClick();
                        setState(() {
                          _pickedBytes = null;
                          _selectedSampleIndex = idx;
                          _selectedLocation =
                              _kFilmSamples[idx].defaultLocation;
                        });
                      },
                    ),

                    const SizedBox(height: 22),

                    // Frameless Darkroom Light-Table Handwritten Note Area
                    Padding(
                      padding: const EdgeInsets.symmetric(horizontal: 24),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Row(
                            children: [
                              Container(
                                width: 14,
                                height: 0.85,
                                color: VestigeTokens.shimmerGold,
                              ),
                              const SizedBox(width: 8),
                              Text(
                                '暗房手记',
                                style: VestigeTokens.darkMicroLabel.copyWith(
                                  fontSize: 11,
                                  color: VestigeTokens.shimmerGold,
                                  letterSpacing: 2.2,
                                ),
                              ),
                              const Spacer(),
                              Text(
                                _selectedLocation.isNotEmpty
                                    ? _selectedLocation
                                    : '此刻坐标',
                                style: VestigeTokens.darkArchivalMeta.copyWith(
                                  fontSize: 9.5,
                                  letterSpacing: 1.6,
                                  color: VestigeTokens.ashLabel,
                                ),
                              ),
                            ],
                          ),
                          const SizedBox(height: 12),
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
                                    VestigeTokens.obsidianVoid,
                                maxLines: 4,
                                minLines: 2,
                                readOnly: widget.isScanning,
                                onChanged: (_) => setState(() {}),
                              ),
                            ],
                          ),
                          const SizedBox(height: 10),
                          // Ultra-thin hairline bottom rule
                          Container(
                            height: 0.75,
                            color: _noteFocus.hasFocus
                                ? VestigeTokens.shimmerGold
                                    .withValues(alpha: 0.75)
                                : VestigeTokens.hairlineLight,
                          ),
                          const SizedBox(height: 14),

                          // Minimalist Slash-Separated Atmosphere Inspiration Words
                          Wrap(
                            spacing: 6,
                            runSpacing: 8,
                            crossAxisAlignment: WrapCrossAlignment.center,
                            children: [
                              for (int i = 0; i < quickTags.length; i++) ...[
                                GestureDetector(
                                  behavior: HitTestBehavior.opaque,
                                  onTap: widget.isScanning
                                      ? null
                                      : () => _applyPromptChip(
                                            quickTags[i].$2,
                                            location: quickTags[i].$3,
                                          ),
                                  child: Padding(
                                    padding: const EdgeInsets.symmetric(
                                      vertical: 3,
                                    ),
                                    child: Text(
                                      quickTags[i].$1,
                                      style: VestigeTokens.darkMicroLabel
                                          .copyWith(
                                        fontSize: 11,
                                        letterSpacing: 1.2,
                                        color: VestigeTokens.parchmentMuted
                                            .withValues(alpha: 0.86),
                                      ),
                                    ),
                                  ),
                                ),
                                if (i < quickTags.length - 1)
                                  Text(
                                    '/',
                                    style: VestigeTokens.darkArchivalMeta
                                        .copyWith(
                                      fontSize: 10,
                                      color: VestigeTokens.ashLabel
                                          .withValues(alpha: 0.55),
                                    ),
                                  ),
                              ],
                            ],
                          ),
                        ],
                      ),
                    ),
                  ],
                ),
              ),
            ),

            // Bottom Sculptural Brass Shutter Release Bar / Dial
            Padding(
              padding: EdgeInsets.fromLTRB(
                24,
                8,
                24,
                (keyboardInset > 0 ? keyboardInset : bottomInset) + 16,
              ),
              child: GestureDetector(
                key: const Key('darkroom_develop_btn'),
                behavior: HitTestBehavior.opaque,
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
                  value: _shutterPressed ? 0.94 : 1.0,
                  motion: VestigeTokens.shutterPress,
                  builder: (context, scale, child) =>
                      Transform.scale(scale: scale, child: child),
                  child: Column(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      // Hairline optical rail flanking the sculptural shutter dial
                      Row(
                        children: [
                          Expanded(
                            child: Container(
                              height: 0.75,
                              decoration: BoxDecoration(
                                gradient: LinearGradient(
                                  colors: [
                                    const Color(0x00D4AF6A),
                                    VestigeTokens.shimmerGold
                                        .withValues(alpha: 0.55),
                                  ],
                                ),
                              ),
                            ),
                          ),
                          const SizedBox(width: 18),
                          // Machined Brass Optical Release Dial
                          SizedBox(
                            width: 56,
                            height: 56,
                            child: Stack(
                              alignment: Alignment.center,
                              children: [
                                Container(
                                  width: 56,
                                  height: 56,
                                  decoration: BoxDecoration(
                                    shape: BoxShape.circle,
                                    gradient: LinearGradient(
                                      begin: Alignment.topLeft,
                                      end: Alignment.bottomRight,
                                      colors: widget.isScanning
                                          ? const [
                                              Color(0xFF5A4E38),
                                              Color(0xFF2D271E),
                                            ]
                                          : const [
                                              Color(0xFFE7CA8D),
                                              Color(0xFFB89352),
                                              Color(0xFF7B5D2D),
                                            ],
                                    ),
                                    boxShadow: [
                                      if (!widget.isScanning)
                                        BoxShadow(
                                          color: VestigeTokens.shimmerGold
                                              .withValues(alpha: 0.28),
                                          blurRadius: 18,
                                        ),
                                    ],
                                  ),
                                ),
                                Container(
                                  width: 48,
                                  height: 48,
                                  decoration: const BoxDecoration(
                                    shape: BoxShape.circle,
                                    color: VestigeTokens.obsidianVoid,
                                  ),
                                ),
                                Container(
                                  width: 40,
                                  height: 40,
                                  decoration: BoxDecoration(
                                    shape: BoxShape.circle,
                                    gradient: const RadialGradient(
                                      center: Alignment(-0.25, -0.3),
                                      radius: 0.9,
                                      colors: [
                                        Color(0xFF33302C),
                                        Color(0xFF171614),
                                      ],
                                    ),
                                    border: Border.all(
                                      color: VestigeTokens.shimmerGold
                                          .withValues(alpha: 0.55),
                                      width: 0.8,
                                    ),
                                  ),
                                  child: Center(
                                    child: Container(
                                      width: 8,
                                      height: 8,
                                      decoration: BoxDecoration(
                                        shape: BoxShape.circle,
                                        color: widget.isScanning
                                            ? VestigeTokens.shimmerGold
                                            : VestigeTokens.cinnabarSeal,
                                      ),
                                    ),
                                  ),
                                ),
                              ],
                            ),
                          ),
                          const SizedBox(width: 18),
                          Expanded(
                            child: Container(
                              height: 0.75,
                              decoration: BoxDecoration(
                                gradient: LinearGradient(
                                  colors: [
                                    VestigeTokens.shimmerGold
                                        .withValues(alpha: 0.55),
                                    const Color(0x00D4AF6A),
                                  ],
                                ),
                              ),
                            ),
                          ),
                        ],
                      ),
                      const SizedBox(height: 8),
                      Text(
                        widget.isScanning ? '正在银盐显影…' : '显影入册',
                        style: VestigeTokens.darkMicroLabel.copyWith(
                          fontSize: 11.5,
                          letterSpacing: 3.6,
                          color: VestigeTokens.shimmerGold,
                        ),
                      ),
                    ],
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

/// 35mm Perforated Film Negative Contact Strip with sprocket holes and
/// negative frame numbers (`01A / 02A / 03A / 04A`).
class _FilmContactStrip extends StatelessWidget {
  const _FilmContactStrip({
    required this.samples,
    required this.selectedIndex,
    required this.isScanning,
    required this.onSelect,
  });

  final List<_FilmSample> samples;
  final int selectedIndex;
  final bool isScanning;
  final ValueChanged<int> onSelect;

  @override
  Widget build(BuildContext context) {
    return Container(
      color: const Color(0xFF0E0D0C),
      padding: const EdgeInsets.symmetric(vertical: 5),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          // Top 35mm sprocket perforation track
          const SizedBox(
            height: 7,
            width: double.infinity,
            child: CustomPaint(painter: _SprocketTrackPainter()),
          ),
          const SizedBox(height: 5),
          SizedBox(
            height: 74,
            child: ListView.separated(
              scrollDirection: Axis.horizontal,
              physics: const BouncingScrollPhysics(),
              padding: const EdgeInsets.symmetric(horizontal: 16),
              itemCount: samples.length,
              separatorBuilder: (_, _) => const SizedBox(width: 10),
              itemBuilder: (context, idx) {
                final item = samples[idx];
                final isSelected = selectedIndex == idx;
                return GestureDetector(
                  key: Key('film_strip_${item.frameCode}'),
                  behavior: HitTestBehavior.opaque,
                  onTap: isScanning ? null : () => onSelect(idx),
                  child: Column(
                    mainAxisSize: MainAxisSize.min,
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      // Negative frame number + title
                      Row(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          Text(
                            item.frameCode,
                            style: VestigeTokens.darkArchivalMeta.copyWith(
                              fontSize: 8.5,
                              letterSpacing: 1.2,
                              color: isSelected
                                  ? VestigeTokens.shimmerGold
                                  : VestigeTokens.ashLabel,
                            ),
                          ),
                          const SizedBox(width: 6),
                          Text(
                            item.title,
                            style: VestigeTokens.darkMicroLabel.copyWith(
                              fontSize: 9.5,
                              letterSpacing: 1.0,
                              color: isSelected
                                  ? VestigeTokens.ivoryText
                                  : VestigeTokens.ashLabel,
                            ),
                          ),
                        ],
                      ),
                      const SizedBox(height: 4),
                      // 4:3 film frame cell
                      Container(
                        width: 78,
                        height: 54,
                        decoration: BoxDecoration(
                          border: Border.all(
                            color: isSelected
                                ? VestigeTokens.shimmerGold
                                : const Color(0x33F2EDE4),
                            width: isSelected ? 1.2 : 0.65,
                          ),
                        ),
                        child: Opacity(
                          opacity: isSelected ? 1.0 : 0.62,
                          child: Image.asset(
                            item.asset,
                            fit: BoxFit.cover,
                          ),
                        ),
                      ),
                    ],
                  ),
                );
              },
            ),
          ),
          const SizedBox(height: 5),
          // Bottom 35mm sprocket perforation track
          const SizedBox(
            height: 7,
            width: double.infinity,
            child: CustomPaint(painter: _SprocketTrackPainter()),
          ),
        ],
      ),
    );
  }
}

class _SprocketTrackPainter extends CustomPainter {
  const _SprocketTrackPainter();

  @override
  void paint(Canvas canvas, Size size) {
    final holePaint = Paint()
      ..color = const Color(0xFF1F1D1A)
      ..style = PaintingStyle.fill;
    final rimPaint = Paint()
      ..color = const Color(0x28D4AF6A)
      ..style = PaintingStyle.stroke
      ..strokeWidth = 0.5;

    const holeW = 8.0;
    const holeH = 5.0;
    const step = 18.0;
    final y = (size.height - holeH) / 2;

    for (double x = 8.0; x < size.width - holeW; x += step) {
      final rrect = RRect.fromRectAndRadius(
        Rect.fromLTWH(x, y, holeW, holeH),
        const Radius.circular(1.2),
      );
      canvas.drawRRect(rrect, holePaint);
      canvas.drawRRect(rrect, rimPaint);
    }
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}

class _RangefinderOpticsPainter extends CustomPainter {
  @override
  void paint(Canvas canvas, Size size) {
    final brass = Paint()
      ..color = const Color(0x88D4AF6A)
      ..strokeWidth = 0.9
      ..style = PaintingStyle.stroke;

    const m = 16.0;
    const len = 18.0;

    // Leica-style brightline corner framelines
    canvas.drawLine(const Offset(m, m), const Offset(m + len, m), brass);
    canvas.drawLine(const Offset(m, m), const Offset(m, m + len), brass);

    canvas.drawLine(
      Offset(size.width - m, m),
      Offset(size.width - m - len, m),
      brass,
    );
    canvas.drawLine(
      Offset(size.width - m, m),
      Offset(size.width - m, m + len),
      brass,
    );

    canvas.drawLine(
      Offset(m, size.height - m - 22),
      Offset(m + len, size.height - m - 22),
      brass,
    );
    canvas.drawLine(
      Offset(m, size.height - m - 22),
      Offset(m, size.height - m - 22 - len),
      brass,
    );

    canvas.drawLine(
      Offset(size.width - m, size.height - m - 22),
      Offset(size.width - m - len, size.height - m - 22),
      brass,
    );
    canvas.drawLine(
      Offset(size.width - m, size.height - m - 22),
      Offset(size.width - m, size.height - m - 22 - len),
      brass,
    );

    // Subtle luminous center rangefinder focus patch & crosshair
    final cx = size.width / 2;
    final cy = (size.height - 14) / 2;
    final focusPaint = Paint()
      ..color = const Color(0x66F2EDE4)
      ..strokeWidth = 0.75
      ..style = PaintingStyle.stroke;

    canvas.drawRect(
      Rect.fromCenter(center: Offset(cx, cy), width: 22, height: 16),
      focusPaint,
    );
    canvas.drawLine(Offset(cx - 5, cy), Offset(cx + 5, cy), brass);
    canvas.drawLine(Offset(cx, cy - 5), Offset(cx, cy + 5), brass);
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}
