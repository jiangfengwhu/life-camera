import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';

import '../models/moment_models.dart';
import '../state/vestige_store.dart';
import '../theme/vestige_tokens.dart';
import '../widgets/album_paper_surface.dart';
import '../widgets/gallery_photo_frame.dart';

/// Home screen: 「岁印册 · Chronicle」
/// Kyoto photography exhibition artbook on warm ivory Xuan paper (`#F7F4EE`)
/// with minimalist masthead, horizontal parallax page turns, museum-mounted
/// photography frames, strict 1:1 circular PBR seals, and poetic notes.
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
    final activeIdx = totalPages == 0
        ? 0
        : _currentPage.round().clamp(0, totalPages - 1);
    final pageFraction = (_currentPage - _currentPage.round()).clamp(-1.0, 1.0);

    final isCloudLive = widget.store.apiConfig.hasApiKey ||
        widget.store.cloudStatusBanner != null;

    return Stack(
      fit: StackFit.expand,
      children: [
        // Warm ivory Xuan paper shader background
        AlbumPaperSurface(
          tilt: Offset(pageFraction * 0.65, 0.0),
          pageTurn: pageFraction,
          seed: (activeIdx + 1) * 1.37,
        ),

        // Foreground gallery masthead + horizontal exhibition pages
        Column(
          children: [
            // Minimalist Gallery Masthead
            Padding(
              padding: EdgeInsets.fromLTRB(22, topInset + 14, 22, 10),
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.center,
                children: [
                  // Brand wordmark + user memory page index (e.g. 01 / 03)
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        Row(
                          mainAxisSize: MainAxisSize.min,
                          crossAxisAlignment: CrossAxisAlignment.baseline,
                          textBaseline: TextBaseline.alphabetic,
                          children: [
                            const Text(
                              '岁印',
                              style: VestigeTokens.galleryBrand,
                            ),
                            const SizedBox(width: 8),
                            Text(
                              '·',
                              style: VestigeTokens.galleryLatinSub.copyWith(
                                color: VestigeTokens.antiqueBrass,
                              ),
                            ),
                            const SizedBox(width: 8),
                            const Text(
                              'VESTIGE',
                              style: VestigeTokens.galleryLatinSub,
                            ),
                          ],
                        ),
                        const SizedBox(height: 3),
                        if (totalPages > 0)
                          Text(
                            '${(activeIdx + 1).toString().padLeft(2, '0')} / ${totalPages.toString().padLeft(2, '0')}',
                            key: const Key('chronicle_page_index'),
                            style: VestigeTokens.archivalMeta.copyWith(
                              fontSize: 10,
                              color: VestigeTokens.stoneMuted,
                              letterSpacing: 2.2,
                            ),
                          ),
                      ],
                    ),
                  ),

                  // Cloud Manifest Status Capsule Button
                  GestureDetector(
                    key: const Key('masthead_cloud_btn'),
                    onTap: () {
                      HapticFeedback.selectionClick();
                      widget.onOpenCloudInspector();
                    },
                    child: Container(
                      padding: const EdgeInsets.symmetric(
                        horizontal: 12,
                        vertical: 7,
                      ),
                      decoration: BoxDecoration(
                        color: VestigeTokens.galleryCard.withValues(alpha: 0.88),
                        borderRadius: BorderRadius.circular(20),
                        border: Border.all(
                          color: VestigeTokens.paperBorder,
                          width: 0.9,
                        ),
                        boxShadow: const [
                          BoxShadow(
                            color: Color(0x0A1A1816),
                            blurRadius: 8,
                            offset: Offset(0, 2),
                          ),
                        ],
                      ),
                      child: Row(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          Container(
                            width: 6.5,
                            height: 6.5,
                            decoration: BoxDecoration(
                              shape: BoxShape.circle,
                              color: isCloudLive
                                  ? VestigeTokens.emeraldLive
                                  : VestigeTokens.antiqueBrass,
                              boxShadow: [
                                BoxShadow(
                                  color: (isCloudLive
                                          ? VestigeTokens.emeraldLive
                                          : VestigeTokens.antiqueBrass)
                                      .withValues(alpha: 0.55),
                                  blurRadius: 6,
                                ),
                              ],
                            ),
                          ),
                          const SizedBox(width: 7),
                          Text(
                            widget.store.isSyncingCloud ? '星谱同步中' : '云端星谱',
                            style: VestigeTokens.microLabel.copyWith(
                              fontSize: 11,
                              letterSpacing: 1.4,
                              color: VestigeTokens.inkDeep,
                            ),
                          ),
                        ],
                      ),
                    ),
                  ),
                ],
              ),
            ),

            // Subtle antique brass hairline below masthead
            Padding(
              padding: const EdgeInsets.symmetric(horizontal: 22),
              child: Container(
                height: 0.75,
                color: VestigeTokens.paperRule,
              ),
            ),

            // Horizontal exhibition PageView
            Expanded(
              child: entries.isEmpty
                  ? _buildEmptyGallery()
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
                        final scale = (1.0 - delta.abs() * 0.035).clamp(0.95, 1.0);
                        final opacity = (1.0 - delta.abs() * 0.25).clamp(0.72, 1.0);

                        return Opacity(
                          opacity: opacity,
                          child: Transform.scale(
                            scale: scale,
                            child: SingleChildScrollView(
                              physics: const BouncingScrollPhysics(),
                              padding: EdgeInsets.fromLTRB(
                                22,
                                18,
                                22,
                                bottomInset + 106,
                              ),
                              child: Column(
                                crossAxisAlignment: CrossAxisAlignment.stretch,
                                children: [
                                  // Upright museum-mounted photograph + strict 1:1 PBR seal
                                  GalleryPhotoFrame(
                                    entry: entry,
                                    frameIndex: index,
                                    relic: relic,
                                    parallax: delta,
                                    onInspectRelic: widget.onInspectRelic,
                                  ),

                                  SizedBox(height: relic != null ? 36 : 24),

                                  // Poetic handwritten note typography area
                                  Padding(
                                    padding: const EdgeInsets.symmetric(
                                      horizontal: 4,
                                    ),
                                    child: Column(
                                      crossAxisAlignment:
                                          CrossAxisAlignment.start,
                                      children: [
                                        // Antique brass decorative hairline
                                        Row(
                                          children: [
                                            Container(
                                              width: 24,
                                              height: 1.2,
                                              color: VestigeTokens.antiqueBrass,
                                            ),
                                            const SizedBox(width: 10),
                                            Text(
                                              relic != null
                                                  ? '岁印手记'
                                                  : '寻常光阴',
                                              style: VestigeTokens.microLabel
                                                  .copyWith(
                                                fontSize: 10.5,
                                                letterSpacing: 2.2,
                                                color: VestigeTokens
                                                    .antiqueBrassDeep,
                                              ),
                                            ),
                                          ],
                                        ),
                                        const SizedBox(height: 14),
                                        Text(
                                          entry.caption,
                                          style: VestigeTokens.poeticCaption,
                                        ),
                                      ],
                                    ),
                                  ),

                                  // Seal inscription card if this memory awakened a relic
                                  if (relic != null) ...[
                                    const SizedBox(height: 22),
                                    _SealInscriptionPlaque(
                                      relic: relic,
                                      onTap: () {
                                        HapticFeedback.lightImpact();
                                        widget.onInspectRelic(relic);
                                      },
                                    ),
                                  ],
                                ],
                              ),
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

  Widget _buildEmptyGallery() {
    return Center(
      child: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 40),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Container(
              width: 32,
              height: 1,
              color: VestigeTokens.antiqueBrass,
            ),
            const SizedBox(height: 16),
            Text(
              '宣纸犹素，静候第一帧光影',
              style: VestigeTokens.poeticCaption.copyWith(
                color: VestigeTokens.pineInk,
              ),
              textAlign: TextAlign.center,
            ),
          ],
        ),
      ),
    );
  }
}

