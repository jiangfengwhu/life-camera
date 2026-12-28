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

                // Tactile collector-grade 3D perspective tilt (Pokémon TCG Pocket / CapWords inspired)
                final frameMatrix = Matrix4.identity()
                  ..setEntry(3, 2, 0.0014)
                  ..rotateX(-tiltY * 0.095)
                  ..rotateY(tiltX * 0.105);

                final tiltMag =
                    (tiltX * tiltX + tiltY * tiltY).clamp(0.0, 1.0);

                return Stack(
                  clipBehavior: Clip.none,
                  children: [
                    // Layer 1: Dynamic Ground-Plane Ambient Occlusion & Cast Shadow
                    // Shifts opposite to tilt direction for grounded 3D elevation on walnut desk
                    Positioned.fill(
                      child: Padding(
                        padding: const EdgeInsets.symmetric(
                          horizontal: 5,
                          vertical: 4,
                        ),
                        child: Transform.translate(
                          offset: Offset(
                            -tiltX * 12.0 + 3.0,
                            -tiltY * 9.0 + 7.0,
                          ),
                          child: DecoratedBox(
                            decoration: BoxDecoration(
                              borderRadius: BorderRadius.circular(6),
                              boxShadow: [
                                BoxShadow(
                                  color: Color.fromARGB(
                                    (128 + tiltMag * 40).round().clamp(0, 200),
                                    6,
                                    3,
                                    2,
                                  ),
                                  blurRadius: 28 + tiltMag * 10,
                                  offset: const Offset(0, 12),
                                  spreadRadius: -1,
                                ),
                                const BoxShadow(
                                  color: Color(0x55080402),
                                  blurRadius: 12,
                                  offset: Offset(0, 4),
                                  spreadRadius: -1,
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
                                          // Real-time diagonal specular light sheen sweeping across silver-halide emulsion
                                          IgnorePointer(
                                            child: CustomPaint(
                                              key: const Key(
                                                'print_specular_sheen',
                                              ),
                                              painter:
                                                  _PrintSpecularSheenPainter(
                                                tilt: Offset(tiltX, tiltY),
                                              ),
                                            ),
                                          ),
                                          // Vintage museum dark-gold / espresso-leather triangular Photo Corner Mounts
                                          IgnorePointer(
                                            child: CustomPaint(
                                              key: const Key(
                                                'photo_corner_mounts',
                                              ),
                                              painter:
                                                  _PhotoCornerMountsPainter(
                                                tilt: Offset(tiltX, tiltY),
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
                                  if (widget.entry.locationLabel.isNotEmpty) ...[
                                    const SizedBox(height: 4),
                                    Text(
                                      widget.entry.locationLabel,
                                      maxLines: 1,
                                      overflow: TextOverflow.ellipsis,
                                      style: VestigeTokens.archivalMeta.copyWith(
                                        fontSize: 9.5,
                                        color: VestigeTokens.stoneMuted,
                                        letterSpacing: 1.3,
                                      ),
                                    ),
                                  ],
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

/// Real-time diagonal specular light sheen sweeping across the silver-halide
/// gelatin print surface as the collector tilts the frame in 3D.
class _PrintSpecularSheenPainter extends CustomPainter {
  const _PrintSpecularSheenPainter({required this.tilt});

  final Offset tilt;

  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty) return;
    final rect = Offset.zero & size;
    final mag = (tilt.dx.abs() + tilt.dy.abs()).clamp(0.0, 1.4);
    final bandCenter = (0.34 + tilt.dx * 0.42 + tilt.dy * 0.28).clamp(0.05, 0.95);
    final alpha = (0.07 + mag * 0.14).clamp(0.07, 0.28);

    canvas.drawRect(
      rect,
      Paint()
        ..shader = LinearGradient(
          begin: const Alignment(-1.0, -0.85),
          end: const Alignment(1.0, 0.85),
          colors: [
            const Color(0x00FFF6E0),
            Color.fromARGB((alpha * 0.35 * 255).round(), 255, 244, 214),
            Color.fromARGB((alpha * 255).round(), 255, 248, 228),
            Color.fromARGB((alpha * 0.35 * 255).round(), 255, 244, 214),
            const Color(0x00FFF6E0),
          ],
          stops: [
            (bandCenter - 0.28).clamp(0.0, 1.0),
            (bandCenter - 0.10).clamp(0.0, 1.0),
            bandCenter,
            (bandCenter + 0.10).clamp(0.0, 1.0),
            (bandCenter + 0.28).clamp(0.0, 1.0),
          ],
        ).createShader(rect),
    );
  }

  @override
  bool shouldRepaint(covariant _PrintSpecularSheenPainter oldDelegate) {
    return oldDelegate.tilt != tilt;
  }
}

/// Paints 4 vintage museum dark-gold / espresso-leather triangular Photo Corner
/// Mounts gripping the corners of the silver-halide print, with 3D beveled
/// highlights, gilded inner trim, and subtle cast contact shadows.
class _PhotoCornerMountsPainter extends CustomPainter {
  const _PhotoCornerMountsPainter({required this.tilt});

  final Offset tilt;

  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty) return;
    const arm = 22.0;
    const inset = 1.0;

    void drawCorner(Offset origin, double dx, double dy, bool litEdge) {
      final p0 = Offset(origin.dx + dx * inset, origin.dy + dy * inset);
      final p1 = Offset(p0.dx + dx * arm, p0.dy);
      final p2 = Offset(p0.dx, p0.dy + dy * arm);

      final tri = Path()
        ..moveTo(p0.dx, p0.dy)
        ..lineTo(p1.dx, p1.dy)
        ..lineTo(p2.dx, p2.dy)
        ..close();

      // 1. Delicate contact shadow cast by the leather mount onto the photo print
      canvas.save();
      canvas.translate(dx * 1.4 - tilt.dx * 1.0, dy * 1.8 - tilt.dy * 1.0);
      canvas.drawPath(
        tri,
        Paint()
          ..color = const Color(0x88080402)
          ..maskFilter = const MaskFilter.blur(BlurStyle.normal, 2.4),
      );
      canvas.restore();

      // 2. Deep espresso-leather & antique-bronze triangular body
      final bounds = tri.getBounds();
      canvas.drawPath(
        tri,
        Paint()
          ..shader = LinearGradient(
            begin: Alignment(-dx, -dy),
            end: Alignment(dx, dy),
            colors: litEdge
                ? const [
                    Color(0xFF5A4024),
                    Color(0xFF3A2616),
                    Color(0xFF23160D),
                  ]
                : const [
                    Color(0xFF47311C),
                    Color(0xFF2D1D11),
                    Color(0xFF1A100A),
                  ],
            stops: const [0.0, 0.55, 1.0],
          ).createShader(bounds),
      );

      // 3. 3D beveled gilded edge highlight along the hypotenuse where photo tucks in
      canvas.drawLine(
        p1,
        p2,
        Paint()
          ..shader = const LinearGradient(
            colors: [
              Color(0xCC9F7A3A),
              Color(0xFFF3D99B),
              Color(0xCC8D6A30),
            ],
          ).createShader(Rect.fromPoints(p1, p2))
          ..strokeWidth = 1.25
          ..strokeCap = StrokeCap.round,
      );

      // 4. Fine recessed embossed gold trim line parallel to hypotenuse
      final innerP1 = Offset(p0.dx + dx * (arm * 0.74), p0.dy + dy * 1.5);
      final innerP2 = Offset(p0.dx + dx * 1.5, p0.dy + dy * (arm * 0.74));
      canvas.drawLine(
        innerP1,
        innerP2,
        Paint()
          ..color = const Color(0x66D4AF6A)
          ..strokeWidth = 0.65,
      );
    }

    drawCorner(Offset.zero, 1, 1, true);
    drawCorner(Offset(size.width, 0), -1, 1, true);
    drawCorner(Offset(0, size.height), 1, -1, false);
    drawCorner(Offset(size.width, size.height), -1, -1, false);
  }

  @override
  bool shouldRepaint(covariant _PhotoCornerMountsPainter oldDelegate) {
    return oldDelegate.tilt != tilt;
  }
}
