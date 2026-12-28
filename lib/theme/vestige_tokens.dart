import 'package:flutter/widgets.dart';
import 'package:motor/motor.dart';

/// Bespoke dual-world design system:
/// 1. Kyoto Photography Exhibition Gallery (Warm Ivory Xuan Paper)
/// 2. Leica Obsidian Darkroom & Velvet Relic Vault
abstract final class VestigeTokens {
  // ── 1. Warm Ivory Xuan Paper Gallery (Light Chronicle) ────────────────────
  static const Color xuanPaper = Color(0xFFF7F4EE);
  static const Color galleryCard = Color(0xFFFDFBF7);
  static const Color paperBorder = Color(0xFFE5DEC9);
  static const Color paperRule = Color(0x265C564E);
  static const Color inkDeep = Color(0xFF1A1816);
  static const Color pineInk = Color(0xFF5C564E);
  static const Color stoneMuted = Color(0xFF8A8277);
  static const Color antiqueBrass = Color(0xFFB89352);
  static const Color antiqueBrassDeep = Color(0xFF8D6D36);
  static const Color cinnabarSeal = Color(0xFF9E342A);

  // ── 2. Deep Obsidian Darkroom & Velvet Vault ──────────────────────────────
  static const Color obsidianVoid = Color(0xFF0B0B0D);
  static const Color velvetStage = Color(0xFF141418);
  static const Color frostedLayer = Color(0xE01C1C22);
  static const Color frostedSurface = Color(0xFF1C1C22);
  static const Color shimmerGold = Color(0xFFD4AF6A);
  static const Color hairlineGold = Color(0x38D4AF6A);
  static const Color hairlineLight = Color(0x1CF2EDE4);
  static const Color ivoryText = Color(0xFFF2EDE4);
  static const Color parchmentMuted = Color(0xFFB7B0A4);
  static const Color ashLabel = Color(0xFF7B756D);
  static const Color emeraldLive = Color(0xFF52B788);

  // ── 2b. Collector's Walnut Atelier Desk & Museum Specimen Cabinet ─────────
  static const Color walnutDeep = Color(0xFF1A110C);
  static const Color walnutMid = Color(0xFF2B1C13);
  static const Color walnutWarm = Color(0xFF3E291B);
  static const Color lampAmber = Color(0xFFF6C67A);
  static const Color brassPlaqueLight = Color(0xFFE1C386);
  static const Color brassPlaqueMid = Color(0xFFB9934F);
  static const Color brassPlaqueDark = Color(0xFF755726);
  static const Color museumVelvetGreen = Color(0xFF10201A);
  static const Color museumVelvetDeep = Color(0xFF09120F);
  static const Color leatheretteBlack = Color(0xFF131214);
  static const Color kraftMemoPaper = Color(0xFFF3EAD7);
  static const Color darkroomSafelightRed = Color(0xFFB3261E);

  // ── 3. Rarity Tier Physical Material Glows (consumed by moment_models.dart) ─
  static const Color vellumGlow = Color(0xFFD8D0C2);
  static const Color gildedGlow = Color(0xFFD8B063);
  static const Color obsidianGlow = Color(0xFF66C9BF);
  static const Color prismaticGlow = Color(0xFFB3C4FF);

  // ── 4. Shader Accent RGB Normalized Vectors ───────────────────────────────
  static const List<double> ambientAccentFolio = [0.58, 0.64, 0.72];
  static const List<double> ambientAccentScan = [0.86, 0.71, 0.44];
  static const List<double> ambientAccentDarkroom = [0.76, 0.62, 0.40];

  // ── 5. Motor 2.0 Spring Motion Tokens (120Hz Tactile Physics) ─────────────
  static final Motion tactileTilt = CupertinoMotion.interactive();
  static final Motion snappyDetent = CupertinoMotion.snappy();
  static final Motion silkSettle = CupertinoMotion.smooth();
  static final Motion shutterPress = SpringMotion(
    const SpringDescription(mass: 0.85, stiffness: 460, damping: 24),
  );
  static final Motion stampImpact = SpringMotion(
    const SpringDescription(mass: 1.12, stiffness: 350, damping: 19),
  );
  static final Motion ceremonyFloat = SpringMotion(
    const SpringDescription(mass: 1.0, stiffness: 165, damping: 22),
  );

  // ── 6. Font Families (Bundled Offline OFL Fonts) ──────────────────────────
  static const String fontSerif = 'VestigeSerif';
  static const String fontDisplay = 'VestigeDisplay';
  static const String fontMono = 'VestigeMono';

