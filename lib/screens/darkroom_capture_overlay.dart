import 'dart:async';
import 'dart:math' as math;

import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:image_picker/image_picker.dart';

import '../theme/vestige_tokens.dart';
import '../widgets/mechanical_shutter_button.dart';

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
    title: '海边日落',
    asset: 'assets/samples/sample_sea_sunset.png',
    sceneTag: 'sea_sunset',
    defaultLocation: '东岸灯塔',
  ),
  _FilmSample(
    frameCode: '03A',
    title: '初雪清晨',
    asset: 'assets/samples/sample_rain_cafe.png',
    sceneTag: 'rain_cafe',
    defaultLocation: '旧街南窗',
  ),
  _FilmSample(
    frameCode: '04A',
    title: '初次远行',
    asset: 'assets/samples/sample_night_train.png',
    sceneTag: 'night_train',
    defaultLocation: '旧线北站',
  ),
];

/// 「人生相机 · 全 3D 实体复古旁轴相机机背（Physical Camera Back）」
///
/// Inspired by Apple Design Awards 2026 finalist `(Not Boring) Camera`:
/// - Pebbled black vulcanite leatherette body + brushed anodized aluminum top plate
/// - Top plate: left mechanical exit lever, center flip-digit exposure counter
///   (`EXP XX`, never exposing total), right optical connection status LED
/// - Center recessed 3D optical viewfinder with cyan/violet AR coating & 8-blade iris
/// - Physical horizontal knurled metal Haptic Film Dial + backlit 35mm window
/// - Hinged metal Film Box Memo Holder with tactile ivory/kraft story slip
/// - Bottom machined knurled brass mechanical shutter release
class DarkroomCaptureOverlay extends StatefulWidget {
  const DarkroomCaptureOverlay({
    super.key,
    required this.isScanning,
    required this.hasApiKey,
    required this.hasEclipseDelta,
    required this.capturedCount,
    required this.onCancel,
    required this.onOpenApiConfig,
    required this.onDevelop,
  });

