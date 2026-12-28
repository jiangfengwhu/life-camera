import 'dart:math' as math;

import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:motor/motor.dart';

import '../models/moment_models.dart';
import '../state/vestige_store.dart';
import '../theme/vestige_tokens.dart';
import '../widgets/atmosphere_canvas.dart';
import '../widgets/normal_mapped_badge.dart';

/// 「无界典藏匣 · Unbounded Relic Vault」
/// Deep obsidian velvet exhibition hall featuring:
///   - Frameless minimalist masthead actions
///   - Tokyo Museum Catalog hairline rarity index (no rounded pills)
///   - Upper-half Hero Spotlight Pedestal with large interactive 1:1 PBR relic
///   - Lower-half horizontal Velvet Relic Tray for browsing all awakened relics
///   - Zero catalog total / completion percentage / empty slot exposure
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

    return Stack(
      fit: StackFit.expand,
      children: [
        const AtmosphereCanvas(
          accentRgb: VestigeTokens.ambientAccentFolio,
        ),
        Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            // Frameless Exhibition Top Header
            Padding(
              padding: EdgeInsets.fromLTRB(24, topInset + 14, 24, 10),
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          'RELIC VAULT',
                          style: VestigeTokens.darkArchivalMeta.copyWith(
                            color: VestigeTokens.shimmerGold,
                            letterSpacing: 3.2,
                            fontSize: 9.5,
                          ),
                        ),
                        const SizedBox(height: 4),
                        const Text(
                          '无界典藏',
                          style: VestigeTokens.darkDisplayTitle,
                        ),
                        const SizedBox(height: 4),
                        Text(
                          '已唤醒 ${widget.store.collectedCount} 枚岁印',
                          key: const Key('vault_collected_count'),
                          style: VestigeTokens.darkMicroLabel.copyWith(
                            color: VestigeTokens.parchmentMuted,
                            letterSpacing: 1.8,
                          ),
                        ),
                      ],
                    ),
                  ),
                  // Frameless Cloud Manifest Trigger
                  _FramelessVaultAction(
                    key: const Key('vault_cloud_btn'),
                    label: '星谱',
                    onTap: () {
                      HapticFeedback.selectionClick();
                      widget.onOpenCloudInspector();
                    },
                  ),
                  const SizedBox(width: 18),
                  // Frameless Return to Chronicle Trigger
                  _FramelessVaultAction(
                    key: const Key('vault_close_btn'),
                    label: '返回',
                    isPrimary: true,
                    onTap: () {
                      HapticFeedback.selectionClick();
                      widget.onBackToAlbum();
                    },
                  ),
                ],
              ),
            ),

            // Tokyo Museum Catalog Hairline Rarity Index
            Padding(
              padding: const EdgeInsets.symmetric(horizontal: 24),
              child: SizedBox(
                height: 36,
                child: ListView(
                  scrollDirection: Axis.horizontal,
                  children: [
                    _MuseumIndexTab(
                      label: '全部',
                      selected: _selectedRarity == null,
                      accentColor: VestigeTokens.shimmerGold,
                      onTap: () => setState(() => _selectedRarity = null),
                    ),
                    const SizedBox(width: 24),
                    for (final tier in RarityTier.values) ...[
                      _MuseumIndexTab(
                        label: tier.shortTag,
                        selected: _selectedRarity == tier,
                        accentColor: tier.glowColor,
                        onTap: () => setState(() => _selectedRarity = tier),
                      ),
                      const SizedBox(width: 24),
                    ],
                  ],
                ),
              ),
            ),

            // Main Exhibition Stage: Hero Spotlight Pedestal + Velvet Relic Tray
            Expanded(
              child: heroRelic == null
                  ? _buildEmptyFilterState()
                  : Column(
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [
                        // Upper Stage: Museum Hero Spotlight Pedestal
                        Expanded(
                          child: _HeroSpotlightPedestal(
                            relic: heroRelic,
                            onInspect: () {
                              HapticFeedback.lightImpact();
                              widget.onInspectRelic(heroRelic!);
                            },
                          ),
                        ),

                        // Lower Stage: Recessed Velvet Relic Tray
                        _VelvetRelicTray(
                          relics: filtered,
                          activeRelicId: heroRelic.moment.id,
                          bottomInset: bottomInset,
                          onSelectRelic: (relic) {
                            HapticFeedback.selectionClick();
                            if (_activeRelicId == relic.moment.id ||
                                filtered.length == 1) {
                              widget.onInspectRelic(relic);
                            } else {
                              setState(() => _activeRelicId = relic.moment.id);
                            }
                          },
                        ),
                      ],
                    ),
            ),
          ],
        ),
      ],
    );
  }

  Widget _buildEmptyFilterState() {
    return Center(
      child: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 40),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Container(
              width: 28,
              height: 0.85,
              color: VestigeTokens.hairlineGold,
            ),
            const SizedBox(height: 16),
            Text(
              '此阶星光尚未落印',
              style: VestigeTokens.darkSectionTitle.copyWith(
                fontSize: 16,
                color: VestigeTokens.parchmentMuted,
              ),
            ),
            const SizedBox(height: 8),
            Text(
              '在岁印册中记录新的光阴，或切换其他材质品类赏阅。',
              textAlign: TextAlign.center,
              style: VestigeTokens.darkMicroLabel.copyWith(
                color: VestigeTokens.ashLabel,
              ),
            ),
          ],
        ),
      ),
    );
  }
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
          const SizedBox(height: 6),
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
        final badgeDim = (constraints.maxHeight * 0.44).clamp(118.0, 194.0);
        final haloDim = badgeDim * 1.48;

        return Center(
          child: SingleChildScrollView(
            physics: const BouncingScrollPhysics(),
            padding: const EdgeInsets.symmetric(horizontal: 28, vertical: 8),
            child: Column(
              mainAxisSize: MainAxisSize.min,
              children: [
                // Multi-layered deep velvet museum spotlight halo (zero hard circle border)
                GestureDetector(
                  key: const Key('vault_hero_relic'),
                  behavior: HitTestBehavior.translucent,
                  onTap: onInspect,
                  child: SizedBox(
                    width: haloDim,
                    height: haloDim,
                    child: Stack(
                      alignment: Alignment.center,
                      children: [
                        // Outer soft ambient spotlight pool
                        Container(
                          width: haloDim,
                          height: haloDim,
                          decoration: BoxDecoration(
                            shape: BoxShape.circle,
                            gradient: RadialGradient(
                              colors: [
                                glow.withValues(alpha: 0.22),
                                glow.withValues(alpha: 0.08),
                                glow.withValues(alpha: 0.02),
                                const Color(0x000B0B0D),
                              ],
                              stops: const [0.0, 0.36, 0.68, 1.0],
                            ),
                          ),
                        ),
                        // Inner concentrated warm museum beam
                        Container(
                          width: badgeDim * 1.16,
                          height: badgeDim * 1.16,
                          decoration: BoxDecoration(
                            shape: BoxShape.circle,
                            gradient: RadialGradient(
                              colors: [
                                glow.withValues(alpha: 0.14),
                                const Color(0x000B0B0D),
                              ],
                            ),
                          ),
                        ),
                        // Interactive strict 1:1 PBR relic specimen
                        SizedBox.square(
                          dimension: badgeDim,
                          child: AspectRatio(
                            aspectRatio: 1.0,
                            child: NormalMappedBadge(
                              moment: moment,
                              patina: relic.patina,
                              size: badgeDim,
                              interactive: true,
                              enableGyroscope: true,
                              onTap: onInspect,
                            ),
                          ),
                        ),
                      ],
                    ),
                  ),
                ),

                const SizedBox(height: 10),

                // Centered poetic title & archival metadata
                GestureDetector(
                  behavior: HitTestBehavior.opaque,
                  onTap: onInspect,
                  child: Column(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      Text(
                        moment.title,
                        textAlign: TextAlign.center,
                        style: VestigeTokens.darkDisplayTitle.copyWith(
                          fontSize: 23,
                          letterSpacing: 3.6,
                        ),
                      ),
                      if (moment.subtitle.isNotEmpty) ...[
                        const SizedBox(height: 4),
                        Text(
                          moment.subtitle.toUpperCase(),
                          textAlign: TextAlign.center,
                          style: VestigeTokens.darkArchivalMeta.copyWith(
                            fontSize: 9.5,
                            letterSpacing: 2.8,
                            color: glow.withValues(alpha: 0.85),
                          ),
                        ),
                      ],
                      const SizedBox(height: 12),
                      Text(
                        '${moment.rarity.shortTag}  ·  ${relic.patina.label}  ·  共鸣 ${relic.resonanceCount} 次',
                        textAlign: TextAlign.center,
                        style: VestigeTokens.darkMicroLabel.copyWith(
                          fontSize: 11,
                          letterSpacing: 1.8,
                          color: VestigeTokens.parchmentMuted,
                        ),
                      ),
                      if (moment.poeticInscription.isNotEmpty) ...[
                        const SizedBox(height: 10),
                        Text(
                          moment.poeticInscription,
                          maxLines: 2,
                          overflow: TextOverflow.ellipsis,
                          textAlign: TextAlign.center,
                          style: VestigeTokens.darkPoeticBody.copyWith(
                            fontSize: 13,
                            height: 1.7,
                            color: VestigeTokens.parchmentMuted
                                .withValues(alpha: 0.85),
                          ),
                        ),
                      ],
                      const SizedBox(height: 14),
                      Text(
                        '拖拽倾转受光 · 轻触放大赏析',
                        textAlign: TextAlign.center,
                        style: VestigeTokens.darkMicroLabel.copyWith(
                          fontSize: 10,
                          letterSpacing: 2.0,
                          color: VestigeTokens.shimmerGold.withValues(alpha: 0.72),
                        ),
                      ),
                    ],
                  ),
                ),
              ],
            ),
          ),
        );
      },
    );
  }
}

