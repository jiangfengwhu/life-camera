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
import 'widgets/floating_camera_dock.dart';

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

  runApp(const VestigeApp());
}

/// Root bespoke 120Hz artbook & darkroom application built directly on [WidgetsApp].
class VestigeApp extends StatelessWidget {
  const VestigeApp({super.key, this.store});

  final VestigeStore? store;

  @override
  Widget build(BuildContext context) {
    return WidgetsApp(
      title: '岁印 · VESTIGE',
      color: VestigeTokens.xuanPaper,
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
      setState(() => _ceremonyResult = result);
    } else {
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
        color: VestigeTokens.xuanPaper,
        child: Stack(
          fit: StackFit.expand,
          children: [
            // Layer 0: 「岁印册 · Chronicle」 Kyoto Exhibition Artbook
            TactileAlbumStage(
              store: _store,
              pageController: _albumPageController,
              onInspectRelic: (r) => setState(() => _inspectingRelic = r),
              onOpenCloudInspector: () =>
                  setState(() => _cloudSheetOpen = true),
            ),

            // Layer 1: Frameless Sculptural Brass Mechanical Shutter Bar
            if (!isDarkSurface)
              Align(
                alignment: Alignment.bottomCenter,
                child: FloatingCameraDock(
                  collectedCount: _store.collectedCount,
                  pageController: _albumPageController,
                  totalMemoryPages: _store.entries.length,
                  onChronicleTap: _scrollToNewestPage,
                  onShutterTap: () => setState(() => _captureOpen = true),
                  onVaultTap: () => setState(() => _folioOpen = true),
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

            // Layer 3: 「无界典藏匣 · Relic Vault」 with motor 2.0 spring motion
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

            // Layer 4: 「暗房显影 · Darkroom Capture」
            if (_captureOpen)
              Positioned.fill(
                child: DarkroomCaptureOverlay(
                  isScanning: _isScanning,
                  hasApiKey: _store.apiConfig.hasApiKey,
                  hasEclipseDelta: hasEclipseDelta,
                  onCancel: () => setState(() => _captureOpen = false),
                  onOpenApiConfig: () => setState(() => _cloudSheetOpen = true),
                  onDevelop: _handleDevelopMemory,
                ).animate().fadeIn(duration: 240.ms),
              ),

            // Layer 5: 「岁印唤醒仪式 · Awakening Ceremony」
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

            // Layer 6: 「3D 赏析镜 · Relic Loupe」
            if (_inspectingRelic != null)
              Positioned.fill(
                child: RelicLoupeOverlay(
                  relic: _inspectingRelic!,
                  memories: _store.memoriesForRelic(_inspectingRelic!),
                  onClose: () => setState(() => _inspectingRelic = null),
                ).animate().fadeIn(duration: 220.ms),
              ),

            // Layer 7: 「云控星谱与引擎面板 · Cloud Manifest Sheet」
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
