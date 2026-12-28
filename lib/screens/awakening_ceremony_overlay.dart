import 'dart:ui' as ui;

import 'package:flutter/scheduler.dart';
import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_shaders/flutter_shaders.dart';
import 'package:motor/motor.dart';

import '../models/moment_models.dart';
import '../theme/vestige_tokens.dart';
import '../widgets/normal_mapped_badge.dart';

/// 「岁印唤醒仪式 · Awakening Ceremony」
/// 4-phase Impeller shader (`rarity_ceremony.frag`) + `motor` 2.0 spring physics
/// reveal with strict 1:1 circular PBR medallion, restrained museum rarity halo,
/// clear poetic inscription hierarchy, and 「封存入匣」 primary action.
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
  late final AnimationController _ceremonyController;
  late final Ticker _clockTicker;
  final ValueNotifier<double> _time = ValueNotifier<double>(0.0);
  bool _impactFired = false;

  @override
  void initState() {
    super.initState();
    _ceremonyController = AnimationController(
      vsync: this,
      duration: const Duration(milliseconds: 2200),
    )
      ..addListener(_onTimelineTick)
      ..forward();

    _clockTicker = createTicker((elapsed) {
      _time.value = elapsed.inMicroseconds / 1000000.0;
    })
      ..start();
  }

  void _onTimelineTick() {
    if (!_impactFired && _ceremonyController.value >= 0.36) {
      _impactFired = true;
      HapticFeedback.heavyImpact();
    }
  }

  @override
  void dispose() {
    _clockTicker.dispose();
    _ceremonyController.dispose();
    _time.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final moment = widget.result.moment;
    if (moment == null) return const SizedBox.shrink();

    final topInset = MediaQuery.paddingOf(context).top;
    final bottomInset = MediaQuery.paddingOf(context).bottom;
    final glow = moment.rarity.glowColor;

    return ColoredBox(
      color: VestigeTokens.obsidianVoid,
      child: AnimatedBuilder(
        animation: _ceremonyController,
        builder: (context, _) {
          final progress = _ceremonyController.value;
          final revealed = progress >= 0.35;
          final copyVisible = progress >= 0.56;
          final flashStrength = revealed
              ? (1.0 - ((progress - 0.35) / 0.45).clamp(0.0, 1.0))
              : 0.0;

          return Stack(
            fit: StackFit.expand,
            children: [
              // 4-Phase Impeller Rarity Ceremony Shader
              ShaderBuilder(
                assetKey: 'shaders/rarity_ceremony.frag',
                (context, shader, _) {
                  return CustomPaint(
                    painter: _CeremonyShaderPainter(
                      shader: shader,
                      progress: progress,
                      rarity: moment.rarity.shaderIndex,
                      timeListenable: _time,
                    ),
                    size: Size.infinite,
                  );
                },
                child: const ColoredBox(color: VestigeTokens.obsidianVoid),
              ),

              // Foreground Specimen & Poetic Inscription
              Column(
                children: [
                  SizedBox(height: topInset + 32),

                  // Status & Rarity Pill
                  AnimatedOpacity(
                    opacity: copyVisible ? 1.0 : 0.0,
                    duration: const Duration(milliseconds: 420),
                    child: Column(
                      children: [
                        Text(
                          widget.result.isPatinaUpgrade
                              ? '旧印温养 · 包浆升阶'
                              : '岁印已唤醒',
                          style: VestigeTokens.darkArchivalMeta.copyWith(
                            color: VestigeTokens.shimmerGold,
                            letterSpacing: 3.0,
                          ),
                        ),
                        const SizedBox(height: 8),
                        Container(
                          padding: const EdgeInsets.symmetric(
                            horizontal: 14,
                            vertical: 5,
                          ),
                          decoration: BoxDecoration(
                            color: glow.withValues(alpha: 0.14),
                            borderRadius: BorderRadius.circular(18),
                            border: Border.all(
                              color: glow.withValues(alpha: 0.55),
                              width: 0.85,
                            ),
                          ),
                          child: Text(
                            '${moment.rarity.chineseName} · ${widget.patina.label}',
                            style: VestigeTokens.darkMicroLabel.copyWith(
                              color: glow,
                              letterSpacing: 1.6,
                            ),
                          ),
                        ),
                      ],
                    ),
                  ),

                  const Spacer(),

                  // Strict 1:1 Circular PBR Medallion with Spring Stamp Impact
                  SingleMotionBuilder(
                    value: revealed ? 1.0 : 0.0,
                    motion: VestigeTokens.stampImpact,
                    builder: (context, spring, child) {
                      final clampedOpacity = spring.clamp(0.0, 1.0);
                      final scale = 0.68 + spring * 0.32;
                      return Opacity(
                        opacity: clampedOpacity,
                        child: Transform.scale(
                          scale: scale,
                          child: child,
                        ),
                      );
                    },
                    child: Container(
                      width: 224,
                      height: 224,
                      decoration: BoxDecoration(
                        shape: BoxShape.circle,
                        boxShadow: [
                          BoxShadow(
                            color: glow.withValues(alpha: 0.22),
                            blurRadius: 42,
                            spreadRadius: 2,
                          ),
                        ],
                      ),
                      child: Center(
                        child: AspectRatio(
                          aspectRatio: 1.0,
                          child: NormalMappedBadge(
                            moment: moment,
                            patina: widget.patina,
                            size: 204,
                            interactive: true,
                            enableGyroscope: true,
                            revealFlash: flashStrength,
                          ),
                        ),
                      ),
                    ),
                  ),

                  const SizedBox(height: 28),

                  // Title, Poetic Inscription & AI Decision Reason
                  AnimatedOpacity(
                    opacity: copyVisible ? 1.0 : 0.0,
                    duration: const Duration(milliseconds: 480),
                    child: Padding(
                      padding: const EdgeInsets.symmetric(horizontal: 30),
                      child: Column(
                        children: [
                          Text(
                            moment.title,
                            textAlign: TextAlign.center,
                            style: VestigeTokens.darkDisplayTitle,
                          ),
                          if (moment.subtitle.isNotEmpty) ...[
                            const SizedBox(height: 5),
                            Text(
                              moment.subtitle.toUpperCase(),
                              textAlign: TextAlign.center,
                              style: VestigeTokens.darkArchivalMeta.copyWith(
                                color: VestigeTokens.shimmerGold,
                                letterSpacing: 2.6,
                              ),
                            ),
                          ],
                          const SizedBox(height: 14),
                          Text(
                            moment.poeticInscription,
                            textAlign: TextAlign.center,
                            style: VestigeTokens.darkPoeticBody,
                          ),
                          if (widget.result.poeticReason.isNotEmpty) ...[
                            const SizedBox(height: 14),
                            Container(
                              padding: const EdgeInsets.symmetric(
                                horizontal: 14,
                                vertical: 10,
                              ),
                              decoration: BoxDecoration(
                                color: VestigeTokens.velvetStage
                                    .withValues(alpha: 0.85),
                                borderRadius: BorderRadius.circular(10),
                                border: Border.all(
                                  color: VestigeTokens.hairlineLight,
                                  width: 0.75,
                                ),
                              ),
                              child: Text(
                                widget.result.poeticReason,
                                textAlign: TextAlign.center,
                                style: VestigeTokens.darkMicroLabel.copyWith(
                                  fontSize: 11.5,
                                  height: 1.6,
                                  color: VestigeTokens.parchmentMuted,
                                ),
                              ),
                            ),
                          ],
                        ],
                      ),
                    ),
                  ),

                  const Spacer(),

                  // Primary CTA: 「封存入匣」
                  AnimatedOpacity(
                    opacity: copyVisible ? 1.0 : 0.0,
                    duration: const Duration(milliseconds: 520),
                    child: Padding(
                      padding: EdgeInsets.fromLTRB(
                        28,
                        12,
                        28,
                        bottomInset + 24,
                      ),
                      child: GestureDetector(
                        key: const Key('ceremony_seal_btn'),
                        onTap: copyVisible
                            ? () {
                                HapticFeedback.mediumImpact();
                                widget.onSealIntoFolio();
                              }
                            : null,
                        child: Container(
                          height: 52,
                          decoration: BoxDecoration(
                            borderRadius: BorderRadius.circular(28),
                            gradient: const LinearGradient(
                              colors: [
                                Color(0xFFD9B875),
                                Color(0xFFB89352),
                              ],
                            ),
                            boxShadow: [
                              BoxShadow(
                                color: VestigeTokens.shimmerGold
                                    .withValues(alpha: 0.28),
                                blurRadius: 20,
                                offset: const Offset(0, 6),
                              ),
                            ],
                          ),
                          child: Center(
                            child: Text(
                              '封存入匣',
                              style: VestigeTokens.galleryBrand.copyWith(
                                fontSize: 15,
                                letterSpacing: 4.5,
                                color: VestigeTokens.obsidianVoid,
                              ),
                            ),
                          ),
                        ),
                      ),
                    ),
                  ),
                ],
              ),
            ],
          );
        },
      ),
    );
  }
}

class _CeremonyShaderPainter extends CustomPainter {
  _CeremonyShaderPainter({
    required this.shader,
    required this.progress,
    required this.rarity,
    required this.timeListenable,
  }) : super(repaint: timeListenable);

  final ui.FragmentShader shader;
  final double progress;
  final double rarity;
  final ValueNotifier<double> timeListenable;

  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty) return;
    shader
      ..setFloat(0, size.width)
      ..setFloat(1, size.height)
      ..setFloat(2, progress)
      ..setFloat(3, rarity)
      ..setFloat(4, timeListenable.value);

    canvas.drawRect(
      Offset.zero & size,
      Paint()..shader = shader,
    );
  }

  @override
  bool shouldRepaint(covariant _CeremonyShaderPainter oldDelegate) {
    return oldDelegate.progress != progress ||
        oldDelegate.rarity != rarity ||
        oldDelegate.shader != shader;
  }
}
