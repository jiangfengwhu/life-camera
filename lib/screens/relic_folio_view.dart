import 'dart:math' as math;
import 'dart:ui';

import 'package:flutter/widgets.dart';
import 'package:flutter_animate/flutter_animate.dart';
import 'package:motor/motor.dart';

import '../models/moment_models.dart';
import '../services/tactile_feedback_service.dart';
import '../state/vestige_store.dart';
import '../theme/vestige_tokens.dart';
import '../widgets/atmosphere_canvas.dart';
import '../widgets/normal_mapped_badge.dart';

/// Full-Screen Obsidian Velvet Relic Folio ("无界印谱 · 封底藏品匣").
///
/// - ZERO header bar, ZERO nav bar: only two floating minimalist corner icons
///   (back-to-album arrow on top-left, silent cloud pulse glyph on top-right).
/// - Deliberately reveals ZERO catalog total, ZERO progress bars, and ZERO
///   locked empty slots. Owned relics float organically in a pannable obsidian
///   velvet constellation driven by `motor` 2.0 2D spring inertia.
class RelicFolioView extends StatefulWidget {
  const RelicFolioView({
    super.key,
    required this.store,
    required this.onBackToAlbum,
    required this.onInspectRelic,
    required this.onOpenCloudInspector,
  });

  final VestigeStore store;
  final VoidCallback onBackToAlbum;
  final ValueChanged<CollectedRelic> onInspectRelic;
  final VoidCallback onOpenCloudInspector;

  @override
  State<RelicFolioView> createState() => _RelicFolioViewState();
}

