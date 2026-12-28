import 'dart:convert';

import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:vestige/main.dart';
import 'package:vestige/models/moment_models.dart';
import 'package:vestige/services/api_config_store.dart';
import 'package:vestige/services/cloud_moment_repository.dart';
import 'package:vestige/services/decision_engine.dart';
import 'package:vestige/state/vestige_store.dart';
import 'package:vestige/widgets/normal_mapped_badge.dart';
import 'package:vestige/widgets/tactile_sound_engine.dart';

void _assertAllBadgesAreStrictSquare(WidgetTester tester) {
  final badges = find.byType(NormalMappedBadge);
  expect(badges, findsWidgets);
  for (final element in badges.evaluate()) {
    final renderBox = element.renderObject as RenderBox?;
    expect(renderBox, isNotNull);
    final size = renderBox!.size;
    expect(
      size.width,
      greaterThan(0),
      reason: 'PBR badge width must be positive',
    );
    expect(
      (size.width - size.height).abs(),
      lessThan(0.5),
      reason:
          'PBR badge must maintain strict 1:1 circular aspect ratio, got ${size.width}x${size.height}',
    );
  }
}

void _assertNoLegacyBrandOrTotalExposed() {
  expect(find.textContaining('岁印'), findsNothing);
  expect(find.textContaining('VESTIGE'), findsNothing);
  expect(find.textContaining('/ 100'), findsNothing);
  expect(find.textContaining('/100'), findsNothing);
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  setUpAll(() {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(
      const MethodChannel('dev.fluttercommunity.plus/sensors/accelerometer'),
      (call) async => null,
    );
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(
      const MethodChannel('dev.fluttercommunity.plus/sensors/method'),
      (call) async => null,
    );
  });

  group('100 Life Experiences Cloud Manifest & Decision Engine', () {
    test(
      'loads 100 curated life experiences, evaluates first-time milestones, patina growth, and cloud hot-sync',
      () async {
        final repo = CloudMomentRepository();
        final store = VestigeStore(
          repository: repo,
          enableAutoCloudSync: false,
          decisionModel: const LocalSemanticDecisionModel(
            simulatedLatency: Duration.zero,
          ),
        );
        await store.bootstrap();

        expect(
          store.apiConfig.decisionsEndpoint,
          contains('.a.run.app/api/v1/decisions'),
        );
        expect(
          store.apiConfig.remoteManifestUrl,
          contains('.a.run.app/api/v1/moments'),
        );
        expect(store.manifest?.moments.length, 100);
        expect(store.entries.length, 3);
        expect(store.collectedCount, 2);

        // Mundane errand should NOT trigger any seal
        final mundane = await store.submitMemory(
          caption: '今天去楼下拿了一个快递，顺便把垃圾扔了。',
        );
        expect(mundane.triggered, isFalse);
        expect(store.collectedCount, 2);

        // Core user examples: 第一次学会走路 / 第一次坐飞机 / 第一次坐高铁 / 第一次吃雪糕 / 第一次到故宫
        final steps = await store.submitMemory(
          caption: '小家伙今天松开扶手，第一次学会走路迈出了第一步！',
        );
        expect(steps.triggered, isTrue);
        expect(steps.moment?.id, 'exp_001_first_steps');
        expect(steps.moment?.rarity, RarityTier.prismatic);

        final flight = await store.submitMemory(
          caption: '人生第一次坐飞机，看着机翼外的云层好震撼。',
        );
        expect(flight.triggered, isTrue);
        expect(flight.moment?.id, 'exp_013_first_flight');

        final hsr = await store.submitMemory(
          caption: '第一次坐高铁去远方，复兴号真的又快又稳。',
        );
        expect(hsr.triggered, isTrue);
        expect(hsr.moment?.id, 'exp_014_first_hsr');

        final icecream = await store.submitMemory(
          caption: '夏天第一次吃雪糕，甜筒在嘴里化开了。',
        );
        expect(icecream.triggered, isTrue);
        expect(icecream.moment?.id, 'exp_002_first_icecream');

        final palace = await store.submitMemory(
          caption: '第一次到故宫红墙打卡，六百年的日光好庄严。',
        );
        expect(palace.triggered, isTrue);
        expect(palace.moment?.id, 'exp_027_first_palace');

        // Re-triggering an existing theme upgrades Patina (firstCast -> tempered)
        final repeatSea = await store.submitMemory(
          caption: '又一次站在海边看橘子海日落与金色潮汐。',
          sceneTag: 'sea_sunset',
        );
        expect(repeatSea.triggered, isTrue);
        expect(repeatSea.isPatinaUpgrade, isTrue);
        expect(
          store.findRelicByMomentId('exp_025_golden_hour_sea')?.patina,
          PatinaStage.tempered,
        );

        // Cloud Hot-Sync injects #101 dynamically without restart
        final injected = await store.triggerCloudHotSync();
        expect(injected, isTrue);
        expect(store.manifest?.moments.length, 101);

        final eclipse = await store.submitMemory(
          caption: '亲眼看见罕见日环食金环挂在天穹！',
        );
        expect(eclipse.triggered, isTrue);
        expect(eclipse.moment?.id, 'exp_101_solar_eclipse');

        store.dispose();
      },
    );

    test(
      'GeminiDecision2Model formats official Decisions API v1beta request and parses noul+choice answers',
      () async {
        Map<String, dynamic>? capturedRequest;
        String? capturedHeaderKey;

        final mockClient = MockClient((request) async {
          capturedHeaderKey = request.headers['x-goog-api-key'];
          capturedRequest = jsonDecode(request.body) as Map<String, dynamic>;
          return http.Response(
            jsonEncode({
              'answers': {
                'is_life_moment': {
                  'type': 'noul',
                  'noul': 0.96,
                  'confidence': 0.96,
                },
                'matched_moment': {
                  'type': 'choice',
                  'choice': 'exp_013_first_flight',
                  'confidence': 0.91,
                  'probabilities': {
                    'exp_013_first_flight': 0.91,
                    'zzz_no_match': 0.02,
                  },
                },
              },
            }),
            200,
          );
        });

        final config = ApiConfigStore();
        await config.saveApiKey('AQ.TEST_KEY_NOT_REAL');
        final repo = CloudMomentRepository();
        final manifest = await repo.loadInitialManifest();

        final model = GeminiDecision2Model(
          config: config,
          httpClient: mockClient,
        );
        final res = await model.evaluate(
          caption: '第一次坐飞机起飞！',
          cloudCatalog: manifest.moments,
          collectedIds: const {},
        );

        expect(capturedHeaderKey, 'AQ.TEST_KEY_NOT_REAL');
        expect(capturedRequest?['model'], 'gemini-decision-2');
        final questions =
            capturedRequest?['questions'] as Map<String, dynamic>;
        final criteria = (questions['matched_moment']
            as Map<String, dynamic>)['criteria'] as Map<String, dynamic>;
        expect(criteria.length, 101);
        expect(res.triggered, isTrue);
        expect(res.moment?.id, 'exp_013_first_flight');
        expect(res.confidence, closeTo(0.91, 0.001));
      },
    );
  });

  group('人生相机 · Collector Atelier Desk Redesign (1080x2400 Portrait)', () {
    Future<VestigeStore> createBootstrappedStore(WidgetTester tester) async {
      final store = VestigeStore(
        enableAutoCloudSync: false,
        decisionModel: const LocalSemanticDecisionModel(
          simulatedLatency: Duration.zero,
        ),
      );
      await tester.runAsync(() => store.bootstrap());
      return store;
    }

    void configure1080x2400(WidgetTester tester) {
      tester.view.devicePixelRatio = 3.0;
      tester.view.physicalSize = const Size(1080, 2400);
      addTearDown(tester.view.reset);
    }

    testWidgets(
      'Walnut Atelier Desk renders inlaid brass nameplate, staggered silver-halide print stack, 3 physical 3D objects, strict 1:1 badges, and unified 人生相机 brand',
      (tester) async {
        configure1080x2400(tester);
        final store = await createBootstrappedStore(tester);

        await tester.pumpWidget(VestigeApp(store: store));
        await tester.pump(const Duration(milliseconds: 350));

        // App title & inlaid brass nameplate
        final widgetsApp = tester.widget<WidgetsApp>(find.byType(WidgetsApp));
        expect(widgetsApp.title, '人生相机');
        expect(find.byKey(const Key('atelier_brass_nameplate')), findsOneWidget);
        expect(find.text('人生相机'), findsWidgets);
        expect(find.byKey(const Key('chronicle_page_index')), findsOneWidget);
        expect(find.text('№ 01 / 03'), findsOneWidget);

        // Staggered print stack + 45° Passe-Partout bevel + deckled cotton memo slip & brass paperclip
        expect(find.byKey(const Key('peeking_print_layer_2')), findsOneWidget);
        expect(find.byKey(const Key('peeking_print_layer_3')), findsOneWidget);
        expect(
          find.byKey(const Key('passe_partout_bevel_window')),
          findsOneWidget,
        );
        expect(
          find.byKey(const Key('atelier_deckled_cotton_slip')),
          findsOneWidget,
        );
        expect(find.byKey(const Key('atelier_brass_paperclip')), findsOneWidget);
        expect(find.textContaining('橘子色的潮汐'), findsOneWidget);

        // 3 physical 3D desk objects replace traditional bottom nav bar
        expect(find.byKey(const Key('desk_obj_relic_box')), findsOneWidget);
        expect(find.byKey(const Key('desk_obj_camera')), findsOneWidget);
        expect(find.byKey(const Key('desk_obj_astrolabe')), findsOneWidget);
        expect(find.text('2 枚'), findsOneWidget);
        expect(find.text('徽章匣'), findsOneWidget);
        expect(find.text('星谱'), findsOneWidget);

        _assertAllBadgesAreStrictSquare(tester);
        _assertNoLegacyBrandOrTotalExposed();

        // Horizontal swipe pushes top print aside to reveal second memory print
        await tester.drag(find.byType(PageView), const Offset(-320, 0));
        await tester.pump(const Duration(milliseconds: 450));
        await tester.pump(const Duration(milliseconds: 450));

        expect(find.text('№ 02 / 03'), findsOneWidget);
        expect(find.textContaining('街角咖啡馆变成了孤岛'), findsOneWidget);
        _assertNoLegacyBrandOrTotalExposed();

        // Swiping up on bottom desk objects opens the Museum Specimen Cabinet
        await tester.drag(
          find.byKey(const Key('dock_swipe_up_vault_area')),
          const Offset(0, -140),
        );
        await tester.pump(const Duration(milliseconds: 500));
        await tester.pump(const Duration(milliseconds: 300));
        expect(
          find.byKey(const Key('museum_walnut_cabinet_frame')),
          findsOneWidget,
        );
        expect(find.text('徽章匣'), findsWidgets);

        await tester.pumpWidget(const SizedBox.shrink());
        await tester.pump();
        store.dispose();
      },
    );

    testWidgets(
      'Museum Specimen Cabinet renders walnut frame, riveted brass plaque, strict 1:1 badges, and flips to laser-engraved brushed brass backplate in 3D Loupe',
      (tester) async {
        configure1080x2400(tester);
        final store = await createBootstrappedStore(tester);

        await tester.pumpWidget(VestigeApp(store: store));
        await tester.pump(const Duration(milliseconds: 300));

        // Tap left 3D walnut relic box to open Museum Specimen Cabinet
        await tester.tap(find.byKey(const Key('desk_obj_relic_box')));
        await tester.pump(const Duration(milliseconds: 500));
        await tester.pump(const Duration(milliseconds: 300));

        expect(
          find.byKey(const Key('museum_walnut_cabinet_frame')),
          findsOneWidget,
        );
        expect(find.text('徽章匣'), findsWidgets);
        expect(find.text('2 枚'), findsWidgets);
        expect(find.byKey(const Key('vault_hero_relic')), findsOneWidget);
        expect(
          find.byKey(const Key('vault_recessed_velvet_well')),
          findsOneWidget,
        );
        expect(
          find.byKey(const Key('vault_engraved_brass_plaque')),
          findsOneWidget,
        );
        _assertNoLegacyBrandOrTotalExposed();
        _assertAllBadgesAreStrictSquare(tester);

        // Filter by 鎏金 inside the Museum Specimen Cabinet
        await tester.tap(
          find
              .descendant(
                of: find.byKey(const Key('museum_walnut_cabinet_frame')),
                matching: find.textContaining('鎏金'),
              )
              .first,
        );
        await tester.pump(const Duration(milliseconds: 250));
        expect(
          find.byKey(const Key('vault_card_exp_025_golden_hour_sea')),
          findsOneWidget,
        );

        // Pick up medallion into 3D Loupe & flip 180° to brushed brass backplate
        await tester.tap(find.byKey(const Key('vault_hero_relic')));
        await tester.pump(const Duration(milliseconds: 500));
        await tester.pump(const Duration(milliseconds: 300));
        expect(find.byKey(const Key('loupe_3d_lift_transform')), findsOneWidget);
        expect(find.byKey(const Key('loupe_flip_btn')), findsOneWidget);
        expect(find.text('背面'), findsOneWidget);
        _assertAllBadgesAreStrictSquare(tester);
        _assertNoLegacyBrandOrTotalExposed();

        await tester.tap(find.byKey(const Key('loupe_flip_btn')));
        await tester.pump(const Duration(milliseconds: 500));
        await tester.pump(const Duration(milliseconds: 300));
        expect(find.byKey(const Key('loupe_brass_backplate')), findsOneWidget);
        expect(find.text('正面'), findsOneWidget);
        expect(find.textContaining('人生相机'), findsWidgets);
        _assertNoLegacyBrandOrTotalExposed();

        // Close Loupe (reversible return to velvet well)
        await tester.tap(find.byKey(const Key('loupe_close_btn')));
        await tester.pump(const Duration(milliseconds: 500));
        await tester.pump(const Duration(milliseconds: 300));

        await tester.pumpWidget(const SizedBox.shrink());
        await tester.pump();
        store.dispose();
      },
    );

    testWidgets(
      'Physical Camera Back darkroom develops milestone into Red-Light Developing & Interactive 3D Brass Stamp Ceremony',
      (tester) async {
        configure1080x2400(tester);
        final store = await createBootstrappedStore(tester);

        await tester.pumpWidget(VestigeApp(store: store));
        await tester.pump(const Duration(milliseconds: 300));

        // Tap center 3D vintage rangefinder camera to enter Physical 3D Mechanical Camera Back
        await tester.tap(find.byKey(const Key('desk_obj_camera')));
        await tester.pump(const Duration(milliseconds: 500));
        await tester.pump(const Duration(milliseconds: 300));

        expect(
          find.byKey(const Key('camera_3d_flip_transition')),
          findsOneWidget,
        );
        expect(find.byKey(const Key('camera_back_top_plate')), findsOneWidget);
        expect(find.text('返回'), findsOneWidget);
        expect(find.byKey(const Key('camera_exp_counter')), findsOneWidget);
        expect(find.text('03'), findsOneWidget);
        expect(
          find.byKey(const Key('darkroom_anodized_viewfinder')),
          findsOneWidget,
        );
        // Embedded live camera graceful empty-lens fallback in headless test environment
        expect(
          find.byKey(const Key('viewfinder_empty_lens_fallback')),
          findsOneWidget,
        );
        // Zero built-in sample photo presets remain
        expect(find.text('山巅破晓'), findsNothing);
        expect(find.text('海边日落'), findsNothing);
        expect(find.text('初雪清晨'), findsNothing);
        expect(find.text('初次远行'), findsNothing);
        // Top giant 3D ribbed analog film stock wheel & physical slide toggle
        expect(find.byKey(const Key('darkroom_haptic_film_dial')), findsOneWidget);
        expect(
          find.byKey(const Key('darkroom_slide_toggle')),
          findsOneWidget,
        );
        // Collapsible inlaid brass film box memo window
        expect(find.byKey(const Key('camera_memo_holder')), findsOneWidget);
        // Bottom tri-hardware control deck: mode rocker + oversized crosshair shutter + vertical exposure cylinder wheel
        expect(
          find.byKey(const Key('camera_bottom_control_deck')),
          findsOneWidget,
        );
        expect(find.byKey(const Key('darkroom_mode_rocker')), findsOneWidget);
        expect(find.byKey(const Key('darkroom_develop_btn')), findsOneWidget);
        expect(find.byKey(const Key('darkroom_exposure_wheel')), findsOneWidget);
        _assertNoLegacyBrandOrTotalExposed();

        // Drag top giant 3D horizontal ribbed cylinder wheel to cycle analog film stock
        await tester.drag(
          find.byKey(const Key('darkroom_haptic_film_dial')),
          const Offset(-64, 0),
        );
        await tester.pump(const Duration(milliseconds: 60));
        await tester.pump(const Duration(milliseconds: 200));
        expect(find.byKey(const Key('viewfinder_film_hud')), findsOneWidget);

        // Drag right vertical 3D ribbed exposure cylinder wheel to modulate EV
        await tester.drag(
          find.byKey(const Key('darkroom_exposure_wheel')),
          const Offset(0, -48),
        );
        await tester.pump(const Duration(milliseconds: 60));
        await tester.pump(const Duration(milliseconds: 200));
        expect(find.byKey(const Key('viewfinder_exposure_hud')), findsOneWidget);

        // Open collapsible inlaid brushed-brass film box memo drawer
        await tester.tap(find.byKey(const Key('camera_memo_holder')));
        await tester.pump(const Duration(milliseconds: 50));
        await tester.pump(const Duration(milliseconds: 350));
        expect(find.byKey(const Key('camera_memo_drawer_slip')), findsOneWidget);

        // Tap first-time milestone inspiration tag in expanded cotton memo slip
        await tester.tap(find.text('第一次坐飞机'));
        await tester.pump(const Duration(milliseconds: 150));

        // Press oversized mechanical crosshair shutter release
        await tester.tap(find.byKey(const Key('darkroom_develop_btn')));
        await tester.pump(const Duration(milliseconds: 60));
        await tester.pump(const Duration(milliseconds: 250));

        // Phase 1: Darkroom Red-Light Developing Tray
        expect(find.text('显影中…'), findsOneWidget);
        _assertNoLegacyBrandOrTotalExposed();

        // Advance past 850ms red-light developing to Phase 2: Interactive 3D Brass Stamp Ritual
        await tester.pump(const Duration(milliseconds: 950));
        expect(find.byKey(const Key('ceremony_brass_stamp')), findsOneWidget);
        expect(find.text('轻触落印'), findsOneWidget);

        // Press / tap the floating 3D brass stamp to stamp down & reveal 1:1 medallion
        await tester.tap(find.byKey(const Key('ceremony_brass_stamp')));
        await tester.pump(const Duration(milliseconds: 300));
        await tester.pump(const Duration(milliseconds: 1200));

        expect(find.text('收入画册'), findsOneWidget);
        _assertAllBadgesAreStrictSquare(tester);
        _assertNoLegacyBrandOrTotalExposed();

        // Seal into life album
        await tester.tap(find.byKey(const Key('ceremony_seal_btn')));
        await tester.pump(const Duration(milliseconds: 500));
        expect(store.collectedCount, 3);
        expect(store.entries.length, 4);

        await tester.pumpWidget(const SizedBox.shrink());
        await tester.pump();
        store.dispose();
      },
    );

    testWidgets(
      'Astrolabe Pocket Watch opens Cloud Manifest Sheet, triggers cloud hot-sync, and exposes Decision 2 controls',
      (tester) async {
        configure1080x2400(tester);
        final store = await createBootstrappedStore(tester);

        await tester.pumpWidget(VestigeApp(store: store));
        await tester.pump(const Duration(milliseconds: 300));

        // Tap right 3D brass astrolabe pocket watch
        await tester.tap(find.byKey(const Key('desk_obj_astrolabe')));
        await tester.pump(const Duration(milliseconds: 500));
        await tester.pump(const Duration(milliseconds: 300));

        expect(find.text('星谱'), findsWidgets);
        expect(find.byKey(const Key('cloud_manifest_version')), findsOneWidget);
        expect(find.byKey(const Key('cloud_hot_sync_btn')), findsOneWidget);
        expect(find.byKey(const Key('cloud_api_key_input')), findsOneWidget);
        expect(find.byKey(const Key('cloud_endpoint_input')), findsOneWidget);
        expect(find.byKey(const Key('cloud_test_conn_btn')), findsOneWidget);
        _assertNoLegacyBrandOrTotalExposed();

        // Trigger Cloud Hot Sync
        await tester.tap(find.byKey(const Key('cloud_hot_sync_btn')));
        await tester.pump(const Duration(milliseconds: 600));
        expect(store.manifest?.moments.length, 101);
        expect(find.text('2026.12.v101-delta'), findsOneWidget);

        // Close sheet (reversible pocket watch lid close)
        await tester.tap(find.byKey(const Key('cloud_sheet_close_btn')));
        await tester.pump(const Duration(milliseconds: 500));
        await tester.pump(const Duration(milliseconds: 300));

        await tester.pumpWidget(const SizedBox.shrink());
        await tester.pump();
        store.dispose();
      },
    );
  });

  group('第六轮 · 物理微音效降级安全与轻 3D 材质细节回归测试', () {
    test('TactileSoundEngine degrades gracefully without throwing and respects mute', () async {
      // 1. Throwing backend must be swallowed silently
      final failingEngine = TactileSoundEngine.forTesting(
        backend: (_, _) async => throw StateError('audio hardware unavailable'),
      );
      for (final s in TactileSound.values) {
        expect(() => failingEngine.play(s), returnsNormally);
      }

      // 2. Recording backend verifies dispatch & mute suppression
      final played = <TactileSound>[];
      final recordingEngine = TactileSoundEngine.forTesting(
        backend: (sound, volume) async {
          expect(volume, inInclusiveRange(0.0, 1.0));
          played.add(sound);
        },
      );
      recordingEngine.play(TactileSound.dialTick);
      recordingEngine.play(TactileSound.shutterClack);
      recordingEngine.setMuted(true);
      recordingEngine.play(TactileSound.brassStampThud);
      await Future<void>.delayed(Duration.zero);

      expect(played, [TactileSound.dialTick, TactileSound.shutterClack]);
      expect(TactileSound.values.length, 5);
    });

    testWidgets(
      'renders vintage photo corner mounts, 3D tilt sheen, loupe engraved brass backplate metadata, and dispatches tactile SFX safely across interactions',
      (tester) async {
        tester.view.devicePixelRatio = 3.0;
        tester.view.physicalSize = const Size(1080, 2400);
        addTearDown(tester.view.reset);

        final triggeredSounds = <TactileSound>[];
        TactileSoundEngine.instance.setTestBackend((sound, _) async {
          triggeredSounds.add(sound);
        });
        addTearDown(() => TactileSoundEngine.instance.setTestBackend(null));

        final store = VestigeStore(
          enableAutoCloudSync: false,
          decisionModel: const LocalSemanticDecisionModel(
            simulatedLatency: Duration.zero,
          ),
        );
        await tester.runAsync(() => store.bootstrap());

        await tester.pumpWidget(VestigeApp(store: store));
        await tester.pump(const Duration(milliseconds: 350));

        // Verify vintage museum triangular photo corner mounts & 3D specular sheen layer
        expect(find.byKey(const Key('photo_corner_mounts')), findsOneWidget);
        expect(find.byKey(const Key('print_specular_sheen')), findsOneWidget);

        // Simulate interactive finger press & slight drag on print for 3D tilt + spring rebound
        final printCenter =
            tester.getCenter(find.byKey(const Key('passe_partout_bevel_window')));
        final gesture = await tester.startGesture(printCenter);
        await tester.pump(const Duration(milliseconds: 80));
        await gesture.moveTo(printCenter + const Offset(24, -18));
        await tester.pump(const Duration(milliseconds: 80));
        await gesture.up();
        await tester.pump(const Duration(milliseconds: 220));

        // Swipe page triggers paperFlip SFX
        await tester.drag(find.byType(PageView), const Offset(-320, 0));
        await tester.pump(const Duration(milliseconds: 450));
        await tester.pump(const Duration(milliseconds: 300));
        expect(triggeredSounds, contains(TactileSound.paperFlip));

        // Tap relic box -> velvetLatch SFX -> open Loupe -> flip 180° -> verify engraved rarity/patina/resonance metadata
        await tester.tap(find.byKey(const Key('desk_obj_relic_box')));
        await tester.pump(const Duration(milliseconds: 500));
        await tester.pump(const Duration(milliseconds: 300));
        expect(triggeredSounds, contains(TactileSound.velvetLatch));

        await tester.tap(find.byKey(const Key('vault_hero_relic')));
        await tester.pump(const Duration(milliseconds: 500));
        await tester.pump(const Duration(milliseconds: 300));
        await tester.tap(find.byKey(const Key('loupe_flip_btn')));
        await tester.pump(const Duration(milliseconds: 500));
        await tester.pump(const Duration(milliseconds: 300));

        expect(find.byKey(const Key('loupe_brass_backplate')), findsOneWidget);
        expect(
          find.byKey(const Key('loupe_backplate_rarity_meta')),
          findsOneWidget,
        );
        expect(find.text('人生相机'), findsWidgets);
        _assertNoLegacyBrandOrTotalExposed();

        await tester.pumpWidget(const SizedBox.shrink());
        await tester.pump();
        store.dispose();
      },
    );
  });

  group('第七轮 · 无渐隐 3D 物理转场、内嵌相机取景与极简文案回归测试', () {
    testWidgets(
      'all 4 desk overlays use zero Opacity/AnimatedOpacity fades, support reversible open/close, and keep lens switch & gallery controls safe',
      (tester) async {
        tester.view.devicePixelRatio = 3.0;
        tester.view.physicalSize = const Size(1080, 2400);
        addTearDown(tester.view.reset);

        final store = VestigeStore(
          enableAutoCloudSync: false,
          decisionModel: const LocalSemanticDecisionModel(
            simulatedLatency: Duration.zero,
          ),
        );
        await tester.runAsync(() => store.bootstrap());

        await tester.pumpWidget(VestigeApp(store: store));
        await tester.pump(const Duration(milliseconds: 300));
        expect(find.byType(Opacity), findsNothing);
        expect(find.byType(AnimatedOpacity), findsNothing);

        // 1. Open & reversibly close Relic Cabinet (徽章匣)
        await tester.tap(find.byKey(const Key('desk_obj_relic_box')));
        await tester.pump(const Duration(milliseconds: 120));
        expect(find.byType(Opacity), findsNothing);
        expect(find.byType(AnimatedOpacity), findsNothing);
        await tester.pump(const Duration(milliseconds: 450));
        expect(find.byKey(const Key('relic_cabinet_3d_container')), findsOneWidget);
        await tester.tap(find.byKey(const Key('vault_close_btn')));
        await tester.pump(const Duration(milliseconds: 120));
        expect(find.byType(Opacity), findsNothing);
        await tester.pump(const Duration(milliseconds: 600));

        // 2. Open & reversibly close Astrolabe Pocket Watch (星盘怀表)
        await tester.tap(find.byKey(const Key('desk_obj_astrolabe')));
        await tester.pump(const Duration(milliseconds: 120));
        expect(find.byType(Opacity), findsNothing);
        await tester.pump(const Duration(milliseconds: 450));
        expect(find.byKey(const Key('cloud_sheet_close_btn')), findsOneWidget);
        await tester.tap(find.byKey(const Key('cloud_sheet_close_btn')));
        await tester.pump(const Duration(milliseconds: 120));
        expect(find.byType(Opacity), findsNothing);
        await tester.pump(const Duration(milliseconds: 600));

        // 3. Open Embedded Camera, verify zero Opacity, empty-lens fallback, gallery control & close reversibly
        await tester.tap(find.byKey(const Key('desk_obj_camera')));
        await tester.pump(const Duration(milliseconds: 120));
        expect(find.byType(Opacity), findsNothing);
        expect(find.byType(AnimatedOpacity), findsNothing);
        await tester.pump(const Duration(milliseconds: 450));
        expect(
          find.byKey(const Key('viewfinder_empty_lens_fallback')),
          findsOneWidget,
        );
        expect(
          find.byKey(const Key('viewfinder_empty_gallery_btn')),
          findsOneWidget,
        );
        expect(find.byKey(const Key('darkroom_mode_rocker')), findsOneWidget);
        await tester.tap(find.byKey(const Key('darkroom_close_btn')));
        await tester.pump(const Duration(milliseconds: 120));
        expect(find.byType(Opacity), findsNothing);
        await tester.pump(const Duration(milliseconds: 600));

        _assertNoLegacyBrandOrTotalExposed();

        await tester.pumpWidget(const SizedBox.shrink());
        await tester.pump();
        store.dispose();
      },
    );
  });

  group('核心任务四 · 内嵌实时相机取景框与无硬件优雅降级回归测试', () {
    testWidgets(
      'embeds viewfinder directly, removes hardcoded sample photos, degrades to frosted empty-lens state cleanly, and handles lifecycle + gallery actions safely',
      (tester) async {
        tester.view.devicePixelRatio = 3.0;
        tester.view.physicalSize = const Size(1080, 2400);
        addTearDown(tester.view.reset);

        final store = VestigeStore(
          enableAutoCloudSync: false,
          decisionModel: const LocalSemanticDecisionModel(
            simulatedLatency: Duration.zero,
          ),
        );
        await tester.runAsync(() => store.bootstrap());

        await tester.pumpWidget(VestigeApp(store: store));
        await tester.pump(const Duration(milliseconds: 300));

        // Open 3D Mechanical Camera Back
        await tester.tap(find.byKey(const Key('desk_obj_camera')));
        await tester.pump(const Duration(milliseconds: 500));
        await tester.pump(const Duration(milliseconds: 300));
        await tester.runAsync(
          () => Future<void>.delayed(const Duration(milliseconds: 50)),
        );
        await tester.pump();

        // Viewfinder degrades cleanly to frosted-glass darkroom empty-lens fallback
        expect(
          find.byKey(const Key('darkroom_anodized_viewfinder')),
          findsOneWidget,
        );
        expect(
          find.byKey(const Key('viewfinder_empty_lens_fallback')),
          findsOneWidget,
        );
        expect(find.text('无镜头'), findsOneWidget);
        expect(find.text('暗房空镜待命'), findsNothing);
        expect(
          find.byKey(const Key('viewfinder_empty_gallery_btn')),
          findsOneWidget,
        );
        expect(find.text('相册'), findsWidgets);
        expect(find.text('从相册选图'), findsNothing);

        // No hardcoded _kFilmSamples titles should appear in the camera viewfinder
        expect(find.text('山巅破晓'), findsNothing);
        expect(find.text('海边日落'), findsNothing);
        expect(find.text('初雪清晨'), findsNothing);
        expect(find.text('初次远行'), findsNothing);

        // Tapping gallery CTA, rocker switch, and slide toggle must not crash in test env
        await tester.tap(find.byKey(const Key('viewfinder_empty_gallery_btn')));
        await tester.pump(const Duration(milliseconds: 120));
        await tester.tap(find.byKey(const Key('darkroom_mode_rocker')));
        await tester.pump(const Duration(milliseconds: 120));
        await tester.tap(find.byKey(const Key('darkroom_slide_toggle')));
        await tester.pump(const Duration(milliseconds: 120));

        // Film stock wheel cycles analog emulsion presets (01A -> 02A -> 03A)
        expect(find.textContaining('01A'), findsWidgets);
        await tester.drag(
          find.byKey(const Key('darkroom_haptic_film_dial')),
          const Offset(-64, 0),
        );
        await tester.pump(const Duration(milliseconds: 220));
        expect(find.textContaining('02A'), findsWidgets);
        expect(find.textContaining('鎏金暖卷'), findsWidgets);

        // Simulate app lifecycle pause & resume cleanly
        tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.paused);
        await tester.pump(const Duration(milliseconds: 100));
        tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.resumed);
        await tester.pump(const Duration(milliseconds: 150));
        expect(
          find.byKey(const Key('viewfinder_empty_lens_fallback')),
          findsOneWidget,
        );

        // Close camera back cleanly
        await tester.tap(find.byKey(const Key('darkroom_close_btn')));
        await tester.pump(const Duration(milliseconds: 500));
        await tester.pump(const Duration(milliseconds: 300));

        await tester.pumpWidget(const SizedBox.shrink());
        await tester.pump();
        store.dispose();
      },
    );
  });
}
