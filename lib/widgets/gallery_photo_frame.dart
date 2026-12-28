import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:motor/motor.dart';
import 'package:sensors_plus/sensors_plus.dart';

import '../models/moment_models.dart';
import '../theme/vestige_tokens.dart';
import 'normal_mapped_badge.dart';

/// 4-layer Light-3D Kyoto museum Passe-Partout exhibition frame on `#FDFBF7`
/// heavyweight Cotton Rag Mat Board:
///   - Layer 1 (Ground): Dynamic multi-layer Ambient Occlusion + Soft Cast Shadow
///     shifting opposite to gentle 3D tilt.
///   - Layer 2 (Mat Board): Heavyweight cotton rag mat with crisp white-core top
///     highlight edge & physical bottom board thickness rim.
///   - Layer 3 (45° Bevelled Passe-Partout Cut): True 45-degree angled white-core
///     inner bevel window (top/left shadow bevel, bottom/right lit skylight bevel)
///     so the silver-halide print sits physically recessed inside the mat.
///   - Layer 4 (Surface Medallion): Elevated Z-axis strict 1:1 `Physical3DMedallion`
///     with independent grounded contact shadow & subtle parallax offset.
class GalleryPhotoFrame extends StatefulWidget {
  const GalleryPhotoFrame({
    super.key,
    required this.entry,
    required this.frameIndex,
    this.relic,
    this.parallax = 0.0,
    this.onInspectRelic,
  });

  final LifeMemoryEntry entry;
  final int frameIndex;
  final CollectedRelic? relic;
  final double parallax;
  final ValueChanged<CollectedRelic>? onInspectRelic;

  @override
  State<GalleryPhotoFrame> createState() => _GalleryPhotoFrameState();
}