class _RelicFolioViewState extends State<RelicFolioView>
    with SingleTickerProviderStateMixin {
  late final MotionController<Offset> _panController;
  Offset _dragAccum = Offset.zero;

  @override
  void initState() {
    super.initState();
    _panController = MotionController<Offset>(
      motion: VestigeTokens.velvetDrift,
      vsync: this,
      converter: MotionConverter.offset,
      initialValue: Offset.zero,
    );
  }

  @override
  void dispose() {
    _panController.dispose();
    super.dispose();
  }

  /// Golden-angle organic constellation placement around the velvet center.
  Offset _relicConstellationOffset(int index) {
    if (index == 0) return const Offset(-6, -24);
    const goldenAngle = 2.399963229728653;
    final radius = 114.0 + math.sqrt(index.toDouble()) * 78.0;
    final angle = index * goldenAngle - math.pi * 0.42;
    return Offset(
      math.cos(angle) * radius * 0.88,
      math.sin(angle) * radius * 0.96,
    );
  }

  void _handlePanUpdate(DragUpdateDetails details) {
    _dragAccum += details.delta;
    final clamped = Offset(
      _dragAccum.dx.clamp(-240.0, 240.0),
      _dragAccum.dy.clamp(-260.0, 260.0),
    );
    _panController.value = clamped;
  }

  void _handlePanEnd(DragEndDetails details) {
    final vel = details.velocity.pixelsPerSecond;
    final projected = Offset(
      (_dragAccum.dx + vel.dx * 0.12).clamp(-180.0, 180.0),
      (_dragAccum.dy + vel.dy * 0.12).clamp(-210.0, 210.0),
    );
    _dragAccum = projected;
    _panController.animateTo(projected);
  }

  @override
  Widget build(BuildContext context) {
    final relics = widget.store.collectedRelics;

    return Stack(
      fit: StackFit.expand,
      children: [
        // Obsidian velvet GLSL backdrop
        const AtmosphereCanvas(
          accentRgb: VestigeTokens.ambientAccentFolio,
        ),

        // Infinite velvet constellation surface
        GestureDetector(
          behavior: HitTestBehavior.opaque,
          onPanUpdate: _handlePanUpdate,
          onPanEnd: _handlePanEnd,
          onDoubleTap: () {
            TactileFeedbackService.instance.playGlassChime(pitch: 1.06);
            _dragAccum = Offset.zero;
            _panController.animateTo(Offset.zero);
          },
          child: AnimatedBuilder(
            animation: _panController,
            builder: (context, _) {
              final pan = _panController.value;
              return LayoutBuilder(
                builder: (context, constraints) {
                  final center = Offset(
                    constraints.maxWidth * 0.5,
                    constraints.maxHeight * 0.48,
                  );

                  return Stack(
                    children: [
                      CustomPaint(
                        size: Size(constraints.maxWidth, constraints.maxHeight),
                        painter: _UnboundedVelvetPainter(
                          panOffset: pan,
                          relicPositions: [
                            for (int i = 0; i < relics.length; i++)
                              center + pan + _relicConstellationOffset(i),
                          ],
                        ),
                      ),
                      for (int i = 0; i < relics.length; i++)
                        _buildRelicNode(
                          relic: relics[i],
                          position: center + pan + _relicConstellationOffset(i),
                          index: i,
                        ),
                    ],
                  );
                },
              );
            },
          ),
        ),

        // Minimalist floating top-left back icon (folds back into cotton album)
        Positioned(
          top: 14,
          left: 20,
          child: SafeArea(
            bottom: false,
            child: _SpringPressButton(
              key: const Key('folio_back_icon'),
              onTap: () {
                TactileFeedbackService.instance.playSilkRibbonPull();
                widget.onBackToAlbum();
              },
              child: Container(
                width: 40,
                height: 40,
                decoration: BoxDecoration(
                  shape: BoxShape.circle,
                  color: const Color(0x94161412),
                  border: Border.all(
                    color: VestigeTokens.hairlineBrass,
                    width: VestigeTokens.hairlineWidth,
                  ),
                ),
                child: Center(
                  child: CustomPaint(
                    size: const Size(16, 16),
                    painter: _BackArrowPainter(),
                  ),
                ),
              ),
            ),
          ),
        ),

        // Minimalist floating top-right silent cloud pulse icon
        Positioned(
          top: 14,
          right: 20,
          child: SafeArea(
            bottom: false,
            child: _SpringPressButton(
              onTap: () {
                TactileFeedbackService.instance.playGlassChime();
                widget.onOpenCloudInspector();
              },
              child: Container(
                width: 40,
                height: 40,
                decoration: BoxDecoration(
                  shape: BoxShape.circle,
                  color: const Color(0x94161412),
                  border: Border.all(
                    color: VestigeTokens.hairlineBrass,
                    width: VestigeTokens.hairlineWidth,
                  ),
                ),
                child: Center(
                  child: Container(
                    width: 7,
                    height: 7,
                    decoration: const BoxDecoration(
                      shape: BoxShape.circle,
                      color: VestigeTokens.obsidianGlow,
                    ),
                  )
                      .animate(onPlay: (c) => c.repeat(reverse: true))
                      .fade(begin: 0.3, end: 1.0, duration: 1500.ms),
                ),
              ),
            ),
          ),
        ),

        // Whispered bottom caption: strictly owned count only — zero denominator!
        Positioned(
          left: 24,
          right: 24,
          bottom: 24,
          child: SafeArea(
            top: false,
            child: IgnorePointer(
              child: Column(
                mainAxisSize: MainAxisSize.min,
                children: [
                  Text(
                    '已印刻 ${widget.store.collectedCount} 枚  ·  余下皆在雾中',
                    style: VestigeTokens.microMono.copyWith(
                      fontSize: 10.5,
                      letterSpacing: 2.0,
                      color: VestigeTokens.softParchment,
                    ),
                  ),
                  const SizedBox(height: 6),
                  Text(
                    '轻拖星盘漫游  ·  轻触印章入鉴赏台',
                    style: VestigeTokens.microMono.copyWith(
                      fontSize: 9.5,
                      letterSpacing: 1.6,
                      color: VestigeTokens.whisperAsh,
                    ),
                  ),
                ],
              ),
            ),
          ),
        ),
      ],
    );
  }

  Widget _buildRelicNode({
    required CollectedRelic relic,
    required Offset position,
    required int index,
  }) {
    const badgeSize = 118.0;
    return Positioned(
      left: position.dx - badgeSize * 0.5 - 16,
      top: position.dy - badgeSize * 0.5,
      child: SizedBox(
        width: badgeSize + 32,
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            NormalMappedBadge(
              moment: relic.moment,
              size: badgeSize,
              patina: relic.patina,
              interactive: true,
              enableGyroscope: true,
              onTap: () {
                TactileFeedbackService.instance.playBadgeTap();
                widget.onInspectRelic(relic);
              },
            ),
            const SizedBox(height: 8),
            Text(
              relic.moment.title,
              style: VestigeTokens.titleSerif.copyWith(
                fontSize: 13.5,
                letterSpacing: 2.8,
              ),
            ),
            const SizedBox(height: 2),
            Text(
              '${relic.moment.rarity.shortTag} · ${relic.patina.label}',
              style: VestigeTokens.microMono.copyWith(
                fontSize: 9,
                letterSpacing: 1.6,
                color: relic.moment.rarity.glowColor.withValues(alpha: 0.85),
              ),
            ),
          ],
        ),
      )
          .animate(delay: (index * 90).ms)
          .fadeIn(duration: 560.ms, curve: Curves.easeOutCubic)
          .scale(
            begin: const Offset(0.88, 0.88),
            end: const Offset(1, 1),
            duration: 560.ms,
            curve: Curves.easeOutCubic,
          ),
    );
  }
}

