import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';

import '../models/moment_models.dart';
import '../theme/vestige_tokens.dart';
import 'normal_mapped_badge.dart';

/// Upright, restrained Kyoto photography exhibition mount frame on `#FDFBF7`
/// gallery stock. Replaces tilted polaroids and black corners with archival
/// matting, clean monospace film-edge metadata, and an optional strict 1:1
/// circular PBR seal medallion.
class GalleryPhotoFrame extends StatelessWidget {
  const GalleryPhotoFrame({
    super.key,
    required this.entry,
    required this.frameIndex,
    this.relic,
    this.parallax = 0.0,
    this.onInspectRelic,
  });

  final LifeMemoryEntry entry;
  final int frameIndex;
  final CollectedRelic? relic;
  final double parallax;
  final ValueChanged<CollectedRelic>? onInspectRelic;

  String _formatDate(DateTime dt) {
    final y = dt.year.toString().padLeft(4, '0');
    final m = dt.month.toString().padLeft(2, '0');
    final d = dt.day.toString().padLeft(2, '0');
    return '$y.$m.$d';
  }

  @override
  Widget build(BuildContext context) {
    final frameNumber = (frameIndex + 1).toString().padLeft(2, '0');

    return Stack(
      clipBehavior: Clip.none,
      children: [
        // Archival museum mount card
        Container(
          decoration: BoxDecoration(
            color: VestigeTokens.galleryCard,
            borderRadius: BorderRadius.circular(4),
            border: Border.all(
              color: VestigeTokens.paperBorder,
              width: 0.9,
            ),
            boxShadow: const [
              BoxShadow(
                color: Color(0x141A1816),
                blurRadius: 28,
                offset: Offset(0, 14),
                spreadRadius: -4,
              ),
              BoxShadow(
                color: Color(0x0A1A1816),
                blurRadius: 6,
                offset: Offset(0, 2),
              ),
            ],
          ),
          padding: EdgeInsets.fromLTRB(12, 12, 12, relic != null ? 18 : 14),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              // Photograph aperture with subtle inner hairline mat
              Container(
                decoration: BoxDecoration(
                  color: const Color(0xFF141312),
                  borderRadius: BorderRadius.circular(2),
                  border: Border.all(
                    color: const Color(0x181A1816),
                    width: 0.75,
                  ),
                ),
                clipBehavior: Clip.antiAlias,
                child: AspectRatio(
                  aspectRatio: 4 / 3,
                  child: ClipRect(
                    child: Transform.translate(
                      offset: Offset(parallax * 14.0, 0),
                      child: Transform.scale(
                        scale: 1.04,
                        child: _buildPhoto(),
                      ),
                    ),
                  ),
                ),
              ),
              const SizedBox(height: 14),
              // Clean Leica film-edge metadata block with generous clearance for 1:1 seal
              Padding(
                padding: EdgeInsets.only(
                  left: 2,
                  right: relic != null ? 90 : 2,
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Row(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        Text(
                          '№ $frameNumber',
                          style: VestigeTokens.archivalMeta.copyWith(
                            color: VestigeTokens.antiqueBrassDeep,
                            fontSize: 10,
                            letterSpacing: 1.8,
                          ),
                        ),
                        const SizedBox(width: 9),
                        Container(
                          width: 1,
                          height: 8.5,
                          color: VestigeTokens.paperRule,
                        ),
                        const SizedBox(width: 9),
                        Text(
                          _formatDate(entry.createdAt),
                          style: VestigeTokens.archivalMeta.copyWith(
                            fontSize: 10,
                            color: VestigeTokens.pineInk,
                            letterSpacing: 1.4,
                          ),
                        ),
                      ],
                    ),
                    const SizedBox(height: 4),
                    Text(
                      entry.locationLabel.isNotEmpty
                          ? entry.locationLabel
                          : '此刻坐标',
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: VestigeTokens.archivalMeta.copyWith(
                        fontSize: 9.5,
                        color: VestigeTokens.stoneMuted,
                        letterSpacing: 1.3,
                      ),
                    ),
                  ],
                ),
              ),
            ],
          ),
        ),

        // Strict 1:1 circular PBR Seal Medallion imprinted cleanly at lower-right mat
        if (relic != null)
          Positioned(
            right: 14,
            bottom: -24,
            child: GestureDetector(
              key: Key('chronicle_seal_${relic!.moment.id}'),
              onTap: () {
                HapticFeedback.lightImpact();
                onInspectRelic?.call(relic!);
              },
              child: Container(
                width: 68,
                height: 68,
                padding: const EdgeInsets.all(3.5),
                decoration: BoxDecoration(
                  shape: BoxShape.circle,
                  color: VestigeTokens.galleryCard,
                  border: Border.all(
                    color: VestigeTokens.antiqueBrass.withValues(alpha: 0.45),
                    width: 0.85,
                  ),
                  boxShadow: const [
                    BoxShadow(
                      color: Color(0x221A1816),
                      blurRadius: 14,
                      offset: Offset(0, 6),
                    ),
                  ],
                ),
                child: AspectRatio(
                  aspectRatio: 1.0,
                  child: NormalMappedBadge(
                    moment: relic!.moment,
                    patina: relic!.patina,
                    size: 59,
                    interactive: false,
                  ),
                ),
              ),
            ),
          ),
      ],
    );
  }

  Widget _buildPhoto() {
    if (entry.photoBytes != null && entry.photoBytes!.isNotEmpty) {
      return Image.memory(
        entry.photoBytes!,
        fit: BoxFit.cover,
        gaplessPlayback: true,
      );
    }
    if (entry.photoAsset != null && entry.photoAsset!.isNotEmpty) {
      return Image.asset(
        entry.photoAsset!,
        fit: BoxFit.cover,
        gaplessPlayback: true,
        errorBuilder: (_, _, _) => _buildFallbackPrint(),
      );
    }
    return _buildFallbackPrint();
  }

  Widget _buildFallbackPrint() {
    return Container(
      decoration: const BoxDecoration(
        gradient: LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [
            Color(0xFF23201D),
            Color(0xFF332D27),
            Color(0xFF1A1816),
          ],
        ),
      ),
      child: Center(
        child: Text(
          'SILVER HALIDE PRINT',
          style: VestigeTokens.archivalMeta.copyWith(
            color: VestigeTokens.parchmentMuted.withValues(alpha: 0.55),
            letterSpacing: 3.0,
          ),
        ),
      ),
    );
  }
}
