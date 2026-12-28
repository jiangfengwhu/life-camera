import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:motor/motor.dart';

import '../theme/vestige_tokens.dart';
import 'tactile_sound_engine.dart';

/// Bottom physical objects resting directly on the Collector's Walnut Desk.
///
/// Replaces traditional app navigation bars with 3 physically-rendered 3D
/// top-down studio objects (`assets/objects/`):
/// - Left: Walnut & Brass-Clasp Relic Box (`relic_box_walnut.png`) with mini
///   engraved brass badge count (`已藏 X 枚`, never exposing total); tap or swipe
///   up to open the Museum Specimen Cabinet.
/// - Center: Vintage Brass Rangefinder 「人生相机」 (`camera_rangefinder_top.png`);
///   tap to enter the Physical Camera Back darkroom.
/// - Right: Brass Astrolabe Pocket Watch (`astrolabe_watch_brass.png`) with
///   soft breathing live indicator; tap to open Cloud Manifest & Engine sheet.
class AtelierDeskDock extends StatefulWidget {
  const AtelierDeskDock({
    super.key,
    required this.collectedCount,
    required this.isCloudLive,
    required this.onVaultTap,
    required this.onCameraTap,
    required this.onAstrolabeTap,
  });

  final int collectedCount;
  final bool isCloudLive;
  final VoidCallback onVaultTap;
  final VoidCallback onCameraTap;
  final VoidCallback onAstrolabeTap;

  @override
  State<AtelierDeskDock> createState() => _AtelierDeskDockState();
}

class _AtelierDeskDockState extends State<AtelierDeskDock> {
  double _verticalDragTotal = 0.0;

