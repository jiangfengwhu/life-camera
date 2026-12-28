import 'package:shared_preferences/shared_preferences.dart';

/// Persists user-provided Google Gemini Decision 2 API credentials and optional
/// remote cloud-config manifest URL strictly on-device (never committed to Git).
class ApiConfigStore {
  static const String _kApiKey = 'vestige_gemini_decision2_api_key';
  static const String _kEndpoint = 'vestige_decisions_endpoint';
  static const String _kManifestUrl = 'vestige_cloud_manifest_url';

  static const String defaultCloudRunBaseUrl =
      'https://life-camera-api-64p47sdnlq-ue.a.run.app';
  static const String defaultDecisionsEndpoint =
      '$defaultCloudRunBaseUrl/api/v1/decisions';
  static const String defaultRemoteManifestUrl =
      '$defaultCloudRunBaseUrl/api/v1/moments';
  static const String directGoogleDecisionsEndpoint =
      'https://generativelanguage.googleapis.com/v1beta/decisions';
  static const String defaultModelId = 'gemini-decision-2';

  String _apiKey = '';
  String _decisionsEndpoint = defaultDecisionsEndpoint;
  String _remoteManifestUrl = defaultRemoteManifestUrl;

  String get apiKey => _apiKey;
  String get decisionsEndpoint => _decisionsEndpoint;
  String get remoteManifestUrl => _remoteManifestUrl;
  bool get hasApiKey => _apiKey.trim().isNotEmpty;

  String get maskedApiKey {
    final k = _apiKey.trim();
    if (k.isEmpty) return '未配置（当前使用离线语义兜底）';
    if (k.length <= 12) return '••••••';
    return '${k.substring(0, 7)}••••••${k.substring(k.length - 4)}';
  }

  Future<void> load() async {
    try {
      final prefs = await SharedPreferences.getInstance();
      _apiKey = (prefs.getString(_kApiKey) ?? '').trim();
      final ep = (prefs.getString(_kEndpoint) ?? '').trim();
      if (ep.isNotEmpty) {
        _decisionsEndpoint = ep;
      }
      final mf = (prefs.getString(_kManifestUrl) ?? '').trim();
      if (mf.isNotEmpty) {
        _remoteManifestUrl = mf;
      }
    } catch (_) {
      // Safe no-op in headless widget tests without platform channel mocks
    }
  }

  Future<void> saveApiKey(String value) async {
    _apiKey = value.trim();
    try {
      final prefs = await SharedPreferences.getInstance();
      if (_apiKey.isEmpty) {
        await prefs.remove(_kApiKey);
      } else {
        await prefs.setString(_kApiKey, _apiKey);
      }
    } catch (_) {}
  }

  Future<void> saveDecisionsEndpoint(String value) async {
    final trimmed = value.trim();
    _decisionsEndpoint =
        trimmed.isEmpty ? defaultDecisionsEndpoint : trimmed;
    try {
      final prefs = await SharedPreferences.getInstance();
      await prefs.setString(_kEndpoint, _decisionsEndpoint);
    } catch (_) {}
  }

  Future<void> saveRemoteManifestUrl(String value) async {
    _remoteManifestUrl = value.trim();
    try {
      final prefs = await SharedPreferences.getInstance();
      if (_remoteManifestUrl.isEmpty) {
        await prefs.remove(_kManifestUrl);
      } else {
        await prefs.setString(_kManifestUrl, _remoteManifestUrl);
      }
    } catch (_) {}
  }
}
