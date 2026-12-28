import 'dart:typed_data';
import 'dart:ui';

import '../theme/vestige_tokens.dart';

/// Four physical-material rarity tiers driving both GLSL shaders and ceremonies.
enum RarityTier {
  vellum,
  gilded,
  obsidian,
  prismatic;

  double get shaderIndex => switch (this) {
        RarityTier.vellum => 0.0,
        RarityTier.gilded => 1.0,
        RarityTier.obsidian => 2.0,
        RarityTier.prismatic => 3.0,
      };

  String get chineseName => switch (this) {
        RarityTier.vellum => '素笺 · 陶釉印',
        RarityTier.gilded => '鎏金 · 锻铜印',
        RarityTier.obsidian => '曜石 · 掐丝印',
        RarityTier.prismatic => '溯光 · 稀世琉璃',
      };

  String get shortTag => switch (this) {
        RarityTier.vellum => '素笺',
        RarityTier.gilded => '鎏金',
        RarityTier.obsidian => '曜石',
        RarityTier.prismatic => '溯光',
      };

  Color get glowColor => switch (this) {
        RarityTier.vellum => VestigeTokens.vellumGlow,
        RarityTier.gilded => VestigeTokens.gildedGlow,
        RarityTier.obsidian => VestigeTokens.obsidianGlow,
        RarityTier.prismatic => VestigeTokens.prismaticGlow,
      };

  static RarityTier fromString(String raw) {
    return switch (raw.toLowerCase()) {
      'gilded' || 'rare' => RarityTier.gilded,
      'obsidian' || 'epic' => RarityTier.obsidian,
      'prismatic' || 'mythic' || 'legendary' => RarityTier.prismatic,
      _ => RarityTier.vellum,
    };
  }
}

/// Patina growth level for nurturing a seal across repeated life resonances.
enum PatinaStage {
  firstCast,
  tempered,
  heirloom;

  double get shaderValue => switch (this) {
        PatinaStage.firstCast => 0.0,
        PatinaStage.tempered => 0.52,
        PatinaStage.heirloom => 1.0,
      };

  String get label => switch (this) {
        PatinaStage.firstCast => '初印',
        PatinaStage.tempered => '沁润',
        PatinaStage.heirloom => '传世',
      };

  static PatinaStage fromResonanceCount(int count) {
    if (count >= 4) return PatinaStage.heirloom;
    if (count >= 2) return PatinaStage.tempered;
    return PatinaStage.firstCast;
  }
}

/// Cloud-controlled specification for a hidden life moment.
/// Intentionally has NO numeric catalog index or total count metadata.
class CloudMomentSpec {
  const CloudMomentSpec({
    required this.id,
    required this.title,
    required this.subtitle,
    required this.rarity,
    required this.poeticInscription,
    required this.albedoAsset,
    required this.normalAsset,
    required this.semanticPrompt,
    required this.keywords,
    required this.visualCues,
    this.weight = 1.0,
    this.isCloudInjected = false,
  });

  final String id;
  final String title;
  final String subtitle;
  final RarityTier rarity;
  final String poeticInscription;
  final String albedoAsset;
  final String normalAsset;
  final String semanticPrompt;
  final List<String> keywords;
  final List<String> visualCues;
  final double weight;
  final bool isCloudInjected;

  factory CloudMomentSpec.fromJson(
    Map<String, dynamic> json, {
    bool isCloudInjected = false,
  }) {
    return CloudMomentSpec(
      id: json['id'] as String,
      title: json['title'] as String,
      subtitle: (json['subtitle'] as String?) ?? '',
      rarity: RarityTier.fromString((json['rarity'] as String?) ?? 'vellum'),
      poeticInscription: (json['poeticInscription'] as String?) ?? '',
      albedoAsset: json['albedoAsset'] as String,
      normalAsset: json['normalAsset'] as String,
      semanticPrompt: (json['semanticPrompt'] as String?) ?? '',
      keywords: ((json['keywords'] as List<dynamic>?) ?? const [])
          .map((e) => e.toString())
          .toList(),
      visualCues: ((json['visualCues'] as List<dynamic>?) ?? const [])
          .map((e) => e.toString())
          .toList(),
      weight: ((json['weight'] as num?) ?? 1.0).toDouble(),
      isCloudInjected: isCloudInjected,
    );
  }
}

class CloudMomentManifest {
  const CloudMomentManifest({
    required this.version,
    required this.updatedAt,
    required this.moments,
  });

  final String version;
  final DateTime updatedAt;
  final List<CloudMomentSpec> moments;
}

/// A single photo + handwritten note memory in the user's private Chronicle.
class LifeMemoryEntry {
  const LifeMemoryEntry({
    required this.id,
    required this.caption,
    required this.createdAt,
    this.photoAsset,
    this.photoBytes,
    this.sceneTag = '',
    this.locationLabel = '',
    this.triggeredMomentId,
    this.decisionReason,
  });

  final String id;
  final String caption;
  final DateTime createdAt;
  final String? photoAsset;
  final Uint8List? photoBytes;
  final String sceneTag;
  final String locationLabel;
  final String? triggeredMomentId;
  final String? decisionReason;

  bool get hasSeal => triggeredMomentId != null;
}

/// A collected seal held in the Unbounded Relic Folio.
class CollectedRelic {
  const CollectedRelic({
    required this.moment,
    required this.firstAwakenedAt,
    required this.memoryIds,
    required this.lastReason,
  });

  final CloudMomentSpec moment;
  final DateTime firstAwakenedAt;
  final List<String> memoryIds;
  final String lastReason;

  int get resonanceCount => memoryIds.length;
  PatinaStage get patina => PatinaStage.fromResonanceCount(resonanceCount);

  CollectedRelic addResonance(String memoryId, String reason) {
    return CollectedRelic(
      moment: moment,
      firstAwakenedAt: firstAwakenedAt,
      memoryIds: [...memoryIds, memoryId],
      lastReason: reason,
    );
  }
}

/// Output from the AI Decision model evaluating a photo + caption.
class DecisionResult {
  const DecisionResult({
    required this.triggered,
    this.moment,
    this.confidence = 0.0,
    this.poeticReason = '',
    this.isPatinaUpgrade = false,
  });

  final bool triggered;
  final CloudMomentSpec? moment;
  final double confidence;
  final String poeticReason;
  final bool isPatinaUpgrade;
}
