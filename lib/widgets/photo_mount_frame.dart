import 'dart:typed_data';

import 'package:flutter/widgets.dart';

import '../theme/vestige_tokens.dart';

/// Tactile silver-halide photographic print physically mounted onto a cotton
/// album page with warm thick paper borders, recessed plate-mark craft,
/// multi-layer paper contact shadows, dynamic liquid-glass emulsion sheen,
/// darkroom warmth, and 4 handcrafted archival photo corners.
class PhotoMountFrame extends StatelessWidget {
  const PhotoMountFrame({
    super.key,
    this.photoAsset,
    this.photoBytes,
    this.tilt = Offset.zero,
    this.handmadeAngle = 0.0,
  });

  final String? photoAsset;
  final Uint8List? photoBytes;
  final Offset tilt;
  final double handmadeAngle;

  @override
  Widget build(BuildContext context) {
    return Transform.rotate(
      angle: handmadeAngle,
      child: Stack(
        clipBehavior: Clip.none,
        children: [
          // Heavyweight archival photographic paper sheet with multi-layer cast shadows
          Container(
            padding: const EdgeInsets.fromLTRB(11, 11, 11, 15),
            decoration: BoxDecoration(
              gradient: const LinearGradient(
                begin: Alignment.topLeft,
                end: Alignment.bottomRight,
                colors: [
                  Color(0xFFFCF9F2),
                  VestigeTokens.photoBorderWhite,
                  Color(0xFFF3ECE0),
                ],
                stops: [0.0, 0.55, 1.0],
              ),
              borderRadius: BorderRadius.circular(1.5),
              border: Border.all(
                color: const Color(0x2B74634F),
                width: 0.65,
              ),
              boxShadow: [
                // Crisp paper-edge contact shadow directly beneath the thick print
                BoxShadow(
                  color: const Color(0x42241B12),
                  offset: Offset(1.2 - tilt.dx * 2.0, 2.0 - tilt.dy * 2.0),
                  blurRadius: 3.2,
                  spreadRadius: -0.4,
                ),
                // Mid-ground directional page shadow reacting to tilt
                BoxShadow(
                  color: const Color(0x28281F16),
                  offset: Offset(2.8 - tilt.dx * 4.5, 6.5 - tilt.dy * 4.0),
                  blurRadius: 11,
                  spreadRadius: -1.5,
                ),
                // Soft ambient elevation shadow onto the cotton rag sheet
                BoxShadow(
                  color: const Color(0x26261D14),
                  offset: Offset(4.5 - tilt.dx * 6.5, 13.0 - tilt.dy * 5.5),
                  blurRadius: 24,
                  spreadRadius: -3.5,
                ),
              ],
            ),
            child: AspectRatio(
              aspectRatio: 4 / 4.4,
              // Subtle recessed archival rabbet / inner print bevel around the silver-halide emulsion
              child: Container(
                decoration: BoxDecoration(
                  border: Border.all(
                    color: const Color(0x26342A20),
                    width: 0.6,
                  ),
                ),
                child: ClipRect(
                  child: Stack(
                    fit: StackFit.expand,
                    children: [
                      _buildPhoto(),
                      // Subtle warm darkroom silver-halide emulsion tone
                      const DecoratedBox(
                        decoration: BoxDecoration(
                          gradient: LinearGradient(
                            begin: Alignment.topCenter,
                            end: Alignment.bottomCenter,
                            colors: [
                              Color(0x0DFFF4DF),
                              Color(0x00000000),
                              Color(0x142A1E12),
                            ],
                            stops: [0.0, 0.45, 1.0],
                          ),
                        ),
                      ),
                      // Soft analog optical lens vignette
                      const DecoratedBox(
                        decoration: BoxDecoration(
                          gradient: RadialGradient(
                            radius: 1.08,
                            colors: [
                              Color(0x00000000),
                              Color(0x1616110C),
                              Color(0x36120E0A),
                            ],
                            stops: [0.55, 0.82, 1.0],
                          ),
                        ),
                      ),
                      // Dual-band liquid-glass glossy emulsion sheen shifting smoothly with tilt
                      DecoratedBox(
                        decoration: BoxDecoration(
                          gradient: LinearGradient(
                            begin: Alignment(
                              -0.95 + tilt.dx * 0.80,
                              -1.05 + tilt.dy * 0.80,
                            ),
                            end: Alignment(
                              0.95 + tilt.dx * 0.80,
                              1.05 + tilt.dy * 0.80,
                            ),
                            stops: const [0.0, 0.38, 0.48, 0.56, 0.66, 1.0],
                            colors: const [
                              Color(0x00FFFFFF),
                              Color(0x00FFFFFF),
                              Color(0x1AFFF9EC),
                              Color(0x08FFFFFF),
                              Color(0x12F5E6C8),
                              Color(0x00FFFFFF),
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

          // 4 physical handcrafted charcoal-brass archival photo corners
          Positioned.fill(
            child: IgnorePointer(
              child: CustomPaint(
                painter: _ArchivalPhotoCornersPainter(tilt: tilt),
              ),
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildPhoto() {
    if (photoBytes != null) {
      return Image.memory(photoBytes!, fit: BoxFit.cover);
    }
    if (photoAsset != null) {
      return Image.asset(photoAsset!, fit: BoxFit.cover);
    }
    return const ColoredBox(color: VestigeTokens.velvetTray);
  }
}

/// Draws four realistic triangular archival mounting corners slipped over each
/// corner of the silver-halide photograph, complete with folded leather/paper
/// bevels, tilt-reactive gilded foil lip catchlights, and cast pocket shadows.
class _ArchivalPhotoCornersPainter extends CustomPainter {
  _ArchivalPhotoCornersPainter({required this.tilt});

  final Offset tilt;

  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty) return;

    const leg = 23.5;
    const overhang = 3.0;

    final corners = [
      (
        const Offset(-overhang, -overhang),
        const Offset(leg, -overhang),
        const Offset(-overhang, leg),
      ),
      (
        Offset(size.width + overhang, -overhang),
        Offset(size.width - leg, -overhang),
        Offset(size.width + overhang, leg),
      ),
      (
        Offset(-overhang, size.height + overhang),
        Offset(leg, size.height + overhang),
        Offset(-overhang, size.height - leg),
      ),
      (
        Offset(size.width + overhang, size.height + overhang),
        Offset(size.width - leg, size.height + overhang),
        Offset(size.width + overhang, size.height - leg),
      ),
    ];

    final shadowPaint = Paint()
      ..color = const Color(0x4A1B140E)
      ..maskFilter = const MaskFilter.blur(BlurStyle.normal, 2.4);

    final cornerFill = Paint()
      ..style = PaintingStyle.fill
      ..color = const Color(0xFF2B2520);

    final innerCreasePaint = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = 0.65
      ..color = const Color(0x2E0F0C09);

    final sheenAlpha = (0.34 + 0.22 * (0.5 + tilt.dx * 0.45 - tilt.dy * 0.35))
        .clamp(0.20, 0.65);
    final lipHighlight = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = 0.9
      ..color = Color.fromRGBO(222, 193, 136, sheenAlpha);

    for (final (apex, p1, p2) in corners) {
      final path = Path()
        ..moveTo(apex.dx, apex.dy)
        ..lineTo(p1.dx, p1.dy)
        ..lineTo(p2.dx, p2.dy)
        ..close();

      // Tiny directional cast shadow beneath the triangle pocket onto the white photo edge
      canvas.save();
      canvas.translate(1.0 - tilt.dx * 0.9, 1.5 - tilt.dy * 0.9);
      canvas.drawPath(path, shadowPaint);
      canvas.restore();

      canvas.drawPath(path, cornerFill);

      // Subtle inset fold crease parallel to the hypotenuse for folded paper/leather craft
      final crease1 = Offset.lerp(p1, apex, 0.16)!;
      final crease2 = Offset.lerp(p2, apex, 0.16)!;
      canvas.drawLine(crease1, crease2, innerCreasePaint);

      // Subtle gilded hypotenuse bevel highlight where the photograph slips inside
      canvas.drawLine(p1, p2, lipHighlight);
    }
  }

  @override
  bool shouldRepaint(covariant _ArchivalPhotoCornersPainter oldDelegate) {
    return oldDelegate.tilt != tilt;
  }
}
