import 'dart:async';
import 'dart:io';
import 'package:flutter/foundation.dart';
import 'package:flutter_sound/flutter_sound.dart';
import 'package:fluttertoast/fluttertoast.dart';
import 'package:openbot_controller/buttonCommands/buttonCommands.dart';
import 'package:openbot_controller/globals.dart';
import 'package:openbot_controller/screens/driveCommandReducer.dart';
import 'package:openbot_controller/services/assistant/assistant_instructions.dart';
import 'package:openbot_controller/services/assistant/assistant_settings.dart';
import 'package:openbot_controller/services/assistant/assistant_tools.dart';
import 'package:openbot_controller/services/assistant/assistant_voice_player.dart';
import 'package:openbot_controller/services/assistant/gemini_live_client.dart';
import 'package:permission_handler/permission_handler.dart';

enum RealtimeState { idle, listening, processing }

/// Manual controls that take over from voice commands.
enum ManualControl { drive, indicator, lights }

/// Mic → Gemini Live → AI drives the robot from voice.
class RealtimeService {
  RealtimeService._();
  static final RealtimeService instance = RealtimeService._();

  static const int _sampleRate = 16000;
  // About 5 s of audio kept while the session is still connecting.
  static const int _maxPendingAudioBytes = _sampleRate * 2 * 5;
  // A session that closes this soon after opening is treated as a failure.
  static const Duration _minHealthySession = Duration(seconds: 3);

  GeminiLiveClient? _gemini;
  Future<bool>? _connecting;
  DateTime? _connectedAt;
  final List<Uint8List> _pendingAudio = [];
  int _pendingAudioBytes = 0;
  bool _streamEndPending = false;

  final FlutterSoundRecorder _recorder = FlutterSoundRecorder();
  final AssistantVoicePlayer _voice = AssistantVoicePlayer();
  bool _recorderOpened = false;
  StreamController<Uint8List>? _audioCtrl;
  StreamSubscription? _audioSub;
  final List<Uint8List> _audioBatch = [];
  Timer? _batchTimer;
  Timer? _driveTimer; // auto-stops robot after drive(seconds: N)
  Timer? _lightsTimer; // auto-dims lights after lights(seconds: N)
  Timer? _indicatorTimer; // auto-stops indicator after indicator(seconds: N)

  bool _stopping = false;
  // Bumped by every new drive, stop or routine; a running routine ends when it changes.
  int _commandGen = 0;

  RealtimeState _state = RealtimeState.idle;

  VoidCallback? onStateChange;
  VoidCallback? onResponseDone;

  /// Called with brightness 0–100 so the torch button stays in sync.
  void Function(int percent)? onLightsChanged;

  /// Called when the mic is used before a Gemini API key is saved (opens Settings).
  VoidCallback? onApiKeyMissing;

  RealtimeState get state => _state;
  bool get isIdle => _state == RealtimeState.idle;
  bool get isListening => _state == RealtimeState.listening;
  bool get isProcessing => _state == RealtimeState.processing;

  void print(String message) {
    if (kDebugMode) debugPrint('[RealtimeService] $message');
  }

  void _setState(RealtimeState s) {
    _state = s;
    onStateChange?.call();
  }

  Future<bool> _ensureMicPermission() async {
    if (!Platform.isAndroid && !Platform.isIOS) return true;

    var status = await Permission.microphone.status;
    if (status.isGranted) return true;

    // iOS mic: missing permission flag.
    if (!status.isPermanentlyDenied && !status.isRestricted) {
      status = await Permission.microphone.request();
      if (status.isGranted) return true;
    } else if (Platform.isIOS) {
      status = await Permission.microphone.request();
      if (status.isGranted) return true;
      status = await Permission.microphone.status;
      if (status.isGranted) return true;
    }

    print('microphone permission denied: $status');
    if (status.isPermanentlyDenied || status.isRestricted) {
      Fluttertoast.showToast(
        msg: Platform.isIOS
            ? 'Microphone blocked. Open Settings → Openbot Controller → Microphone.'
            : 'Microphone blocked. Enable it in Settings → Apps → OpenBot Controller.',
      );
      await openAppSettings();
    } else {
      Fluttertoast.showToast(
        msg: 'Microphone permission is required for voice control.',
      );
    }
    return false;
  }

