import 'dart:ui' as ui;

import 'package:flutter/scheduler.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_shaders/flutter_shaders.dart';
import 'package:motor/motor.dart';

import '../theme/vestige_tokens.dart';

/// Full-bleed 120Hz darkroom obsidian atmosphere driven by `atmosphere_veil.frag`.
/// Transitions smoothly into a liquid-light developing bath when [isScanning] is true.
class AtmosphereCanvas extends StatefulWidget {
  const AtmosphereCanvas({
    super.key,
    required this.accentRgb,
    this.isScanning = false,
  });

  final List<double> accentRgb;
  final bool isScanning;

  @override
  State<AtmosphereCanvas> createState() => _AtmosphereCanvasState();
}

class _AtmosphereCanvasState extends State<AtmosphereCanvas>
    with SingleTickerProviderStateMixin {
  late final Ticker _ticker;
  final ValueNotifier<double> _time = ValueNotifier<double>(0.0);

  @override
  void initState() {
    super.initState();
    _ticker = createTicker((elapsed) {
      _time.value = elapsed.inMicroseconds / 1000000.0;
    })
      ..start();
  }

  @override
  void dispose() {
    _ticker.dispose();
    _time.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return RepaintBoundary(
      child: ColoredBox(
        color: VestigeTokens.obsidianVoid,
        child: SingleMotionBuilder(
          value: widget.isScanning ? 1.0 : 0.0,
          motion: VestigeTokens.silkSettle,
          builder: (context, scanIntensity, _) {
            return ShaderBuilder(
              assetKey: 'shaders/atmosphere_veil.frag',
              (context, shader, child) {
                return CustomPaint(
                  painter: _AtmospherePainter(
                    shader: shader,
                    timeListenable: _time,
                    scanIntensity: scanIntensity,
                    accentRgb: widget.accentRgb,
                  ),
                  size: Size.infinite,
                );
              },
              child: const ColoredBox(color: VestigeTokens.obsidianVoid),
            );
          },
        ),
      ),
    );
  }
}

class _AtmospherePainter extends CustomPainter {
  _AtmospherePainter({
    required this.shader,
    required this.timeListenable,
    required this.scanIntensity,
    required this.accentRgb,
  }) : super(repaint: timeListenable);

  final ui.FragmentShader shader;
  final ValueNotifier<double> timeListenable;
  final double scanIntensity;
  final List<double> accentRgb;

  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty) return;
    shader
      ..setFloat(0, size.width)
      ..setFloat(1, size.height)
      ..setFloat(2, timeListenable.value)
      ..setFloat(3, scanIntensity)
      ..setFloat(4, accentRgb[0])
      ..setFloat(5, accentRgb[1])
      ..setFloat(6, accentRgb[2]);

    canvas.drawRect(
      Offset.zero & size,
      Paint()..shader = shader,
    );
  }

  @override
  bool shouldRepaint(covariant _AtmospherePainter oldDelegate) {
    return oldDelegate.scanIntensity != scanIntensity ||
        oldDelegate.accentRgb != accentRgb ||
        oldDelegate.shader != shader;
  }
}
