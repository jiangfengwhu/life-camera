import 'dart:async';
import 'dart:math' as math;

import 'package:flutter/foundation.dart';
import 'package:flutter/widgets.dart';
import 'package:motor/motor.dart';
import 'package:sensors_plus/sensors_plus.dart';

import '../models/moment_models.dart';
import '../services/tactile_feedback_service.dart';
import '../state/vestige_store.dart';
import '../theme/vestige_tokens.dart';
import '../widgets/album_paper_surface.dart';
import '../widgets/normal_mapped_badge.dart';
import '../widgets/photo_mount_frame.dart';

/// Full-Screen Immersive Tactile Photo Album Stage ("拟物手工相册").
///
/// - ZERO header, ZERO title bar, ZERO bottom navigation bar.
/// - Opens directly into the user's treasured memories: 1 memory per full screen.
/// - Vertical scroll turns heavyweight cotton rag album pages with 3D physical
///   depth, raking window light, paper cast shadows, and subtle tactile haptics.
/// - Device tilt (gyroscope/accelerometer via `motor` 2.0 spring smoothing)
///   simultaneously illuminates the cotton paper fibers, silver-halide emulsion
///   sheen, and the embossed GLSL Normal-Mapped collectible seal.
class TactileAlbumStage extends StatefulWidget {
  const TactileAlbumStage({
    super.key,
    required this.store,
    required this.pageController,
    required this.onInspectRelic,
  });

  final VestigeStore store;
  final PageController pageController;
  final ValueChanged<CollectedRelic> onInspectRelic;

  @override
  State<TactileAlbumStage> createState() => _TactileAlbumStageState();
}

class _TactileAlbumStageState extends State<TactileAlbumStage>
    with SingleTickerProviderStateMixin {
  late final MotionController<Offset> _tiltController;
  StreamSubscription<AccelerometerEvent>? _sensorSub;
  double _currentPage = 0.0;
  int _lastHapticPage = 0;

  @override
  void initState() {
    super.initState();
    _tiltController = MotionController<Offset>(
      motion: VestigeTokens.tactileTilt,
      vsync: this,
      converter: MotionConverter.offset,
      initialValue: Offset.zero,
    );

    widget.pageController.addListener(_onPageScroll);
    _bindMobileSensors();
  }

  void _onPageScroll() {
    if (!widget.pageController.hasClients) return;
    final p = widget.pageController.page ?? 0.0;
    final rounded = p.round();
    if (rounded != _lastHapticPage) {
      _lastHapticPage = rounded;
      TactileFeedbackService.instance.playPageTurn();
    }
    setState(() => _currentPage = p);
  }

  void _bindMobileSensors() {
    if (defaultTargetPlatform != TargetPlatform.iOS &&
        defaultTargetPlatform != TargetPlatform.android) {
      return;
    }
    try {
      _sensorSub = accelerometerEventStream().listen(
        (event) {
          if (!mounted) return;
          final tx = (event.x / 6.5).clamp(-1.0, 1.0);
          final ty = ((event.y - 4.0) / 6.5).clamp(-1.0, 1.0);
          _tiltController.animateTo(Offset(tx, ty));
        },
        onError: (_) {},
      );
    } catch (_) {
      // Safe no-op on emulators without physical sensors
    }
  }

  @override
  void dispose() {
    _sensorSub?.cancel();
    widget.pageController.removeListener(_onPageScroll);
    _tiltController.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final entries = widget.store.entries;
    if (entries.isEmpty) {
      return const ColoredBox(color: VestigeTokens.cottonPaper);
    }

    return AnimatedBuilder(
      animation: _tiltController,
      builder: (context, _) {
        final tilt = _tiltController.value;

        return Stack(
          fit: StackFit.expand,
          children: [
            // Full-screen 1-memory-per-page vertical skeuomorphic album
            PageView.builder(
              controller: widget.pageController,
              scrollDirection: Axis.vertical,
              physics: const BouncingScrollPhysics(
                parent: PageScrollPhysics(),
              ),
              itemCount: entries.length,
              itemBuilder: (context, index) {
                final entry = entries[index];
                final relic =
                    widget.store.findRelicByMomentId(entry.triggeredMomentId);
                final pageDelta = (_currentPage - index).clamp(-1.0, 1.0);

                return _AlbumSpreadPage(
                  entry: entry,
                  relic: relic,
                  pageIndex: index,
                  pageDelta: pageDelta,
                  deviceTilt: tilt,
                  onInspectRelic: relic != null
                      ? () => widget.onInspectRelic(relic)
                      : null,
                );
              },
            ),

            // Ultra-subtle physical paper-cut thickness ticks along far-right edge
            if (entries.length > 1)
              Positioned(
                right: 7,
                top: 0,
                bottom: 0,
                child: IgnorePointer(
                  child: Center(
                    child: Column(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        for (int i = 0; i < entries.length; i++)
                          _PageEdgeNotch(
                            active: (i - _currentPage).abs() < 0.5,
                          ),
                      ],
                    ),
                  ),
                ),
              ),
          ],
        );
      },
    );
  }
}

