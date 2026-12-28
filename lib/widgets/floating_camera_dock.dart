import 'dart:ui' as ui;

import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:motor/motor.dart';

import '../theme/vestige_tokens.dart';

/// Sculptural bottom floating camera dock crafted from frosted obsidian glass
/// and brushed antique brass hairlines. Houses 3 mechanical-camera actions:
///   - Left: 岁印册 (Chronicle / jump to latest page)
///   - Center: Mechanical Shutter Release (opens Darkroom Capture)
///   - Right: 典藏匣 (Unbounded Relic Vault + owned count badge)
class FloatingCameraDock extends StatefulWidget {
  const FloatingCameraDock({
    super.key,
    required this.collectedCount,
    required this.onChronicleTap,
    required this.onShutterTap,
    required this.onVaultTap,
  });

  final int collectedCount;
  final VoidCallback onChronicleTap;
  final VoidCallback onShutterTap;
  final VoidCallback onVaultTap;

  @override
  State<FloatingCameraDock> createState() => _FloatingCameraDockState();
}

class _FloatingCameraDockState extends State<FloatingCameraDock> {
  bool _shutterPressed = false;

  @override
  Widget build(BuildContext context) {
    final bottomInset = MediaQuery.paddingOf(context).bottom;

    return Padding(
      padding: EdgeInsets.fromLTRB(24, 0, 24, bottomInset + 14),
      child: Center(
        heightFactor: 1.0,
        child: ConstrainedBox(
          constraints: const BoxConstraints(maxWidth: 344),
          child: Container(
            height: 70,
            decoration: BoxDecoration(
              borderRadius: BorderRadius.circular(36),
              boxShadow: const [
                BoxShadow(
                  color: Color(0x380B0B0D),
                  blurRadius: 28,
                  offset: Offset(0, 12),
                  spreadRadius: -4,
                ),
                BoxShadow(
                  color: Color(0x1A0B0B0D),
                  blurRadius: 6,
                  offset: Offset(0, 2),
                ),
              ],
            ),
            child: ClipRRect(
              borderRadius: BorderRadius.circular(36),
              child: BackdropFilter(
                filter: ui.ImageFilter.blur(sigmaX: 18, sigmaY: 18),
                child: Container(
                  decoration: BoxDecoration(
                    color: const Color(0xEB151519),
                    borderRadius: BorderRadius.circular(36),
                    border: Border.all(
                      color: VestigeTokens.hairlineGold,
                      width: 0.9,
                    ),
                  ),
                  padding: const EdgeInsets.symmetric(horizontal: 14),
                  child: Row(
                    mainAxisAlignment: MainAxisAlignment.spaceBetween,
                    children: [
                      // Left: 岁印册
                      Expanded(
                        child: _DockSideAction(
                          key: const Key('dock_chronicle_btn'),
                          label: '岁印册',
                          isActive: true,
                          iconPainter: _ChronicleIconPainter(
                            color: VestigeTokens.shimmerGold,
                          ),
                          onTap: () {
                            HapticFeedback.selectionClick();
                            widget.onChronicleTap();
                          },
                        ),
                      ),

                      // Center: Sculptural Leica Mechanical Shutter Button
                      Padding(
                        padding: const EdgeInsets.symmetric(horizontal: 10),
                        child: GestureDetector(
                          key: const Key('dock_shutter_btn'),
                          behavior: HitTestBehavior.opaque,
                          onTapDown: (_) {
                            setState(() => _shutterPressed = true);
                            HapticFeedback.lightImpact();
                          },
                          onTapUp: (_) {
                            setState(() => _shutterPressed = false);
                            HapticFeedback.mediumImpact();
                            widget.onShutterTap();
                          },
                          onTapCancel: () {
                            setState(() => _shutterPressed = false);
                          },
                          child: SingleMotionBuilder(
                            value: _shutterPressed ? 0.90 : 1.0,
                            motion: VestigeTokens.shutterPress,
                            builder: (context, scale, child) {
                              return Transform.scale(
                                scale: scale,
                                child: child,
                              );
                            },
                            child: SizedBox(
                              width: 54,
                              height: 54,
                              child: Stack(
                                alignment: Alignment.center,
                                children: [
                                  // Outer brushed antique brass barrel ring
                                  Container(
                                    width: 54,
                                    height: 54,
                                    decoration: BoxDecoration(
                                      shape: BoxShape.circle,
                                      gradient: const LinearGradient(
                                        begin: Alignment.topLeft,
                                        end: Alignment.bottomRight,
                                        colors: [
                                          Color(0xFFE5C887),
                                          Color(0xFFB89352),
                                          Color(0xFF7D6130),
                                        ],
                                      ),
                                      boxShadow: [
                                        BoxShadow(
                                          color: VestigeTokens.shimmerGold
                                              .withValues(alpha: 0.25),
                                          blurRadius: 12,
                                        ),
                                      ],
                                    ),
                                  ),
                                  // Recessed obsidian collar
                                  Container(
                                    width: 47,
                                    height: 47,
                                    decoration: const BoxDecoration(
                                      shape: BoxShape.circle,
                                      color: VestigeTokens.obsidianVoid,
                                    ),
                                  ),
                                  // Tactile shutter release core
                                  Container(
                                    width: 39,
                                    height: 39,
                                    decoration: BoxDecoration(
                                      shape: BoxShape.circle,
                                      gradient: const RadialGradient(
                                        center: Alignment(-0.25, -0.3),
                                        radius: 0.9,
                                        colors: [
                                          Color(0xFF34333B),
                                          Color(0xFF18181D),
                                        ],
                                      ),
                                      border: Border.all(
                                        color: VestigeTokens.shimmerGold
                                            .withValues(alpha: 0.52),
                                        width: 0.85,
                                      ),
                                    ),
                                    child: Center(
                                      child: Container(
                                        width: 8,
                                        height: 8,
                                        decoration: const BoxDecoration(
                                          shape: BoxShape.circle,
                                          color: VestigeTokens.cinnabarSeal,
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

                      // Right: 典藏匣 (with owned relic count badge, NEVER catalog total)
                      Expanded(
                        child: _DockSideAction(
                          key: const Key('dock_vault_btn'),
                          label: '典藏匣',
                          badgeCount: widget.collectedCount,
                          isActive: false,
                          iconPainter: _VaultIconPainter(
                            color: VestigeTokens.ivoryText,
                          ),
                          onTap: () {
                            HapticFeedback.selectionClick();
                            widget.onVaultTap();
                          },
                        ),
                      ),
                    ],
                  ),
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}

class _DockSideAction extends StatefulWidget {
  const _DockSideAction({
    super.key,
    required this.label,
    required this.iconPainter,
    required this.onTap,
    required this.isActive,
    this.badgeCount,
  });

  final String label;
  final CustomPainter iconPainter;
  final VoidCallback onTap;
  final bool isActive;
  final int? badgeCount;

  @override
  State<_DockSideAction> createState() => _DockSideActionState();
}

class _DockSideActionState extends State<_DockSideAction> {
  bool _pressed = false;

  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onTapDown: (_) => setState(() => _pressed = true),
      onTapUp: (_) {
        setState(() => _pressed = false);
        widget.onTap();
      },
      onTapCancel: () => setState(() => _pressed = false),
      child: SingleMotionBuilder(
        value: _pressed ? 0.93 : 1.0,
        motion: VestigeTokens.snappyDetent,
        builder: (context, scale, child) {
          return Transform.scale(scale: scale, child: child);
        },
        child: SizedBox(
          height: 54,
          child: Column(
            mainAxisAlignment: MainAxisAlignment.center,
            children: [
              Stack(
                clipBehavior: Clip.none,
                children: [
                  SizedBox(
                    width: 22,
                    height: 22,
                    child: CustomPaint(painter: widget.iconPainter),
                  ),
                  if (widget.badgeCount != null)
                    Positioned(
                      right: -13,
                      top: -5,
                      child: Container(
                        padding: const EdgeInsets.symmetric(
                          horizontal: 5,
                          vertical: 1.5,
                        ),
                        decoration: BoxDecoration(
                          color: VestigeTokens.antiqueBrass,
                          borderRadius: BorderRadius.circular(8),
                        ),
                        child: Text(
                          '${widget.badgeCount}',
                          style: VestigeTokens.archivalMeta.copyWith(
                            fontSize: 9,
                            fontWeight: FontWeight.w600,
                            letterSpacing: 0.4,
                            color: VestigeTokens.obsidianVoid,
                          ),
                        ),
                      ),
                    ),
                ],
              ),
              const SizedBox(height: 5),
              Text(
                widget.label,
                style: VestigeTokens.darkMicroLabel.copyWith(
                  fontSize: 10.5,
                  letterSpacing: 1.8,
                  color: widget.isActive
                      ? VestigeTokens.shimmerGold
                      : VestigeTokens.parchmentMuted,
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _ChronicleIconPainter extends CustomPainter {
  const _ChronicleIconPainter({required this.color});
  final Color color;

  @override
  void paint(Canvas canvas, Size size) {
    final p = Paint()
      ..color = color
      ..style = PaintingStyle.stroke
      ..strokeWidth = 1.3
      ..strokeCap = StrokeCap.round
      ..strokeJoin = StrokeJoin.round;

    final rect = Rect.fromLTWH(3.5, 3, size.width - 7, size.height - 6);
    canvas.drawRRect(
      RRect.fromRectAndRadius(rect, const Radius.circular(2.5)),
      p,
    );
    // Bookbinding spine line
    canvas.drawLine(
      Offset(rect.left + 4.2, rect.top),
      Offset(rect.left + 4.2, rect.bottom),
      p,
    );
    // Framed inner photo rectangle
    canvas.drawRect(
      Rect.fromLTWH(rect.left + 7.2, rect.top + 3.8, 5.8, 5.0),
      p..strokeWidth = 1.0,
    );
  }

  @override
  bool shouldRepaint(covariant _ChronicleIconPainter oldDelegate) =>
      oldDelegate.color != color;
}

class _VaultIconPainter extends CustomPainter {
  const _VaultIconPainter({required this.color});
  final Color color;

  @override
  void paint(Canvas canvas, Size size) {
    final p = Paint()
      ..color = color
      ..style = PaintingStyle.stroke
      ..strokeWidth = 1.3
      ..strokeCap = StrokeCap.round
      ..strokeJoin = StrokeJoin.round;

    final cx = size.width / 2;
    final cy = size.height / 2;
    // Outer relic medallion circle
    canvas.drawCircle(Offset(cx, cy), 8.2, p);
    // Inner diamond star
    final path = Path()
      ..moveTo(cx, cy - 4.2)
      ..lineTo(cx + 3.4, cy)
      ..lineTo(cx, cy + 4.2)
      ..lineTo(cx - 3.4, cy)
      ..close();
    canvas.drawPath(path, p..strokeWidth = 1.05);
  }

  @override
  bool shouldRepaint(covariant _VaultIconPainter oldDelegate) =>
      oldDelegate.color != color;
}
