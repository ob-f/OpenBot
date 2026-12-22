import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:flutter/foundation.dart';

import 'assistant_settings.dart';

/// One function call requested by Gemini.
class GeminiToolCall {
  final String id;
  final String name;
  final Map<String, dynamic> args;

  const GeminiToolCall(this.id, this.name, this.args);
}

/// Minimal Gemini Live API client: audio in, function calls and spoken replies out.
class GeminiLiveClient {
  GeminiLiveClient({
    required this.onToolCalls,
    required this.onTurnComplete,
    required this.onAudio,
    required this.onInterrupted,
    required this.onClosed,
    @visibleForTesting this.endpoint = _liveEndpoint,
  });

  static const String _liveEndpoint =
      'wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent';
  static const String _audioMimeType = 'audio/pcm;rate=16000';
  static const String _voiceName = 'Aoede';
  static const Duration _connectTimeout = Duration(seconds: 10);
  static const Duration _setupTimeout = Duration(seconds: 10);
  static const AssistantException _cancelled = AssistantException('Connection cancelled.');

  final void Function(List<GeminiToolCall> calls) onToolCalls;
  final VoidCallback onTurnComplete;

  /// One chunk of Gemini's spoken reply, 24 kHz mono PCM16.
  final void Function(Uint8List pcm16) onAudio;

  /// The user spoke over the reply; drop what is still playing.
  final VoidCallback onInterrupted;

  /// Session ended by the server. [error] is null when it can simply reconnect.
  final void Function(String? error) onClosed;

  final String endpoint;

  WebSocket? _ws;
  StreamSubscription? _sub;
  Completer<void>? _setup;
  bool _ready = false;
  int _generation = 0;
  String? _resumptionHandle;

  bool get isReady => _ready;

  /// Opens a session and waits until Gemini accepts the setup.
  Future<void> connect({
    required String apiKey,
    required String model,
    required String systemInstruction,
    required List<Map<String, dynamic>> functionDeclarations,
  }) async {
    final config = (
      apiKey: apiKey,
      model: model,
      systemInstruction: systemInstruction,
      functionDeclarations: functionDeclarations,
    );
    try {
      await _open(config);
    } on AssistantException catch (e) {
      // A stale resumption handle fails setup; retry once as a new session.
      if (identical(e, _cancelled) || _resumptionHandle == null) rethrow;
      _resumptionHandle = null;
      await _open(config);
    }
  }

  Future<void> _open(
      ({
        String apiKey,
        String model,
        String systemInstruction,
        List<Map<String, dynamic>> functionDeclarations,
      }) config) async {
    _closeSocket();
    final generation = ++_generation;

    final connecting = WebSocket.connect(
      endpoint,
      headers: {'x-goog-api-key': config.apiKey},
    );
    final WebSocket ws;
    try {
      ws = await connecting.timeout(_connectTimeout);
    } on TimeoutException {
      // Close the socket if it still opens after we gave up.
      unawaited(connecting.then((late) => late.close(), onError: (_) {}));
      throw const AssistantException('Gemini did not respond. Check your internet.');
    } on SocketException {
      throw const AssistantException('No internet connection.');
    } on WebSocketException catch (e) {
      throw AssistantException('Could not connect to Gemini: ${e.message}');
    }

    if (generation != _generation) {
      unawaited(ws.close());
      throw _cancelled;
    }

    final setup = Completer<void>();
    _ws = ws..pingInterval = const Duration(seconds: 20);
    _setup = setup;
    _sub = ws.listen(
      (raw) => _onMessage(raw, generation),
      onError: (Object e) => _onEnd(generation, 'Connection error: $e'),
      onDone: () => _onEnd(generation, _closeMessage(ws)),
      cancelOnError: true,
    );

    _send({
      'setup': {
        'model': config.model,
        'generationConfig': {
          'responseModalities': ['AUDIO'],
          'speechConfig': {
            'voiceConfig': {
              'prebuiltVoiceConfig': {'voiceName': _voiceName},
            },
          },
        },
        'systemInstruction': {
          'parts': [
            {'text': config.systemInstruction},
          ],
        },
        'tools': [
          {'functionDeclarations': config.functionDeclarations},
        ],
        'contextWindowCompression': {'slidingWindow': {}},
        'sessionResumption': {
          if (_resumptionHandle != null) 'handle': _resumptionHandle,
        },
      },
    });

    try {
      await setup.future.timeout(_setupTimeout);
    } catch (e) {
      // Only close if no newer connection replaced this one.
      if (generation == _generation) {
        _generation++;
        _closeSocket();
      }
      if (e is TimeoutException) {
        throw const AssistantException('Gemini did not respond. Check your internet.');
      }
      rethrow;
    }
  }

