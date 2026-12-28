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
/// Deep obsidian velvet exhibition cabinet with rarity filter capsules,
/// 2-column recessed museum vitrine grid, strict 1:1 circular PBR badges,
/// and zero catalog total / completion percentage exposure.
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

  @override
  Widget build(BuildContext context) {
    final topInset = MediaQuery.paddingOf(context).top;
    final bottomInset = MediaQuery.paddingOf(context).bottom;
    final allRelics = widget.store.collectedRelics;
    final filtered = _selectedRarity == null
        ? allRelics
        : allRelics.where((r) => r.moment.rarity == _selectedRarity).toList();

    return Stack(
      fit: StackFit.expand,
      children: [
        const AtmosphereCanvas(
          accentRgb: VestigeTokens.ambientAccentFolio,
        ),
        SafeArea(
          top: false,
          bottom: false,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              // Exhibition Top Header
              Padding(
                padding: EdgeInsets.fromLTRB(22, topInset + 14, 22, 12),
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
                              letterSpacing: 3.0,
                              fontSize: 10,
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
                    // Cloud Config Shortcut
                    _VaultHeaderPill(
                      key: const Key('vault_cloud_btn'),
                      label: '星谱',
                      onTap: () {
                        HapticFeedback.selectionClick();
                        widget.onOpenCloudInspector();
                      },
                    ),
                    const SizedBox(width: 8),
                    // Return to Chronicle
                    _VaultHeaderPill(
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

              // Rarity Filter Capsules (全部 / 素笺 / 鎏金 / 曜石 / 溯光)
              SizedBox(
                height: 36,
                child: ListView(
                  scrollDirection: Axis.horizontal,
                  padding: const EdgeInsets.symmetric(horizontal: 22),
                  children: [
                    _RarityFilterChip(
                      label: '全部',
                      selected: _selectedRarity == null,
                      accentColor: VestigeTokens.shimmerGold,
                      onTap: () => setState(() => _selectedRarity = null),
                    ),
                    const SizedBox(width: 8),
                    for (final tier in RarityTier.values) ...[
                      _RarityFilterChip(
                        label: tier.shortTag,
                        selected: _selectedRarity == tier,
                        accentColor: tier.glowColor,
                        onTap: () => setState(() => _selectedRarity = tier),
                      ),
                      const SizedBox(width: 8),
                    ],
                  ],
                ),
              ),

              const SizedBox(height: 16),

              // 2-Column Museum Recessed Showcase Grid
              Expanded(
                child: filtered.isEmpty
                    ? _buildEmptyFilterState()
                    : GridView.builder(
                        padding: EdgeInsets.fromLTRB(
                          22,
                          4,
                          22,
                          bottomInset + 28,
                        ),
                        physics: const BouncingScrollPhysics(),
                        gridDelegate:
                            const SliverGridDelegateWithFixedCrossAxisCount(
                          crossAxisCount: 2,
                          crossAxisSpacing: 14,
                          mainAxisSpacing: 14,
                          childAspectRatio: 0.72,
                        ),
                        itemCount: filtered.length,
                        itemBuilder: (context, index) {
                          final relic = filtered[index];
                          return _VitrineRelicCard(
                            relic: relic,
                            onTap: () {
                              HapticFeedback.lightImpact();
                              widget.onInspectRelic(relic);
                            },
                          );
                        },
                      ),
              ),
            ],
          ),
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
              height: 1,
              color: VestigeTokens.hairlineGold,
            ),
            const SizedBox(height: 14),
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

class _VaultHeaderPill extends StatelessWidget {
  const _VaultHeaderPill({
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
      onTap: onTap,
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 13, vertical: 7),
        decoration: BoxDecoration(
          color: isPrimary
              ? VestigeTokens.frostedSurface
              : VestigeTokens.velvetStage.withValues(alpha: 0.85),
          borderRadius: BorderRadius.circular(18),
          border: Border.all(
            color: isPrimary
                ? VestigeTokens.hairlineGold
                : VestigeTokens.hairlineLight,
            width: 0.85,
          ),
        ),
        child: Text(
          label,
          style: VestigeTokens.darkMicroLabel.copyWith(
            fontSize: 11,
            letterSpacing: 1.6,
            color: isPrimary
                ? VestigeTokens.shimmerGold
                : VestigeTokens.ivoryText,
          ),
        ),
      ),
    );
  }
}

class _RarityFilterChip extends StatelessWidget {
  const _RarityFilterChip({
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
      onTap: () {
        HapticFeedback.selectionClick();
        onTap();
      },
      child: AnimatedContainer(
        duration: const Duration(milliseconds: 200),
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 7),
        decoration: BoxDecoration(
          color: selected
              ? accentColor.withValues(alpha: 0.16)
              : VestigeTokens.velvetStage.withValues(alpha: 0.78),
          borderRadius: BorderRadius.circular(18),
          border: Border.all(
            color: selected
                ? accentColor.withValues(alpha: 0.72)
                : VestigeTokens.hairlineLight,
            width: 0.85,
          ),
        ),
        child: Center(
          child: Text(
            label,
            style: VestigeTokens.darkMicroLabel.copyWith(
              fontSize: 11.5,
              letterSpacing: 1.4,
              color: selected ? accentColor : VestigeTokens.parchmentMuted,
            ),
          ),
        ),
      ),
    );
  }
}

