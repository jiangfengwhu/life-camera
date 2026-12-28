import 'dart:convert';
import 'dart:typed_data';

import 'package:http/http.dart' as http;

import '../models/moment_models.dart';
import 'api_config_store.dart';

/// Diagnostic report for testing live Google Gemini Decision 2 connectivity.
class DecisionPingResult {
  const DecisionPingResult({
    required this.ok,
    required this.message,
    this.latencyMs,
  });

  final bool ok;
  final String message;
  final int? latencyMs;
}

/// Abstract contract for evaluating whether a user's photo + caption awakens
/// one of the hidden moments from the active cloud-controlled catalog.
abstract interface class MomentDecisionModel {
  Future<DecisionResult> evaluate({
    required String caption,
    required List<CloudMomentSpec> cloudCatalog,
    required Set<String> collectedIds,
    String sceneTag = '',
    Uint8List? photoBytes,
    DateTime? capturedAt,
  });
}

/// Official Google Gemini Decision 2 (`gemini-decision-2`) client calling the
/// Decisions API (`v1beta`): `POST https://generativelanguage.googleapis.com/v1beta/decisions`.
///
/// Evaluates the user's photo + caption in a SINGLE prefill pass (0 output tokens)
/// using two parallel typed decision primitives:
///   1. `is_life_moment` (`noul`, calibrated [0, 1] probability) — gates mundane notes
///   2. `matched_moment` (`choice`, up to 255 options across all 100+ cloud experiences + `zzz_no_match`)
class GeminiDecision2Model implements MomentDecisionModel {
  GeminiDecision2Model({
    required this.config,
    http.Client? httpClient,
  }) : _http = httpClient ?? http.Client();

  final ApiConfigStore config;
  final http.Client _http;

  static const String _noMatchKey = 'zzz_no_match';

  String _detectImageMimeType(Uint8List bytes) {
    if (bytes.length >= 8 &&
        bytes[0] == 0x89 &&
        bytes[1] == 0x50 &&
        bytes[2] == 0x4E &&
        bytes[3] == 0x47) {
      return 'image/png';
    }
    if (bytes.length >= 12 &&
        bytes[0] == 0x52 &&
        bytes[1] == 0x49 &&
        bytes[2] == 0x46 &&
        bytes[3] == 0x46 &&
        bytes[8] == 0x57 &&
        bytes[9] == 0x45 &&
        bytes[10] == 0x42 &&
        bytes[11] == 0x50) {
      return 'image/webp';
    }
    return 'image/jpeg';
  }

  /// Sends a lightweight single-question `noul` ping to verify the API Key
  /// against `gemini-decision-2` and measure end-to-end latency.
  Future<DecisionPingResult> pingConnectivity() async {
    final key = config.apiKey.trim();
    if (key.isEmpty) {
      return const DecisionPingResult(
        ok: false,
        message: '请先填写 Google Gemini API Key',
      );
    }

    final sw = Stopwatch()..start();
    try {
      final response = await _http
          .post(
            Uri.parse(config.decisionsEndpoint),
            headers: {
              'x-goog-api-key': key,
              'Content-Type': 'application/json',
            },
            body: jsonEncode({
              'model': ApiConfigStore.defaultModelId,
              'input': '今天第一次坐飞机，看着机翼外的云海心里非常激动。',
              'questions': {
                'is_milestone': {
                  'type': 'noul',
                  'instructions': 'Does this describe a memorable first-time life experience?',
                },
              },
            }),
          )
          .timeout(const Duration(seconds: 12));
      sw.stop();

      if (response.statusCode >= 200 && response.statusCode < 300) {
        final decoded = jsonDecode(response.body) as Map<String, dynamic>;
        final ans = (decoded['answers'] as Map<String, dynamic>?)?['is_milestone']
            as Map<String, dynamic>?;
        final prob = ((ans?['noul'] as num?) ?? 0.0).toDouble();
        return DecisionPingResult(
          ok: true,
          latencyMs: sw.elapsedMilliseconds,
          message:
              'gemini-decision-2 已连通 · ${sw.elapsedMilliseconds}ms (P=${(prob * 100).toStringAsFixed(0)}%)',
        );
      }

      return DecisionPingResult(
        ok: false,
        latencyMs: sw.elapsedMilliseconds,
        message: 'HTTP ${response.statusCode}: ${_extractErrorSummary(response.body)}',
      );
    } catch (e) {
      sw.stop();
      return DecisionPingResult(
        ok: false,
        message: '连接失败：$e',
      );
    }
  }

  String _extractErrorSummary(String body) {
    try {
      final decoded = jsonDecode(body);
      if (decoded is Map<String, dynamic>) {
        final err = decoded['error'];
        if (err is Map<String, dynamic> && err['message'] != null) {
          return err['message'].toString();
        }
      }
    } catch (_) {}
    return body.length > 120 ? '${body.substring(0, 120)}...' : body;
  }