  /// Streams one chunk of 16 kHz mono PCM16 mic audio.
  void sendAudio(Uint8List pcm16) {
    if (!_ready || pcm16.isEmpty) return;
    _send({
      'realtimeInput': {
        'audio': {'mimeType': _audioMimeType, 'data': base64Encode(pcm16)},
      },
    });
  }

  /// Mic turned off; lets Gemini finish the user's turn now.
  void sendAudioStreamEnd() {
    if (!_ready) return;
    _send({
      'realtimeInput': {'audioStreamEnd': true},
    });
  }

  void sendToolResponses(List<Map<String, dynamic>> responses) {
    if (!_ready || responses.isEmpty) return;
    _send({
      'toolResponse': {'functionResponses': responses},
    });
  }

  /// Closes the session without calling [onClosed].
  void close() {
    _generation++;
    final setup = _setup;
    _closeSocket();
    if (setup != null && !setup.isCompleted) {
      setup.completeError(_cancelled);
    }
  }

  void _onMessage(dynamic raw, int generation) {
    if (generation != _generation) return;
    final Map<String, dynamic> json;
    try {
      final text = raw is String ? raw : utf8.decode(raw as List<int>);
      json = jsonDecode(text) as Map<String, dynamic>;
    } catch (e) {
      _log('bad message: $e');
      return;
    }

    if (json['setupComplete'] != null) {
      _ready = true;
      if (!(_setup?.isCompleted ?? true)) _setup!.complete();
      return;
    }

    final resumption = json['sessionResumptionUpdate'];
    if (resumption is Map && resumption['resumable'] == true) {
      final handle = resumption['newHandle'];
      if (handle is String && handle.isNotEmpty) _resumptionHandle = handle;
    }

    final toolCall = json['toolCall'];
    if (toolCall is Map) {
      final calls = <GeminiToolCall>[];
      for (final call in (toolCall['functionCalls'] as List? ?? const [])) {
        if (call is! Map) continue;
        final args = call['args'];
        calls.add(GeminiToolCall(
          (call['id'] as String?) ?? '',
          (call['name'] as String?) ?? '',
          args is Map ? Map<String, dynamic>.from(args) : <String, dynamic>{},
        ));
      }
      if (calls.isNotEmpty) onToolCalls(calls);
    }

    final serverContent = json['serverContent'];
    if (serverContent is Map) {
      _playReplyAudio(serverContent['modelTurn']);
      if (serverContent['interrupted'] == true) onInterrupted();
      if (serverContent['turnComplete'] == true) onTurnComplete();
    }

    // Server will drop this connection soon; reconnect with the resumption handle.
    if (json['goAway'] != null) {
      _log('goAway received');
      _onEnd(generation, null);
    }
  }

  /// Sends each audio part of a reply to [onAudio].
  void _playReplyAudio(dynamic modelTurn) {
    final parts = modelTurn is Map ? modelTurn['parts'] : null;
    if (parts is! List) return;
    for (final part in parts) {
      final inline = part is Map ? part['inlineData'] : null;
      if (inline is! Map) continue;
      final mimeType = inline['mimeType'];
      final data = inline['data'];
      if (mimeType is! String || !mimeType.startsWith('audio/pcm') || data is! String) continue;
      try {
        onAudio(base64Decode(data));
      } on FormatException catch (e) {
        _log('bad reply audio: $e');
      }
    }
  }

  void _onEnd(int generation, String? error) {
    if (generation != _generation) return;
    _generation++;
    final setup = _setup;
    _closeSocket();
    if (setup != null && !setup.isCompleted) {
      setup.completeError(AssistantException(error ?? 'Gemini closed the connection.'));
      return;
    }
    onClosed(error);
  }

  void _send(Map<String, dynamic> message) {
    try {
      _ws?.add(jsonEncode(message));
    } catch (e) {
      _log('send failed: $e');
    }
  }

  void _closeSocket() {
    _ready = false;
    _sub?.cancel();
    _sub = null;
    _ws?.close(WebSocketStatus.normalClosure).catchError((_) {});
    _ws = null;
    _setup = null;
  }

  /// Gemini puts the reason (bad key, unknown model, quota) in the close frame.
  static String? _closeMessage(WebSocket ws) {
    final code = ws.closeCode;
    if (code == null || code == WebSocketStatus.normalClosure) return null;
    final reason = ws.closeReason;
    if (reason != null && reason.isNotEmpty) return reason;
    return 'Gemini closed the connection ($code).';
  }

  static void _log(String message) {
    if (kDebugMode) debugPrint('[GeminiLiveClient] $message');
  }
}
