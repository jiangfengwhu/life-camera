import 'package:flutter/widgets.dart';
import 'package:motor/motor.dart';

/// Dual-world bespoke visual tokens evoking museum exhibition tickets,
/// foil-stamped hardcover books, vintage celestial maps, and Japanese
/// editorial typography:
/// 1. Daylight Tactile Cotton Album (primary full-screen experience)
/// 2. Obsidian Darkroom & Velvet Relic Box (capture, ceremony & folio)
abstract final class VestigeTokens {
  // ---------------------------------------------------------------------------
  // Offline-safe Editorial Font Family Stacks
  // ---------------------------------------------------------------------------
  // Supports Songti/serif display, Kai/editorial Chinese body, humanist sans
  // utility controls, and archival tabular monospace without requiring bundled
  // external font binaries to compile or run offline.
  static const String displaySerifFamily = 'Georgia';
  static const List<String> displaySerifFallback = [
    'Songti SC',
    'Noto Serif SC',
    'Source Han Serif SC',
    'STSong',
    'Times New Roman',
    'serif',
  ];

  static const String editorialKaiFamily = 'Georgia';
  static const List<String> editorialKaiFallback = [
    'Kaiti SC',
    'STKaiti',
    'LXGW WenKai',
    'Songti SC',
    'Noto Serif SC',
    'STSong',
    'serif',
  ];

  static const String humanistSansFamily = 'SF Pro Text';
  static const List<String> humanistSansFallback = [
    'PingFang SC',
    'Hiragino Sans GB',
    'Noto Sans SC',
    'Helvetica Neue',
    'sans-serif',
  ];

  static const String archivalMonoFamily = 'Menlo';
  static const List<String> archivalMonoFallback = [
    'SF Mono',
    'JetBrains Mono',
    'Courier New',
    'monospace',
  ];

  // ---------------------------------------------------------------------------
  // Daylight Cotton Rag Album Palette
  // ---------------------------------------------------------------------------
  static const Color cottonPaper = Color(0xFFEAE1D2);
  static const Color cottonDeep = Color(0xFFDCD1BE);
  static const Color photoBorderWhite = Color(0xFFFAF6EE);
  static const Color fountainInk = Color(0xFF2B241D);
  static const Color warmInkDeep = Color(0xFF1F1914);
  static const Color sepiaSecondary = Color(0xFF5D5348);
  static const Color agedUmber = Color(0xFF837768);
  static const Color paperRule = Color(0x285D5042);
  static const Color ticketBorderDaylight = Color(0x366B5A47);
  static const Color brassEtched = Color(0xFF8E7246);
  static const Color ribbonBookmark = Color(0xFF7B2F2A);
  static const Color waxSealCrimson = Color(0xFF8B322C);

  // ---------------------------------------------------------------------------
  // Obsidian Darkroom & Collector's Velvet Box Palette
  // ---------------------------------------------------------------------------
  static const Color obsidianVoid = Color(0xFF0B0A09);
  static const Color velvetTray = Color(0xFF141210);
  static const Color darkroomGlass = Color(0xCC171513);
  static const Color archivalPaper = Color(0xFFEFE7D8);
  static const Color softParchment = Color(0xFFC9BFB0);
  static const Color mutedPewter = Color(0xFF8A8175);
  static const Color whisperAsh = Color(0xFF565049);
  static const Color goldFoil = Color(0xFFD9B675);
  static const Color goldFoilMuted = Color(0x66D9B675);
  static const Color celestialIndigo = Color(0xFF2B3440);
  static const Color hairlineBrass = Color(0x2EDABA7E);
  static const Color hairlineLight = Color(0x1AEFE7D8);
  static const Color ticketBorderDark = Color(0x2AE8D9BE);

  /// Standard museum exhibition hairline stroke width.
  static const double hairlineWidth = 0.65;

