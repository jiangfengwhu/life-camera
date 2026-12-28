import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:motor/motor.dart';

import '../theme/vestige_tokens.dart';
import 'mechanical_shutter_button.dart';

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
                    secondaryLabel: '人生册',
                    accentColor: VestigeTokens.pineInk,
                    onTap: () {
                      HapticFeedback.selectionClick();
                      widget.onChronicleTap();
                    },
                  ),
                ),

                // Center: Physically-rendered Machined Knurled Brass Mechanical Shutter
                Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 14),
                  child: MechanicalShutterButton(
                    key: const Key('dock_shutter_btn'),
                    size: 68,
                    isDarkSurface: false,
                    onPressed: widget.onShutterTap,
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
