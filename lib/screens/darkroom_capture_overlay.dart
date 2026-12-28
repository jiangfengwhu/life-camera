import 'dart:async';
import 'dart:math' as math;

import 'package:camera/camera.dart';
import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:image_picker/image_picker.dart';
import 'package:motor/motor.dart';

import '../theme/vestige_tokens.dart';
import '../widgets/tactile_sound_engine.dart';

enum _CameraViewfinderStatus {
  initializing,
  ready,
  permissionDenied,
  unavailable,
}

class _FilmStockPreset {
  const _FilmStockPreset({
    required this.frameCode,
    required this.title,
    required this.isoLabel,
    required this.grainBoost,
    required this.colorMatrix,
  });

  final String frameCode;
  final String title;
  final String isoLabel;
  final double grainBoost;
  final List<double> colorMatrix;
}

const List<_FilmStockPreset> _kFilmStocks = [
  _FilmStockPreset(
    frameCode: '01A',
    title: '日和彩负',
    isoLabel: 'ISO 200',
    grainBoost: 0.0,
    colorMatrix: <double>[
      1.04, 0.02, 0.00, 0, 2,
      0.00, 1.02, 0.01, 0, 1,
      0.00, 0.02, 0.96, 0, -2,
      0, 0, 0, 1, 0,
    ],
  ),
  _FilmStockPreset(
    frameCode: '02A',
    title: '鎏金暖卷',
    isoLabel: 'ISO 400',
    grainBoost: 0.06,
    colorMatrix: <double>[
      1.10, 0.04, 0.00, 0, 6,
      0.02, 1.03, 0.00, 0, 2,
      0.00, 0.00, 0.88, 0, -6,
      0, 0, 0, 1, 0,
    ],
  ),
  _FilmStockPreset(
    frameCode: '03A',
    title: '银盐黑白',
    isoLabel: 'ISO 800',
    grainBoost: 0.14,
    colorMatrix: <double>[
      0.34, 0.56, 0.14, 0, -4,
      0.34, 0.56, 0.14, 0, -4,
      0.32, 0.54, 0.14, 0, -6,
      0, 0, 0, 1, 0,
    ],
  ),
  _FilmStockPreset(
    frameCode: '04A',
    title: '映画钨丝',
    isoLabel: 'ISO 1600',
    grainBoost: 0.20,
    colorMatrix: <double>[
      0.96, 0.00, 0.05, 0, -3,
      0.01, 1.02, 0.04, 0, 0,
      0.04, 0.06, 1.12, 0, 5,
      0, 0, 0, 1, 0,
    ],
  ),
];

