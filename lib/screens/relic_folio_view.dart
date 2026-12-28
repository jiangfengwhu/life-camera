import 'dart:math' as math;

import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:motor/motor.dart';

import '../models/moment_models.dart';
import '../state/vestige_store.dart';
import '../theme/vestige_tokens.dart';
import '../widgets/atmosphere_canvas.dart';
import '../widgets/normal_mapped_badge.dart';
import '../widgets/tactile_sound_engine.dart';

/// 「人生徽章匣 · 胡桃木丝绒博物馆珍奇收藏箱（Museum Specimen Cabinet）」
///
/// Inspired by Apple Design Awards `Caradise` and physical museum specimen cases:
/// - Outer dark walnut wooden cabinet frame with 4 machined brass corner brackets
/// - Deep emerald-green / obsidian velvet lining with overhead museum spotlight
/// - Large strict 1:1 3D thickness medallion resting in a recessed velvet well
/// - Riveted brushed-brass museum plaque (`Engraved Brass Plaque`) beneath the badge
/// - Bottom velvet drawer tray with rarity filter & miniature 1:1 3D badges
/// - Strictly NEVER exposes catalog total, progress bars, or `/100`
class RelicFolioView extends StatefulWidget {
  const RelicFolioView({
    super.key,
    required this.store,
    required this.onBackToAlbum,
    required this.onInspectRelic,
    required this.onOpenCloudInspector,
    this.openProgress = 1.0,
  });

  final VestigeStore store;
  final VoidCallback onBackToAlbum;
  final ValueChanged<CollectedRelic> onInspectRelic;
  final VoidCallback onOpenCloudInspector;
  final double openProgress;

  @override
  State<RelicFolioView> createState() => _RelicFolioViewState();
}

class _RelicFolioViewState extends State<RelicFolioView> {
  RarityTier? _selectedRarity;
  String? _activeRelicId;

