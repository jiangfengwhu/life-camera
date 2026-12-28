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
import 'widgets/ambient_margin_icons.dart';

void main() {
  WidgetsFlutterBinding.ensureInitialized();

  // Edge-to-edge full-screen immersive portrait mobile experience (iOS & Android)
  unawaited(SystemChrome.setEnabledSystemUIMode(SystemUiMode.edgeToEdge));
  unawaited(
    SystemChrome.setPreferredOrientations([DeviceOrientation.portraitUp]),
  );

  // Precache all 4 native GLSL shaders up front to eliminate first-frame jank.
  unawaited(ShaderBuilder.precacheShader('shaders/album_paper.frag'));
  unawaited(ShaderBuilder.precacheShader('shaders/badge_pbr.frag'));
  unawaited(ShaderBuilder.precacheShader('shaders/atmosphere_veil.frag'));
  unawaited(ShaderBuilder.precacheShader('shaders/rarity_ceremony.frag'));

  runApp(const VestigeApp());
}

/// Root bespoke 120Hz interactive mobile canvas built directly on [WidgetsApp].
/// Zero MaterialApp, zero Scaffold, zero Header, zero Navigation Bar.
class VestigeApp extends StatelessWidget {
  const VestigeApp({super.key, this.store});

  final VestigeStore? store;