class _VitrineRelicCard extends StatelessWidget {
  const _VitrineRelicCard({
    required this.relic,
    required this.onTap,
  });

  final CollectedRelic relic;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final moment = relic.moment;
    final glow = moment.rarity.glowColor;

    return GestureDetector(
      key: Key('vault_card_${moment.id}'),
      onTap: onTap,
      child: Container(
        decoration: BoxDecoration(
          color: VestigeTokens.velvetStage.withValues(alpha: 0.92),
          borderRadius: BorderRadius.circular(14),
          border: Border.all(
            color: glow.withValues(alpha: 0.28),
            width: 0.9,
          ),
          boxShadow: [
            const BoxShadow(
              color: Color(0x55000000),
              blurRadius: 18,
              offset: Offset(0, 8),
            ),
            BoxShadow(
              color: glow.withValues(alpha: 0.06),
              blurRadius: 16,
            ),
          ],
        ),
        padding: const EdgeInsets.fromLTRB(12, 11, 12, 12),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            // Top micro tags: rarity + patina stage
            Row(
              mainAxisAlignment: MainAxisAlignment.spaceBetween,
              children: [
                Text(
                  moment.rarity.shortTag,
                  style: VestigeTokens.darkMicroLabel.copyWith(
                    fontSize: 10,
                    letterSpacing: 1.3,
                    color: glow,
                  ),
                ),
                Container(
                  padding: const EdgeInsets.symmetric(
                    horizontal: 6,
                    vertical: 2,
                  ),
                  decoration: BoxDecoration(
                    color: VestigeTokens.frostedSurface,
                    borderRadius: BorderRadius.circular(8),
                    border: Border.all(
                      color: VestigeTokens.hairlineLight,
                      width: 0.6,
                    ),
                  ),
                  child: Text(
                    relic.patina.label,
                    style: VestigeTokens.darkMicroLabel.copyWith(
                      fontSize: 9.5,
                      letterSpacing: 1.0,
                      color: VestigeTokens.parchmentMuted,
                    ),
                  ),
                ),
              ],
            ),

            // Recessed circular velvet vitrine housing strict 1:1 PBR badge
            Expanded(
              child: Center(
                child: LayoutBuilder(
                  builder: (context, constraints) {
                    final badgeDim = math
                        .min(constraints.maxWidth, constraints.maxHeight)
                        .clamp(68.0, 102.0);
                    return Container(
                      width: badgeDim + 8,
                      height: badgeDim + 8,
                      decoration: BoxDecoration(
                        shape: BoxShape.circle,
                        gradient: RadialGradient(
                          colors: [
                            glow.withValues(alpha: 0.10),
                            VestigeTokens.obsidianVoid.withValues(alpha: 0.85),
                          ],
                        ),
                        border: Border.all(
                          color: glow.withValues(alpha: 0.16),
                          width: 0.75,
                        ),
                      ),
                      child: Center(
                        child: AspectRatio(
                          aspectRatio: 1.0,
                          child: NormalMappedBadge(
                            moment: moment,
                            patina: relic.patina,
                            size: badgeDim,
                            interactive: false,
                          ),
                        ),
                      ),
                    );
                  },
                ),
              ),
            ),

            const SizedBox(height: 8),

            // Title & Resonance count
            Text(
              moment.title,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              textAlign: TextAlign.center,
              style: VestigeTokens.darkSectionTitle.copyWith(
                fontSize: 14,
                letterSpacing: 1.6,
              ),
            ),
            const SizedBox(height: 3),
            Text(
              '共鸣 ${relic.resonanceCount} 次',
              textAlign: TextAlign.center,
              style: VestigeTokens.darkArchivalMeta.copyWith(
                fontSize: 9.5,
                letterSpacing: 1.4,
                color: VestigeTokens.ashLabel,
              ),
            ),
          ],
        ),
      ),
    );
  }
}

