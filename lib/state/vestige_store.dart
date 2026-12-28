import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';

import '../models/moment_models.dart';
import '../services/api_config_store.dart';
import '../services/cloud_moment_repository.dart';
import '../services/decision_engine.dart';

/// Central reactive store for Vestige's full-screen tactile album memories,
/// Unbounded Velvet Relic Folio, Cloud-Controlled 100-experience catalog,
/// and Google Gemini Decision 2 runtime configuration.
class VestigeStore extends ChangeNotifier {
  VestigeStore({
    ApiConfigStore? apiConfig,
    CloudMomentRepository? repository,
    MomentDecisionModel? decisionModel,
    this.enableAutoCloudSync = true,
  })  : apiConfig = apiConfig ?? ApiConfigStore(),
        _repository = repository ?? CloudMomentRepository() {
    if (decisionModel != null) {
      _decisionModel = decisionModel;
    } else {
      _hybridModel = HybridDecisionModel(config: this.apiConfig);
      _decisionModel = _hybridModel!;
    }
  }

  final ApiConfigStore apiConfig;
  final CloudMomentRepository _repository;
  final bool enableAutoCloudSync;
  late final MomentDecisionModel _decisionModel;
  HybridDecisionModel? _hybridModel;

  CloudMomentManifest? _manifest;
  final List<LifeMemoryEntry> _entries = [];
  final Map<String, CollectedRelic> _relics = {};

  bool _isBootstrapped = false;
  bool _isSyncingCloud = false;
  bool _disposed = false;
  String? _cloudStatusBanner;

  bool get isBootstrapped => _isBootstrapped;
  bool get isSyncingCloud => _isSyncingCloud;
  String? get cloudStatusBanner => _cloudStatusBanner;
  CloudMomentManifest? get manifest => _manifest;
  String get activeEngineTrace =>
      _hybridModel?.lastEngineTrace ??
      (apiConfig.hasApiKey ? 'Google gemini-decision-2' : '本地决策引擎');

  List<LifeMemoryEntry> get entries => List.unmodifiable(_entries);
  List<CollectedRelic> get collectedRelics => List.unmodifiable(_relics.values);

  /// Only exposes owned count — NEVER exposes catalog total or progress fraction.
  int get collectedCount => _relics.length;

  CloudMomentSpec? findMomentById(String? id) {
    if (id == null || _manifest == null) return null;
    for (final m in _manifest!.moments) {
      if (m.id == id) return m;
    }
    return null;
  }

  CollectedRelic? findRelicByMomentId(String? id) {
    if (id == null) return null;
    return _relics[id];
  }

  List<LifeMemoryEntry> memoriesForRelic(CollectedRelic relic) {
    final idSet = relic.memoryIds.toSet();
    return _entries.where((e) => idSet.contains(e.id)).toList();
  }

  Future<void> bootstrap() async {
    if (_isBootstrapped) return;
    await apiConfig.load();
    _manifest = await _repository.loadInitialManifest();

    final now = DateTime.now();
    final rainMoment = findMomentById('exp_039_first_rain_coffee');
    final seaMoment = findMomentById('exp_025_golden_hour_sea');

    final seed1 = LifeMemoryEntry(
      id: 'seed_sea',
      caption: '赶在最后一缕落日掉进海平面之前抵达堤岸，橘子色的潮汐把整条海岸线烫出了金边。',
      createdAt: now.subtract(const Duration(days: 2, hours: 3)),
      photoAsset: 'assets/samples/sample_sea_sunset.png',
      sceneTag: 'sea_sunset',
      locationLabel: '东岸灯塔 · 18:14',
      triggeredMomentId: seaMoment?.id,
      decisionReason: '捕捉到「落日 · 潮汐」中的辽阔黄金时刻，铸成鎏金锻铜印。',
    );

    final seed2 = LifeMemoryEntry(
      id: 'seed_rain',
      caption: '午后突如其来的阵雨把街角咖啡馆变成了孤岛，捧着热拿铁听雨滴敲打玻璃窗，时间慢了下来。',
      createdAt: now.subtract(const Duration(days: 5, hours: 7)),
      photoAsset: 'assets/samples/sample_rain_cafe.png',
      sceneTag: 'rain_cafe',
      locationLabel: '旧街南窗 · 15:42',
      triggeredMomentId: rainMoment?.id,
      decisionReason: '捕捉到「阵雨 · 热拿铁」里的静谧微温，压印素笺陶釉印。',
    );

    final seed3 = LifeMemoryEntry(
      id: 'seed_quiet_train',
      caption: '晚风微凉，坐在靠窗的位置看着街灯一盏盏向后退去。没有发生特别的事，只是觉得今晚很安稳。',
      createdAt: now.subtract(const Duration(days: 9, hours: 1)),
      photoAsset: 'assets/samples/sample_night_train.png',
      sceneTag: '',
      locationLabel: '旧线北站 · 21:08',
    );

    _entries.addAll([seed1, seed2, seed3]);

    if (seaMoment != null) {
      _relics[seaMoment.id] = CollectedRelic(
        moment: seaMoment,
        firstAwakenedAt: seed1.createdAt,
        memoryIds: [seed1.id],
        lastReason: seed1.decisionReason ?? '',
      );
    }
    if (rainMoment != null) {
      _relics[rainMoment.id] = CollectedRelic(
        moment: rainMoment,
        firstAwakenedAt: seed2.createdAt,
        memoryIds: [seed2.id],
        lastReason: seed2.decisionReason ?? '',
      );
    }

    _isBootstrapped = true;
    notifyListeners();

    if (enableAutoCloudSync && apiConfig.remoteManifestUrl.isNotEmpty) {
      // Non-blocking live Cloud Run manifest refresh; keeps local cache if offline
      _syncCloudManifestSilently();
    }
  }

