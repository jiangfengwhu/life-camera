import 'dart:math' as math;
import 'dart:ui' as ui;

import 'package:flutter/scheduler.dart';
import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_shaders/flutter_shaders.dart';
import 'package:motor/motor.dart';

import '../models/moment_models.dart';
import '../theme/vestige_tokens.dart';
import '../widgets/normal_mapped_badge.dart';
import '../widgets/tactile_sound_engine.dart';

enum _CeremonyPhase {
  redLightDeveloping,
  awaitingStamp,
  revealed,
}

/// 「暗房红光显影盘 + 亲手按压 3D 黄铜印章仪式」
///
/// Inspired by `Lapse` (darkroom suspense) + `Pokémon TCG Pocket` (tactile
/// unsealing) + `CapWords` (physical minting):
/// 1. Red-Light Developing Tray: silver-halide print emerges under darkroom
///    crimson safelight waves.
/// 2. Interactive Brass Stamp Ritual: floating 3D machined brass stamp hovers
///    above the print; press & hold (650ms) or tap to drive it down along the
///    Z-axis with tightening shadow and escalating haptics.
/// 3. Reveal: heavy impact + golden particle burst + `rarity_ceremony.frag`
///    shader unveils the strict 1:1 3D medallion, poetic inscription, and
///    「收入人生画册」 action.
class AwakeningCeremonyOverlay extends StatefulWidget {
  const AwakeningCeremonyOverlay({
    super.key,
    required this.result,
    required this.patina,
    required this.onSealIntoFolio,
    this.memoryEntry,
  });

  final DecisionResult result;
  final PatinaStage patina;
  final LifeMemoryEntry? memoryEntry;
  final VoidCallback onSealIntoFolio;

  @override
  State<AwakeningCeremonyOverlay> createState() =>
      _AwakeningCeremonyOverlayState();
}