/// 「人生相机 · 全 3D 实体机械相机机背（Physical 3D Mechanical Camera Back）」
///
/// Directly crafted from real 60fps reference study of Apple Design Awards
/// finalist `(Not Boring) Camera`:
/// - Top hardware bay:
///   - Left twin recessed matte-black circular buttons (Return to Desk + EXP XX)
///   - Center giant 3D horizontal ribbed cylinder wheel with true cylindrical
///     perspective curvature, specular light band & brass bearings; dragging
///     rotates the ribs & switches live analog film stock with ephemeral HUD
///   - Right physical 3D vertical slide toggle (vermilion-orange recessed track
///     + matte-black 3D circular slider puck) switching Embedded Live Camera vs Gallery
/// - Center recessed optical viewfinder embedding live `CameraPreview` directly
///   with 8-blade iris, AR multi-coating, real-time film stock & exposure grading,
///   tap-to-focus, lens flip, flash toggle, and frosted-glass empty-lens fallback
/// - Collapsible inlaid brushed-brass Film Box Memo Drawer along lower bezel
/// - Bottom tri-hardware control deck:
///   - Left: 3D mechanical dual-state rocker switch (相册 / 实拍)
///   - Center: Oversized recessed ivory-ceramic & brass crosshair shutter button
///   - Right: Vertical 3D ribbed amber-gold exposure/mood cylinder wheel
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
    with TickerProviderStateMixin, WidgetsBindingObserver {
  final TextEditingController _noteController = TextEditingController();
  final FocusNode _noteFocus = FocusNode();
  final ImagePicker _picker = ImagePicker();
  late final AnimationController _scanWaveController;
  late final AnimationController _irisController;

  List<CameraDescription> _cameras = const [];
  int _activeCameraIndex = 0;
  CameraController? _cameraController;
  _CameraViewfinderStatus _cameraStatus = _CameraViewfinderStatus.initializing;
  FlashMode _flashMode = FlashMode.off;
  double _minExposureOffset = 0.0;
  double _maxExposureOffset = 0.0;
  bool _isTakingPicture = false;
  bool _isDisposed = false;
  int _cameraInitGeneration = 0;

  Offset? _focusPointNormalized;
  Timer? _focusReticleTimer;

  int _selectedFilmIndex = 0;
  double _filmWheelPhase = 0.0;
  double _filmDragAccum = 0.0;

  double _exposureEv = 0.0; // -2.0 .. +2.0
  double _exposureWheelPhase = 0.0;
  int _lastExposureDetent = 0;

  /// Top-right physical slide toggle: true = 内嵌实拍取景, false = 相册导入
  bool _slideLiveMode = true;

  /// Bottom-left mechanical rocker state: true = 实拍, false = 相册导入
  bool _rockerCameraMode = true;

  /// Collapsible inlaid brass Film Box Memo Drawer open state
  bool _memoDrawerOpen = false;

  /// Ephemeral viewfinder HUD states
  bool _showFilmHud = false;
  bool _showExposureHud = false;
  Timer? _filmHudTimer;
  Timer? _exposureHudTimer;

  Uint8List? _pickedBytes;
  String _selectedLocation = '';

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _scanWaveController = AnimationController(
      vsync: this,
      duration: const Duration(milliseconds: 1700),
    )..repeat();
    _irisController = AnimationController(
      vsync: this,
      duration: const Duration(milliseconds: 260),
    );
    unawaited(_initEmbeddedCamera());
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (_isDisposed) return;
    if (state == AppLifecycleState.inactive ||
        state == AppLifecycleState.paused ||
        state == AppLifecycleState.detached) {
      unawaited(_disposeCameraController());
    } else if (state == AppLifecycleState.resumed) {
      if (_pickedBytes == null && _cameraController == null) {
        unawaited(_initEmbeddedCamera(preferredIndex: _activeCameraIndex));
      }
    }
  }

  @override
  void dispose() {
    _isDisposed = true;
    _cameraInitGeneration++;
    WidgetsBinding.instance.removeObserver(this);
    _focusReticleTimer?.cancel();
    _filmHudTimer?.cancel();
    _exposureHudTimer?.cancel();
    final controller = _cameraController;
    _cameraController = null;
    if (controller != null) {
      unawaited(_safeDisposeController(controller));
    }
    _irisController.dispose();
    _scanWaveController.dispose();
    _noteController.dispose();
    _noteFocus.dispose();
    super.dispose();
  }

  Future<void> _safeDisposeController(CameraController controller) async {
    try {
      await controller.dispose();
    } catch (_) {
      // Ignore disposal errors on unavailable platforms or torn-down surfaces
    }
  }

  Future<void> _disposeCameraController() async {
    _cameraInitGeneration++;
    final old = _cameraController;
    _cameraController = null;
    if (old != null) {
      await _safeDisposeController(old);
    }
    if (!_isDisposed && mounted && _cameraStatus == _CameraViewfinderStatus.ready) {
      setState(() => _cameraStatus = _CameraViewfinderStatus.initializing);
    }
  }

  Future<void> _initEmbeddedCamera({int? preferredIndex}) async {
    final gen = ++_cameraInitGeneration;
    final previous = _cameraController;
    _cameraController = null;
    if (previous != null) {
      await _safeDisposeController(previous);
    }
    if (_isDisposed || !mounted || gen != _cameraInitGeneration) return;

    if (_cameraStatus != _CameraViewfinderStatus.initializing) {
      setState(() => _cameraStatus = _CameraViewfinderStatus.initializing);
    }

    try {
      if (_cameras.isEmpty) {
        _cameras = await availableCameras();
      }
      if (_isDisposed || !mounted || gen != _cameraInitGeneration) return;

      if (_cameras.isEmpty) {
        setState(() => _cameraStatus = _CameraViewfinderStatus.unavailable);
        return;
      }

      int targetIndex;
      if (preferredIndex != null &&
          preferredIndex >= 0 &&
          preferredIndex < _cameras.length) {
        targetIndex = preferredIndex;
      } else {
        final backIndex = _cameras.indexWhere(
          (c) => c.lensDirection == CameraLensDirection.back,
        );
        targetIndex = backIndex >= 0 ? backIndex : 0;
      }

      final controller = CameraController(
        _cameras[targetIndex],
        ResolutionPreset.high,
        enableAudio: false,
        imageFormatGroup: ImageFormatGroup.jpeg,
      );

      await controller.initialize();
      if (_isDisposed || !mounted || gen != _cameraInitGeneration) {
        await _safeDisposeController(controller);
        return;
      }

      try {
        _minExposureOffset = await controller.getMinExposureOffset();
        _maxExposureOffset = await controller.getMaxExposureOffset();
      } catch (_) {
        _minExposureOffset = 0.0;
        _maxExposureOffset = 0.0;
      }

      try {
        await controller.setFlashMode(_flashMode);
      } catch (_) {
        _flashMode = FlashMode.off;
      }

      if (_isDisposed || !mounted || gen != _cameraInitGeneration) {
        await _safeDisposeController(controller);
        return;
      }

      setState(() {
        _cameraController = controller;
        _activeCameraIndex = targetIndex;
        _cameraStatus = _CameraViewfinderStatus.ready;
      });
      unawaited(_syncHardwareExposure());
    } on CameraException catch (e) {
      if (_isDisposed || !mounted || gen != _cameraInitGeneration) return;
      final code = e.code.toLowerCase();
      final isDenied = code.contains('denied') ||
          code.contains('access') ||
          code.contains('permission');
      setState(() {
        _cameraStatus = isDenied
            ? _CameraViewfinderStatus.permissionDenied
            : _CameraViewfinderStatus.unavailable;
      });
    } catch (_) {
      if (_isDisposed || !mounted || gen != _cameraInitGeneration) return;
      setState(() => _cameraStatus = _CameraViewfinderStatus.unavailable);
    }
  }

  Future<void> _syncHardwareExposure() async {
    final controller = _cameraController;
    if (controller == null || !controller.value.isInitialized) return;
    if (_maxExposureOffset <= _minExposureOffset) return;
    final target = _exposureEv.clamp(_minExposureOffset, _maxExposureOffset);
    try {
      await controller.setExposureOffset(target);
    } catch (_) {
      // Ignore hardware exposure errors on unsupported lenses
    }
  }

  Future<void> _switchCameraLens() async {
    if (widget.isScanning || _isTakingPicture || _cameras.length < 2) return;
    HapticFeedback.mediumImpact();
    TactileSoundEngine.instance.play(TactileSound.dialTick);
    _triggerIrisSnap();
    final nextIndex = (_activeCameraIndex + 1) % _cameras.length;
    setState(() {
      _pickedBytes = null;
      _slideLiveMode = true;
      _rockerCameraMode = true;
    });
    await _initEmbeddedCamera(preferredIndex: nextIndex);
  }

  Future<void> _toggleFlashMode() async {
    final controller = _cameraController;
    if (controller == null || !controller.value.isInitialized) return;
    final nextMode =
        _flashMode == FlashMode.off ? FlashMode.auto : FlashMode.off;
    HapticFeedback.selectionClick();
    TactileSoundEngine.instance.play(TactileSound.dialTick);
    try {
      await controller.setFlashMode(nextMode);
      if (mounted) {
        setState(() => _flashMode = nextMode);
      }
    } catch (_) {
      // Front lenses or simulators may not support flash
    }
  }

  Future<void> _handleViewfinderTap(
    TapUpDetails details,
    Size viewfinderSize,
  ) async {
    final controller = _cameraController;
    if (controller == null ||
        !controller.value.isInitialized ||
        _pickedBytes != null ||
        viewfinderSize.isEmpty) {
      return;
    }
    final nx = (details.localPosition.dx / viewfinderSize.width).clamp(0.0, 1.0);
    final ny = (details.localPosition.dy / viewfinderSize.height).clamp(0.0, 1.0);
    HapticFeedback.selectionClick();
    _focusReticleTimer?.cancel();
    setState(() => _focusPointNormalized = Offset(nx, ny));
    _focusReticleTimer = Timer(const Duration(milliseconds: 900), () {
      if (mounted) setState(() => _focusPointNormalized = null);
    });
    try {
      await controller.setFocusPoint(Offset(nx, ny));
      await controller.setExposurePoint(Offset(nx, ny));
    } catch (_) {
      // Ignore tap-to-focus on fixed-focus lenses
    }
  }

  void _triggerIrisSnap() {
    _irisController.forward(from: 0.0);
  }

  void _flashFilmHud() {
    _filmHudTimer?.cancel();
    setState(() => _showFilmHud = true);
    _filmHudTimer = Timer(const Duration(milliseconds: 1500), () {
      if (mounted) setState(() => _showFilmHud = false);
    });
  }

  void _flashExposureHud() {
    _exposureHudTimer?.cancel();
    setState(() => _showExposureHud = true);
    _exposureHudTimer = Timer(const Duration(milliseconds: 1400), () {
      if (mounted) setState(() => _showExposureHud = false);
    });
  }

  void _selectFilmIndex(int idx, {double phaseDelta = 0.0}) {
    if (widget.isScanning) return;
    final clamped = idx % _kFilmStocks.length;
    final normalized = clamped < 0 ? clamped + _kFilmStocks.length : clamped;
    HapticFeedback.selectionClick();
    TactileSoundEngine.instance.play(TactileSound.dialTick);
    setState(() {
      _selectedFilmIndex = normalized;
      _filmWheelPhase += phaseDelta;
    });
    _flashFilmHud();
  }

  void _handleFilmWheelDrag(double dx) {
    if (widget.isScanning) return;
    setState(() {
      _filmWheelPhase += dx * 0.022;
    });
    _filmDragAccum += dx;
    const stepPx = 34.0;
    if (_filmDragAccum <= -stepPx) {
      _filmDragAccum = 0.0;
      _selectFilmIndex(_selectedFilmIndex + 1);
    } else if (_filmDragAccum >= stepPx) {
      _filmDragAccum = 0.0;
      _selectFilmIndex(_selectedFilmIndex - 1);
    } else {
      _flashFilmHud();
    }
  }

  void _handleExposureWheelDrag(double dy) {
    if (widget.isScanning) return;
    final nextEv = (_exposureEv - dy * 0.012).clamp(-2.0, 2.0);
    final detent = (nextEv * 3.0).round();
    if (detent != _lastExposureDetent) {
      _lastExposureDetent = detent;
      HapticFeedback.selectionClick();
      TactileSoundEngine.instance.play(TactileSound.dialTick);
    }
    setState(() {
      _exposureEv = nextEv;
      _exposureWheelPhase += dy * 0.026;
    });
    unawaited(_syncHardwareExposure());
    _flashExposureHud();
  }

  void _toggleSlideSwitch(bool liveMode) {
    if (widget.isScanning) return;
    if (_slideLiveMode == liveMode && (liveMode || _pickedBytes != null)) return;
    HapticFeedback.mediumImpact();
    TactileSoundEngine.instance.play(TactileSound.velvetLatch);
    setState(() {
      _slideLiveMode = liveMode;
      _rockerCameraMode = liveMode;
    });
    if (liveMode) {
      if (_pickedBytes != null) {
        _triggerIrisSnap();
        setState(() => _pickedBytes = null);
      }
      if (_cameraController == null &&
          _cameraStatus != _CameraViewfinderStatus.initializing) {
        unawaited(_initEmbeddedCamera(preferredIndex: _activeCameraIndex));
      }
    } else {
      unawaited(_pickFromGallery());
    }
  }

  void _handleRockerToggle(bool cameraMode) {
    if (widget.isScanning) return;
    HapticFeedback.mediumImpact();
    TactileSoundEngine.instance.play(TactileSound.velvetLatch);
    setState(() {
      _rockerCameraMode = cameraMode;
      _slideLiveMode = cameraMode;
    });
    if (cameraMode) {
      if (_pickedBytes != null) {
        _triggerIrisSnap();
        setState(() => _pickedBytes = null);
      }
      if (_cameraController == null &&
          _cameraStatus != _CameraViewfinderStatus.initializing) {
        unawaited(_initEmbeddedCamera(preferredIndex: _activeCameraIndex));
      }
    } else {
      unawaited(_pickFromGallery());
    }
  }

  Future<void> _pickFromGallery() async {
    if (widget.isScanning) return;
    try {
      final file = await _picker.pickImage(
        source: ImageSource.gallery,
        maxWidth: 1600,
        imageQuality: 88,
      );
      if (file == null || !mounted) {
        if (mounted && _pickedBytes == null) {
          setState(() {
            _slideLiveMode = true;
            _rockerCameraMode = true;
          });
        }
        return;
      }
      final bytes = await file.readAsBytes();
      if (!mounted) return;
      _triggerIrisSnap();
      setState(() {
        _pickedBytes = bytes;
        _slideLiveMode = false;
        _rockerCameraMode = false;
      });
    } catch (_) {
      // Gracefully ignore unavailable gallery in simulators or tests
      if (mounted && _pickedBytes == null) {
        setState(() {
          _slideLiveMode = true;
          _rockerCameraMode = true;
        });
      }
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

  void _toggleMemoDrawer([bool? open]) {
    if (widget.isScanning) return;
    HapticFeedback.selectionClick();
    TactileSoundEngine.instance.play(TactileSound.paperFlip);
    final next = open ?? !_memoDrawerOpen;
    setState(() => _memoDrawerOpen = next);
    if (!next) {
      _noteFocus.unfocus();
    }
  }

  Future<void> _submit() async {
    if (widget.isScanning || _isTakingPicture) return;
    final caption = _noteController.text.trim();
    if (caption.isEmpty) {
      setState(() => _memoDrawerOpen = true);
      _noteFocus.requestFocus();
      HapticFeedback.lightImpact();
      return;
    }
    _noteFocus.unfocus();
    setState(() => _memoDrawerOpen = false);
    HapticFeedback.mediumImpact();
    TactileSoundEngine.instance.play(TactileSound.shutterClack);
    _triggerIrisSnap();

    Uint8List? capturedBytes = _pickedBytes;
    final controller = _cameraController;
    if (capturedBytes == null &&
        controller != null &&
        controller.value.isInitialized &&
        !controller.value.isTakingPicture) {
      _isTakingPicture = true;
      try {
        final xFile = await controller.takePicture();
        capturedBytes = await xFile.readAsBytes();
      } catch (_) {
        // Gracefully fall back if hardware capture fails
      } finally {
        _isTakingPicture = false;
      }
      if (!mounted) return;
    }

    final now = DateTime.now();
    final hh = now.hour.toString().padLeft(2, '0');
    final mm = now.minute.toString().padLeft(2, '0');
    final loc = _selectedLocation.isNotEmpty
        ? '$_selectedLocation · $hh:$mm'
        : '此刻坐标 · $hh:$mm';

    await widget.onDevelop(
      caption: caption,
      photoAsset: null,
      photoBytes: capturedBytes,
      sceneTag: '',
      locationLabel: loc,
    );
  }

  /// Combines the selected analog film stock preset with live exposure & warmth EV
  ColorFilter _buildExposureColorFilter() {
    final stock = _kFilmStocks[_selectedFilmIndex];
    final m = stock.colorMatrix;
    final gain = (1.0 + _exposureEv * 0.14).clamp(0.72, 1.32);
    final warmShift = _exposureEv * 8.0;
    final offset = _exposureEv * 10.0;
    return ColorFilter.matrix(<double>[
      m[0] * gain, m[1] * gain, m[2] * gain, m[3], m[4] + offset + warmShift * 0.45,
      m[5] * gain, m[6] * gain, m[7] * gain, m[8], m[9] + offset + warmShift * 0.15,
      m[10] * gain, m[11] * gain, m[12] * gain, m[13], m[14] + offset - warmShift * 0.35,
      0, 0, 0, 1, 0,
    ]);
  }

  Widget _buildViewfinderOpticalFeed() {
    if (_pickedBytes != null) {
      return ColorFiltered(
        colorFilter: _buildExposureColorFilter(),
        child: Image.memory(
          _pickedBytes!,
          key: const Key('viewfinder_gallery_photo'),
          fit: BoxFit.cover,
        ),
      );
    }

    final controller = _cameraController;
    if (_cameraStatus == _CameraViewfinderStatus.ready &&
        controller != null &&
        controller.value.isInitialized) {
      final previewSize = controller.value.previewSize;
      final previewWidth =
          (previewSize != null && previewSize.height > 0) ? previewSize.height : 300.0;
      final previewHeight =
          (previewSize != null && previewSize.width > 0) ? previewSize.width : 400.0;

      return LayoutBuilder(
        builder: (context, constraints) {
          return GestureDetector(
            behavior: HitTestBehavior.opaque,
            onTapUp: (details) =>
                unawaited(_handleViewfinderTap(details, constraints.biggest)),
            child: ClipRect(
              child: ColorFiltered(
                colorFilter: _buildExposureColorFilter(),
                child: FittedBox(
                  fit: BoxFit.cover,
                  child: SizedBox(
                    width: previewWidth,
                    height: previewHeight,
                    child: CameraPreview(
                      controller,
                      key: const Key('viewfinder_live_camera_preview'),
                    ),
                  ),
                ),
              ),
            ),
          );
        },
      );
    }

    return _FrostedEmptyLensFallback(
      status: _cameraStatus,
      onPickGallery: () => unawaited(_pickFromGallery()),
      onRetryCamera: () =>
          unawaited(_initEmbeddedCamera(preferredIndex: _activeCameraIndex)),
    );
  }

  @override
  Widget build(BuildContext context) {
    final topInset = MediaQuery.paddingOf(context).top;
    final bottomInset = MediaQuery.paddingOf(context).bottom;
    final keyboardInset = MediaQuery.viewInsetsOf(context).bottom;
    final stock = _kFilmStocks[_selectedFilmIndex];
    final expDigits = widget.capturedCount.toString().padLeft(2, '0');
    final evSign = _exposureEv >= 0 ? '+' : '';
    final evText = '$evSign${_exposureEv.toStringAsFixed(1)} EV';
    final grainStrength =
        (0.18 + stock.grainBoost + _exposureEv.abs() * 0.20).clamp(0.18, 0.68);
    final isLiveCameraReady = _pickedBytes == null &&
        _cameraStatus == _CameraViewfinderStatus.ready &&
        _cameraController != null &&
        _cameraController!.value.isInitialized;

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
        // Layer 0: Pebbled Black Vulcanite Leatherette & Machined Anodized Camera Body
        const RepaintBoundary(
          child: CustomPaint(
            painter: _LeatheretteBackPainter(),
            size: Size.infinite,
          ),
        ),

        // Layer 1: Full-Height 3D Mechanical Camera Back Architecture
        Padding(
          padding: EdgeInsets.fromLTRB(
            14,
            topInset + 8,
            14,
            (keyboardInset > 0 ? keyboardInset : bottomInset) + 12,
          ),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              // ── TOP HARDWARE BAY: Twin Recessed Buttons + Giant 3D Ribbed Cylinder Wheel + Physical Slide Toggle ──
              SizedBox(
                key: const Key('camera_back_top_plate'),
                height: 92,
                child: Row(
                  crossAxisAlignment: CrossAxisAlignment.center,
                  children: [
                    // Left column: Twin recessed matte-black circular hardware buttons
                    SizedBox(
                      width: 60,
                      child: Column(
                        mainAxisAlignment: MainAxisAlignment.spaceBetween,
                        children: [
                          _RecessedRoundButton(
                            key: const Key('darkroom_close_btn'),
                            diameter: 42,
                            onTap: widget.isScanning
                                ? null
                                : () {
                                    HapticFeedback.selectionClick();
                                    widget.onCancel();
                                  },
                            child: Text(
                              '返回',
                              style: VestigeTokens.darkMicroLabel.copyWith(
                                fontSize: 9.0,
                                letterSpacing: 0.4,
                                color: VestigeTokens.ivoryText,
                              ),
                            ),
                          ),
                          Container(
                            key: const Key('camera_exp_counter'),
                            width: 42,
                            height: 42,
                            decoration: BoxDecoration(
                              shape: BoxShape.circle,
                              color: const Color(0xFF0A0A0C),
                              border: Border.all(
                                color: const Color(0x40D4AF6A),
                                width: 0.8,
                              ),
                              boxShadow: const [
                                BoxShadow(
                                  color: Color(0xCC000000),
                                  blurRadius: 6,
                                  offset: Offset(0, 2),
                                ),
                              ],
                            ),
                            alignment: Alignment.center,
                            child: Text(
                              expDigits,
                              style: VestigeTokens.darkArchivalMeta.copyWith(
                                fontSize: 12.0,
                                fontWeight: FontWeight.w600,
                                letterSpacing: 0.8,
                                color: const Color(0xFFF7E5C0),
                              ),
                            ),
                          ),
                        ],
                      ),
                    ),

                    const SizedBox(width: 10),

                    // Center: Giant 3D Horizontal Ribbed Cylinder Film Wheel
                    Expanded(
                      child: _HorizontalRibbedCylinderWheel(
                        key: const Key('darkroom_haptic_film_dial'),
                        phase: _filmWheelPhase,
                        onDragDelta: _handleFilmWheelDrag,
                        onStep: (dir) => _selectFilmIndex(
                          _selectedFilmIndex + dir,
                          phaseDelta: -dir * 0.72,
                        ),
                      ),
                    ),

                    const SizedBox(width: 10),

                    // Right: Physical 3D Vertical Slide Toggle (Vermilion-Orange Track + Black Puck)
                    _PhysicalSlideToggle(
                      key: const Key('darkroom_slide_toggle'),
                      isLiveMode: _slideLiveMode,
                      onChanged: _toggleSlideSwitch,
                    ),
                  ],
                ),
              ),

              const SizedBox(height: 10),

              // ── CENTER RECESSED 3D OPTICAL VIEWFINDER + EPHEMERAL HUDS + COLLAPSIBLE MEMO DRAWER ──
              Expanded(
                child: Container(
                  key: const Key('darkroom_anodized_viewfinder'),
                  padding: const EdgeInsets.all(5.5),
                  decoration: BoxDecoration(
                    borderRadius: BorderRadius.circular(14),
                    gradient: const LinearGradient(
                      begin: Alignment.topCenter,
                      end: Alignment.bottomCenter,
                      colors: [
                        Color(0xFF343235),
                        Color(0xFF19181A),
                        Color(0xFF0E0D0F),
                        Color(0xFF282629),
                      ],
                      stops: [0.0, 0.14, 0.86, 1.0],
                    ),
                    border: Border.all(
                      color: const Color(0x45706A62),
                      width: 0.9,
                    ),
                    boxShadow: const [
                      BoxShadow(
                        color: Color(0x4891887A),
                        offset: Offset(0, -0.8),
                        blurRadius: 0,
                      ),
                      BoxShadow(
                        color: Color(0xD6030304),
                        blurRadius: 18,
                        offset: Offset(0, 8),
                      ),
                    ],
                  ),
                  child: Container(
                    decoration: BoxDecoration(
                      color: const Color(0xFF060607),
                      borderRadius: BorderRadius.circular(10),
                      border: Border.all(
                        color: const Color(0xCC010102),
                        width: 1.5,
                      ),
                    ),
                    clipBehavior: Clip.antiAlias,
                    child: Stack(
                      fit: StackFit.expand,
                      children: [
                        // Embedded Live CameraPreview / Imported Gallery Photo / Frosted Empty Lens
                        _buildViewfinderOpticalFeed(),

                        // Procedural silver-halide film grain responsive to film stock & exposure wheel
                        IgnorePointer(
                          child: CustomPaint(
                            painter: _FilmGrainPainter(
                              intensity: grainStrength,
                              seed: (_exposureEv * 10).round() +
                                  _selectedFilmIndex * 7,
                            ),
                          ),
                        ),

                        // Subtle darkroom vignette
                        IgnorePointer(
                          child: DecoratedBox(
                            decoration: BoxDecoration(
                              gradient: RadialGradient(
                                center: Alignment.center,
                                radius: 0.95,
                                colors: [
                                  const Color(0x00000000),
                                  const Color(0x16B87D3B),
                                  const Color(0x96070709),
                                ],
                                stops: const [0.46, 0.80, 1.0],
                              ),
                            ),
                          ),
                        ),

                        // Cyan/violet AR multi-coating reflection
                        IgnorePointer(
                          child: CustomPaint(
                            painter: _OpticalCoatingPainter(),
                          ),
                        ),

                        // Rule-of-thirds + Rangefinder framelines
                        IgnorePointer(
                          child: CustomPaint(
                            painter: _RangefinderOpticsPainter(),
                          ),
                        ),

                        // Transient tap-to-focus brass reticle on live viewfinder
                        if (_focusPointNormalized != null && isLiveCameraReady)
                          IgnorePointer(
                            child: LayoutBuilder(
                              builder: (context, constraints) {
                                final fx = _focusPointNormalized!.dx *
                                    constraints.maxWidth;
                                final fy = _focusPointNormalized!.dy *
                                    constraints.maxHeight;
                                return Stack(
                                  children: [
                                    Positioned(
                                      left: fx - 22,
                                      top: fy - 22,
                                      child: Container(
                                        width: 44,
                                        height: 44,
                                        decoration: BoxDecoration(
                                          borderRadius:
                                              BorderRadius.circular(4),
                                          border: Border.all(
                                            color: VestigeTokens.shimmerGold,
                                            width: 1.2,
                                          ),
                                        ),
                                      ),
                                    ),
                                  ],
                                );
                              },
                            ),
                          ),

                        // Minimal optical hardware buttons inside top corners when live camera is active
                        if (isLiveCameraReady && !widget.isScanning)
                          Positioned(
                            top: 10,
                            left: 10,
                            child: _ViewfinderMicroIconButton(
                              key: const Key('viewfinder_flash_btn'),
                              active: _flashMode != FlashMode.off,
                              onTap: () => unawaited(_toggleFlashMode()),
                              painter: _FlashGlyphPainter(
                                active: _flashMode != FlashMode.off,
                              ),
                            ),
                          ),
                        if (isLiveCameraReady &&
                            _cameras.length > 1 &&
                            !widget.isScanning)
                          Positioned(
                            top: 10,
                            right: 10,
                            child: _ViewfinderMicroIconButton(
                              key: const Key('viewfinder_lens_switch_btn'),
                              active: false,
                              onTap: () => unawaited(_switchCameraLens()),
                              painter: const _LensFlipGlyphPainter(),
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
                                        ((t - 0.42) / 0.58).clamp(0.0, 1.0),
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

                        // Ephemeral Top Film Stock HUD (physical slide & clip, zero Opacity)
                        Positioned(
                          top: 14,
                          left: 20,
                          right: 20,
                          child: IgnorePointer(
                            child: SingleMotionBuilder(
                              value: _showFilmHud ? 1.0 : 0.0,
                              motion: VestigeTokens.snappyDetent,
                              builder: (context, progress, child) {
                                final p = progress.clamp(0.0, 1.0);
                                if (p <= 0.01) return const SizedBox.shrink();
                                return ClipRect(
                                  child: Align(
                                    alignment: Alignment.topCenter,
                                    heightFactor: p,
                                    child: Transform.translate(
                                      offset: Offset(0, (1.0 - p) * -14.0),
                                      child: child,
                                    ),
                                  ),
                                );
                              },
                              child: Column(
                                key: const Key('viewfinder_film_hud'),
                                mainAxisSize: MainAxisSize.min,
                                children: [
                                  Row(
                                    mainAxisAlignment: MainAxisAlignment.center,
                                    children: [
                                      for (int i = 0; i < 9; i++)
                                        Container(
                                          width: i == 4 ? 2.2 : 1.4,
                                          height: i == 4 ? 10 : 6,
                                          margin: const EdgeInsets.symmetric(
                                            horizontal: 3,
                                          ),
                                          color: i == 4
                                              ? VestigeTokens.ivoryText
                                              : VestigeTokens.ivoryText
                                                  .withValues(alpha: 0.35),
                                        ),
                                    ],
                                  ),
                                  const SizedBox(height: 6),
                                  Text(
                                    stock.frameCode,
                                    style:
                                        VestigeTokens.darkArchivalMeta.copyWith(
                                      fontSize: 8.5,
                                      letterSpacing: 1.8,
                                      color: VestigeTokens.shimmerGold,
                                    ),
                                  ),
                                  const SizedBox(height: 2),
                                  Text(
                                    stock.title,
                                    style:
                                        VestigeTokens.darkSectionTitle.copyWith(
                                      fontSize: 16,
                                      fontWeight: FontWeight.w600,
                                      letterSpacing: 2.6,
                                      color: VestigeTokens.ivoryText,
                                      shadows: const [
                                        Shadow(
                                          color: Color(0xCC000000),
                                          blurRadius: 10,
                                        ),
                                      ],
                                    ),
                                  ),
                                ],
                              ),
                            ),
                          ),
                        ),

                        // Ephemeral Right Vertical Exposure Tick HUD (physical slide & clip, zero Opacity)
                        Positioned(
                          right: 12,
                          top: 0,
                          bottom: 42,
                          child: IgnorePointer(
                            child: Center(
                              child: SingleMotionBuilder(
                                value: _showExposureHud ? 1.0 : 0.0,
                                motion: VestigeTokens.snappyDetent,
                                builder: (context, progress, child) {
                                  final p = progress.clamp(0.0, 1.0);
                                  if (p <= 0.01) return const SizedBox.shrink();
                                  return ClipRect(
                                    child: Align(
                                      alignment: Alignment.centerRight,
                                      widthFactor: p,
                                      child: Transform.translate(
                                        offset: Offset((1.0 - p) * 14.0, 0),
                                        child: child,
                                      ),
                                    ),
                                  );
                                },
                                child: Row(
                                  key: const Key('viewfinder_exposure_hud'),
                                  mainAxisSize: MainAxisSize.min,
                                  children: [
                                    Column(
                                      mainAxisSize: MainAxisSize.min,
                                      crossAxisAlignment:
                                          CrossAxisAlignment.end,
                                      children: [
                                        Text(
                                          '曝光',
                                          style: VestigeTokens.darkArchivalMeta
                                              .copyWith(
                                            fontSize: 8.5,
                                            letterSpacing: 1.5,
                                            color: VestigeTokens.parchmentMuted,
                                          ),
                                        ),
                                        const SizedBox(height: 2),
                                        Text(
                                          evText,
                                          style: VestigeTokens.darkArchivalMeta
                                              .copyWith(
                                            fontSize: 15,
                                            fontWeight: FontWeight.w600,
                                            letterSpacing: 1.0,
                                            color: const Color(0xFFFFC145),
                                            shadows: const [
                                              Shadow(
                                                color: Color(0xCC000000),
                                                blurRadius: 8,
                                              ),
                                            ],
                                          ),
                                        ),
                                      ],
                                    ),
                                    const SizedBox(width: 8),
                                    Column(
                                      mainAxisSize: MainAxisSize.min,
                                      children: [
                                        for (int i = 0; i < 9; i++)
                                          Container(
                                            width: i == 4 ? 10 : 5,
                                            height: i == 4 ? 2.2 : 1.4,
                                            margin: const EdgeInsets.symmetric(
                                              vertical: 3.5,
                                            ),
                                            color: i == 4
                                                ? const Color(0xFFFFC145)
                                                : VestigeTokens.ivoryText
                                                    .withValues(alpha: 0.42),
                                          ),
                                      ],
                                    ),
                                  ],
                                ),
                              ),
                            ),
                          ),
                        ),

                        // Scanning safelight wave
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
                                    '显影中…',
                                    style:
                                        VestigeTokens.darkMicroLabel.copyWith(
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

                        // Bottom Viewfinder Micro-Telemetry Strip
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
                                  Color(0x00070709),
                                  Color(0xD8070709),
                                ],
                              ),
                            ),
                            padding: const EdgeInsets.fromLTRB(9, 14, 9, 8),
                            child: Row(
                              children: [
                                Flexible(
                                  child: Container(
                                    padding: const EdgeInsets.symmetric(
                                      horizontal: 5.5,
                                      vertical: 2.5,
                                    ),
                                    decoration: BoxDecoration(
                                      borderRadius: BorderRadius.circular(3.5),
                                      border: Border.all(
                                        color: const Color(0x99F5A623),
                                        width: 0.85,
                                      ),
                                      color: const Color(0x40141008),
                                    ),
                                    child: Text(
                                      _pickedBytes != null
                                          ? '${stock.frameCode} · 相册'
                                          : '${stock.frameCode} · ${stock.title}',
                                      maxLines: 1,
                                      overflow: TextOverflow.ellipsis,
                                      style: VestigeTokens.darkArchivalMeta
                                          .copyWith(
                                        fontSize: 8.8,
                                        letterSpacing: 0.7,
                                        color: const Color(0xFFFFC145),
                                      ),
                                    ),
                                  ),
                                ),
                                const SizedBox(width: 6),
                                Text(
                                  evText,
                                  style:
                                      VestigeTokens.darkArchivalMeta.copyWith(
                                    fontSize: 8.8,
                                    letterSpacing: 0.5,
                                    color: VestigeTokens.parchmentMuted,
                                  ),
                                ),
                                const SizedBox(width: 6),
                                Text(
                                  stock.isoLabel,
                                  style:
                                      VestigeTokens.darkArchivalMeta.copyWith(
                                    fontSize: 8.8,
                                    letterSpacing: 0.5,
                                    color: VestigeTokens.ashLabel,
                                  ),
                                ),
                                const SizedBox(width: 8),
                                GestureDetector(
                                  key: const Key('darkroom_engine_capsule'),
                                  behavior: HitTestBehavior.opaque,
                                  onTap: widget.isScanning
                                      ? null
                                      : () {
                                          HapticFeedback.selectionClick();
                                          widget.onOpenApiConfig();
                                        },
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
                                          boxShadow: [
                                            BoxShadow(
                                              color: (widget.hasApiKey
                                                      ? VestigeTokens
                                                          .emeraldLive
                                                      : VestigeTokens
                                                          .shimmerGold)
                                                  .withValues(alpha: 0.72),
                                              blurRadius: 6,
                                              spreadRadius: 0.8,
                                            ),
                                          ],
                                        ),
                                      ),
                                      const SizedBox(width: 5),
                                      Text(
                                        widget.hasApiKey ? '云端' : '本地',
                                        style: VestigeTokens.darkArchivalMeta
                                            .copyWith(
                                          fontSize: 9.0,
                                          letterSpacing: 0.8,
                                          color: VestigeTokens.parchmentMuted,
                                        ),
                                      ),
                                    ],
                                  ),
                                ),
                              ],
                            ),
                          ),
                        ),

                        // Collapsible Handwritten Cotton Memo Slip physically unfolding from brass hatch (zero Opacity)
                        Positioned(
                          left: 8,
                          right: 8,
                          bottom: 8,
                          child: SingleMotionBuilder(
                            value: _memoDrawerOpen ? 1.0 : 0.0,
                            motion: VestigeTokens.snappyDetent,
                            builder: (context, openProgress, child) {
                              final p = openProgress.clamp(0.0, 1.0);
                              if (p <= 0.01) return const SizedBox.shrink();
                              final inv = 1.0 - p;
                              final unfoldMatrix = Matrix4.identity()
                                ..setEntry(3, 2, 0.0014)
                                ..rotateX(inv * -0.42);
                              return IgnorePointer(
                                ignoring: !_memoDrawerOpen,
                                child: ClipRect(
                                  child: Align(
                                    alignment: Alignment.bottomCenter,
                                    heightFactor: p,
                                    child: Transform(
                                      alignment: Alignment.bottomCenter,
                                      transform: unfoldMatrix,
                                      child: child,
                                    ),
                                  ),
                                ),
                              );
                            },
                            child: _ExpandedFilmMemoSlip(
                              controller: _noteController,
                              focusNode: _noteFocus,
                              locationLabel: _selectedLocation,
                              isScanning: widget.isScanning,
                              quickTags: quickTags,
                              onChanged: () => setState(() {}),
                              onSelectTag: (text, loc) =>
                                  _applyPromptChip(text, location: loc),
                              onCollapse: () => _toggleMemoDrawer(false),
                            ),
                          ),
                        ),
                      ],
                    ),
                  ),
                ),
              ),

              const SizedBox(height: 10),

              // ── INLAID BRUSHED-BRASS FILM BOX COVER WINDOW (COLLAPSIBLE MEMO LATCH) ──
              _BrassFilmBoxMemoWindow(
                key: const Key('camera_memo_holder'),
                noteText: _noteController.text.trim(),
                locationLabel: _selectedLocation,
                isExpanded: _memoDrawerOpen,
                onTap: () => _toggleMemoDrawer(),
              ),

              const SizedBox(height: 12),

              // ── BOTTOM TRI-HARDWARE CONTROL DECK: Rocker Switch + Oversized Crosshair Shutter + Vertical Exposure Wheel ──
              SizedBox(
                key: const Key('camera_bottom_control_deck'),
                height: 102,
                child: Row(
                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                  crossAxisAlignment: CrossAxisAlignment.center,
                  children: [
                    // Left: 3D Mechanical Dual-State Rocker Switch (相册 / 实拍)
                    _MechanicalRockerSwitch(
                      key: const Key('darkroom_mode_rocker'),
                      isCameraMode: _rockerCameraMode,
                      onSelectMode: _handleRockerToggle,
                    ),

                    // Center: Oversized Recessed Mechanical Brass/Ivory Crosshair Shutter Button
                    _OversizedCrosshairShutter(
                      key: const Key('darkroom_develop_btn'),
                      isBusy: widget.isScanning,
                      onPressed: () => unawaited(_submit()),
                    ),

                    // Right: Vertical 3D Ribbed Cylinder Exposure/Mood Wheel
                    _VerticalRibbedExposureWheel(
                      key: const Key('darkroom_exposure_wheel'),
                      phase: _exposureWheelPhase,
                      onDragDelta: _handleExposureWheelDrag,
                      onStep: (dir) => _handleExposureWheelDrag(-dir * 28.0),
                    ),
                  ],
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }
}

