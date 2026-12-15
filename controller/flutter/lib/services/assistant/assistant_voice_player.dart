import 'dart:async';
import 'dart:io';

import 'package:flutter/foundation.dart';
import 'package:flutter_sound/flutter_sound.dart';
import 'package:flutter_webrtc/flutter_webrtc.dart';

/// Plays Gemini's spoken replies on the phone speaker.
class AssistantVoicePlayer {
  /// Gemini Live replies are 24 kHz mono PCM16.
  static const int sampleRate = 24000;
  static const int _bytesPerSecond = sampleRate * 2;
  static const int _bufferSize = 8192;

  /// Echo can still reach the mic just after the last word.
  static const Duration _echoTail = Duration(milliseconds: 300);

  /// Reply volume boost, clipped to the PCM16 range.
  static const double _gain = 2.0;

  final FlutterSoundPlayer _player = FlutterSoundPlayer();
  bool _opened = false;
  bool _playing = false;
  Future<void> _queue = Future.value();
  int _generation = 0;
  DateTime _speakingUntil = DateTime.fromMillisecondsSinceEpoch(0);

  /// True while a reply is playing, so the mic can ignore the speaker.
  bool get isSpeaking => DateTime.now().isBefore(_speakingUntil.add(_echoTail));

  /// Queues one audio chunk; chunks play in the order they arrive.
  void play(Uint8List pcm16) {
    if (pcm16.isEmpty) return;
    final now = DateTime.now();
    final start = _speakingUntil.isAfter(now) ? _speakingUntil : now;
    _speakingUntil = start.add(
      Duration(microseconds: pcm16.length * Duration.microsecondsPerSecond ~/ _bytesPerSecond),
    );
    final generation = _generation;
    final louder = _amplify(pcm16);
    _queue = _queue.then((_) => _feed(louder, generation));
  }

  /// Cuts the current reply off, e.g. when the user starts talking.
  Future<void> stop() async {
    _generation++;
    _speakingUntil = DateTime.fromMillisecondsSinceEpoch(0);
    _queue = Future.value();
    if (!_playing) return;
    _playing = false;
    try {
      await _player.stopPlayer();
    } catch (e) {
      _log('stop failed: $e');
    }
  }

  Future<void> _feed(Uint8List pcm16, int generation) async {
    if (generation != _generation) return;
    try {
      await _ensurePlaying();
      if (generation != _generation) return;
      await _player.feedUint8FromStream(pcm16);
    } catch (e) {
      _log('play failed: $e');
      _playing = false;
    }
  }

  Future<void> _ensurePlaying() async {
    if (!_opened) {
      await _player.openPlayer();
      _opened = true;
    }
    if (_playing) return;
    await _useMediaAudio();
    await _player.startPlayerFromStream(
      codec: Codec.pcm16,
      interleaved: true,
      numChannels: 1,
      sampleRate: sampleRate,
      bufferSize: _bufferSize,
    );
    _playing = true;
  }

  /// Video streaming leaves the phone in quiet voice-chat audio; use loud media audio on the speaker.
  static Future<void> _useMediaAudio() async {
    try {
      if (Platform.isIOS) {
        await Helper.setAppleAudioConfiguration(AppleAudioConfiguration(
          appleAudioCategory: AppleAudioCategory.playAndRecord,
          appleAudioCategoryOptions: {
            AppleAudioCategoryOption.defaultToSpeaker,
            AppleAudioCategoryOption.allowBluetooth,
            AppleAudioCategoryOption.allowBluetoothA2DP,
          },
          appleAudioMode: AppleAudioMode.default_,
        ));
      } else if (Platform.isAndroid) {
        await Helper.setAndroidAudioConfiguration(AndroidAudioConfiguration.media);
      }
    } catch (e) {
      _log('audio setup failed: $e');
    }
  }

  /// Raises the volume of little-endian PCM16 samples.
  static Uint8List _amplify(Uint8List pcm16) {
    final out = Uint8List.fromList(pcm16);
    final samples = ByteData.sublistView(out);
    for (var i = 0; i + 1 < out.length; i += 2) {
      final louder = (samples.getInt16(i, Endian.little) * _gain).round().clamp(-32768, 32767);
      samples.setInt16(i, louder, Endian.little);
    }
    return out;
  }

  static void _log(String message) {
    if (kDebugMode) debugPrint('[AssistantVoicePlayer] $message');
  }
}