/// Single full-screen cotton album page with physical 3D page-lift transform,
/// mounted silver-halide photo, debossed GLSL normal-mapped seal, and handwritten ink.
class _AlbumSpreadPage extends StatelessWidget {
  const _AlbumSpreadPage({
    required this.entry,
    required this.relic,
    required this.pageIndex,
    required this.pageDelta,
    required this.deviceTilt,
    this.onInspectRelic,
  });

  final LifeMemoryEntry entry;
  final CollectedRelic? relic;
  final int pageIndex;
  final double pageDelta;
  final Offset deviceTilt;
  final VoidCallback? onInspectRelic;

  static const List<String> _romanMonths = [
    'I',
    'II',
    'III',
    'IV',
    'V',
    'VI',
    'VII',
    'VIII',
    'IX',
    'X',
    'XI',
    'XII',
  ];

  String _formatArchivalDate(DateTime dt) {
    final m = _romanMonths[(dt.month - 1).clamp(0, 11)];
    final d = dt.day.toString().padLeft(2, '0');
    return '${dt.year} · $m · $d';
  }

  @override
  Widget build(BuildContext context) {
    // Organic handmade slight photo paste angle per page (-0.9° .. +1.0°)
    final handmadeAngle =
        ((entry.id.hashCode % 7) - 3) * 0.0052;
    final paperSeed = (entry.id.hashCode.abs() % 97) / 17.0;

    // Combine physical gyroscope tilt with scroll page-turn inclination so light
    // glides smoothly across cotton fibers and metal seal reliefs during swipes!
    final combinedTilt = Offset(
      (deviceTilt.dx + pageDelta * 0.35).clamp(-1.0, 1.0),
      (deviceTilt.dy + pageDelta * 0.65).clamp(-1.0, 1.0),
    );

    // Physical page-turn 3D perspective & depth lift
    final absDelta = pageDelta.abs();
    final scale = 1.0 - absDelta * 0.042;
    final tiltX = pageDelta * 0.095;
    final transform = Matrix4.identity()
      ..setEntry(3, 2, 0.0011)
      ..rotateX(tiltX)
      ..scaleByDouble(scale, scale, 1.0, 1.0);

    return Transform(
      alignment: pageDelta > 0 ? Alignment.topCenter : Alignment.bottomCenter,
      transform: transform,
      child: Stack(
        fit: StackFit.expand,
        children: [
          // Layer 0: Full-bleed GLSL heavyweight cotton rag paper + spine gutter
          AlbumPaperSurface(
            tilt: combinedTilt,
            pageTurn: pageDelta,
            seed: paperSeed,
            sealCenterUv:
                relic != null ? const Offset(0.76, 0.605) : const Offset(-1, -1),
          ),

          // Layer 1: Quiet single-memory archival composition proportioned to screen height
          SafeArea(
            child: LayoutBuilder(
              builder: (context, constraints) {
                final availW = (constraints.maxWidth - 60).clamp(180.0, 520.0);
                final maxPhotoH = (constraints.maxHeight * 0.54).clamp(180.0, 540.0);
                const aspect = 4 / 4.4;
                final photoW = math.min(availW, maxPhotoH * aspect);
                final sealSize = (photoW * 0.30).clamp(74.0, 108.0);

                return Padding(
                  padding: const EdgeInsets.fromLTRB(34, 28, 26, 28),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.center,
                    children: [
                      const Spacer(flex: 2),

                      // Mounted tactile silver-halide photo + optional physically pressed seal
                      SizedBox(
                        width: photoW,
                        child: Stack(
                          clipBehavior: Clip.none,
                          children: [
                            PhotoMountFrame(
                              photoAsset: entry.photoAsset,
                              photoBytes: entry.photoBytes,
                              tilt: combinedTilt,
                              handmadeAngle: handmadeAngle,
                            ),

                            // Real-time GLSL Normal-Mapped Seal pressed physically onto photo/paper corner
                            if (relic != null)
                              Positioned(
                                right: -8,
                                bottom: -sealSize * 0.34,
                                child: NormalMappedBadge(
                                  moment: relic!.moment,
                                  size: sealSize,
                                  patina: relic!.patina,
                                  interactive: true,
                                  enableGyroscope: true,
                                  externalTilt: combinedTilt,
                                  onTap: () {
                                    TactileFeedbackService.instance
                                        .playBadgeTap();
                                    onInspectRelic?.call();
                                  },
                                ),
                              ),
                          ],
                        ),
                      ),

                      SizedBox(height: relic != null ? sealSize * 0.42 : 28),

                      // Constrained archival text block aligned to the mounted photo width
                      // Subtle vertical parallax relative to page-turn tilt enhances physical layering.
                      Transform.translate(
                        offset: Offset(0, pageDelta * 14.0),
                        child: SizedBox(
                          width: photoW,
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              // Archival ink date stamp & place (exhibition ticket header)
                              Row(
                                children: [
                                  Text(
                                    _formatArchivalDate(entry.createdAt),
                                    style: VestigeTokens.albumDateStamp,
                                  ),
                                  const SizedBox(width: 10),
                                  Container(
                                    width: 14,
                                    height: VestigeTokens.hairlineWidth,
                                    color: VestigeTokens.ticketBorderDaylight,
                                  ),
                                  const SizedBox(width: 10),
                                  Expanded(
                                    child: Text(
                                      entry.locationLabel,
                                      style:
                                          VestigeTokens.albumDateStamp.copyWith(
                                        letterSpacing: 1.6,
                                      ),
                                      overflow: TextOverflow.ellipsis,
                                    ),
                                  ),
                                ],
                              ),

                              const SizedBox(height: 14),

                              // Handwritten fountain-pen reflection on cotton paper
                              Text(
                                entry.caption,
                                style: VestigeTokens.albumHandwriting,
                                maxLines: 4,
                                overflow: TextOverflow.ellipsis,
                              ),

                              // Whispered single-line seal title (zero clutter, zero boxes)
                              if (relic != null) ...[
                                const SizedBox(height: 14),
                                _TactileSealCaption(
                                  label:
                                      '${relic!.moment.rarity.shortTag} · ${relic!.moment.title}',
                                  onTap: () {
                                    TactileFeedbackService.instance
                                        .playBadgeTap();
                                    onInspectRelic?.call();
                                  },
                                ),
                              ],
                            ],
                          ),
                        ),
                      ),

                      const Spacer(flex: 3),
                    ],
                  ),
                );
              },
            ),
          ),

          // Dynamic depth shadow cast across incoming/outgoing sheet during swipe
          if (absDelta > 0.01)
            IgnorePointer(
              child: ColoredBox(
                color: Color.fromRGBO(
                  20,
                  15,
                  10,
                  (math.pow(absDelta, 1.35) * 0.24).toDouble(),
                ),
              ),
            ),
        ],
      ),
    );
  }
}

