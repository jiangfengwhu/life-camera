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
            // Minimalist Frameless Gallery Masthead (Xuan paper flows uninterrupted)
            Padding(
              padding: EdgeInsets.fromLTRB(22, topInset + 16, 22, 10),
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

                  // Frameless Breathing Star Dot + Fine Serif Label
                  GestureDetector(
                    key: const Key('masthead_cloud_btn'),
                    behavior: HitTestBehavior.opaque,
                    onTap: () {
                      HapticFeedback.selectionClick();
                      widget.onOpenCloudInspector();
                    },
                    child: Padding(
                      padding: const EdgeInsets.symmetric(
                        horizontal: 4,
                        vertical: 8,
                      ),
                      child: Row(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          _BreathingStarDot(
                            color: isCloudLive
                                ? VestigeTokens.emeraldLive
                                : VestigeTokens.antiqueBrass,
                          ),
                          const SizedBox(width: 8),
                          Text(
                            widget.store.isSyncingCloud ? '星谱同步中' : '云端星谱',
                            style: VestigeTokens.microLabel.copyWith(
                              fontSize: 11,
                              letterSpacing: 1.8,
                              color: VestigeTokens.pineInk,
                            ),
                          ),
                        ],
                      ),
                    ),
                  ),
                ],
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
                                        // Antique brass letterpress debossed decorative hairline
                                        Row(
                                          children: [
                                            Container(
                                              width: 24,
                                              height: 1.4,
                                              decoration: const BoxDecoration(
                                                color: VestigeTokens.antiqueBrass,
                                                boxShadow: [
                                                  BoxShadow(
                                                    color: Color(0x99FFFDF9),
                                                    offset: Offset(0, 0.9),
                                                    blurRadius: 0.4,
                                                  ),
                                                ],
                                              ),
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
                                                shadows: const [
                                                  Shadow(
                                                    color: Color(0xA6FFFDF9),
                                                    offset: Offset(0, 0.9),
                                                    blurRadius: 0.5,
                                                  ),
                                                  Shadow(
                                                    color: Color(0x181A1816),
                                                    offset: Offset(0, -0.4),
                                                    blurRadius: 0.4,
                                                  ),
                                                ],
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

class _BreathingStarDot extends StatefulWidget {
  const _BreathingStarDot({required this.color});

  final Color color;

  @override
  State<_BreathingStarDot> createState() => _BreathingStarDotState();
}

class _BreathingStarDotState extends State<_BreathingStarDot>
    with SingleTickerProviderStateMixin {
  late final AnimationController _controller;

  @override
  void initState() {
    super.initState();
    _controller = AnimationController(
      vsync: this,
      duration: const Duration(milliseconds: 2400),
    )..repeat(reverse: true);
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: _controller,
      builder: (context, _) {
        final t = Curves.easeInOutSine.transform(_controller.value);
        return SizedBox(
          width: 14,
          height: 14,
          child: Center(
            child: Container(
              width: 5.5 + t * 1.6,
              height: 5.5 + t * 1.6,
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                color: widget.color.withValues(alpha: 0.72 + t * 0.28),
                boxShadow: [
                  BoxShadow(
                    color: widget.color.withValues(alpha: 0.22 + t * 0.36),
                    blurRadius: 4 + t * 5,
                    spreadRadius: t * 1.4,
                  ),
                ],
              ),
            ),
          ),
        );
      },
    );
  }
}

/// Frameless Letterpress Colophon directly typeset onto the warm ivory Xuan
/// paper (no white card frame): ultra-thin brass/cinnabar vertical rule +
/// serif relic title + poetic inscription + fine-type rarity/patina mark.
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
    final ruleColor = moment.rarity == RarityTier.vellum
        ? VestigeTokens.cinnabarSeal
        : VestigeTokens.antiqueBrass;

    return GestureDetector(
      key: Key('chronicle_colophon_${moment.id}'),
      behavior: HitTestBehavior.opaque,
      onTap: onTap,
      child: Padding(
        padding: const EdgeInsets.fromLTRB(4, 4, 4, 6),
        child: IntrinsicHeight(
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              // Ultra-thin vertical antique brass / cinnabar letterpress debossed rule
              Container(
                width: 1.8,
                margin: const EdgeInsets.symmetric(vertical: 2),
                decoration: BoxDecoration(
                  color: ruleColor.withValues(alpha: 0.84),
                  borderRadius: BorderRadius.circular(1),
                  boxShadow: const [
                    BoxShadow(
                      color: Color(0xB3FFFDF9),
                      offset: Offset(0.9, 0.7),
                      blurRadius: 0.5,
                    ),
                    BoxShadow(
                      color: Color(0x1C1A1816),
                      offset: Offset(-0.4, -0.3),
                      blurRadius: 0.4,
                    ),
                  ],
                ),
              ),
              const SizedBox(width: 14),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Row(
                      crossAxisAlignment: CrossAxisAlignment.baseline,
                      textBaseline: TextBaseline.alphabetic,
                      children: [
                        Expanded(
                          child: Text(
                            moment.title,
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            style: VestigeTokens.gallerySealTitle.copyWith(
                              fontSize: 15,
                              letterSpacing: 2.2,
                              shadows: const [
                                Shadow(
                                  color: Color(0xB8FFFDF9),
                                  offset: Offset(0, 1.0),
                                  blurRadius: 0.6,
                                ),
                                Shadow(
                                  color: Color(0x1E1A1816),
                                  offset: Offset(0, -0.4),
                                  blurRadius: 0.5,
                                ),
                              ],
                            ),
                          ),
                        ),
                        const SizedBox(width: 10),
                        Text(
                          '${moment.rarity.shortTag} · ${relic.patina.label}',
                          style: VestigeTokens.microLabel.copyWith(
                            fontSize: 10,
                            letterSpacing: 1.6,
                            color: VestigeTokens.antiqueBrassDeep,
                          ),
                        ),
                      ],
                    ),
                    if (moment.poeticInscription.isNotEmpty) ...[
                      const SizedBox(height: 6),
                      Text(
                        moment.poeticInscription,
                        maxLines: 2,
                        overflow: TextOverflow.ellipsis,
                        style: VestigeTokens.microLabel.copyWith(
                          fontSize: 12.2,
                          height: 1.68,
                          letterSpacing: 1.0,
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
    );
  }
}
