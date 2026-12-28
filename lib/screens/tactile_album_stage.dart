import 'dart:math' as math;

import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';

import '../models/moment_models.dart';
import '../state/vestige_store.dart';
import '../theme/vestige_tokens.dart';
import '../widgets/atelier_desk_surface.dart';
import '../widgets/gallery_photo_frame.dart';

/// Home space: 「人生相机 · 收藏家的胡桃木暗房工作台（The Collector's Atelier Desk）」
///
/// Breaks away from traditional top-bar + centered-card + bottom-bar App layouts:
/// - Full-screen warm dark walnut tabletop with angled top-left desk lamp cone
/// - Top-left inlaid brushed brass nameplate laser-engraved with 「人生相机」 & `№ 01 / 03`
/// - Center 「Tactile Print Stack」: naturally tilted silver-halide Passe-Partout prints
///   (-1.2° top print, +2.4° / -2.8° peeking edges beneath) that slide & rotate aside
///   with physical damping as the collector browses memories
/// - Directly printed ivory tabletop memo slip & milestone exhibition tag beneath
class TactileAlbumStage extends StatefulWidget {
  const TactileAlbumStage({
    super.key,
    required this.store,
    required this.pageController,
    required this.onInspectRelic,
    required this.onOpenCloudInspector,
  });

  final VestigeStore store;
  final PageController pageController;
  final ValueChanged<CollectedRelic> onInspectRelic;
  final VoidCallback onOpenCloudInspector;

  @override
  State<TactileAlbumStage> createState() => _TactileAlbumStageState();
}

class _TactileAlbumStageState extends State<TactileAlbumStage> {
  double _currentPage = 0.0;

  @override
  void initState() {
    super.initState();
    widget.pageController.addListener(_onPageScroll);
  }