  /// Open mic and start streaming (PTT or always-on).
  Future<bool> start() async {
    if (!isIdle) return false;
    _stopping = false;
    _streamEndPending = false;
    print('start requested');
    if ((await AssistantSettings.apiKey()).isEmpty) {
      Fluttertoast.showToast(msg: 'Add your Gemini API key in Settings to use voice control.');
      onApiKeyMissing?.call();
      return false;
    }
    try {
      if (!await _ensureMicPermission()) return false;
      // The user is talking again, so cut off the last reply.
      await _voice.stop();
      await _ensureRecorderOpen();
      await _startMic();
      _setState(RealtimeState.listening);
      unawaited(_connectForMic());
      print('mic started');
      return true;
    } catch (e) {
      print('start failed: $e');
      await _stopMic();
      _setState(RealtimeState.idle);
      return false;
    }
  }

  /// PTT released — send the rest of the audio and end the user's turn.
  Future<void> commitAndStop() async {
    if (isIdle) return;
    print('commitAndStop requested');
    await _stopMic(flush: true);
    final gemini = _gemini;
    if (gemini != null && gemini.isReady) {
      gemini.sendAudioStreamEnd();
    } else {
      _streamEndPending = true;
    }
    _setState(RealtimeState.idle);
  }

  /// Stop mic; optional full backend teardown.
  Future<void> stop({bool disconnectBackend = false}) async {
    if (isIdle) return;
    print('stop requested');
    _stopping = disconnectBackend;
    if (disconnectBackend) _closeSession();
    await _stopMic();
    _clearPendingAudio();
    _setState(RealtimeState.idle);
  }

  /// Pre-connect when the robot connects so the first command is fast.
  Future<void> connectBackend() async {
    print('connectBackend requested');
    _stopping = false;
    if ((await AssistantSettings.apiKey()).isEmpty) return;
    if (!await _ensureSession()) print('pre-connect failed: $_lastError');
  }

  /// Drop the Gemini session when the robot disconnects.
  Future<void> disconnectBackend() async {
    print('disconnectBackend requested');
    _stopping = true;
    _closeSession();
  }

  /// Drops the session so the next start uses the new key or model.
  Future<void> resetSession() async {
    print('resetSession requested');
    _closeSession();
    _gemini = null;
    await _stopListening();
  }

  /// Turns the mic off but leaves running robot commands and timers alone.
  Future<void> _stopListening() async {
    if (isIdle) return;
    await _stopMic();
    _clearPendingAudio();
    _setState(RealtimeState.idle);
  }

  String? _lastError;

  /// Reuses the open session or starts one; false if Gemini is unreachable.
  Future<bool> _ensureSession() {
    if (_gemini?.isReady ?? false) return Future.value(true);
    return _connecting ??= _openSession().whenComplete(() => _connecting = null);
  }

  Future<bool> _openSession() async {
    final apiKey = await AssistantSettings.apiKey();
    if (apiKey.isEmpty) {
      _lastError = 'Add your Gemini API key first.';
      return false;
    }
    final model = await AssistantSettings.model();
    final gemini = _gemini ??= GeminiLiveClient(
      onToolCalls: _onToolCalls,
      onTurnComplete: _onTurnComplete,
      onAudio: _voice.play,
      onInterrupted: () => unawaited(_voice.stop()),
      onClosed: _onSessionClosed,
    );

    print('connecting to Gemini ($model)');
    try {
      await gemini.connect(
        apiKey: apiKey,
        model: model,
        systemInstruction: assistantInstructions,
        functionDeclarations: AssistantTools.declarations,
      );
    } catch (e) {
      _lastError = e is AssistantException ? e.message : '$e';
      print('Gemini connect failed: $_lastError');
      return false;
    }

    // Robot disconnected or settings changed while connecting.
    if (_stopping || !identical(gemini, _gemini)) {
      gemini.close();
      return false;
    }
    print('Gemini session ready');
    _connectedAt = DateTime.now();
    _flushPendingAudio();
    return true;
  }

