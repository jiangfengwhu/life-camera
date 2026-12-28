import 'dart:math' as math;

import 'package:flutter/scheduler.dart';
import 'package:flutter/widgets.dart';
import 'package:motor/motor.dart';
import 'package:rive/rive.dart' as rive;

import '../models/moment_models.dart';
import '../theme/vestige_tokens.dart';

enum RiveStageKind {
  shutterIris,
  resonanceAstrolabe,
  waxStampSeal,
}

/// Rive 0.15 interactive state-machine stage with an art-directed 120Hz
/// spring-smoothed procedural vector twin when designer `.riv` binaries have
/// not yet been supplied.
///
/// Dropping `assets/rive/shutter_iris.riv`, `assets/rive/resonance_orb.riv`,
/// or `assets/rive/wax_stamp.riv` automatically activates the native Rive
/// runtime with identical state-machine inputs:
/// `pressed` (bool), `phase` (number), `rarity` (number), and `pulse` (trigger).
class RiveInteractiveStage extends StatefulWidget {
  const RiveInteractiveStage({
    super.key,
    required this.kind,
    this.riveAssetPath,
    this.size = 64,
    this.isActive = false,
    this.phase = 0,
    this.pulseCount = 0,
    this.rarity = RarityTier.gilded,
  });

  final RiveStageKind kind;
  final String? riveAssetPath;
  final double size;
  final bool isActive;
  final int phase;

  /// Incrementing this counter fires the Rive `pulse` trigger and triggers a
  /// spring shockwave in the procedural fallback.
  final int pulseCount;
  final RarityTier rarity;

  @override
  State<RiveInteractiveStage> createState() => _RiveInteractiveStageState();
}

