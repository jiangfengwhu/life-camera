import 'dart:math' as math;

import 'package:flutter/widgets.dart';

import '../theme/vestige_tokens.dart';

/// Collector's Walnut Darkroom Atelier Desk background (`AtelierDeskSurface`).
///
/// Renders a tactile dark walnut wooden tabletop with:
/// - Procedural organic walnut wood grain planks & warm tonal depth
/// - Subtle inlaid brass / debossed desk mat hairline border
/// - Warm angled tungsten desk lamp light cone descending from top-left
/// - Soft peripheral gallery vignette grounding the tabletop objects
class AtelierDeskSurface extends StatelessWidget {
  const AtelierDeskSurface({
    super.key,
    this.parallax = 0.0,
  });

  /// Horizontal parallax shift (-1.0 to 1.0) as user slides silver-halide prints.
  final double parallax;

  @override
  Widget build(BuildContext context) {
    return RepaintBoundary(
      child: CustomPaint(
        painter: _AtelierWalnutDeskPainter(parallax: parallax),
        size: Size.infinite,
      ),
    );
  }
}

class _AtelierWalnutDeskPainter extends CustomPainter {
  const _AtelierWalnutDeskPainter({required this.parallax});

  final double parallax;

  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty) return;
    final rect = Offset.zero & size;

    // 1. Rich warm-deep walnut wood base gradient
    canvas.drawRect(
      rect,
      Paint()
        ..shader = const LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [
            Color(0xFF332116),
            VestigeTokens.walnutMid,
            Color(0xFF21150F),
            VestigeTokens.walnutDeep,
          ],
          stops: [0.0, 0.34, 0.70, 1.0],
        ).createShader(rect),
    );

    // 2. Procedural organic walnut wood grain streaks & plank seam lines
    final grainDark = Paint()
      ..color = const Color(0x360C0704)
      ..style = PaintingStyle.stroke
      ..strokeWidth = 1.6;

    final grainWarm = Paint()
      ..color = const Color(0x1E6C482C)
      ..style = PaintingStyle.stroke
      ..strokeWidth = 1.1;

    final shiftX = parallax * 6.0;
    const grainCount = 46;
    for (int i = 0; i < grainCount; i++) {
      final yBase = (i / grainCount) * size.height;
      final path = Path();
      final freq = 0.008 + (i % 5) * 0.0022;
      final amp = 3.5 + (i % 4) * 2.4;
      final phase = i * 1.37;
      path.moveTo(-16, yBase);
      for (double x = 0; x <= size.width + 16; x += 28) {
        final wave = math.sin((x + shiftX) * freq + phase) * amp +
            math.cos((x - shiftX) * freq * 0.45 + phase * 1.7) * (amp * 0.45);
        path.lineTo(x, yBase + wave);
      }
      canvas.drawPath(path, i.isEven ? grainDark : grainWarm);
    }

    // Subtle horizontal walnut board joinery seams
    final seamPaint = Paint()
      ..color = const Color(0x450A0503)
      ..strokeWidth = 1.0;
    final seamHiPaint = Paint()
      ..color = const Color(0x168A5E3B)
      ..strokeWidth = 0.7;
    for (final frac in const [0.28, 0.58, 0.84]) {
      final y = size.height * frac;
      canvas.drawLine(Offset(0, y), Offset(size.width, y), seamPaint);
      canvas.drawLine(Offset(0, y + 1.0), Offset(size.width, y + 1.0), seamHiPaint);
    }

    // 3. Recessed leather/wood atelier desk work-mat debossed hairline frame
    final matRect = RRect.fromRectAndRadius(
      Rect.fromLTRB(12, 12, size.width - 12, size.height - 12),
      const Radius.circular(14),
    );
    canvas.drawRRect(
      matRect,
      Paint()
        ..color = const Color(0x24D4AF6A)
        ..style = PaintingStyle.stroke
        ..strokeWidth = 0.85,
    );
    canvas.drawRRect(
      RRect.fromRectAndRadius(
        Rect.fromLTRB(15.5, 15.5, size.width - 15.5, size.height - 15.5),
        const Radius.circular(11),
      ),
      Paint()
        ..color = const Color(0x36080402)
        ..style = PaintingStyle.stroke
        ..strokeWidth = 0.9,
    );

    // 4. Warm angled tungsten museum desk lamp spotlight pool pouring from top-left
    final lampOrigin = Alignment(-0.84 + parallax * 0.08, -0.88);
    canvas.drawRect(
      rect,
      Paint()
        ..shader = RadialGradient(
          center: lampOrigin,
          radius: 1.24,
          colors: [
            const Color(0x52FFE0A3),
            VestigeTokens.lampAmber.withValues(alpha: 0.26),
            const Color(0x1AD99A4E),
            const Color(0x087A4F26),
            const Color(0x00000000),
          ],
          stops: const [0.0, 0.22, 0.48, 0.74, 1.0],
        ).createShader(rect),
    );

    // Secondary soft warm tungsten pool illuminating the central print stack & memo slip
    final poolCenter = Alignment(-0.22 + parallax * 0.06, -0.24);
    canvas.drawRect(
      rect,
      Paint()
        ..shader = RadialGradient(
          center: poolCenter,
          radius: 0.82,
          colors: [
            VestigeTokens.lampAmber.withValues(alpha: 0.16),
            const Color(0x0CE8AE62),
            const Color(0x00000000),
          ],
          stops: const [0.0, 0.52, 1.0],
        ).createShader(rect),
    );

    // Subtle directional warm light beam cone sweeping diagonally from top-left lamp
    final conePath = Path()
      ..moveTo(-24, -24)
      ..lineTo(size.width * 0.48, -24)
      ..lineTo(size.width * 1.08, size.height * 0.74)
      ..lineTo(size.width * 0.08, size.height * 0.88)
      ..close();
    canvas.drawPath(
      conePath,
      Paint()
        ..maskFilter = const MaskFilter.blur(BlurStyle.normal, 46)
        ..shader = LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [
            const Color(0x28FFE2A8),
            VestigeTokens.lampAmber.withValues(alpha: 0.085),
            const Color(0x00000000),
          ],
          stops: const [0.0, 0.44, 1.0],
        ).createShader(rect),
    );

    // 5. Deep museum tabletop peripheral darkroom vignette grounding the prints & 3D objects
    canvas.drawRect(
      rect,
      Paint()
        ..shader = RadialGradient(
          center: const Alignment(-0.10, -0.12),
          radius: 0.94,
          colors: [
            const Color(0x00000000),
            const Color(0x3C0B0603),
            const Color(0xB8070402),
          ],
          stops: const [0.42, 0.76, 1.0],
        ).createShader(rect),
    );
  }

  @override
  bool shouldRepaint(covariant _AtelierWalnutDeskPainter oldDelegate) {
    return (oldDelegate.parallax - parallax).abs() > 0.002;
  }
}
