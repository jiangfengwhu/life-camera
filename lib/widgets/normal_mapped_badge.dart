import 'dart:async';
import 'dart:math' as math;
import 'dart:ui' as ui;

import 'package:flutter/foundation.dart';
import 'package:flutter/scheduler.dart';
import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_shaders/flutter_shaders.dart';
import 'package:motor/motor.dart';
import 'package:sensors_plus/sensors_plus.dart';

import '../models/moment_models.dart';
import '../theme/vestige_tokens.dart';

/// Shared cache for decoded 2D Albedo + Tangent-Space Normal Map GPU textures.
class BadgeTextureCache {
  static final Map<String, ui.Image> _cache = {};
  static final Map<String, Future<ui.Image>> _inFlight = {};

  static ui.Image? getSync(String assetPath) => _cache[assetPath];

  static Future<ui.Image> load(String assetPath) {
    final existing = _cache[assetPath];
    if (existing != null) return Future.value(existing);
    final pending = _inFlight[assetPath];
    if (pending != null) return pending;

    final future = _decode(assetPath);
    _inFlight[assetPath] = future;
    return future;
  }

  static Future<ui.Image> _decode(String assetPath) async {
    final data = await rootBundle.load(assetPath);
    final codec = await ui.instantiateImageCodec(data.buffer.asUint8List());
    final frame = await codec.getNextFrame();
    _cache[assetPath] = frame.image;
    _inFlight.remove(assetPath);
    return frame.image;
  }
}

/// Reusable physical 3D medallion alias for [NormalMappedBadge], preserving
/// strict 1:1 circular geometry, extruded 3D side wall thickness, dynamic
/// directional cast shadow, and calibrated GLSL PBR lighting.
typedef Physical3DMedallion = NormalMappedBadge;

/// Core 3D Physical Medallion widget (`NormalMappedBadge` / `Physical3DMedallion`).
///
/// Combines:
/// - True `Matrix4` 3D perspective tilt (`setEntry(3, 2, 0.0014)`) driven by
///   `motor` 2.0 `MotionController<Offset>`, gyroscope/accelerometer & touch drag
/// - Multi-layered 3D extruded coin/wax-seal side wall thickness (`_ExtrudedRimPainter`)
///   dynamically revealed as the medallion tilts
/// - Dynamic physical Directional Cast Shadow + Contact Ambient Occlusion
/// - `flutter_shaders` (`badge_pbr.frag`) for calibrated 18K gold / porcelain /
///   obsidian / prismatic thin-film PBR lighting
/// - Strict 1:1 circular geometry (`SizedBox.square` + `AspectRatio(aspectRatio: 1.0)`)
class NormalMappedBadge extends StatefulWidget {
  const NormalMappedBadge({
    super.key,
    required this.moment,
    this.size = 180,
    this.patina = PatinaStage.firstCast,
    this.interactive = true,
    this.enableGyroscope = false,
    this.externalTilt = Offset.zero,
    this.revealFlash = 0.0,
    this.onTap,
    this.onTiltChanged,
    this.elevationDepth = 1.0,
  });

  final CloudMomentSpec moment;
  final double size;
  final PatinaStage patina;
  final bool interactive;
  final bool enableGyroscope;
  final Offset externalTilt;
  final double revealFlash;
  final VoidCallback? onTap;
  final ValueChanged<Offset>? onTiltChanged;

  /// Scales physical coin extrusion thickness & cast shadow offset (default 1.0).
  final double elevationDepth;

  @override
  State<NormalMappedBadge> createState() => _NormalMappedBadgeState();
}