class _RiveInteractiveStageState extends State<RiveInteractiveStage>
    with TickerProviderStateMixin {
  late final Ticker _ticker;
  late final SingleMotionController _activeSpring;
  late final SingleMotionController _phaseSpring;
  late final Listenable _repaintListenable;
  final ValueNotifier<double> _time = ValueNotifier<double>(0.0);

  rive.FileLoader? _fileLoader;
  rive.RiveWidgetController? _riveController;
  double _lastPulseTime = -10.0;

  @override
  void initState() {
    super.initState();
    _activeSpring = SingleMotionController(
      motion: VestigeTokens.tactilePress,
      vsync: this,
      initialValue: widget.isActive ? 1.0 : 0.0,
    );
    _phaseSpring = SingleMotionController(
      motion: VestigeTokens.editorialReveal,
      vsync: this,
      initialValue: widget.phase.toDouble(),
    );
    _repaintListenable = Listenable.merge([
      _time,
      _activeSpring,
      _phaseSpring,
    ]);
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
    } else {
      _fileLoader = null;
    }
  }

  @override
  void didUpdateWidget(covariant RiveInteractiveStage oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.riveAssetPath != widget.riveAssetPath) {
      _fileLoader?.dispose();
      _riveController = null;
      _initRiveLoader();
    }
    if (oldWidget.isActive != widget.isActive) {
      _activeSpring.animateTo(widget.isActive ? 1.0 : 0.0);
    }
    if (oldWidget.phase != widget.phase) {
      _phaseSpring.animateTo(widget.phase.toDouble());
    }
    if (oldWidget.pulseCount != widget.pulseCount) {
      _lastPulseTime = _time.value;
      _fireRivePulse();
    }
    _syncRiveInputs();
  }

  void _fireRivePulse() {
    final controller = _riveController;
    if (controller == null) return;
    // ignore: deprecated_member_use
    controller.stateMachine.trigger('pulse')?.fire();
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
    _activeSpring.dispose();
    _phaseSpring.dispose();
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
              repaint: _repaintListenable,
              timeListenable: _time,
              activeSpring: _activeSpring,
              accent: widget.rarity.glowColor,
            ),
          RiveStageKind.resonanceAstrolabe => _ResonanceAstrolabePainter(
              repaint: _repaintListenable,
              timeListenable: _time,
              phaseSpring: _phaseSpring,
              lastPulseTime: _lastPulseTime,
              accent: widget.rarity.glowColor,
            ),
          RiveStageKind.waxStampSeal => _WaxStampSealPainter(
              repaint: _repaintListenable,
              timeListenable: _time,
              activeSpring: _activeSpring,
              lastPulseTime: _lastPulseTime,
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
/// Driven by `motor` 2.0 spring contraction for tactile detent weight.
class _ShutterIrisVectorPainter extends CustomPainter {
  _ShutterIrisVectorPainter({
    required super.repaint,
    required this.timeListenable,
    required this.activeSpring,
    required this.accent,
  });

  final ValueNotifier<double> timeListenable;
  final SingleMotionController activeSpring;
  final Color accent;

  @override
  void paint(Canvas canvas, Size size) {
    final center = size.center(Offset.zero);
    final radius = size.shortestSide * 0.46;
    final t = timeListenable.value;
    final press = activeSpring.value.clamp(-0.15, 1.2);

    // Knurled outer brass bezel ring
    final ringPaint = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = 1.15
      ..color = VestigeTokens.archivalPaper.withValues(alpha: 0.48);
    canvas.drawCircle(center, radius, ringPaint);

    // Subtle specular highlight arc along upper-left bezel
    canvas.drawArc(
      Rect.fromCircle(center: center, radius: radius - 0.6),
      -math.pi * 0.85,
      math.pi * 0.55,
      false,
      Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = 0.9
        ..strokeCap = StrokeCap.round
        ..color = accent.withValues(alpha: 0.52 + 0.18 * press.clamp(0.0, 1.0)),
    );

    // Alternating precision bezel ticks
    final tickPaint = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = 0.95;
    for (int i = 0; i < 24; i++) {
      final a = i * math.pi * 2 / 24 + t * 0.12 + press * 0.22;
      final isMajor = i % 3 == 0;
      tickPaint.color = accent.withValues(alpha: isMajor ? 0.52 : 0.26);
      final r0 = radius - (isMajor ? 4.4 : 2.2);
      canvas.drawLine(
        center + Offset(math.cos(a) * r0, math.sin(a) * r0),
        center + Offset(math.cos(a) * radius, math.sin(a) * radius),
        tickPaint,
      );
    }

    // Inner engraved aperture barrel hairline
    canvas.drawCircle(
      center,
      radius * 0.78,
      Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = 0.65
        ..color = VestigeTokens.archivalPaper.withValues(alpha: 0.24),
    );

    // 8 kinetic iris blades contracting smoothly via motor spring
    final breath = 0.035 * math.sin(t * 2.0) * (1.0 - press.clamp(0.0, 1.0));
    final irisOpen = (0.50 - 0.27 * press + breath).clamp(0.16, 0.58);
    final bladePaint = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = 1.15
      ..strokeCap = StrokeCap.round
      ..color = VestigeTokens.archivalPaper.withValues(
        alpha: (0.76 + 0.16 * press).clamp(0.0, 1.0),
      );

    for (int i = 0; i < 8; i++) {
      final a = i * math.pi / 4 + t * 0.24 + press * 0.42;
      final p1 = center +
          Offset(math.cos(a) * radius * 0.78, math.sin(a) * radius * 0.78);
      final tangentAngle = a + math.pi * 0.62;
      final p2 = center +
          Offset(
            math.cos(tangentAngle) * radius * irisOpen,
            math.sin(tangentAngle) * radius * irisOpen,
          );
      canvas.drawLine(p1, p2, bladePaint);
    }

    // Soft bloom behind center ruby-brass aperture dot
    final coreRadius = (3.0 + 1.3 * press).clamp(2.2, 5.0);
    canvas.drawCircle(
      center,
      coreRadius + 2.4,
      Paint()
        ..color = accent.withValues(alpha: 0.28 + 0.22 * press.clamp(0.0, 1.0))
        ..maskFilter = const MaskFilter.blur(BlurStyle.normal, 3.5),
    );
    canvas.drawCircle(
      center,
      coreRadius,
      Paint()..color = accent.withValues(alpha: 0.94),
    );
  }

  @override
  bool shouldRepaint(covariant _ShutterIrisVectorPainter oldDelegate) {
    return oldDelegate.accent != accent;
  }
}

/// Vintage celestial-map orbital semantic resonance astrolabe rendered while
/// the Decision model evaluates a memory.
class _ResonanceAstrolabePainter extends CustomPainter {
  _ResonanceAstrolabePainter({
    required super.repaint,
    required this.timeListenable,
    required this.phaseSpring,
    required this.lastPulseTime,
    required this.accent,
  });

  final ValueNotifier<double> timeListenable;
  final SingleMotionController phaseSpring;
  final double lastPulseTime;
  final Color accent;

  @override
  void paint(Canvas canvas, Size size) {
    final c = size.center(Offset.zero);
    final r = size.shortestSide * 0.44;
    final t = timeListenable.value;
    final phaseBlend = phaseSpring.value.clamp(0.0, 2.0);
    final speed = 0.45 + phaseBlend * 1.35;

    final hairline = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = 0.85
      ..color = accent.withValues(alpha: 0.36);

    // Outer celestial ecliptic ring + graduated degree ticks
    canvas.drawCircle(c, r, hairline);
    canvas.drawCircle(
      c,
      r * 0.72,
      Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = 0.65
        ..color = VestigeTokens.archivalPaper.withValues(alpha: 0.22),
    );

    final tickPaint = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = 0.75;
    for (int i = 0; i < 36; i++) {
      final a = i * math.pi * 2 / 36 - t * 0.08;
      final cardinal = i % 9 == 0;
      tickPaint.color = (cardinal ? accent : VestigeTokens.archivalPaper)
          .withValues(alpha: cardinal ? 0.55 : 0.20);
      final inner = r - (cardinal ? 6.5 : 3.0);
      canvas.drawLine(
        c + Offset(math.cos(a) * inner, math.sin(a) * inner),
        c + Offset(math.cos(a) * r, math.sin(a) * r),
        tickPaint,
      );
    }

    // Subtle cardinal celestial crosshairs
    final crossPaint = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = 0.55
      ..color = VestigeTokens.archivalPaper.withValues(alpha: 0.14);
    canvas.drawLine(c - Offset(r * 0.94, 0), c + Offset(r * 0.94, 0), crossPaint);
    canvas.drawLine(c - Offset(0, r * 0.94), c + Offset(0, r * 0.94), crossPaint);

    // Three counter-rotating elliptical orbital arcs with glowing star motes
    for (int i = 0; i < 3; i++) {
      canvas.save();
      canvas.translate(c.dx, c.dy);
      canvas.rotate(t * speed * (i.isEven ? 1.0 : -0.75) + i * math.pi / 3);
      final rect = Rect.fromCenter(
        center: Offset.zero,
        width: r * 1.90,
        height: r * (0.62 + i * 0.16),
      );
      canvas.drawOval(
        rect,
        Paint()
          ..style = PaintingStyle.stroke
          ..strokeWidth = 1.1
          ..color = accent.withValues(alpha: 0.54 - i * 0.11),
      );

      final starAngle = t * (2.2 + i * 0.6);
      final sx = math.cos(starAngle) * rect.width * 0.5;
      final sy = math.sin(starAngle) * rect.height * 0.5;
      canvas.drawCircle(
        Offset(sx, sy),
        4.2,
        Paint()
          ..color = accent.withValues(alpha: 0.34)
          ..maskFilter = const MaskFilter.blur(BlurStyle.normal, 3),
      );
      canvas.drawCircle(
        Offset(sx, sy),
        2.1,
        Paint()..color = VestigeTokens.archivalPaper.withValues(alpha: 0.92),
      );
      canvas.restore();
    }

    // Optional pulse shockwave ring
    final pulseAge = t - lastPulseTime;
    if (pulseAge >= 0 && pulseAge < 0.85) {
      final p = (pulseAge / 0.85).clamp(0.0, 1.0);
      final eased = 1.0 - math.pow(1.0 - p, 3).toDouble();
      canvas.drawCircle(
        c,
        r * (0.25 + eased * 0.88),
        Paint()
          ..style = PaintingStyle.stroke
          ..strokeWidth = 1.2 * (1.0 - p)
          ..color = accent.withValues(alpha: (1.0 - p) * 0.65),
      );
    }

    // Center pulsing aperture seed
    final pulse = 0.80 + 0.20 * math.sin(t * 4.5);
    canvas.drawCircle(
      c,
      6.0 * pulse,
      Paint()
        ..color = accent.withValues(alpha: 0.82)
        ..maskFilter = const MaskFilter.blur(BlurStyle.normal, 4.5),
    );
    canvas.drawCircle(
      c,
      2.6,
      Paint()..color = VestigeTokens.archivalPaper,
    );
  }

  @override
  bool shouldRepaint(covariant _ResonanceAstrolabePainter oldDelegate) {
    return oldDelegate.accent != accent ||
        oldDelegate.lastPulseTime != lastPulseTime;
  }
}

/// Ceremonial foil-stamped wax seal anticipation reticle for awakening events.
class _WaxStampSealPainter extends CustomPainter {
  _WaxStampSealPainter({
    required super.repaint,
    required this.timeListenable,
    required this.activeSpring,
    required this.lastPulseTime,
    required this.accent,
  });

  final ValueNotifier<double> timeListenable;
  final SingleMotionController activeSpring;
  final double lastPulseTime;
  final Color accent;

  @override
  void paint(Canvas canvas, Size size) {
    final c = size.center(Offset.zero);
    final r = size.shortestSide * 0.44;
    final t = timeListenable.value;
    final active = activeSpring.value.clamp(0.0, 1.2);

    // Double foil stamp outer rings
    canvas.drawCircle(
      c,
      r * (0.96 - 0.08 * active),
      Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = 1.0
        ..color = accent.withValues(alpha: 0.52),
    );
    canvas.drawCircle(
      c,
      r * 0.78,
      Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = 0.65
        ..color = VestigeTokens.archivalPaper.withValues(alpha: 0.28),
    );

    // 8-point celestial star emblem rotating gently
    final star = Path();
    for (int i = 0; i < 16; i++) {
      final radius = i.isEven ? r * 0.42 : r * 0.16;
      final a = -math.pi / 2 + i * math.pi / 8 + t * 0.35;
      final pt = c + Offset(math.cos(a) * radius, math.sin(a) * radius);
      if (i == 0) {
        star.moveTo(pt.dx, pt.dy);
      } else {
        star.lineTo(pt.dx, pt.dy);
      }
    }
    star.close();
    canvas.drawPath(
      star,
      Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = 0.9
        ..color = accent.withValues(alpha: 0.72),
    );

    final pulseAge = t - lastPulseTime;
    if (pulseAge >= 0 && pulseAge < 0.75) {
      final p = (pulseAge / 0.75).clamp(0.0, 1.0);
      canvas.drawCircle(
        c,
        r * (0.4 + p * 0.7),
        Paint()
          ..style = PaintingStyle.stroke
          ..strokeWidth = 1.4 * (1.0 - p)
          ..color = accent.withValues(alpha: (1.0 - p) * 0.75),
      );
    }
  }

  @override
  bool shouldRepaint(covariant _WaxStampSealPainter oldDelegate) {
    return oldDelegate.accent != accent ||
        oldDelegate.lastPulseTime != lastPulseTime;
  }
}