  @override
  Widget build(BuildContext context) {
    return WidgetsApp(
      title: '岁印 · VESTIGE',
      color: VestigeTokens.cottonPaper,
      debugShowCheckedModeBanner: false,
      textStyle: VestigeTokens.albumHandwriting,
      builder: (context, child) {
        return DefaultTextStyle(
          style: VestigeTokens.albumHandwriting,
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
    _toastTimer = Timer(const Duration(milliseconds: 3000), () {
      if (mounted) setState(() => _quietWhisperToast = null);
    });
  }

  void _scrollToNewestPage() {
    if (_albumPageController.hasClients) {
      _albumPageController.animateToPage(
        0,
        duration: const Duration(milliseconds: 480),
        curve: Curves.easeOutCubic,
      );
    }
  }

  Future<void> _handleDevelopMemory({
    required String caption,
    String? photoAsset,
    Uint8List? photoBytes,
    required String sceneTag,
  }) async {
    setState(() => _isScanning = true);
    final result = await _store.submitMemory(
      caption: caption,
      photoAsset: photoAsset,
      photoBytes: photoBytes,
      sceneTag: sceneTag,
    );
    if (!mounted) return;

    setState(() {
      _isScanning = false;
      _captureOpen = false;
    });

    if (result.triggered && result.moment != null) {
      setState(() => _ceremonyResult = result);
    } else {
      // Quietly binds the new memory onto page 0 of the cotton album — zero failure tone!
      setState(() => _folioOpen = false);
      _scrollToNewestPage();
      _showWhisperToast('已装订入册 · 寻常光阴亦值得珍藏');
    }
  }

  @override
  Widget build(BuildContext context) {
    final isDarkSurface = _folioOpen ||
        _captureOpen ||
        _ceremonyResult != null ||
        _inspectingRelic != null ||
        _cloudSheetOpen;

    final hasEclipseDelta = _store.manifest?.moments
            .any((m) => m.id == 'exp_101_solar_eclipse') ??
        false;

    final overlayStyle = isDarkSurface
        ? const SystemUiOverlayStyle(
            statusBarColor: Color(0x00000000),
            statusBarIconBrightness: Brightness.light,
            statusBarBrightness: Brightness.dark,
            systemNavigationBarColor: Color(0x00000000),
            systemNavigationBarIconBrightness: Brightness.light,
          )
        : const SystemUiOverlayStyle(
            statusBarColor: Color(0x00000000),
            statusBarIconBrightness: Brightness.dark,
            statusBarBrightness: Brightness.light,
            systemNavigationBarColor: Color(0x00000000),
            systemNavigationBarIconBrightness: Brightness.dark,
          );

    return AnnotatedRegion<SystemUiOverlayStyle>(
      value: overlayStyle,
      child: ColoredBox(
        color: VestigeTokens.cottonPaper,
        child: Stack(
          fit: StackFit.expand,
          children: [
            // Layer 0: Full-Screen Skeuomorphic Tactile Cotton Album (opens directly to memory!)
            TactileAlbumStage(
              store: _store,
              pageController: _albumPageController,
              onInspectRelic: (r) => setState(() => _inspectingRelic = r),
            ),

            // Layer 1: Whisper-quiet physical micro-icons tucked into album margins (NO header, NO nav bar!)
            if (!isDarkSurface)
              AmbientMarginIcons(
                hasNewCloudPulse: hasEclipseDelta || _store.apiConfig.hasApiKey,
                onOpenFolio: () => setState(() => _folioOpen = true),
                onOpenCapture: () => setState(() => _captureOpen = true),
                onOpenCloudInspector: () =>
                    setState(() => _cloudSheetOpen = true),
              ),

            // Layer 2: Quiet archival ink whisper toast for un-triggered everyday prints
            if (_quietWhisperToast != null)
              Positioned(
                top: 64,
                left: 36,
                right: 36,
                child: IgnorePointer(
                  child: Center(
                    child: Container(
                      padding: const EdgeInsets.symmetric(
                        horizontal: 16,
                        vertical: 9,
                      ),
                      decoration: BoxDecoration(
                        color: const Color(0xE8241E19),
                        borderRadius: BorderRadius.circular(24),
                        border: Border.all(
                          color: VestigeTokens.hairlineBrass,
                          width: 0.75,
                        ),
                      ),
                      child: Text(
                        _quietWhisperToast!,
                        style: VestigeTokens.microMono.copyWith(
                          fontSize: 10.5,
                          letterSpacing: 1.8,
                          color: VestigeTokens.archivalPaper,
                        ),
                      ),
                    )
                        .animate()
                        .fadeIn(duration: 320.ms)
                        .slideY(begin: -0.2, end: 0, duration: 320.ms),
                  ),
                ),
              ),

            // Layer 3: Back-Cover Obsidian Velvet Relic Folio unfolding with motor 2.0 spring motion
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
                      offset: Offset(0, (1.0 - progress) * 24.0),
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

            // Layer 4: Obsidian Darkroom Capture & Decision Scanning Overlay
            if (_captureOpen)
              Positioned.fill(
                child: DarkroomCaptureOverlay(
                  isScanning: _isScanning,
                  hasApiKey: _store.apiConfig.hasApiKey,
                  hasEclipseDelta: hasEclipseDelta,
                  onCancel: () => setState(() => _captureOpen = false),
                  onOpenApiConfig: () => setState(() => _cloudSheetOpen = true),
                  onDevelop: _handleDevelopMemory,
                ).animate().fadeIn(duration: 260.ms),
              ),

            // Layer 5: 4-Phase GPU + Spring Physics Awakening Ceremony
            if (_ceremonyResult != null)
              Positioned.fill(
                child: AwakeningCeremonyOverlay(
                  result: _ceremonyResult!,
                  patina: _store
                          .findRelicByMomentId(_ceremonyResult!.moment?.id)
                          ?.patina ??
                      PatinaStage.firstCast,
                  onSealIntoFolio: () {
                    setState(() {
                      _ceremonyResult = null;
                      _folioOpen = false;
                    });
                    _scrollToNewestPage();
                  },
                ),
              ),

            // Layer 6: Museum Loupe 3D Inspection & Flip Backplate
            if (_inspectingRelic != null)
              Positioned.fill(
                child: RelicLoupeOverlay(
                  relic: _inspectingRelic!,
                  memories: _store.memoriesForRelic(_inspectingRelic!),
                  onClose: () => setState(() => _inspectingRelic = null),
                ).animate().fadeIn(duration: 240.ms),
              ),

            // Layer 7: Cloud-Config Manifest Inspector & Live Delta Injection
            if (_cloudSheetOpen)
              Positioned.fill(
                child: CloudManifestSheet(
                  store: _store,
                  onClose: () => setState(() => _cloudSheetOpen = false),
                ).animate().fadeIn(duration: 220.ms),
              ),
          ],
        ),
      ),
    );
  }
}