class _NormalMappedBadgeState extends State<NormalMappedBadge>
    with TickerProviderStateMixin {
  late final MotionController<Offset> _tiltController;
  late final Ticker _ticker;
  final ValueNotifier<double> _time = ValueNotifier<double>(0.0);

  ui.Image? _albedo;
  ui.Image? _normal;
  StreamSubscription<AccelerometerEvent>? _sensorSub;
  bool _isDragging = false;

  @override
  void initState() {
    super.initState();
    _tiltController = MotionController<Offset>(
      motion: VestigeTokens.tactileTilt,
      vsync: this,
      converter: MotionConverter.offset,
      initialValue: widget.externalTilt,
    );
    _tiltController.addListener(_notifyTiltChanged);

    _ticker = createTicker((elapsed) {
      final t = elapsed.inMicroseconds / 1000000.0;
      _time.value = t;
      // Gentle living museum specular drift when user isn't actively tilting
      if (!_isDragging &&
          !widget.enableGyroscope &&
          widget.externalTilt == Offset.zero) {
        final idle = Offset(
          math.sin(t * 0.85) * 0.24,
          math.cos(t * 0.62) * 0.18,
        );
        _tiltController.value = Offset.lerp(_tiltController.value, idle, 0.06)!;
      }
    })
      ..start();

    _loadTextures();
    _bindSensorsIfRequested();
  }

  void _notifyTiltChanged() {
    widget.onTiltChanged?.call(_tiltController.value);
  }

  @override
  void didUpdateWidget(covariant NormalMappedBadge oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.moment.albedoAsset != widget.moment.albedoAsset ||
        oldWidget.moment.normalAsset != widget.moment.normalAsset) {
      _loadTextures();
    }
    if (oldWidget.externalTilt != widget.externalTilt && !_isDragging) {
      _tiltController.animateTo(widget.externalTilt);
    }
  }

  void _loadTextures() {
    _albedo = BadgeTextureCache.getSync(widget.moment.albedoAsset);
    _normal = BadgeTextureCache.getSync(widget.moment.normalAsset);
    if (_albedo != null && _normal != null) return;

    Future.wait([
      BadgeTextureCache.load(widget.moment.albedoAsset),
      BadgeTextureCache.load(widget.moment.normalAsset),
    ]).then((images) {
      if (!mounted) return;
      setState(() {
        _albedo = images[0];
        _normal = images[1];
      });
    }).catchError((_) {});
  }

  void _bindSensorsIfRequested() {
    if (!widget.enableGyroscope || kIsWeb) return;
    if (defaultTargetPlatform != TargetPlatform.iOS &&
        defaultTargetPlatform != TargetPlatform.android) {
      return;
    }
    try {
      _sensorSub = accelerometerEventStream().listen(
        (event) {
          if (_isDragging || !mounted) return;
          final tx = (event.x / 6.5).clamp(-1.0, 1.0);
          final ty = ((event.y - 4.0) / 6.5).clamp(-1.0, 1.0);
          _tiltController.animateTo(Offset(tx, ty));
        },
        onError: (_) {},
      );
    } catch (_) {
      // Gracefully ignore sensor unavailability on emulators/desktop
    }
  }

  void _handleLocalPointer(Offset localPosition) {
    final nx = ((localPosition.dx / widget.size) * 2.0 - 1.0).clamp(-1.0, 1.0);
    final ny = ((localPosition.dy / widget.size) * 2.0 - 1.0).clamp(-1.0, 1.0);
    _tiltController.animateTo(Offset(nx, ny));
  }

  void _resetTilt() {
    _isDragging = false;
    _tiltController.animateTo(widget.externalTilt);
  }

  @override
  void dispose() {
    _sensorSub?.cancel();
    _ticker.dispose();
    _tiltController.removeListener(_notifyTiltChanged);
    _tiltController.dispose();
    _time.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    Widget badgeCore = AnimatedBuilder(
      animation: _tiltController,
      builder: (context, _) {
        final tilt = _tiltController.value;
        final tiltMag = math.min(1.0, tilt.distance);
        final depth = widget.elevationDepth.clamp(0.4, 1.6);

        // True 3D perspective matrix with calibrated 0.0014 depth foreshortening
        final matrix = Matrix4.identity()
          ..setEntry(3, 2, 0.0014)
          ..rotateX(-tilt.dy * 0.34)
          ..rotateY(tilt.dx * 0.34);

        // Physical cast shadow shifts opposite to light/tilt direction
        final shadowDx = -tilt.dx * (widget.size * 0.065) * depth;
        final shadowDy =
            -tilt.dy * (widget.size * 0.065) * depth + widget.size * 0.042 * depth;
        final castBlur = widget.size * (0.13 + tiltMag * 0.06) * depth;
        final contactBlur = widget.size * 0.045;

        return Center(
          child: SizedBox.square(
            dimension: widget.size,
            child: AspectRatio(
              aspectRatio: 1.0,
              child: Stack(
                alignment: Alignment.center,
                clipBehavior: Clip.none,
                children: [
                  // Layer 1: Ground-plane Directional Cast Shadow (reacts opposite to 3D tilt)
                  Transform.translate(
                    offset: Offset(shadowDx, shadowDy),
                    child: Container(
                      width: widget.size * 0.84,
                      height: widget.size * 0.84,
                      decoration: BoxDecoration(
                        shape: BoxShape.circle,
                        boxShadow: [
                          BoxShadow(
                            color: const Color(0x700A0908),
                            blurRadius: castBlur,
                            spreadRadius: -widget.size * 0.02,
                          ),
                          BoxShadow(
                            color: widget.moment.rarity.glowColor.withValues(
                              alpha: 0.14 + widget.patina.shaderValue * 0.10,
                            ),
                            blurRadius: widget.size * 0.22,
                          ),
                        ],
                      ),
                    ),
                  ),

                  // Layer 2: Tight Contact Ambient Occlusion directly under coin base
                  Transform.translate(
                    offset: Offset(
                      -tilt.dx * (widget.size * 0.018) * depth,
                      -tilt.dy * (widget.size * 0.018) * depth +
                          widget.size * 0.020 * depth,
                    ),
                    child: Container(
                      width: widget.size * 0.87,
                      height: widget.size * 0.87,
                      decoration: BoxDecoration(
                        shape: BoxShape.circle,
                        boxShadow: [
                          BoxShadow(
                            color: const Color(0x88080706),
                            blurRadius: contactBlur,
                            spreadRadius: 0.5,
                          ),
                        ],
                      ),
                    ),
                  ),

                  // Layer 3 & 4: 3D Extruded Solid Coin Rim + Front GLSL PBR Face
                  Transform(
                    alignment: Alignment.center,
                    transform: matrix,
                    child: Stack(
                      alignment: Alignment.center,
                      clipBehavior: Clip.none,
                      children: [
                        // 3D Extruded Coin / Wax-Seal Side Wall Thickness
                        Positioned.fill(
                          child: CustomPaint(
                            painter: _ExtrudedMedallionRimPainter(
                              rarity: widget.moment.rarity,
                              tilt: tilt,
                              thickness: (widget.size * 0.048 * depth)
                                  .clamp(2.0, 10.5),
                            ),
                          ),
                        ),

                        // Front Real-Time GLSL Normal Map PBR Surface (strict 1:1 circle)
                        ClipOval(
                          child: SizedBox.square(
                            dimension: widget.size,
                            child: _albedo != null && _normal != null
                                ? ShaderBuilder(
                                    assetKey: 'shaders/badge_pbr.frag',
                                    (context, shader, child) {
                                      return CustomPaint(
                                        size: Size.square(widget.size),
                                        painter: _BadgePbrPainter(
                                          shader: shader,
                                          albedo: _albedo!,
                                          normal: _normal!,
                                          tilt: tilt,
                                          timeListenable: _time,
                                          rarity:
                                              widget.moment.rarity.shaderIndex,
                                          patina: widget.patina.shaderValue,
                                          revealFlash: widget.revealFlash,
                                        ),
                                      );
                                    },
                                    child: Image.asset(
                                      widget.moment.albedoAsset,
                                      width: widget.size,
                                      height: widget.size,
                                      fit: BoxFit.cover,
                                    ),
                                  )
                                : Image.asset(
                                    widget.moment.albedoAsset,
                                    width: widget.size,
                                    height: widget.size,
                                    fit: BoxFit.cover,
                                    errorBuilder: (_, _, _) => Container(
                                      width: widget.size * 0.84,
                                      height: widget.size * 0.84,
                                      decoration: BoxDecoration(
                                        shape: BoxShape.circle,
                                        border: Border.all(
                                          color: widget.moment.rarity.glowColor
                                              .withValues(alpha: 0.45),
                                          width: 1.2,
                                        ),
                                        color: VestigeTokens.velvetStage,
                                      ),
                                    ),
                                  ),
                          ),
                        ),
                      ],
                    ),
                  ),
                ],
              ),
            ),
          ),
        );
      },
    );

    if (!widget.interactive && widget.onTap == null) {
      return badgeCore;
    }

    return MouseRegion(
      onHover: widget.interactive
          ? (event) {
              _isDragging = true;
              _handleLocalPointer(event.localPosition);
            }
          : null,
      onExit: widget.interactive ? (_) => _resetTilt() : null,
      child: GestureDetector(
        behavior: HitTestBehavior.translucent,
        onTap: widget.onTap,
        onPanStart: widget.interactive
            ? (details) {
                _isDragging = true;
                _handleLocalPointer(details.localPosition);
              }
            : null,
        onPanUpdate: widget.interactive
            ? (details) => _handleLocalPointer(details.localPosition)
            : null,
        onPanEnd: widget.interactive ? (_) => _resetTilt() : null,
        onPanCancel: widget.interactive ? _resetTilt : null,
        child: badgeCore,
      ),
    );
  }
}

