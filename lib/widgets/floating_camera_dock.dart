import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:motor/motor.dart';

import '../theme/vestige_tokens.dart';

/// Frameless artisanal mechanical instrument bar floating directly over the
/// warm ivory Xuan paper exhibition book:
///   - Center: Double concentric brushed antique brass Mechanical Shutter Ring
///     with central cinnabar dot & motor 2.0 spring press.
///   - Left: Ultra-restrained engraved hairline colophon (page index / return).
///   - Right: Engraved brass serif trigger 「典藏 · N」 (owned count only).
///   - Gesture: Swiping upward from the bottom lifts open the Obsidian Relic Vault.
class FloatingCameraDock extends StatefulWidget {
  const FloatingCameraDock({
    super.key,
    required this.collectedCount,
    required this.onChronicleTap,
    required this.onShutterTap,
    required this.onVaultTap,
    this.pageController,
    this.totalMemoryPages = 0,
  });

  final int collectedCount;
  final VoidCallback onChronicleTap;
  final VoidCallback onShutterTap;
  final VoidCallback onVaultTap;
  final PageController? pageController;
  final int totalMemoryPages;

  @override
  State<FloatingCameraDock> createState() => _FloatingCameraDockState();
}

class _FloatingCameraDockState extends State<FloatingCameraDock> {
  bool _shutterPressed = false;
  double _currentPage = 0.0;
  double _verticalDragAccum = 0.0;

  @override
  void initState() {
    super.initState();
    widget.pageController?.addListener(_onPageChanged);
  }

