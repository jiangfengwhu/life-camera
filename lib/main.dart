import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_shaders/flutter_shaders.dart';
import 'package:motor/motor.dart';

import 'models/moment_models.dart';
import 'screens/awakening_ceremony_overlay.dart';
import 'screens/cloud_manifest_sheet.dart';
import 'screens/darkroom_capture_overlay.dart';
import 'screens/relic_folio_view.dart';
import 'screens/tactile_album_stage.dart';
import 'state/vestige_store.dart';
import 'theme/vestige_tokens.dart';
import 'widgets/atelier_desk_dock.dart';
import 'widgets/tactile_sound_engine.dart';

void main() {
  WidgetsFlutterBinding.ensureInitialized();

  // Edge-to-edge portrait museum experience (iOS & Android)
  unawaited(SystemChrome.setEnabledSystemUIMode(SystemUiMode.edgeToEdge));
  unawaited(
    SystemChrome.setPreferredOrientations([DeviceOrientation.portraitUp]),
  );

  // Precache all 4 native GLSL shaders up front to eliminate first-frame jank.
  unawaited(ShaderBuilder.precacheShader('shaders/album_paper.frag'));
  unawaited(ShaderBuilder.precacheShader('shaders/badge_pbr.frag'));
  unawaited(ShaderBuilder.precacheShader('shaders/atmosphere_veil.frag'));
  unawaited(ShaderBuilder.precacheShader('shaders/rarity_ceremony.frag'));
  unawaited(TactileSoundEngine.instance.preload());

  runApp(const VestigeApp());
}

/// Root bespoke 120Hz Collector's Atelier Desk & Physical Darkroom application
/// for 「人生相机」, built directly on [WidgetsApp].
class VestigeApp extends StatelessWidget {
  const VestigeApp({super.key, this.store});

  final VestigeStore? store;

  @override
  Widget build(BuildContext context) {
    return WidgetsApp(
      title: '人生相机',
      color: VestigeTokens.walnutDeep,
      debugShowCheckedModeBanner: false,
      textStyle: VestigeTokens.poeticCaption,
      builder: (context, child) {
        return DefaultTextStyle(
          style: VestigeTokens.poeticCaption,
          child: child ?? const SizedBox.shrink(),
        );
      },
      onGenerateRoute: (settings) {
        return PageRouteBuilder<void>(
          settings: settings,
          pageBuilder: (_, _, _) => VestigeAlbumShell(store: store),
        );
      },
    );
  }
}

class VestigeAlbumShell extends StatefulWidget {
  const VestigeAlbumShell({super.key, this.store});

  final VestigeStore? store;

  @override
  State<VestigeAlbumShell> createState() => _VestigeAlbumShellState();
}

class _VestigeAlbumShellState extends State<VestigeAlbumShell> {
  late final VestigeStore _store;
  late final bool _ownsStore;
  final PageController _albumPageController = PageController();

  bool _folioOpen = false;
  bool _captureOpen = false;
  bool _isScanning = false;
  bool _cloudSheetOpen = false;

  DecisionResult? _ceremonyResult;
  DecisionResult? _renderedCeremonyResult;
  LifeMemoryEntry? _renderedCeremonyEntry;

  CollectedRelic? _inspectingRelic;
  CollectedRelic? _renderedRelic;

  String? _quietWhisperToast;
  String? _renderedToast;
  Timer? _toastTimer;

  @override
  void initState() {
    super.initState();
    _ownsStore = widget.store == null;
    _store = widget.store ?? VestigeStore();
    _store.addListener(_onStoreChanged);
    unawaited(_store.bootstrap());
  }

  void _onStoreChanged() {
    if (mounted) setState(() {});
  }

  @override
  void dispose() {
    _toastTimer?.cancel();
    _albumPageController.dispose();
    _store.removeListener(_onStoreChanged);
    if (_ownsStore) {
      _store.dispose();
    }
    super.dispose();
  }

  void _showWhisperToast(String message) {
    _toastTimer?.cancel();
    setState(() {
      _quietWhisperToast = message;
      _renderedToast = message;
    });
    _toastTimer = Timer(const Duration(milliseconds: 2400), () {
      if (mounted) setState(() => _quietWhisperToast = null);
    });
  }

  void _openLoupe(CollectedRelic relic) {
    setState(() {
      _inspectingRelic = relic;
      _renderedRelic = relic;
    });
  }

  void _scrollToNewestPage() {
    if (_albumPageController.hasClients) {
      _albumPageController.animateToPage(
        0,
        duration: const Duration(milliseconds: 440),
        curve: Curves.easeOutCubic,
      );
    }
  }

