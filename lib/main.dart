import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_animate/flutter_animate.dart';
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
  LifeMemoryEntry? _ceremonyEntry;
  CollectedRelic? _inspectingRelic;
  String? _quietWhisperToast;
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
    setState(() => _quietWhisperToast = message);
    _toastTimer = Timer(const Duration(milliseconds: 2800), () {
      if (mounted) setState(() => _quietWhisperToast = null);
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
      setState(() {
        _ceremonyResult = result;
        _ceremonyEntry =
            _store.entries.isNotEmpty ? _store.entries.first : null;
      });
    } else {
      setState(() => _folioOpen = false);
      _scrollToNewestPage();
      _showWhisperToast('已印入人生画册 · 寻常光阴亦值得珍藏');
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
              onInspectRelic: (r) => setState(() => _inspectingRelic = r),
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

            // Layer 2: Quiet Archival Ink Whisper Toast
            if (_quietWhisperToast != null)
              Positioned(
                top: MediaQuery.paddingOf(context).top + 68,
                left: 28,
                right: 28,
                child: IgnorePointer(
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
                        _quietWhisperToast!,
                        style: VestigeTokens.darkMicroLabel.copyWith(
                          fontSize: 11,
                          letterSpacing: 1.6,
                          color: VestigeTokens.ivoryText,
                        ),
                      ),
                    )
                        .animate()
                        .fadeIn(duration: 280.ms)
                        .slideY(begin: -0.18, end: 0, duration: 280.ms),
                  ),
                ),
              ),

            // Layer 3: 「人生徽章匣 · Museum Specimen Cabinet」 with motor 2.0 spring motion
            SingleMotionBuilder(
              value: _folioOpen ? 1.0 : 0.0,
              motion: VestigeTokens.silkSettle,
              builder: (context, progress, child) {
                if (progress <= 0.005) return const SizedBox.shrink();
                return IgnorePointer(
                  ignoring: !_folioOpen,
                  child: Opacity(
                    opacity: progress.clamp(0.0, 1.0),
                    child: Transform.translate(
                      offset: Offset(0, (1.0 - progress) * 20.0),
                      child: child,
                    ),
                  ),
                );
              },
              child: RelicFolioView(
                store: _store,
                onBackToAlbum: () => setState(() => _folioOpen = false),
                onInspectRelic: (r) => setState(() => _inspectingRelic = r),
                onOpenCloudInspector: () =>
                    setState(() => _cloudSheetOpen = true),
              ),
            ),

            // Layer 4: 「物理相机机背暗房 · Physical 3D Mechanical Camera Back」
            // 3D perspective push & flip transition inspired by (Not Boring) Camera
            SingleMotionBuilder(
              value: _captureOpen ? 1.0 : 0.0,
              motion: VestigeTokens.silkSettle,
              builder: (context, progress, child) {
                if (progress <= 0.005) return const SizedBox.shrink();
                final p = progress.clamp(0.0, 1.0);
                final inv = 1.0 - p;
                final matrix = Matrix4.identity()
                  ..setEntry(3, 2, 0.0014)
                  ..translateByDouble(0.0, inv * 110.0, 0.0, 1.0)
                  ..rotateY(inv * -0.62)
                  ..rotateX(inv * 0.24)
                  ..scaleByDouble(
                    0.74 + p * 0.26,
                    0.74 + p * 0.26,
                    1.0,
                    1.0,
                  );

                return Positioned.fill(
                  child: IgnorePointer(
                    ignoring: !_captureOpen,
                    child: Opacity(
                      opacity: (p * 1.4).clamp(0.0, 1.0),
                      child: Transform(
                        key: const Key('camera_3d_flip_transition'),
                        alignment: Alignment.center,
                        transform: matrix,
                        child: child,
                      ),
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

            // Layer 5: 「红光显影与亲手落印仪式 · Red-Light Developing & Brass Stamp Ritual」
            if (_ceremonyResult != null)
              Positioned.fill(
                child: AwakeningCeremonyOverlay(
                  result: _ceremonyResult!,
                  patina: _store
                          .findRelicByMomentId(_ceremonyResult!.moment?.id)
                          ?.patina ??
                      PatinaStage.firstCast,
                  memoryEntry: _ceremonyEntry,
                  onSealIntoFolio: () {
                    setState(() {
                      _ceremonyResult = null;
                      _ceremonyEntry = null;
                      _folioOpen = false;
                    });
                    _scrollToNewestPage();
                  },
                ),
              ),

            // Layer 6: 「3D 赏析镜 · Relic Loupe with Brushed Brass Backplate」
            if (_inspectingRelic != null)
              Positioned.fill(
                child: RelicLoupeOverlay(
                  relic: _inspectingRelic!,
                  memories: _store.memoriesForRelic(_inspectingRelic!),
                  onClose: () => setState(() => _inspectingRelic = null),
                ).animate().fadeIn(duration: 220.ms),
              ),

            // Layer 7: 「云端星谱与引擎面板 · Cloud Manifest Sheet」
            if (_cloudSheetOpen)
              Positioned.fill(
                child: CloudManifestSheet(
                  store: _store,
                  onClose: () => setState(() => _cloudSheetOpen = false),
                ).animate().fadeIn(duration: 200.ms),
              ),
          ],
        ),
      ),
    );
  }
}