/// Renders a physically convincing 3D extruded coin/seal side wall behind the
/// medallion face by stacking micro-offset metallic/porcelain slices along the
/// inverse 3D tilt vector with directional rim speculars and milled reeding.
class _ExtrudedMedallionRimPainter extends CustomPainter {
  const _ExtrudedMedallionRimPainter({
    required this.rarity,
    required this.tilt,
    required this.thickness,
  });

  final RarityTier rarity;
  final Offset tilt;
  final double thickness;

  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty) return;
    final center = Offset(size.width / 2, size.height / 2);
    // Match the sculpted medallion outer radius inside the 512x512 texture (228/256 ~= 0.89)
    final radius = (size.shortestSide / 2) * 0.892;

    // Slight resting downward thickness + dynamic extrusion driven by 3D tilt
    final totalDx = -tilt.dx * thickness * 1.15;
    final totalDy = -tilt.dy * thickness * 1.15 + thickness * 0.34;
    final layers = thickness >= 6.0 ? 8 : 5;

    final palette = _rimColorsForRarity(rarity);

    for (int i = layers; i >= 1; i--) {
      final frac = i / layers;
      final sliceCenter = Offset(
        center.dx + totalDx * frac,
        center.dy + totalDy * frac,
      );
      final sliceRect = Rect.fromCircle(center: sliceCenter, radius: radius);

      // Darken deeper rear slices for realistic cylindrical depth shading
      final depthShade = 1.0 - frac * 0.34;
      final gradient = SweepGradient(
        startAngle: 0,
        endAngle: math.pi * 2,
        transform: GradientRotation(tilt.dx * 0.9 - 0.65),
        colors: [
          _scaleBrightness(palette.$1, depthShade),
          _scaleBrightness(palette.$2, depthShade),
          _scaleBrightness(palette.$3, depthShade),
          _scaleBrightness(palette.$2, depthShade * 0.92),
          _scaleBrightness(palette.$1, depthShade),
        ],
        stops: const [0.0, 0.25, 0.52, 0.78, 1.0],
      );

      final paint = Paint()
        ..shader = gradient.createShader(sliceRect)
        ..style = PaintingStyle.fill;
      canvas.drawCircle(sliceCenter, radius, paint);
    }

    // Milled coin reeding / fine brushed edge catchlight on the outermost rim slice
    if (size.shortestSide >= 56 &&
        (rarity == RarityTier.gilded || rarity == RarityTier.prismatic)) {
      final midCenter = Offset(
        center.dx + totalDx * 0.55,
        center.dy + totalDy * 0.55,
      );
      final reedPaint = Paint()
        ..color = rarity == RarityTier.gilded
            ? const Color(0x55FFF0C8)
            : const Color(0x55E4EEFF)
        ..strokeWidth = 0.85
        ..style = PaintingStyle.stroke;

      const ticks = 48;
      for (int t = 0; t < ticks; t++) {
        final a = (t / ticks) * math.pi * 2;
        final cosA = math.cos(a);
        final sinA = math.sin(a);
        // Only draw reeding ticks on the exposed side of the coin wall
        if (cosA * totalDx + sinA * totalDy < 0) continue;
        final p1 = Offset(
          center.dx + cosA * (radius - 0.4),
          center.dy + sinA * (radius - 0.4),
        );
        final p2 = Offset(
          midCenter.dx + cosA * (radius - 0.4),
          midCenter.dy + sinA * (radius - 0.4),
        );
        canvas.drawLine(p1, p2, reedPaint);
      }
    }

    // Crisp micro specular rim bevel along the front-facing metallic lip
    final lipPaint = Paint()
      ..shader = LinearGradient(
        begin: Alignment(-0.7 - tilt.dx * 0.4, -0.7 - tilt.dy * 0.4),
        end: Alignment(0.7 - tilt.dx * 0.4, 0.7 - tilt.dy * 0.4),
        colors: [
          palette.$3.withValues(alpha: 0.75),
          const Color(0x00FFFFFF),
          palette.$2.withValues(alpha: 0.45),
        ],
      ).createShader(Rect.fromCircle(center: center, radius: radius))
      ..style = PaintingStyle.stroke
      ..strokeWidth = (size.shortestSide * 0.012).clamp(0.7, 1.8);
    canvas.drawCircle(center, radius, lipPaint);
  }

  (Color, Color, Color) _rimColorsForRarity(RarityTier tier) {
    switch (tier) {
      case RarityTier.vellum:
        return (
          const Color(0xFFCBBBA4),
          const Color(0xFF9B8B75),
          const Color(0xFFF0E6D6),
        );
      case RarityTier.gilded:
        return (
          const Color(0xFFD6AE5C),
          const Color(0xFF8C6626),
          const Color(0xFFFFE5A3),
        );
      case RarityTier.obsidian:
        return (
          const Color(0xFF394446),
          const Color(0xFF14181A),
          const Color(0xFF72C9C0),
        );
      case RarityTier.prismatic:
        return (
          const Color(0xFFA7B8E8),
          const Color(0xFF5A678A),
          const Color(0xFFF0F4FF),
        );
    }
  }

  Color _scaleBrightness(Color c, double factor) {
    return Color.fromARGB(
      (c.a * 255).round().clamp(0, 255),
      (c.r * 255 * factor).round().clamp(0, 255),
      (c.g * 255 * factor).round().clamp(0, 255),
      (c.b * 255 * factor).round().clamp(0, 255),
    );
  }

  @override
  bool shouldRepaint(covariant _ExtrudedMedallionRimPainter oldDelegate) {
    return oldDelegate.tilt != tilt ||
        oldDelegate.rarity != rarity ||
        oldDelegate.thickness != thickness;
  }
}