  final bool isScanning;
  final bool hasApiKey;
  final bool hasEclipseDelta;
  final int capturedCount;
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
    with TickerProviderStateMixin {
  final TextEditingController _noteController = TextEditingController();
  final FocusNode _noteFocus = FocusNode();
  final ImagePicker _picker = ImagePicker();
  late final AnimationController _scanWaveController;
  late final AnimationController _irisController;

  int _selectedSampleIndex = 0;
  double _dialDragAccum = 0.0;
  Uint8List? _pickedBytes;
  String _selectedLocation = '';

  @override
  void initState() {
    super.initState();
    _selectedLocation = _kFilmSamples.first.defaultLocation;
    _scanWaveController = AnimationController(
      vsync: this,
      duration: const Duration(milliseconds: 1700),
    )..repeat();
    _irisController = AnimationController(
      vsync: this,
      duration: const Duration(milliseconds: 260),
    );
  }

  @override
  void dispose() {
    _irisController.dispose();
    _scanWaveController.dispose();
    _noteController.dispose();
    _noteFocus.dispose();
    super.dispose();
  }

  void _triggerIrisSnap() {
    _irisController.forward(from: 0.0);
  }

  void _selectFilmIndex(int idx) {
    if (widget.isScanning) return;
    final clamped = idx.clamp(0, _kFilmSamples.length - 1);
    if (clamped == _selectedSampleIndex && _pickedBytes == null) return;
    HapticFeedback.selectionClick();
    _triggerIrisSnap();
    setState(() {
      _pickedBytes = null;
      _selectedSampleIndex = clamped;
      _selectedLocation = _kFilmSamples[clamped].defaultLocation;
    });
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
      _triggerIrisSnap();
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
    _triggerIrisSnap();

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
    final expDigits = widget.capturedCount.toString().padLeft(2, '0');

    final quickTags = <(String, String, String)>[
      ('第一次坐飞机', '人生第一次坐飞机，看着机翼外的云海心里满是辽阔与悸动。', '万米云端'),
      ('第一次看海', '第一次站在海岸线看金色落日缓缓沉入海平线，晚风咸咸的。', '东岸灯塔'),
      ('第一次到故宫', '第一次走入故宫红墙之下，六百年日光静静落在檐角。', '午门红墙'),
      ('第一次吃雪糕', '盛夏午后第一次吃雪糕，甜筒在晚风里轻轻化开。', '梧桐巷口'),
      if (widget.hasEclipseDelta)
        ('环食天幕', '亲眼看见罕见日环食，一枚燃烧的金环高悬苍穹。', '观星台'),
    ];

    return Stack(
      fit: StackFit.expand,
      children: [
        // Layer 0: Pebbled Black Vulcanite Leatherette Camera Back Surface
        const RepaintBoundary(
          child: CustomPaint(
            painter: _LeatheretteBackPainter(),
            size: Size.infinite,
          ),
        ),

        // Layer 1: Brushed Anodized Top Plate + Recessed Viewfinder + Haptic Film Dial + Memo Holder
        Column(
          children: [
            // Brushed Anodized Deep-Black Aluminum Top Plate
            Container(
              key: const Key('camera_back_top_plate'),
              padding: EdgeInsets.fromLTRB(16, topInset + 10, 16, 12),
              decoration: const BoxDecoration(
                gradient: LinearGradient(
                  begin: Alignment.topCenter,
                  end: Alignment.bottomCenter,
                  colors: [
                    Color(0xFF2B2A2D),
                    Color(0xFF1A191B),
                    Color(0xFF121113),
                  ],
                  stops: [0.0, 0.55, 1.0],
                ),
                border: Border(
                  bottom: BorderSide(
                    color: Color(0x48D4AF6A),
                    width: 0.85,
                  ),
                ),
                boxShadow: [
                  BoxShadow(
                    color: Color(0xB3000000),
                    blurRadius: 12,
                    offset: Offset(0, 4),
                  ),
                ],
              ),
              child: Row(
                children: [
                  // Left: Mechanical Exit Lever returning to Atelier Desk
                  GestureDetector(
                    key: const Key('darkroom_close_btn'),
                    behavior: HitTestBehavior.opaque,
                    onTap: widget.isScanning
                        ? null
                        : () {
                            HapticFeedback.selectionClick();
                            widget.onCancel();
                          },
                    child: Container(
                      padding: const EdgeInsets.symmetric(
                        horizontal: 10,
                        vertical: 6,
                      ),
                      decoration: BoxDecoration(
                        borderRadius: BorderRadius.circular(4),
                        gradient: const LinearGradient(
                          begin: Alignment.topCenter,
                          end: Alignment.bottomCenter,
                          colors: [
                            Color(0xFF383533),
                            Color(0xFF201E1D),
                          ],
                        ),
                        border: Border.all(
                          color: const Color(0x52D4AF6A),
                          width: 0.75,
                        ),
                        boxShadow: const [
                          BoxShadow(
                            color: Color(0x88000000),
                            blurRadius: 4,
                            offset: Offset(0, 2),
                          ),
                        ],
                      ),
                      child: Row(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          Container(
                            width: 10,
                            height: 3.2,
                            decoration: BoxDecoration(
                              borderRadius: BorderRadius.circular(2),
                              color: VestigeTokens.shimmerGold,
                            ),
                          ),
                          const SizedBox(width: 7),
                          Text(
                            '工作台',
                            style: VestigeTokens.darkMicroLabel.copyWith(
                              fontSize: 11,
                              letterSpacing: 1.6,
                              color: VestigeTokens.ivoryText,
                            ),
                          ),
                        ],
                      ),
                    ),
                  ),

                  const Spacer(),

                  // Center: Vintage Mechanical Flip-Digit Exposure Counter Window (EXP XX)
                  Container(
                    key: const Key('camera_exp_counter'),
                    padding: const EdgeInsets.symmetric(
                      horizontal: 10,
                      vertical: 5,
                    ),
                    decoration: BoxDecoration(
                      color: const Color(0xFF070708),
                      borderRadius: BorderRadius.circular(3.5),
                      border: Border.all(
                        color: const Color(0x667D766D),
                        width: 1.0,
                      ),
                      boxShadow: const [
                        BoxShadow(
                          color: Color(0xAA000000),
                          blurRadius: 4,
                          offset: Offset(0, 1.5),
                        ),
                      ],
                    ),
                    child: Row(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        Text(
                          'EXP',
                          style: VestigeTokens.darkArchivalMeta.copyWith(
                            fontSize: 9,
                            letterSpacing: 1.4,
                            color: VestigeTokens.shimmerGold,
                          ),
                        ),
                        const SizedBox(width: 6),
                        Container(
                          padding: const EdgeInsets.symmetric(
                            horizontal: 5,
                            vertical: 1.5,
                          ),
                          decoration: BoxDecoration(
                            color: const Color(0xFF171618),
                            borderRadius: BorderRadius.circular(2),
                            border: Border.all(
                              color: const Color(0x33F2EDE4),
                              width: 0.5,
                            ),
                          ),
                          child: Text(
                            expDigits,
                            style: VestigeTokens.darkArchivalMeta.copyWith(
                              fontSize: 11.5,
                              fontWeight: FontWeight.w600,
                              letterSpacing: 1.6,
                              color: const Color(0xFFF7E5C0),
                            ),
                          ),
                        ),
                      ],
                    ),
                  ),

                  const Spacer(),

                  // Right: Optical Connection Indicator Lamp -> Cloud/API Config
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
                        horizontal: 4,
                        vertical: 6,
                      ),
                      child: Row(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          Container(
                            width: 7.5,
                            height: 7.5,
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
                                      .withValues(alpha: 0.72),
                                  blurRadius: 7,
                                  spreadRadius: 1,
                                ),
                              ],
                            ),
                          ),
                          const SizedBox(width: 6),
                          Text(
                            widget.hasApiKey ? '云端引擎' : '本地引擎',
                            style: VestigeTokens.darkArchivalMeta.copyWith(
                              fontSize: 9.5,
                              letterSpacing: 1.1,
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

            // Main Scrollable Camera Back Body
            Expanded(
              child: SingleChildScrollView(
                physics: const BouncingScrollPhysics(),
                padding: EdgeInsets.fromLTRB(
                  0,
                  12,
                  0,
                  keyboardInset > 0 ? 12 : 14,
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    // 3D Recessed Anodized Deep-Black Aluminum Optical Viewfinder + 8-Blade Iris
                    Padding(
                      padding: const EdgeInsets.symmetric(horizontal: 14),
                      child: Container(
                        key: const Key('darkroom_anodized_viewfinder'),
                        padding: const EdgeInsets.all(5.5),
                        decoration: BoxDecoration(
                          borderRadius: BorderRadius.circular(5),
                          gradient: const LinearGradient(
                            begin: Alignment.topCenter,
                            end: Alignment.bottomCenter,
                            colors: [
                              Color(0xFF423F3B),
                              Color(0xFF1E1C1B),
                              Color(0xFF100F10),
                              Color(0xFF2B2825),
                            ],
                            stops: [0.0, 0.14, 0.86, 1.0],
                          ),
                          border: Border.all(
                            color: const Color(0x526E6860),
                            width: 0.85,
                          ),
                          boxShadow: const [
                            BoxShadow(
                              color: Color(0x558C8375),
                              offset: Offset(0, -0.8),
                              blurRadius: 0,
                            ),
                            BoxShadow(
                              color: Color(0xCC040405),
                              blurRadius: 20,
                              offset: Offset(0, 10),
                            ),
                          ],
                        ),
                        child: Container(
                          decoration: BoxDecoration(
                            color: const Color(0xFF070708),
                            borderRadius: BorderRadius.circular(2.5),
                            border: Border.all(
                              color: const Color(0x99020202),
                              width: 1.4,
                            ),
                          ),
                          clipBehavior: Clip.antiAlias,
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

                                // Subtle darkroom vignette
                                IgnorePointer(
                                  child: DecoratedBox(
                                    decoration: BoxDecoration(
                                      gradient: RadialGradient(
                                        center: Alignment.center,
                                        radius: 0.92,
                                        colors: [
                                          const Color(0x00000000),
                                          const Color(0x18B87D3B),
                                          const Color(0x9609090B),
                                        ],
                                        stops: const [0.45, 0.80, 1.0],
                                      ),
                                    ),
                                  ),
                                ),

                                // Cyan/violet multi-coating AR glass reflection
                                IgnorePointer(
                                  child: CustomPaint(
                                    painter: _OpticalCoatingPainter(),
                                  ),
                                ),

                                // Brass Rangefinder Framelines + Center Focus Crosshair
                                IgnorePointer(
                                  child: CustomPaint(
                                    painter: _RangefinderOpticsPainter(),
                                  ),
                                ),

                                // 8-Blade Mechanical Iris Aperture Shutter
                                IgnorePointer(
                                  child: AnimatedBuilder(
                                    animation: _irisController,
                                    builder: (context, _) {
                                      if (!_irisController.isAnimating &&
                                          _irisController.value == 0.0) {
                                        return const SizedBox.shrink();
                                      }
                                      final t = _irisController.value;
                                      final closure = t < 0.42
                                          ? Curves.easeInCubic.transform(
                                              (t / 0.42).clamp(0.0, 1.0),
                                            )
                                          : 1.0 -
                                              Curves.easeOutQuart.transform(
                                                ((t - 0.42) / 0.58)
                                                    .clamp(0.0, 1.0),
                                              );
                                      if (closure <= 0.005) {
                                        return const SizedBox.shrink();
                                      }
                                      return CustomPaint(
                                        painter: _MechanicalIrisPainter(
                                          closure: closure,
                                        ),
                                      );
                                    },
                                  ),
                                ),

                                // Scanning light-wave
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
                                              const Color(0x00B3261E),
                                              VestigeTokens.darkroomSafelightRed
                                                  .withValues(alpha: 0.45),
                                              VestigeTokens.shimmerGold
                                                  .withValues(alpha: 0.32),
                                              const Color(0x00B3261E),
                                            ],
                                          ),
                                        ),
                                        child: Center(
                                          child: Text(
                                            '银盐显影中 · 正在感应人生第一次…',
                                            style: VestigeTokens.darkMicroLabel
                                                .copyWith(
                                              fontSize: 11.5,
                                              color: VestigeTokens.shimmerGold,
                                              letterSpacing: 2.0,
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

                                // Bottom Viewfinder Optical Info Bar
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
                                          Color(0xCC0B0B0D),
                                        ],
                                      ),
                                    ),
                                    padding: const EdgeInsets.fromLTRB(
                                      12,
                                      16,
                                      12,
                                      8,
                                    ),
                                    child: Row(
                                      children: [
                                        Expanded(
                                          child: Text(
                                            _pickedBytes != null
                                                ? 'CUSTOM · 35MM'
                                                : '${sample.frameCode} · ${sample.title} · ISO 400',
                                            maxLines: 1,
                                            overflow: TextOverflow.ellipsis,
                                            style: VestigeTokens
                                                .darkArchivalMeta
                                                .copyWith(
                                              fontSize: 9.5,
                                              letterSpacing: 1.2,
                                              color:
                                                  VestigeTokens.parchmentMuted,
                                            ),
                                          ),
                                        ),
                                        const SizedBox(width: 8),
                                        GestureDetector(
                                          key: const Key('darkroom_gallery_btn'),
                                          behavior: HitTestBehavior.opaque,
                                          onTap: () =>
                                              _pickPhoto(ImageSource.gallery),
                                          child: Padding(
                                            padding: const EdgeInsets.symmetric(
                                              horizontal: 6,
                                              vertical: 2,
                                            ),
                                            child: Text(
                                              '相册导入',
                                              style: VestigeTokens
                                                  .darkMicroLabel
                                                  .copyWith(
                                                fontSize: 10.5,
                                                letterSpacing: 1.4,
                                                color:
                                                    VestigeTokens.shimmerGold,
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
                                          key: const Key('darkroom_camera_btn'),
                                          behavior: HitTestBehavior.opaque,
                                          onTap: () =>
                                              _pickPhoto(ImageSource.camera),
                                          child: Padding(
                                            padding: const EdgeInsets.symmetric(
                                              horizontal: 6,
                                              vertical: 2,
                                            ),
                                            child: Text(
                                              '实拍',
                                              style: VestigeTokens
                                                  .darkMicroLabel
                                                  .copyWith(
                                                fontSize: 10.5,
                                                letterSpacing: 1.4,
                                                color:
                                                    VestigeTokens.shimmerGold,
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
                      ),
                    ),

                    const SizedBox(height: 14),

                    // Physical Knurled Metal Haptic Film Dial + Backlit 35mm Window
                    Padding(
                      padding: const EdgeInsets.symmetric(horizontal: 14),
                      child: _HapticFilmDial(
                        key: const Key('darkroom_haptic_film_dial'),
                        samples: _kFilmSamples,
                        selectedIndex:
                            _pickedBytes == null ? _selectedSampleIndex : -1,
                        isScanning: widget.isScanning,
                        onSelect: _selectFilmIndex,
                        onDragDelta: (dx) {
                          if (widget.isScanning) return;
                          _dialDragAccum += dx;
                          const stepPx = 46.0;
                          if (_dialDragAccum <= -stepPx) {
                            _dialDragAccum = 0.0;
                            final next =
                                (_selectedSampleIndex + 1) % _kFilmSamples.length;
                            _selectFilmIndex(next);
                          } else if (_dialDragAccum >= stepPx) {
                            _dialDragAccum = 0.0;
                            final prev = (_selectedSampleIndex -
                                    1 +
                                    _kFilmSamples.length) %
                                _kFilmSamples.length;
                            _selectFilmIndex(prev);
                          }
                        },
                      ),
                    ),

                    const SizedBox(height: 16),

                    // Camera Back 「Film Box Memo Holder（胶卷纸盒折页便签夹）」
                    Padding(
                      padding: const EdgeInsets.symmetric(horizontal: 16),
                      child: _FilmBoxMemoHolder(
                        key: const Key('camera_memo_holder'),
                        controller: _noteController,
                        focusNode: _noteFocus,
                        locationLabel: _selectedLocation,
                        isScanning: widget.isScanning,
                        quickTags: quickTags,
                        onChanged: () => setState(() {}),
                        onSelectTag: (text, loc) =>
                            _applyPromptChip(text, location: loc),
                      ),
                    ),
                  ],
                ),
              ),
            ),

            // Bottom Real Machined Knurled Brass Shutter Release
            Container(
              decoration: const BoxDecoration(
                gradient: LinearGradient(
                  begin: Alignment.topCenter,
                  end: Alignment.bottomCenter,
                  colors: [
                    Color(0x00111012),
                    Color(0xCC0D0C0E),
                    Color(0xF509080A),
                  ],
                ),
              ),
              padding: EdgeInsets.fromLTRB(
                24,
                8,
                24,
                (keyboardInset > 0 ? keyboardInset : bottomInset) + 14,
              ),
              child: Column(
                mainAxisSize: MainAxisSize.min,
                children: [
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
                      MechanicalShutterButton(
                        key: const Key('darkroom_develop_btn'),
                        size: 62,
                        isDarkSurface: true,
                        isBusy: widget.isScanning,
                        onPressed: () => unawaited(_submit()),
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
                  const SizedBox(height: 6),
                  GestureDetector(
                    behavior: HitTestBehavior.opaque,
                    onTap: widget.isScanning ? null : () => unawaited(_submit()),
                    child: Text(
                      widget.isScanning ? '正在银盐显影…' : '按下快门 · 显影入册',
                      style: VestigeTokens.darkMicroLabel.copyWith(
                        fontSize: 11,
                        letterSpacing: 3.0,
                        color: VestigeTokens.shimmerGold,
                      ),
                    ),
                  ),
                ],
              ),
            ),
          ],
        ),
      ],
    );
  }
}

/// 3D Physical Horizontal Knurled Metal Film Dial + Backlit 35mm Negative Window
class _HapticFilmDial extends StatelessWidget {
  const _HapticFilmDial({
    super.key,
    required this.samples,
    required this.selectedIndex,
    required this.isScanning,
    required this.onSelect,
    required this.onDragDelta,
  });

  final List<_FilmSample> samples;
  final int selectedIndex;
  final bool isScanning;
  final ValueChanged<int> onSelect;
  final ValueChanged<double> onDragDelta;

  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onHorizontalDragUpdate: (details) => onDragDelta(details.delta.dx),
      child: Container(
        decoration: BoxDecoration(
          borderRadius: BorderRadius.circular(6),
          gradient: const LinearGradient(
            begin: Alignment.topCenter,
            end: Alignment.bottomCenter,
            colors: [
              Color(0xFF282628),
              Color(0xFF171618),
              Color(0xFF100F11),
            ],
          ),
          border: Border.all(
            color: const Color(0x45D4AF6A),
            width: 0.8,
          ),
          boxShadow: const [
            BoxShadow(
              color: Color(0xAA000000),
              blurRadius: 12,
              offset: Offset(0, 5),
            ),
          ],
        ),
        padding: const EdgeInsets.fromLTRB(10, 8, 10, 8),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            // Precision knurled wheel + red alignment reticle
            SizedBox(
              height: 22,
              width: double.infinity,
              child: CustomPaint(
                painter: _KnurledFilmDialPainter(
                  selectedIndex: selectedIndex < 0 ? 0 : selectedIndex,
                  total: samples.length,
                ),
              ),
            ),
            const SizedBox(height: 6),
            // Backlit 35mm film selector windows
            Row(
              children: [
                for (int i = 0; i < samples.length; i++) ...[
                  Expanded(
                    child: GestureDetector(
                      key: Key('film_strip_${samples[i].frameCode}'),
                      behavior: HitTestBehavior.opaque,
                      onTap: isScanning ? null : () => onSelect(i),
                      child: AnimatedContainer(
                        duration: const Duration(milliseconds: 200),
                        padding: const EdgeInsets.symmetric(
                          horizontal: 4,
                          vertical: 5,
                        ),
                        decoration: BoxDecoration(
                          borderRadius: BorderRadius.circular(3.5),
                          color: selectedIndex == i
                              ? const Color(0xFF2B241B)
                              : const Color(0xFF121113),
                          border: Border.all(
                            color: selectedIndex == i
                                ? VestigeTokens.shimmerGold
                                : const Color(0x2CF2EDE4),
                            width: selectedIndex == i ? 1.15 : 0.6,
                          ),
                        ),
                        child: Column(
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            Text(
                              samples[i].frameCode,
                              style: VestigeTokens.darkArchivalMeta.copyWith(
                                fontSize: 8.5,
                                letterSpacing: 1.0,
                                color: selectedIndex == i
                                    ? VestigeTokens.shimmerGold
                                    : VestigeTokens.ashLabel,
                              ),
                            ),
                            const SizedBox(height: 2),
                            Text(
                              samples[i].title,
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              style: VestigeTokens.darkMicroLabel.copyWith(
                                fontSize: 10,
                                letterSpacing: 0.6,
                                color: selectedIndex == i
                                    ? VestigeTokens.ivoryText
                                    : VestigeTokens.parchmentMuted
                                        .withValues(alpha: 0.72),
                              ),
                            ),
                          ],
                        ),
                      ),
                    ),
                  ),
                  if (i < samples.length - 1) const SizedBox(width: 6),
                ],
              ],
            ),
          ],
        ),
      ),
    );
  }
}

class _KnurledFilmDialPainter extends CustomPainter {
  const _KnurledFilmDialPainter({
    required this.selectedIndex,
    required this.total,
  });

  final int selectedIndex;
  final int total;

  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty) return;
    final rect = Offset.zero & size;

    // Machined cylindrical metal roller gradient
    canvas.drawRRect(
      RRect.fromRectAndRadius(
        Rect.fromLTWH(0, 3, size.width, size.height - 6),
        const Radius.circular(3),
      ),
      Paint()
        ..shader = const LinearGradient(
          begin: Alignment.centerLeft,
          end: Alignment.centerRight,
          colors: [
            Color(0xFF181719),
            Color(0xFF3E3B39),
            Color(0xFF56514C),
            Color(0xFF3E3B39),
            Color(0xFF181719),
          ],
          stops: [0.0, 0.25, 0.5, 0.75, 1.0],
        ).createShader(rect),
    );

    // Precision vertical knurling grooves & scale ticks
    final offset = selectedIndex * 9.0;
    for (double x = 4; x < size.width - 4; x += 6) {
      final isMajor = ((x + offset).round() % 24) < 6;
      canvas.drawLine(
        Offset(x, isMajor ? 3.5 : 5.5),
        Offset(x, size.height - (isMajor ? 3.5 : 5.5)),
        Paint()
          ..color = isMajor
              ? const Color(0x99D4AF6A)
              : const Color(0x660B0B0D)
          ..strokeWidth = isMajor ? 1.1 : 0.9,
      );
    }

    // Glowing red center alignment reticle line
    final cx = size.width / 2;
    canvas.drawLine(
      Offset(cx, 0),
      Offset(cx, size.height),
      Paint()
        ..color = const Color(0xFFE03E36)
        ..strokeWidth = 1.8,
    );
  }

  @override
  bool shouldRepaint(covariant _KnurledFilmDialPainter oldDelegate) {
    return oldDelegate.selectedIndex != selectedIndex;
  }
}

/// Classic Leica / Nikon hinged metal Film Box Memo Holder mounted on the
/// leatherette camera back, holding a tactile ivory/kraft story slip.
class _FilmBoxMemoHolder extends StatelessWidget {
  const _FilmBoxMemoHolder({
    super.key,
    required this.controller,
    required this.focusNode,
    required this.locationLabel,
    required this.isScanning,
    required this.quickTags,
    required this.onChanged,
    required this.onSelectTag,
  });

