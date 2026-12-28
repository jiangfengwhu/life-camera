import 'dart:ui' as ui;

import 'package:flutter/scheduler.dart';
import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_animate/flutter_animate.dart';
import 'package:flutter_shaders/flutter_shaders.dart';
import 'package:motor/motor.dart';

import '../models/moment_models.dart';
import '../theme/vestige_tokens.dart';
import '../widgets/normal_mapped_badge.dart';

/// Four-phase Rarity Awakening Ceremony overlay:
///   1. Anticipation light collapse (GLSL `rarity_ceremony.frag`)
///   2. Heavy physical stamp slam (`motor` 2.0 `SpringMotion` + haptics + shockwave)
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
      HapticFeedback.heavyImpact();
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
                          style: VestigeTokens.microMono.copyWith(
                            fontSize: 10.5,
                            letterSpacing: 3.4,
                            color: VestigeTokens.softParchment,
                          ),
                        ),
                        const SizedBox(height: 8),
                        Container(
                          padding: const EdgeInsets.symmetric(
                            horizontal: 14,
                            vertical: 5,
                          ),
                          decoration: BoxDecoration(
                            borderRadius: BorderRadius.circular(20),
                            color: const Color(0x88141210),
                            border: Border.all(
                              color: moment.rarity.glowColor
                                  .withValues(alpha: 0.55),
                              width: 0.75,
                            ),
                          ),
                          child: Text(
                            moment.rarity.chineseName,
                            style: VestigeTokens.microMono.copyWith(
                              fontSize: 10,
                              letterSpacing: 2.2,
                              color: moment.rarity.glowColor,
                            ),
                          ),
                        ),
                      ],
                    )
                        .animate()
                        .fadeIn(duration: 520.ms)
                        .slideY(begin: -0.15, end: 0, duration: 520.ms),

                  const Spacer(),

                  // Slamming & immediately interactive Normal-Mapped PBR Badge
                  if (_impactFired)
                    AnimatedBuilder(
                      animation: Listenable.merge(
                        [_stampScaleController, _ceremonyTimeline],
                      ),
                      builder: (context, _) {
                        final flash = ((1.0 -
                                    ((_ceremonyTimeline.value - 0.36) / 0.42))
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
                          style: VestigeTokens.microMono.copyWith(
                            color: moment.rarity.glowColor
                                .withValues(alpha: 0.85),
                            letterSpacing: 3.0,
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
                            horizontal: 14,
                            vertical: 10,
                          ),
                          decoration: BoxDecoration(
                            color: const Color(0x66161412),
                            borderRadius: BorderRadius.circular(4),
                            border: Border.all(
                              color: VestigeTokens.hairlineLight,
                              width: 0.65,
                            ),
                          ),
                          child: Text(
                            widget.result.poeticReason,
                            textAlign: TextAlign.center,
                            style: VestigeTokens.microMono.copyWith(
                              fontSize: 10.5,
                              height: 1.55,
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
                          style: VestigeTokens.microMono.copyWith(
                            fontSize: 9.5,
                            letterSpacing: 1.8,
                            color: VestigeTokens.whisperAsh,
                          ),
                        ),
                        const SizedBox(height: 14),
                        GestureDetector(
                          onTap: () {
                            HapticFeedback.mediumImpact();
                            widget.onSealIntoFolio();
                          },
                          child: Container(
                            width: double.infinity,
                            height: 52,
                            alignment: Alignment.center,
                            decoration: BoxDecoration(
                              borderRadius: BorderRadius.circular(30),
                              color: const Color(0xCC1B1814),
                              border: Border.all(
                                color: moment.rarity.glowColor
                                    .withValues(alpha: 0.68),
                                width: 0.9,
                              ),
                            ),
                            child: Text(
                              '压印相纸 · 收入无界印谱',
                              style: VestigeTokens.titleSerif.copyWith(
                                fontSize: 14.5,
                                letterSpacing: 3.6,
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