  Future<void> _handleDevelopMemory({
    required String caption,
    String? photoAsset,
    Uint8List? photoBytes,
    required String sceneTag,
    required String locationLabel,
  }) async {
    setState(() => _isScanning = true);
    final result = await _store.submitMemory(
      caption: caption,
      photoAsset: photoAsset,
      photoBytes: photoBytes,
      sceneTag: sceneTag,
      locationLabel: locationLabel,
    );
    if (!mounted) return;

    setState(() {
      _isScanning = false;
      _captureOpen = false;
    });

    if (result.triggered && result.moment != null) {
      final entry = _store.entries.isNotEmpty ? _store.entries.first : null;
      setState(() {
        _ceremonyResult = result;
        _renderedCeremonyResult = result;
        _renderedCeremonyEntry = entry;
      });
    } else {
      setState(() => _folioOpen = false);
      _scrollToNewestPage();
      _showWhisperToast('已存入画册');
    }
  }

  @override
  Widget build(BuildContext context) {
    final hasOverlayOpen = _folioOpen ||
        _captureOpen ||
        _ceremonyResult != null ||
        _inspectingRelic != null ||
        _cloudSheetOpen;

    final hasEclipseDelta = _store.manifest?.moments
            .any((m) => m.id == 'exp_101_solar_eclipse') ??
        false;

    final isCloudLive =
        _store.apiConfig.hasApiKey || _store.cloudStatusBanner != null;

    const overlayStyle = SystemUiOverlayStyle(
      statusBarColor: Color(0x00000000),
      statusBarIconBrightness: Brightness.light,
      statusBarBrightness: Brightness.dark,
      systemNavigationBarColor: Color(0x00000000),
      systemNavigationBarIconBrightness: Brightness.light,
    );

    return AnnotatedRegion<SystemUiOverlayStyle>(
      value: overlayStyle,
      child: ColoredBox(
        color: VestigeTokens.walnutDeep,
        child: Stack(
          fit: StackFit.expand,
          children: [
            // Layer 0: 「人生相机」 Collector's Walnut Atelier Desk & Tactile Print Stack
            TactileAlbumStage(
              store: _store,
              pageController: _albumPageController,
              onInspectRelic: _openLoupe,
              onOpenCloudInspector: () =>
                  setState(() => _cloudSheetOpen = true),
            ),

            // Layer 1: 3 Physically-Rendered 3D Desk Objects (Relic Box / Camera / Astrolabe)
            if (!hasOverlayOpen)
              Align(
                alignment: Alignment.bottomCenter,
                child: AtelierDeskDock(
                  collectedCount: _store.collectedCount,
                  isCloudLive: isCloudLive,
                  onVaultTap: () => setState(() => _folioOpen = true),
                  onCameraTap: () => setState(() => _captureOpen = true),
                  onAstrolabeTap: () => setState(() => _cloudSheetOpen = true),
                ),
              ),

            // Layer 2: Physical Slide-Down Archival Pill Toast (zero Opacity fade)
            Positioned(
              top: MediaQuery.paddingOf(context).top + 64,
              left: 28,
              right: 28,
              child: IgnorePointer(
                child: ClipRect(
                  child: SingleMotionBuilder(
                    value: _quietWhisperToast != null ? 1.0 : 0.0,
                    motion: VestigeTokens.snappyDetent,
                    builder: (context, progress, _) {
                      final p = progress.clamp(0.0, 1.0);
                      if (p <= 0.01 || _renderedToast == null) {
                        return const SizedBox.shrink();
                      }
                      return Transform.translate(
                        offset: Offset(0, (1.0 - p) * -48.0),
                        child: Center(
                          child: Container(
                            padding: const EdgeInsets.symmetric(
                              horizontal: 16,
                              vertical: 9,
                            ),
                            decoration: BoxDecoration(
                              color: const Color(0xEB151519),
                              borderRadius: BorderRadius.circular(24),
                              border: Border.all(
                                color: VestigeTokens.hairlineGold,
                                width: 0.85,
                              ),
                            ),
                            child: Text(
                              _renderedToast!,
                              style: VestigeTokens.darkMicroLabel.copyWith(
                                fontSize: 11,
                                letterSpacing: 1.6,
                                color: VestigeTokens.ivoryText,
                              ),
                            ),
                          ),
                        ),
                      );
                    },
                  ),
                ),
              ),
            ),

            // Layer 3: 「徽章匣」 — Brass clasp unlatch -> 3D walnut lid hinge open -> velvet tray lift (reversible, zero Opacity)
            SingleMotionBuilder(
              value: _folioOpen ? 1.0 : 0.0,
              motion: VestigeTokens.silkSettle,
              builder: (context, progress, _) {
                final p = progress.clamp(0.0, 1.0);
                if (p <= 0.005) return const SizedBox.shrink();
                return Positioned.fill(
                  child: IgnorePointer(
                    ignoring: !_folioOpen,
                    child: RelicFolioView(
                      store: _store,
                      openProgress: p,
                      onBackToAlbum: () => setState(() => _folioOpen = false),
                      onInspectRelic: _openLoupe,
                      onOpenCloudInspector: () =>
                          setState(() => _cloudSheetOpen = true),
                    ),
                  ),
                );
              },
            ),

            // Layer 4: 「人生相机」 — Desk rangefinder lifts, scales & flips in 3D space into fullscreen camera back (reversible, zero Opacity)
            SingleMotionBuilder(
              value: _captureOpen ? 1.0 : 0.0,
              motion: VestigeTokens.silkSettle,
              builder: (context, progress, child) {
                final p = progress.clamp(0.0, 1.0);
                if (p <= 0.005) return const SizedBox.shrink();
                final inv = 1.0 - p;
                final scale = 0.34 + p * 0.66;
                final matrix = Matrix4.identity()
                  ..setEntry(3, 2, 0.0014)
                  ..translateByDouble(0.0, inv * 240.0, 0.0, 1.0)
                  ..rotateY(inv * -0.78)
                  ..rotateX(inv * 0.34)
                  ..scaleByDouble(scale, scale, 1.0, 1.0);

                return Positioned.fill(
                  child: IgnorePointer(
                    ignoring: !_captureOpen,
                    child: Transform(
                      key: const Key('camera_3d_flip_transition'),
                      alignment: Alignment.center,
                      transform: matrix,
                      child: child,
                    ),
                  ),
                );
              },
              child: DarkroomCaptureOverlay(
                isScanning: _isScanning,
                hasApiKey: _store.apiConfig.hasApiKey,
                hasEclipseDelta: hasEclipseDelta,
                capturedCount: _store.entries.length,
                onCancel: () => setState(() => _captureOpen = false),
                onOpenApiConfig: () => setState(() => _cloudSheetOpen = true),
                onDevelop: _handleDevelopMemory,
              ),
            ),

            // Layer 5: 「红光显影与亲手落印仪式」 — Dual mechanical shutter curtain + darkroom tray immersion (reversible, zero Opacity)
            SingleMotionBuilder(
              value: _ceremonyResult != null ? 1.0 : 0.0,
              motion: VestigeTokens.silkSettle,
              builder: (context, progress, _) {
                final p = progress.clamp(0.0, 1.0);
                if (p <= 0.005 || _renderedCeremonyResult == null) {
                  return const SizedBox.shrink();
                }
                return Positioned.fill(
                  child: IgnorePointer(
                    ignoring: _ceremonyResult == null,
                    child: AwakeningCeremonyOverlay(
                      result: _renderedCeremonyResult!,
                      patina: _store
                              .findRelicByMomentId(
                                _renderedCeremonyResult!.moment?.id,
                              )
                              ?.patina ??
                          PatinaStage.firstCast,
                      memoryEntry: _renderedCeremonyEntry,
                      openProgress: p,
                      onSealIntoFolio: () {
                        setState(() {
                          _ceremonyResult = null;
                          _folioOpen = false;
                        });
                        _scrollToNewestPage();
                      },
                    ),
                  ),
                );
              },
            ),

            // Layer 6: 「3D 赏析镜」 — Medallion physically lifts from velvet well & returns on close (reversible, zero Opacity)
            SingleMotionBuilder(
              value: _inspectingRelic != null ? 1.0 : 0.0,
              motion: VestigeTokens.silkSettle,
              builder: (context, progress, _) {
                final p = progress.clamp(0.0, 1.0);
                if (p <= 0.005 || _renderedRelic == null) {
                  return const SizedBox.shrink();
                }
                return Positioned.fill(
                  child: IgnorePointer(
                    ignoring: _inspectingRelic == null,
                    child: RelicLoupeOverlay(
                      relic: _renderedRelic!,
                      memories: _store.memoriesForRelic(_renderedRelic!),
                      openProgress: p,
                      onClose: () => setState(() => _inspectingRelic = null),
                    ),
                  ),
                );
              },
            ),

            // Layer 7: 「星盘怀表」 — Crown press + left-hinge 3D brass lid swing + damped astrolabe dial (reversible, zero Opacity)
            SingleMotionBuilder(
              value: _cloudSheetOpen ? 1.0 : 0.0,
              motion: VestigeTokens.silkSettle,
              builder: (context, progress, _) {
                final p = progress.clamp(0.0, 1.0);
                if (p <= 0.005) return const SizedBox.shrink();
                return Positioned.fill(
                  child: IgnorePointer(
                    ignoring: !_cloudSheetOpen,
                    child: CloudManifestSheet(
                      store: _store,
                      openProgress: p,
                      onClose: () => setState(() => _cloudSheetOpen = false),
                    ),
                  ),
                );
              },
            ),
          ],
        ),
      ),
    );
  }
}