  @override
  Widget build(BuildContext context) {
    final bottomInset = MediaQuery.paddingOf(context).bottom;

    return GestureDetector(
      key: const Key('dock_swipe_up_vault_area'),
      behavior: HitTestBehavior.translucent,
      onVerticalDragStart: (_) => _verticalDragTotal = 0.0,
      onVerticalDragUpdate: (details) {
        _verticalDragTotal += details.primaryDelta ?? 0.0;
      },
      onVerticalDragEnd: (details) {
        final v = details.primaryVelocity ?? 0.0;
        if (v < -120 || _verticalDragTotal < -36.0) {
          HapticFeedback.mediumImpact();
          TactileSoundEngine.instance.play(TactileSound.velvetLatch);
          widget.onVaultTap();
        }
        _verticalDragTotal = 0.0;
      },
      child: Container(
        decoration: const BoxDecoration(
          gradient: LinearGradient(
            begin: Alignment.topCenter,
            end: Alignment.bottomCenter,
            colors: [
              Color(0x001A110C),
              Color(0x9A160E0A),
              Color(0xE8120B08),
            ],
            stops: [0.0, 0.42, 1.0],
          ),
        ),
        padding: EdgeInsets.fromLTRB(16, 10, 16, bottomInset + 10),
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.end,
          children: [
            // Left Object: 3D Walnut & Brass-Clasp Life Badge Box
            Expanded(
              child: _TactileDeskObject(
                key: const Key('desk_obj_relic_box'),
                assetPath: 'assets/objects/relic_box_walnut.png',
                label: '徽章匣',
                objectWidth: 94,
                objectHeight: 86,
                badgeAlignment: const Alignment(0.0, -0.08),
                overlayBadge: Container(
                  padding: const EdgeInsets.symmetric(
                    horizontal: 6,
                    vertical: 2,
                  ),
                  decoration: BoxDecoration(
                    borderRadius: BorderRadius.circular(2.5),
                    gradient: const LinearGradient(
                      begin: Alignment.topLeft,
                      end: Alignment.bottomRight,
                      colors: [
                        VestigeTokens.brassPlaqueLight,
                        VestigeTokens.brassPlaqueMid,
                      ],
                    ),
                    boxShadow: const [
                      BoxShadow(
                        color: Color(0x88080503),
                        blurRadius: 3,
                        offset: Offset(0, 1),
                      ),
                    ],
                  ),
                  child: Text(
                    '已藏 ${widget.collectedCount} 枚',
                    key: const Key('desk_relic_count_plaque'),
                    style: VestigeTokens.microLabel.copyWith(
                      fontSize: 8.5,
                      fontWeight: FontWeight.w600,
                      letterSpacing: 0.6,
                      color: VestigeTokens.walnutDeep,
                    ),
                  ),
                ),
                onTap: widget.onVaultTap,
              ),
            ),

            // Center Object: 3D Vintage Brass Rangefinder 「人生相机」
            Expanded(
              flex: 2,
              child: _TactileDeskObject(
                key: const Key('desk_obj_camera'),
                assetPath: 'assets/objects/camera_rangefinder_top.png',
                label: '人生相机',
                objectWidth: 132,
                objectHeight: 106,
                isPrimary: true,
                onTap: widget.onCameraTap,
              ),
            ),

            // Right Object: 3D Brass Astrolabe Pocket Watch
            Expanded(
              child: _TactileDeskObject(
                key: const Key('desk_obj_astrolabe'),
                assetPath: 'assets/objects/astrolabe_watch_brass.png',
                label: '星谱',
                objectWidth: 88,
                objectHeight: 88,
                overlayBadge: _AstrolabePulseGem(isLive: widget.isCloudLive),
                badgeAlignment: const Alignment(0.58, -0.58),
                onTap: widget.onAstrolabeTap,
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _TactileDeskObject extends StatefulWidget {
  const _TactileDeskObject({
    super.key,
    required this.assetPath,
    required this.label,
    required this.objectWidth,
    required this.objectHeight,
    required this.onTap,
    this.isPrimary = false,
    this.overlayBadge,
    this.badgeAlignment = Alignment.center,
  });

  final String assetPath;
  final String label;
  final double objectWidth;
  final double objectHeight;
  final VoidCallback onTap;
  final bool isPrimary;
  final Widget? overlayBadge;
  final Alignment badgeAlignment;

  @override
  State<_TactileDeskObject> createState() => _TactileDeskObjectState();
}

class _TactileDeskObjectState extends State<_TactileDeskObject> {
  bool _pressed = false;

  void _onDown(TapDownDetails _) {
    setState(() => _pressed = true);
    HapticFeedback.lightImpact();
    TactileSoundEngine.instance.play(TactileSound.velvetLatch);
  }

  void _onUp(TapUpDetails _) {
    setState(() => _pressed = false);
    HapticFeedback.mediumImpact();
    widget.onTap();
  }

  void _onCancel() {
    if (_pressed) setState(() => _pressed = false);
  }

  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onTapDown: _onDown,
      onTapUp: _onUp,
      onTapCancel: _onCancel,
      child: SingleMotionBuilder(
        value: _pressed ? 1.0 : 0.0,
        motion: VestigeTokens.shutterPress,
        builder: (context, press, _) {
          final p = press.clamp(0.0, 1.15);
          // Physical Z-axis depression onto the walnut tabletop:
          // slight scale-down + downward sink + tightening, darkening contact shadow
          final scale = 1.0 - p * 0.088;
          final sinkY = p * 4.5;
          final shadowSpread = (1.0 - p * 0.56).clamp(0.32, 1.0);
          final contactAlpha = (0.48 + p * 0.44).clamp(0.45, 0.94);

          return Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              Transform.translate(
                offset: Offset(0, sinkY),
                child: Transform.scale(
                  scale: scale,
                  child: SizedBox(
                    width: widget.objectWidth,
                    height: widget.objectHeight,
                    child: Stack(
                      alignment: Alignment.center,
                      clipBehavior: Clip.none,
                      children: [
                        // Grounded ambient cast shadow pulling inward on press
                        Transform.translate(
                          offset: Offset(
                            4.5 * shadowSpread,
                            6.5 * shadowSpread,
                          ),
                          child: Container(
                            width: widget.objectWidth * (0.78 - p * 0.06),
                            height: widget.objectHeight * (0.64 - p * 0.06),
                            decoration: BoxDecoration(
                              borderRadius: BorderRadius.circular(24),
                              boxShadow: [
                                BoxShadow(
                                  color: const Color(0xCC060302),
                                  blurRadius: 17 * shadowSpread,
                                  spreadRadius: 1.5 * shadowSpread,
                                ),
                                if (widget.isPrimary)
                                  BoxShadow(
                                    color: VestigeTokens.lampAmber
                                        .withValues(alpha: 0.14 * shadowSpread),
                                    blurRadius: 22 * shadowSpread,
                                  ),
                              ],
                            ),
                          ),
                        ),
                        // Tightening, darkening physical tabletop contact shadow directly under object
                        Transform.translate(
                          offset: Offset(0.5, 3.2 - p * 1.4),
                          child: Container(
                            width: widget.objectWidth * (0.70 - p * 0.05),
                            height: widget.objectHeight * (0.52 - p * 0.04),
                            decoration: BoxDecoration(
                              borderRadius: BorderRadius.circular(22),
                              boxShadow: [
                                BoxShadow(
                                  color: const Color(0xFF040201)
                                      .withValues(alpha: contactAlpha),
                                  blurRadius: (8.5 - p * 4.8).clamp(2.5, 9.0),
                                  spreadRadius: (0.2 + p * 1.4),
                                ),
                              ],
                            ),
                          ),
                        ),
                        // 3D Physically Rendered Object PNG
                        Image.asset(
                          widget.assetPath,
                          width: widget.objectWidth,
                          height: widget.objectHeight,
                          fit: BoxFit.contain,
                          filterQuality: FilterQuality.high,
                        ),
                        if (widget.overlayBadge != null)
                          Align(
                            alignment: widget.badgeAlignment,
                            child: widget.overlayBadge!,
                          ),
                      ],
                    ),
                  ),
                ),
              ),
              const SizedBox(height: 5),
              // Restrained engraved antique-gold label directly on walnut surface
              Text(
                widget.label,
                style: VestigeTokens.darkMicroLabel.copyWith(
                  fontSize: widget.isPrimary ? 11.5 : 10.5,
                  letterSpacing: widget.isPrimary ? 2.6 : 2.0,
                  color: widget.isPrimary
                      ? VestigeTokens.brassPlaqueLight
                      : VestigeTokens.shimmerGold.withValues(alpha: 0.82),
                  shadows: const [
                    Shadow(
                      color: Color(0xCC070402),
                      offset: Offset(0, 1),
                      blurRadius: 2,
                    ),
                  ],
                ),
              ),
            ],
          );
        },
      ),
    );
  }
}

class _AstrolabePulseGem extends StatefulWidget {
  const _AstrolabePulseGem({required this.isLive});

  final bool isLive;

  @override
  State<_AstrolabePulseGem> createState() => _AstrolabePulseGemState();
}

class _AstrolabePulseGemState extends State<_AstrolabePulseGem>
    with SingleTickerProviderStateMixin {
  late final AnimationController _ctrl;

  @override
  void initState() {
    super.initState();
    _ctrl = AnimationController(
      vsync: this,
      duration: const Duration(milliseconds: 2200),
    )..repeat(reverse: true);
  }

  @override
  void dispose() {
    _ctrl.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final c = widget.isLive
        ? VestigeTokens.emeraldLive
        : VestigeTokens.lampAmber;
    return AnimatedBuilder(
      animation: _ctrl,
      builder: (context, _) {
        final t = Curves.easeInOutSine.transform(_ctrl.value);
        return Container(
          width: 7.5,
          height: 7.5,
          decoration: BoxDecoration(
            shape: BoxShape.circle,
            color: c.withValues(alpha: 0.78 + t * 0.22),
            boxShadow: [
              BoxShadow(
                color: c.withValues(alpha: 0.35 + t * 0.45),
                blurRadius: 5 + t * 5,
                spreadRadius: 0.6 + t * 0.8,
              ),
            ],
          ),
        );
      },
    );
  }
}