  @override
  void didUpdateWidget(covariant TactileAlbumStage oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.pageController != widget.pageController) {
      oldWidget.pageController.removeListener(_onPageScroll);
      widget.pageController.addListener(_onPageScroll);
    }
  }

  void _onPageScroll() {
    if (!widget.pageController.hasClients) return;
    final p = widget.pageController.page ?? 0.0;
    if ((p - _currentPage).abs() > 0.001) {
      setState(() => _currentPage = p);
    }
  }

  @override
  void dispose() {
    widget.pageController.removeListener(_onPageScroll);
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final entries = widget.store.entries;
    final topInset = MediaQuery.paddingOf(context).top;
    final bottomInset = MediaQuery.paddingOf(context).bottom;

    final totalPages = entries.length;
    final activeIdx =
        totalPages == 0 ? 0 : _currentPage.round().clamp(0, totalPages - 1);
    final pageFraction = (_currentPage - _currentPage.round()).clamp(-1.0, 1.0);

    return Stack(
      fit: StackFit.expand,
      children: [
        // Layer 0: Tactile Walnut Tabletop + Warm Angled Desk Lamp
        AtelierDeskSurface(parallax: pageFraction),

        // Layer 1: Inlaid Brass Desk Nameplate + Tactile Silver-Halide Print Stack
        Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            // Top-left inlaid brushed brass nameplate directly mounted on walnut desk
            Padding(
              padding: EdgeInsets.fromLTRB(22, topInset + 14, 22, 6),
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.center,
                children: [
                  _InlaidBrassNameplate(
                    activeIndex: activeIdx,
                    totalPages: totalPages,
                  ),
                  const Spacer(),
                  // Quiet tabletop status whisper when cloud syncing
                  if (widget.store.isSyncingCloud)
                    Text(
                      '星谱同步中…',
                      style: VestigeTokens.darkMicroLabel.copyWith(
                        fontSize: 10,
                        letterSpacing: 1.6,
                        color: VestigeTokens.lampAmber.withValues(alpha: 0.78),
                      ),
                    ),
                ],
              ),
            ),

            // Center: Tactile Silver-Halide Print Stack on the Walnut Desk
            Expanded(
              child: entries.isEmpty
                  ? _buildEmptyDesk()
                  : PageView.builder(
                      controller: widget.pageController,
                      scrollDirection: Axis.horizontal,
                      physics: const BouncingScrollPhysics(),
                      itemCount: entries.length,
                      onPageChanged: (_) => HapticFeedback.selectionClick(),
                      itemBuilder: (context, index) {
                        final entry = entries[index];
                        final relic = widget.store
                            .findRelicByMomentId(entry.triggeredMomentId);
                        final delta = (index - _currentPage).clamp(-1.0, 1.0);
                        // Natural hand-placed silver-halide print angle (-1.2 deg resting)
                        // that gently rotates & slides away as the user pushes it aside
                        final restingRad = -1.2 * math.pi / 180.0;
                        final swipeRotateRad = delta * (5.2 * math.pi / 180.0);
                        final scale =
                            (1.0 - delta.abs() * 0.045).clamp(0.94, 1.0);
                        final opacity =
                            (1.0 - delta.abs() * 0.22).clamp(0.75, 1.0);

                        return Opacity(
                          opacity: opacity,
                          child: SingleChildScrollView(
                            physics: const BouncingScrollPhysics(),
                            padding: EdgeInsets.fromLTRB(
                              22,
                              12,
                              22,
                              bottomInset + 146,
                            ),
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.stretch,
                              children: [
                                // Staggered Print Stack: peeking lower prints (+2.4° / -2.8°)
                                // beneath the active hand-placed silver-halide print (-1.2°)
                                Stack(
                                  clipBehavior: Clip.none,
                                  alignment: Alignment.center,
                                  children: [
                                    // Third print peeking edge (-2.8°)
                                    if (entries.length > 2)
                                      Positioned.fill(
                                        child: Transform.translate(
                                          offset: Offset(
                                            -6.0 + delta * 10.0,
                                            9.0,
                                          ),
                                          child: Transform.rotate(
                                            angle: -2.8 * math.pi / 180.0,
                                            child: const _PeekingPrintEdge(
                                              key: Key('peeking_print_layer_3'),
                                              paperTint: Color(0xFFE8DFCE),
                                              shadowAlpha: 0.42,
                                            ),
                                          ),
                                        ),
                                      ),
                                    // Second print peeking edge (+2.4°)
                                    if (entries.length > 1)
                                      Positioned.fill(
                                        child: Transform.translate(
                                          offset: Offset(
                                            5.0 - delta * 8.0,
                                            5.0,
                                          ),
                                          child: Transform.rotate(
                                            angle: 2.4 * math.pi / 180.0,
                                            child: const _PeekingPrintEdge(
                                              key: Key('peeking_print_layer_2'),
                                              paperTint: Color(0xFFF2EBDC),
                                              shadowAlpha: 0.52,
                                            ),
                                          ),
                                        ),
                                      ),
                                    // Top active silver-halide Passe-Partout print (-1.2° + swipe tilt)
                                    Transform.scale(
                                      scale: scale,
                                      child: Transform.rotate(
                                        angle: restingRad + swipeRotateRad,
                                        child: GalleryPhotoFrame(
                                          entry: entry,
                                          frameIndex: index,
                                          relic: relic,
                                          parallax: delta,
                                          onInspectRelic: widget.onInspectRelic,
                                        ),
                                      ),
                                    ),
                                  ],
                                ),

                                SizedBox(height: relic != null ? 30 : 22),

                                // Ivory Tabletop Memo Slip: 「人生手记」 & Milestone Tag
                                _AtelierMemoSlip(
                                  entry: entry,
                                  relic: relic,
                                  onInspectRelic: relic != null
                                      ? () {
                                          HapticFeedback.lightImpact();
                                          widget.onInspectRelic(relic);
                                        }
                                      : null,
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
      ],
    );
  }

  Widget _buildEmptyDesk() {
    return Center(
      child: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 40),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Container(
              width: 34,
              height: 1.0,
              color: VestigeTokens.shimmerGold,
            ),
            const SizedBox(height: 16),
            Text(
              '胡桃木台面尚空，轻触下方人生相机定格第一帧',
              style: VestigeTokens.darkPoeticBody.copyWith(
                color: VestigeTokens.ivoryText.withValues(alpha: 0.85),
              ),
              textAlign: TextAlign.center,
            ),
          ],
        ),
      ),
    );
  }
}

/// Micro brushed-brass nameplate inlaid directly into the top-left walnut surface.
/// Laser-engraved with 「人生相机」 and current print index (`№ 01 / 03`).
class _InlaidBrassNameplate extends StatelessWidget {
  const _InlaidBrassNameplate({
    required this.activeIndex,
    required this.totalPages,
  });

  final int activeIndex;
  final int totalPages;

  @override
  Widget build(BuildContext context) {
    final indexLabel = totalPages > 0
        ? '№ ${(activeIndex + 1).toString().padLeft(2, '0')} / ${totalPages.toString().padLeft(2, '0')}'
        : '№ 00 / 00';

    return Container(
      key: const Key('atelier_brass_nameplate'),
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 7),
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(3.5),
        gradient: const LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [
            VestigeTokens.brassPlaqueLight,
            VestigeTokens.brassPlaqueMid,
            Color(0xFF9F7A3A),
          ],
          stops: [0.0, 0.54, 1.0],
        ),
        border: Border.all(
          color: const Color(0x88FCE5B0),
          width: 0.7,
        ),
        boxShadow: const [
          BoxShadow(
            color: Color(0xCC090503),
            blurRadius: 8,
            offset: Offset(1.5, 2.5),
          ),
          BoxShadow(
            color: Color(0x55FFF0C8),
            offset: Offset(0, -0.6),
            blurRadius: 0,
          ),
        ],
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          // Left tiny brass mounting rivet
          const _BrassRivetDot(),
          const SizedBox(width: 8),
          Text(
            '人生相机',
            style: VestigeTokens.galleryBrand.copyWith(
              fontSize: 13.5,
              fontWeight: FontWeight.w600,
              letterSpacing: 2.8,
              color: VestigeTokens.walnutDeep,
              shadows: const [
                Shadow(
                  color: Color(0x80FBE6B8),
                  offset: Offset(0, 0.7),
                  blurRadius: 0.3,
                ),
              ],
            ),
          ),
          const SizedBox(width: 9),
          Container(
            width: 0.9,
            height: 11,
            color: VestigeTokens.walnutDeep.withValues(alpha: 0.36),
          ),
          const SizedBox(width: 9),
          Text(
            indexLabel,
            key: const Key('chronicle_page_index'),
            style: VestigeTokens.archivalMeta.copyWith(
              fontSize: 10,
              fontWeight: FontWeight.w600,
              letterSpacing: 1.4,
              color: VestigeTokens.walnutDeep.withValues(alpha: 0.88),
            ),
          ),
          const SizedBox(width: 8),
          // Right tiny brass mounting rivet
          const _BrassRivetDot(),
        ],
      ),
    );
  }
}

