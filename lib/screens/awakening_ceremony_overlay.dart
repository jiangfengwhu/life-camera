import 'dart:ui' as ui;

import 'package:flutter/scheduler.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_animate/flutter_animate.dart';
import 'package:flutter_shaders/flutter_shaders.dart';
import 'package:motor/motor.dart';

import '../models/moment_models.dart';
import '../services/tactile_feedback_service.dart';
import '../theme/vestige_tokens.dart';
import '../widgets/normal_mapped_badge.dart';
import '../widgets/rive_interactive_stage.dart';

/// Four-phase Rarity Awakening Ceremony overlay:
///   1. Anticipation light collapse + celestial wax-seal reticle (GLSL `rarity_ceremony.frag`)
///   2. Heavy physical stamp slam (`motor` 2.0 `SpringMotion` + haptics/audio + foil ring)
///   3. Real-time Normal-Mapped PBR inspection (drag & gyroscope tilt immediately live!)
///   4. Seal into Unbounded Relic Folio (zero catalog index or total count ever displayed)
class AwakeningCeremonyOverlay extends StatefulWidget {
  const AwakeningCeremonyOverlay({
    super.key,
    required this.result,
    required this.patina,
    required this.onSealIntoFolio,
  });

  final DecisionResult result;
  final PatinaStage patina;
  final VoidCallback onSealIntoFolio;

  @override
  State<AwakeningCeremonyOverlay> createState() =>
      _AwakeningCeremonyOverlayState();
}