  /// Connects for an active mic; stops listening if Gemini is unreachable.
  Future<void> _connectForMic() async {
    if (await _ensureSession()) return;
    _clearPendingAudio();
    if (_stopping) return;
    Fluttertoast.showToast(msg: 'Voice control: ${_lastError ?? 'connection failed'}');
    await _stopListening();
  }

  void _closeSession() {
    stopRobot();
    _gemini?.close();
    unawaited(_voice.stop());
    _connectedAt = null;
    _clearPendingAudio();
  }

  void _onSessionClosed(String? error) {
    final connectedAt = _connectedAt;
    _connectedAt = null;
    print('Gemini session closed: ${error ?? 'reconnect needed'}');
    // The user cannot say stop until the session is back, so stop now.
    stopRobot();
    // Idle: the next start() reconnects.
    if (isIdle || _stopping) return;

    final shortLived =
        connectedAt != null && DateTime.now().difference(connectedAt) < _minHealthySession;
    if (error != null || shortLived) {
      Fluttertoast.showToast(msg: 'Voice control: ${error ?? 'connection lost'}');
      unawaited(_stopListening());
      return;
    }
    unawaited(_connectForMic());
  }

  void _onToolCalls(List<GeminiToolCall> calls) {
    final responses = [
      for (final call in calls) {'id': call.id, 'name': call.name, 'response': _runTool(call)},
    ];
    _gemini?.sendToolResponses(responses);
  }

  Map<String, dynamic> _runTool(GeminiToolCall call) {
    try {
      final cmd = AssistantTools.toCommand(call.name, call.args);
      if (cmd == null) return {'error': 'Unknown function: ${call.name}'};
      print('robot command: $cmd');
      _executeCommand(cmd);
      return {'result': 'ok'};
    } catch (e) {
      print('tool ${call.name} failed: $e');
      return {'error': 'Command failed'};
    }
  }

  void _onTurnComplete() {
    if (isProcessing) _setState(RealtimeState.listening);
    onResponseDone?.call();
  }

  void _sendAudio(Uint8List pcm) {
    final gemini = _gemini;
    if (gemini != null && gemini.isReady) {
      gemini.sendAudio(pcm);
      return;
    }
    // Keep the newest audio until the session is ready.
    _pendingAudio.add(pcm);
    _pendingAudioBytes += pcm.length;
    while (_pendingAudioBytes > _maxPendingAudioBytes && _pendingAudio.isNotEmpty) {
      _pendingAudioBytes -= _pendingAudio.removeAt(0).length;
    }
  }

  void _flushPendingAudio() {
    final gemini = _gemini;
    if (gemini == null || !gemini.isReady) return;
    for (final chunk in _pendingAudio) {
      gemini.sendAudio(chunk);
    }
    _pendingAudio.clear();
    _pendingAudioBytes = 0;
    if (_streamEndPending) {
      _streamEndPending = false;
      gemini.sendAudioStreamEnd();
    }
  }

  void _clearPendingAudio() {
    _pendingAudio.clear();
    _pendingAudioBytes = 0;
    _streamEndPending = false;
  }

  /// Positive `seconds` from [m] in milliseconds; null if missing or not positive.
  static Duration? _durationOf(Map<String, dynamic> m) {
    final secs = (m['seconds'] as num?)?.toDouble();
    if (secs == null || secs <= 0) return null;
    return Duration(milliseconds: (secs * 1000).round());
  }