  final TextEditingController controller;
  final FocusNode focusNode;
  final String locationLabel;
  final bool isScanning;
  final List<(String, String, String)> quickTags;
  final VoidCallback onChanged;
  final void Function(String text, String location) onSelectTag;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(4.5),
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(5),
        // Brushed stainless/anodized metal hinged frame
        gradient: const LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [
            Color(0xFF5A554E),
            Color(0xFF2B2927),
            Color(0xFF47433D),
          ],
        ),
        boxShadow: const [
          BoxShadow(
            color: Color(0xCC040405),
            blurRadius: 14,
            offset: Offset(0, 6),
          ),
        ],
      ),
      child: Container(
        decoration: BoxDecoration(
          color: VestigeTokens.kraftMemoPaper,
          borderRadius: BorderRadius.circular(2.5),
          border: Border.all(
            color: const Color(0xFFCBBBA0),
            width: 0.75,
          ),
        ),
        padding: const EdgeInsets.fromLTRB(13, 10, 13, 10),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            // Printed vintage film box tab header
            Row(
              children: [
                Text(
                  '胶卷便签夹 · 人生手记',
                  style: VestigeTokens.microLabel.copyWith(
                    fontSize: 10,
                    fontWeight: FontWeight.w600,
                    letterSpacing: 1.8,
                    color: VestigeTokens.antiqueBrassDeep,
                  ),
                ),
                const Spacer(),
                Text(
                  locationLabel.isNotEmpty ? locationLabel : '此刻坐标',
                  style: VestigeTokens.archivalMeta.copyWith(
                    fontSize: 9,
                    color: VestigeTokens.stoneMuted,
                  ),
                ),
              ],
            ),
            const SizedBox(height: 6),
            Container(
              height: 0.65,
              color: VestigeTokens.paperBorder,
            ),
            const SizedBox(height: 8),

            // Direct handwritten note input on warm archival kraft/ivory slip
            Stack(
              children: [
                if (controller.text.isEmpty)
                  IgnorePointer(
                    child: Text(
                      '记下这一刻的「第一次」——第一次看海、第一次坐飞机、第一次吃雪糕…',
                      style: VestigeTokens.poeticCaption.copyWith(
                        fontSize: 13.5,
                        height: 1.65,
                        color: VestigeTokens.stoneMuted.withValues(alpha: 0.78),
                      ),
                    ),
                  ),
                EditableText(
                  key: const Key('darkroom_note_input'),
                  controller: controller,
                  focusNode: focusNode,
                  style: VestigeTokens.poeticCaption.copyWith(
                    fontSize: 14,
                    height: 1.65,
                    color: VestigeTokens.inkDeep,
                  ),
                  cursorColor: VestigeTokens.cinnabarSeal,
                  backgroundCursorColor: VestigeTokens.kraftMemoPaper,
                  maxLines: 3,
                  minLines: 2,
                  readOnly: isScanning,
                  onChanged: (_) => onChanged(),
                ),
              ],
            ),

            const SizedBox(height: 8),
            Container(
              height: 0.65,
              color: focusNode.hasFocus
                  ? VestigeTokens.antiqueBrass
                  : VestigeTokens.paperBorder,
            ),
            const SizedBox(height: 8),

            // Quick first-time life milestone inspiration tags
            Wrap(
              spacing: 6,
              runSpacing: 6,
              crossAxisAlignment: WrapCrossAlignment.center,
              children: [
                for (int i = 0; i < quickTags.length; i++) ...[
                  GestureDetector(
                    behavior: HitTestBehavior.opaque,
                    onTap: isScanning
                        ? null
                        : () => onSelectTag(quickTags[i].$2, quickTags[i].$3),
                    child: Padding(
                      padding: const EdgeInsets.symmetric(vertical: 2),
                      child: Text(
                        quickTags[i].$1,
                        style: VestigeTokens.microLabel.copyWith(
                          fontSize: 10.5,
                          letterSpacing: 1.0,
                          color: VestigeTokens.pineInk,
                        ),
                      ),
                    ),
                  ),
                  if (i < quickTags.length - 1)
                    Text(
                      '/',
                      style: VestigeTokens.archivalMeta.copyWith(
                        fontSize: 9.5,
                        color: VestigeTokens.stoneMuted.withValues(alpha: 0.6),
                      ),
                    ),
                ],
              ],
            ),
          ],
        ),
      ),
    );
  }
}