class _AwakeningCeremonyOverlayState extends State<AwakeningCeremonyOverlay>
    with TickerProviderStateMixin {
  late final AnimationController _developController;
  late final AnimationController _stampHoldController;
  late final AnimationController _revealController;
  late final Ticker _clockTicker;
  final ValueNotifier<double> _time = ValueNotifier<double>(0.0);

  _CeremonyPhase _phase = _CeremonyPhase.redLightDeveloping;
  int _lastHapticStep = 0;

  @override
  void initState() {
    super.initState();

    // Phase 1: Darkroom red-light developing bath (850ms)
    _developController = AnimationController(
      vsync: this,
      duration: const Duration(milliseconds: 850),
    )
      ..addStatusListener((status) {
        if (status == AnimationStatus.completed &&
            _phase == _CeremonyPhase.redLightDeveloping &&
            mounted) {
          HapticFeedback.selectionClick();
          setState(() => _phase = _CeremonyPhase.awaitingStamp);
        }
      })
      ..forward();

    // Phase 2: 650ms hold-to-stamp physical Z-axis depression
    _stampHoldController = AnimationController(
      vsync: this,
      duration: const Duration(milliseconds: 650),
    )
      ..addListener(() {
        final step = (_stampHoldController.value * 4).floor();
        if (step > _lastHapticStep && _phase == _CeremonyPhase.awaitingStamp) {
          _lastHapticStep = step;
          HapticFeedback.lightImpact();
        }
      })
      ..addStatusListener((status) {
        if (status == AnimationStatus.completed &&
            _phase == _CeremonyPhase.awaitingStamp) {
          _triggerStampImpact();
        }
      });

    // Phase 3: Impact burst + medallion & inscription reveal
    _revealController = AnimationController(
      vsync: this,
      duration: const Duration(milliseconds: 1600),
    );

    _clockTicker = createTicker((elapsed) {
      _time.value = elapsed.inMicroseconds / 1000000.0;
    })
      ..start();
  }

  void _triggerStampImpact() {
    if (_phase == _CeremonyPhase.revealed || !mounted) return;
    HapticFeedback.heavyImpact();
    TactileSoundEngine.instance.play(TactileSound.brassStampThud);
    setState(() => _phase = _CeremonyPhase.revealed);
    _revealController.forward(from: 0.35);
  }

  void _onStampPressDown() {
    if (_phase != _CeremonyPhase.awaitingStamp) return;
    HapticFeedback.lightImpact();
    _lastHapticStep = 0;
    _stampHoldController.forward();
  }

  void _onStampPressRelease() {
    if (_phase != _CeremonyPhase.awaitingStamp) return;
    if (_stampHoldController.value < 0.25) {
      // Quick tap also confirms the brass stamp ritual smoothly
      _triggerStampImpact();
    } else if (_stampHoldController.value < 1.0) {
      _stampHoldController.reverse();
    }
  }

  @override
  void dispose() {
    _clockTicker.dispose();
    _developController.dispose();
    _stampHoldController.dispose();
    _revealController.dispose();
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
      child: Stack(
        fit: StackFit.expand,
        children: [
          // Background: Red-light developing bath OR Rarity Ceremony Shader
          if (_phase != _CeremonyPhase.revealed)
            AnimatedBuilder(
              animation: _developController,
              builder: (context, _) {
                final v = _developController.value;
                return CustomPaint(
                  painter: _DarkroomSafelightPainter(
                    progress: v,
                    accentColor: glow,
                  ),
                  size: Size.infinite,
                );
              },
            )
          else
            AnimatedBuilder(
              animation: _revealController,
              builder: (context, _) {
                return Stack(
                  fit: StackFit.expand,
                  children: [
                    ShaderBuilder(
                      assetKey: 'shaders/rarity_ceremony.frag',
                      (context, shader, _) {
                        return CustomPaint(
                          painter: _CeremonyShaderPainter(
                            shader: shader,
                            progress: _revealController.value,
                            rarity: moment.rarity.shaderIndex,
                            timeListenable: _time,
                          ),
                          size: Size.infinite,
                        );
                      },
                      child: const ColoredBox(color: VestigeTokens.obsidianVoid),
                    ),
                    // Golden particle shockwave burst on brass stamp impact
                    IgnorePointer(
                      child: CustomPaint(
                        painter: _GoldBurstParticlePainter(
                          progress: ((_revealController.value - 0.35) / 0.65)
                              .clamp(0.0, 1.0),
                          accentColor: glow,
                        ),
                      ),
                    ),
                  ],
                );
              },
            ),

          // Foreground Content
          if (_phase != _CeremonyPhase.revealed)
            _buildDevelopingAndStampStage(
              moment: moment,
              glow: glow,
              topInset: topInset,
              bottomInset: bottomInset,
            )
          else
            _buildRevealedStage(
              moment: moment,
              glow: glow,
              topInset: topInset,
              bottomInset: bottomInset,
            ),
        ],
      ),
    );
  }

  Widget _buildDevelopingAndStampStage({
    required CloudMomentSpec moment,
    required Color glow,
    required double topInset,
    required double bottomInset,
  }) {
    final isReadyToStamp = _phase == _CeremonyPhase.awaitingStamp;

    return AnimatedBuilder(
      animation: Listenable.merge([_developController, _stampHoldController]),
      builder: (context, _) {
        final dev = _developController.value;
        final press = _stampHoldController.value;
        final stampScale = 1.0 - press * 0.24;
        final stampSinkY = -28.0 + press * 44.0;
        final shadowScale = (1.0 - press * 0.52).clamp(0.35, 1.0);

        return Column(
          children: [
            SizedBox(height: topInset + 36),

            // Phase Headline
            Text(
              isReadyToStamp ? '感应到人生里程碑' : '暗房红光显影中…',
              key: const Key('ceremony_phase_label'),
              style: VestigeTokens.darkArchivalMeta.copyWith(
                fontSize: 11,
                color: isReadyToStamp
                    ? VestigeTokens.shimmerGold
                    : const Color(0xFFE86A5A),
                letterSpacing: 3.0,
              ),
            ),
            const SizedBox(height: 8),
            Text(
              isReadyToStamp ? '亲手落印 · 铸就人生徽章' : '潜影正在银盐相纸上浮现',
              style: VestigeTokens.darkSectionTitle.copyWith(
                fontSize: 20,
                letterSpacing: 3.0,
                color: VestigeTokens.ivoryText,
              ),
            ),

            const Spacer(),

            // Silver-Halide Print Tray + Floating Interactive 3D Brass Stamp
            SizedBox(
              width: 280,
              height: 290,
              child: Stack(
                alignment: Alignment.center,
                clipBehavior: Clip.none,
                children: [
                  // 待落印的银盐相纸（随显影进度从暗红潜影浮现）
                  Transform.rotate(
                    angle: -0.025,
                    child: Container(
                      width: 256,
                      padding: const EdgeInsets.fromLTRB(12, 12, 12, 22),
                      decoration: BoxDecoration(
                        color: Color.lerp(
                          const Color(0xFF421714),
                          VestigeTokens.galleryCard,
                          Curves.easeOutCubic.transform(dev),
                        ),
                        borderRadius: BorderRadius.circular(3.5),
                        boxShadow: [
                          BoxShadow(
                            color: glow.withValues(alpha: 0.16 * dev),
                            blurRadius: 34,
                            spreadRadius: 2,
                          ),
                          const BoxShadow(
                            color: Color(0xCC000000),
                            blurRadius: 24,
                            offset: Offset(0, 12),
                          ),
                        ],
                      ),
                      child: AspectRatio(
                        aspectRatio: 4 / 3,
                        child: Stack(
                          fit: StackFit.expand,
                          children: [
                            Opacity(
                              opacity: (0.18 + dev * 0.82).clamp(0.0, 1.0),
                              child: _buildDevelopingPhoto(),
                            ),
                            // Darkroom crimson safelight tint fading away as print develops
                            IgnorePointer(
                              child: ColoredBox(
                                color: VestigeTokens.darkroomSafelightRed
                                    .withValues(alpha: (1.0 - dev) * 0.62),
                              ),
                            ),
                          ],
                        ),
                      ),
                    ),
                  ),

                  // Floating 3D Machined Brass Stamp Seal (Interactive Press-to-Stamp)
                  if (isReadyToStamp)
                    GestureDetector(
                      key: const Key('ceremony_brass_stamp'),
                      behavior: HitTestBehavior.opaque,
                      onTapDown: (_) => _onStampPressDown(),
                      onTapUp: (_) => _onStampPressRelease(),
                      onTapCancel: () {
                        if (_phase == _CeremonyPhase.awaitingStamp) {
                          _stampHoldController.reverse();
                        }
                      },
                      child: SizedBox(
                        width: 196,
                        height: 196,
                        child: Stack(
                          alignment: Alignment.center,
                          clipBehavior: Clip.none,
                          children: [
                            // Progress ring around stamp target on paper
                            SizedBox(
                              width: 162,
                              height: 162,
                              child: CustomPaint(
                                painter: _StampProgressRingPainter(
                                  progress: press,
                                  color: glow,
                                ),
                              ),
                            ),
                            // Contracting contact shadow on the silver-halide print
                            Transform.translate(
                              offset: Offset(
                                8 * shadowScale,
                                18 * shadowScale,
                              ),
                              child: Container(
                                width: 128 * shadowScale,
                                height: 128 * shadowScale,
                                decoration: BoxDecoration(
                                  shape: BoxShape.circle,
                                  boxShadow: [
                                    BoxShadow(
                                      color: const Color(0xCC040202),
                                      blurRadius: 22 * shadowScale,
                                      spreadRadius: 3 * shadowScale,
                                    ),
                                  ],
                                ),
                              ),
                            ),
                            // 3D Physically Rendered Turned Brass Stamp
                            Transform.translate(
                              offset: Offset(0, stampSinkY),
                              child: Transform.scale(
                                scale: stampScale,
                                child: Image.asset(
                                  'assets/objects/brass_stamp_seal.png',
                                  width: 150,
                                  height: 150,
                                  fit: BoxFit.contain,
                                  filterQuality: FilterQuality.high,
                                ),
                              ),
                            ),
                          ],
                        ),
                      ),
                    ),
                ],
              ),
            ),

            const Spacer(),

            // Prompt below the developing tray
            Padding(
              padding: EdgeInsets.fromLTRB(28, 12, 28, bottomInset + 36),
              child: Text(
                isReadyToStamp
                    ? '长按压下黄铜印章，铸就人生印记（或轻触落印）'
                    : '暗房红光安全灯亮起 · 正在显影银盐底片',
                textAlign: TextAlign.center,
                style: VestigeTokens.darkMicroLabel.copyWith(
                  fontSize: 12,
                  letterSpacing: 1.6,
                  color: isReadyToStamp
                      ? VestigeTokens.shimmerGold
                      : VestigeTokens.parchmentMuted,
                ),
              ),
            ),
          ],
        );
      },
    );
  }

  Widget _buildDevelopingPhoto() {
    final entry = widget.memoryEntry;
    if (entry?.photoBytes != null && entry!.photoBytes!.isNotEmpty) {
      return Image.memory(entry.photoBytes!, fit: BoxFit.cover);
    }
    if (entry?.photoAsset != null && entry!.photoAsset!.isNotEmpty) {
      return Image.asset(entry.photoAsset!, fit: BoxFit.cover);
    }
    return Container(
      decoration: const BoxDecoration(
        gradient: LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [
            Color(0xFF231C1A),
            Color(0xFF332622),
            Color(0xFF161312),
          ],
        ),
      ),
      child: Center(
        child: Text(
          'SILVER HALIDE',
          style: VestigeTokens.darkArchivalMeta.copyWith(
            fontSize: 10,
            letterSpacing: 3.0,
            color: VestigeTokens.shimmerGold.withValues(alpha: 0.48),
          ),
        ),
      ),
    );
  }

  Widget _buildRevealedStage({
    required CloudMomentSpec moment,
    required Color glow,
    required double topInset,
    required double bottomInset,
  }) {
    return AnimatedBuilder(
      animation: _revealController,
      builder: (context, _) {
        final progress = _revealController.value;
        final copyVisible = progress >= 0.52;
        final flashStrength =
            (1.0 - ((progress - 0.35) / 0.45).clamp(0.0, 1.0));

        return Column(
          children: [
            SizedBox(height: topInset + 30),

            AnimatedOpacity(
              opacity: copyVisible ? 1.0 : 0.0,
              duration: const Duration(milliseconds: 380),
              child: Column(
                children: [
                  Text(
                    widget.result.isPatinaUpgrade
                        ? '人生重逢 · 包浆温养升阶'
                        : '人生徽章已铸就',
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

            // Strict 1:1 Circular 3D Thickness Medallion with Spring Stamp Impact
            SingleMotionBuilder(
              value: 1.0,
              motion: VestigeTokens.stampImpact,
              builder: (context, spring, child) {
                final clampedOpacity = spring.clamp(0.0, 1.0);
                final scale = 0.72 + spring * 0.28;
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
                      color: glow.withValues(alpha: 0.24),
                      blurRadius: 42,
                      spreadRadius: 2,
                    ),
                  ],
                ),
                child: Center(
                  child: AspectRatio(
                    aspectRatio: 1.0,
                    child: Physical3DMedallion(
                      moment: moment,
                      patina: widget.patina,
                      size: 204,
                      interactive: true,
                      enableGyroscope: true,
                      revealFlash: flashStrength,
                      elevationDepth: 1.35,
                    ),
                  ),
                ),
              ),
            ),

            const SizedBox(height: 24),

            // Title, Poetic Inscription & Decision Reason
            AnimatedOpacity(
              opacity: copyVisible ? 1.0 : 0.0,
              duration: const Duration(milliseconds: 420),
              child: Padding(
                padding: const EdgeInsets.symmetric(horizontal: 28),
                child: Column(
                  children: [
                    Text(
                      moment.title,
                      textAlign: TextAlign.center,
                      style: VestigeTokens.darkDisplayTitle,
                    ),
                    if (moment.subtitle.isNotEmpty) ...[
                      const SizedBox(height: 4),
                      Text(
                        moment.subtitle.toUpperCase(),
                        textAlign: TextAlign.center,
                        style: VestigeTokens.darkArchivalMeta.copyWith(
                          color: VestigeTokens.shimmerGold,
                          letterSpacing: 2.6,
                        ),
                      ),
                    ],
                    const SizedBox(height: 12),
                    Text(
                      moment.poeticInscription,
                      textAlign: TextAlign.center,
                      style: VestigeTokens.darkPoeticBody,
                    ),
                    if (widget.result.poeticReason.isNotEmpty) ...[
                      const SizedBox(height: 12),
                      Container(
                        padding: const EdgeInsets.symmetric(
                          horizontal: 14,
                          vertical: 9,
                        ),
                        decoration: BoxDecoration(
                          color:
                              VestigeTokens.velvetStage.withValues(alpha: 0.85),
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
                            height: 1.55,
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

            // Primary CTA: Machined Brass Ingot Clasp (立体拉丝黄铜铭牌扣) 「收入人生画册」
            AnimatedOpacity(
              opacity: copyVisible ? 1.0 : 0.0,
              duration: const Duration(milliseconds: 460),
              child: Padding(
                padding: EdgeInsets.fromLTRB(
                  28,
                  10,
                  28,
                  bottomInset + 22,
                ),
                child: _MachinedBrassIngotClasp(
                  key: const Key('ceremony_seal_btn'),
                  label: '收入人生画册',
                  enabled: copyVisible,
                  onPressed: widget.onSealIntoFolio,
                ),
              ),
            ),
          ],
        );
      },
    );
  }
}

class _DarkroomSafelightPainter extends CustomPainter {
  const _DarkroomSafelightPainter({
    required this.progress,
    required this.accentColor,
  });

  final double progress;
  final Color accentColor;

  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty) return;
    final rect = Offset.zero & size;

    // Darkroom tray base
    canvas.drawRect(
      rect,
      Paint()
        ..shader = RadialGradient(
          center: const Alignment(0, -0.15),
          radius: 1.05,
          colors: [
            Color.lerp(
              const Color(0xFF47120F),
              const Color(0xFF281811),
              progress,
            )!,
            const Color(0xFF140909),
            VestigeTokens.obsidianVoid,
          ],
          stops: const [0.0, 0.55, 1.0],
        ).createShader(rect),
    );

    // Sweeping darkroom crimson safelight liquid wave
    final waveY = size.height * (0.18 + progress * 0.65);
    canvas.drawCircle(
      Offset(size.width * 0.5, waveY),
      size.width * 0.55,
      Paint()
        ..maskFilter = const MaskFilter.blur(BlurStyle.normal, 46)
        ..color = Color.lerp(
          VestigeTokens.darkroomSafelightRed.withValues(alpha: 0.34),
          accentColor.withValues(alpha: 0.18),
          progress,
        )!,
    );
  }

  @override
  bool shouldRepaint(covariant _DarkroomSafelightPainter oldDelegate) {
    return (oldDelegate.progress - progress).abs() > 0.005;
  }
}

/// Machined Brass Ingot Clasp (立体拉丝黄铜铭牌扣) unified with the walnut desk
/// inlaid nameplate and museum cabinet riveted brass plaques.
/// Features:
/// - 1px top beveled specular highlight & machined bottom thickness rim
/// - Fine horizontal brushed-brass metallic texture
/// - Recessed inner engraved hairline border
/// - Symmetrical left & right 3D spherical brass micro-rivets
/// - Deep letterpress engraved typography shadow & physical Z-axis press sink
class _MachinedBrassIngotClasp extends StatefulWidget {
  const _MachinedBrassIngotClasp({
    super.key,
    required this.label,
    required this.enabled,
    required this.onPressed,
  });

  final String label;
  final bool enabled;
  final VoidCallback onPressed;

  @override
  State<_MachinedBrassIngotClasp> createState() =>
      _MachinedBrassIngotClaspState();
}

class _MachinedBrassIngotClaspState extends State<_MachinedBrassIngotClasp> {
  bool _pressed = false;

  void _handleDown(TapDownDetails _) {
    if (!widget.enabled) return;
    setState(() => _pressed = true);
    HapticFeedback.lightImpact();
    TactileSoundEngine.instance.play(TactileSound.velvetLatch);
  }

  void _handleUp(TapUpDetails _) {
    if (!widget.enabled) return;
    setState(() => _pressed = false);
    HapticFeedback.mediumImpact();
    widget.onPressed();
  }

  void _handleCancel() {
    if (_pressed) setState(() => _pressed = false);
  }

  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onTapDown: _handleDown,
      onTapUp: _handleUp,
      onTapCancel: _handleCancel,
      child: SingleMotionBuilder(
        value: _pressed ? 1.0 : 0.0,
        motion: VestigeTokens.shutterPress,
        builder: (context, press, _) {
          final p = press.clamp(0.0, 1.12);
          final sinkY = p * 2.4;
          final scale = 1.0 - p * 0.022;
          final shadowSpread = (1.0 - p * 0.52).clamp(0.35, 1.0);

          return Transform.translate(
            offset: Offset(0, sinkY),
            child: Transform.scale(
              scale: scale,
              child: Container(
                height: 54,
                decoration: BoxDecoration(
                  borderRadius: BorderRadius.circular(6),
                  gradient: const LinearGradient(
                    begin: Alignment.topCenter,
                    end: Alignment.bottomCenter,
                    colors: [
                      Color(0xFFEAD29A),
                      VestigeTokens.brassPlaqueLight,
                      VestigeTokens.brassPlaqueMid,
                      Color(0xFF987332),
                    ],
                    stops: [0.0, 0.20, 0.72, 1.0],
                  ),
                  border: Border.all(
                    color: const Color(0xBBFFF0C4),
                    width: 0.9,
                  ),
                  boxShadow: [
                    // Crisp 1px top beveled specular rim
                    const BoxShadow(
                      color: Color(0xCCFFF6DA),
                      offset: Offset(0, -1.0),
                      blurRadius: 0,
                    ),
                    // Machined solid brass ingot bottom thickness edge
                    BoxShadow(
                      color: const Color(0xFF563C16),
                      offset: Offset(0, (3.2 - p * 2.0).clamp(0.8, 3.4)),
                      blurRadius: 0,
                    ),
                    // Grounded ambient cast shadow & warm gilded aura
                    BoxShadow(
                      color: const Color(0xD6050302),
                      blurRadius: 18 * shadowSpread,
                      offset: Offset(0, 7 * shadowSpread),
                    ),
                    BoxShadow(
                      color: VestigeTokens.shimmerGold
                          .withValues(alpha: 0.22 * shadowSpread),
                      blurRadius: 22 * shadowSpread,
                      offset: Offset(0, 4 * shadowSpread),
                    ),
                  ],
                ),
                clipBehavior: Clip.antiAlias,
                child: CustomPaint(
                  painter: const _BrushedBrassClaspPainter(),
                  child: Padding(
                    padding: const EdgeInsets.all(4.5),
                    child: Container(
                      // Recessed inner engraved hairline frame
                      decoration: BoxDecoration(
                        borderRadius: BorderRadius.circular(3.2),
                        border: Border.all(
                          color:
                              VestigeTokens.walnutDeep.withValues(alpha: 0.42),
                          width: 0.85,
                        ),
                      ),
                      padding: const EdgeInsets.symmetric(horizontal: 14),
                      child: Row(
                        children: [
                          const _ClaspBrassRivet(),
                          Expanded(
                            child: Center(
                              child: Text(
                                widget.label,
                                style: VestigeTokens.galleryBrand.copyWith(
                                  fontSize: 15.5,
                                  fontWeight: FontWeight.w600,
                                  letterSpacing: 4.2,
                                  color: VestigeTokens.walnutDeep,
                                  shadows: const [
                                    Shadow(
                                      color: Color(0x99FFF4D0),
                                      offset: Offset(0, 0.9),
                                      blurRadius: 0.4,
                                    ),
                                    Shadow(
                                      color: Color(0x441A110C),
                                      offset: Offset(0, -0.5),
                                      blurRadius: 0.4,
                                    ),
                                  ],
                                ),
                              ),
                            ),
                          ),
                          const _ClaspBrassRivet(),
                        ],
                      ),
                    ),
                  ),
                ),
              ),
            ),
          );
        },
      ),
    );
  }
}

class _BrushedBrassClaspPainter extends CustomPainter {
  const _BrushedBrassClaspPainter();

  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty) return;
    final lightHair = Paint()
      ..color = const Color(0x1EFFF6D8)
      ..strokeWidth = 0.6;
    final darkHair = Paint()
      ..color = const Color(0x164A3412)
      ..strokeWidth = 0.6;

    for (double y = 3.0; y < size.height - 3.0; y += 2.6) {
      canvas.drawLine(
        Offset(0, y),
        Offset(size.width, y),
        ((y * 10).round().isEven) ? lightHair : darkHair,
      );
    }

    // Subtle diagonal machined metal catchlight across the brass ingot
    final rect = Offset.zero & size;
    canvas.drawRect(
      rect,
      Paint()
        ..shader = const LinearGradient(
          begin: Alignment(-0.85, -1.0),
          end: Alignment(0.85, 1.0),
          colors: [
            Color(0x00FFF6DA),
            Color(0x28FFF6DA),
            Color(0x00FFF6DA),
          ],
          stops: [0.18, 0.46, 0.74],
        ).createShader(rect),
    );
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}

class _ClaspBrassRivet extends StatelessWidget {
  const _ClaspBrassRivet();

  @override
  Widget build(BuildContext context) {
    return Container(
      width: 7.5,
      height: 7.5,
      decoration: const BoxDecoration(
        shape: BoxShape.circle,
        gradient: RadialGradient(
          center: Alignment(-0.35, -0.35),
          colors: [
            Color(0xFFFFF9E2),
            VestigeTokens.brassPlaqueLight,
            VestigeTokens.brassPlaqueDark,
          ],
          stops: [0.0, 0.45, 1.0],
        ),
        boxShadow: [
          BoxShadow(
            color: Color(0x991A110C),
            blurRadius: 2.0,
            offset: Offset(0.6, 0.9),
          ),
          BoxShadow(
            color: Color(0x66FFF4CE),
            blurRadius: 0.8,
            offset: Offset(-0.4, -0.4),
          ),
        ],
      ),
    );
  }
}

class _StampProgressRingPainter extends CustomPainter {
  const _StampProgressRingPainter({
    required this.progress,
    required this.color,
  });

  final double progress;
  final Color color;

  @override
  void paint(Canvas canvas, Size size) {
    final center = Offset(size.width / 2, size.height / 2);
    final r = size.shortestSide / 2 - 4;
    // Base hairline guide
    canvas.drawCircle(
      center,
      r,
      Paint()
        ..color = color.withValues(alpha: 0.25)
        ..style = PaintingStyle.stroke
        ..strokeWidth = 1.4,
    );
    if (progress > 0.01) {
      canvas.drawArc(
        Rect.fromCircle(center: center, radius: r),
        -math.pi / 2,
        math.pi * 2 * progress,
        false,
        Paint()
          ..color = VestigeTokens.shimmerGold
          ..style = PaintingStyle.stroke
          ..strokeWidth = 2.6
          ..strokeCap = StrokeCap.round,
      );
    }
  }

  @override
  bool shouldRepaint(covariant _StampProgressRingPainter oldDelegate) {
    return (oldDelegate.progress - progress).abs() > 0.005;
  }
}

class _GoldBurstParticlePainter extends CustomPainter {
  const _GoldBurstParticlePainter({
    required this.progress,
    required this.accentColor,
  });

  final double progress;
  final Color accentColor;

  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty || progress <= 0.0 || progress >= 1.0) return;
    final center = Offset(size.width / 2, size.height * 0.44);
    final fade = (1.0 - progress).clamp(0.0, 1.0);
    final maxDist = size.shortestSide * 0.48;

    // Expanding golden shockwave halo
    canvas.drawCircle(
      center,
      40 + progress * maxDist,
      Paint()
        ..color = VestigeTokens.shimmerGold.withValues(alpha: fade * 0.42)
        ..style = PaintingStyle.stroke
        ..strokeWidth = 2.4 * fade,
    );

    // 24 radiating gilded spark particles
    const count = 24;
    for (int i = 0; i < count; i++) {
      final angle = (i / count) * math.pi * 2 + (i % 3) * 0.09;
      final speed = 0.55 + (i % 4) * 0.16;
      final dist = 28.0 + progress * maxDist * speed;
      final px = center.dx + math.cos(angle) * dist;
      final py = center.dy + math.sin(angle) * dist;
      final radius = (2.8 - progress * 1.8).clamp(0.6, 3.0);
      canvas.drawCircle(
        Offset(px, py),
        radius,
        Paint()
          ..color = (i.isEven ? VestigeTokens.shimmerGold : accentColor)
              .withValues(alpha: fade * 0.85),
      );
    }
  }

  @override
  bool shouldRepaint(covariant _GoldBurstParticlePainter oldDelegate) {
    return (oldDelegate.progress - progress).abs() > 0.005;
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
