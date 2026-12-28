import 'dart:ui' as ui;

import 'package:flutter/widgets.dart';
import 'package:flutter_shaders/flutter_shaders.dart';

import '../theme/vestige_tokens.dart';

/// Full-screen heavyweight cotton rag & Xuan journal album page rendered via
/// `album_paper.frag`, overlaid with Smyth-sewn left-margin bookbinding stitches,
/// blind-debossed framing details, and graceful fallback rendering.
class AlbumPaperSurface extends StatelessWidget {
  const AlbumPaperSurface({
    super.key,
    required this.tilt,
    required this.pageTurn,
    required this.seed,
    this.sealCenterUv = const Offset(-1, -1),
  });

  final Offset tilt;
  final double pageTurn;
  final double seed;
  final Offset sealCenterUv;

  @override
  Widget build(BuildContext context) {
    return RepaintBoundary(
      child: Stack(
        fit: StackFit.expand,
        children: [
          ShaderBuilder(
            assetKey: 'shaders/album_paper.frag',
            (context, shader, _) {
              return CustomPaint(
                painter: _AlbumPaperShaderPainter(
                  shader: shader,
                  tilt: tilt,
                  pageTurn: pageTurn,
                  seed: seed,
                  sealCenterUv: sealCenterUv,
                ),
                size: Size.infinite,
              );
            },
            // Graceful tactile paper fallback when runtime shaders are unavailable
            child: const DecoratedBox(
              decoration: BoxDecoration(
                gradient: LinearGradient(
                  begin: Alignment.topLeft,
                  end: Alignment.bottomRight,
                  colors: [
                    Color(0xFFEEE6D8),
                    VestigeTokens.cottonPaper,
                    VestigeTokens.cottonDeep,
                  ],
                  stops: [0.0, 0.55, 1.0],
                ),
              ),
            ),
          ),
          // Tactile Smyth-sewn left spine stitches, blind-debossed margin rule & folio stack bevels
          IgnorePointer(
            child: CustomPaint(
              painter: _BookbindingDetailPainter(tilt: tilt),
              size: Size.infinite,
            ),
          ),
        ],
      ),
    );
  }
}

class _AlbumPaperShaderPainter extends CustomPainter {
  _AlbumPaperShaderPainter({
    required this.shader,
    required this.tilt,
    required this.pageTurn,
    required this.seed,
    required this.sealCenterUv,
  });

  final ui.FragmentShader shader;
  final Offset tilt;
  final double pageTurn;
  final double seed;
  final Offset sealCenterUv;

  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty) return;
    shader
      ..setFloat(0, size.width)
      ..setFloat(1, size.height)
      ..setFloat(2, tilt.dx)
      ..setFloat(3, tilt.dy)
      ..setFloat(4, pageTurn)
      ..setFloat(5, seed)
      ..setFloat(6, sealCenterUv.dx)
      ..setFloat(7, sealCenterUv.dy);

    canvas.drawRect(
      Offset.zero & size,
      Paint()..shader = shader,
    );
  }

  @override
  bool shouldRepaint(covariant _AlbumPaperShaderPainter oldDelegate) {
    return oldDelegate.tilt != tilt ||
        oldDelegate.pageTurn != pageTurn ||
        oldDelegate.seed != seed ||
        oldDelegate.sealCenterUv != sealCenterUv ||
        oldDelegate.shader != shader;
  }
}

/// Paints delicate hand-bound linen stitch dimples along the left gutter,
/// subtle embossed corner registration marks, and right-edge folio catchlights
/// so the page feels like an open physical archival hardcover journal.
class _BookbindingDetailPainter extends CustomPainter {
  const _BookbindingDetailPainter({required this.tilt});

  final Offset tilt;

  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty) return;

    final stitchX = size.width * 0.048;
    final foilShift = (0.5 + tilt.dx * 0.35).clamp(0.15, 0.95);

    final puncturePaint = Paint()
      ..color = const Color(0x3D463A2E)
      ..style = PaintingStyle.fill;

    final threadShadowPaint = Paint()
      ..color = const Color(0x36524537)
      ..strokeWidth = 1.25
      ..strokeCap = StrokeCap.round;

    final threadBodyPaint = Paint()
      ..color = const Color(0x528A7862)
      ..strokeWidth = 0.85
      ..strokeCap = StrokeCap.round;

    final highlightPaint = Paint()
      ..color = Color.fromRGBO(255, 250, 238, 0.28 + 0.16 * foilShift)
      ..strokeWidth = 0.75
      ..strokeCap = StrokeCap.round;

    // 5 subtle Smyth-sewn binding stitch notches down the spine crease
    for (int i = 1; i <= 5; i++) {
      final y = size.height * (0.14 + i * 0.13);
      final leftPt = Offset(stitchX - 3.8, y);
      final rightPt = Offset(stitchX + 2.8, y);

      // Tiny recessed awl puncture dimples at both ends of the linen thread
      canvas.drawCircle(leftPt, 1.05, puncturePaint);
      canvas.drawCircle(rightPt, 0.95, puncturePaint);

      // Linen thread shadow, woven body, and raking paper catchlight
      canvas.drawLine(
        leftPt.translate(0, 0.6),
        rightPt.translate(0, 0.6),
        threadShadowPaint,
      );
      canvas.drawLine(leftPt, rightPt, threadBodyPaint);
      canvas.drawLine(
        leftPt.translate(0, 1.35),
        rightPt.translate(0, 1.35),
        highlightPaint,
      );
    }

    // Subtle right-edge gilded folio stack shimmer reacting gently to tilt
    final edgeHighlight = Paint()
      ..color = Color.fromRGBO(244, 233, 210, 0.16 + 0.14 * foilShift)
      ..strokeWidth = 0.7;
    canvas.drawLine(
      Offset(size.width * 0.988, 12),
      Offset(size.width * 0.988, size.height - 12),
      edgeHighlight,
    );
  }

  @override
  bool shouldRepaint(covariant _BookbindingDetailPainter oldDelegate) {
    return oldDelegate.tilt != tilt;
  }
}