/// Full-screen 3D Museum Loupe Overlay (`RelicLoupeOverlay`):
/// - Gesture drag + gyroscope 3D tilt with real-time PBR normal-map speculars
/// - Tap to 3D flip and reveal the engraved inscription backplate
/// - Lists all associated life memory entries below the specimen pedestal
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
            // Loupe Top Bar
            Padding(
              padding: EdgeInsets.fromLTRB(22, topInset + 14, 22, 8),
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
                            letterSpacing: 2.0,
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
                  _VaultHeaderPill(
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

            // Scrollable Specimen Pedestal + Associated Memories
            Expanded(
              child: SingleChildScrollView(
                physics: const BouncingScrollPhysics(),
                padding: EdgeInsets.fromLTRB(22, 12, 22, bottomInset + 28),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    // 3D Flippable Specimen Pedestal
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

                    const SizedBox(height: 16),

                    // Flip toggle hint pill
                    Center(
                      child: GestureDetector(
                        key: const Key('loupe_flip_btn'),
                        onTap: () {
                          HapticFeedback.lightImpact();
                          setState(() => _showBackplate = !_showBackplate);
                        },
                        child: Container(
                          padding: const EdgeInsets.symmetric(
                            horizontal: 14,
                            vertical: 6,
                          ),
                          decoration: BoxDecoration(
                            color: VestigeTokens.velvetStage,
                            borderRadius: BorderRadius.circular(18),
                            border: Border.all(
                              color: VestigeTokens.hairlineLight,
                              width: 0.75,
                            ),
                          ),
                          child: Text(
                            _showBackplate
                                ? '轻触翻回正面赏光'
                                : '拖拽倾转受光 · 轻触翻转查看铭文',
                            style: VestigeTokens.darkMicroLabel.copyWith(
                              fontSize: 10.5,
                              letterSpacing: 1.4,
                              color: VestigeTokens.parchmentMuted,
                            ),
                          ),
                        ),
                      ),
                    ),

                    const SizedBox(height: 24),

                    // Title & Poetic Inscription
                    Text(
                      moment.title,
                      textAlign: TextAlign.center,
                      style: VestigeTokens.darkDisplayTitle.copyWith(
                        fontSize: 24,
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

                    // Associated Life Memories Section
                    if (widget.memories.isNotEmpty) ...[
                      const SizedBox(height: 28),
                      Row(
                        children: [
                          Container(
                            width: 18,
                            height: 1,
                            color: VestigeTokens.shimmerGold,
                          ),
                          const SizedBox(width: 10),
                          Text(
                            '关联人生记忆（${widget.memories.length}）',
                            style: VestigeTokens.darkMicroLabel.copyWith(
                              color: VestigeTokens.shimmerGold,
                              letterSpacing: 2.0,
                            ),
                          ),
                        ],
                      ),
                      const SizedBox(height: 12),
                      for (final mem in widget.memories) ...[
                        _AssociatedMemoryCard(
                          entry: mem,
                          formattedDate: _formatDate(mem.createdAt),
                        ),
                        const SizedBox(height: 10),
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
    return Container(
      width: 248,
      height: 248,
      decoration: BoxDecoration(
        shape: BoxShape.circle,
        gradient: RadialGradient(
          colors: [
            glow.withValues(alpha: 0.16),
            VestigeTokens.velvetStage.withValues(alpha: 0.90),
            VestigeTokens.obsidianVoid,
          ],
          stops: const [0.0, 0.65, 1.0],
        ),
        border: Border.all(
          color: glow.withValues(alpha: 0.30),
          width: 1.0,
        ),
        boxShadow: [
          BoxShadow(
            color: glow.withValues(alpha: 0.14),
            blurRadius: 34,
            spreadRadius: 2,
          ),
        ],
      ),
      child: Center(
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
    );
  }

  Widget _buildBackplate(CloudMomentSpec moment, Color glow) {
    return GestureDetector(
      onTap: () {
        HapticFeedback.lightImpact();
        setState(() => _showBackplate = false);
      },
      child: Container(
        width: 248,
        height: 248,
        padding: const EdgeInsets.all(24),
        decoration: BoxDecoration(
          shape: BoxShape.circle,
          gradient: const RadialGradient(
            center: Alignment(-0.25, -0.3),
            radius: 1.0,
            colors: [
              Color(0xFF232229),
              Color(0xFF141418),
              Color(0xFF0C0C0F),
            ],
          ),
          border: Border.all(
            color: glow.withValues(alpha: 0.50),
            width: 1.2,
          ),
          boxShadow: [
            BoxShadow(
              color: glow.withValues(alpha: 0.14),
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
    );
  }
}

class _AssociatedMemoryCard extends StatelessWidget {
  const _AssociatedMemoryCard({
    required this.entry,
    required this.formattedDate,
  });

  final LifeMemoryEntry entry;
  final String formattedDate;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(
        color: VestigeTokens.velvetStage.withValues(alpha: 0.90),
        borderRadius: BorderRadius.circular(10),
        border: Border.all(
          color: VestigeTokens.hairlineLight,
          width: 0.8,
        ),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          // Small square print thumbnail
          ClipRRect(
            borderRadius: BorderRadius.circular(4),
            child: SizedBox(
              width: 56,
              height: 56,
              child: _buildThumb(),
            ),
          ),
          const SizedBox(width: 12),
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
                const SizedBox(height: 5),
                Text(
                  entry.caption,
                  maxLines: 2,
                  overflow: TextOverflow.ellipsis,
                  style: VestigeTokens.darkMicroLabel.copyWith(
                    fontSize: 12,
                    height: 1.55,
                    color: VestigeTokens.ivoryText,
                  ),
                ),
              ],
            ),
          ),
        ],
      ),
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