  static const List<String> _serifFallback = [
    fontDisplay,
    'Songti SC',
    'Noto Serif SC',
    'serif',
  ];

  static const List<String> _displayFallback = [
    fontSerif,
    'Georgia',
    'serif',
  ];

  static const List<String> _monoFallback = [
    fontSerif,
    'Menlo',
    'Courier New',
    'monospace',
  ];

  // ── 7. Light Gallery Typography Scale ─────────────────────────────────────
  static const TextStyle galleryBrand = TextStyle(
    fontFamily: fontSerif,
    fontFamilyFallback: _serifFallback,
    fontSize: 18,
    fontWeight: FontWeight.w500,
    letterSpacing: 3.4,
    height: 1.25,
    color: inkDeep,
    decoration: TextDecoration.none,
  );

  static const TextStyle galleryLatinSub = TextStyle(
    fontFamily: fontDisplay,
    fontFamilyFallback: _displayFallback,
    fontSize: 12,
    fontWeight: FontWeight.w600,
    letterSpacing: 3.2,
    height: 1.2,
    color: antiqueBrassDeep,
    decoration: TextDecoration.none,
  );

  static const TextStyle poeticCaption = TextStyle(
    fontFamily: fontSerif,
    fontFamilyFallback: _serifFallback,
    fontSize: 16.5,
    fontWeight: FontWeight.w400,
    letterSpacing: 1.0,
    height: 1.85,
    color: inkDeep,
    decoration: TextDecoration.none,
  );

  static const TextStyle gallerySealTitle = TextStyle(
    fontFamily: fontSerif,
    fontFamilyFallback: _serifFallback,
    fontSize: 14,
    fontWeight: FontWeight.w500,
    letterSpacing: 1.8,
    height: 1.35,
    color: inkDeep,
    decoration: TextDecoration.none,
  );

  static const TextStyle archivalMeta = TextStyle(
    fontFamily: fontMono,
    fontFamilyFallback: _monoFallback,
    fontSize: 10.5,
    fontWeight: FontWeight.w400,
    letterSpacing: 1.8,
    height: 1.3,
    color: pineInk,
    fontFeatures: [FontFeature.tabularFigures()],
    decoration: TextDecoration.none,
  );

  static const TextStyle microLabel = TextStyle(
    fontFamily: fontSerif,
    fontFamilyFallback: _serifFallback,
    fontSize: 11,
    fontWeight: FontWeight.w400,
    letterSpacing: 1.6,
    height: 1.35,
    color: pineInk,
    decoration: TextDecoration.none,
  );

  // ── 8. Dark Obsidian Darkroom & Vault Typography Scale ────────────────────
  static const TextStyle darkDisplayTitle = TextStyle(
    fontFamily: fontSerif,
    fontFamilyFallback: _serifFallback,
    fontSize: 28,
    fontWeight: FontWeight.w400,
    letterSpacing: 4.0,
    height: 1.3,
    color: ivoryText,
    decoration: TextDecoration.none,
  );

  static const TextStyle darkSectionTitle = TextStyle(
    fontFamily: fontSerif,
    fontFamilyFallback: _serifFallback,
    fontSize: 18,
    fontWeight: FontWeight.w400,
    letterSpacing: 2.2,
    height: 1.35,
    color: ivoryText,
    decoration: TextDecoration.none,
  );

  static const TextStyle darkPoeticBody = TextStyle(
    fontFamily: fontSerif,
    fontFamilyFallback: _serifFallback,
    fontSize: 14.5,
    fontWeight: FontWeight.w400,
    letterSpacing: 0.8,
    height: 1.78,
    color: parchmentMuted,
    decoration: TextDecoration.none,
  );

  static const TextStyle darkArchivalMeta = TextStyle(
    fontFamily: fontMono,
    fontFamilyFallback: _monoFallback,
    fontSize: 10.5,
    fontWeight: FontWeight.w400,
    letterSpacing: 1.8,
    height: 1.3,
    color: ashLabel,
    fontFeatures: [FontFeature.tabularFigures()],
    decoration: TextDecoration.none,
  );

  static const TextStyle darkMicroLabel = TextStyle(
    fontFamily: fontSerif,
    fontFamilyFallback: _serifFallback,
    fontSize: 11,
    fontWeight: FontWeight.w400,
    letterSpacing: 1.5,
    height: 1.35,
    color: parchmentMuted,
    decoration: TextDecoration.none,
  );
}