  // ---------------------------------------------------------------------------
  // Rarity Tier Physical Material Tints
  // ---------------------------------------------------------------------------
  static const Color vellumGlow = Color(0xFFD8CEBE);
  static const Color gildedGlow = Color(0xFFE2BD72);
  static const Color obsidianGlow = Color(0xFF6DD5C9);
  static const Color prismaticGlow = Color(0xFFB5C7FF);

  // Shader accent RGB normalized vectors
  static const List<double> ambientAccentFolio = [0.56, 0.66, 0.72];
  static const List<double> ambientAccentScan = [0.92, 0.75, 0.46];

  // ---------------------------------------------------------------------------
  // Elevation & Tactile Surface Shadows
  // ---------------------------------------------------------------------------
  static const List<BoxShadow> hardcoverShadow = [
    BoxShadow(
      color: Color(0x2E241B12),
      offset: Offset(0, 6),
      blurRadius: 16,
      spreadRadius: -2,
    ),
    BoxShadow(
      color: Color(0x1819120B),
      offset: Offset(0, 2),
      blurRadius: 4,
    ),
  ];

  static const List<BoxShadow> obsidianPlateShadow = [
    BoxShadow(
      color: Color(0x70050403),
      offset: Offset(0, 12),
      blurRadius: 28,
      spreadRadius: -4,
    ),
  ];

  static List<BoxShadow> foilHaloShadow(Color glow) => [
        BoxShadow(
          color: glow.withValues(alpha: 0.22),
          blurRadius: 28,
          spreadRadius: -2,
        ),
        const BoxShadow(
          color: Color(0x55060504),
          offset: Offset(0, 10),
          blurRadius: 22,
        ),
      ];

  // ---------------------------------------------------------------------------
  // Motor 2.0 Spring Motion Tokens (120Hz Mobile Tactile Physics)
  // ---------------------------------------------------------------------------
  static final Motion tactileTilt = CupertinoMotion.interactive();
  static final Motion snappyDetent = CupertinoMotion.snappy();
  static final Motion silkSettle = CupertinoMotion.smooth();

  /// Weighty wax/metal stamp slam with controlled overshoot.
  static final Motion stampImpact = SpringMotion(
    const SpringDescription(mass: 1.15, stiffness: 360, damping: 18),
  );

  /// Velvet constellation pan inertia.
  static final Motion velvetDrift = SpringMotion(
    const SpringDescription(mass: 1.0, stiffness: 120, damping: 20),
  );

  /// Crisp micro-detent for tactile chips, tabs, and shutter presses.
  static final Motion tactilePress = SpringMotion(
    const SpringDescription(mass: 0.85, stiffness: 520, damping: 28),
  );

  /// Smooth, weighted exhibition card & overlay unfold.
  static final Motion editorialReveal = SpringMotion(
    const SpringDescription(mass: 1.05, stiffness: 210, damping: 24),
  );

  /// Majestic high-mass settle for awakening medallion & museum loupe.
  static final Motion ceremonialSettle = SpringMotion(
    const SpringDescription(mass: 1.35, stiffness: 170, damping: 22),
  );

  /// Woven silk ribbon physical resistance & rebound.
  static final Motion ribbonPull = SpringMotion(
    const SpringDescription(mass: 0.9, stiffness: 310, damping: 20),
  );

  /// Bottom sheet & ops drawer spring glide.
  static final Motion sheetGlide = SpringMotion(
    const SpringDescription(mass: 1.0, stiffness: 260, damping: 26),
  );

  // ---------------------------------------------------------------------------
  // Daylight Album Editorial Typography (Warm Cotton Rag Paper)
  // ---------------------------------------------------------------------------
  static const TextStyle albumHandwriting = TextStyle(
    fontFamily: editorialKaiFamily,
    fontFamilyFallback: editorialKaiFallback,
    fontSize: 16.5,
    fontWeight: FontWeight.w400,
    letterSpacing: 1.45,
    height: 1.96,
    color: fountainInk,
    decoration: TextDecoration.none,
  );