class _VelvetRelicTray extends StatelessWidget {
  const _VelvetRelicTray({
    required this.relics,
    required this.activeRelicId,
    required this.bottomInset,
    required this.onSelectRelic,
  });

  final List<CollectedRelic> relics;
  final String activeRelicId;
  final double bottomInset;
  final ValueChanged<CollectedRelic> onSelectRelic;

  @override
  Widget build(BuildContext context) {
    return Container(
      decoration: BoxDecoration(
        gradient: LinearGradient(
          begin: Alignment.topCenter,
          end: Alignment.bottomCenter,
          colors: [
            const Color(0x000B0B0D),
            VestigeTokens.velvetStage.withValues(alpha: 0.72),
            VestigeTokens.obsidianVoid.withValues(alpha: 0.96),
          ],
          stops: const [0.0, 0.25, 1.0],
        ),
      ),
      padding: EdgeInsets.fromLTRB(0, 14, 0, bottomInset + 18),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          // Recessed velvet channel top hairline
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: 24),
            child: Row(
              children: [
                Container(
                  width: 16,
                  height: 0.75,
                  color: VestigeTokens.hairlineGold,
                ),
                const SizedBox(width: 8),
                Text(
                  '丝绒展盘',
                  style: VestigeTokens.darkMicroLabel.copyWith(
                    fontSize: 10,
                    letterSpacing: 2.2,
                    color: VestigeTokens.ashLabel,
                  ),
                ),
                const SizedBox(width: 10),
                Expanded(
                  child: Container(
                    height: 0.6,
                    color: VestigeTokens.hairlineLight,
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(height: 14),
          SizedBox(
            height: 112,
            child: ListView.separated(
              scrollDirection: Axis.horizontal,
              physics: const BouncingScrollPhysics(),
              padding: const EdgeInsets.symmetric(horizontal: 24),
              itemCount: relics.length,
              separatorBuilder: (_, _) => const SizedBox(width: 20),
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
                    width: 86,
                    child: Column(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        // Soft velvet halo + strict 1:1 miniature PBR relic
                        SizedBox(
                          width: 72,
                          height: 72,
                          child: Stack(
                            alignment: Alignment.center,
                            children: [
                              AnimatedContainer(
                                duration: const Duration(milliseconds: 260),
                                width: isSelected ? 72 : 58,
                                height: isSelected ? 72 : 58,
                                decoration: BoxDecoration(
                                  shape: BoxShape.circle,
                                  gradient: RadialGradient(
                                    colors: [
                                      glow.withValues(
                                        alpha: isSelected ? 0.28 : 0.08,
                                      ),
                                      const Color(0x000B0B0D),
                                    ],
                                  ),
                                ),
                              ),
                              SizedBox.square(
                                dimension: isSelected ? 60 : 52,
                                child: AspectRatio(
                                  aspectRatio: 1.0,
                                  child: NormalMappedBadge(
                                    moment: moment,
                                    patina: relic.patina,
                                    size: isSelected ? 60 : 52,
                                    interactive: false,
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
                            fontSize: 10.5,
                            letterSpacing: 1.2,
                            color: isSelected
                                ? VestigeTokens.ivoryText
                                : VestigeTokens.ashLabel,
                          ),
                        ),
                        const SizedBox(height: 4),
                        AnimatedContainer(
                          duration: const Duration(milliseconds: 220),
                          width: isSelected ? 14 : 0,
                          height: 1.0,
                          color: glow,
                        ),
                      ],
                    ),
                  ),
                );
              },
            ),
          ),
        ],
      ),
    );
  }
}

/// Full-screen 3D Museum Loupe Overlay (`RelicLoupeOverlay`):
/// - Multi-layered museum spotlight radial halo (no harsh outer circle border)
/// - Gesture drag + gyroscope 3D tilt with real-time PBR normal-map speculars
/// - Tap to 3D flip and reveal the engraved inscription backplate
/// - Frameless exhibition-label associated life memories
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
  bool _showBackplate = false;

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