class _GalleryPhotoFrameState extends State<GalleryPhotoFrame>
    with SingleTickerProviderStateMixin {
  late final MotionController<Offset> _tiltController;
  StreamSubscription<AccelerometerEvent>? _sensorSub;
  bool _isInteracting = false;

  @override
  void initState() {
    super.initState();
    _tiltController = MotionController<Offset>(
      motion: VestigeTokens.silkSettle,
      vsync: this,
      converter: MotionConverter.offset,
      initialValue: Offset.zero,
    );
    _bindGentleGyro();
  }

  void _bindGentleGyro() {
    if (kIsWeb) return;
    if (defaultTargetPlatform != TargetPlatform.iOS &&
        defaultTargetPlatform != TargetPlatform.android) {
      return;
    }
    try {
      _sensorSub = accelerometerEventStream().listen(
        (event) {
          if (_isInteracting || !mounted) return;
          final tx = (event.x / 9.5).clamp(-0.65, 0.65);
          final ty = ((event.y - 4.5) / 9.5).clamp(-0.65, 0.65);
          _tiltController.animateTo(Offset(tx, ty));
        },
        onError: (_) {},
      );
    } catch (_) {
      // Gracefully ignore sensor unavailability in tests/emulators
    }
  }

  void _handlePointer(Offset localPos, Size boxSize) {
    if (boxSize.isEmpty) return;
    final nx = ((localPos.dx / boxSize.width) * 2.0 - 1.0).clamp(-1.0, 1.0);
    final ny = ((localPos.dy / boxSize.height) * 2.0 - 1.0).clamp(-1.0, 1.0);
    _tiltController.animateTo(Offset(nx * 0.85, ny * 0.85));
  }

  void _resetTilt() {
    _isInteracting = false;
    _tiltController.animateTo(Offset.zero);
  }

  @override
  void dispose() {
    _sensorSub?.cancel();
    _tiltController.dispose();
    super.dispose();
  }

  String _formatDate(DateTime dt) {
    final y = dt.year.toString().padLeft(4, '0');
    final m = dt.month.toString().padLeft(2, '0');
    final d = dt.day.toString().padLeft(2, '0');
    return '$y.$m.$d';
  }

  @override
  Widget build(BuildContext context) {
    final frameNumber = (widget.frameIndex + 1).toString().padLeft(2, '0');

    return LayoutBuilder(
      builder: (context, constraints) {
        final approxSize = Size(
          constraints.maxWidth.isFinite ? constraints.maxWidth : 320,
          300,
        );

        return MouseRegion(
          onHover: (e) {
            _isInteracting = true;
            _handlePointer(e.localPosition, approxSize);
          },
          onExit: (_) => _resetTilt(),
          child: Listener(
            behavior: HitTestBehavior.translucent,
            onPointerDown: (e) {
              _isInteracting = true;
              _handlePointer(e.localPosition, approxSize);
            },
            onPointerMove: (e) => _handlePointer(e.localPosition, approxSize),
            onPointerUp: (_) => _resetTilt(),
            onPointerCancel: (_) => _resetTilt(),
            child: AnimatedBuilder(
              animation: _tiltController,
              builder: (context, _) {
                final rawTilt = _tiltController.value;
                // Combine gentle gyro/touch tilt with horizontal page-turn parallax
                final tiltX =
                    (rawTilt.dx + widget.parallax * 0.42).clamp(-1.0, 1.0);
                final tiltY = rawTilt.dy.clamp(-1.0, 1.0);

                // Subtle museum-grade light 3D perspective (never dizzying)
                final frameMatrix = Matrix4.identity()
                  ..setEntry(3, 2, 0.0011)
                  ..rotateX(-tiltY * 0.065)
                  ..rotateY(tiltX * 0.075);

                return Stack(
                  clipBehavior: Clip.none,
                  children: [
                    // Layer 1: Dynamic Ground-Plane Ambient Occlusion & Cast Shadow
                    Positioned.fill(
                      child: Padding(
                        padding: const EdgeInsets.symmetric(
                          horizontal: 6,
                          vertical: 4,
                        ),
                        child: Transform.translate(
                          offset: Offset(-tiltX * 8.0, -tiltY * 6.0 + 4.0),
                          child: DecoratedBox(
                            decoration: BoxDecoration(
                              borderRadius: BorderRadius.circular(6),
                              boxShadow: const [
                                BoxShadow(
                                  color: Color(0x1B1A1816),
                                  blurRadius: 34,
                                  offset: Offset(0, 14),
                                  spreadRadius: -2,
                                ),
                                BoxShadow(
                                  color: Color(0x111A1816),
                                  blurRadius: 16,
                                  offset: Offset(0, 5),
                                  spreadRadius: -2,
                                ),
                              ],
                            ),
                          ),
                        ),
                      ),
                    ),

                    // Layers 2 & 3: Heavyweight Cotton Rag Mat Board + 45° Bevelled Passe-Partout
                    Transform(
                      alignment: Alignment.center,
                      transform: frameMatrix,
                      child: Container(
                        decoration: BoxDecoration(
                          color: VestigeTokens.galleryCard,
                          borderRadius: BorderRadius.circular(3.5),
                          border: Border.all(
                            color: VestigeTokens.paperBorder,
                            width: 0.9,
                          ),
                          // Physical heavyweight cotton rag mat board edge thickness + top rim catchlight
                          boxShadow: const [
                            BoxShadow(
                              color: Color(0xFFC9BEA8),
                              offset: Offset(0, 2.4),
                              blurRadius: 0,
                              spreadRadius: 0,
                            ),
                            BoxShadow(
                              color: Color(0xD8FFFFFF),
                              offset: Offset(0, -0.8),
                              blurRadius: 0,
                              spreadRadius: 0,
                            ),
                          ],
                        ),
                        padding: EdgeInsets.fromLTRB(
                          14,
                          14,
                          14,
                          widget.relic != null ? 18 : 14,
                        ),
                        child: Column(
                          mainAxisSize: MainAxisSize.min,
                          crossAxisAlignment: CrossAxisAlignment.stretch,
                          children: [
                            // Layer 3: 45° Bevelled White-Core Passe-Partout Window Aperture
                            Container(
                              key: const Key('passe_partout_bevel_window'),
                              padding: const EdgeInsets.all(5.5),
                              child: CustomPaint(
                                foregroundPainter:
                                    _PassePartoutBevelPainter(
                                  tilt: Offset(tiltX, tiltY),
                                ),
                                child: Padding(
                                  padding: const EdgeInsets.all(4.5),
                                  child: ClipRect(
                                    child: AspectRatio(
                                      aspectRatio: 4 / 3,
                                      child: Stack(
                                        fit: StackFit.expand,
                                        children: [
                                          // Recessed Silver-Halide Print with subtle inverse parallax
                                          Transform.translate(
                                            offset: Offset(
                                              widget.parallax * 14.0 -
                                                  tiltX * 4.5,
                                              -tiltY * 3.5,
                                            ),
                                            child: Transform.scale(
                                              scale: 1.06,
                                              child: _buildPhoto(),
                                            ),
                                          ),
                                          // Inner shadow cast by the 45° thick mat board onto print edges
                                          IgnorePointer(
                                            child: DecoratedBox(
                                              decoration: BoxDecoration(
                                                gradient: LinearGradient(
                                                  begin: Alignment.topLeft,
                                                  end: Alignment.bottomRight,
                                                  colors: [
                                                    const Color(0x360C0B0A),
                                                    const Color(0x000C0B0A),
                                                    const Color(0x000C0B0A),
                                                    const Color(0x140C0B0A),
                                                  ],
                                                  stops: const [
                                                    0.0,
                                                    0.14,
                                                    0.88,
                                                    1.0,
                                                  ],
                                                ),
                                              ),
                                            ),
                                          ),
                                        ],
                                      ),
                                    ),
                                  ),
                                ),
                              ),
                            ),

                            const SizedBox(height: 12),

                            // Clean Leica film-edge metadata block with generous clearance for 1:1 seal
                            Padding(
                              padding: EdgeInsets.only(
                                left: 4,
                                right: widget.relic != null ? 90 : 4,
                              ),
                              child: Column(
                                crossAxisAlignment: CrossAxisAlignment.start,
                                mainAxisSize: MainAxisSize.min,
                                children: [
                                  Row(
                                    mainAxisSize: MainAxisSize.min,
                                    children: [
                                      Text(
                                        '№ $frameNumber',
                                        style: VestigeTokens.archivalMeta
                                            .copyWith(
                                          color: VestigeTokens.antiqueBrassDeep,
                                          fontSize: 10,
                                          letterSpacing: 1.8,
                                        ),
                                      ),
                                      const SizedBox(width: 9),
                                      Container(
                                        width: 1,
                                        height: 8.5,
                                        color: VestigeTokens.paperRule,
                                      ),
                                      const SizedBox(width: 9),
                                      Text(
                                        _formatDate(widget.entry.createdAt),
                                        style: VestigeTokens.archivalMeta
                                            .copyWith(
                                          fontSize: 10,
                                          color: VestigeTokens.pineInk,
                                          letterSpacing: 1.4,
                                        ),
                                      ),
                                    ],
                                  ),
                                  const SizedBox(height: 4),
                                  Text(
                                    widget.entry.locationLabel.isNotEmpty
                                        ? widget.entry.locationLabel
                                        : '此刻坐标',
                                    maxLines: 1,
                                    overflow: TextOverflow.ellipsis,
                                    style: VestigeTokens.archivalMeta.copyWith(
                                      fontSize: 9.5,
                                      color: VestigeTokens.stoneMuted,
                                      letterSpacing: 1.3,
                                    ),
                                  ),
                                ],
                              ),
                            ),
                          ],
                        ),
                      ),
                    ),

                    // Layer 4: Elevated Z-Axis Strict 1:1 Physical 3D Medallion
                    // Floats higher above the mat board with subtle positive parallax separation
                    if (widget.relic != null)
                      Positioned(
                        right: 14,
                        bottom: -26,
                        child: Transform.translate(
                          offset: Offset(tiltX * 5.0, tiltY * 4.0),
                          child: GestureDetector(
                            key: Key(
                              'chronicle_seal_${widget.relic!.moment.id}',
                            ),
                            onTap: () {
                              HapticFeedback.lightImpact();
                              widget.onInspectRelic?.call(widget.relic!);
                            },
                            child: SizedBox(
                              width: 72,
                              height: 72,
                              child: Center(
                                child: AspectRatio(
                                  aspectRatio: 1.0,
                                  child: Physical3DMedallion(
                                    moment: widget.relic!.moment,
                                    patina: widget.relic!.patina,
                                    size: 68,
                                    interactive: false,
                                    externalTilt: Offset(
                                      (tiltX * 0.55 + 0.16).clamp(-1.0, 1.0),
                                      (tiltY * 0.55 - 0.12).clamp(-1.0, 1.0),
                                    ),
                                    elevationDepth: 1.15,
                                  ),
                                ),
                              ),
                            ),
                          ),
                        ),
                      ),
                  ],
                );
              },
            ),
          ),
        );
      },
    );
  }

  Widget _buildPhoto() {
    if (widget.entry.photoBytes != null &&
        widget.entry.photoBytes!.isNotEmpty) {
      return Image.memory(
        widget.entry.photoBytes!,
        fit: BoxFit.cover,
        gaplessPlayback: true,
      );
    }
    if (widget.entry.photoAsset != null &&
        widget.entry.photoAsset!.isNotEmpty) {
      return Image.asset(
        widget.entry.photoAsset!,
        fit: BoxFit.cover,
        gaplessPlayback: true,
        errorBuilder: (_, _, _) => _buildFallbackPrint(),
      );
    }
    return _buildFallbackPrint();
  }

  Widget _buildFallbackPrint() {
    return Container(
      decoration: const BoxDecoration(
        gradient: LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [
            Color(0xFF23201D),
            Color(0xFF332D27),
            Color(0xFF1A1816),
          ],
        ),
      ),
      child: Center(
        child: Text(
          'SILVER HALIDE PRINT',
          style: VestigeTokens.archivalMeta.copyWith(
            color: VestigeTokens.parchmentMuted.withValues(alpha: 0.55),
            letterSpacing: 3.0,
          ),
        ),
      ),
    );
  }
}

