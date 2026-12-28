import 'dart:typed_data';

import 'package:flutter/gestures.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:vestige/models/moment_models.dart';
import 'package:vestige/theme/vestige_tokens.dart';
import 'package:vestige/widgets/album_paper_surface.dart';
import 'package:vestige/widgets/atmosphere_canvas.dart';
import 'package:vestige/widgets/normal_mapped_badge.dart';
import 'package:vestige/widgets/photo_mount_frame.dart';

CloudMomentSpec _sampleMoment({
  RarityTier rarity = RarityTier.prismatic,
  String albedoAsset = 'assets/badges/nonexistent_albedo.png',
  String normalAsset = 'assets/badges/nonexistent_normal.png',
}) {
  return CloudMomentSpec(
    id: 'test_${rarity.name}',
    title: '测试印记',
    subtitle: 'Test Relic',
    rarity: rarity,
    poeticInscription: '光影落在纸页与金属之间。',
    albedoAsset: albedoAsset,
    normalAsset: normalAsset,
    semanticPrompt: 'test prompt',
    keywords: const ['test'],
    visualCues: const ['light'],
  );
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  group('AlbumPaperSurface', () {
    testWidgets(
      'renders archival paper surface and updates cleanly with tilt, pageTurn, and sealCenterUv',
      (tester) async {
        await tester.pumpWidget(
          const Directionality(
            textDirection: TextDirection.ltr,
            child: SizedBox(
              width: 390,
              height: 844,
              child: AlbumPaperSurface(
                tilt: Offset(0.25, -0.15),
                pageTurn: 0.12,
                seed: 4.2,
                sealCenterUv: Offset(0.76, 0.605),
              ),
            ),
          ),
        );
        await tester.pump(const Duration(milliseconds: 50));

        expect(find.byType(AlbumPaperSurface), findsOneWidget);
        expect(find.byType(CustomPaint), findsAtLeastNWidgets(1));

        // Re-pump with updated tilt and without seal
        await tester.pumpWidget(
          const Directionality(
            textDirection: TextDirection.ltr,
            child: SizedBox(
              width: 390,
              height: 844,
              child: AlbumPaperSurface(
                tilt: Offset(-0.4, 0.35),
                pageTurn: -0.25,
                seed: 9.7,
              ),
            ),
          ),
        );
        await tester.pump(const Duration(milliseconds: 50));

        expect(tester.takeException(), isNull);
      },
    );
  });

  group('AtmosphereCanvas', () {
    testWidgets(
      'renders ambient and scanning darkroom states and handles short accentRgb safely',
      (tester) async {
        await tester.pumpWidget(
          const Directionality(
            textDirection: TextDirection.ltr,
            child: SizedBox(
              width: 390,
              height: 844,
              child: AtmosphereCanvas(
                accentRgb: VestigeTokens.ambientAccentFolio,
                isScanning: false,
              ),
            ),
          ),
        );
        await tester.pump(const Duration(milliseconds: 100));
        expect(find.byType(AtmosphereCanvas), findsOneWidget);

        // Transition into scanning state with warm accent
        await tester.pumpWidget(
          const Directionality(
            textDirection: TextDirection.ltr,
            child: SizedBox(
              width: 390,
              height: 844,
              child: AtmosphereCanvas(
                accentRgb: VestigeTokens.ambientAccentScan,
                isScanning: true,
              ),
            ),
          ),
        );
        await tester.pump(const Duration(milliseconds: 200));

        // Guard against malformed short accent list
        await tester.pumpWidget(
          const Directionality(
            textDirection: TextDirection.ltr,
            child: SizedBox(
              width: 390,
              height: 844,
              child: AtmosphereCanvas(
                accentRgb: [0.5],
                isScanning: false,
              ),
            ),
          ),
        );
        await tester.pump(const Duration(milliseconds: 50));

        // Dispose cleanly without lingering ticker leaks
        await tester.pumpWidget(const SizedBox.shrink());
        await tester.pump();
        expect(tester.takeException(), isNull);
      },
    );
  });

  group('NormalMappedBadge', () {
    testWidgets(
      'renders across all rarity tiers and patina stages with pointer tilt, tap, and sensor fallback',
      (tester) async {
        var tapped = false;

        for (final rarity in RarityTier.values) {
          final moment = _sampleMoment(rarity: rarity);
          await tester.pumpWidget(
            Directionality(
              textDirection: TextDirection.ltr,
              child: Center(
                child: NormalMappedBadge(
                  moment: moment,
                  size: 140,
                  patina: PatinaStage.heirloom,
                  interactive: true,
                  enableGyroscope: true,
                  revealFlash: 0.4,
                  onTap: () => tapped = true,
                ),
              ),
            ),
          );
          await tester.pump(const Duration(milliseconds: 80));
          expect(find.byType(NormalMappedBadge), findsOneWidget);
        }

        // Test drag tilt interaction
        final badgeFinder = find.byType(NormalMappedBadge);
        await tester.drag(badgeFinder, const Offset(32, -24));
        await tester.pump(const Duration(milliseconds: 120));

        // Test mouse hover tilt interaction
        final gesture = await tester.createGesture(
          kind: PointerDeviceKind.mouse,
        );
        await gesture.addPointer(location: Offset.zero);
        addTearDown(gesture.removePointer);
        await gesture.moveTo(tester.getCenter(badgeFinder));
        await tester.pump(const Duration(milliseconds: 60));
        await gesture.moveTo(const Offset(5, 5));
        await tester.pump(const Duration(milliseconds: 60));

        // Test tap callback
        await tester.tap(badgeFinder);
        await tester.pump();
        expect(tapped, isTrue);

        // Dispose cleanly
        await tester.pumpWidget(const SizedBox.shrink());
        await tester.pump();
        expect(tester.takeException(), isNull);
      },
    );
  });

  group('PhotoMountFrame', () {
    testWidgets(
      'renders archival mount, corners, and fallback photo cleanly with tilt and handmadeAngle',
      (tester) async {
        await tester.pumpWidget(
          const Directionality(
            textDirection: TextDirection.ltr,
            child: Center(
              child: SizedBox(
                width: 280,
                child: PhotoMountFrame(
                  tilt: Offset(0.3, -0.2),
                  handmadeAngle: -0.015,
                ),
              ),
            ),
          ),
        );
        await tester.pump(const Duration(milliseconds: 50));

        expect(find.byType(PhotoMountFrame), findsOneWidget);
        expect(find.byType(CustomPaint), findsAtLeastNWidgets(1));

        // Verify valid 1x1 transparent PNG bytes render cleanly
        final tinyPng = Uint8List.fromList(const [
          0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
          0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
          0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
          0x08, 0x06, 0x00, 0x00, 0x00, 0x1F, 0x15, 0xC4,
          0x89, 0x00, 0x00, 0x00, 0x0A, 0x49, 0x44, 0x41,
          0x54, 0x78, 0x9C, 0x63, 0x00, 0x01, 0x00, 0x00,
          0x05, 0x00, 0x01, 0x0D, 0x0A, 0x2D, 0xB4, 0x00,
          0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44, 0xAE,
          0x42, 0x60, 0x82,
        ]);

        await tester.pumpWidget(
          Directionality(
            textDirection: TextDirection.ltr,
            child: Center(
              child: SizedBox(
                width: 280,
                child: PhotoMountFrame(
                  photoBytes: tinyPng,
                  tilt: const Offset(-0.25, 0.4),
                  handmadeAngle: 0.012,
                ),
              ),
            ),
          ),
        );
        await tester.pump(const Duration(milliseconds: 50));

        expect(find.byType(Image), findsOneWidget);
        expect(tester.takeException(), isNull);
      },
    );
  });
}
