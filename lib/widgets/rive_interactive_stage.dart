import 'dart:math' as math;

import 'package:flutter/scheduler.dart';
import 'package:flutter/widgets.dart';
import 'package:rive/rive.dart' as rive;

import '../models/moment_models.dart';
import '../theme/vestige_tokens.dart';

enum RiveStageKind {
  shutterIris,
  resonanceAstrolabe,
}

/// Rive 0.15 interactive state-machine stage with an art-directed procedural
/// vector twin when designer `.riv` binaries have not yet been supplied.
///
/// Dropping `assets/rive/shutter_iris.riv` or `assets/rive/resonance_orb.riv`
/// automatically activates the native Rive runtime with identical inputs:
/// `pressed`, `phase`, `rarity`, and `pulse`.
class RiveInteractiveStage extends StatefulWidget {
  const RiveInteractiveStage({
    super.key,
    required this.kind,
    this.riveAssetPath,
    this.size = 64,
    this.isActive = false,
    this.phase = 0,
    this.rarity = RarityTier.gilded,
  });

  final RiveStageKind kind;
  final String? riveAssetPath;
  final double size;
  final bool isActive;
  final int phase;
  final RarityTier rarity;

  @override
  State<RiveInteractiveStage> createState() => _RiveInteractiveStageState();
}

class _RiveInteractiveStageState extends State<RiveInteractiveStage>
    with SingleTickerProviderStateMixin {
  late final Ticker _ticker;
  final ValueNotifier<double> _time = ValueNotifier<double>(0.0);
  rive.FileLoader? _fileLoader;
  rive.RiveWidgetController? _riveController;

  @override
  void initState() {
    super.initState();
    _ticker = createTicker((elapsed) {
      _time.value = elapsed.inMicroseconds / 1000000.0;
    })
      ..start();
    _initRiveLoader();
  }

  void _initRiveLoader() {
    final path = widget.riveAssetPath;
    if (path != null && path.isNotEmpty) {
      _fileLoader = rive.FileLoader.fromAsset(
        path,
        riveFactory: rive.Factory.flutter,
      );
    }
  }

  @override
  void didUpdateWidget(covariant RiveInteractiveStage oldWidget) {
    super.didUpdateWidget(oldWidget);
    _syncRiveInputs();
  }

  void _syncRiveInputs() {
    final controller = _riveController;
    if (controller == null) return;
    // ignore: deprecated_member_use
    controller.stateMachine.boolean('pressed')?.value = widget.isActive;
    // ignore: deprecated_member_use
    controller.stateMachine.number('phase')?.value = widget.phase.toDouble();
    // ignore: deprecated_member_use
    controller.stateMachine.number('rarity')?.value = widget.rarity.shaderIndex;
  }

  @override
  void dispose() {
    _fileLoader?.dispose();
    _ticker.dispose();
    _time.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final fallback = SizedBox.square(
      dimension: widget.size,
      child: CustomPaint(
        painter: switch (widget.kind) {
          RiveStageKind.shutterIris => _ShutterIrisVectorPainter(
              timeListenable: _time,
              isPressed: widget.isActive,
              accent: widget.rarity.glowColor,
            ),
          RiveStageKind.resonanceAstrolabe => _ResonanceAstrolabePainter(
              timeListenable: _time,
              phase: widget.phase,
              accent: widget.rarity.glowColor,
            ),
        },
      ),
    );

    final loader = _fileLoader;
    if (loader == null) return fallback;

    return SizedBox.square(
      dimension: widget.size,
      child: rive.RiveWidgetBuilder(
        fileLoader: loader,
        onLoaded: (state) {
          _riveController = state.controller;
          _syncRiveInputs();
        },
        builder: (context, state) => switch (state) {
          rive.RiveLoaded() => rive.RiveWidget(
              controller: state.controller,
              fit: rive.Fit.contain,
            ),
          rive.RiveLoading() || rive.RiveFailed() => fallback,
        },
      ),
    );
  }
}

/// Mechanical Leica-inspired 8-blade iris shutter vector painter (120Hz).
class _ShutterIrisVectorPainter extends CustomPainter {
  _ShutterIrisVectorPainter({
    required this.timeListenable,
    required this.isPressed,
    required this.accent,
  }) : super(repaint: timeListenable);

  final ValueNotifier<double> timeListenable;
  final bool isPressed;
  final Color accent;