/// Recessed matte-black circular hardware button sitting in a deep milled well.
class _RecessedRoundButton extends StatefulWidget {
  const _RecessedRoundButton({
    super.key,
    required this.diameter,
    required this.child,
    required this.onTap,
  });

  final double diameter;
  final Widget child;
  final VoidCallback? onTap;

  @override
  State<_RecessedRoundButton> createState() => _RecessedRoundButtonState();
}

class _RecessedRoundButtonState extends State<_RecessedRoundButton> {
  bool _pressed = false;

  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onTapDown: widget.onTap == null ? null : (_) => setState(() => _pressed = true),
      onTapUp: widget.onTap == null
          ? null
          : (_) {
              setState(() => _pressed = false);
              widget.onTap!();
            },
      onTapCancel: () {
        if (_pressed) setState(() => _pressed = false);
      },
      child: Container(
        width: widget.diameter,
        height: widget.diameter,
        padding: const EdgeInsets.all(2.5),
        decoration: const BoxDecoration(
          shape: BoxShape.circle,
          color: Color(0xFF070708),
          boxShadow: [
            BoxShadow(
              color: Color(0x38FFFFFF),
              offset: Offset(0, 0.8),
              blurRadius: 0.5,
            ),
          ],
        ),
        child: AnimatedScale(
          duration: const Duration(milliseconds: 90),
          scale: _pressed ? 0.92 : 1.0,
          child: Container(
            decoration: BoxDecoration(
              shape: BoxShape.circle,
              gradient: const LinearGradient(
                begin: Alignment.topLeft,
                end: Alignment.bottomRight,
                colors: [
                  Color(0xFF3A393E),
                  Color(0xFF212024),
                  Color(0xFF141316),
                ],
              ),
              border: Border.all(
                color: const Color(0x38FFFFFF),
                width: 0.7,
              ),
              boxShadow: const [
                BoxShadow(
                  color: Color(0xAA000000),
                  blurRadius: 5,
                  offset: Offset(0, 2),
                ),
              ],
            ),
            alignment: Alignment.center,
            child: widget.child,
          ),
        ),
      ),
    );
  }
}

