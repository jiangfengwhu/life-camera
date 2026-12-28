import 'dart:async';

import 'package:flutter/services.dart';

import '../models/moment_models.dart';

/// Tactile micro-audio cues aligned with Vestige's physical materials.
///
/// Each cue maps to a conventional asset path under `assets/audio/` so that
/// integrating `flutter_soloud` or dropping recorded foley clips requires zero
/// call-site changes across screens and widgets.
enum TactileSoundCue {
  paperPageTurn(
    assetPath: 'assets/audio/paper_page_turn.wav',
    defaultVolume: 0.42,
    description: 'Heavyweight cotton rag page lift and settle',
  ),
  glassChime(
    assetPath: 'assets/audio/glass_chime.wav',
    defaultVolume: 0.36,
    description: 'Delicate crystalline harmonic chime for celestial accents',
  ),
  coinClink(
    assetPath: 'assets/audio/coin_clink.wav',
    defaultVolume: 0.48,
    description: 'Forged bronze/brass medallion tap and loupe flip',
  ),
  waxStamp(
    assetPath: 'assets/audio/wax_stamp.wav',
    defaultVolume: 0.72,
    description: 'Weighty wax-and-brass seal press impact',
  ),
  shutterClick(
    assetPath: 'assets/audio/shutter_click.wav',
    defaultVolume: 0.55,
    description: 'Mechanical rangefinder iris shutter detent',
  ),
  silkRibbon(
    assetPath: 'assets/audio/silk_ribbon.wav',
    defaultVolume: 0.32,
    description: 'Soft woven silk bookmark pull',
  );

  const TactileSoundCue({
    required this.assetPath,
    required this.defaultVolume,
    required this.description,
  });

  final String assetPath;
  final double defaultVolume;
  final String description;
}

/// Pluggable low-latency audio driver interface (ready for `flutter_soloud`
/// or custom platform audio asset drop-ins).
abstract interface class TactileAudioDriver {
  Future<void> preload(Iterable<TactileSoundCue> cues);

  Future<void> play(
    TactileSoundCue cue, {
    double volume = 1.0,
    double pitch = 1.0,
  });

  Future<void> dispose();
}

/// Safe default audio driver that performs no I/O when audio assets or native
/// audio engines are not attached (keeps offline builds and tests clean).
class NoOpTactileAudioDriver implements TactileAudioDriver {
  const NoOpTactileAudioDriver();

  @override
  Future<void> preload(Iterable<TactileSoundCue> cues) async {}

  @override
  Future<void> play(
    TactileSoundCue cue, {
    double volume = 1.0,
    double pitch = 1.0,
  }) async {}

  @override
  Future<void> dispose() async {}
}

/// Lightweight callback adapter for wiring `flutter_soloud` or capturing audio
/// cues in tests without subclassing.
class CallbackTactileAudioDriver implements TactileAudioDriver {
  CallbackTactileAudioDriver({
    required this.onPlay,
    this.onPreload,
    this.onDispose,
  });

  final FutureOr<void> Function(
    TactileSoundCue cue,
    double volume,
    double pitch,
  ) onPlay;
  final FutureOr<void> Function(Iterable<TactileSoundCue> cues)? onPreload;
  final FutureOr<void> Function()? onDispose;

  @override
  Future<void> preload(Iterable<TactileSoundCue> cues) async {
    await onPreload?.call(cues);
  }

  @override
  Future<void> play(
    TactileSoundCue cue, {
    double volume = 1.0,
    double pitch = 1.0,
  }) async {
    await onPlay(cue, volume, pitch);
  }

  @override
  Future<void> dispose() async {
    await onDispose?.call();
  }
}

/// Pluggable haptic driver wrapping Flutter's platform `HapticFeedback`.
abstract interface class TactileHapticDriver {
  Future<void> selectionClick();
  Future<void> lightImpact();
  Future<void> mediumImpact();
  Future<void> heavyImpact();
}

/// Platform `HapticFeedback` implementation with graceful no-op fallback on
/// unsupported or headless environments.
class PlatformTactileHapticDriver implements TactileHapticDriver {
  const PlatformTactileHapticDriver();

  @override
  Future<void> selectionClick() async {
    try {
      await HapticFeedback.selectionClick();
    } catch (_) {}
  }

  @override
  Future<void> lightImpact() async {
    try {
      await HapticFeedback.lightImpact();
    } catch (_) {}
  }

  @override
  Future<void> mediumImpact() async {
    try {
      await HapticFeedback.mediumImpact();
    } catch (_) {}
  }

  @override
  Future<void> heavyImpact() async {
    try {
      await HapticFeedback.heavyImpact();
    } catch (_) {}
  }
}

/// Unified tactile feedback service coordinating platform haptics and
/// micro-audio cues across Vestige's daylight album and obsidian darkroom.
class TactileFeedbackService {
  TactileFeedbackService({
    TactileAudioDriver? audioDriver,
    TactileHapticDriver? hapticDriver,
    this.hapticsEnabled = true,
    this.audioEnabled = true,
  })  : _audioDriver = audioDriver ?? const NoOpTactileAudioDriver(),
        _hapticDriver = hapticDriver ?? const PlatformTactileHapticDriver();