  /// Parses r/l from [m], sends drive JSON.
  void _driveFromMap(Map<String, dynamic> m, {required bool manageAutoStopTimer}) {
    final r = ((m['r'] as num?) ?? 0).toDouble().clamp(-1.0, 1.0);
    final l = ((m['l'] as num?) ?? 0).toDouble().clamp(-1.0, 1.0);
    if (manageAutoStopTimer) _driveTimer?.cancel();
    _sendDriveJsonToRobot(r, l, multiplier: m['multiplier']);
    if (manageAutoStopTimer) {
      final duration = _durationOf(m);
      if (duration != null) {
        _driveTimer = Timer(duration, () => _sendDriveJsonToRobot(0, 0));
      }
    }
  }

  void _sendIndicatorSide(String side) {
    if (side == 'left') {
      ButtonCommands.toLeftIndicator();
    } else if (side == 'right') {
      ButtonCommands.toRightIndicator();
    } else {
      ButtonCommands.toStopIndicator();
    }
  }

  void _applyLightsLevel(int percent) {
    final level = percent.clamp(0, 100);
    ButtonCommands.setLedBrightness(level);
    onLightsChanged?.call(level);
  }

  /// Sends LIGHT:percent; optional `seconds` turns off after N seconds.
  void _lightsFromMap(Map<String, dynamic> m, {required bool scheduleAutoStop}) {
    final percent = ((m['percent'] as num?) ?? 0).round().clamp(0, 100);
    _lightsTimer?.cancel();
    _applyLightsLevel(percent);
    if (scheduleAutoStop) {
      final duration = _durationOf(m);
      if (duration != null && percent > 0) {
        _lightsTimer = Timer(duration, () => _applyLightsLevel(0));
      }
    }
  }

  /// Optional `seconds` schedules INDICATOR_STOP when [scheduleAutoStop] is true.
  void _indicatorFromMap(Map<String, dynamic> m, {required bool scheduleAutoStop}) {
    final side = m['side'] as String? ?? 'stop';
    _indicatorTimer?.cancel();
    _sendIndicatorSide(side);
    if (scheduleAutoStop) {
      final duration = _durationOf(m);
      if (duration != null && side != 'stop') {
        _indicatorTimer = Timer(duration, ButtonCommands.toStopIndicator);
      }
    }
  }

  /// Stops the motors and ends any voice drive or lights timer and routine.
  void stopRobot() {
    _commandGen++;
    _driveTimer?.cancel();
    _lightsTimer?.cancel();
    _sendDriveJsonToRobot(0, 0);
  }

  /// Manual input takes over: ends any routine and the matching voice timer.
  void takeOverManually(ManualControl control) {
    _commandGen++;
    switch (control) {
      case ManualControl.drive:
        _driveTimer?.cancel();
        break;
      case ManualControl.indicator:
        _indicatorTimer?.cancel();
        break;
      case ManualControl.lights:
        _lightsTimer?.cancel();
        break;
    }
  }

  void _applyRoutineStep(Map<String, dynamic> step) {
    switch (step['action'] as String? ?? 'stop') {
      case 'drive':
        _driveFromMap(step, manageAutoStopTimer: false);
        break;
      case 'indicator':
        _indicatorFromMap(step, scheduleAutoStop: false);
        break;
      case 'lights':
        _lightsFromMap(step, scheduleAutoStop: false);
        break;
      default:
        _sendDriveJsonToRobot(0, 0);
        break;
    }
  }

  /// Handle drive / stop / indicator / lights / camera / routine from voice AI.
  void _executeCommand(Map<String, dynamic> cmd) {
    switch (cmd['action'] as String? ?? '') {
      case 'drive':
        _commandGen++;
        _driveFromMap(cmd, manageAutoStopTimer: true);
        break;
      case 'stop':
        stopRobot();
        break;
      case 'indicator':
        _indicatorFromMap(cmd, scheduleAutoStop: true);
        break;
      case 'lights':
        _lightsFromMap(cmd, scheduleAutoStop: true);
        break;
      case 'camera':
        clientSocket?.writeln('{command: SWITCH_CAMERA}');
        break;
      case 'routine':
        final rawSteps = cmd['steps'];
        if (rawSteps is List) _runRoutine(rawSteps.cast<Map<String, dynamic>>());
        break;
    }
  }

