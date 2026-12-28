import 'dart:typed_data';

import 'package:flutter/widgets.dart';

import '../theme/vestige_tokens.dart';

/// Tactile silver-halide photographic print physically mounted onto a cotton
/// album page with warm thick paper borders, multi-layer paper contact shadows,
/// dynamic optical emulsion sheen, and 4 handcrafted archival photo corners.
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
          // Heavyweight printed photographic paper sheet with realistic cast shadows
          Container(
            padding: const EdgeInsets.fromLTRB(11, 11, 11, 14),
            decoration: BoxDecoration(
              color: VestigeTokens.photoBorderWhite,
              borderRadius: BorderRadius.circular(1.5),
              border: Border.all(
                color: const Color(0x22786855),
                width: 0.6,
              ),
              boxShadow: [
                // Tight contact shadow directly beneath the thick photo edge
                BoxShadow(
                  color: const Color(0x38281F16),
                  offset: Offset(1.5 - tilt.dx * 2.5, 2.5 - tilt.dy * 2.5),
                  blurRadius: 4,
                  spreadRadius: -0.5,
                ),
                // Soft ambient elevation shadow onto the cotton rag sheet
                BoxShadow(
                  color: const Color(0x2C261D14),
                  offset: Offset(4.0 - tilt.dx * 6.0, 12.0 - tilt.dy * 5.0),
                  blurRadius: 22,
                  spreadRadius: -3,
                ),
              ],
            ),
            child: AspectRatio(
              aspectRatio: 4 / 4.4,
              child: ClipRect(
                child: Stack(
                  fit: StackFit.expand,
                  children: [
                    _buildPhoto(),
                    // Subtle analog optical vignette
                    const DecoratedBox(
                      decoration: BoxDecoration(
                        gradient: RadialGradient(
                          radius: 1.12,
                          colors: [
                            Color(0x00000000),
                            Color(0x2E120E0A),
                          ],
                        ),
                      ),
                    ),
                    // Subtle glossy silver-halide emulsion reflection shifting with tilt
                    DecoratedBox(
                      decoration: BoxDecoration(
                        gradient: LinearGradient(
                          begin: Alignment(
                            -0.9 + tilt.dx * 0.75,
                            -1.0 + tilt.dy * 0.75,
                          ),
                          end: Alignment(
                            0.9 + tilt.dx * 0.75,
                            1.0 + tilt.dy * 0.75,
                          ),
                          stops: const [0.0, 0.42, 0.52, 1.0],
                          colors: const [
                            Color(0x00FFFFFF),
                            Color(0x00FFFFFF),
                            Color(0x16FFF9EC),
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
/// corner of the silver-halide photograph, complete with folded lip bevels and
/// tiny cast shadows onto the white photographic border.
class _ArchivalPhotoCornersPainter extends CustomPainter {
  _ArchivalPhotoCornersPainter({required this.tilt});

  final Offset tilt;

  @override
  void paint(Canvas canvas, Size size) {
    const leg = 23.0;
    const overhang = 3.0;

    final corners = [
      (
        Offset(-overhang, -overhang),
        Offset(leg, -overhang),
        Offset(-overhang, leg),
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
      ..color = const Color(0x421E1710)
      ..maskFilter = const MaskFilter.blur(BlurStyle.normal, 2.2);

    final cornerFill = Paint()
      ..style = PaintingStyle.fill
      ..color = const Color(0xFF2D2722);

    final lipHighlight = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = 0.85
      ..color = const Color(0x66D9BC84);

    for (final (apex, p1, p2) in corners) {
      final path = Path()
        ..moveTo(apex.dx, apex.dy)
        ..lineTo(p1.dx, p1.dy)
        ..lineTo(p2.dx, p2.dy)
        ..close();

      // Tiny cast shadow beneath the triangle pocket onto the white photo edge
      canvas.save();
      canvas.translate(0.9 - tilt.dx * 0.8, 1.4 - tilt.dy * 0.8);
      canvas.drawPath(path, shadowPaint);
      canvas.restore();

      canvas.drawPath(path, cornerFill);

      // Subtle gilded hypotenuse crease highlight where photo slips inside
      canvas.drawLine(p1, p2, lipHighlight);
    }
  }

  @override
  bool shouldRepaint(covariant _ArchivalPhotoCornersPainter oldDelegate) {
    return oldDelegate.tilt != tilt;
  }
}
