import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:vestige/models/moment_models.dart';
import 'package:vestige/screens/awakening_ceremony_overlay.dart';
import 'package:vestige/screens/cloud_manifest_sheet.dart';
import 'package:vestige/screens/darkroom_capture_overlay.dart';
import 'package:vestige/screens/relic_folio_view.dart';
import 'package:vestige/services/decision_engine.dart';
import 'package:vestige/services/tactile_feedback_service.dart';
import 'package:vestige/state/vestige_store.dart';
import 'package:vestige/theme/vestige_tokens.dart';
import 'package:vestige/widgets/ambient_margin_icons.dart';
import 'package:vestige/widgets/rive_interactive_stage.dart';

class _SpyHapticDriver implements TactileHapticDriver {
  final List<String> calls = [];

  @override
  Future<void> selectionClick() async => calls.add('selectionClick');

  @override
  Future<void> lightImpact() async => calls.add('lightImpact');

  @override
  Future<void> mediumImpact() async => calls.add('mediumImpact');

  @override
  Future<void> heavyImpact() async => calls.add('heavyImpact');
}

CloudMomentSpec _sampleMoment({RarityTier rarity = RarityTier.prismatic}) {
  return CloudMomentSpec(
    id: 'exp_test_aurora',
    title: '极光初现',
    subtitle: 'FIRST AURORA',
    rarity: rarity,
    poeticInscription: '夜空垂落翡翠与紫罗兰的丝绒幕布。',
    albedoAsset: 'assets/badges/badge_01_albedo.png',
    normalAsset: 'assets/badges/badge_01_normal.png',
    semanticPrompt: 'First time seeing the aurora',
    keywords: const ['极光'],
    visualCues: const ['aurora'],
  );
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  setUpAll(() {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(
      const MethodChannel('dev.fluttercommunity.plus/sensors/accelerometer'),
      (_) async => null,
    );
  });

  tearDown(TactileFeedbackService.resetInstance);

  group('VestigeTokens Editorial Typography & Spring Tokens', () {
    test('defines offline-safe Chinese & Latin font stacks and tabular mono', () {
      expect(VestigeTokens.displaySerifFallback, contains('Songti SC'));
      expect(VestigeTokens.displaySerifFallback, contains('serif'));
      expect(VestigeTokens.editorialKaiFallback, contains('Kaiti SC'));
      expect(VestigeTokens.humanistSansFallback, contains('sans-serif'));
      expect(VestigeTokens.archivalMonoFallback, contains('monospace'));

      expect(
        VestigeTokens.albumDateStamp.fontFeatures,
        contains(const FontFeature.tabularFigures()),
      );
      expect(
        VestigeTokens.exhibitionOverline.fontFeatures,
        contains(const FontFeature.tabularFigures()),
      );
      expect(
        VestigeTokens.ticketSerial.fontFeatures,
        contains(const FontFeature.tabularFigures()),
      );
      expect(VestigeTokens.hardcoverShadow, isNotEmpty);
      expect(VestigeTokens.foilHaloShadow(VestigeTokens.goldFoil), isNotEmpty);
    });
  });

  group('TactileFeedbackService', () {
    test('dispatches expected haptic and audio cues for core tactile moments', () {
      final haptics = _SpyHapticDriver();
      final audioCalls = <(TactileSoundCue, double, double)>[];
      final service = TactileFeedbackService(
        hapticDriver: haptics,
        audioDriver: CallbackTactileAudioDriver(
          onPlay: (cue, volume, pitch) => audioCalls.add((cue, volume, pitch)),
        ),
      );

      service.playPageTurn();
      service.playBadgeTap();
      service.playShutterPress();
      service.playShutterRelease();
      service.playWaxStampImpact(rarity: RarityTier.prismatic);
      service.playWaxStampImpact(rarity: RarityTier.vellum);

      expect(haptics.calls, [
        'selectionClick',
        'lightImpact',
        'lightImpact',
        'mediumImpact',
        'heavyImpact',
        'heavyImpact',
      ]);

      expect(audioCalls.map((e) => e.$1).toList(), [
        TactileSoundCue.paperPageTurn,
        TactileSoundCue.coinClink,
        TactileSoundCue.shutterClick,
        TactileSoundCue.shutterClick,
        TactileSoundCue.waxStamp,
        TactileSoundCue.glassChime, // Harmonic layer for prismatic rarity
        TactileSoundCue.waxStamp, // Vellum emits waxStamp only
      ]);
    });

    test('respects hapticsEnabled and audioEnabled toggles', () {
      final haptics = _SpyHapticDriver();
      final audioCalls = <TactileSoundCue>[];
      final service = TactileFeedbackService(
        hapticDriver: haptics,
        audioDriver: CallbackTactileAudioDriver(
          onPlay: (cue, _, _) => audioCalls.add(cue),
        ),
        hapticsEnabled: false,
        audioEnabled: false,
      );

      service.playPageTurn();
      service.playBadgeTap();
      service.playWaxStampImpact(rarity: RarityTier.obsidian);

      expect(haptics.calls, isEmpty);
      expect(audioCalls, isEmpty);
    });
  });

  group('Interactive Stage & Screen Micro-Interactions', () {
    testWidgets('RiveInteractiveStage renders all 3 procedural fallback kinds and handles pulse', (tester) async {
      await tester.pumpWidget(
        const Directionality(
          textDirection: TextDirection.ltr,
          child: Column(
            children: [
              RiveInteractiveStage(
                kind: RiveStageKind.shutterIris,
                size: 48,
                isActive: true,
              ),
              RiveInteractiveStage(
                kind: RiveStageKind.resonanceAstrolabe,
                size: 64,
                phase: 1,
                pulseCount: 1,
              ),
              RiveInteractiveStage(
                kind: RiveStageKind.waxStampSeal,
                size: 64,
                isActive: true,
                pulseCount: 1,
              ),
            ],
          ),
        ),
      );
      await tester.pump(const Duration(milliseconds: 120));
      expect(find.byType(RiveInteractiveStage), findsNWidgets(3));

      await tester.pumpWidget(const SizedBox.shrink());
      await tester.pump();
    });

    testWidgets('AmbientMarginIcons wires ribbon, shutter, and cloud star cues', (tester) async {
      final haptics = _SpyHapticDriver();
      final audioCalls = <TactileSoundCue>[];
      TactileFeedbackService.setInstance(
        TactileFeedbackService(
          hapticDriver: haptics,
          audioDriver: CallbackTactileAudioDriver(
            onPlay: (cue, _, _) => audioCalls.add(cue),
          ),
        ),
      );

      var folioOpened = false;
      var captureOpened = false;
      var cloudOpened = false;

      await tester.pumpWidget(
        Directionality(
          textDirection: TextDirection.ltr,
          child: AmbientMarginIcons(
            hasNewCloudPulse: true,
            onOpenFolio: () => folioOpened = true,
            onOpenCapture: () => captureOpened = true,
            onOpenCloudInspector: () => cloudOpened = true,
          ),
        ),
      );
      await tester.pump(const Duration(milliseconds: 100));

      await tester.tap(find.byKey(const Key('ambient_ribbon_bookmark')));
      await tester.pump(const Duration(milliseconds: 100));
      expect(folioOpened, isTrue);

      await tester.tap(find.byKey(const Key('ambient_shutter_button')));
      await tester.pump(const Duration(milliseconds: 100));
      expect(captureOpened, isTrue);

      await tester.tap(find.byKey(const Key('ambient_cloud_star')));
      await tester.pump(const Duration(milliseconds: 100));
      expect(cloudOpened, isTrue);

      expect(
        audioCalls,
        containsAllInOrder([
          TactileSoundCue.silkRibbon,
          TactileSoundCue.shutterClick,
          TactileSoundCue.shutterClick,
          TactileSoundCue.glassChime,
        ]),
      );

      await tester.pumpWidget(const SizedBox.shrink());
      await tester.pump();
    });

    testWidgets('AwakeningCeremonyOverlay transitions from anticipation to wax stamp impact and seal CTA', (tester) async {
      tester.view.physicalSize = const Size(430, 932);
      tester.view.devicePixelRatio = 1.0;
      addTearDown(tester.view.reset);

      final audioCalls = <TactileSoundCue>[];
      TactileFeedbackService.setInstance(
        TactileFeedbackService(
          hapticDriver: _SpyHapticDriver(),
          audioDriver: CallbackTactileAudioDriver(
            onPlay: (cue, _, _) => audioCalls.add(cue),
          ),
        ),
      );

      var sealed = false;
      final moment = _sampleMoment(rarity: RarityTier.prismatic);

      await tester.pumpWidget(
        Directionality(
          textDirection: TextDirection.ltr,
          child: AwakeningCeremonyOverlay(
            result: DecisionResult(
              triggered: true,
              moment: moment,
              confidence: 0.95,
              poeticReason: '在极夜之下第一次仰望绿光。',
            ),
            patina: PatinaStage.firstCast,
            onSealIntoFolio: () => sealed = true,
          ),
        ),
      );

      // Phase 1 anticipation state before impact
      await tester.pump(const Duration(milliseconds: 120));
      expect(find.text('光影凝结 · 铸印中'), findsOneWidget);

      // Advance past 36% of prismatic 2850ms (~1026ms) to trigger wax stamp impact
      await tester.pump(const Duration(milliseconds: 1200));
      await tester.pump(const Duration(milliseconds: 800));

      expect(find.text('极光初现'), findsOneWidget);
      expect(
        audioCalls,
        containsAll([TactileSoundCue.waxStamp, TactileSoundCue.glassChime]),
      );

      await tester.tap(find.byKey(const Key('ceremony_seal_cta')));
      await tester.pump(const Duration(milliseconds: 100));
      expect(sealed, isTrue);

      await tester.pumpWidget(const SizedBox.shrink());
      await tester.pump();
    });

    testWidgets('DarkroomCaptureOverlay renders exhibition plate tag and triggers shutter cue on develop', (tester) async {
      final audioCalls = <TactileSoundCue>[];
      TactileFeedbackService.setInstance(
        TactileFeedbackService(
          hapticDriver: _SpyHapticDriver(),
          audioDriver: CallbackTactileAudioDriver(
            onPlay: (cue, _, _) => audioCalls.add(cue),
          ),
        ),
      );

      var developedCaption = '';
      await tester.pumpWidget(
        Directionality(
          textDirection: TextDirection.ltr,
          child: MediaQuery(
            data: const MediaQueryData(size: Size(430, 932)),
            child: DarkroomCaptureOverlay(
              isScanning: false,
              hasApiKey: false,
              hasEclipseDelta: false,
              onCancel: () {},
              onOpenApiConfig: () {},
              onDevelop: ({
                required String caption,
                String? photoAsset,
                photoBytes,
                required String sceneTag,
              }) async {
                developedCaption = caption;
              },
            ),
          ),
        ),
      );
      await tester.pump(const Duration(milliseconds: 200));

      expect(find.text('35MM · MOUNTAIN_DAWN'), findsOneWidget);

      await tester.ensureVisible(find.byKey(const Key('darkroom_develop_cta')));
      await tester.pump(const Duration(milliseconds: 100));
      await tester.tap(find.byKey(const Key('darkroom_develop_cta')));
      await tester.pump(const Duration(milliseconds: 150));

      expect(developedCaption, isNotEmpty);
      expect(audioCalls, contains(TactileSoundCue.shutterClick));

      await tester.pumpWidget(const SizedBox.shrink());
      await tester.pump();
    });

    testWidgets('RelicLoupeOverlay flips to archival backplate with coinClink cue', (tester) async {
      tester.view.physicalSize = const Size(430, 932);
      tester.view.devicePixelRatio = 1.0;
      addTearDown(tester.view.reset);

      final audioCalls = <TactileSoundCue>[];
      TactileFeedbackService.setInstance(
        TactileFeedbackService(
          hapticDriver: _SpyHapticDriver(),
          audioDriver: CallbackTactileAudioDriver(
            onPlay: (cue, _, _) => audioCalls.add(cue),
          ),
        ),
      );

      final moment = _sampleMoment(rarity: RarityTier.gilded);
      final relic = CollectedRelic(
        moment: moment,
        firstAwakenedAt: DateTime(2025, 4, 18),
        memoryIds: const ['m1'],
        lastReason: '初遇极光',
      );

      await tester.pumpWidget(
        Directionality(
          textDirection: TextDirection.ltr,
          child: MediaQuery(
            data: const MediaQueryData(size: Size(430, 932)),
            child: RelicLoupeOverlay(
              relic: relic,
              memories: [
                LifeMemoryEntry(
                  id: 'm1',
                  caption: '雪夜抬头时，天幕忽然亮起一道翠绿弧光。',
                  createdAt: DateTime(2025, 4, 18),
                  locationLabel: '特罗姆瑟',
                ),
              ],
              onClose: () {},
            ),
          ),
        ),
      );
      await tester.pump(const Duration(milliseconds: 300));

      await tester.tap(find.byKey(const Key('loupe_flip_button')));
      for (int i = 0; i < 20; i++) {
        await tester.pump(const Duration(milliseconds: 30));
      }

      expect(find.text('ARCHIVE · 铭 刻 档 案'), findsOneWidget);
      expect(audioCalls, contains(TactileSoundCue.coinClink));

      await tester.pumpWidget(const SizedBox.shrink());
      await tester.pump();
    });

    testWidgets('CloudManifestSheet opens with spring glide and switches tabs', (tester) async {
      final store = VestigeStore(
        enableAutoCloudSync: false,
        decisionModel: const LocalSemanticDecisionModel(
          simulatedLatency: Duration.zero,
        ),
      );
      await tester.runAsync(() => store.bootstrap());

      await tester.pumpWidget(
        Directionality(
          textDirection: TextDirection.ltr,
          child: MediaQuery(
            data: const MediaQueryData(size: Size(430, 932)),
            child: CloudManifestSheet(
              store: store,
              onClose: () {},
            ),
          ),
        ),
      );
      await tester.pump(const Duration(milliseconds: 300));

      expect(find.text('模型与云控配置'), findsOneWidget);
      await tester.tap(find.textContaining('云控星谱'));
      await tester.pump(const Duration(milliseconds: 200));
      expect(find.textContaining('检索'), findsOneWidget);

      await tester.pumpWidget(const SizedBox.shrink());
      await tester.pump();
      store.dispose();
    });
  });
}