class _AwakeningCeremonyOverlayState extends State<AwakeningCeremonyOverlay>
    with TickerProviderStateMixin {
  late final AnimationController _ceremonyTimeline;
  late final SingleMotionController _stampScaleController;
  late final Ticker _clockTicker;
  final ValueNotifier<double> _clock = ValueNotifier<double>(0.0);

  bool _impactFired = false;
  bool _ctaPressed = false;

  @override
  void initState() {
    super.initState();
    final rarity = widget.result.moment?.rarity ?? RarityTier.vellum;
    final durationMs = switch (rarity) {
      RarityTier.vellum => 1750,
      RarityTier.gilded => 2100,
      RarityTier.obsidian => 2450,
      RarityTier.prismatic => 2850,
    };

    _ceremonyTimeline = AnimationController(
      vsync: this,
      duration: Duration(milliseconds: durationMs),
    )..addListener(_onTimelineTick);

    _stampScaleController = SingleMotionController(
      motion: VestigeTokens.stampImpact,
      vsync: this,
      initialValue: 2.35,
    );

    _clockTicker = createTicker((elapsed) {
      _clock.value = elapsed.inMicroseconds / 1000000.0;
    })
      ..start();

    _ceremonyTimeline.forward();
  }

  void _onTimelineTick() {
    if (!_impactFired && _ceremonyTimeline.value >= 0.36) {
      _impactFired = true;
      final rarity = widget.result.moment?.rarity ?? RarityTier.gilded;
      TactileFeedbackService.instance.playWaxStampImpact(rarity: rarity);
      _stampScaleController.animateTo(1.0);
      setState(() {});
    }
  }

  @override
  void dispose() {
    _clockTicker.dispose();
    _clock.dispose();
    _ceremonyTimeline.dispose();
    _stampScaleController.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final moment = widget.result.moment;
    if (moment == null) return const SizedBox.shrink();

    return Container(
      color: const Color(0xF2080706),
      child: Stack(
        children: [
          // Full-screen GPU shockwave, light collapse & prismatic volumetric halo
          Positioned.fill(
            child: AnimatedBuilder(
              animation: Listenable.merge([_ceremonyTimeline, _clock]),
              builder: (context, _) {
                return ShaderBuilder(
                  assetKey: 'shaders/rarity_ceremony.frag',
                  (context, shader, _) {
                    return CustomPaint(
                      painter: _CeremonyShaderPainter(
                        shader: shader,
                        progress: _ceremonyTimeline.value,
                        rarity: moment.rarity.shaderIndex,
                        time: _clock.value,
                      ),
                    );
                  },
                );
              },
            ),
          ),

          // Centered tactile medallion + museum inscription choreography
          SafeArea(
            child: Padding(
              padding: const EdgeInsets.symmetric(horizontal: 28, vertical: 24),
              child: Column(
                children: [
                  const SizedBox(height: 12),
                  // Top rarity whisper label (never shows #index or /total!)
                  if (_impactFired)
                    Column(
                      children: [
                        Text(
                          widget.result.isPatinaUpgrade
                              ? '旧印温养 · 光泽加深'
                              : '人生瞬间 · 已苏醒',
                          style: VestigeTokens.exhibitionOverline.copyWith(
                            fontSize: 10.5,
                            letterSpacing: 3.6,
                            color: VestigeTokens.softParchment,
                          ),
                        ),
                        const SizedBox(height: 10),
                        Row(
                          mainAxisAlignment: MainAxisAlignment.center,
                          children: [
                            Container(
                              width: 24,
                              height: VestigeTokens.hairlineWidth,
                              color: moment.rarity.glowColor
                                  .withValues(alpha: 0.35),
                            ),
                            const SizedBox(width: 12),
                            Container(
                              padding: const EdgeInsets.symmetric(
                                horizontal: 14,
                                vertical: 5,
                              ),
                              decoration: BoxDecoration(
                                borderRadius: BorderRadius.circular(20),
                                color: const Color(0x94141210),
                                border: Border.all(
                                  color: moment.rarity.glowColor
                                      .withValues(alpha: 0.58),
                                  width: VestigeTokens.hairlineWidth,
                                ),
                              ),
                              child: Text(
                                moment.rarity.chineseName,
                                style: VestigeTokens.microMono.copyWith(
                                  fontSize: 10,
                                  letterSpacing: 2.4,
                                  color: moment.rarity.glowColor,
                                ),
                              ),
                            ),
                            const SizedBox(width: 12),
                            Container(
                              width: 24,
                              height: VestigeTokens.hairlineWidth,
                              color: moment.rarity.glowColor
                                  .withValues(alpha: 0.35),
                            ),
                          ],
                        ),
                      ],
                    )
                        .animate()
                        .fadeIn(duration: 520.ms)
                        .slideY(begin: -0.15, end: 0, duration: 520.ms),

                  const Spacer(),

                  // Phase 1 anticipation reticle before stamp slam
                  if (!_impactFired)
                    Column(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        RiveInteractiveStage(
                          kind: RiveStageKind.waxStampSeal,
                          size: 132,
                          isActive: true,
                          rarity: moment.rarity,
                        ),
                        const SizedBox(height: 18),
                        Text(
                          '光影凝结 · 铸印中',
                          style: VestigeTokens.exhibitionOverline.copyWith(
                            color: moment.rarity.glowColor
                                .withValues(alpha: 0.78),
                          ),
                        ),
                      ],
                    ).animate().fadeIn(duration: 240.ms),

                  // Slamming & immediately interactive Normal-Mapped PBR Badge
                  if (_impactFired)
                    SizedBox.square(
                      dimension: 246,
                      child: Stack(
                        alignment: Alignment.center,
                        clipBehavior: Clip.none,
                        children: [
                          // Expanding gold-foil shockwave ring synchronized with impact
                          OverflowBox(
                            maxWidth: 380,
                            maxHeight: 380,
                            child: SingleMotionBuilder(
                              value: 1.0,
                              from: 0.0,
                              motion: VestigeTokens.editorialReveal,
                              builder: (context, ring, _) {
                                final opacity =
                                    (1.0 - ring).clamp(0.0, 1.0) * 0.65;
                                return IgnorePointer(
                                  child: Container(
                                    width: 224 + ring * 116,
                                    height: 224 + ring * 116,
                                    decoration: BoxDecoration(
                                      shape: BoxShape.circle,
                                      border: Border.all(
                                        color: moment.rarity.glowColor
                                            .withValues(alpha: opacity),
                                        width: 1.15 * (1.0 - ring * 0.6),
                                      ),
                                    ),
                                  ),
                                );
                              },
                            ),
                          ),
                          AnimatedBuilder(
                            animation: Listenable.merge(
                              [_stampScaleController, _ceremonyTimeline],
                            ),
                            builder: (context, _) {
                              final flash = ((1.0 -
                                          ((_ceremonyTimeline.value - 0.36) /
                                              0.42))
                                      .clamp(0.0, 1.0))
                                  .toDouble();
                              return Transform.scale(
                                scale: _stampScaleController.value,
                                child: NormalMappedBadge(
                                  moment: moment,
                                  size: 246,
                                  patina: widget.patina,
                                  interactive: true,
                                  enableGyroscope: true,
                                  revealFlash: flash,
                                ),
                              );
                            },
                          ),
                        ],
                      ),
                    ),

                  const SizedBox(height: 24),

                  if (_impactFired)
                    Column(
                      children: [
                        Text(
                          moment.title,
                          style: VestigeTokens.displaySerif.copyWith(
                            fontSize: 28,
                            letterSpacing: 7,
                          ),
                        )
                            .animate(delay: 140.ms)
                            .fadeIn(duration: 580.ms)
                            .slideY(begin: 0.14, end: 0, duration: 580.ms),
                        const SizedBox(height: 6),
                        Text(
                          moment.subtitle,
                          style: VestigeTokens.exhibitionOverline.copyWith(
                            color: moment.rarity.glowColor
                                .withValues(alpha: 0.88),
                            letterSpacing: 3.2,
                          ),
                        ).animate(delay: 220.ms).fadeIn(duration: 480.ms),
                        const SizedBox(height: 18),
                        Text(
                          moment.poeticInscription,
                          textAlign: TextAlign.center,
                          style: VestigeTokens.poeticBody,
                        ).animate(delay: 320.ms).fadeIn(duration: 620.ms),
                        const SizedBox(height: 14),
                        Container(
                          padding: const EdgeInsets.symmetric(
                            horizontal: 16,
                            vertical: 11,
                          ),
                          decoration: BoxDecoration(
                            color: const Color(0x70161412),
                            borderRadius: BorderRadius.circular(4),
                            border: Border.all(
                              color: VestigeTokens.ticketBorderDark,
                              width: VestigeTokens.hairlineWidth,
                            ),
                          ),
                          child: Text(
                            widget.result.poeticReason,
                            textAlign: TextAlign.center,
                            style: VestigeTokens.microMono.copyWith(
                              fontSize: 10.5,
                              height: 1.6,
                              letterSpacing: 0.8,
                              color: VestigeTokens.mutedPewter,
                            ),
                          ),
                        ).animate(delay: 440.ms).fadeIn(duration: 620.ms),
                      ],
                    ),

                  const Spacer(),

                  if (_impactFired)
                    Column(
                      children: [
                        Text(
                          '滑动指尖或倾斜机身 · 感受浮雕实时折光',
                          style: VestigeTokens.ticketSerial.copyWith(
                            letterSpacing: 2.0,
                            color: VestigeTokens.whisperAsh,
                          ),
                        ),
                        const SizedBox(height: 14),
                        GestureDetector(
                          key: const Key('ceremony_seal_cta'),
                          onTapDown: (_) => setState(() => _ctaPressed = true),
                          onTapUp: (_) {
                            setState(() => _ctaPressed = false);
                            TactileFeedbackService.instance.playSealConfirm();
                            widget.onSealIntoFolio();
                          },
                          onTapCancel: () =>
                              setState(() => _ctaPressed = false),
                          child: SingleMotionBuilder(
                            value: _ctaPressed ? 0.96 : 1.0,
                            motion: VestigeTokens.tactilePress,
                            builder: (context, scale, child) =>
                                Transform.scale(scale: scale, child: child),
                            child: Container(
                              width: double.infinity,
                              height: 52,
                              alignment: Alignment.center,
                              decoration: BoxDecoration(
                                borderRadius: BorderRadius.circular(30),
                                color: const Color(0xD81B1814),
                                border: Border.all(
                                  color: moment.rarity.glowColor
                                      .withValues(alpha: 0.68),
                                  width: 0.9,
                                ),
                                boxShadow: VestigeTokens.foilHaloShadow(
                                  moment.rarity.glowColor,
                                ),
                              ),
                              child: Text(
                                '压印相纸 · 收入无界印谱',
                                style: VestigeTokens.titleSerif.copyWith(
                                  fontSize: 14.5,
                                  letterSpacing: 3.8,
                                ),
                              ),
                            ),
                          ),
                        ),
                      ],
                    ).animate(delay: 640.ms).fadeIn(duration: 500.ms),
                ],
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _CeremonyShaderPainter extends CustomPainter {
  _CeremonyShaderPainter({
    required this.shader,
    required this.progress,
    required this.rarity,
    required this.time,
  });

  final ui.FragmentShader shader;
  final double progress;
  final double rarity;
  final double time;

  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty) return;
    shader
      ..setFloat(0, size.width)
      ..setFloat(1, size.height)
      ..setFloat(2, progress)
      ..setFloat(3, rarity)
      ..setFloat(4, time);

    canvas.drawRect(
      Offset.zero & size,
      Paint()..shader = shader,
    );
  }

  @override
  bool shouldRepaint(covariant _CeremonyShaderPainter oldDelegate) {
    return oldDelegate.progress != progress ||
        oldDelegate.rarity != rarity ||
        oldDelegate.time != time;
  }
}