  @override
  Widget build(BuildContext context) {
    final topInset = MediaQuery.paddingOf(context).top;
    final bottomInset = MediaQuery.paddingOf(context).bottom;
    final allRelics = widget.store.collectedRelics;
    final filtered = _selectedRarity == null
        ? allRelics
        : allRelics.where((r) => r.moment.rarity == _selectedRarity).toList();

    CollectedRelic? heroRelic;
    if (filtered.isNotEmpty) {
      heroRelic = filtered.firstWhere(
        (r) => r.moment.id == _activeRelicId,
        orElse: () => filtered.first,
      );
    }

    final p = widget.openProgress.clamp(0.0, 1.0);
    final screenSize = MediaQuery.sizeOf(context);
    // Stage 1 (0.00 -> 0.18): Brass clasp unlatches
    final claspT = Curves.easeOutBack.transform((p / 0.18).clamp(0.0, 1.0));
    // Stage 2 (0.12 -> 0.72): Walnut cabinet lid swings open along TOP hinge (rotateX)
    final lidT = Curves.easeInOutCubic.transform(((p - 0.12) / 0.60).clamp(0.0, 1.0));
    final lidAngleX = -lidT * (math.pi * 0.56);
    // Stage 3 (0.32 -> 1.00): Velvet specimen tray & hero pedestal rise cleanly into place
    final trayT = Curves.easeOutCubic.transform(((p - 0.32) / 0.68).clamp(0.0, 1.0));
    // Cabinet body rises continuously from bottom-left walnut box on desk (zero Opacity)
    final bodyT = Curves.easeOutCubic.transform((p / 0.55).clamp(0.0, 1.0));
    final invBody = 1.0 - bodyT;
    final cabinetMatrix = Matrix4.identity()
      ..setEntry(3, 2, 0.0012)
      ..translateByDouble(
        -invBody * screenSize.width * 0.24,
        invBody * screenSize.height * 0.42,
        0.0,
        1.0,
      )
      ..scaleByDouble(
        0.40 + bodyT * 0.60,
        0.40 + bodyT * 0.60,
        1.0,
        1.0,
      );

    return Transform(
      key: const Key('relic_cabinet_3d_container'),
      alignment: Alignment.bottomLeft,
      transform: cabinetMatrix,
      child: Stack(
        fit: StackFit.expand,
        children: [
          Container(
            key: const Key('museum_walnut_cabinet_frame'),
            decoration: const BoxDecoration(
              // Solid outer dark walnut wood museum cabinet frame
              gradient: LinearGradient(
                begin: Alignment.topLeft,
                end: Alignment.bottomRight,
                colors: [
                  Color(0xFF3A2518),
                  VestigeTokens.walnutMid,
                  VestigeTokens.walnutDeep,
                ],
              ),
            ),
            padding: EdgeInsets.fromLTRB(
              10,
              topInset + 8,
              10,
              math.max(bottomInset, 8),
            ),
            child: CustomPaint(
              foregroundPainter: const _BrassCornerBracketsPainter(),
              child: Container(
                decoration: BoxDecoration(
                  borderRadius: BorderRadius.circular(10),
                  // Deep emerald-green / obsidian velvet interior lining
                  gradient: const RadialGradient(
                    center: Alignment(0.0, -0.35),
                    radius: 1.15,
                    colors: [
                      Color(0xFF162C23),
                      VestigeTokens.museumVelvetGreen,
                      VestigeTokens.museumVelvetDeep,
                      Color(0xFF060B09),
                    ],
                    stops: [0.0, 0.36, 0.74, 1.0],
                  ),
                  border: Border.all(
                    color: const Color(0x66B89352),
                    width: 1.2,
                  ),
                  boxShadow: const [
                    BoxShadow(
                      color: Color(0xDD040201),
                      blurRadius: 16,
                      spreadRadius: 1,
                    ),
                  ],
                ),
                clipBehavior: Clip.antiAlias,
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    // Cabinet Top Header (concise copy)
                    Padding(
                      padding: const EdgeInsets.fromLTRB(18, 16, 18, 8),
                      child: Row(
                        crossAxisAlignment: CrossAxisAlignment.center,
                        children: [
                          Expanded(
                            child: Row(
                              crossAxisAlignment: CrossAxisAlignment.baseline,
                              textBaseline: TextBaseline.alphabetic,
                              children: [
                                Text(
                                  '徽章匣',
                                  style: VestigeTokens.darkDisplayTitle.copyWith(
                                    fontSize: 23,
                                    letterSpacing: 3.0,
                                  ),
                                ),
                                const SizedBox(width: 10),
                                Text(
                                  '${widget.store.collectedCount} 枚',
                                  key: const Key('vault_collected_count'),
                                  style: VestigeTokens.darkMicroLabel.copyWith(
                                    color: VestigeTokens.parchmentMuted,
                                    letterSpacing: 1.4,
                                  ),
                                ),
                              ],
                            ),
                          ),
                          _FramelessVaultAction(
                            key: const Key('vault_cloud_btn'),
                            label: '星谱',
                            onTap: () {
                              HapticFeedback.selectionClick();
                              widget.onOpenCloudInspector();
                            },
                          ),
                          const SizedBox(width: 14),
                          _FramelessVaultAction(
                            key: const Key('vault_close_btn'),
                            label: '合匣',
                            isPrimary: true,
                            onTap: () {
                              HapticFeedback.selectionClick();
                              TactileSoundEngine.instance.play(
                                TactileSound.velvetLatch,
                              );
                              widget.onBackToAlbum();
                            },
                          ),
                        ],
                      ),
                    ),

                    // Rarity Material Filter Hairline Index
                    Padding(
                      padding: const EdgeInsets.symmetric(horizontal: 18),
                      child: SizedBox(
                        height: 34,
                        child: ListView(
                          scrollDirection: Axis.horizontal,
                          children: [
                            _MuseumIndexTab(
                              label: '全部',
                              selected: _selectedRarity == null,
                              accentColor: VestigeTokens.shimmerGold,
                              onTap: () => setState(() => _selectedRarity = null),
                            ),
                            const SizedBox(width: 22),
                            for (final tier in RarityTier.values) ...[
                              _MuseumIndexTab(
                                label: tier.shortTag,
                                selected: _selectedRarity == tier,
                                accentColor: tier.glowColor,
                                onTap: () => setState(() => _selectedRarity = tier),
                              ),
                              const SizedBox(width: 22),
                            ],
                          ],
                        ),
                      ),
                    ),

                    // Main Specimen Stage: Tray smoothly lifts into place after lid opens
                    Expanded(
                      child: Transform.translate(
                        offset: Offset(0, (1.0 - trayT) * 56.0),
                        child: Transform.scale(
                          scale: 0.94 + trayT * 0.06,
                          child: heroRelic == null
                              ? _buildEmptyFilterState()
                              : Column(
                                  crossAxisAlignment: CrossAxisAlignment.stretch,
                                  children: [
                                    Expanded(
                                      child: _HeroSpotlightPedestal(
                                        relic: heroRelic,
                                        onInspect: () {
                                          HapticFeedback.lightImpact();
                                          widget.onInspectRelic(heroRelic!);
                                        },
                                      ),
                                    ),
                                    _VelvetRelicTray(
                                      relics: filtered,
                                      activeRelicId: heroRelic.moment.id,
                                      onSelectRelic: (relic) {
                                        HapticFeedback.selectionClick();
                                        TactileSoundEngine.instance.play(
                                          TactileSound.velvetLatch,
                                        );
                                        if (_activeRelicId == relic.moment.id ||
                                            filtered.length == 1) {
                                          widget.onInspectRelic(relic);
                                        } else {
                                          setState(() =>
                                              _activeRelicId = relic.moment.id);
                                        }
                                      },
                                    ),
                                  ],
                                ),
                        ),
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ),

          // 3D Walnut Hinged Cabinet Lid (opens along TOP hinge via rotateX + brass clasp latch)
          if (lidT < 0.99)
            Positioned.fill(
              child: IgnorePointer(
                child: Transform(
                  key: const Key('relic_cabinet_walnut_lid'),
                  alignment: Alignment.topCenter,
                  transform: Matrix4.identity()
                    ..setEntry(3, 2, 0.0014)
                    ..rotateX(lidAngleX),
                  child: Container(
                    decoration: BoxDecoration(
                      gradient: const LinearGradient(
                        begin: Alignment.topLeft,
                        end: Alignment.bottomRight,
                        colors: [
                          Color(0xFF432B1C),
                          VestigeTokens.walnutMid,
                          VestigeTokens.walnutDeep,
                        ],
                      ),
                      border: Border.all(
                        color: VestigeTokens.brassPlaqueMid.withValues(alpha: 0.7),
                        width: 1.4,
                      ),
                    ),
                    child: Stack(
                      alignment: Alignment.center,
                      children: [
                        // Engraved brass plate on lid exterior
                        Container(
                          padding: const EdgeInsets.symmetric(
                            horizontal: 20,
                            vertical: 10,
                          ),
                          decoration: BoxDecoration(
                            borderRadius: BorderRadius.circular(4),
                            gradient: const LinearGradient(
                              colors: [
                                VestigeTokens.brassPlaqueLight,
                                VestigeTokens.brassPlaqueMid,
                                Color(0xFF9C7838),
                              ],
                            ),
                          ),
                          child: Text(
                            '徽章匣',
                            style: VestigeTokens.galleryBrand.copyWith(
                              fontSize: 16,
                              letterSpacing: 4.0,
                              color: VestigeTokens.walnutDeep,
                            ),
                          ),
                        ),
                        // Bottom Brass Clasp popping open during Stage 1 (0.0 -> 0.18)
                        Positioned(
                          bottom: 26,
                          child: Transform.translate(
                            offset: Offset(0, -claspT * 10.0),
                            child: Transform(
                              alignment: Alignment.topCenter,
                              transform: Matrix4.identity()
                                ..setEntry(3, 2, 0.002)
                                ..rotateX(claspT * -0.95),
                              child: Container(
                                key: const Key('relic_cabinet_brass_clasp'),
                                width: 46,
                                height: 18,
                                decoration: BoxDecoration(
                                  borderRadius: BorderRadius.circular(4),
                                  gradient: const LinearGradient(
                                    colors: [
                                      VestigeTokens.brassPlaqueLight,
                                      VestigeTokens.brassPlaqueDark,
                                    ],
                                  ),
                                  border: Border.all(
                                    color: const Color(0xCCFFF2C8),
                                    width: 0.8,
                                  ),
                                ),
                              ),
                            ),
                          ),
                        ),
                      ],
                    ),
                  ),
                ),
              ),
            ),
        ],
      ),
    );
  }

  Widget _buildEmptyFilterState() {
    return Center(
      child: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 36),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Container(
              width: 28,
              height: 0.85,
              color: VestigeTokens.hairlineGold,
            ),
            const SizedBox(height: 14),
            Text(
              '暂无徽章',
              style: VestigeTokens.darkSectionTitle.copyWith(
                fontSize: 16,
                color: VestigeTokens.parchmentMuted,
              ),
            ),
          ],
        ),
      ),
    );
  }
}