/// Giant 3D Horizontal Ribbed Cylinder Wheel modeled after `(Not Boring) Camera`.
/// True cylindrical cos(theta) foreshortening, specular light ridge, deep grooves,
/// and machined left/right metal bearing sockets.
class _HorizontalRibbedCylinderWheel extends StatelessWidget {
  const _HorizontalRibbedCylinderWheel({
    super.key,
    required this.phase,
    required this.onDragDelta,
    required this.onStep,
  });

  final double phase;
  final ValueChanged<double> onDragDelta;
  final ValueChanged<int> onStep;

  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onHorizontalDragUpdate: (d) => onDragDelta(d.delta.dx),
      onTapUp: (details) {
        final box = context.findRenderObject() as RenderBox?;
        if (box == null) return;
        final localX = details.localPosition.dx;
        onStep(localX >= box.size.width / 2 ? 1 : -1);
      },
      child: Container(
        height: 76,
        padding: const EdgeInsets.symmetric(horizontal: 5, vertical: 5),
        decoration: BoxDecoration(
          borderRadius: BorderRadius.circular(14),
          color: const Color(0xFF060608),
          border: Border.all(
            color: const Color(0x33FFFFFF),
            width: 0.7,
          ),
          boxShadow: const [
            BoxShadow(
              color: Color(0xCC000000),
              blurRadius: 8,
              offset: Offset(0, 3),
            ),
          ],
        ),
        child: ClipRRect(
          borderRadius: BorderRadius.circular(10),
          child: CustomPaint(
            painter: _HorizontalCylinderPainter(phase: phase),
            size: Size.infinite,
          ),
        ),
      ),
    );
  }
}