/// Procedural pebbled black vulcanite leatherette texture for the camera back.
class _LeatheretteBackPainter extends CustomPainter {
  const _LeatheretteBackPainter();

  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty) return;
    final rect = Offset.zero & size;

    canvas.drawRect(
      rect,
      Paint()
        ..shader = const LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [
            Color(0xFF1A191C),
            VestigeTokens.leatheretteBlack,
            Color(0xFF0C0B0D),
          ],
        ).createShader(rect),
    );

    // Subtle pebbled leatherette micro-grain dots
    final lightGrain = Paint()..color = const Color(0x0BFFFFFF);
    final darkGrain = Paint()..color = const Color(0x18000000);
    const step = 12.0;
    for (double y = 4; y < size.height; y += step) {
      final rowOffset = ((y ~/ step).isOdd) ? step * 0.5 : 0.0;
      for (double x = rowOffset; x < size.width; x += step) {
        final hash = ((x.toInt() * 37 + y.toInt() * 17) % 11);
        final r = 1.6 + (hash % 3) * 0.45;
        canvas.drawCircle(Offset(x, y), r, darkGrain);
        canvas.drawCircle(Offset(x - 0.5, y - 0.5), r * 0.6, lightGrain);
      }
    }

    // Subtle recessed vertical leatherette body seam borders
    final seam = Paint()
      ..color = const Color(0x22D4AF6A)
      ..strokeWidth = 0.7;
    canvas.drawLine(Offset(7, 0), Offset(7, size.height), seam);
    canvas.drawLine(
      Offset(size.width - 7, 0),
      Offset(size.width - 7, size.height),
      seam,
    );
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}