class _TactileSealCaption extends StatefulWidget {
  const _TactileSealCaption({
    required this.label,
    required this.onTap,
  });

  final String label;
  final VoidCallback onTap;

  @override
  State<_TactileSealCaption> createState() => _TactileSealCaptionState();
}

class _TactileSealCaptionState extends State<_TactileSealCaption> {
  bool _pressed = false;

  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onTapDown: (_) => setState(() => _pressed = true),
      onTapUp: (_) {
        setState(() => _pressed = false);
        widget.onTap();
      },
      onTapCancel: () => setState(() => _pressed = false),
      child: SingleMotionBuilder(
        value: _pressed ? 0.96 : 1.0,
        motion: VestigeTokens.tactilePress,
        builder: (context, scale, child) => Transform.scale(
          scale: scale,
          alignment: Alignment.centerLeft,
          child: child,
        ),
        child: Padding(
          padding: const EdgeInsets.symmetric(vertical: 2),
          child: Row(
            mainAxisSize: MainAxisSize.min,
            children: [
              Container(
                width: 16,
                height: VestigeTokens.hairlineWidth,
                color: VestigeTokens.brassEtched.withValues(alpha: 0.6),
              ),
              const SizedBox(width: 10),
              Text(
                widget.label,
                style: VestigeTokens.albumSealNote.copyWith(
                  color: VestigeTokens.brassEtched,
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _PageEdgeNotch extends StatelessWidget {
  const _PageEdgeNotch({required this.active});

  final bool active;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 4),
      child: SingleMotionBuilder(
        value: active ? 1.0 : 0.0,
        motion: VestigeTokens.snappyDetent,
        builder: (context, t, _) {
          final clamped = t.clamp(0.0, 1.0);
          return Container(
            width: 3.5 + clamped * 5.5,
            height: 1.3,
            decoration: BoxDecoration(
              borderRadius: BorderRadius.circular(1),
              color: Color.lerp(
                VestigeTokens.agedUmber.withValues(alpha: 0.25),
                VestigeTokens.fountainInk.withValues(alpha: 0.56),
                clamped,
              ),
            ),
          );
        },
      ),
    );
  }
}