class _HorizontalCylinderPainter extends CustomPainter {
  const _HorizontalCylinderPainter({required this.phase});

  final double phase;

  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty) return;
    final rect = Offset.zero & size;
    final w = size.width;
    final h = size.height;

    // 1. Base cylindrical body gradient: Gunmetal Brushed Titanium × Warm Brass Specular
    // Harmonizes with the Leica M6 × Teenage Engineering collector's walnut/brass/leather palette
    canvas.drawRect(
      rect,
      Paint()
        ..shader = const LinearGradient(
          begin: Alignment.centerLeft,
          end: Alignment.centerRight,
          colors: [
            Color(0xFF131519),
            Color(0xFF3A3E45),
            Color(0xFF7A7D82),
            Color(0xFFC8C4BA),
            Color(0xFF83858A),
            Color(0xFF3A3E45),
            Color(0xFF131519),
          ],
          stops: [0.0, 0.14, 0.34, 0.50, 0.68, 0.86, 1.0],
        ).createShader(rect),
    );

    // Subtle horizontal brushed titanium grain lines
    final brushLight = Paint()
      ..color = const Color(0x14FFF4DE)
      ..strokeWidth = 0.55;
    final brushDark = Paint()
      ..color = const Color(0x18090A0C)
      ..strokeWidth = 0.55;
    for (double y = 4.0; y < h - 4.0; y += 3.2) {
      canvas.drawLine(
        Offset(0, y),
        Offset(w, y),
        ((y * 10).round().isEven) ? brushLight : brushDark,
      );
    }

    // 2. True 3D cylindrical foreshortened ribs (-pi/2 .. +pi/2)
    const int ribCount = 16;
    const double stepAngle = math.pi / ribCount;
    final double wrappedPhase = phase % stepAngle;

    for (int i = -1; i <= ribCount + 1; i++) {
      final theta = -math.pi / 2 + i * stepAngle + wrappedPhase;
      if (theta < -math.pi / 2 || theta > math.pi / 2) continue;

      final sinT = math.sin(theta);
      final cosT = math.cos(theta).clamp(0.0, 1.0);
      final x = w * 0.5 + sinT * (w * 0.5);
      final ribWidth = (w * 0.5) * stepAngle * cosT * 0.44;

      if (ribWidth < 0.8) continue;

      // Deep machined mechanical shadow groove (#0C0D10) on left edge of rib
      canvas.drawRRect(
        RRect.fromRectAndRadius(
          Rect.fromCenter(
            center: Offset(x - ribWidth * 0.62, h * 0.5),
            width: math.max(1.2, ribWidth * 0.68),
            height: h * 0.80,
          ),
          const Radius.circular(2.2),
        ),
        Paint()
          ..color = const Color(0xFF0C0D10).withValues(
            alpha: (0.42 + 0.50 * cosT).clamp(0.0, 0.92),
          ),
      );

      // Raised 3D gunmetal titanium rib crown catching warm-cool key light
      final ribRect = Rect.fromCenter(
        center: Offset(x + ribWidth * 0.16, h * 0.5),
        width: math.max(1.1, ribWidth * 0.88),
        height: h * 0.76,
      );
      canvas.drawRRect(
        RRect.fromRectAndRadius(ribRect, const Radius.circular(2.0)),
        Paint()
          ..shader = LinearGradient(
            begin: Alignment.topCenter,
            end: Alignment.bottomCenter,
            colors: [
              Color.lerp(
                const Color(0xFF3A3E45),
                const Color(0xFFE0DACB),
                (cosT * cosT).clamp(0.0, 1.0),
              )!
                  .withValues(alpha: (0.35 + 0.58 * cosT * cosT).clamp(0.0, 0.92)),
              Color.lerp(
                const Color(0xFF2B2E34),
                const Color(0xFFC8C4BA),
                cosT,
              )!
                  .withValues(alpha: (0.28 + 0.48 * cosT).clamp(0.0, 0.80)),
              const Color(0xFF1A1C21).withValues(alpha: 0.45),
            ],
            stops: const [0.0, 0.42, 1.0],
          ).createShader(ribRect),
      );
    }

    // 3. Broad horizontal studio softbox specular reflection band with warm brass kiss
    canvas.drawRect(
      rect,
      Paint()
        ..shader = const LinearGradient(
          begin: Alignment.topCenter,
          end: Alignment.bottomCenter,
          colors: [
            Color(0x66060709),
            Color(0x3AF7EDD8),
            Color(0x0EFFFFFF),
            Color(0x520C0D10),
            Color(0x9607080A),
          ],
          stops: [0.0, 0.19, 0.44, 0.82, 1.0],
        ).createShader(rect),
    );

    // 4. Precision Center Alignment Index Line (Leica Crimson #B83B2E × Antique Brass)
    // Produces a realistic metallic specular sweep modulated by cylinder rotation phase.
    final centerX = w * 0.5;
    final sweepPos = (math.sin(phase * 2.4) * 0.5 + 0.5).clamp(0.0, 1.0);
    final sweepY = h * (0.14 + sweepPos * 0.72);

    // Subtle recessed groove flanking the center index line
    canvas.drawLine(
      Offset(centerX - 1.5, h * 0.08),
      Offset(centerX - 1.5, h * 0.92),
      Paint()
        ..color = const Color(0xAA0C0D10)
        ..strokeWidth = 1.0,
    );
    canvas.drawLine(
      Offset(centerX + 1.5, h * 0.08),
      Offset(centerX + 1.5, h * 0.92),
      Paint()
        ..color = const Color(0x55E1C386)
        ..strokeWidth = 0.7,
    );

    // Leica crimson precision index hairline with moving metallic glint
    final indexRect = Rect.fromLTWH(centerX - 1.1, h * 0.08, 2.2, h * 0.84);
    canvas.drawRRect(
      RRect.fromRectAndRadius(indexRect, const Radius.circular(1.0)),
      Paint()
        ..shader = LinearGradient(
          begin: Alignment.topCenter,
          end: Alignment.bottomCenter,
          colors: const [
            Color(0xFF7D2219),
            Color(0xFFB83B2E),
            Color(0xFFE6A47E),
            Color(0xFFB83B2E),
            Color(0xFF6B1C14),
          ],
          stops: [
            0.0,
            (sweepPos - 0.16).clamp(0.05, 0.82),
            sweepPos.clamp(0.12, 0.88),
            (sweepPos + 0.16).clamp(0.18, 0.95),
            1.0,
          ],
        ).createShader(indexRect),
    );
    // Tiny specular sparkle traveling along the Leica index line during rotation
    canvas.drawCircle(
      Offset(centerX, sweepY),
      2.0,
      Paint()
        ..color = const Color(0xCCFFEBD0)
        ..maskFilter = const MaskFilter.blur(BlurStyle.normal, 2.0),
    );

    // 5. Deep cylindrical curvature side occlusion
    canvas.drawRect(
      rect,
      Paint()
        ..shader = const LinearGradient(
          begin: Alignment.centerLeft,
          end: Alignment.centerRight,
          colors: [
            Color(0xD808090B),
            Color(0x00000000),
            Color(0x00000000),
            Color(0xD808090B),
          ],
          stops: [0.0, 0.15, 0.85, 1.0],
        ).createShader(rect),
    );

    // 6. Machined Antique Brushed Brass bearing seats on left & right walls
    // Echoes the warm brass exposure wheel at bottom right
    final leftBearingRect = Rect.fromLTWH(0, h * 0.12, 4.2, h * 0.76);
    final rightBearingRect = Rect.fromLTWH(w - 4.2, h * 0.12, 4.2, h * 0.76);
    final bearingShader = const LinearGradient(
      begin: Alignment.topCenter,
      end: Alignment.bottomCenter,
      colors: [
        VestigeTokens.brassPlaqueDark,
        VestigeTokens.brassPlaqueLight,
        VestigeTokens.brassPlaqueMid,
        VestigeTokens.brassPlaqueDark,
      ],
      stops: [0.0, 0.28, 0.65, 1.0],
    );
    canvas.drawRRect(
      RRect.fromRectAndRadius(leftBearingRect, const Radius.circular(1.5)),
      Paint()..shader = bearingShader.createShader(leftBearingRect),
    );
    canvas.drawRRect(
      RRect.fromRectAndRadius(rightBearingRect, const Radius.circular(1.5)),
      Paint()..shader = bearingShader.createShader(rightBearingRect),
    );
  }

  @override
  bool shouldRepaint(covariant _HorizontalCylinderPainter oldDelegate) {
    return (oldDelegate.phase - phase).abs() > 0.001;
  }
}

/// Top-Right Physical 3D Mechanical Vertical Slide Toggle modeled after
/// `(Not Boring) Camera`'s red-orange recessed slot + matte-black 3D slider puck.
class _PhysicalSlideToggle extends StatelessWidget {
  const _PhysicalSlideToggle({
    super.key,
    required this.isLiveMode,
    required this.onChanged,
  });

  final bool isLiveMode;
  final ValueChanged<bool> onChanged;

  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onTap: () => onChanged(!isLiveMode),
      onVerticalDragEnd: (details) {
        final v = details.primaryVelocity ?? 0.0;
        if (v > 60) {
          onChanged(true);
        } else if (v < -60) {
          onChanged(false);
        }
      },
      child: SingleMotionBuilder(
        value: isLiveMode ? 1.0 : 0.0,
        motion: VestigeTokens.snappyDetent,
        builder: (context, slide, _) {
          final t = slide.clamp(0.0, 1.0);
          return Container(
            width: 52,
            height: 86,
            padding: const EdgeInsets.all(3.5),
            decoration: BoxDecoration(
              borderRadius: BorderRadius.circular(26),
              color: const Color(0xFF070709),
              border: Border.all(
                color: const Color(0x36FFFFFF),
                width: 0.75,
              ),
              boxShadow: const [
                BoxShadow(
                  color: Color(0xCC000000),
                  blurRadius: 8,
                  offset: Offset(0, 3),
                ),
              ],
            ),
            child: ClipRRect(
              borderRadius: BorderRadius.circular(22),
              child: Stack(
                children: [
                  // Recessed vermilion-orange track (illuminated when slid down into Live/Album mode)
                  Positioned.fill(
                    child: DecoratedBox(
                      decoration: BoxDecoration(
                        gradient: LinearGradient(
                          begin: Alignment.topCenter,
                          end: Alignment.bottomCenter,
                          colors: [
                            Color.lerp(
                              const Color(0xFF1A191C),
                              const Color(0xFFFF4A1C),
                              t,
                            )!,
                            Color.lerp(
                              const Color(0xFF121114),
                              const Color(0xFFD9320F),
                              t,
                            )!,
                          ],
                        ),
                      ),
                    ),
                  ),

                  // Upper label visible when puck slides down
                  Positioned(
                    top: 10,
                    left: 0,
                    right: 0,
                    child: Center(
                      child: Text(
                        '实拍',
                        style: VestigeTokens.darkMicroLabel.copyWith(
                          fontSize: 9.0,
                          fontWeight: FontWeight.w600,
                          letterSpacing: 0.6,
                          color: VestigeTokens.ivoryText
                              .withValues(alpha: 0.25 + t * 0.75),
                        ),
                      ),
                    ),
                  ),

                  // Lower label visible when puck is at top (Gallery mode)
                  Positioned(
                    bottom: 10,
                    left: 0,
                    right: 0,
                    child: Center(
                      child: Text(
                        '相册',
                        style: VestigeTokens.darkMicroLabel.copyWith(
                          fontSize: 9.0,
                          letterSpacing: 0.6,
                          color: VestigeTokens.shimmerGold
                              .withValues(alpha: 0.90 - t * 0.65),
                        ),
                      ),
                    ),
                  ),

                  // Chunky 3D matte-black circular physical slider puck
                  Positioned(
                    top: t * 34.0,
                    left: 0,
                    right: 0,
                    child: Container(
                      width: 45,
                      height: 45,
                      decoration: BoxDecoration(
                        shape: BoxShape.circle,
                        gradient: const LinearGradient(
                          begin: Alignment.topLeft,
                          end: Alignment.bottomRight,
                          colors: [
                            Color(0xFF3E3D42),
                            Color(0xFF222125),
                            Color(0xFF100F12),
                          ],
                        ),
                        border: Border.all(
                          color: const Color(0x45FFFFFF),
                          width: 0.85,
                        ),
                        boxShadow: const [
                          BoxShadow(
                            color: Color(0xCC000000),
                            blurRadius: 7,
                            offset: Offset(0, 3),
                          ),
                        ],
                      ),
                      child: Center(
                        child: Container(
                          width: 14,
                          height: 2.2,
                          decoration: BoxDecoration(
                            borderRadius: BorderRadius.circular(1.5),
                            color: Color.lerp(
                              VestigeTokens.shimmerGold,
                              const Color(0xFFFF6B3D),
                              t,
                            ),
                          ),
                        ),
                      ),
                    ),
                  ),
                ],
              ),
            ),
          );
        },
      ),
    );
  }
}