  @override
  Future<DecisionResult> evaluate({
    required String caption,
    required List<CloudMomentSpec> cloudCatalog,
    required Set<String> collectedIds,
    String sceneTag = '',
    Uint8List? photoBytes,
    DateTime? capturedAt,
  }) async {
    final key = config.apiKey.trim();
    if (key.isEmpty || cloudCatalog.isEmpty) {
      throw StateError('Missing Gemini Decision 2 API key or catalog');
    }

    // Build shared multimodal input blocks (text + optional image)
    final inputBlocks = <Map<String, dynamic>>[
      {
        'type': 'text',
        'text': '记录时间: ${(capturedAt ?? DateTime.now()).toIso8601String()}\n'
            '用户配文: ${caption.trim().isEmpty ? "(无配文，仅照片)" : caption.trim()}',
      },
    ];

    if (photoBytes != null && photoBytes.isNotEmpty) {
      inputBlocks.add({
        'type': 'image',
        'data': base64Encode(photoBytes),
        'mime_type': _detectImageMimeType(photoBytes),
        'resolution': 'low',
      });
    }

    // Build criteria map for single-select `choice` (supports up to 255 options)
    final choiceCriteria = <String, String>{};
    for (final moment in cloudCatalog.take(254)) {
      choiceCriteria[moment.id] = '${moment.title}：${moment.semanticPrompt}';
    }
    choiceCriteria[_noMatchKey] =
        '本次照片与配文仅为普通琐碎日常，没有明确契合上述任何一项人生体验。';

    final requestBody = {
      'model': ApiConfigStore.defaultModelId,
      'input': inputBlocks,
      'questions': {
        'is_life_moment': {
          'type': 'noul',
          'instructions':
              '判断这张照片和用户配文是否真实记录了某种值得珍藏的人生体验（如第一次学会走路、第一次坐飞机/高铁/吃雪糕、第一次到某地标景点、自然奇观、成长里程碑、深刻情感或艺术触动）。',
          'criteria': {
            'true_description':
                '明确记录了某种人生初次体验、远行景点、天象奇观、重要成长节点或深沉情感瞬间。',
            'false_description':
                '普通的买菜、琐碎流水账、无特殊纪念意义或与体验清单明显无关的日常。',
          },
        },
        'matched_moment': {
          'type': 'choice',
          'instructions':
              '综合照片视觉画面与文字内容，选出最精准匹配的一项人生体验；若都不符合，选择 $_noMatchKey。',
          'criteria': choiceCriteria,
        },
      },
    };

    final response = await _http
        .post(
          Uri.parse(config.decisionsEndpoint),
          headers: {
            'x-goog-api-key': key,
            'Content-Type': 'application/json',
          },
          body: jsonEncode(requestBody),
        )
        .timeout(const Duration(seconds: 15));

    if (response.statusCode < 200 || response.statusCode >= 300) {
      throw Exception(
        'Gemini Decision 2 HTTP ${response.statusCode}: ${_extractErrorSummary(response.body)}',
      );
    }

    final decoded = jsonDecode(response.body) as Map<String, dynamic>;
    final answers = (decoded['answers'] as Map<String, dynamic>?) ?? const {};
    final noulAns =
        (answers['is_life_moment'] as Map<String, dynamic>?) ?? const {};
    final choiceAns =
        (answers['matched_moment'] as Map<String, dynamic>?) ?? const {};

    final isMomentProb = ((noulAns['noul'] as num?) ?? 0.0).toDouble();
    final chosenId = (choiceAns['choice'] as String?) ?? _noMatchKey;
    final choiceConf = ((choiceAns['confidence'] as num?) ?? 0.0).toDouble();

    // Respect Gemini Decision 2 full [0, 1] probability calibration
    final shouldTrigger = chosenId != _noMatchKey &&
        ((isMomentProb >= 0.48 && choiceConf >= 0.30) || choiceConf >= 0.62);

    if (!shouldTrigger) {
      return DecisionResult(
        triggered: false,
        confidence: isMomentProb,
      );
    }

    final spec = cloudCatalog.cast<CloudMomentSpec?>().firstWhere(
          (m) => m?.id == chosenId,
          orElse: () => null,
        );
    if (spec == null) {
      return DecisionResult(triggered: false, confidence: isMomentProb);
    }

    final isUpgrade = collectedIds.contains(spec.id);
    final pct = (choiceConf * 100).round().clamp(1, 99);
    final reason = isUpgrade
        ? 'Gemini Decision 2 捕捉到与「${spec.title}」的再次共振（共鸣度 $pct%），旧印温养出更深一层的包浆光泽。'
        : 'Gemini Decision 2 从画面与字句中捕捉到「${spec.title}」的人生印记（共鸣度 $pct%）。';

    return DecisionResult(
      triggered: true,
      moment: spec,
      confidence: choiceConf,
      poeticReason: reason,
      isPatinaUpgrade: isUpgrade,
    );
  }
}