  static const TextStyle albumDateStamp = TextStyle(
    fontFamily: archivalMonoFamily,
    fontFamilyFallback: archivalMonoFallback,
    fontSize: 10.0,
    fontWeight: FontWeight.w500,
    letterSpacing: 2.8,
    height: 1.3,
    color: agedUmber,
    fontFeatures: [FontFeature.tabularFigures()],
    decoration: TextDecoration.none,
  );

  static const TextStyle albumSealNote = TextStyle(
    fontFamily: displaySerifFamily,
    fontFamilyFallback: displaySerifFallback,
    fontSize: 11.5,
    fontWeight: FontWeight.w400,
    letterSpacing: 2.4,
    height: 1.5,
    color: sepiaSecondary,
    decoration: TextDecoration.none,
  );

  // ---------------------------------------------------------------------------
  // Darkroom & Velvet Box Editorial Typography
  // ---------------------------------------------------------------------------
  static const TextStyle displaySerif = TextStyle(
    fontFamily: displaySerifFamily,
    fontFamilyFallback: displaySerifFallback,
    fontSize: 28,
    fontWeight: FontWeight.w400,
    letterSpacing: 5.2,
    height: 1.34,
    color: archivalPaper,
    decoration: TextDecoration.none,
  );

  static const TextStyle folioTitle = TextStyle(
    fontFamily: displaySerifFamily,
    fontFamilyFallback: displaySerifFallback,
    fontSize: 24,
    fontWeight: FontWeight.w400,
    letterSpacing: 5.0,
    height: 1.32,
    color: archivalPaper,
    decoration: TextDecoration.none,
  );

  static const TextStyle titleSerif = TextStyle(
    fontFamily: displaySerifFamily,
    fontFamilyFallback: displaySerifFallback,
    fontSize: 19,
    fontWeight: FontWeight.w400,
    letterSpacing: 2.8,
    height: 1.42,
    color: archivalPaper,
    decoration: TextDecoration.none,
  );

  static const TextStyle poeticBody = TextStyle(
    fontFamily: editorialKaiFamily,
    fontFamilyFallback: editorialKaiFallback,
    fontSize: 14,
    fontWeight: FontWeight.w400,
    letterSpacing: 1.0,
    height: 1.8,
    color: softParchment,
    decoration: TextDecoration.none,
  );

  static const TextStyle editorialCaption = TextStyle(
    fontFamily: humanistSansFamily,
    fontFamilyFallback: humanistSansFallback,
    fontSize: 12,
    fontWeight: FontWeight.w400,
    letterSpacing: 0.75,
    height: 1.65,
    color: softParchment,
    decoration: TextDecoration.none,
  );

  static const TextStyle microMono = TextStyle(
    fontFamily: archivalMonoFamily,
    fontFamilyFallback: archivalMonoFallback,
    fontSize: 10.5,
    fontWeight: FontWeight.w500,
    letterSpacing: 2.1,
    height: 1.35,
    color: mutedPewter,
    fontFeatures: [FontFeature.tabularFigures()],
    decoration: TextDecoration.none,
  );

  static const TextStyle exhibitionOverline = TextStyle(
    fontFamily: archivalMonoFamily,
    fontFamilyFallback: archivalMonoFallback,
    fontSize: 9.5,
    fontWeight: FontWeight.w500,
    letterSpacing: 3.1,
    height: 1.3,
    color: goldFoil,
    fontFeatures: [FontFeature.tabularFigures()],
    decoration: TextDecoration.none,
  );

  static const TextStyle ticketSerial = TextStyle(
    fontFamily: archivalMonoFamily,
    fontFamilyFallback: archivalMonoFallback,
    fontSize: 9.0,
    fontWeight: FontWeight.w500,
    letterSpacing: 2.4,
    height: 1.25,
    color: mutedPewter,
    fontFeatures: [FontFeature.tabularFigures()],
    decoration: TextDecoration.none,
  );
}