/// Collapsible inlaid brushed-brass Film Box Cover Window sitting cleanly along
/// the bottom bezel of the camera back. Tapping opens the cotton story memo slip.
class _BrassFilmBoxMemoWindow extends StatelessWidget {
  const _BrassFilmBoxMemoWindow({
    super.key,
    required this.noteText,
    required this.locationLabel,
    required this.isExpanded,
    required this.onTap,
  });

  final String noteText;
  final String locationLabel;
  final bool isExpanded;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final hasNote = noteText.isNotEmpty;
    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onTap: onTap,
      child: Container(
        height: 42,
        padding: const EdgeInsets.all(2.8),
        decoration: BoxDecoration(
          borderRadius: BorderRadius.circular(7),
          gradient: const LinearGradient(
            begin: Alignment.topLeft,
            end: Alignment.bottomRight,
            colors: [
              VestigeTokens.brassPlaqueLight,
              VestigeTokens.brassPlaqueMid,
              VestigeTokens.brassPlaqueDark,
            ],
          ),
          boxShadow: const [
            BoxShadow(
              color: Color(0xBB040303),
              blurRadius: 10,
              offset: Offset(0, 4),
            ),
          ],
        ),
        child: Container(
          decoration: BoxDecoration(
            borderRadius: BorderRadius.circular(4.5),
            color: hasNote
                ? VestigeTokens.kraftMemoPaper
                : const Color(0xFF181617),
            border: Border.all(
              color: const Color(0x55000000),
              width: 0.8,
            ),
          ),
          padding: const EdgeInsets.symmetric(horizontal: 10),
          child: Row(
            children: [
              Container(
                width: 4.5,
                height: 4.5,
                decoration: BoxDecoration(
                  shape: BoxShape.circle,
                  color: hasNote
                      ? VestigeTokens.cinnabarSeal
                      : VestigeTokens.shimmerGold,
                ),
              ),
              const SizedBox(width: 8),
              Text(
                '手记',
                style: VestigeTokens.microLabel.copyWith(
                  fontSize: 9.5,
                  fontWeight: FontWeight.w600,
                  letterSpacing: 1.4,
                  color: hasNote
                      ? VestigeTokens.antiqueBrassDeep
                      : VestigeTokens.shimmerGold,
                ),
              ),
              const SizedBox(width: 8),
              Container(
                width: 0.7,
                height: 14,
                color: hasNote
                    ? VestigeTokens.paperBorder
                    : const Color(0x33F2EDE4),
              ),
              const SizedBox(width: 8),
              Expanded(
                child: Text(
                  hasNote ? noteText : '添加手记',
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: VestigeTokens.microLabel.copyWith(
                    fontSize: 11,
                    letterSpacing: 0.6,
                    color: hasNote
                        ? VestigeTokens.inkDeep
                        : VestigeTokens.parchmentMuted.withValues(alpha: 0.75),
                  ),
                ),
              ),
              const SizedBox(width: 6),
              Text(
                isExpanded ? '收起' : '展开',
                style: VestigeTokens.darkArchivalMeta.copyWith(
                  fontSize: 9.0,
                  letterSpacing: 1.0,
                  color: hasNote
                      ? VestigeTokens.antiqueBrassDeep
                      : VestigeTokens.shimmerGold,
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

/// Expanded handwritten cotton/kraft memo slip sliding out of the brass film-box hatch.
class _ExpandedFilmMemoSlip extends StatelessWidget {
  const _ExpandedFilmMemoSlip({
    required this.controller,
    required this.focusNode,
    required this.locationLabel,
    required this.isScanning,
    required this.quickTags,
    required this.onChanged,
    required this.onSelectTag,
    required this.onCollapse,
  });

  final TextEditingController controller;
  final FocusNode focusNode;
  final String locationLabel;
  final bool isScanning;
  final List<(String, String, String)> quickTags;
  final VoidCallback onChanged;
  final void Function(String text, String location) onSelectTag;
  final VoidCallback onCollapse;

  @override
  Widget build(BuildContext context) {
    return Container(
      key: const Key('camera_memo_drawer_slip'),
      decoration: BoxDecoration(
        color: VestigeTokens.kraftMemoPaper,
        borderRadius: BorderRadius.circular(6),
        border: Border.all(
          color: const Color(0xFFCBBBA0),
          width: 1.0,
        ),
        boxShadow: const [
          BoxShadow(
            color: Color(0xCC040303),
            blurRadius: 20,
            offset: Offset(0, -4),
          ),
        ],
      ),
      padding: const EdgeInsets.fromLTRB(14, 11, 14, 11),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Text(
                '手记',
                style: VestigeTokens.microLabel.copyWith(
                  fontSize: 10,
                  fontWeight: FontWeight.w600,
                  letterSpacing: 1.6,
                  color: VestigeTokens.antiqueBrassDeep,
                ),
              ),
              const Spacer(),
              if (locationLabel.isNotEmpty) ...[
                Text(
                  locationLabel,
                  style: VestigeTokens.archivalMeta.copyWith(
                    fontSize: 9,
                    color: VestigeTokens.stoneMuted,
                  ),
                ),
                const SizedBox(width: 10),
              ],
              GestureDetector(
                key: const Key('camera_memo_collapse_btn'),
                behavior: HitTestBehavior.opaque,
                onTap: onCollapse,
                child: Text(
                  '完成',
                  style: VestigeTokens.microLabel.copyWith(
                    fontSize: 10.5,
                    fontWeight: FontWeight.w600,
                    color: VestigeTokens.cinnabarSeal,
                  ),
                ),
              ),
            ],
          ),
          const SizedBox(height: 6),
          Container(height: 0.65, color: VestigeTokens.paperBorder),
          const SizedBox(height: 8),
          Stack(
            children: [
              if (controller.text.isEmpty)
                IgnorePointer(
                  child: Text(
                    '写下这一刻…',
                    style: VestigeTokens.poeticCaption.copyWith(
                      fontSize: 13.0,
                      height: 1.6,
                      color: VestigeTokens.stoneMuted.withValues(alpha: 0.78),
                    ),
                  ),
                ),
              EditableText(
                key: const Key('darkroom_note_input'),
                controller: controller,
                focusNode: focusNode,
                style: VestigeTokens.poeticCaption.copyWith(
                  fontSize: 13.5,
                  height: 1.6,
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
          Container(height: 0.65, color: VestigeTokens.paperBorder),
          const SizedBox(height: 7),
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
    );
  }
}

/// Bottom-Left 3D Mechanical Dual-State Rocker Switch (相册导入 / 实拍)
/// inspired by `(Not Boring) Camera`'s recessed pill zoom rocker.
class _MechanicalRockerSwitch extends StatelessWidget {
  const _MechanicalRockerSwitch({
    super.key,
    required this.isCameraMode,
    required this.onSelectMode,
  });

  final bool isCameraMode;
  final ValueChanged<bool> onSelectMode;

  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onTap: () => onSelectMode(!isCameraMode),
      child: SingleMotionBuilder(
        value: isCameraMode ? 1.0 : 0.0,
        motion: VestigeTokens.snappyDetent,
        builder: (context, pos, _) {
          final t = pos.clamp(0.0, 1.0);
          return Container(
            width: 58,
            height: 92,
            padding: const EdgeInsets.all(4),
            decoration: BoxDecoration(
              borderRadius: BorderRadius.circular(29),
              color: const Color(0xFF070709),
              border: Border.all(
                color: const Color(0x30FFFFFF),
                width: 0.75,
              ),
              boxShadow: const [
                BoxShadow(
                  color: Color(0xCC000000),
                  blurRadius: 10,
                  offset: Offset(0, 4),
                ),
              ],
            ),
            child: Stack(
              children: [
                // Top position indicator dot (相册)
                Positioned(
                  top: 12,
                  left: 0,
                  right: 0,
                  child: Center(
                    child: Container(
                      width: 5,
                      height: 5,
                      decoration: BoxDecoration(
                        shape: BoxShape.circle,
                        color: VestigeTokens.shimmerGold
                            .withValues(alpha: 0.25 + (1.0 - t) * 0.75),
                      ),
                    ),
                  ),
                ),

                // Bottom position indicator dot (实拍)
                Positioned(
                  bottom: 12,
                  left: 0,
                  right: 0,
                  child: Center(
                    child: Container(
                      width: 5,
                      height: 5,
                      decoration: BoxDecoration(
                        shape: BoxShape.circle,
                        color: const Color(0xFFFF6B3D)
                            .withValues(alpha: 0.25 + t * 0.75),
                      ),
                    ),
                  ),
                ),

                // Sliding 3D tactile rocker cap
                Positioned(
                  top: t * 34.0,
                  left: 0,
                  right: 0,
                  child: Container(
                    width: 50,
                    height: 50,
                    decoration: BoxDecoration(
                      shape: BoxShape.circle,
                      gradient: const LinearGradient(
                        begin: Alignment.topLeft,
                        end: Alignment.bottomRight,
                        colors: [
                          Color(0xFF3E3D43),
                          Color(0xFF232227),
                          Color(0xFF131216),
                        ],
                      ),
                      border: Border.all(
                        color: const Color(0x45FFFFFF),
                        width: 0.8,
                      ),
                      boxShadow: const [
                        BoxShadow(
                          color: Color(0xCC000000),
                          blurRadius: 7,
                          offset: Offset(0, 3),
                        ),
                      ],
                    ),
                    alignment: Alignment.center,
                    child: Text(
                      isCameraMode ? '实拍' : '相册',
                      style: VestigeTokens.darkMicroLabel.copyWith(
                        fontSize: 10.5,
                        fontWeight: FontWeight.w600,
                        letterSpacing: 0.8,
                        color: VestigeTokens.ivoryText,
                      ),
                    ),
                  ),
                ),
              ],
            ),
          );
        },
      ),
    );
  }
}

/// Bottom-Center Oversized Recessed Mechanical Brass/Ivory Crosshair Shutter Button
/// directly inspired by `(Not Boring) Camera`'s massive ceramic-ivory `+` shutter.
class _OversizedCrosshairShutter extends StatefulWidget {
  const _OversizedCrosshairShutter({
    super.key,
    required this.isBusy,
    required this.onPressed,
  });

  final bool isBusy;
  final VoidCallback onPressed;

  @override
  State<_OversizedCrosshairShutter> createState() =>
      _OversizedCrosshairShutterState();
}

class _OversizedCrosshairShutterState extends State<_OversizedCrosshairShutter> {
  bool _pressed = false;

  void _onDown(TapDownDetails _) {
    if (widget.isBusy) return;
    setState(() => _pressed = true);
    HapticFeedback.lightImpact();
  }

  void _onUp(TapUpDetails _) {
    if (widget.isBusy) return;
    setState(() => _pressed = false);
    HapticFeedback.mediumImpact();
    widget.onPressed();
  }

  void _onCancel() {
    if (_pressed) setState(() => _pressed = false);
  }

  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onTapDown: _onDown,
      onTapUp: _onUp,
      onTapCancel: _onCancel,
      child: SingleMotionBuilder(
        value: _pressed ? 1.0 : 0.0,
        motion: VestigeTokens.shutterPress,
        builder: (context, press, _) {
          final p = press.clamp(0.0, 1.12);
          final capScale = 1.0 - p * 0.075;
          final capSinkY = p * 2.8;

          return Container(
            width: 96,
            height: 96,
            padding: const EdgeInsets.all(6.5),
            decoration: BoxDecoration(
              shape: BoxShape.circle,
              // Deep milled circular metal socket with brushed antique-brass rim
              gradient: const LinearGradient(
                begin: Alignment.topLeft,
                end: Alignment.bottomRight,
                colors: [
                  Color(0xFF0A090B),
                  Color(0xFF1A181A),
                  Color(0xFF070708),
                ],
              ),
              border: Border.all(
                color: const Color(0x66D4AF6A),
                width: 1.2,
              ),
              boxShadow: const [
                BoxShadow(
                  color: Color(0xDD000000),
                  blurRadius: 16,
                  offset: Offset(0, 6),
                ),
                BoxShadow(
                  color: Color(0x28D4AF6A),
                  blurRadius: 18,
                ),
              ],
            ),
            child: Transform.translate(
              offset: Offset(0, capSinkY),
              child: Transform.scale(
                scale: capScale,
                child: Container(
                  decoration: BoxDecoration(
                    shape: BoxShape.circle,
                    gradient: RadialGradient(
                      center: const Alignment(-0.26, -0.30),
                      radius: 0.92,
                      colors: widget.isBusy
                          ? const [
                              Color(0xFFD6C9B0),
                              Color(0xFFA89A82),
                              Color(0xFF7B6F5D),
                            ]
                          : const [
                              Color(0xFFFFFBF2),
                              Color(0xFFEDE6D8),
                              Color(0xFFCFC4B0),
                            ],
                      stops: const [0.0, 0.62, 1.0],
                    ),
                    border: Border.all(
                      color: const Color(0xCCFFFDF6),
                      width: 1.1,
                    ),
                    boxShadow: [
                      BoxShadow(
                        color: Color.fromARGB(
                          (170 + p * 60).round().clamp(0, 235),
                          0,
                          0,
                          0,
                        ),
                        blurRadius: 10 - p * 4,
                        offset: Offset(0, 4 - p * 2),
                      ),
                    ],
                  ),
                  child: Center(
                    child: SizedBox(
                      width: 28,
                      height: 28,
                      child: CustomPaint(
                        painter: _ShutterCrosshairPainter(
                          color: widget.isBusy
                              ? VestigeTokens.cinnabarSeal
                              : const Color(0xFF3A352E),
                        ),
                      ),
                    ),
                  ),
                ),
              ),
            ),
          );
        },
      ),
    );
  }
}

class _ShutterCrosshairPainter extends CustomPainter {
  const _ShutterCrosshairPainter({required this.color});

  final Color color;

  @override
  void paint(Canvas canvas, Size size) {
    final p = Paint()
      ..color = color
      ..strokeWidth = 2.0
      ..strokeCap = StrokeCap.round;
    final cx = size.width / 2;
    final cy = size.height / 2;
    canvas.drawLine(Offset(cx, 2), Offset(cx, size.height - 2), p);
    canvas.drawLine(Offset(2, cy), Offset(size.width - 2, cy), p);
  }

  @override
  bool shouldRepaint(covariant _ShutterCrosshairPainter oldDelegate) {
    return oldDelegate.color != color;
  }
}

/// Bottom-Right Vertical 3D Ribbed Cylinder Exposure/Mood Wheel modeled after
/// `(Not Boring) Camera`'s glowing amber-orange vertical ribbed wheel.
class _VerticalRibbedExposureWheel extends StatelessWidget {
  const _VerticalRibbedExposureWheel({
    super.key,
    required this.phase,
    required this.onDragDelta,
    required this.onStep,
  });

  final double phase;
  final ValueChanged<double> onDragDelta;
  final ValueChanged<int> onStep;

  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onVerticalDragUpdate: (d) => onDragDelta(d.delta.dy),
      onTapUp: (details) {
        final box = context.findRenderObject() as RenderBox?;
        if (box == null) return;
        final localY = details.localPosition.dy;
        onStep(localY < box.size.height / 2 ? 1 : -1);
      },
      child: Container(
        width: 58,
        height: 92,
        padding: const EdgeInsets.symmetric(horizontal: 4.5, vertical: 4.5),
        decoration: BoxDecoration(
          borderRadius: BorderRadius.circular(14),
          color: const Color(0xFF070709),
          border: Border.all(
            color: const Color(0x36FFFFFF),
            width: 0.75,
          ),
          boxShadow: const [
            BoxShadow(
              color: Color(0xCC000000),
              blurRadius: 10,
              offset: Offset(0, 4),
            ),
            BoxShadow(
              color: Color(0x2EFF9E0B),
              blurRadius: 14,
            ),
          ],
        ),
        child: ClipRRect(
          borderRadius: BorderRadius.circular(10),
          child: CustomPaint(
            painter: _VerticalCylinderPainter(phase: phase),
            size: Size.infinite,
          ),
        ),
      ),
    );
  }
}

class _VerticalCylinderPainter extends CustomPainter {
  const _VerticalCylinderPainter({required this.phase});

  final double phase;

  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty) return;
    final rect = Offset.zero & size;
    final w = size.width;
    final h = size.height;

    // Warm burnished amber-orange cylinder body gradient
    canvas.drawRect(
      rect,
      Paint()
        ..shader = const LinearGradient(
          begin: Alignment.topCenter,
          end: Alignment.bottomCenter,
          colors: [
            Color(0xFF7D3200),
            Color(0xFFD96B00),
            Color(0xFFFFAD0D),
            Color(0xFFFFC13B),
            Color(0xFFE07400),
            Color(0xFF702900),
          ],
          stops: [0.0, 0.18, 0.42, 0.56, 0.82, 1.0],
        ).createShader(rect),
    );

    // True 3D vertical cylindrical foreshortened horizontal ribs (-pi/2 .. +pi/2)
    const int ribCount = 12;
    const double stepAngle = math.pi / ribCount;
    final double wrappedPhase = phase % stepAngle;

    for (int i = -1; i <= ribCount + 1; i++) {
      final phi = -math.pi / 2 + i * stepAngle + wrappedPhase;
      if (phi < -math.pi / 2 || phi > math.pi / 2) continue;

      final sinP = math.sin(phi);
      final cosP = math.cos(phi).clamp(0.0, 1.0);
      final y = h * 0.5 + sinP * (h * 0.5);
      final ribH = (h * 0.5) * stepAngle * cosP * 0.44;
      if (ribH < 0.7) continue;

      // Deep groove shadow
      canvas.drawRRect(
        RRect.fromRectAndRadius(
          Rect.fromCenter(
            center: Offset(w * 0.5, y - ribH * 0.62),
            width: w * 0.84,
            height: math.max(1.1, ribH * 0.62),
          ),
          const Radius.circular(2),
        ),
        Paint()
          ..color = Color.fromARGB(
            (150 * (0.35 + 0.65 * cosP)).round().clamp(0, 195),
            92,
            32,
            0,
          ),
      );

      // Specular golden rib ridge
      canvas.drawRRect(
        RRect.fromRectAndRadius(
          Rect.fromCenter(
            center: Offset(w * 0.5, y + ribH * 0.16),
            width: w * 0.80,
            height: math.max(0.9, ribH * 0.84),
          ),
          const Radius.circular(1.8),
        ),
        Paint()
          ..color = Color.fromARGB(
            (125 * (cosP * cosP)).round().clamp(0, 155),
            255,
            240,
            188,
          ),
      );
    }

    // Horizontal cylindrical side shading (left specular highlight -> right shadow)
    canvas.drawRect(
      rect,
      Paint()
        ..shader = const LinearGradient(
          begin: Alignment.centerLeft,
          end: Alignment.centerRight,
          colors: [
            Color(0x552B0F00),
            Color(0x38FFF5CC),
            Color(0x00FFFFFF),
            Color(0x55260C00),
          ],
          stops: [0.0, 0.25, 0.65, 1.0],
        ).createShader(rect),
    );

    // Top & bottom deep cylinder curvature occlusion
    canvas.drawRect(
      rect,
      Paint()
        ..shader = const LinearGradient(
          begin: Alignment.topCenter,
          end: Alignment.bottomCenter,
          colors: [
            Color(0xB8210A00),
            Color(0x00000000),
            Color(0x00000000),
            Color(0xB8210A00),
          ],
          stops: [0.0, 0.16, 0.84, 1.0],
        ).createShader(rect),
    );
  }

  @override
  bool shouldRepaint(covariant _VerticalCylinderPainter oldDelegate) {
    return (oldDelegate.phase - phase).abs() > 0.001;
  }
}

/// Procedural silver-halide film grain overlay modulated by the exposure/mood wheel.
class _FilmGrainPainter extends CustomPainter {
  const _FilmGrainPainter({
    required this.intensity,
    required this.seed,
  });

