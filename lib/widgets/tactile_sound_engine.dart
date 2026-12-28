import 'dart:async';

import 'package:audioplayers/audioplayers.dart';
import 'package:flutter/foundation.dart';

/// Physical mechanical micro-sound effects synthesized offline into `assets/sfx/`.
enum TactileSound {
  /// ~25ms precision brass ratchet click for 3D film wheel & exposure dial detents.
  dialTick('sfx/dial_tick.wav', 0.42),

  /// ~90ms vintage Leica mechanical leaf-shutter clack on shutter press.
  shutterClack('sfx/shutter_clack.wav', 0.72),

  /// ~260ms heavy brass stamp thud + antique bronze bell tail on reveal impact.
  brassStampThud('sfx/brass_stamp_thud.wav', 0.85),

  /// ~110ms heavyweight cotton rag paper rustle for print stack flips & memo drawer.
  paperFlip('sfx/paper_flip.wav', 0.56),

  /// ~75ms museum walnut box brass latch / velvet recess settle.
  velvetLatch('sfx/velvet_latch.wav', 0.62);

  const TactileSound(this.assetPath, this.defaultVolume);

  /// Path relative to `assets/` as expected by `audioplayers` [AssetSource].
  final String assetPath;
  final double defaultVolume;
}

/// Optional test/override playback backend signature.
typedef TactileSoundBackend = Future<void> Function(
  TactileSound sound,
  double volume,
);

/// Low-latency physical mechanical micro-SFX engine for 「人生相机」.
///
/// Designed for zero-crash graceful degradation:
/// - Uses `audioplayers` in `PlayerMode.lowLatency` with ambient audio focus so
///   user background music is never interrupted.
/// - Automatically degrades silently if audio channels are unavailable (such as
///   headless `flutter test` environments or restricted devices), never throwing.
class TactileSoundEngine {
  TactileSoundEngine._internal();

  static final TactileSoundEngine instance = TactileSoundEngine._internal();

  /// Dedicated constructor for isolated unit tests.
  @visibleForTesting
  TactileSoundEngine.forTesting({TactileSoundBackend? backend})
      : _overrideBackend = backend;

  final Map<TactileSound, AudioPlayer> _players = <TactileSound, AudioPlayer>{};
  TactileSoundBackend? _overrideBackend;
  bool _muted = false;
  bool _platformUnavailable = false;
  bool _contextConfigured = false;

  bool get isMuted => _muted;
  bool get isPlatformUnavailable => _platformUnavailable;

  void setMuted(bool muted) {
    _muted = muted;
  }

  /// Replaces the playback backend in tests or resets it when `null`.
  @visibleForTesting
  void setTestBackend(TactileSoundBackend? backend) {
    _overrideBackend = backend;
    _platformUnavailable = false;
  }

  /// Warms up ambient audio context and low-latency players safely.
  Future<void> preload() async {
    if (_platformUnavailable || _overrideBackend != null) return;
    try {
      await _configureAudioContextIfNeeded();
      for (final sound in TactileSound.values) {
        final player = _getOrCreatePlayer(sound);
        if (player == null) return;
        await player.setSource(AssetSource(sound.assetPath));
      }
    } catch (_) {
      _platformUnavailable = true;
    }
  }

  /// Fires a low-latency mechanical micro-sound effect without ever throwing.
  void play(TactileSound sound, {double? volume}) {
    if (_muted) return;
    final effectiveVolume = (volume ?? sound.defaultVolume).clamp(0.0, 1.0);

    final override = _overrideBackend;
    if (override != null) {
      unawaited(
        Future<void>.sync(() => override(sound, effectiveVolume))
            .catchError((Object _) {}),
      );
      return;
    }

    if (_platformUnavailable) return;
    unawaited(_playNative(sound, effectiveVolume));
  }

  Future<void> _playNative(TactileSound sound, double volume) async {
    try {
      await _configureAudioContextIfNeeded();
      final player = _getOrCreatePlayer(sound);
      if (player == null) return;
      await player.setVolume(volume);
      await player.stop();
      await player.play(
        AssetSource(sound.assetPath),
        volume: volume,
        mode: PlayerMode.lowLatency,
      );
    } catch (_) {
      // Gracefully degrade on headless test bindings or missing audio hardware.
      _platformUnavailable = true;
    }
  }

  Future<void> _configureAudioContextIfNeeded() async {
    if (_contextConfigured) return;
    _contextConfigured = true;
    await AudioPlayer.global.setAudioContext(
      AudioContext(
        android: const AudioContextAndroid(
          isSpeakerphoneOn: false,
          stayAwake: false,
          contentType: AndroidContentType.sonification,
          usageType: AndroidUsageType.assistanceSonification,
          audioFocus: AndroidAudioFocus.none,
        ),
        iOS: AudioContextIOS(
          category: AVAudioSessionCategory.ambient,
          options: const <AVAudioSessionOptions>{
            AVAudioSessionOptions.mixWithOthers,
          },
        ),
      ),
    );
  }

  AudioPlayer? _getOrCreatePlayer(TactileSound sound) {
    final existing = _players[sound];
    if (existing != null) return existing;
    try {
      final player = AudioPlayer(playerId: 'tactile_${sound.name}');
      unawaited(player.setReleaseMode(ReleaseMode.stop).catchError((Object _) {}));
      unawaited(player.setPlayerMode(PlayerMode.lowLatency).catchError((Object _) {}));
      _players[sound] = player;
      return player;
    } catch (_) {
      _platformUnavailable = true;
      return null;
    }
  }

  Future<void> dispose() async {
    for (final player in _players.values) {
      try {
        await player.dispose();
      } catch (_) {}
    }
    _players.clear();
  }
}