  Future<void> _syncCloudManifestSilently() async {
    try {
      final remote = await _repository.syncFromRemoteEndpoint(
        Uri.parse(apiConfig.remoteManifestUrl),
      );
      if (_disposed) return;
      _manifest = remote;
      _cloudStatusBanner = '已同步 Google Cloud 云控星谱（${remote.version}）';
      notifyListeners();
    } catch (_) {
      // Remain cleanly on bundled 100-experience manifest when offline
    }
  }

  Future<void> updateApiKey(String key) async {
    await apiConfig.saveApiKey(key);
    notifyListeners();
  }

  Future<void> updateDecisionsEndpoint(String endpoint) async {
    await apiConfig.saveDecisionsEndpoint(endpoint);
    notifyListeners();
  }

  Future<DecisionPingResult> testGeminiDecision2Connection() async {
    final model = _hybridModel ?? HybridDecisionModel(config: apiConfig);
    final res = await model.testRemoteConnection();
    notifyListeners();
    return res;
  }

  /// Captures a new photo + caption, passes real image bytes + text to
  /// Google `gemini-decision-2` (or local fallback if no key), binds the new
  /// page onto index 0 of the cotton album, and mints/nurtures the seal.
  Future<DecisionResult> submitMemory({
    required String caption,
    String? photoAsset,
    Uint8List? photoBytes,
    String sceneTag = '',
    String locationLabel = '',
  }) async {
    Uint8List? effectiveBytes = photoBytes;
    if (effectiveBytes == null && photoAsset != null && apiConfig.hasApiKey) {
      try {
        final data = await rootBundle.load(photoAsset);
        effectiveBytes = data.buffer.asUint8List();
      } catch (_) {}
    }

    final catalog = _manifest?.moments ?? const <CloudMomentSpec>[];
    final result = await _decisionModel.evaluate(
      caption: caption,
      cloudCatalog: catalog,
      collectedIds: _relics.keys.toSet(),
      sceneTag: sceneTag,
      photoBytes: effectiveBytes,
      capturedAt: DateTime.now(),
    );

    final now = DateTime.now();
    final entryId = 'mem_${now.microsecondsSinceEpoch}';
    final hh = now.hour.toString().padLeft(2, '0');
    final mm = now.minute.toString().padLeft(2, '0');

    final entry = LifeMemoryEntry(
      id: entryId,
      caption: caption.trim(),
      createdAt: now,
      photoAsset: photoAsset,
      photoBytes: photoBytes,
      sceneTag: sceneTag,
      locationLabel:
          locationLabel.isNotEmpty ? locationLabel : '此刻坐标 · $hh:$mm',
      triggeredMomentId: result.triggered ? result.moment?.id : null,
      decisionReason: result.triggered ? result.poeticReason : null,
    );

    _entries.insert(0, entry);

    if (result.triggered && result.moment != null) {
      final moment = result.moment!;
      final existing = _relics[moment.id];
      if (existing != null) {
        _relics[moment.id] = existing.addResonance(entryId, result.poeticReason);
      } else {
        _relics[moment.id] = CollectedRelic(
          moment: moment,
          firstAwakenedAt: now,
          memoryIds: [entryId],
          lastReason: result.poeticReason,
        );
      }
    }

    notifyListeners();
    return result;
  }

  /// Pulls a remote cloud-config JSON manifest URL dynamically.
  Future<void> syncFromRemoteManifestUrl(String url) async {
    if (_isSyncingCloud || url.trim().isEmpty) return;
    _isSyncingCloud = true;
    notifyListeners();
    try {
      await apiConfig.saveRemoteManifestUrl(url);
      _manifest = await _repository.syncFromRemoteEndpoint(Uri.parse(url.trim()));
      _cloudStatusBanner = '远端云控已同步（${_manifest!.version}）';
    } finally {
      _isSyncingCloud = false;
      if (!_disposed) notifyListeners();
    }
  }

  /// Pulls live cloud-config delta (#101 "环食天幕") from Cloud Run, falling
  /// back seamlessly to local delta simulation when offline.
  Future<bool> triggerCloudHotSync() async {
    if (_isSyncingCloud) return false;
    _isSyncingCloud = true;
    notifyListeners();

    try {
      final beforeCount = _manifest?.moments.length ?? 0;
      if (enableAutoCloudSync && apiConfig.remoteManifestUrl.isNotEmpty) {
        try {
          final baseUri = Uri.parse(apiConfig.remoteManifestUrl);
          final deltaUri = baseUri.replace(
            queryParameters: {...baseUri.queryParameters, 'delta': '1'},
          );
          _manifest = await _repository.syncFromRemoteEndpoint(deltaUri);
        } catch (_) {
          _manifest = await _repository.simulateCloudHotUpdate();
        }
      } else {
        _manifest = await _repository.simulateCloudHotUpdate();
      }
      final afterCount = _manifest?.moments.length ?? 0;
      final injected = afterCount > beforeCount;
      _cloudStatusBanner = injected
          ? '云端星谱已热更新（${_manifest!.version}）'
          : '云端星谱已是最新（${_manifest!.version}）';
      return injected;
    } finally {
      _isSyncingCloud = false;
      if (!_disposed) notifyListeners();
    }
  }

  @override
  void dispose() {
    _disposed = true;
    _repository.dispose();
    super.dispose();
  }
}