  final double intensity;
  final int seed;

  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty || intensity <= 0.05) return;
    final lightDot = Paint()
      ..color = Color.fromARGB((intensity * 36).round().clamp(0, 48), 255, 245, 224);
    final darkDot = Paint()
      ..color = Color.fromARGB((intensity * 42).round().clamp(0, 56), 12, 10, 8);

    const int count = 90;
    for (int i = 0; i < count; i++) {
      final h1 = ((i * 73 + seed * 19 + 31) % 997) / 997.0;
      final h2 = ((i * 137 + seed * 43 + 17) % 991) / 991.0;
      final pt = Offset(h1 * size.width, h2 * size.height);
      canvas.drawCircle(pt, (i % 2 == 0) ? 0.9 : 0.65, i.isEven ? lightDot : darkDot);
    }
  }

  @override
  bool shouldRepaint(covariant _FilmGrainPainter oldDelegate) {
    return oldDelegate.intensity != intensity || oldDelegate.seed != seed;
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
            Color(0xFF1C1B1E),
            VestigeTokens.leatheretteBlack,
            Color(0xFF0A090B),
          ],
        ).createShader(rect),
    );

    final lightGrain = Paint()..color = const Color(0x0AFFFFFF);
    final darkGrain = Paint()..color = const Color(0x1A000000);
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

    // Subtle machined body edge bevel lines
    final seam = Paint()
      ..color = const Color(0x22D4AF6A)
      ..strokeWidth = 0.7;
    canvas.drawLine(const Offset(5, 0), Offset(5, size.height), seam);
    canvas.drawLine(
      Offset(size.width - 5, 0),
      Offset(size.width - 5, size.height),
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
    // Subtle rule-of-thirds viewfinder grid lines (like (Not Boring) Camera)
    final gridPaint = Paint()
      ..color = const Color(0x20F2EDE4)
      ..strokeWidth = 0.6;
    canvas.drawLine(
      Offset(size.width / 3, 0),
      Offset(size.width / 3, size.height),
      gridPaint,
    );
    canvas.drawLine(
      Offset(size.width * 2 / 3, 0),
      Offset(size.width * 2 / 3, size.height),
      gridPaint,
    );
    canvas.drawLine(
      Offset(0, size.height / 3),
      Offset(size.width, size.height / 3),
      gridPaint,
    );
    canvas.drawLine(
      Offset(0, size.height * 2 / 3),
      Offset(size.width, size.height * 2 / 3),
      gridPaint,
    );

    final brass = Paint()
      ..color = const Color(0x88D4AF6A)
      ..strokeWidth = 0.9
      ..style = PaintingStyle.stroke;

    const m = 14.0;
    const len = 16.0;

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
      Offset(m, size.height - m - 24),
      Offset(m + len, size.height - m - 24),
      brass,
    );
    canvas.drawLine(
      Offset(m, size.height - m - 24),
      Offset(m, size.height - m - 24 - len),
      brass,
    );

    canvas.drawLine(
      Offset(size.width - m, size.height - m - 24),
      Offset(size.width - m - len, size.height - m - 24),
      brass,
    );
    canvas.drawLine(
      Offset(size.width - m, size.height - m - 24),
      Offset(size.width - m, size.height - m - 24 - len),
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

/// Restrained frosted-glass darkroom empty-lens fallback shown when no camera
/// hardware is available, camera permission is denied, or in widget tests.
class _FrostedEmptyLensFallback extends StatelessWidget {
  const _FrostedEmptyLensFallback({
    required this.status,
    required this.onPickGallery,
    required this.onRetryCamera,
  });

  final _CameraViewfinderStatus status;
  final VoidCallback onPickGallery;
  final VoidCallback onRetryCamera;

  @override
  Widget build(BuildContext context) {
    final String statusLabel;
    switch (status) {
      case _CameraViewfinderStatus.initializing:
        statusLabel = '取景中…';
      case _CameraViewfinderStatus.permissionDenied:
        statusLabel = '无相机权限';
      case _CameraViewfinderStatus.unavailable:
      case _CameraViewfinderStatus.ready:
        statusLabel = '无镜头';
    }

    return Container(
      key: const Key('viewfinder_empty_lens_fallback'),
      decoration: const BoxDecoration(
        gradient: RadialGradient(
          center: Alignment(0.0, -0.10),
          radius: 0.90,
          colors: [
            Color(0xFF282422),
            Color(0xFF171516),
            Color(0xFF0A090B),
          ],
          stops: [0.0, 0.56, 1.0],
        ),
      ),
      child: Stack(
        fit: StackFit.expand,
        children: [
          // Subtle frosted optical glass sheen
          const IgnorePointer(
            child: DecoratedBox(
              decoration: BoxDecoration(
                gradient: LinearGradient(
                  begin: Alignment.topLeft,
                  end: Alignment.bottomRight,
                  colors: [
                    Color(0x16F2EDE4),
                    Color(0x05D4AF6A),
                    Color(0x120A090B),
                  ],
                ),
              ),
            ),
          ),

          // Concentric brushed-brass & dark glass lens barrel geometry
          const IgnorePointer(
            child: CustomPaint(
              painter: _EmptyLensOpticsPainter(),
            ),
          ),

          // Restrained center optical readout + gallery import trigger
          Center(
            child: Padding(
              padding: const EdgeInsets.only(bottom: 12),
              child: Column(
                mainAxisSize: MainAxisSize.min,
                children: [
                  const SizedBox(height: 124),
                  Text(
                    statusLabel,
                    style: VestigeTokens.darkMicroLabel.copyWith(
                      fontSize: 10.5,
                      letterSpacing: 2.0,
                      color: VestigeTokens.parchmentMuted.withValues(alpha: 0.82),
                    ),
                  ),
                  const SizedBox(height: 14),
                  Row(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      GestureDetector(
                        key: const Key('viewfinder_empty_gallery_btn'),
                        behavior: HitTestBehavior.opaque,
                        onTap: onPickGallery,
                        child: Container(
                          padding: const EdgeInsets.symmetric(
                            horizontal: 14,
                            vertical: 7,
                          ),
                          decoration: BoxDecoration(
                            borderRadius: BorderRadius.circular(18),
                            color: const Color(0xCC181512),
                            border: Border.all(
                              color: VestigeTokens.shimmerGold
                                  .withValues(alpha: 0.55),
                              width: 0.85,
                            ),
                            boxShadow: const [
                              BoxShadow(
                                color: Color(0x88000000),
                                blurRadius: 8,
                                offset: Offset(0, 3),
                              ),
                            ],
                          ),
                          child: Text(
                            '相册',
                            style: VestigeTokens.darkMicroLabel.copyWith(
                              fontSize: 10.0,
                              letterSpacing: 1.4,
                              color: VestigeTokens.ivoryText,
                            ),
                          ),
                        ),
                      ),
                      if (status == _CameraViewfinderStatus.permissionDenied) ...[
                        const SizedBox(width: 10),
                        GestureDetector(
                          key: const Key('viewfinder_retry_camera_btn'),
                          behavior: HitTestBehavior.opaque,
                          onTap: onRetryCamera,
                          child: Container(
                            padding: const EdgeInsets.symmetric(
                              horizontal: 12,
                              vertical: 7,
                            ),
                            decoration: BoxDecoration(
                              borderRadius: BorderRadius.circular(18),
                              color: const Color(0x99121114),
                              border: Border.all(
                                color: VestigeTokens.parchmentMuted
                                    .withValues(alpha: 0.35),
                                width: 0.8,
                              ),
                            ),
                            child: Text(
                              '重试',
                              style: VestigeTokens.darkMicroLabel.copyWith(
                                fontSize: 10.0,
                                letterSpacing: 1.2,
                                color: VestigeTokens.parchmentMuted,
                              ),
                            ),
                          ),
                        ),
                      ],
                    ],
                  ),
                ],
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _EmptyLensOpticsPainter extends CustomPainter {
  const _EmptyLensOpticsPainter();

  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty) return;
    final center = Offset(size.width / 2, (size.height - 28) / 2 - 18);
    final baseR = math.min(size.width, size.height) * 0.23;

    // Outer frosted lens ring
    canvas.drawCircle(
      center,
      baseR * 1.18,
      Paint()
        ..color = const Color(0x1FD4AF6A)
        ..style = PaintingStyle.stroke
        ..strokeWidth = 0.8,
    );
    // Mid barrel ring
    canvas.drawCircle(
      center,
      baseR * 0.78,
      Paint()
        ..color = const Color(0x1CF2EDE4)
        ..style = PaintingStyle.stroke
        ..strokeWidth = 0.7,
    );
    // Inner glass element specular glow
    canvas.drawCircle(
      center,
      baseR * 0.52,
      Paint()
        ..shader = RadialGradient(
          center: const Alignment(-0.35, -0.35),
          radius: 0.9,
          colors: const [
            Color(0x2262D6C8),
            Color(0x12D4AF6A),
            Color(0x00000000),
          ],
        ).createShader(Rect.fromCircle(center: center, radius: baseR * 0.52)),
    );
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}

/// Compact recessed smoked-glass circular icon button inside the optical viewfinder.
class _ViewfinderMicroIconButton extends StatelessWidget {
  const _ViewfinderMicroIconButton({
    super.key,
    required this.active,
    required this.onTap,
    required this.painter,
  });

  final bool active;
  final VoidCallback onTap;
  final CustomPainter painter;

  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onTap: onTap,
      child: Container(
        width: 30,
        height: 30,
        decoration: BoxDecoration(
          shape: BoxShape.circle,
          color: active ? const Color(0xCC2A1F0D) : const Color(0x990C0B0E),
          border: Border.all(
            color: active
                ? VestigeTokens.shimmerGold.withValues(alpha: 0.75)
                : const Color(0x3CF2EDE4),
            width: 0.8,
          ),
        ),
        alignment: Alignment.center,
        child: SizedBox(
          width: 14,
          height: 14,
          child: CustomPaint(painter: painter),
        ),
      ),
    );
  }
}

class _FlashGlyphPainter extends CustomPainter {
  const _FlashGlyphPainter({required this.active});

  final bool active;

  @override
  void paint(Canvas canvas, Size size) {
    final color = active ? const Color(0xFFFFC145) : VestigeTokens.ivoryText;
    final p = Paint()
      ..color = color
      ..style = PaintingStyle.stroke
      ..strokeWidth = 1.3
      ..strokeJoin = StrokeJoin.round
      ..strokeCap = StrokeCap.round;

    final path = Path()
      ..moveTo(size.width * 0.58, size.height * 0.08)
      ..lineTo(size.width * 0.24, size.height * 0.54)
      ..lineTo(size.width * 0.52, size.height * 0.54)
      ..lineTo(size.width * 0.42, size.height * 0.92)
      ..lineTo(size.width * 0.76, size.height * 0.46)
      ..lineTo(size.width * 0.48, size.height * 0.46)
      ..close();
    canvas.drawPath(path, p);

    if (!active) {
      canvas.drawLine(
        Offset(size.width * 0.14, size.height * 0.14),
        Offset(size.width * 0.86, size.height * 0.86),
        Paint()
          ..color = VestigeTokens.parchmentMuted.withValues(alpha: 0.75)
          ..strokeWidth = 1.2
          ..strokeCap = StrokeCap.round,
      );
    }
  }

  @override
  bool shouldRepaint(covariant _FlashGlyphPainter oldDelegate) =>
      oldDelegate.active != active;
}

class _LensFlipGlyphPainter extends CustomPainter {
  const _LensFlipGlyphPainter();

  @override
  void paint(Canvas canvas, Size size) {
    final p = Paint()
      ..color = VestigeTokens.ivoryText
      ..style = PaintingStyle.stroke
      ..strokeWidth = 1.25
      ..strokeCap = StrokeCap.round;

    final rect = Rect.fromLTWH(
      size.width * 0.14,
      size.height * 0.14,
      size.width * 0.72,
      size.height * 0.72,
    );
    canvas.drawArc(rect, -math.pi * 0.85, math.pi * 0.72, false, p);
    canvas.drawArc(rect, math.pi * 0.15, math.pi * 0.72, false, p);

    // Small directional arrowheads
    canvas.drawLine(
      Offset(size.width * 0.74, size.height * 0.20),
      Offset(size.width * 0.84, size.height * 0.34),
      p,
    );
    canvas.drawLine(
      Offset(size.width * 0.26, size.height * 0.80),
      Offset(size.width * 0.16, size.height * 0.66),
      p,
    );
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}