  /// Runs routine steps; ends early when any newer command arrives.
  Future<void> _runRoutine(List<Map<String, dynamic>> steps) async {
    final gen = ++_commandGen;
    _driveTimer?.cancel();
    _lightsTimer?.cancel();
    _indicatorTimer?.cancel();

    for (final step in steps) {
      if (gen != _commandGen) return;
      _applyRoutineStep(step);
      final duration = _durationOf(step);
      if (duration != null) await Future.delayed(duration);
    }

    if (gen == _commandGen) {
      _sendDriveJsonToRobot(0, 0);
      ButtonCommands.toStopIndicator();
      _applyLightsLevel(0);
    }
  }

  void _sendDriveJsonToRobot(double r, double l, {dynamic multiplier}) {
    clientSocket?.writeln(driveMessage(r, l, multiplier: multiplier));
    // Keep the manual reducer in step, so its next stop is not skipped as unchanged.
    DriveCommandReducer.lastRight = r;
    DriveCommandReducer.lastLeft = l;
  }

  /// Joystick-style drive text; the iOS robot reads "r:" to ", " and "l:" to "}}".
  @visibleForTesting
  static String driveMessage(double r, double l, {dynamic multiplier}) {
    final right = double.parse(r.toStringAsFixed(2));
    final left = double.parse(l.toStringAsFixed(2));
    final drive = 'driveCmd: {r:$right, l:$left}}';
    final m = multiplier?.toString().trim();
    // Multiplier goes first so the message still ends with "}}".
    if (m == 'S' || m == 'M' || m == 'F') return '{"multiplier":"$m", $drive';
    return '{$drive';
  }

  Future<void> _ensureRecorderOpen() async {
    if (_recorderOpened) return;
    try {
      await _recorder.openRecorder();
      _recorderOpened = true;
    } catch (_) {
      try {
        await _recorder.closeRecorder();
      } catch (_) {}
      try {
        await _recorder.openRecorder();
        _recorderOpened = true;
      } catch (_) {}
    }
  }

  Future<void> _startMic() async {
    _audioCtrl = StreamController<Uint8List>();
    _audioSub = _audioCtrl!.stream.listen((bytes) {
      // Skip mic audio while the reply plays, so Gemini does not hear itself.
      if (bytes.isNotEmpty && !_voice.isSpeaking) _audioBatch.add(bytes);
    });
    _batchTimer = Timer.periodic(
      const Duration(milliseconds: 50),
      (_) => _sendAudioBatch(),
    );
    await _recorder.startRecorder(
      toStream: _audioCtrl!.sink,
      codec: Codec.pcm16,
      sampleRate: _sampleRate,
      numChannels: 1,
    );
  }

  /// Merges the buffered mic chunks and sends them as one message.
  void _sendAudioBatch() {
    if (_audioBatch.isEmpty) return;
    final total = _audioBatch.fold<int>(0, (s, b) => s + b.length);
    final merged = Uint8List(total);
    var offset = 0;
    for (final chunk in _audioBatch) {
      merged.setRange(offset, offset + chunk.length, chunk);
      offset += chunk.length;
    }
    _audioBatch.clear();
    _sendAudio(merged);
  }

  /// [flush] sends the last buffered audio instead of dropping it.
  Future<void> _stopMic({bool flush = false}) async {
    _batchTimer?.cancel();
    _batchTimer = null;
    if (_recorder.isRecording) await _recorder.stopRecorder();
    await _audioSub?.cancel();
    _audioSub = null;
    await _audioCtrl?.close();
    _audioCtrl = null;
    if (flush) _sendAudioBatch();
    _audioBatch.clear();
  }

  /// Open the recorder early so the first PTT tap is faster.
  Future<void> preWarm() async {
    try {
      await _ensureRecorderOpen();
    } catch (_) {}
  }

  /// Release mic and Gemini session when the controller screen goes away.
  Future<void> dispose() async {
    await stop(disconnectBackend: true);
    _closeSession();
    if (_recorderOpened) {
      await _recorder.closeRecorder();
      _recorderOpened = false;
    }
  }
}
