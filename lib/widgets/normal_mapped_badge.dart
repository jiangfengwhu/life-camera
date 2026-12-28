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

/// Core 2D Badge + Tangent-Space Normal Map + GLSL real-time PBR lighting widget.
///
/// Combines:
/// - `flutter_shaders` (`badge_pbr.frag`) for GGX specular, Fresnel, patina glow & thin-film iridescence
/// - `motor` 2.0 `MotionController<Offset>` for velocity-preserving 120Hz 3D tilt physics
/// - Optional gyroscope/accelerometer fusion on mobile devices + drag/hover tilt everywhere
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
  });

  final CloudMomentSpec moment;
  final double size;
  final PatinaStage patina;
  final bool interactive;
  final bool enableGyroscope;
  final Offset externalTilt;
  final double revealFlash;
  final VoidCallback? onTap;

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
        final matrix = Matrix4.identity()
          ..setEntry(3, 2, 0.0018)
          ..rotateX(-tilt.dy * 0.34)
          ..rotateY(tilt.dx * 0.34);

        return Center(
          child: SizedBox.square(
            dimension: widget.size,
            child: AspectRatio(
              aspectRatio: 1.0,
              child: Transform(
                alignment: Alignment.center,
                transform: matrix,
                child: Stack(
                  alignment: Alignment.center,
                  children: [
                    // Subtle physical cast shadow reacting opposite to tilt
                    Transform.translate(
                      offset: Offset(-tilt.dx * 7, -tilt.dy * 7 + 6),
                      child: Container(
                        width: widget.size * 0.80,
                        height: widget.size * 0.80,
                        decoration: BoxDecoration(
                          shape: BoxShape.circle,
                          boxShadow: [
                            BoxShadow(
                              color: const Color(0x88000000),
                              blurRadius: widget.size * 0.16,
                              spreadRadius: widget.size * 0.01,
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
                    // Real-time GLSL Normal Map PBR surface clipped to strict 1:1 circle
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
                                      rarity: widget.moment.rarity.shaderIndex,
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