  static TactileFeedbackService _instance = TactileFeedbackService();

  static TactileFeedbackService get instance => _instance;

  /// Replaces the shared service instance (for attaching `flutter_soloud` or
  /// injecting test doubles).
  static void setInstance(TactileFeedbackService service) {
    _instance = service;
  }

  /// Restores the default platform haptic + no-op audio instance.
  static void resetInstance() {
    _instance = TactileFeedbackService();
  }

  TactileAudioDriver _audioDriver;
  TactileHapticDriver _hapticDriver;

  bool hapticsEnabled;
  bool audioEnabled;

  TactileAudioDriver get audioDriver => _audioDriver;
  TactileHapticDriver get hapticDriver => _hapticDriver;

  void attachAudioDriver(TactileAudioDriver driver) {
    _audioDriver = driver;
  }

  void attachHapticDriver(TactileHapticDriver driver) {
    _hapticDriver = driver;
  }

  Future<void> preloadAll() => _audioDriver.preload(TactileSoundCue.values);

  void _emitAudio(
    TactileSoundCue cue, {
    double? volume,
    double pitch = 1.0,
  }) {
    if (!audioEnabled) return;
    unawaited(
      _audioDriver.play(
        cue,
        volume: volume ?? cue.defaultVolume,
        pitch: pitch,
      ),
    );
  }

  /// Cotton rag album page turn snap.
  void playPageTurn() {
    if (hapticsEnabled) unawaited(_hapticDriver.selectionClick());
    _emitAudio(TactileSoundCue.paperPageTurn);
  }

  /// Embossed bronze/ceramic seal tap to open Museum Loupe.
  void playBadgeTap() {
    if (hapticsEnabled) unawaited(_hapticDriver.lightImpact());
    _emitAudio(TactileSoundCue.coinClink);
  }

  /// Museum Loupe 180-degree medallion flip.
  void playBadgeFlip() {
    if (hapticsEnabled) unawaited(_hapticDriver.selectionClick());
    _emitAudio(TactileSoundCue.coinClink, volume: 0.38, pitch: 1.08);
  }

  /// Mechanical iris shutter half-press detent.
  void playShutterPress() {
    if (hapticsEnabled) unawaited(_hapticDriver.lightImpact());
    _emitAudio(TactileSoundCue.shutterClick, volume: 0.42, pitch: 1.06);
  }

  /// Mechanical iris shutter full release / develop memory trigger.
  void playShutterRelease() {
    if (hapticsEnabled) unawaited(_hapticDriver.mediumImpact());
    _emitAudio(TactileSoundCue.shutterClick, volume: 0.60, pitch: 0.94);
  }

  /// Ceremonial wax/metal stamp slam during Awakening Ceremony.
  /// Higher rarities layer a crystalline glass chime harmonic over the stamp.
  void playWaxStampImpact({RarityTier rarity = RarityTier.gilded}) {
    if (hapticsEnabled) unawaited(_hapticDriver.heavyImpact());
    final pitch = switch (rarity) {
      RarityTier.vellum => 1.04,
      RarityTier.gilded => 1.0,
      RarityTier.obsidian => 0.94,
      RarityTier.prismatic => 0.88,
    };
    _emitAudio(TactileSoundCue.waxStamp, pitch: pitch);

    if (rarity == RarityTier.obsidian || rarity == RarityTier.prismatic) {
      _emitAudio(
        TactileSoundCue.glassChime,
        volume: rarity == RarityTier.prismatic ? 0.50 : 0.36,
        pitch: rarity == RarityTier.prismatic ? 1.12 : 1.0,
      );
    }
  }

  /// Final seal confirmation into the Unbounded Relic Folio.
  void playSealConfirm() {
    if (hapticsEnabled) unawaited(_hapticDriver.mediumImpact());
    _emitAudio(TactileSoundCue.waxStamp, volume: 0.54, pitch: 1.05);
  }

  /// Delicate crystalline chime for cloud pulse, recenter, or confirmation.
  void playGlassChime({double pitch = 1.0}) {
    if (hapticsEnabled) unawaited(_hapticDriver.lightImpact());
    _emitAudio(TactileSoundCue.glassChime, pitch: pitch);
  }

  /// Woven crimson silk bookmark pull to unfold/fold the Relic Folio.
  void playSilkRibbonPull() {
    if (hapticsEnabled) unawaited(_hapticDriver.selectionClick());
    _emitAudio(TactileSoundCue.silkRibbon);
  }

  /// Quiet precision detent tick for chips, tabs, and film presets.
  void playDetentTick() {
    if (hapticsEnabled) unawaited(_hapticDriver.selectionClick());
  }

  Future<void> dispose() => _audioDriver.dispose();
}