class _BackArrowPainter extends CustomPainter {
  @override
  void paint(Canvas canvas, Size size) {
    final p = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = 1.25
      ..strokeCap = StrokeCap.round
      ..strokeJoin = StrokeJoin.round
      ..color = VestigeTokens.archivalPaper.withValues(alpha: 0.88);
    final cy = size.height * 0.5;
    canvas.drawPath(
      Path()
        ..moveTo(size.width * 0.72, cy)
        ..lineTo(size.width * 0.28, cy)
        ..moveTo(size.width * 0.48, cy - 4.5)
        ..lineTo(size.width * 0.28, cy)
        ..lineTo(size.width * 0.48, cy + 4.5),
      p,
    );
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}

class _UnboundedVelvetPainter extends CustomPainter {
  _UnboundedVelvetPainter({
    required this.panOffset,
    required this.relicPositions,
  });

  final Offset panOffset;
  final List<Offset> relicPositions;

  @override
  void paint(Canvas canvas, Size size) {
    final center = Offset(size.width * 0.5, size.height * 0.48) + panOffset;

    final ringPaint = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = 0.6;
    for (int i = 1; i <= 5; i++) {
      final r = i * 98.0;
      ringPaint.color = VestigeTokens.archivalPaper
          .withValues(alpha: (0.09 - i * 0.014).clamp(0.015, 0.09));
      canvas.drawCircle(center, r, ringPaint);
    }

    // Vintage celestial map degree ticks on the 2nd astrolabe ring
    final tickPaint = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = 0.65;
    const compassRadius = 196.0;
    for (int i = 0; i < 48; i++) {
      final a = i * math.pi * 2 / 48;
      final isCardinal = i % 12 == 0;
      final isMajor = i % 4 == 0;
      tickPaint.color = (isCardinal
              ? VestigeTokens.goldFoil
              : VestigeTokens.archivalPaper)
          .withValues(alpha: isCardinal ? 0.24 : (isMajor ? 0.12 : 0.06));
      final len = isCardinal ? 10.0 : (isMajor ? 5.5 : 3.0);
      canvas.drawLine(
        center +
            Offset(math.cos(a) * (compassRadius - len),
                math.sin(a) * (compassRadius - len)),
        center +
            Offset(math.cos(a) * compassRadius, math.sin(a) * compassRadius),
        tickPaint,
      );
    }

    // Subtle cardinal celestial meridian hairlines
    final axisPaint = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = 0.5
      ..color = VestigeTokens.archivalPaper.withValues(alpha: 0.05);
    canvas.drawLine(
      center - const Offset(280, 0),
      center + const Offset(280, 0),
      axisPaint,
    );
    canvas.drawLine(
      center - const Offset(0, 280),
      center + const Offset(0, 280),
      axisPaint,
    );

    if (relicPositions.length >= 2) {
      final linePaint = Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = 0.65
        ..color = VestigeTokens.hairlineBrass;
      for (int i = 0; i < relicPositions.length - 1; i++) {
        canvas.drawLine(relicPositions[i], relicPositions[i + 1], linePaint);
      }
    }

    final dotPaint = Paint()..color = const Color(0x28EFE7D8);
    for (int i = 0; i < 28; i++) {
      final a = i * 2.39996;
      final d = 140.0 + (i * 23.0 % 340.0);
      final pt = center + Offset(math.cos(a) * d, math.sin(a) * d);
      canvas.drawCircle(pt, (i % 3 == 0) ? 1.4 : 0.9, dotPaint);
    }
  }