/// Paints 4 machined brushed-brass corner brackets with tiny rivets over the
/// outer walnut museum specimen cabinet frame.
class _BrassCornerBracketsPainter extends CustomPainter {
  const _BrassCornerBracketsPainter();

  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty) return;
    const arm = 24.0;
    const thick = 4.2;

    final brassPaint = Paint()
      ..shader = const LinearGradient(
        begin: Alignment.topLeft,
        end: Alignment.bottomRight,
        colors: [
          VestigeTokens.brassPlaqueLight,
          VestigeTokens.brassPlaqueMid,
          VestigeTokens.brassPlaqueDark,
        ],
      ).createShader(Offset.zero & size)
      ..style = PaintingStyle.stroke
      ..strokeWidth = thick
      ..strokeCap = StrokeCap.square;

    final rivetPaint = Paint()..color = const Color(0xFFFFF3CC);

    void drawCorner(Offset origin, double dx, double dy) {
      final path = Path()
        ..moveTo(origin.dx + dx * arm, origin.dy)
        ..lineTo(origin.dx, origin.dy)
        ..lineTo(origin.dx, origin.dy + dy * arm);
      canvas.drawPath(path, brassPaint);
      canvas.drawCircle(
        Offset(origin.dx + dx * 6.5, origin.dy + dy * 6.5),
        1.6,
        rivetPaint,
      );
    }

    drawCorner(const Offset(2, 2), 1, 1);
    drawCorner(Offset(size.width - 2, 2), -1, 1);
    drawCorner(Offset(2, size.height - 2), 1, -1);
    drawCorner(Offset(size.width - 2, size.height - 2), -1, -1);
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}

class _FramelessVaultAction extends StatelessWidget {
  const _FramelessVaultAction({
    super.key,
    required this.label,
    required this.onTap,
    this.isPrimary = false,
  });

  final String label;
  final VoidCallback onTap;
  final bool isPrimary;

  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onTap: onTap,
      child: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 2, vertical: 6),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.end,
          children: [
            Text(
              label,
              style: VestigeTokens.darkMicroLabel.copyWith(
                fontSize: 11.5,
                letterSpacing: 2.0,
                color: isPrimary
                    ? VestigeTokens.shimmerGold
                    : VestigeTokens.ivoryText.withValues(alpha: 0.84),
              ),
            ),
            const SizedBox(height: 4),
            Container(
              width: isPrimary ? 22 : 14,
              height: 0.75,
              color: isPrimary
                  ? VestigeTokens.shimmerGold.withValues(alpha: 0.65)
                  : VestigeTokens.hairlineLight,
            ),
          ],
        ),
      ),
    );
  }
}

class _MuseumIndexTab extends StatelessWidget {
  const _MuseumIndexTab({
    required this.label,
    required this.selected,
    required this.accentColor,
    required this.onTap,
  });

  final String label;
  final bool selected;
  final Color accentColor;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onTap: () {
        HapticFeedback.selectionClick();
        onTap();
      },
      child: Column(
        mainAxisAlignment: MainAxisAlignment.center,
        crossAxisAlignment: CrossAxisAlignment.center,
        children: [
          AnimatedDefaultTextStyle(
            duration: const Duration(milliseconds: 220),
            style: VestigeTokens.darkMicroLabel.copyWith(
              fontSize: 12,
              letterSpacing: 2.0,
              color: selected ? accentColor : VestigeTokens.ashLabel,
            ),
            child: Text(label),
          ),
          const SizedBox(height: 5),
          AnimatedContainer(
            duration: const Duration(milliseconds: 240),
            curve: Curves.easeOutCubic,
            width: selected ? 20 : 0,
            height: 1.2,
            color: accentColor,
          ),
        ],
      ),
    );
  }
}

class _HeroSpotlightPedestal extends StatelessWidget {
  const _HeroSpotlightPedestal({
    required this.relic,
    required this.onInspect,
  });

  final CollectedRelic relic;
  final VoidCallback onInspect;

  @override
  Widget build(BuildContext context) {
    final moment = relic.moment;
    final glow = moment.rarity.glowColor;

    return LayoutBuilder(
      builder: (context, constraints) {
        final badgeDim = (constraints.maxHeight * 0.42).clamp(112.0, 184.0);
        final haloDim = badgeDim * 1.42;

        return Center(
          child: SingleChildScrollView(
            physics: const BouncingScrollPhysics(),
            padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 6),
            child: Column(
              mainAxisSize: MainAxisSize.min,
              children: [
                // Overhead spotlight cone + Recessed Emerald-Obsidian Velvet Well + 1:1 3D Medallion
                GestureDetector(
                  key: const Key('vault_hero_relic'),
                  behavior: HitTestBehavior.translucent,
                  onTap: onInspect,
                  child: SizedBox(
                    width: haloDim,
                    height: haloDim,
                    child: Stack(
                      alignment: Alignment.center,
                      clipBehavior: Clip.none,
                      children: [
                        Positioned(
                          top: -haloDim * 0.22,
                          child: IgnorePointer(
                            child: CustomPaint(
                              size: Size(haloDim * 1.15, haloDim * 1.25),
                              painter: _MuseumSpotlightConePainter(
                                accentColor: glow,
                              ),
                            ),
                          ),
                        ),
                        _RecessedVelvetWell(
                          key: const Key('vault_recessed_velvet_well'),
                          diameter: badgeDim * 1.24,
                          accentColor: glow,
                        ),
                        SizedBox.square(
                          dimension: badgeDim,
                          child: AspectRatio(
                            aspectRatio: 1.0,
                            child: Physical3DMedallion(
                              moment: moment,
                              patina: relic.patina,
                              size: badgeDim,
                              interactive: true,
                              enableGyroscope: true,
                              elevationDepth: 1.25,
                              onTap: onInspect,
                            ),
                          ),
                        ),
                      ],
                    ),
                  ),
                ),

                const SizedBox(height: 10),

                // Riveted Brushed-Brass Plaque
                GestureDetector(
                  key: const Key('vault_engraved_brass_plaque'),
                  behavior: HitTestBehavior.opaque,
                  onTap: onInspect,
                  child: _EngravedBrassPlaque(relic: relic),
                ),
              ],
            ),
          ),
        );
      },
    );
  }
}

