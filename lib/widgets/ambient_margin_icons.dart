import 'dart:math' as math;

import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:motor/motor.dart';

import '../models/moment_models.dart';
import '../theme/vestige_tokens.dart';
import 'rive_interactive_stage.dart';

/// Minimalist physical micro-icons tucked naturally into the margins of the
/// full-screen cotton album page — ZERO header, ZERO nav bar, ZERO text labels.
///
/// 1. Top-right: Crimson silk ribbon bookmark tab with etched wax-seal glyph -> Unbounded Relic Folio
/// 2. Bottom-right: Floating etched-brass mechanical Leica iris aperture icon -> Darkroom Capture
/// 3. Bottom-left: Whisper-faint blind-debossed spine star glyph -> Cloud-Config Inspector
class AmbientMarginIcons extends StatefulWidget {
  const AmbientMarginIcons({
    super.key,
    required this.onOpenFolio,
    required this.onOpenCapture,
    required this.onOpenCloudInspector,
    this.hasNewCloudPulse = false,
  });

  final VoidCallback onOpenFolio;
  final VoidCallback onOpenCapture;
  final VoidCallback onOpenCloudInspector;
  final bool hasNewCloudPulse;

  @override
  State<AmbientMarginIcons> createState() => _AmbientMarginIconsState();
}

class _AmbientMarginIconsState extends State<AmbientMarginIcons> {
  bool _shutterDown = false;
  bool _bookmarkDown = false;

  @override
  Widget build(BuildContext context) {
    return IgnorePointer(
      ignoring: false,
      child: Stack(
        children: [
          // 1. Top-Right: Physical Silk Ribbon Bookmark tucked at top edge of the album
          Positioned(
            top: 0,
            right: 26,
            child: SafeArea(
              bottom: false,
              child: GestureDetector(
                behavior: HitTestBehavior.opaque,
                onTapDown: (_) {
                  setState(() => _bookmarkDown = true);
                  HapticFeedback.selectionClick();
                },
                onTapUp: (_) {
                  setState(() => _bookmarkDown = false);
                  widget.onOpenFolio();
                },
                onTapCancel: () => setState(() => _bookmarkDown = false),
                child: SingleMotionBuilder(
                  value: _bookmarkDown ? 7.0 : 0.0,
                  motion: VestigeTokens.snappyDetent,
                  builder: (context, pullY, child) => Transform.translate(
                    offset: Offset(0, pullY),
                    child: child,
                  ),
                  child: Padding(
                    padding: const EdgeInsets.only(top: 2, left: 10, bottom: 10),
                    child: CustomPaint(
                      size: const Size(28, 46),
                      painter: _SilkBookmarkIconPainter(),
                    ),
                  ),
                ),
              ),
            ),
          ),

          // 2. Bottom-Right: Minimalist floating etched-brass Leica iris shutter micro-icon
          Positioned(
            right: 22,
            bottom: 18,
            child: SafeArea(
              top: false,
              child: GestureDetector(
                behavior: HitTestBehavior.opaque,
                onTapDown: (_) {
                  setState(() => _shutterDown = true);
                  HapticFeedback.lightImpact();
                },
                onTapUp: (_) {
                  setState(() => _shutterDown = false);
                  HapticFeedback.mediumImpact();
                  widget.onOpenCapture();
                },
                onTapCancel: () => setState(() => _shutterDown = false),
                child: SingleMotionBuilder(
                  value: _shutterDown ? 0.86 : 1.0,
                  motion: VestigeTokens.snappyDetent,
                  builder: (context, scale, child) =>
                      Transform.scale(scale: scale, child: child),
                  child: Container(
                    width: 48,
                    height: 48,
                    decoration: BoxDecoration(
                      shape: BoxShape.circle,
                      color: const Color(0xE0251F1A),
                      border: Border.all(
                        color: const Color(0xAAAE9160),
                        width: 0.9,
                      ),
                      boxShadow: const [
                        BoxShadow(
                          color: Color(0x3A241B12),
                          offset: Offset(0, 6),
                          blurRadius: 14,
                        ),
                      ],
                    ),
                    child: Center(
                      child: RiveInteractiveStage(
                        kind: RiveStageKind.shutterIris,
                        size: 40,
                        isActive: _shutterDown,
                        rarity: RarityTier.gilded,
                      ),
                    ),
                  ),
                ),
              ),
            ),
          ),

          // 3. Bottom-Left: Quiet blind-debossed star mark tucked along bookbinding margin
          Positioned(
            left: 22,
            bottom: 24,
            child: SafeArea(
              top: false,
              child: GestureDetector(
                behavior: HitTestBehavior.opaque,
                onTap: () {
                  HapticFeedback.selectionClick();
                  widget.onOpenCloudInspector();
                },
                child: SizedBox(
                  width: 36,
                  height: 36,
                  child: Center(
                    child: CustomPaint(
                      size: const Size(16, 16),
                      painter: _DebossedStarGlyphPainter(
                        active: widget.hasNewCloudPulse,
                      ),
                    ),
                  ),
                ),
              ),
            ),
          ),
        ],
      ),
    );
  }
}

