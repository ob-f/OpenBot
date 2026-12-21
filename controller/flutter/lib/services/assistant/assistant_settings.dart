import 'dart:convert';
import 'dart:io';

import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:shared_preferences/shared_preferences.dart';

/// A Gemini model that supports the Live API.
class LiveModel {
  final String name;
  final String displayName;

  const LiveModel(this.name, this.displayName);
}

/// Error with a message that is safe to show to the user.
class AssistantException implements Exception {
  final String message;

  const AssistantException(this.message);

  @override
  String toString() => message;
}

/// Stores the user's Gemini API key and model, and lists Live models.
class AssistantSettings {
  AssistantSettings._();

  /// Used until the user picks a model from the fetched list.
  static const String defaultModel = 'models/gemini-3.1-flash-live-preview';

  static const String _apiKeyPref = 'assistant_gemini_api_key';
  static const String _modelPref = 'assistant_gemini_model';
  static const String _modelsUrl = 'https://generativelanguage.googleapis.com/v1beta/models';
  static const Duration _timeout = Duration(seconds: 10);
  static const int _maxPages = 10;

  // Keychain / Keystore, so the key stays on this phone.
  static const FlutterSecureStorage _secure = FlutterSecureStorage();

  static Future<String> apiKey() async {
    return (await _secure.read(key: _apiKeyPref))?.trim() ?? '';
  }

  static Future<String> model() async {
    final prefs = await SharedPreferences.getInstance();
    final saved = prefs.getString(_modelPref)?.trim() ?? '';
    return saved.isEmpty ? defaultModel : saved;
  }

  /// Saves the key; an empty key removes it.
  static Future<void> saveApiKey(String apiKey) async {
    final key = apiKey.trim();
    if (key.isEmpty) {
      await _secure.delete(key: _apiKeyPref);
    } else {
      await _secure.write(key: _apiKeyPref, value: key);
    }
  }

  static Future<void> saveModel(String model) async {
    final prefs = await SharedPreferences.getInstance();
    await prefs.setString(_modelPref, model);
  }

  /// Checks the key with Google, then saves it with a Live model it can use.
  static Future<void> saveCheckedApiKey(String apiKey) async {
    final key = apiKey.trim();
    final models = await fetchLiveModels(key);
    if (models.isEmpty) {
      throw const AssistantException('This key cannot use Gemini Live models.');
    }
    final current = await model();
    final names = models.map((m) => m.name).toList();
    final chosen = names.contains(current)
        ? current
        : names.contains(defaultModel)
            ? defaultModel
            : names.first;
    await saveModel(chosen);
    await saveApiKey(key);
  }

  /// Lists the models this key can use with the Live API.
  static Future<List<LiveModel>> fetchLiveModels(String apiKey) async {
    final client = HttpClient()..connectionTimeout = _timeout;
    final models = <LiveModel>[];
    String? pageToken;
    try {
      for (var page = 0; page < _maxPages; page++) {
        final uri = Uri.parse(_modelsUrl).replace(queryParameters: {
          'pageSize': '1000',
          if (pageToken != null) 'pageToken': pageToken,
        });
        final request = await client.getUrl(uri).timeout(_timeout);
        request.headers.set('x-goog-api-key', apiKey.trim());
        final response = await request.close().timeout(_timeout);
        final body = await response.transform(utf8.decoder).join().timeout(_timeout);
        if (response.statusCode != HttpStatus.ok) {
          throw AssistantException(errorMessage(body, response.statusCode));
        }

        final json = jsonDecode(body) as Map<String, dynamic>;
        for (final item in (json['models'] as List? ?? const [])) {
          if (item is! Map) continue;
          final methods = item['supportedGenerationMethods'];
          final name = item['name'];
          if (name is String && methods is List && methods.contains('bidiGenerateContent')) {
            models.add(LiveModel(name, (item['displayName'] as String?) ?? name));
          }
        }

        pageToken = json['nextPageToken'] as String?;
        if (pageToken == null || pageToken.isEmpty) break;
      }
      return models;
    } on AssistantException {
      rethrow;
    } on SocketException {
      throw const AssistantException('No internet connection.');
    } on Exception catch (e) {
      throw AssistantException('Could not load models: $e');
    } finally {
      client.close(force: true);
    }
  }

  /// Pulls Google's error message out of an error response body.
  static String errorMessage(String body, [int? statusCode]) {
    try {
      final message = (jsonDecode(body) as Map)['error']?['message'];
      if (message is String && message.isNotEmpty) return message;
    } catch (_) {}
    return statusCode == null ? 'Request failed.' : 'Request failed ($statusCode).';
  }
}