/// Riveted brushed-brass museum exhibition plaque fastened onto the velvet
/// display board with two miniature brass rivets.
class _EngravedBrassPlaque extends StatelessWidget {
  const _EngravedBrassPlaque({required this.relic});

  final CollectedRelic relic;

  @override
  Widget build(BuildContext context) {
    final moment = relic.moment;
    return Container(
      constraints: const BoxConstraints(maxWidth: 288),
      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 11),
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(4),
        gradient: const LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [
            VestigeTokens.brassPlaqueLight,
            VestigeTokens.brassPlaqueMid,
            Color(0xFF9C7838),
          ],
          stops: [0.0, 0.52, 1.0],
        ),
        border: Border.all(
          color: const Color(0x99FFF0C2),
          width: 0.85,
        ),
        boxShadow: const [
          BoxShadow(
            color: Color(0xCC040705),
            blurRadius: 14,
            offset: Offset(0, 6),
          ),
        ],
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.center,
        children: [
          const _PlaqueBrassRivet(),
          const SizedBox(width: 10),
          Expanded(
            child: Column(
              mainAxisSize: MainAxisSize.min,
              children: [
                Text(
                  moment.title,
                  textAlign: TextAlign.center,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: VestigeTokens.galleryBrand.copyWith(
                    fontSize: 16.5,
                    fontWeight: FontWeight.w600,
                    letterSpacing: 2.6,
                    color: VestigeTokens.walnutDeep,
                    shadows: const [
                      Shadow(
                        color: Color(0x88FFF2CC),
                        offset: Offset(0, 0.8),
                        blurRadius: 0.3,
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: 4),
                Text(
                  '${moment.rarity.shortTag}  ·  ${relic.patina.label}',
                  textAlign: TextAlign.center,
                  style: VestigeTokens.microLabel.copyWith(
                    fontSize: 10,
                    fontWeight: FontWeight.w600,
                    letterSpacing: 1.2,
                    color: VestigeTokens.walnutDeep.withValues(alpha: 0.82),
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(width: 10),
          const _PlaqueBrassRivet(),
        ],
      ),
    );
  }
}

class _PlaqueBrassRivet extends StatelessWidget {
  const _PlaqueBrassRivet();

  @override
  Widget build(BuildContext context) {
    return Container(
      width: 6.5,
      height: 6.5,
      decoration: const BoxDecoration(
        shape: BoxShape.circle,
        gradient: RadialGradient(
          center: Alignment(-0.35, -0.35),
          colors: [
            Color(0xFFFFF8DF),
            VestigeTokens.brassPlaqueDark,
          ],
        ),
        boxShadow: [
          BoxShadow(
            color: Color(0x881A110C),
            blurRadius: 2,
            offset: Offset(0.5, 0.8),
          ),
        ],
      ),
    );
  }
}

class _VelvetRelicTray extends StatelessWidget {
  const _VelvetRelicTray({
    required this.relics,
    required this.activeRelicId,
    required this.onSelectRelic,
  });

  final List<CollectedRelic> relics;
  final String activeRelicId;
  final ValueChanged<CollectedRelic> onSelectRelic;

  @override
  Widget build(BuildContext context) {
    return Container(
      decoration: BoxDecoration(
        gradient: LinearGradient(
          begin: Alignment.topCenter,
          end: Alignment.bottomCenter,
          colors: [
            const Color(0xFF1F1610).withValues(alpha: 0.94),
            const Color(0xFF0E1B16).withValues(alpha: 0.98),
            VestigeTokens.museumVelvetDeep,
          ],
          stops: const [0.0, 0.20, 1.0],
        ),
        border: const Border(
          top: BorderSide(
            color: Color(0x66B89352),
            width: 1.0,
          ),
        ),
      ),
      padding: const EdgeInsets.fromLTRB(0, 12, 0, 12),
      child: SizedBox(
        height: 112,
        child: ListView.separated(
              scrollDirection: Axis.horizontal,
              physics: const BouncingScrollPhysics(),
              padding: const EdgeInsets.symmetric(horizontal: 18),
              itemCount: relics.length,
              separatorBuilder: (_, _) => const SizedBox(width: 16),
              itemBuilder: (context, index) {
                final relic = relics[index];
                final moment = relic.moment;
                final isSelected = moment.id == activeRelicId;
                final glow = moment.rarity.glowColor;

                return GestureDetector(
                  key: Key('vault_card_${moment.id}'),
                  behavior: HitTestBehavior.opaque,
                  onTap: () => onSelectRelic(relic),
                  child: SizedBox(
                    width: 84,
                    child: Column(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        SizedBox(
                          width: 72,
                          height: 72,
                          child: Stack(
                            alignment: Alignment.center,
                            clipBehavior: Clip.none,
                            children: [
                              _CarvedVelvetSlot(
                                diameter: 70,
                                isSelected: isSelected,
                                accentColor: glow,
                              ),
                              AnimatedContainer(
                                duration: const Duration(milliseconds: 240),
                                curve: Curves.easeOutCubic,
                                transform: Matrix4.translationValues(
                                  0,
                                  isSelected ? -3.0 : 0.0,
                                  0,
                                ),
                                child: SizedBox.square(
                                  dimension: isSelected ? 58 : 50,
                                  child: AspectRatio(
                                    aspectRatio: 1.0,
                                    child: Physical3DMedallion(
                                      moment: moment,
                                      patina: relic.patina,
                                      size: isSelected ? 58 : 50,
                                      interactive: false,
                                      elevationDepth: isSelected ? 1.15 : 0.75,
                                    ),
                                  ),
                                ),
                              ),
                            ],
                          ),
                        ),
                        const SizedBox(height: 6),
                        Text(
                          moment.title,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          textAlign: TextAlign.center,
                          style: VestigeTokens.darkMicroLabel.copyWith(
                            fontSize: 10,
                            letterSpacing: 1.0,
                            color: isSelected
                                ? VestigeTokens.ivoryText
                                : VestigeTokens.ashLabel,
                          ),
                        ),
                        const SizedBox(height: 3),
                        AnimatedContainer(
                          duration: const Duration(milliseconds: 220),
                          width: isSelected ? 16 : 0,
                          height: 1.1,
                          color: glow,
                        ),
                      ],
                    ),
                  ),
                );
              },
            ),
          ),
      );
  }
}

/// Full-screen 3D Loupe Overlay (`RelicLoupeOverlay`):
/// Physically lifts the 1:1 medallion out of the velvet well into mid-air with
/// expanding ground shadow and 3D scale, and returns smoothly into the well on close.
class RelicLoupeOverlay extends StatefulWidget {
  const RelicLoupeOverlay({
    super.key,
    required this.relic,
    required this.memories,
    required this.onClose,
    this.openProgress = 1.0,
  });

  final CollectedRelic relic;
  final List<LifeMemoryEntry> memories;
  final VoidCallback onClose;
  final double openProgress;

  @override
  State<RelicLoupeOverlay> createState() => _RelicLoupeOverlayState();
}

class _RelicLoupeOverlayState extends State<RelicLoupeOverlay> {
  bool _showBackplate = false;

  void _toggleFlip() {
    HapticFeedback.lightImpact();
    TactileSoundEngine.instance.play(TactileSound.velvetLatch);
    setState(() => _showBackplate = !_showBackplate);
  }

  String _formatDate(DateTime dt) {
    final y = dt.year.toString().padLeft(4, '0');
    final m = dt.month.toString().padLeft(2, '0');
    final d = dt.day.toString().padLeft(2, '0');
    return '$y.$m.$d';
  }

  @override
  Widget build(BuildContext context) {
    final topInset = MediaQuery.paddingOf(context).top;
    final bottomInset = MediaQuery.paddingOf(context).bottom;
    final moment = widget.relic.moment;
    final glow = moment.rarity.glowColor;
    final p = widget.openProgress.clamp(0.0, 1.0);
    final liftT = Curves.easeOutCubic.transform(p);
    final inv = 1.0 - liftT;

    // Physical lift out of recessed velvet slot -> mid-air with 3D pitch & expanding drop shadow
    final liftMatrix = Matrix4.identity()
      ..setEntry(3, 2, 0.0014)
      ..translateByDouble(0.0, inv * 88.0, 0.0, 1.0)
      ..rotateX(inv * 0.28)
      ..scaleByDouble(0.62 + liftT * 0.38, 0.62 + liftT * 0.38, 1.0, 1.0);

    return Stack(
      fit: StackFit.expand,
      children: [
        // Circular iris aperture expanding behind the lifted medallion (zero fade-in)
        ClipOval(
          clipper: _LoupeIrisClipper(progress: liftT),
          child: const AtmosphereCanvas(
            accentRgb: VestigeTokens.ambientAccentFolio,
          ),
        ),
        Column(
          children: [
            ClipRect(
              child: Transform.translate(
                offset: Offset(0, inv * -44.0),
                child: Padding(
                  padding: EdgeInsets.fromLTRB(24, topInset + 14, 24, 8),
                  child: Row(
                    children: [
                      Expanded(
                        child: Text(
                          '${moment.rarity.shortTag} · ${widget.relic.patina.label}',
                          style: VestigeTokens.darkMicroLabel.copyWith(
                            color: glow,
                            letterSpacing: 2.0,
                          ),
                        ),
                      ),
                      _FramelessVaultAction(
                        key: const Key('loupe_close_btn'),
                        label: '收起',
                        isPrimary: true,
                        onTap: () {
                          HapticFeedback.selectionClick();
                          TactileSoundEngine.instance.play(
                            TactileSound.velvetLatch,
                          );
                          widget.onClose();
                        },
                      ),
                    ],
                  ),
                ),
              ),
            ),

            Expanded(
              child: SingleChildScrollView(
                physics: const BouncingScrollPhysics(),
                padding: EdgeInsets.fromLTRB(24, 10, 24, bottomInset + 30),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    // 3D Flippable Specimen physically lifted from velvet well
                    Center(
                      child: Stack(
                        alignment: Alignment.center,
                        clipBehavior: Clip.none,
                        children: [
                          // Expanding altitude shadow on the velvet floor beneath the rising coin
                          Transform.translate(
                            offset: Offset(0, 22.0 + liftT * 26.0),
                            child: Container(
                              width: 120.0 + liftT * 72.0,
                              height: 28.0 + liftT * 18.0,
                              decoration: BoxDecoration(
                                borderRadius: BorderRadius.circular(100),
                                boxShadow: [
                                  BoxShadow(
                                    color: const Color(0xFF030504).withValues(
                                      alpha: (0.72 - liftT * 0.22).clamp(0.3, 0.8),
                                    ),
                                    blurRadius: 12.0 + liftT * 26.0,
                                    spreadRadius: liftT * 6.0,
                                  ),
                                ],
                              ),
                            ),
                          ),
                          Transform(
                            key: const Key('loupe_3d_lift_transform'),
                            alignment: Alignment.center,
                            transform: liftMatrix,
                            child: GestureDetector(
                              onDoubleTap: _toggleFlip,
                              child: SingleMotionBuilder(
                                value: _showBackplate ? 1.0 : 0.0,
                                motion: VestigeTokens.silkSettle,
                                builder: (context, flipProgress, _) {
                                  final angle = flipProgress * math.pi;
                                  final isBack = flipProgress >= 0.5;
                                  final flipSheen =
                                      math.sin(angle).abs().clamp(0.0, 1.0);
                                  final matrix = Matrix4.identity()
                                    ..setEntry(3, 2, 0.0014)
                                    ..rotateY(angle);

                                  return Transform(
                                    alignment: Alignment.center,
                                    transform: matrix,
                                    child: isBack
                                        ? Transform(
                                            alignment: Alignment.center,
                                            transform:
                                                Matrix4.rotationY(math.pi),
                                            child: _buildBrushedBrassBackplate(
                                              moment,
                                              glow,
                                              flipSheen: flipSheen,
                                            ),
                                          )
                                        : _buildFrontSpecimen(moment, glow),
                                  );
                                },
                              ),
                            ),
                          ),
                        ],
                      ),
                    ),

                    const SizedBox(height: 14),

                    // Flip Trigger: 「背面」 / 「正面」
                    Transform.translate(
                      offset: Offset(0, inv * 32.0),
                      child: Center(
                        child: GestureDetector(
                          key: const Key('loupe_flip_btn'),
                          behavior: HitTestBehavior.opaque,
                          onTap: _toggleFlip,
                          child: Container(
                            padding: const EdgeInsets.symmetric(
                              horizontal: 18,
                              vertical: 8,
                            ),
                            decoration: BoxDecoration(
                              borderRadius: BorderRadius.circular(20),
                              border: Border.all(
                                color: VestigeTokens.hairlineGold,
                                width: 0.85,
                              ),
                              color: VestigeTokens.velvetStage
                                  .withValues(alpha: 0.65),
                            ),
                            child: Text(
                              _showBackplate ? '正面' : '背面',
                              style: VestigeTokens.darkMicroLabel.copyWith(
                                fontSize: 11,
                                letterSpacing: 1.8,
                                color: VestigeTokens.shimmerGold,
                              ),
                            ),
                          ),
                        ),
                      ),
                    ),

                    const SizedBox(height: 18),

                    Transform.translate(
                      offset: Offset(0, inv * 42.0),
                      child: Text(
                        moment.title,
                        textAlign: TextAlign.center,
                        style: VestigeTokens.darkDisplayTitle.copyWith(
                          fontSize: 24,
                        ),
                      ),
                    ),

                    if (widget.memories.isNotEmpty) ...[
                      const SizedBox(height: 26),
                      Transform.translate(
                        offset: Offset(0, inv * 54.0),
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.stretch,
                          children: [
                            Row(
                              children: [
                                Container(
                                  width: 16,
                                  height: 0.85,
                                  color: VestigeTokens.shimmerGold,
                                ),
                                const SizedBox(width: 8),
                                Text(
                                  '记录',
                                  style: VestigeTokens.darkMicroLabel.copyWith(
                                    color: VestigeTokens.shimmerGold,
                                    letterSpacing: 2.0,
                                  ),
                                ),
                              ],
                            ),
                            const SizedBox(height: 14),
                            for (int i = 0; i < widget.memories.length; i++) ...[
                              _AssociatedMemoryLabel(
                                entry: widget.memories[i],
                                formattedDate: _formatDate(
                                  widget.memories[i].createdAt,
                                ),
                              ),
                              if (i < widget.memories.length - 1)
                                Padding(
                                  padding:
                                      const EdgeInsets.symmetric(vertical: 12),
                                  child: Container(
                                    height: 0.6,
                                    color: VestigeTokens.hairlineLight,
                                  ),
                                ),
                            ],
                          ],
                        ),
                      ),
                    ],
                  ],
                ),
              ),
            ),
          ],
        ),
      ],
    );
  }

  Widget _buildFrontSpecimen(CloudMomentSpec moment, Color glow) {
    return SizedBox(
      width: 276,
      height: 276,
      child: Stack(
        alignment: Alignment.center,
        clipBehavior: Clip.none,
        children: [
          _RecessedVelvetWell(
            diameter: 250,
            accentColor: glow,
          ),
          SizedBox.square(
            dimension: 204,
            child: AspectRatio(
              aspectRatio: 1.0,
              child: Physical3DMedallion(
                moment: moment,
                patina: widget.relic.patina,
                size: 204,
                interactive: true,
                enableGyroscope: true,
                elevationDepth: 1.35,
                onTap: _toggleFlip,
              ),
            ),
          ),
        ],
      ),
    );
  }

  /// Laser-engraved Brushed Brass Backplate displaying unlock date, location,
  /// rarity, patina & resonance count, original life memory excerpt, and
  /// hallmarked 「人生相机」 signature.
  Widget _buildBrushedBrassBackplate(
    CloudMomentSpec moment,
    Color glow, {
    double flipSheen = 0.0,
  }) {
    final primaryMemory =
        widget.memories.isNotEmpty ? widget.memories.first : null;
    final dateText = _formatDate(
      primaryMemory?.createdAt ?? widget.relic.firstAwakenedAt,
    );
    final locationText = (primaryMemory?.locationLabel.isNotEmpty ?? false)
        ? primaryMemory!.locationLabel
        : '';
    final storyText = (primaryMemory?.caption.isNotEmpty ?? false)
        ? primaryMemory!.caption
        : moment.title;
    final rarityAndPatina =
        '${moment.rarity.shortTag} · ${widget.relic.patina.label}';

    return GestureDetector(
      key: const Key('loupe_brass_backplate'),
      onTap: _toggleFlip,
      child: SizedBox(
        width: 276,
        height: 276,
        child: Stack(
          alignment: Alignment.center,
          children: [
            Container(
              width: 276,
              height: 276,
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                gradient: RadialGradient(
                  colors: [
                    glow.withValues(alpha: 0.24),
                    glow.withValues(alpha: 0.06),
                    const Color(0x000B0B0D),
                  ],
                  stops: const [0.0, 0.56, 1.0],
                ),
              ),
            ),
            // Strict 1:1 Solid Brushed Antique Brass Coin Backplate with reeded edge
            SizedBox.square(
              dimension: 222,
              child: AspectRatio(
                aspectRatio: 1.0,
                child: Container(
                  decoration: BoxDecoration(
                    shape: BoxShape.circle,
                    gradient: const LinearGradient(
                      begin: Alignment.topLeft,
                      end: Alignment.bottomRight,
                      colors: [
                        Color(0xFFF0D89E),
                        VestigeTokens.brassPlaqueLight,
                        VestigeTokens.brassPlaqueMid,
                        Color(0xFF8C692F),
                        Color(0xFFD2AE68),
                      ],
                      stops: [0.0, 0.24, 0.52, 0.80, 1.0],
                    ),
                    border: Border.all(
                      color: const Color(0xDDFFF4CF),
                      width: 1.6,
                    ),
                    boxShadow: [
                      BoxShadow(
                        color: glow.withValues(alpha: 0.26),
                        blurRadius: 28,
                      ),
                      const BoxShadow(
                        color: Color(0xD6040302),
                        blurRadius: 18,
                        offset: Offset(0, 9),
                      ),
                    ],
                  ),
                  clipBehavior: Clip.antiAlias,
                  child: CustomPaint(
                    painter: _BrassBackplateCoinPainter(flipSheen: flipSheen),
                    child: Padding(
                      padding: const EdgeInsets.all(16),
                      child: Container(
                        padding: const EdgeInsets.symmetric(
                          horizontal: 14,
                          vertical: 12,
                        ),
                        decoration: BoxDecoration(
                          shape: BoxShape.circle,
                          border: Border.all(
                            color: VestigeTokens.walnutDeep
                                .withValues(alpha: 0.44),
                            width: 0.9,
                          ),
                        ),
                        child: FittedBox(
                          fit: BoxFit.scaleDown,
                          child: SizedBox(
                            width: 158,
                            child: Column(
                              mainAxisSize: MainAxisSize.min,
                              mainAxisAlignment: MainAxisAlignment.center,
                              children: [
                                Text(
                                  dateText,
                                  maxLines: 1,
                                  overflow: TextOverflow.ellipsis,
                                  style: VestigeTokens.archivalMeta.copyWith(
                                    fontSize: 9.8,
                                    fontWeight: FontWeight.w700,
                                    letterSpacing: 1.5,
                                    color: VestigeTokens.walnutDeep,
                                    shadows: const [
                                      Shadow(
                                        color: Color(0x70FFF6D8),
                                        offset: Offset(0, 0.6),
                                      ),
                                    ],
                                  ),
                                ),
                                if (locationText.isNotEmpty) ...[
                                  const SizedBox(height: 2),
                                  Text(
                                    locationText,
                                    maxLines: 1,
                                    overflow: TextOverflow.ellipsis,
                                    textAlign: TextAlign.center,
                                    style: VestigeTokens.microLabel.copyWith(
                                      fontSize: 8.6,
                                      fontWeight: FontWeight.w500,
                                      color: VestigeTokens.walnutDeep
                                          .withValues(alpha: 0.86),
                                    ),
                                  ),
                                ],
                                const SizedBox(height: 4),
                                Text(
                                  rarityAndPatina,
                                  key: const Key('loupe_backplate_rarity_meta'),
                                  maxLines: 1,
                                  overflow: TextOverflow.ellipsis,
                                  textAlign: TextAlign.center,
                                  style: VestigeTokens.microLabel.copyWith(
                                    fontSize: 8.2,
                                    fontWeight: FontWeight.w700,
                                    letterSpacing: 0.8,
                                    color: const Color(0xFF4A2B11),
                                  ),
                                ),
                                const SizedBox(height: 6),
                                Container(
                                  width: 34,
                                  height: 0.85,
                                  color: VestigeTokens.walnutDeep
                                      .withValues(alpha: 0.45),
                                ),
                                const SizedBox(height: 6),
                                Text(
                                  storyText,
                                  maxLines: 3,
                                  overflow: TextOverflow.ellipsis,
                                  textAlign: TextAlign.center,
                                  style: VestigeTokens.microLabel.copyWith(
                                    fontSize: 9.8,
                                    height: 1.44,
                                    fontWeight: FontWeight.w600,
                                    color: VestigeTokens.walnutDeep,
                                  ),
                                ),
                                const SizedBox(height: 7),
                                Text(
                                  '人生相机',
                                  maxLines: 1,
                                  overflow: TextOverflow.ellipsis,
                                  style: VestigeTokens.microLabel.copyWith(
                                    fontSize: 8.2,
                                    fontWeight: FontWeight.w700,
                                    letterSpacing: 1.5,
                                    color: VestigeTokens.walnutDeep
                                        .withValues(alpha: 0.80),
                                  ),
                                ),
                              ],
                            ),
                          ),
                        ),
                      ),
                    ),
                  ),
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _BrassBackplateCoinPainter extends CustomPainter {
  const _BrassBackplateCoinPainter({required this.flipSheen});

  final double flipSheen;

  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty) return;
    final center = Offset(size.width / 2, size.height / 2);
    final radius = size.shortestSide / 2;

    // Fine concentric lathe-turned brushed brass grooves
    final ringPaint = Paint()
      ..color = const Color(0x164A3412)
      ..style = PaintingStyle.stroke
      ..strokeWidth = 0.6;
    for (double r = radius * 0.28; r < radius - 4; r += 5.5) {
      canvas.drawCircle(center, r, ringPaint);
    }

    // Perimeter coin reeding micro-notches around the rim
    final reedPaint = Paint()
      ..color = const Color(0x523B260F)
      ..strokeWidth = 0.9;
    const ticks = 48;
    for (int i = 0; i < ticks; i++) {
      final a = (i / ticks) * math.pi * 2;
      final p1 = Offset(
        center.dx + math.cos(a) * (radius - 7.5),
        center.dy + math.sin(a) * (radius - 7.5),
      );
      final p2 = Offset(
        center.dx + math.cos(a) * (radius - 3.0),
        center.dy + math.sin(a) * (radius - 3.0),
      );
      canvas.drawLine(p1, p2, reedPaint);
    }

    // Dynamic metallic spotlight sheen during 180° Y-axis flip
    final rect = Offset.zero & size;
    final sheenAlpha = (0.14 + flipSheen * 0.28).clamp(0.10, 0.42);
    canvas.drawRect(
      rect,
      Paint()
        ..shader = LinearGradient(
          begin: Alignment(-1.0 + flipSheen * 0.6, -0.8),
          end: Alignment(1.0 - flipSheen * 0.4, 0.8),
          colors: [
            const Color(0x00FFF6DC),
            Color.fromARGB((sheenAlpha * 255).round(), 255, 248, 224),
            const Color(0x00FFF6DC),
          ],
          stops: const [0.18, 0.50, 0.82],
        ).createShader(rect),
    );
  }

  @override
  bool shouldRepaint(covariant _BrassBackplateCoinPainter oldDelegate) {
    return (oldDelegate.flipSheen - flipSheen).abs() > 0.005;
  }
}

class _AssociatedMemoryLabel extends StatelessWidget {
  const _AssociatedMemoryLabel({
    required this.entry,
    required this.formattedDate,
  });

  final LifeMemoryEntry entry;
  final String formattedDate;

  @override
  Widget build(BuildContext context) {
    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        ClipRRect(
          borderRadius: BorderRadius.circular(2),
          child: SizedBox(
            width: 54,
            height: 54,
            child: _buildThumb(),
          ),
        ),
        const SizedBox(width: 14),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                '$formattedDate  ·  ${entry.locationLabel}',
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: VestigeTokens.darkArchivalMeta.copyWith(
                  fontSize: 9.5,
                  color: VestigeTokens.shimmerGold,
                ),
              ),
              const SizedBox(height: 6),
              Text(
                entry.caption,
                maxLines: 2,
                overflow: TextOverflow.ellipsis,
                style: VestigeTokens.darkMicroLabel.copyWith(
                  fontSize: 12.2,
                  height: 1.6,
                  color: VestigeTokens.ivoryText,
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }

  Widget _buildThumb() {
    if (entry.photoBytes != null && entry.photoBytes!.isNotEmpty) {
      return Image.memory(entry.photoBytes!, fit: BoxFit.cover);
    }
    if (entry.photoAsset != null && entry.photoAsset!.isNotEmpty) {
      return Image.asset(entry.photoAsset!, fit: BoxFit.cover);
    }
    return const ColoredBox(color: VestigeTokens.frostedSurface);
  }
}

class _RecessedVelvetWell extends StatelessWidget {
  const _RecessedVelvetWell({
    super.key,
    required this.diameter,
    required this.accentColor,
  });

  final double diameter;
  final Color accentColor;

  @override
  Widget build(BuildContext context) {
    return SizedBox.square(
      dimension: diameter,
      child: CustomPaint(
        painter: _RecessedVelvetWellPainter(accentColor: accentColor),
      ),
    );
  }
}

class _RecessedVelvetWellPainter extends CustomPainter {
  const _RecessedVelvetWellPainter({required this.accentColor});

  final Color accentColor;

  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty) return;
    final center = Offset(size.width / 2, size.height / 2);
    final radius = size.shortestSide / 2;
    final rect = Rect.fromCircle(center: center, radius: radius);

    canvas.drawCircle(
      center,
      radius,
      Paint()
        ..shader = LinearGradient(
          begin: Alignment.topCenter,
          end: Alignment.bottomCenter,
          colors: [
            const Color(0xFF060C09),
            const Color(0xFF17271F),
            accentColor.withValues(alpha: 0.36),
          ],
          stops: const [0.0, 0.52, 1.0],
        ).createShader(rect)
        ..style = PaintingStyle.stroke
        ..strokeWidth = 1.6,
    );

    canvas.drawCircle(
      center,
      radius - 1.0,
      Paint()
        ..shader = RadialGradient(
          center: const Alignment(0.0, 0.08),
          radius: 0.96,
          colors: [
            Color.lerp(const Color(0xFF12231B), accentColor, 0.08)!,
            const Color(0xFF0A1410),
            const Color(0xFF050A08),
          ],
          stops: const [0.0, 0.62, 1.0],
        ).createShader(rect),
    );

    canvas.save();
    canvas.clipPath(Path()..addOval(rect));
    canvas.drawCircle(
      Offset(center.dx, center.dy + radius * 0.12),
      radius * 0.98,
      Paint()
        ..color = const Color(0xCC020302)
        ..style = PaintingStyle.stroke
        ..strokeWidth = radius * 0.24
        ..maskFilter = MaskFilter.blur(BlurStyle.normal, radius * 0.12),
    );
    final napPaint = Paint()
      ..color = const Color(0x09FFFFFF)
      ..style = PaintingStyle.stroke
      ..strokeWidth = 0.7;
    for (int i = 0; i < 6; i++) {
      final r = radius * (0.34 + i * 0.11);
      canvas.drawCircle(center, r, napPaint);
    }
    canvas.restore();

    final rimArcRect = Rect.fromCircle(center: center, radius: radius - 1.8);
    canvas.drawArc(
      rimArcRect,
      0.24 * math.pi,
      0.52 * math.pi,
      false,
      Paint()
        ..shader = LinearGradient(
          begin: Alignment.centerLeft,
          end: Alignment.centerRight,
          colors: [
            const Color(0x00D4AF6A),
            accentColor.withValues(alpha: 0.48),
            const Color(0x00D4AF6A),
          ],
        ).createShader(rimArcRect)
        ..style = PaintingStyle.stroke
        ..strokeWidth = 1.4,
    );
  }

  @override
  bool shouldRepaint(covariant _RecessedVelvetWellPainter oldDelegate) {
    return oldDelegate.accentColor != accentColor;
  }
}

class _MuseumSpotlightConePainter extends CustomPainter {
  const _MuseumSpotlightConePainter({required this.accentColor});

  final Color accentColor;

  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty) return;
    final path = Path()
      ..moveTo(size.width * 0.36, 0)
      ..lineTo(size.width * 0.64, 0)
      ..lineTo(size.width * 0.92, size.height)
      ..lineTo(size.width * 0.08, size.height)
      ..close();

    final paint = Paint()
      ..maskFilter = const MaskFilter.blur(BlurStyle.normal, 26)
      ..shader = LinearGradient(
        begin: Alignment.topCenter,
        end: Alignment.bottomCenter,
        colors: [
          accentColor.withValues(alpha: 0.18),
          accentColor.withValues(alpha: 0.07),
          const Color(0x0009120F),
        ],
        stops: const [0.0, 0.48, 1.0],
      ).createShader(Offset.zero & size);

    canvas.drawPath(path, paint);
  }

  @override
  bool shouldRepaint(covariant _MuseumSpotlightConePainter oldDelegate) {
    return oldDelegate.accentColor != accentColor;
  }
}

class _CarvedVelvetSlot extends StatelessWidget {
  const _CarvedVelvetSlot({
    required this.diameter,
    required this.isSelected,
    required this.accentColor,
  });

  final double diameter;
  final bool isSelected;
  final Color accentColor;

  @override
  Widget build(BuildContext context) {
    return AnimatedContainer(
      duration: const Duration(milliseconds: 240),
      width: diameter,
      height: diameter,
      decoration: BoxDecoration(
        shape: BoxShape.circle,
        gradient: RadialGradient(
          center: const Alignment(0, 0.22),
          radius: 0.95,
          colors: [
            isSelected
                ? Color.lerp(const Color(0xFF152820), accentColor, 0.14)!
                : const Color(0xFF0E1B16),
            const Color(0xFF060C09),
          ],
        ),
        border: Border.all(
          color: isSelected
              ? accentColor.withValues(alpha: 0.72)
              : const Color(0x28D4AF6A),
          width: isSelected ? 1.25 : 0.75,
        ),
        boxShadow: [
          if (isSelected)
            BoxShadow(
              color: accentColor.withValues(alpha: 0.26),
              blurRadius: 14,
              spreadRadius: 0.5,
            ),
          const BoxShadow(
            color: Color(0xCC030504),
            blurRadius: 6,
            offset: Offset(0, 2),
          ),
        ],
      ),
    );
  }
}

/// Circular optical iris aperture clipper expanding from screen center behind
/// the physically lifted 3D medallion in [RelicLoupeOverlay].
class _LoupeIrisClipper extends CustomClipper<Rect> {
  const _LoupeIrisClipper({required this.progress});

  final double progress;

  @override
  Rect getClip(Size size) {
    final p = progress.clamp(0.0, 1.0);
    final center = Offset(size.width * 0.5, size.height * 0.42);
    final maxRadius =
        math.sqrt(size.width * size.width + size.height * size.height) * 0.72;
    final radius = maxRadius * p;
    return Rect.fromCircle(center: center, radius: radius);
  }

  @override
  bool shouldReclip(covariant _LoupeIrisClipper oldClipper) {
    return (oldClipper.progress - progress).abs() > 0.002;
  }
}