  @override
  bool shouldRepaint(covariant _UnboundedVelvetPainter oldDelegate) {
    return oldDelegate.panOffset != panOffset ||
        oldDelegate.relicPositions.length != relicPositions.length;
  }
}

/// Full-screen Museum Loupe Inspection overlay:
/// - Front: 252px real-time GLSL Normal-Mapped PBR inspection (drag + gyroscope)
/// - Back: 180° spring-physics flip (`motor` 2.0) showing engraved memory chronicle & patina
class RelicLoupeOverlay extends StatefulWidget {
  const RelicLoupeOverlay({
    super.key,
    required this.relic,
    required this.memories,
    required this.onClose,
  });

  final CollectedRelic relic;
  final List<LifeMemoryEntry> memories;
  final VoidCallback onClose;

  @override
  State<RelicLoupeOverlay> createState() => _RelicLoupeOverlayState();
}

class _RelicLoupeOverlayState extends State<RelicLoupeOverlay> {
  bool _flipped = false;

  @override
  Widget build(BuildContext context) {
    final moment = widget.relic.moment;
    return GestureDetector(
      onTap: widget.onClose,
      child: BackdropFilter(
        filter: ImageFilter.blur(sigmaX: 28, sigmaY: 28),
        child: Container(
          color: const Color(0xDB090807),
          child: SafeArea(
            child: GestureDetector(
              onTap: () {},
              child: Padding(
                padding: const EdgeInsets.symmetric(horizontal: 28, vertical: 20),
                child: Column(
                  children: [
                    Row(
                      children: [
                        Text(
                          moment.rarity.chineseName,
                          style: VestigeTokens.microMono.copyWith(
                            color: moment.rarity.glowColor,
                            letterSpacing: 2.2,
                          ),
                        ),
                        const Spacer(),
                        _SpringPressButton(
                          onTap: () {
                            TactileFeedbackService.instance.playDetentTick();
                            widget.onClose();
                          },
                          child: Container(
                            padding: const EdgeInsets.symmetric(
                              horizontal: 12,
                              vertical: 6,
                            ),
                            decoration: BoxDecoration(
                              borderRadius: BorderRadius.circular(18),
                              border: Border.all(
                                color: VestigeTokens.ticketBorderDark,
                                width: VestigeTokens.hairlineWidth,
                              ),
                            ),
                            child: Text(
                              '收起',
                              style: VestigeTokens.microMono.copyWith(
                                color: VestigeTokens.softParchment,
                              ),
                            ),
                          ),
                        ),
                      ],
                    ),
                    const Spacer(),
                    SingleMotionBuilder(
                      value: 1.0,
                      from: 0.90,
                      motion: VestigeTokens.ceremonialSettle,
                      builder: (context, enterScale, child) => Transform.scale(
                        scale: enterScale,
                        child: child,
                      ),
                      child: SingleMotionBuilder(
                        value: _flipped ? math.pi : 0.0,
                        motion: VestigeTokens.snappyDetent,
                        builder: (context, angle, _) {
                          final isBack = angle > math.pi * 0.5;
                          final transform = Matrix4.identity()
                            ..setEntry(3, 2, 0.0014)
                            ..rotateY(angle);
                          return Transform(
                            alignment: Alignment.center,
                            transform: transform,
                            child: isBack
                                ? Transform(
                                    alignment: Alignment.center,
                                    transform: Matrix4.identity()
                                      ..rotateY(math.pi),
                                    child: _buildEngravedBackplate(),
                                  )
                                : NormalMappedBadge(
                                    moment: moment,
                                    size: 252,
                                    patina: widget.relic.patina,
                                    interactive: true,
                                    enableGyroscope: true,
                                  ),
                          );
                        },
                      ),
                    ),
                    const SizedBox(height: 26),
                    Text(
                      moment.title,
                      style: VestigeTokens.folioTitle.copyWith(
                        fontSize: 26,
                        letterSpacing: 6,
                      ),
                    ),
                    const SizedBox(height: 6),
                    Text(
                      '${moment.subtitle}  ·  ${widget.relic.patina.label}（共鸣 ${widget.relic.resonanceCount} 次）',
                      style: VestigeTokens.exhibitionOverline.copyWith(
                        color: moment.rarity.glowColor,
                        letterSpacing: 2.2,
                      ),
                    ),
                    const SizedBox(height: 16),
                    Text(
                      moment.poeticInscription,
                      textAlign: TextAlign.center,
                      style: VestigeTokens.poeticBody,
                    ),
                    const Spacer(),
                    _SpringPressButton(
                      key: const Key('loupe_flip_button'),
                      onTap: () {
                        TactileFeedbackService.instance.playBadgeFlip();
                        setState(() => _flipped = !_flipped);
                      },
                      child: Container(
                        padding: const EdgeInsets.symmetric(
                          horizontal: 24,
                          vertical: 12,
                        ),
                        decoration: BoxDecoration(
                          color: const Color(0xB8191613),
                          borderRadius: BorderRadius.circular(28),
                          border: Border.all(
                            color: moment.rarity.glowColor
                                .withValues(alpha: 0.45),
                            width: 0.85,
                          ),
                        ),
                        child: Text(
                          _flipped ? '翻回正面 · 把玩光照浮雕' : '翻转背面 · 阅览镌刻记忆',
                          style: VestigeTokens.microMono.copyWith(
                            fontSize: 11,
                            letterSpacing: 2.0,
                            color: VestigeTokens.archivalPaper,
                          ),
                        ),
                      ),
                    ),
                    const SizedBox(height: 10),
                  ],
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }

  Widget _buildEngravedBackplate() {
    final latest = widget.memories.isNotEmpty ? widget.memories.first : null;
    final moment = widget.relic.moment;

    return Container(
      width: 260,
      height: 260,
      padding: const EdgeInsets.all(10),
      decoration: BoxDecoration(
        shape: BoxShape.circle,
        color: const Color(0xFF161412),
        border: Border.all(
          color: moment.rarity.glowColor.withValues(alpha: 0.52),
          width: 1.15,
        ),
        boxShadow: VestigeTokens.foilHaloShadow(moment.rarity.glowColor),
      ),
      child: Container(
        padding: const EdgeInsets.all(16),
        decoration: BoxDecoration(
          shape: BoxShape.circle,
          border: Border.all(
            color: VestigeTokens.ticketBorderDark,
            width: VestigeTokens.hairlineWidth,
          ),
        ),
        child: Column(
          mainAxisAlignment: MainAxisAlignment.center,
          children: [
            Text(
              'ARCHIVE · 铭 刻 档 案',
              style: VestigeTokens.exhibitionOverline.copyWith(
                fontSize: 8.8,
                color: moment.rarity.glowColor,
                letterSpacing: 2.6,
              ),
            ),
            const SizedBox(height: 10),
            if (latest != null) ...[
              Container(
                padding: const EdgeInsets.all(2),
                decoration: BoxDecoration(
                  shape: BoxShape.circle,
                  border: Border.all(
                    color: VestigeTokens.goldFoilMuted,
                    width: VestigeTokens.hairlineWidth,
                  ),
                ),
                child: ClipOval(
                  child: SizedBox(
                    width: 68,
                    height: 68,
                    child: latest.photoBytes != null
                        ? Image.memory(latest.photoBytes!, fit: BoxFit.cover)
                        : latest.photoAsset != null
                            ? Image.asset(latest.photoAsset!, fit: BoxFit.cover)
                            : const ColoredBox(color: VestigeTokens.velvetTray),
                  ),
                ),
              ),
              const SizedBox(height: 10),
              Text(
                latest.caption,
                maxLines: 3,
                overflow: TextOverflow.ellipsis,
                textAlign: TextAlign.center,
                style: VestigeTokens.poeticBody.copyWith(
                  fontSize: 12,
                  height: 1.5,
                ),
              ),
              const SizedBox(height: 6),
              Text(
                latest.locationLabel,
                style: VestigeTokens.ticketSerial,
              ),
            ] else
              Text(
                widget.relic.lastReason,
                textAlign: TextAlign.center,
                style: VestigeTokens.poeticBody.copyWith(fontSize: 12.5),
              ),
          ],
        ),
      ),
    );
  }
}

class _SpringPressButton extends StatefulWidget {
  const _SpringPressButton({
    super.key,
    required this.onTap,
    required this.child,
  });

  final VoidCallback onTap;
  final Widget child;

  @override
  State<_SpringPressButton> createState() => _SpringPressButtonState();
}

class _SpringPressButtonState extends State<_SpringPressButton> {
  bool _down = false;

  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onTapDown: (_) => setState(() => _down = true),
      onTapUp: (_) {
        setState(() => _down = false);
        widget.onTap();
      },
      onTapCancel: () => setState(() => _down = false),
      child: SingleMotionBuilder(
        value: _down ? 0.93 : 1.0,
        motion: VestigeTokens.tactilePress,
        builder: (context, scale, child) =>
            Transform.scale(scale: scale, child: child),
        child: widget.child,
      ),
    );
  }
}