class _BadgePbrPainter extends CustomPainter {
  _BadgePbrPainter({
    required this.shader,
    required this.albedo,
    required this.normal,
    required this.tilt,
    required this.timeListenable,
    required this.rarity,
    required this.patina,
    required this.revealFlash,
  }) : super(repaint: timeListenable);

  final ui.FragmentShader shader;
  final ui.Image albedo;
  final ui.Image normal;
  final Offset tilt;
  final ValueNotifier<double> timeListenable;
  final double rarity;
  final double patina;
  final double revealFlash;

  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty) return;
    shader
      ..setFloat(0, size.width)
      ..setFloat(1, size.height)
      ..setFloat(2, tilt.dx)
      ..setFloat(3, tilt.dy)
      ..setFloat(4, timeListenable.value)
      ..setFloat(5, rarity)
      ..setFloat(6, patina)
      ..setFloat(7, revealFlash)
      ..setImageSampler(0, albedo)
      ..setImageSampler(1, normal);

    canvas.drawRect(
      Offset.zero & size,
      Paint()..shader = shader,
    );
  }

  @override
  bool shouldRepaint(covariant _BadgePbrPainter oldDelegate) {
    return oldDelegate.tilt != tilt ||
        oldDelegate.rarity != rarity ||
        oldDelegate.patina != patina ||
        oldDelegate.revealFlash != revealFlash ||
        oldDelegate.albedo != albedo ||
        oldDelegate.normal != normal;
  }
}
