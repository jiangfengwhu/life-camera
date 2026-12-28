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
            child: const ColoredBox(color: VestigeTokens.xuanPaper),
          ),
          // Subtle Kyoto artbook blind-debossed left spine stitches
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

/// Paints 3D cloth-bound hardcover left spine arc, Smyth-sewn linen stitch
/// dimples, and right-edge stepped multi-sheet Xuan paper deckle thickness.
class _BookbindingDetailPainter extends CustomPainter {
  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty) return;

    // 1. Left hardcover cloth-bound 3D spine cylindrical shadow & highlight
    final spineWidth = (size.width * 0.056).clamp(16.0, 28.0);
    final spineRect = Rect.fromLTWH(0, 0, spineWidth, size.height);
    final spinePaint = Paint()
      ..shader = const LinearGradient(
        begin: Alignment.centerLeft,
        end: Alignment.centerRight,
        colors: [
          Color(0x283E352A),
          Color(0x14FFFFFF),
          Color(0x0A3E352A),
          Color(0x223A3126),
          Color(0x00FFFFFF),
        ],
        stops: [0.0, 0.30, 0.66, 0.80, 1.0],
      ).createShader(spineRect);
    canvas.drawRect(spineRect, spinePaint);

    // 2. 5 subtle Smyth-sewn binding stitch dimples along the spine gutter
    final stitchX = spineWidth * 0.82;
    final threadPaint = Paint()
      ..color = const Color(0x3C584B3D)
      ..strokeWidth = 1.05
      ..strokeCap = StrokeCap.round;

    final highlightPaint = Paint()
      ..color = const Color(0x52FFFBF2)
      ..strokeWidth = 0.85
      ..strokeCap = StrokeCap.round;

    for (int i = 1; i <= 5; i++) {
      final y = size.height * (0.14 + i * 0.13);
      canvas.drawLine(
        Offset(stitchX - 3.5, y),
        Offset(stitchX + 2.5, y),
        threadPaint,
      );
      canvas.drawLine(
        Offset(stitchX - 3.5, y + 1.15),
        Offset(stitchX + 2.5, y + 1.15),
        highlightPaint,
      );
    }

    // 3. Right-edge multi-sheet stacked heavyweight Xuan paper edges
    final stackOffsets = [6.5, 4.0, 1.8];
    for (int idx = 0; idx < stackOffsets.length; idx++) {
      final x = size.width - stackOffsets[idx];
      final alpha = 0.12 + idx * 0.06;
      canvas.drawLine(
        Offset(x, 0),
        Offset(x, size.height),
        Paint()
          ..color = Color.fromARGB((alpha * 255).round(), 92, 82, 70)
          ..strokeWidth = 0.8,
      );
      canvas.drawLine(
        Offset(x - 0.9, 0),
        Offset(x - 0.9, size.height),
        Paint()
          ..color = const Color(0x45FFFDF8)
          ..strokeWidth = 0.65,
      );
    }
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}
