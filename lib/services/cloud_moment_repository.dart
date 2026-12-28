import 'dart:convert';

import 'package:flutter/services.dart';
import 'package:http/http.dart' as http;

import '../models/moment_models.dart';

/// Cloud-controlled moment library repository.
///
/// Ships with 100 curated life experiences cached locally, supports live remote
/// HTTP JSON manifest polling via [syncFromRemoteEndpoint], and provides
/// [simulateCloudHotUpdate] to demonstrate adding #101 seasonal moment live
/// without shipping a new app binary.
class CloudMomentRepository {
  CloudMomentRepository({http.Client? httpClient})
      : _http = httpClient ?? http.Client();

  final http.Client _http;
  CloudMomentManifest? _activeManifest;

  CloudMomentManifest? get activeManifest => _activeManifest;

  Future<CloudMomentManifest> loadInitialManifest() async {
    final raw =
        await rootBundle.loadString('assets/config/moments_manifest.json');
    final decoded = jsonDecode(raw) as Map<String, dynamic>;
    final moments = (decoded['moments'] as List<dynamic>)
        .map((e) => CloudMomentSpec.fromJson(e as Map<String, dynamic>))
        .toList();

    _activeManifest = CloudMomentManifest(
      version: (decoded['manifestVersion'] as String?) ?? '2026.12.v100',
      updatedAt: DateTime.tryParse((decoded['updatedAt'] as String?) ?? '') ??
          DateTime.now().toUtc(),
      moments: moments,
    );
    return _activeManifest!;
  }

  /// Production cloud-config pull from any remote JSON endpoint (CDN / Cloud Run).
  Future<CloudMomentManifest> syncFromRemoteEndpoint(Uri endpoint) async {
    final response = await _http
        .get(
          endpoint,
          headers: const {'Accept': 'application/json'},
        )
        .timeout(const Duration(seconds: 12));
    if (response.statusCode < 200 || response.statusCode >= 300) {
      throw Exception('云端星谱同步失败: HTTP ${response.statusCode}');
    }
    final decoded = jsonDecode(response.body) as Map<String, dynamic>;
    final moments = (decoded['moments'] as List<dynamic>)
        .map((e) => CloudMomentSpec.fromJson(e as Map<String, dynamic>))
        .toList();

    _activeManifest = CloudMomentManifest(
      version: (decoded['manifestVersion'] as String?) ?? 'remote-live',
      updatedAt: DateTime.now().toUtc(),
      moments: moments,
    );
    return _activeManifest!;
  }

  /// Simulates a live cloud-config delta push injecting a brand-new rare
  /// celestial experience ("环食天幕") without restarting the app.
  Future<CloudMomentManifest> simulateCloudHotUpdate() async {
    final current = _activeManifest ?? await loadInitialManifest();
    const deltaId = 'exp_101_solar_eclipse';
    if (current.moments.any((m) => m.id == deltaId)) {
      return current;
    }

    await Future<void>.delayed(const Duration(milliseconds: 420));

    const eclipseMoment = CloudMomentSpec(
      id: deltaId,
      title: '环食天幕',
      subtitle: 'SOLAR RING ECLIPSE',
      rarity: RarityTier.prismatic,
      poeticInscription: '白昼骤然坠入星辰微光，一枚燃烧的金色指环高悬穹顶，万物屏息三分钟。',
      albedoAsset: 'assets/badges/aurora_epiphany_albedo.png',
      normalAsset: 'assets/badges/aurora_epiphany_normal.png',
      semanticPrompt: '第一次亲眼看见日全食、日环食、金环日食或罕见天象奇观。',
      keywords: [
        '日全食',
        '日环食',
        '金环',
        '天象',
        'solar eclipse',
        'eclipse',
      ],
      visualCues: ['mountain_dawn', 'sea_sunset'],
      weight: 1.48,
      isCloudInjected: true,
    );

    _activeManifest = CloudMomentManifest(
      version: '2026.12.v101-delta',
      updatedAt: DateTime.now().toUtc(),
      moments: [...current.moments, eclipseMoment],
    );
    return _activeManifest!;
  }

  void dispose() {
    _http.close();
  }
}