  @override
  void didUpdateWidget(covariant FloatingCameraDock oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.pageController != widget.pageController) {
      oldWidget.pageController?.removeListener(_onPageChanged);
      widget.pageController?.addListener(_onPageChanged);
    }
  }

  void _onPageChanged() {
    final c = widget.pageController;
    if (c == null || !c.hasClients) return;
    final p = c.page ?? 0.0;
    if ((p - _currentPage).abs() > 0.05) {
      setState(() => _currentPage = p);
    }
  }

  @override
  void dispose() {
    widget.pageController?.removeListener(_onPageChanged);
    super.dispose();
  }

  void _handleVerticalDragUpdate(DragUpdateDetails details) {
    _verticalDragAccum += details.delta.dy;
  }

  void _handleVerticalDragEnd(DragEndDetails details) {
    final velocity = details.primaryVelocity ?? 0.0;
    if (_verticalDragAccum < -28.0 || velocity < -260.0) {
      HapticFeedback.mediumImpact();
      widget.onVaultTap();
    }
    _verticalDragAccum = 0.0;
  }

  @override
  Widget build(BuildContext context) {
    final bottomInset = MediaQuery.paddingOf(context).bottom;
    final total = widget.totalMemoryPages;
    final activeIdx = total == 0 ? 0 : _currentPage.round().clamp(0, total - 1);
    final pageCode = total > 0
        ? '${(activeIdx + 1).toString().padLeft(2, '0')} / ${total.toString().padLeft(2, '0')}'
        : '展册';

    return GestureDetector(
      key: const Key('dock_swipe_up_vault_area'),
      behavior: HitTestBehavior.opaque,
      onVerticalDragStart: (_) => _verticalDragAccum = 0.0,
      onVerticalDragUpdate: _handleVerticalDragUpdate,
      onVerticalDragEnd: _handleVerticalDragEnd,
      onVerticalDragCancel: () => _verticalDragAccum = 0.0,
      child: Container(
        decoration: BoxDecoration(
          gradient: LinearGradient(
            begin: Alignment.topCenter,
            end: Alignment.bottomCenter,
            colors: [
              VestigeTokens.xuanPaper.withValues(alpha: 0.0),
              VestigeTokens.xuanPaper.withValues(alpha: 0.86),
              VestigeTokens.xuanPaper.withValues(alpha: 0.98),
            ],
            stops: const [0.0, 0.45, 1.0],
          ),
        ),
        padding: EdgeInsets.fromLTRB(26, 18, 26, bottomInset + 14),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Row(
              crossAxisAlignment: CrossAxisAlignment.center,
              children: [
                // Left: Engraved hairline page colophon (tap to jump to latest)
                Expanded(
                  child: _EngravedColophonTrigger(
                    key: const Key('dock_chronicle_btn'),
                    alignment: CrossAxisAlignment.start,
                    primaryLabel: pageCode,
                    secondaryLabel: '岁印册',
                    accentColor: VestigeTokens.pineInk,
                    onTap: () {
                      HapticFeedback.selectionClick();
                      widget.onChronicleTap();
                    },
                  ),
                ),

                // Center: Sculptural Double-Ring Antique Brass Mechanical Shutter
                Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 14),
                  child: GestureDetector(
                    key: const Key('dock_shutter_btn'),
                    behavior: HitTestBehavior.opaque,
                    onTapDown: (_) {
                      setState(() => _shutterPressed = true);
                      HapticFeedback.lightImpact();
                    },
                    onTapUp: (_) {
                      setState(() => _shutterPressed = false);
                      HapticFeedback.mediumImpact();
                      widget.onShutterTap();
                    },
                    onTapCancel: () => setState(() => _shutterPressed = false),
                    child: SingleMotionBuilder(
                      value: _shutterPressed ? 0.88 : 1.0,
                      motion: VestigeTokens.shutterPress,
                      builder: (context, scale, child) {
                        return Transform.scale(scale: scale, child: child);
                      },
                      child: SizedBox(
                        width: 64,
                        height: 64,
                        child: Stack(
                          alignment: Alignment.center,
                          children: [
                            // Outer machined antique brass optical ring
                            Container(
                              width: 64,
                              height: 64,
                              decoration: BoxDecoration(
                                shape: BoxShape.circle,
                                gradient: const SweepGradient(
                                  colors: [
                                    Color(0xFFD7B574),
                                    Color(0xFF9C7B42),
                                    Color(0xFFE7CC93),
                                    Color(0xFF8B6B36),
                                    Color(0xFFD7B574),
                                  ],
                                ),
                                boxShadow: const [
                                  BoxShadow(
                                    color: Color(0x2A1A1816),
                                    blurRadius: 16,
                                    offset: Offset(0, 7),
                                  ),
                                ],
                              ),
                            ),
                            // Fine recessed paper-ivory optical gap
                            Container(
                              width: 59,
                              height: 59,
                              decoration: const BoxDecoration(
                                shape: BoxShape.circle,
                                color: VestigeTokens.xuanPaper,
                              ),
                            ),
                            // Inner concentric brushed brass bezel
                            Container(
                              width: 52,
                              height: 52,
                              decoration: BoxDecoration(
                                shape: BoxShape.circle,
                                gradient: const LinearGradient(
                                  begin: Alignment.topLeft,
                                  end: Alignment.bottomRight,
                                  colors: [
                                    Color(0xFFE5C88B),
                                    Color(0xFFB89352),
                                    Color(0xFF7D6030),
                                  ],
                                ),
                                border: Border.all(
                                  color: const Color(0x66FFFFFF),
                                  width: 0.6,
                                ),
                              ),
                            ),
                            // Precision knurled obsidian shutter well
                            Container(
                              width: 44,
                              height: 44,
                              decoration: const BoxDecoration(
                                shape: BoxShape.circle,
                                gradient: RadialGradient(
                                  center: Alignment(-0.28, -0.32),
                                  radius: 0.92,
                                  colors: [
                                    Color(0xFF2B2825),
                                    Color(0xFF151312),
                                  ],
                                ),
                              ),
                              child: Center(
                                // Central Leica-inspired cinnabar seal dot
                                child: Container(
                                  width: 8.5,
                                  height: 8.5,
                                  decoration: BoxDecoration(
                                    shape: BoxShape.circle,
                                    color: VestigeTokens.cinnabarSeal,
                                    boxShadow: [
                                      BoxShadow(
                                        color: VestigeTokens.cinnabarSeal
                                            .withValues(alpha: 0.55),
                                        blurRadius: 6,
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
                ),

                // Right: Engraved gold serif trigger 「典藏 · N」 (owned count only)
                Expanded(
                  child: _EngravedColophonTrigger(
                    key: const Key('dock_vault_btn'),
                    alignment: CrossAxisAlignment.end,
                    primaryLabel: '典藏 · ${widget.collectedCount}',
                    secondaryLabel: '上滑启匣',
                    accentColor: VestigeTokens.antiqueBrassDeep,
                    onTap: () {
                      HapticFeedback.selectionClick();
                      widget.onVaultTap();
                    },
                  ),
                ),
              ],
            ),
          ],
        ),
      ),
    );
  }
}

class _EngravedColophonTrigger extends StatefulWidget {
  const _EngravedColophonTrigger({
    super.key,
    required this.alignment,
    required this.primaryLabel,
    required this.secondaryLabel,
    required this.accentColor,
    required this.onTap,
  });

  final CrossAxisAlignment alignment;
  final String primaryLabel;
  final String secondaryLabel;
  final Color accentColor;
  final VoidCallback onTap;

  @override
  State<_EngravedColophonTrigger> createState() =>
      _EngravedColophonTriggerState();
}

class _EngravedColophonTriggerState extends State<_EngravedColophonTrigger> {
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
        value: _pressed ? 0.94 : 1.0,
        motion: VestigeTokens.snappyDetent,
        builder: (context, scale, child) =>
            Transform.scale(scale: scale, child: child),
        child: Padding(
          padding: const EdgeInsets.symmetric(vertical: 8),
          child: Column(
            crossAxisAlignment: widget.alignment,
            mainAxisSize: MainAxisSize.min,
            children: [
              Text(
                widget.primaryLabel,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: VestigeTokens.gallerySealTitle.copyWith(
                  fontSize: 12.5,
                  letterSpacing: 1.8,
                  color: widget.accentColor,
                ),
              ),
              const SizedBox(height: 5),
              Container(
                width: 24,
                height: 0.85,
                color: widget.accentColor.withValues(alpha: 0.42),
              ),
              const SizedBox(height: 4),
              Text(
                widget.secondaryLabel,
                maxLines: 1,
                style: VestigeTokens.microLabel.copyWith(
                  fontSize: 9.5,
                  letterSpacing: 1.6,
                  color: VestigeTokens.stoneMuted,
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
