import 'dart:convert';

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
import 'package:vestige/widgets/mechanical_shutter_button.dart';
import 'package:vestige/widgets/normal_mapped_badge.dart';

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

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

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
        // 100 experiences + 1 zzz_no_match catch-all = 101 choice options
        expect(criteria.length, 101);
        expect(res.triggered, isTrue);
        expect(res.moment?.id, 'exp_013_first_flight');
        expect(res.confidence, closeTo(0.91, 0.001));
      },
    );
  });

  group('Vestige Redesigned UI (1080x2400 Portrait)', () {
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
      'Chronicle renders masthead, horizontal parallax pages, strict 1:1 PBR badge, and never exposes 100 total',
      (tester) async {
        configure1080x2400(tester);
        final store = await createBootstrappedStore(tester);

        await tester.pumpWidget(VestigeApp(store: store));
        await tester.pump(const Duration(milliseconds: 350));

        // Masthead & page index (user memory pages, NOT catalog total)
        expect(find.text('岁印'), findsOneWidget);
        expect(find.text('VESTIGE'), findsOneWidget);
        expect(find.byKey(const Key('chronicle_page_index')), findsOneWidget);
        expect(find.text('云端星谱'), findsOneWidget);
        expect(find.textContaining('橘子色的潮汐'), findsOneWidget);

        // Frameless Sculptural Shutter Bar engraved triggers (NO catalog total)
        expect(find.text('岁印册'), findsOneWidget);
        expect(find.text('典藏 · 2'), findsOneWidget);
        expect(find.byKey(const Key('dock_shutter_btn')), findsOneWidget);
        expect(find.byType(MechanicalShutterButton), findsOneWidget);
        expect(
          find.byKey(const Key('passe_partout_bevel_window')),
          findsOneWidget,
        );

        // Strict 1:1 PBR badge ratio assertion
        _assertAllBadgesAreStrictSquare(tester);

        // Horizontal swipe to second memory page
        await tester.drag(find.byType(PageView), const Offset(-320, 0));
        await tester.pump(const Duration(milliseconds: 450));
        await tester.pump(const Duration(milliseconds: 450));

        expect(find.text('02 / 03'), findsWidgets);
        expect(find.textContaining('街角咖啡馆变成了孤岛'), findsOneWidget);
        expect(find.textContaining('/ 100'), findsNothing);
        expect(find.textContaining('/100'), findsNothing);

        // Upward swipe from bottom sculptural bar lifts open the Relic Vault
        await tester.drag(
          find.byKey(const Key('dock_swipe_up_vault_area')),
          const Offset(0, -140),
        );
        await tester.pump(const Duration(milliseconds: 500));
        await tester.pump(const Duration(milliseconds: 300));
        expect(find.text('无界典藏'), findsOneWidget);

        await tester.pumpWidget(const SizedBox.shrink());
        await tester.pump();
        store.dispose();
      },
    );

    testWidgets(
      'Relic Vault displays Hero Spotlight Pedestal & Velvet Relic Tray without total, enforces 1:1 PBR badges, and opens 3D Loupe',
      (tester) async {
        configure1080x2400(tester);
        final store = await createBootstrappedStore(tester);

        await tester.pumpWidget(VestigeApp(store: store));
        await tester.pump(const Duration(milliseconds: 300));

        // Open Relic Vault from engraved right trigger
        await tester.tap(find.byKey(const Key('dock_vault_btn')));
        await tester.pump(const Duration(milliseconds: 500));
        await tester.pump(const Duration(milliseconds: 300));

        expect(find.text('无界典藏'), findsOneWidget);
        expect(find.text('已唤醒 2 枚岁印'), findsOneWidget);
        expect(find.text('丝绒展盘'), findsOneWidget);
        expect(find.byKey(const Key('vault_hero_relic')), findsOneWidget);
        expect(
          find.byKey(const Key('vault_recessed_velvet_well')),
          findsOneWidget,
        );
        expect(find.textContaining('/ 100'), findsNothing);
        expect(find.textContaining('/100'), findsNothing);

        // Strict 1:1 PBR badge assertion across Hero Pedestal & Velvet Relic Tray
        _assertAllBadgesAreStrictSquare(tester);

        // Filter by 鎏金 via Tokyo Museum hairline index
        await tester.tap(find.text('鎏金').first);
        await tester.pump(const Duration(milliseconds: 250));
        expect(
          find.byKey(const Key('vault_card_exp_025_golden_hour_sea')),
          findsOneWidget,
        );

        // Open 3D Loupe from Hero Spotlight Pedestal and flip to engraved backplate
        await tester.tap(find.byKey(const Key('vault_hero_relic')));
        await tester.pump(const Duration(milliseconds: 350));
        expect(find.byKey(const Key('loupe_flip_btn')), findsOneWidget);
        _assertAllBadgesAreStrictSquare(tester);

        await tester.tap(find.byKey(const Key('loupe_flip_btn')));
        await tester.pump(const Duration(milliseconds: 450));
        expect(find.text('轻触翻回正面赏光'), findsOneWidget);

        // Close Loupe
        await tester.tap(find.byKey(const Key('loupe_close_btn')));
        await tester.pump(const Duration(milliseconds: 300));

        await tester.pumpWidget(const SizedBox.shrink());
        await tester.pump();
        store.dispose();
      },
    );

    testWidgets(
      'Darkroom Capture renders Rangefinder viewfinder & 35mm film strip, develops milestone into Awakening Ceremony',
      (tester) async {
        configure1080x2400(tester);
        final store = await createBootstrappedStore(tester);

        await tester.pumpWidget(VestigeApp(store: store));
        await tester.pump(const Duration(milliseconds: 300));

        // Open Darkroom via sculptural brass mechanical shutter ring
        await tester.tap(find.byKey(const Key('dock_shutter_btn')));
        await tester.pump(const Duration(milliseconds: 350));

        expect(find.text('退出暗房'), findsOneWidget);
        expect(find.text('本地决策引擎'), findsOneWidget);
        expect(find.text('35MM · ISO 400'), findsOneWidget);
        expect(
          find.byKey(const Key('darkroom_anodized_viewfinder')),
          findsOneWidget,
        );
        expect(find.byType(MechanicalShutterButton), findsOneWidget);
        expect(find.text('01A'), findsOneWidget);
        expect(find.text('02A'), findsOneWidget);
        expect(find.text('03A'), findsOneWidget);
        expect(find.text('显影入册'), findsOneWidget);

        // Switch 35mm film strip sample to trigger 8-blade mechanical iris aperture snap
        await tester.tap(find.byKey(const Key('film_strip_02A')));
        await tester.pump(const Duration(milliseconds: 120));
        await tester.pump(const Duration(milliseconds: 220));

        // Tap slash-separated inspiration prompt to populate milestone caption
        await tester.tap(find.text('第一次坐飞机'));
        await tester.pump(const Duration(milliseconds: 150));

        // Submit memory via sculptural brass shutter release
        await tester.tap(find.byKey(const Key('darkroom_develop_btn')));
        await tester.pump(const Duration(milliseconds: 200));
        await tester.pump(const Duration(milliseconds: 1500));

        // Awakening Ceremony should appear with strict 1:1 PBR badge & 「封存入匣」 CTA
        expect(find.text('封存入匣'), findsOneWidget);
        _assertAllBadgesAreStrictSquare(tester);

        // Seal into vault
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
      'Cloud Manifest Sheet displays version, triggers cloud hot-sync, and exposes Decision 2 controls',
      (tester) async {
        configure1080x2400(tester);
        final store = await createBootstrappedStore(tester);

        await tester.pumpWidget(VestigeApp(store: store));
        await tester.pump(const Duration(milliseconds: 300));

        // Open Cloud Manifest Sheet from masthead status capsule
        await tester.tap(find.byKey(const Key('masthead_cloud_btn')));
        await tester.pump(const Duration(milliseconds: 300));

        expect(find.text('云控星谱与引擎'), findsOneWidget);
        expect(find.byKey(const Key('cloud_manifest_version')), findsOneWidget);
        expect(find.byKey(const Key('cloud_hot_sync_btn')), findsOneWidget);
        expect(find.byKey(const Key('cloud_api_key_input')), findsOneWidget);
        expect(find.byKey(const Key('cloud_endpoint_input')), findsOneWidget);
        expect(find.byKey(const Key('cloud_test_conn_btn')), findsOneWidget);

        // Trigger Cloud Hot Sync
        await tester.tap(find.byKey(const Key('cloud_hot_sync_btn')));
        await tester.pump(const Duration(milliseconds: 600));
        expect(store.manifest?.moments.length, 101);
        expect(find.text('2026.12.v101-delta'), findsOneWidget);

        // Close sheet
        await tester.tap(find.byKey(const Key('cloud_sheet_close_btn')));
        await tester.pump(const Duration(milliseconds: 300));

        await tester.pumpWidget(const SizedBox.shrink());
        await tester.pump();
        store.dispose();
      },
    );
  });
}