  @override
  void paint(Canvas canvas, Size size) {
    final center = size.center(Offset.zero);
    final radius = size.shortestSide * 0.46;
    final t = timeListenable.value;

    // Knurled outer brass bezel ring
    final ringPaint = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = 1.2
      ..color = VestigeTokens.archivalPaper.withValues(alpha: 0.45);
    canvas.drawCircle(center, radius, ringPaint);

    final tickPaint = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = 1.0
      ..color = accent.withValues(alpha: 0.38);
    for (int i = 0; i < 24; i++) {
      final a = i * math.pi * 2 / 24 + t * 0.14;
      final r0 = radius - (i % 3 == 0 ? 4.2 : 2.2);
      canvas.drawLine(
        center + Offset(math.cos(a) * r0, math.sin(a) * r0),
        center + Offset(math.cos(a) * radius, math.sin(a) * radius),
        tickPaint,
      );
    }

    // 8 kinetic iris blades contracting smoothly when pressed
    final irisOpen = isPressed ? 0.24 : (0.50 + 0.04 * math.sin(t * 2.0));
    final bladePaint = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = 1.15
      ..color = VestigeTokens.archivalPaper.withValues(alpha: 0.78);

    for (int i = 0; i < 8; i++) {
      final a = i * math.pi / 4 + t * 0.28 + (isPressed ? 0.35 : 0.0);
      final p1 = center + Offset(math.cos(a) * radius * 0.78, math.sin(a) * radius * 0.78);
      final tangentAngle = a + math.pi * 0.62;
      final p2 = center +
          Offset(
            math.cos(tangentAngle) * radius * irisOpen,
            math.sin(tangentAngle) * radius * irisOpen,
          );
      canvas.drawLine(p1, p2, bladePaint);
    }

    // Center luminous ruby-brass core dot
    canvas.drawCircle(
      center,
      isPressed ? 4.2 : 3.0,
      Paint()..color = accent.withValues(alpha: 0.92),
    );
  }

  @override
  bool shouldRepaint(covariant _ShutterIrisVectorPainter oldDelegate) {
    return oldDelegate.isPressed != isPressed || oldDelegate.accent != accent;
  }
}

/// Orbital semantic resonance astrolabe rendered while the Decision model evaluates.
class _ResonanceAstrolabePainter extends CustomPainter {
  _ResonanceAstrolabePainter({
    required this.timeListenable,
    required this.phase,
    required this.accent,
  }) : super(repaint: timeListenable);

  final ValueNotifier<double> timeListenable;
  final int phase;
  final Color accent;

  @override
  void paint(Canvas canvas, Size size) {
    final c = size.center(Offset.zero);
    final r = size.shortestSide * 0.44;
    final t = timeListenable.value;
    final speed = phase == 1 ? 1.85 : 0.45;

    final hairline = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = 1.0
      ..color = accent.withValues(alpha: 0.34);

    canvas.drawCircle(c, r, hairline);
    canvas.drawCircle(
      c,
      r * 0.72,
      hairline..color = VestigeTokens.archivalPaper.withValues(alpha: 0.22),
    );

    // Three counter-rotating elliptical orbital arcs
    for (int i = 0; i < 3; i++) {
      canvas.save();
      canvas.translate(c.dx, c.dy);
      canvas.rotate(t * speed * (i.isEven ? 1.0 : -0.75) + i * math.pi / 3);
      final rect = Rect.fromCenter(
        center: Offset.zero,
        width: r * 1.92,
        height: r * (0.64 + i * 0.16),
      );
      canvas.drawOval(
        rect,
        Paint()
          ..style = PaintingStyle.stroke
          ..strokeWidth = 1.2
          ..color = accent.withValues(alpha: 0.55 - i * 0.12),
      );

      // Orbiting star mote
      final starAngle = t * (2.2 + i * 0.6);
      final sx = math.cos(starAngle) * rect.width * 0.5;
      final sy = math.sin(starAngle) * rect.height * 0.5;
      canvas.drawCircle(
        Offset(sx, sy),
        2.3,
        Paint()..color = VestigeTokens.archivalPaper.withValues(alpha: 0.9),
      );
      canvas.restore();
    }

    // Center pulsing aperture seed
    final pulse = 0.78 + 0.22 * math.sin(t * 4.5);
    canvas.drawCircle(
      c,
      5.5 * pulse,
      Paint()
        ..color = accent.withValues(alpha: 0.85)
        ..maskFilter = const MaskFilter.blur(BlurStyle.normal, 4),
    );
    canvas.drawCircle(
      c,
      2.6,
      Paint()..color = VestigeTokens.archivalPaper,
    );
  }

  @override
  bool shouldRepaint(covariant _ResonanceAstrolabePainter oldDelegate) {
    return oldDelegate.phase != phase || oldDelegate.accent != accent;
  }
}