/// Ultra-subtle cyan/violet optical multi-coating AR reflection along the
/// recessed rangefinder glass eyepiece edges.
class _OpticalCoatingPainter extends CustomPainter {
  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty) return;
    final rect = Offset.zero & size;

    canvas.drawRect(
      rect,
      Paint()
        ..shader = const LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.center,
          colors: [
            Color(0x1E62D6C8),
            Color(0x0A7E6EE0),
            Color(0x00000000),
          ],
          stops: [0.0, 0.22, 0.55],
        ).createShader(rect),
    );

    canvas.drawRect(
      rect,
      Paint()
        ..shader = const LinearGradient(
          begin: Alignment.bottomRight,
          end: Alignment.center,
          colors: [
            Color(0x1A8C6CE6),
            Color(0x00000000),
          ],
          stops: [0.0, 0.35],
        ).createShader(rect),
    );

    canvas.drawLine(
      const Offset(0, 0.8),
      Offset(size.width, 0.8),
      Paint()
        ..color = const Color(0x88000000)
        ..strokeWidth = 2.2,
    );
    canvas.drawLine(
      const Offset(0.8, 0),
      Offset(0.8, size.height),
      Paint()
        ..color = const Color(0x66000000)
        ..strokeWidth = 1.8,
    );
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}

