import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:motor/motor.dart';

import '../theme/vestige_tokens.dart';

/// Physically-rendered machined knurled antique brass mechanical shutter button
/// shared across the Xuan paper Chronicle dock and the Obsidian Darkroom bench.
///
/// Uses high-resolution physically shaded PNG assets (`assets/objects/shutter_ring_brass.png`
/// and `assets/objects/shutter_core_knurled.png`):
/// - Outer 72-tooth knurled brass collar remains firmly anchored in its housing.
/// - Inner ruby-enamel & brass shutter core depresses along the Z-axis on press
///   (scales down, shifts slightly downward, deepens internal socket shadow)
///   and rebounds crisply via `motor` 2.0 `VestigeTokens.shutterPress` spring.
class MechanicalShutterButton extends StatefulWidget {
  const MechanicalShutterButton({
    super.key,
    required this.onPressed,
    this.size = 66,
    this.isDarkSurface = false,
    this.isBusy = false,
  });

  final VoidCallback onPressed;
  final double size;
  final bool isDarkSurface;
  final bool isBusy;

  @override
  State<MechanicalShutterButton> createState() =>
      _MechanicalShutterButtonState();
}

class _MechanicalShutterButtonState extends State<MechanicalShutterButton> {
  bool _pressed = false;

  void _handleTapDown(TapDownDetails _) {
    if (widget.isBusy) return;
    setState(() => _pressed = true);
    HapticFeedback.lightImpact();
  }

  void _handleTapUp(TapUpDetails _) {
    if (widget.isBusy) return;
    setState(() => _pressed = false);
    HapticFeedback.mediumImpact();
    widget.onPressed();
  }

  void _handleTapCancel() {
    if (_pressed) setState(() => _pressed = false);
  }

  @override
  Widget build(BuildContext context) {
    final dim = widget.size;

    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onTapDown: _handleTapDown,
      onTapUp: _handleTapUp,
      onTapCancel: _handleTapCancel,
      child: SingleMotionBuilder(
        value: _pressed ? 1.0 : 0.0,
        motion: VestigeTokens.shutterPress,
        builder: (context, pressProgress, _) {
          final clampedPress = pressProgress.clamp(0.0, 1.15);
          // Core depresses cleanly into the recessed black lacquer socket
          final coreScale = 1.0 - clampedPress * 0.095;
          final coreSinkY = clampedPress * 1.6;
          final outerScale = 1.0 - clampedPress * 0.015;

          return Transform.scale(
            scale: outerScale,
            child: SizedBox.square(
              dimension: dim,
              child: Stack(
                alignment: Alignment.center,
                clipBehavior: Clip.none,
                children: [
                  // Grounded contact ambient occlusion + directional shadow beneath brass housing
                  Transform.translate(
                    offset: Offset(0, dim * 0.065),
                    child: Container(
                      width: dim * 0.90,
                      height: dim * 0.90,
                      decoration: BoxDecoration(
                        shape: BoxShape.circle,
                        boxShadow: [
                          BoxShadow(
                            color: widget.isDarkSurface
                                ? const Color(0xAA000000)
                                : const Color(0x361A1816),
                            blurRadius: dim * 0.24,
                            spreadRadius: 1,
                          ),
                          if (widget.isDarkSurface && !widget.isBusy)
                            BoxShadow(
                              color: VestigeTokens.shimmerGold
                                  .withValues(alpha: 0.22),
                              blurRadius: dim * 0.32,
                            ),
                        ],
                      ),
                    ),
                  ),

                  // Layer 1: Static Machined 72-Tooth Knurled Antique Brass Collar & Socket
                  Opacity(
                    opacity: widget.isBusy ? 0.68 : 1.0,
                    child: Image.asset(
                      'assets/objects/shutter_ring_brass.png',
                      width: dim,
                      height: dim,
                      fit: BoxFit.contain,
                      filterQuality: FilterQuality.high,
                    ),
                  ),

                  // Layer 2: Deepening inner socket shadow when shutter core sinks
                  if (clampedPress > 0.02)
                    Container(
                      width: dim * 0.68,
                      height: dim * 0.68,
                      decoration: BoxDecoration(
                        shape: BoxShape.circle,
                        boxShadow: [
                          BoxShadow(
                            color: Color.fromARGB(
                              (clampedPress * 140).round().clamp(0, 175),
                              0,
                              0,
                              0,
                            ),
                            blurRadius: 8,
                            spreadRadius: 1,
                          ),
                        ],
                      ),
                    ),

                  // Layer 3: Depressible Inner Brass & Ruby Enamel Shutter Core
                  Transform.translate(
                    offset: Offset(0, coreSinkY),
                    child: Transform.scale(
                      scale: coreScale,
                      child: ColorFiltered(
                        colorFilter: widget.isBusy
                            ? const ColorFilter.mode(
                                Color(0x44141210),
                                BlendMode.srcATop,
                              )
                            : const ColorFilter.mode(
                                Color(0x00000000),
                                BlendMode.srcOver,
                              ),
                        child: Image.asset(
                          'assets/objects/shutter_core_knurled.png',
                          width: dim,
                          height: dim,
                          fit: BoxFit.contain,
                          filterQuality: FilterQuality.high,
                        ),
                      ),
                    ),
                  ),

                  // Subtle press darkening over the core to sell physical Z-axis depression
                  if (clampedPress > 0.02)
                    IgnorePointer(
                      child: Container(
                        width: dim * 0.64,
                        height: dim * 0.64,
                        decoration: BoxDecoration(
                          shape: BoxShape.circle,
                          color: Color.fromARGB(
                            (clampedPress * 42).round().clamp(0, 65),
                            0,
                            0,
                            0,
                          ),
                        ),
                      ),
                    ),
                ],
              ),
            ),
          );
        },
      ),
    );
  }
}