/// Offline / low-latency semantic Decision engine for fallback when API key
/// is not configured or device is offline.
class LocalSemanticDecisionModel implements MomentDecisionModel {
  const LocalSemanticDecisionModel({
    this.simulatedLatency = const Duration(milliseconds: 1100),
  });

  final Duration simulatedLatency;

  @override
  Future<DecisionResult> evaluate({
    required String caption,
    required List<CloudMomentSpec> cloudCatalog,
    required Set<String> collectedIds,
    String sceneTag = '',
    Uint8List? photoBytes,
    DateTime? capturedAt,
  }) async {
    if (simulatedLatency > Duration.zero) {
      await Future<void>.delayed(simulatedLatency);
    }

    final text = caption.trim().toLowerCase();
    if (text.isEmpty && sceneTag.isEmpty) {
      return const DecisionResult(triggered: false);
    }

    CloudMomentSpec? best;
    double bestScore = 0.0;
    final matchedTokens = <String>[];

    for (final moment in cloudCatalog) {
      double score = 0.0;
      final hits = <String>[];

      for (final kw in moment.keywords) {
        final lowerKw = kw.toLowerCase();
        if (text.contains(lowerKw)) {
          score += lowerKw.length >= 3
              ? 0.56
              : (lowerKw.length == 2 ? 0.44 : 0.24);
          hits.add(kw);
        }
      }

      if (text.contains(moment.title.toLowerCase())) {
        score += 0.65;
        hits.add(moment.title);
      }

      if (sceneTag.isNotEmpty &&
          hits.isNotEmpty &&
          moment.visualCues.contains(sceneTag)) {
        score += 0.16;
      }

      // Bonus for explicit "第一次" framing when paired with any keyword hit
      if ((text.contains('第一次') || text.contains('first')) && hits.isNotEmpty) {
        score += 0.22;
      }

      final weighted = score * moment.weight;
      if (weighted > bestScore) {
        bestScore = weighted;
        best = moment;
        matchedTokens
          ..clear()
          ..addAll(hits);
      }
    }

    // Require genuine semantic resonance so mundane errands remain quiet album pages
    if (best == null || bestScore < 0.45) {
      return DecisionResult(
        triggered: false,
        confidence: bestScore.clamp(0.0, 1.0),
      );
    }

    final confidence = (0.68 + (bestScore - 0.45) * 0.35).clamp(0.68, 0.99);
    final tokenHint = matchedTokens.isNotEmpty
        ? '捕捉到「${matchedTokens.take(2).join(" · ")}」中的人生微光'
        : '画面与字句触发隐秘共振';

    final isUpgrade = collectedIds.contains(best.id);
    final reason = isUpgrade
        ? '$tokenHint，同类记忆再次回响——旧印温养出更深一层的光润包浆。'
        : '$tokenHint，与云端星谱中的「${best.title}」完成共振。';

    return DecisionResult(
      triggered: true,
      moment: best,
      confidence: confidence,
      poeticReason: reason,
      isPatinaUpgrade: isUpgrade,
    );
  }
}

/// Automatically uses live Google `gemini-decision-2` whenever an API key is
/// configured on-device, and gracefully falls back to local semantic matching
/// when offline or when no API key is entered yet.
class HybridDecisionModel implements MomentDecisionModel {
  HybridDecisionModel({
    required this.config,
    GeminiDecision2Model? remoteModel,
    LocalSemanticDecisionModel? fallbackModel,
  })  : _remote = remoteModel ?? GeminiDecision2Model(config: config),
        _fallback = fallbackModel ?? const LocalSemanticDecisionModel();

  final ApiConfigStore config;
  final GeminiDecision2Model _remote;
  final LocalSemanticDecisionModel _fallback;

  String lastEngineTrace = '离线语义引擎';

  Future<DecisionPingResult> testRemoteConnection() =>
      _remote.pingConnectivity();

  @override
  Future<DecisionResult> evaluate({
    required String caption,
    required List<CloudMomentSpec> cloudCatalog,
    required Set<String> collectedIds,
    String sceneTag = '',
    Uint8List? photoBytes,
    DateTime? capturedAt,
  }) async {
    if (config.hasApiKey) {
      try {
        final remoteResult = await _remote.evaluate(
          caption: caption,
          cloudCatalog: cloudCatalog,
          collectedIds: collectedIds,
          sceneTag: sceneTag,
          photoBytes: photoBytes,
          capturedAt: capturedAt,
        );
        lastEngineTrace = 'Google gemini-decision-2 (在线多模态)';
        return remoteResult;
      } catch (e) {
        lastEngineTrace = 'Decision 2 暂不可用，已切换离线兜底 ($e)';
      }
    } else {
      lastEngineTrace = '离线语义兜底（填入 API Key 即启用 Decision 2）';
    }

    return _fallback.evaluate(
      caption: caption,
      cloudCatalog: cloudCatalog,
      collectedIds: collectedIds,
      sceneTag: sceneTag,
      photoBytes: photoBytes,
      capturedAt: capturedAt,
    );
  }
}