class _BrassRivetDot extends StatelessWidget {
  const _BrassRivetDot();

  @override
  Widget build(BuildContext context) {
    return Container(
      width: 4.5,
      height: 4.5,
      decoration: const BoxDecoration(
        shape: BoxShape.circle,
        gradient: RadialGradient(
          center: Alignment(-0.35, -0.35),
          colors: [
            Color(0xFFFFF4D2),
            VestigeTokens.brassPlaqueDark,
          ],
        ),
        boxShadow: [
          BoxShadow(
            color: Color(0x661A110C),
            blurRadius: 1.5,
            offset: Offset(0.5, 0.6),
          ),
        ],
      ),
    );
  }
}

/// Physical edge silhouette of lower silver-halide prints resting beneath
/// the active print in the tactile desk stack.
class _PeekingPrintEdge extends StatelessWidget {
  const _PeekingPrintEdge({
    super.key,
    required this.paperTint,
    required this.shadowAlpha,
  });

  final Color paperTint;
  final double shadowAlpha;

  @override
  Widget build(BuildContext context) {
    return DecoratedBox(
      decoration: BoxDecoration(
        color: paperTint,
        borderRadius: BorderRadius.circular(3.5),
        border: Border.all(
          color: const Color(0xFFBFAEA0),
          width: 0.7,
        ),
        boxShadow: [
          BoxShadow(
            color: const Color(0xFF060302).withValues(alpha: shadowAlpha),
            blurRadius: 16,
            offset: const Offset(3, 8),
          ),
        ],
      ),
    );
  }
}

