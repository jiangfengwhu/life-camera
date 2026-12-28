import 'dart:ui' as ui;

import 'package:flutter/scheduler.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_shaders/flutter_shaders.dart';
import 'package:motor/motor.dart';

import '../theme/vestige_tokens.dart';

/// Full-bleed 120Hz darkroom obsidian & celestial velvet atmosphere driven by
/// `atmosphere_veil.frag`. Transitions smoothly into a liquid-light developing
/// bath when [isScanning] is true, and degrades gracefully when shaders are
/// unavailable.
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

  Color _fallbackAccentColor() {
    final r = widget.accentRgb.isNotEmpty
        ? (widget.accentRgb[0].clamp(0.0, 1.0) * 255).round()
        : 142;
    final g = widget.accentRgb.length > 1
        ? (widget.accentRgb[1].clamp(0.0, 1.0) * 255).round()
        : 168;
    final b = widget.accentRgb.length > 2
        ? (widget.accentRgb[2].clamp(0.0, 1.0) * 255).round()
        : 184;
    return Color.fromRGBO(r, g, b, widget.isScanning ? 0.16 : 0.08);
  }

  @override
  Widget build(BuildContext context) {
    final fallbackTint = _fallbackAccentColor();
    return RepaintBoundary(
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
            // Graceful obsidian darkroom vignette fallback when shader is unavailable
            child: DecoratedBox(
              decoration: BoxDecoration(
                gradient: RadialGradient(
                  center: const Alignment(-0.35, -0.45),
                  radius: 1.25,
                  colors: [
                    fallbackTint,
                    VestigeTokens.velvetTray,
                    VestigeTokens.obsidianVoid,
                  ],
                  stops: const [0.0, 0.45, 1.0],
                ),
              ),
            ),
          );
        },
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
    final r = accentRgb.isNotEmpty ? accentRgb[0] : 0.56;
    final g = accentRgb.length > 1 ? accentRgb[1] : 0.66;
    final b = accentRgb.length > 2 ? accentRgb[2] : 0.72;

    shader
      ..setFloat(0, size.width)
      ..setFloat(1, size.height)
      ..setFloat(2, timeListenable.value)
      ..setFloat(3, scanIntensity)
      ..setFloat(4, r)
      ..setFloat(5, g)
      ..setFloat(6, b);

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