class _SealInscriptionPlaque extends StatelessWidget {
  const _SealInscriptionPlaque({
    required this.relic,
    required this.onTap,
  });

  final CollectedRelic relic;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final moment = relic.moment;
    return GestureDetector(
      onTap: onTap,
      child: Container(
        padding: const EdgeInsets.fromLTRB(16, 14, 16, 14),
        decoration: BoxDecoration(
          color: VestigeTokens.galleryCard.withValues(alpha: 0.92),
          borderRadius: BorderRadius.circular(6),
          border: Border.all(
            color: VestigeTokens.antiqueBrass.withValues(alpha: 0.34),
            width: 0.85,
          ),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                // Cinnabar or rarity accent dot
                Container(
                  width: 6,
                  height: 6,
                  decoration: BoxDecoration(
                    shape: BoxShape.circle,
                    color: moment.rarity == RarityTier.vellum
                        ? VestigeTokens.cinnabarSeal
                        : VestigeTokens.antiqueBrassDeep,
                  ),
                ),
                const SizedBox(width: 8),
                Expanded(
                  child: Text(
                    moment.title,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: VestigeTokens.gallerySealTitle,
                  ),
                ),
                const SizedBox(width: 8),
                Container(
                  padding: const EdgeInsets.symmetric(
                    horizontal: 8,
                    vertical: 2.5,
                  ),
                  decoration: BoxDecoration(
                    color: VestigeTokens.xuanPaper,
                    borderRadius: BorderRadius.circular(12),
                    border: Border.all(
                      color: VestigeTokens.paperBorder,
                      width: 0.8,
                    ),
                  ),
                  child: Text(
                    '${moment.rarity.shortTag} · ${relic.patina.label}',
                    style: VestigeTokens.microLabel.copyWith(
                      fontSize: 10,
                      letterSpacing: 1.2,
                      color: VestigeTokens.antiqueBrassDeep,
                    ),
                  ),
                ),
              ],
            ),
            if (moment.poeticInscription.isNotEmpty) ...[
              const SizedBox(height: 8),
              Text(
                moment.poeticInscription,
                maxLines: 2,
                overflow: TextOverflow.ellipsis,
                style: VestigeTokens.microLabel.copyWith(
                  fontSize: 12,
                  height: 1.65,
                  color: VestigeTokens.pineInk,
                ),
              ),
            ],
          ],
        ),
      ),
    );
  }
}