/// Paints a true 45° angled museum Passe-Partout white-core mat bevel around
/// the recessed photograph aperture:
/// - Top & Left 45° bevels catch soft architectural shadow (`#DCD4C5` / `#E5DEC9`)
/// - Bottom & Right 45° bevels catch crisp bright gallery skylight (`#FFFFFF` / `#F7F4EE`)
/// - Sharp mitered 45° corner seams sell the physical thickness of cotton rag mat board.
class _PassePartoutBevelPainter extends CustomPainter {
  const _PassePartoutBevelPainter({required this.tilt});

  final Offset tilt;

  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty) return;
    const b = 4.5; // Physical 45° bevel cut width
    final w = size.width;
    final h = size.height;

    final shift = (tilt.dx * 0.08 + tilt.dy * 0.08).clamp(-0.12, 0.12);

    // Top 45° bevel (in shadow)
    final topBevel = Path()
      ..moveTo(0, 0)
      ..lineTo(w, 0)
      ..lineTo(w - b, b)
      ..lineTo(b, b)
      ..close();
    canvas.drawPath(
      topBevel,
      Paint()
        ..color = Color.lerp(
          const Color(0xFFD7CEBE),
          const Color(0xFFE7E0D3),
          0.5 - shift,
        )!,
    );

    // Left 45° bevel (soft oblique shadow)
    final leftBevel = Path()
      ..moveTo(0, 0)
      ..lineTo(b, b)
      ..lineTo(b, h - b)
      ..lineTo(0, h)
      ..close();
    canvas.drawPath(
      leftBevel,
      Paint()
        ..color = Color.lerp(
          const Color(0xFFE2DACE),
          const Color(0xFFEEE8DC),
          0.5 - shift,
        )!,
    );

    // Bottom 45° bevel (catches bright overhead skylight on white-core mat)
    final bottomBevel = Path()
      ..moveTo(0, h)
      ..lineTo(b, h - b)
      ..lineTo(w - b, h - b)
      ..lineTo(w, h)
      ..close();
    canvas.drawPath(
      bottomBevel,
      Paint()
        ..color = Color.lerp(
          const Color(0xFFFFFEFA),
          const Color(0xFFF5F0E6),
          0.4 + shift,
        )!,
    );

    // Right 45° bevel (warm skylight catchlight)
    final rightBevel = Path()
      ..moveTo(w, 0)
      ..lineTo(w, h)
      ..lineTo(w - b, h - b)
      ..lineTo(w - b, b)
      ..close();
    canvas.drawPath(
      rightBevel,
      Paint()
        ..color = Color.lerp(
          const Color(0xFFFAF7F0),
          const Color(0xFFEDE6D9),
          0.4 + shift,
        )!,
    );

    // Subtle crisp inner aperture hairline where mat meets recessed silver-halide print
    canvas.drawRect(
      Rect.fromLTRB(b, b, w - b, h - b),
      Paint()
        ..color = const Color(0x2E1A1816)
        ..style = PaintingStyle.stroke
        ..strokeWidth = 0.75,
    );

    // Ultra-fine outer cut-edge definition
    canvas.drawRect(
      Offset.zero & size,
      Paint()
        ..color = const Color(0x181A1816)
        ..style = PaintingStyle.stroke
        ..strokeWidth = 0.6,
    );
  }

  @override
  bool shouldRepaint(covariant _PassePartoutBevelPainter oldDelegate) {
    return oldDelegate.tilt != tilt;
  }
}