    return Stack(
      fit: StackFit.expand,
      children: [
        const AtmosphereCanvas(
          accentRgb: VestigeTokens.ambientAccentFolio,
        ),
        Column(
          children: [
            // Frameless Loupe Top Bar
            Padding(
              padding: EdgeInsets.fromLTRB(24, topInset + 14, 24, 8),
              child: Row(
                children: [
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          moment.rarity.chineseName,
                          style: VestigeTokens.darkMicroLabel.copyWith(
                            color: glow,
                            letterSpacing: 2.2,
                          ),
                        ),
                        const SizedBox(height: 2),
                        Text(
                          '${widget.relic.patina.label} · 共鸣 ${widget.relic.resonanceCount} 次',
                          style: VestigeTokens.darkArchivalMeta.copyWith(
                            fontSize: 10,
                            color: VestigeTokens.ashLabel,
                          ),
                        ),
                      ],
                    ),
                  ),
                  _FramelessVaultAction(
                    key: const Key('loupe_close_btn'),
                    label: '合匣',
                    isPrimary: true,
                    onTap: () {
                      HapticFeedback.selectionClick();
                      widget.onClose();
                    },
                  ),
                ],
              ),
            ),

            // Scrollable Specimen Pedestal + Frameless Associated Memories
            Expanded(
              child: SingleChildScrollView(
                physics: const BouncingScrollPhysics(),
                padding: EdgeInsets.fromLTRB(24, 10, 24, bottomInset + 30),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    // 3D Flippable Specimen Pedestal with Multi-Layered Spotlight Halo
                    Center(
                      child: SingleMotionBuilder(
                        value: _showBackplate ? 1.0 : 0.0,
                        motion: VestigeTokens.silkSettle,
                        builder: (context, flipProgress, _) {
                          final angle = flipProgress * math.pi;
                          final isBack = flipProgress >= 0.5;
                          final matrix = Matrix4.identity()
                            ..setEntry(3, 2, 0.0014)
                            ..rotateY(angle);

                          return Transform(
                            alignment: Alignment.center,
                            transform: matrix,
                            child: isBack
                                ? Transform(
                                    alignment: Alignment.center,
                                    transform: Matrix4.rotationY(math.pi),
                                    child: _buildBackplate(moment, glow),
                                  )
                                : _buildFrontSpecimen(moment, glow),
                          );
                        },
                      ),
                    ),

                    const SizedBox(height: 12),

                    // Slender floating serif micro-hint (no capsule border)
                    Center(
                      child: GestureDetector(
                        key: const Key('loupe_flip_btn'),
                        behavior: HitTestBehavior.opaque,
                        onTap: () {
                          HapticFeedback.lightImpact();
                          setState(() => _showBackplate = !_showBackplate);
                        },
                        child: Padding(
                          padding: const EdgeInsets.symmetric(
                            horizontal: 12,
                            vertical: 8,
                          ),
                          child: Text(
                            _showBackplate
                                ? '轻触翻回正面赏光'
                                : '拖拽倾转受光 · 轻触翻转查看铭文',
                            style: VestigeTokens.darkMicroLabel.copyWith(
                              fontSize: 10.5,
                              letterSpacing: 1.8,
                              color: VestigeTokens.parchmentMuted
                                  .withValues(alpha: 0.78),
                            ),
                          ),
                        ),
                      ),
                    ),

                    const SizedBox(height: 20),

                    // Title & Poetic Inscription
                    Text(
                      moment.title,
                      textAlign: TextAlign.center,
                      style: VestigeTokens.darkDisplayTitle.copyWith(
                        fontSize: 25,
                      ),
                    ),
                    if (moment.subtitle.isNotEmpty) ...[
                      const SizedBox(height: 4),
                      Text(
                        moment.subtitle.toUpperCase(),
                        textAlign: TextAlign.center,
                        style: VestigeTokens.darkArchivalMeta.copyWith(
                          color: VestigeTokens.shimmerGold,
                          letterSpacing: 2.8,
                        ),
                      ),
                    ],
                    const SizedBox(height: 14),
                    Text(
                      moment.poeticInscription,
                      textAlign: TextAlign.center,
                      style: VestigeTokens.darkPoeticBody,
                    ),

                    // Frameless Associated Life Memories Exhibition Labels
                    if (widget.memories.isNotEmpty) ...[
                      const SizedBox(height: 30),
                      Row(
                        children: [
                          Container(
                            width: 18,
                            height: 0.85,
                            color: VestigeTokens.shimmerGold,
                          ),
                          const SizedBox(width: 10),
                          Text(
                            '关联人生记忆（${widget.memories.length}）',
                            style: VestigeTokens.darkMicroLabel.copyWith(
                              color: VestigeTokens.shimmerGold,
                              letterSpacing: 2.2,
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
                            padding: const EdgeInsets.symmetric(vertical: 12),
                            child: Container(
                              height: 0.6,
                              color: VestigeTokens.hairlineLight,
                            ),
                          ),
                      ],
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
      width: 280,
      height: 280,
      child: Stack(
        alignment: Alignment.center,
        children: [
          // Outer soft multi-layered museum spotlight pool (zero hard border)
          Container(
            width: 280,
            height: 280,
            decoration: BoxDecoration(
              shape: BoxShape.circle,
              gradient: RadialGradient(
                colors: [
                  glow.withValues(alpha: 0.24),
                  glow.withValues(alpha: 0.10),
                  glow.withValues(alpha: 0.03),
                  const Color(0x000B0B0D),
                ],
                stops: const [0.0, 0.38, 0.70, 1.0],
              ),
            ),
          ),
          // Inner warm velvet bloom right behind the sculpted relic
          Container(
            width: 224,
            height: 224,
            decoration: BoxDecoration(
              shape: BoxShape.circle,
              gradient: RadialGradient(
                colors: [
                  glow.withValues(alpha: 0.16),
                  const Color(0x000B0B0D),
                ],
              ),
            ),
          ),
          SizedBox.square(
            dimension: 204,
            child: AspectRatio(
              aspectRatio: 1.0,
              child: NormalMappedBadge(
                moment: moment,
                patina: widget.relic.patina,
                size: 204,
                interactive: true,
                enableGyroscope: true,
                onTap: () {
                  HapticFeedback.lightImpact();
                  setState(() => _showBackplate = true);
                },
              ),
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildBackplate(CloudMomentSpec moment, Color glow) {
    return GestureDetector(
      onTap: () {
        HapticFeedback.lightImpact();
        setState(() => _showBackplate = false);
      },
      child: SizedBox(
        width: 280,
        height: 280,
        child: Stack(
          alignment: Alignment.center,
          children: [
            // Soft outer spotlight halo matching front specimen
            Container(
              width: 280,
              height: 280,
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                gradient: RadialGradient(
                  colors: [
                    glow.withValues(alpha: 0.18),
                    glow.withValues(alpha: 0.05),
                    const Color(0x000B0B0D),
                  ],
                  stops: const [0.0, 0.55, 1.0],
                ),
              ),
            ),
            // Engraved obsidian-metal coin backplate
            Container(
              width: 212,
              height: 212,
              padding: const EdgeInsets.all(22),
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                gradient: const RadialGradient(
                  center: Alignment(-0.25, -0.3),
                  radius: 1.0,
                  colors: [
                    Color(0xFF25232A),
                    Color(0xFF151519),
                    Color(0xFF0C0C0F),
                  ],
                ),
                boxShadow: [
                  BoxShadow(
                    color: glow.withValues(alpha: 0.16),
                    blurRadius: 28,
                  ),
                ],
              ),
              child: Column(
                mainAxisAlignment: MainAxisAlignment.center,
                children: [
                  Text(
                    '初印 · ${_formatDate(widget.relic.firstAwakenedAt)}',
                    style: VestigeTokens.darkArchivalMeta.copyWith(
                      fontSize: 9.5,
                      color: VestigeTokens.shimmerGold,
                    ),
                  ),
                  const SizedBox(height: 10),
                  Container(
                    width: 24,
                    height: 0.8,
                    color: VestigeTokens.hairlineGold,
                  ),
                  const SizedBox(height: 10),
                  Text(
                    widget.relic.lastReason.isNotEmpty
                        ? widget.relic.lastReason
                        : moment.poeticInscription,
                    maxLines: 4,
                    overflow: TextOverflow.ellipsis,
                    textAlign: TextAlign.center,
                    style: VestigeTokens.darkMicroLabel.copyWith(
                      fontSize: 11.5,
                      height: 1.6,
                      color: VestigeTokens.ivoryText,
                    ),
                  ),
                  const SizedBox(height: 10),
                  Text(
                    'VESTIGE ARCHIVE',
                    style: VestigeTokens.darkArchivalMeta.copyWith(
                      fontSize: 8.5,
                      letterSpacing: 2.4,
                      color: VestigeTokens.ashLabel,
                    ),
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}

/// Frameless exhibition label for associated life memories inside RelicLoupeOverlay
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
        // Clean frameless silver-halide print thumbnail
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
