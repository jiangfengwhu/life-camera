import 'dart:ui' as ui;

import 'package:flutter/widgets.dart';
import 'package:flutter_shaders/flutter_shaders.dart';

import '../theme/vestige_tokens.dart';

/// Full-screen heavyweight cotton rag album page rendered via `album_paper.frag`,
/// overlaid with subtle Smyth-sewn left-margin bookbinding stitches.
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
            child: const ColoredBox(color: VestigeTokens.cottonPaper),
          ),
          // Tactile blind-debossed left spine stitches & subtle linen border rule
          IgnorePointer(
            child: CustomPaint(
              painter: _BookbindingDetailPainter(),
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

/// Paints delicate hand-bound linen stitch dimples along the left gutter
/// so the page feels like a real open physical linen-bound photo book.
class _BookbindingDetailPainter extends CustomPainter {
  @override
  void paint(Canvas canvas, Size size) {
    final stitchX = size.width * 0.048;
    final threadPaint = Paint()
      ..color = const Color(0x30584B3D)
      ..strokeWidth = 1.0
      ..strokeCap = StrokeCap.round;

    final highlightPaint = Paint()
      ..color = const Color(0x40FFFBF2)
      ..strokeWidth = 0.8
      ..strokeCap = StrokeCap.round;

    // 5 subtle Smyth-sewn binding stitch notches down the spine crease
    for (int i = 1; i <= 5; i++) {
      final y = size.height * (0.14 + i * 0.13);
      canvas.drawLine(
        Offset(stitchX - 3.5, y),
        Offset(stitchX + 2.5, y),
        threadPaint,
      );
      canvas.drawLine(
        Offset(stitchX - 3.5, y + 1.1),
        Offset(stitchX + 2.5, y + 1.1),
        highlightPaint,
      );
    }
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}