/// Crimson-burgundy woven silk ribbon bookmark peeking from top of album page,
/// stamped with a minimalist gilded seal emblem (opens the back-cover Folio).
class _SilkBookmarkIconPainter extends CustomPainter {
  @override
  void paint(Canvas canvas, Size size) {
    final w = size.width;
    final h = size.height;

    final ribbonPath = Path()
      ..moveTo(0, 0)
      ..lineTo(w, 0)
      ..lineTo(w, h)
      ..lineTo(w * 0.5, h - 9)
      ..lineTo(0, h)
      ..close();

    // Soft shadow onto cotton rag page
    canvas.save();
    canvas.translate(1.5, 3.0);
    canvas.drawPath(
      ribbonPath,
      Paint()
        ..color = const Color(0x3D261914)
        ..maskFilter = const MaskFilter.blur(BlurStyle.normal, 4.5),
    );
    canvas.restore();

    // Rich satin gradient
    canvas.drawPath(
      ribbonPath,
      Paint()
        ..shader = const LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [
            Color(0xFF8C362F),
            Color(0xFF6B2420),
          ],
        ).createShader(Offset.zero & size),
    );

    // Fine gold edge piping
    canvas.drawLine(
      Offset(2.5, 0),
      Offset(2.5, h - 2),
      Paint()
        ..color = const Color(0x45E6C98C)
        ..strokeWidth = 0.65,
    );
    canvas.drawLine(
      Offset(w - 2.5, 0),
      Offset(w - 2.5, h - 2),
      Paint()
        ..color = const Color(0x45E6C98C)
        ..strokeWidth = 0.65,
    );

    // Minimalist etched wax-seal ring & 4-point star glyph in gold foil
    final c = Offset(w * 0.5, h * 0.44);
    final foil = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = 0.9
      ..color = const Color(0xD8EBD095);
    canvas.drawCircle(c, 6.2, foil);

    final star = Path();
    for (int i = 0; i < 8; i++) {
      final r = i.isEven ? 3.5 : 1.3;
      final a = -math.pi / 2 + i * math.pi / 4;
      final pt = c + Offset(math.cos(a) * r, math.sin(a) * r);
      if (i == 0) {
        star.moveTo(pt.dx, pt.dy);
      } else {
        star.lineTo(pt.dx, pt.dy);
      }
    }
    star.close();
    canvas.drawPath(star, Paint()..color = const Color(0xE8EBD095));
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}

class _DebossedStarGlyphPainter extends CustomPainter {
  _DebossedStarGlyphPainter({required this.active});

  final bool active;

  @override
  void paint(Canvas canvas, Size size) {
    final c = size.center(Offset.zero);
    final p = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = 1.0
      ..color = active
          ? const Color(0xB83C7872)
          : const Color(0x686E6254);

    canvas.drawCircle(c, 6.5, p);
    final r = 3.4;
    canvas.drawLine(c - Offset(r, 0), c + Offset(r, 0), p);
    canvas.drawLine(c - Offset(0, r), c + Offset(0, r), p);
  }

  @override
  bool shouldRepaint(covariant _DebossedStarGlyphPainter oldDelegate) {
    return oldDelegate.active != active;
  }
}