/// 8-blade interlocking machined gunmetal mechanical iris aperture shutter.
class _MechanicalIrisPainter extends CustomPainter {
  const _MechanicalIrisPainter({required this.closure});

  final double closure;

  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty || closure <= 0.005) return;
    final center = Offset(size.width / 2, size.height / 2);
    final maxR =
        math.sqrt(size.width * size.width + size.height * size.height) * 0.62;
    final openR = maxR * (1.0 - closure * 0.985);
    const bladeCount = 8;

    canvas.save();
    canvas.clipRect(Offset.zero & size);

    final bladeEdgePaint = Paint()
      ..color = const Color(0x70A89980)
      ..style = PaintingStyle.stroke
      ..strokeWidth = 0.85;

    for (int i = 0; i < bladeCount; i++) {
      final baseAngle = (i / bladeCount) * math.pi * 2 + closure * 0.38;
      final nextAngle = baseAngle + (math.pi * 2 / bladeCount) * 1.42;

      final pInner1 = Offset(
        center.dx + math.cos(baseAngle) * openR,
        center.dy + math.sin(baseAngle) * openR,
      );
      final pInner2 = Offset(
        center.dx + math.cos(baseAngle + 0.55) * (openR + maxR * 0.36),
        center.dy + math.sin(baseAngle + 0.55) * (openR + maxR * 0.36),
      );
      final pOuter1 = Offset(
        center.dx + math.cos(nextAngle) * (maxR * 1.35),
        center.dy + math.sin(nextAngle) * (maxR * 1.35),
      );
      final pOuter2 = Offset(
        center.dx + math.cos(baseAngle - 0.18) * (maxR * 1.35),
        center.dy + math.sin(baseAngle - 0.18) * (maxR * 1.35),
      );

      final blade = Path()
        ..moveTo(pInner1.dx, pInner1.dy)
        ..lineTo(pInner2.dx, pInner2.dy)
        ..lineTo(pOuter1.dx, pOuter1.dy)
        ..lineTo(pOuter2.dx, pOuter2.dy)
        ..close();

      final shade = i.isEven ? 0xFF1A191B : 0xFF131214;
      canvas.drawPath(
        blade,
        Paint()
          ..color = Color(shade).withValues(alpha: 0.96)
          ..style = PaintingStyle.fill,
      );
      canvas.drawPath(blade, bladeEdgePaint);
    }

    canvas.restore();
  }

  @override
  bool shouldRepaint(covariant _MechanicalIrisPainter oldDelegate) {
    return oldDelegate.closure != closure;
  }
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
