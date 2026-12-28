import 'package:flutter/widgets.dart';
import 'package:motor/motor.dart';

/// Dual-world bespoke visual tokens:
/// 1. Daylight Tactile Cotton Album (primary full-screen experience)
/// 2. Obsidian Darkroom & Velvet Relic Box (capture, ceremony & folio)
abstract final class VestigeTokens {
  // Daylight cotton rag album palette
  static const Color cottonPaper = Color(0xFFEAE1D2);
  static const Color cottonDeep = Color(0xFFDCD1BE);
  static const Color photoBorderWhite = Color(0xFFFAF6EE);
  static const Color fountainInk = Color(0xFF2B241D);
  static const Color sepiaSecondary = Color(0xFF5D5348);
  static const Color agedUmber = Color(0xFF837768);
  static const Color paperRule = Color(0x285D5042);
  static const Color brassEtched = Color(0xFF8E7246);
  static const Color ribbonBookmark = Color(0xFF7B2F2A);

  // Obsidian darkroom & collector's velvet box palette
  static const Color obsidianVoid = Color(0xFF0B0A09);
  static const Color velvetTray = Color(0xFF141210);
  static const Color darkroomGlass = Color(0xCC171513);
  static const Color archivalPaper = Color(0xFFEFE7D8);
  static const Color softParchment = Color(0xFFC9BFB0);
  static const Color mutedPewter = Color(0xFF8A8175);
  static const Color whisperAsh = Color(0xFF565049);
  static const Color hairlineBrass = Color(0x2EDABA7E);
  static const Color hairlineLight = Color(0x1AEFE7D8);

  // Rarity tier physical material tints
  static const Color vellumGlow = Color(0xFFD8CEBE);
  static const Color gildedGlow = Color(0xFFE2BD72);
  static const Color obsidianGlow = Color(0xFF6DD5C9);
  static const Color prismaticGlow = Color(0xFFB5C7FF);

  // Shader accent RGB normalized vectors
  static const List<double> ambientAccentFolio = [0.56, 0.66, 0.72];
  static const List<double> ambientAccentScan = [0.92, 0.75, 0.46];

  // Motor 2.0 spring motion tokens tuned for 120Hz mobile tactile physics
  static final Motion tactileTilt = CupertinoMotion.interactive();
  static final Motion snappyDetent = CupertinoMotion.snappy();
  static final Motion silkSettle = CupertinoMotion.smooth();
  static final Motion stampImpact = SpringMotion(
    const SpringDescription(mass: 1.15, stiffness: 360, damping: 18),
  );
  static final Motion velvetDrift = SpringMotion(
    const SpringDescription(mass: 1.0, stiffness: 120, damping: 20),
  );

  // Album fountain-pen serif typography (on warm cotton rag paper)
  static const TextStyle albumHandwriting = TextStyle(
    fontFamily: 'Georgia',
    fontFamilyFallback: ['Songti SC', 'Noto Serif SC', 'STSong', 'serif'],
    fontSize: 16.5,
    fontWeight: FontWeight.w400,
    letterSpacing: 1.35,
    height: 1.92,
    color: fountainInk,
    decoration: TextDecoration.none,
  );

  static const TextStyle albumDateStamp = TextStyle(
    fontFamily: 'Menlo',
    fontFamilyFallback: ['Courier New', 'monospace'],
    fontSize: 10.5,
    fontWeight: FontWeight.w500,
    letterSpacing: 2.6,
    height: 1.3,
    color: agedUmber,
    fontFeatures: [FontFeature.tabularFigures()],
    decoration: TextDecoration.none,
  );

  static const TextStyle albumSealNote = TextStyle(
    fontFamily: 'Georgia',
    fontFamilyFallback: ['Songti SC', 'Noto Serif SC', 'STSong', 'serif'],
    fontSize: 11.5,
    fontWeight: FontWeight.w400,
    letterSpacing: 2.2,
    height: 1.5,
    color: sepiaSecondary,
    decoration: TextDecoration.none,
  );

  // Darkroom & velvet box typography
  static const TextStyle displaySerif = TextStyle(
    fontFamily: 'Georgia',
    fontFamilyFallback: ['Songti SC', 'Noto Serif SC', 'STSong', 'serif'],
    fontSize: 28,
    fontWeight: FontWeight.w400,
    letterSpacing: 4.5,
    height: 1.35,
    color: archivalPaper,
    decoration: TextDecoration.none,
  );

  static const TextStyle titleSerif = TextStyle(
    fontFamily: 'Georgia',
    fontFamilyFallback: ['Songti SC', 'Noto Serif SC', 'STSong', 'serif'],
    fontSize: 19,
    fontWeight: FontWeight.w400,
    letterSpacing: 2.6,
    height: 1.4,
    color: archivalPaper,
    decoration: TextDecoration.none,
  );

  static const TextStyle poeticBody = TextStyle(
    fontFamily: 'Georgia',
    fontFamilyFallback: ['Songti SC', 'Noto Serif SC', 'STSong', 'serif'],
    fontSize: 14,
    fontWeight: FontWeight.w400,
    letterSpacing: 0.9,
    height: 1.75,
    color: softParchment,
    decoration: TextDecoration.none,
  );

  static const TextStyle microMono = TextStyle(
    fontFamily: 'Menlo',
    fontFamilyFallback: ['Courier New', 'monospace'],
    fontSize: 10.5,
    fontWeight: FontWeight.w500,
    letterSpacing: 2.0,
    height: 1.3,
    color: mutedPewter,
    fontFeatures: [FontFeature.tabularFigures()],
    decoration: TextDecoration.none,
  );
}