/// Ivory archival paper memo slip resting on the walnut tabletop beneath the print,
/// carrying the collector's 「人生手记」 and milestone exhibition colophon.
class _AtelierMemoSlip extends StatelessWidget {
  const _AtelierMemoSlip({
    required this.entry,
    required this.relic,
    required this.onInspectRelic,
  });

  final LifeMemoryEntry entry;
  final CollectedRelic? relic;
  final VoidCallback? onInspectRelic;

  @override
  Widget build(BuildContext context) {
    return Container(
      decoration: BoxDecoration(
        color: VestigeTokens.kraftMemoPaper,
        borderRadius: BorderRadius.circular(3),
        border: Border.all(
          color: const Color(0xFFD6C7AC),
          width: 0.85,
        ),
        boxShadow: const [
          BoxShadow(
            color: Color(0x99070402),
            blurRadius: 18,
            offset: Offset(2, 8),
          ),
          BoxShadow(
            color: Color(0xFFCBBBA0),
            offset: Offset(0, 1.8),
            blurRadius: 0,
          ),
        ],
      ),
      padding: const EdgeInsets.fromLTRB(16, 14, 16, 14),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          // Header rule: 「人生手记」 or 「寻常光阴」
          Row(
            children: [
              Container(
                width: 18,
                height: 1.4,
                color: VestigeTokens.antiqueBrass,
              ),
              const SizedBox(width: 8),
              Text(
                relic != null ? '人生手记' : '寻常光阴',
                style: VestigeTokens.microLabel.copyWith(
                  fontSize: 10.5,
                  letterSpacing: 2.2,
                  color: VestigeTokens.antiqueBrassDeep,
                  fontWeight: FontWeight.w600,
                ),
              ),
              const Spacer(),
              Text(
                entry.locationLabel.isNotEmpty ? entry.locationLabel : '人生坐标',
                style: VestigeTokens.archivalMeta.copyWith(
                  fontSize: 9.5,
                  color: VestigeTokens.stoneMuted,
                ),
              ),
            ],
          ),
          const SizedBox(height: 10),
          Text(
            entry.caption,
            style: VestigeTokens.poeticCaption.copyWith(
              fontSize: 15,
              height: 1.75,
              color: VestigeTokens.inkDeep,
            ),
          ),

          // Engraved Milestone Exhibition Tag if this memory unlocked a life badge
          if (relic != null) ...[
            const SizedBox(height: 12),
            Container(
              height: 0.7,
              color: VestigeTokens.paperBorder,
            ),
            const SizedBox(height: 10),
            GestureDetector(
              key: Key('chronicle_colophon_${relic!.moment.id}'),
              behavior: HitTestBehavior.opaque,
              onTap: onInspectRelic,
              child: IntrinsicHeight(
                child: Row(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    Container(
                      width: 2.0,
                      decoration: BoxDecoration(
                        color: relic!.moment.rarity == RarityTier.vellum
                            ? VestigeTokens.cinnabarSeal
                            : VestigeTokens.antiqueBrass,
                        borderRadius: BorderRadius.circular(1),
                      ),
                    ),
                    const SizedBox(width: 10),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          Row(
                            children: [
                              Expanded(
                                child: Text(
                                  relic!.moment.title,
                                  maxLines: 1,
                                  overflow: TextOverflow.ellipsis,
                                  style: VestigeTokens.gallerySealTitle.copyWith(
                                    fontSize: 14,
                                    letterSpacing: 1.8,
                                  ),
                                ),
                              ),
                              const SizedBox(width: 8),
                              Text(
                                '${relic!.moment.rarity.shortTag} · ${relic!.patina.label}',
                                style: VestigeTokens.microLabel.copyWith(
                                  fontSize: 10,
                                  letterSpacing: 1.4,
                                  color: VestigeTokens.antiqueBrassDeep,
                                ),
                              ),
                            ],
                          ),
                          if (relic!.moment.poeticInscription.isNotEmpty) ...[
                            const SizedBox(height: 4),
                            Text(
                              relic!.moment.poeticInscription,
                              maxLines: 2,
                              overflow: TextOverflow.ellipsis,
                              style: VestigeTokens.microLabel.copyWith(
                                fontSize: 11.5,
                                height: 1.55,
                                color: VestigeTokens.pineInk,
                              ),
                            ),
                          ],
                        ],
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ],
        ],
      ),
    );
  }
}
