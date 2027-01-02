/// Timed step lists for the perform() tool.
class PerformPresets {
  PerformPresets._();

  static const Set<String> _shapePresets = {
    'g_turn',
    'letter_L',
    'letter_I',
    'letter_T',
    'letter_O',
    'letter_P',
    'zigzag',
  };

  static const Map<String, double> _speedTimeScale = {'S': 1.5, 'M': 1.0, 'F': 0.7};

  static const double _defaultDuration = 8;

  static const Map<String, _Preset> _presets = {
    'movement': _Preset(7.2, [
      {'action': 'drive', 'r': 1.0, 'l': 1.0, 'seconds': 1.0},
      {'action': 'drive', 'r': 1.0, 'l': 0.71, 'seconds': 0.8},
      {'action': 'drive', 'r': 0.71, 'l': 1.0, 'seconds': 0.8},
      {'action': 'drive', 'r': 1.0, 'l': 0.625, 'seconds': 1.0},
      {'action': 'drive', 'r': 0.625, 'l': 1.0, 'seconds': 1.0},
      {'action': 'stop', 'seconds': 0},
      {'action': 'drive', 'r': -1.0, 'l': -1.0, 'seconds': 1.0},
      {'action': 'stop', 'seconds': 0},
      {'action': 'drive', 'r': 1.0, 'l': -1.0, 'seconds': 0.8},
      {'action': 'drive', 'r': -1.0, 'l': 1.0, 'seconds': 0.8},
      {'action': 'stop'},
    ]),
    'lights': _Preset(3.4, [
      {'action': 'lights', 'percent': 25, 'seconds': 0.3},
      {'action': 'lights', 'percent': 50, 'seconds': 0.3},
      {'action': 'lights', 'percent': 75, 'seconds': 0.3},
      {'action': 'lights', 'percent': 100, 'seconds': 0.3},
      {'action': 'lights', 'percent': 0, 'seconds': 0.2},
      {'action': 'lights', 'percent': 100, 'seconds': 0.2},
      {'action': 'lights', 'percent': 0, 'seconds': 0.2},
      {'action': 'lights', 'percent': 100, 'seconds': 0.2},
      {'action': 'lights', 'percent': 25, 'seconds': 0.2},
      {'action': 'lights', 'percent': 50, 'seconds': 0.2},
      {'action': 'lights', 'percent': 75, 'seconds': 0.2},
      {'action': 'lights', 'percent': 100, 'seconds': 0.2},
      {'action': 'lights', 'percent': 75, 'seconds': 0.2},
      {'action': 'lights', 'percent': 50, 'seconds': 0.2},
      {'action': 'lights', 'percent': 25, 'seconds': 0.2},
      {'action': 'lights', 'percent': 0, 'seconds': 0.2},
    ]),
    'indicators': _Preset(3.0, [
      {'action': 'indicator', 'side': 'left', 'seconds': 0.3},
      {'action': 'indicator', 'side': 'stop', 'seconds': 0.2},
      {'action': 'indicator', 'side': 'right', 'seconds': 0.3},
      {'action': 'indicator', 'side': 'stop', 'seconds': 0.2},
      {'action': 'indicator', 'side': 'left', 'seconds': 0.2},
      {'action': 'indicator', 'side': 'right', 'seconds': 0.2},
      {'action': 'indicator', 'side': 'left', 'seconds': 0.2},
      {'action': 'indicator', 'side': 'right', 'seconds': 0.2},
      {'action': 'indicator', 'side': 'left', 'seconds': 0.2},
      {'action': 'indicator', 'side': 'left', 'seconds': 0.2},
      {'action': 'indicator', 'side': 'left', 'seconds': 0.2},
      {'action': 'indicator', 'side': 'right', 'seconds': 0.2},
      {'action': 'indicator', 'side': 'right', 'seconds': 0.2},
      {'action': 'indicator', 'side': 'right', 'seconds': 0.2},
      {'action': 'indicator', 'side': 'stop', 'seconds': 0.2},
    ]),
    'movement_indicators': _Preset(6.0, [
      {'action': 'drive', 'r': 1.0, 'l': 1.0, 'seconds': 1.0},
      {'action': 'stop', 'seconds': 0.05},
      {'action': 'indicator', 'side': 'left', 'seconds': 0.3},
      {'action': 'drive', 'r': 1.0, 'l': 0.71, 'seconds': 1.0},
      {'action': 'stop', 'seconds': 0.05},
      {'action': 'indicator', 'side': 'left', 'seconds': 0.3},
      {'action': 'drive', 'r': 0.625, 'l': 1.0, 'seconds': 1.0},
      {'action': 'stop', 'seconds': 0.05},
      {'action': 'indicator', 'side': 'right', 'seconds': 0.3},
      {'action': 'indicator', 'side': 'stop', 'seconds': 0.2},
      {'action': 'stop'},
    ]),
    'all': _Preset(8.6, [
      {'action': 'lights', 'percent': 100, 'seconds': 0.3},
      {'action': 'drive', 'r': 1.0, 'l': 1.0, 'seconds': 0.8},
      {'action': 'indicator', 'side': 'left', 'seconds': 0.3},
      {'action': 'drive', 'r': 1.0, 'l': 0.71, 'seconds': 0.8},
      {'action': 'lights', 'percent': 50, 'seconds': 0.3},
      {'action': 'drive', 'r': 0.71, 'l': 1.0, 'seconds': 0.8},
      {'action': 'indicator', 'side': 'right', 'seconds': 0.3},
      {'action': 'drive', 'r': 1.0, 'l': 0.625, 'seconds': 0.8},
      {'action': 'drive', 'r': 0.625, 'l': 1.0, 'seconds': 0.8},
      {'action': 'stop', 'seconds': 0},
      {'action': 'drive', 'r': -1.0, 'l': -1.0, 'seconds': 0.8},
      {'action': 'stop', 'seconds': 0},
      {'action': 'drive', 'r': 1.0, 'l': -1.0, 'seconds': 0.8},
      {'action': 'drive', 'r': -1.0, 'l': 1.0, 'seconds': 0.8},
      {'action': 'lights', 'percent': 25, 'seconds': 0.3},
      {'action': 'lights', 'percent': 75, 'seconds': 0.3},
      {'action': 'lights', 'percent': 100, 'seconds': 0.3},
      {'action': 'indicator', 'side': 'left', 'seconds': 0.3},
      {'action': 'indicator', 'side': 'right', 'seconds': 0.3},
      {'action': 'indicator', 'side': 'stop', 'seconds': 0.3},
      {'action': 'lights', 'percent': 0, 'seconds': 0.2},
      {'action': 'stop'},
    ]),
    'zigzag': _Preset(4.0, [
      {'action': 'drive', 'r': 1.0, 'l': 1.0, 'seconds': 0.285},
      {'action': 'drive', 'r': 1.0, 'l': -1.0, 'seconds': 0.215},
      {'action': 'drive', 'r': 1.0, 'l': 1.0, 'seconds': 0.285},
      {'action': 'drive', 'r': -1.0, 'l': 1.0, 'seconds': 0.215},
      {'action': 'drive', 'r': 1.0, 'l': 1.0, 'seconds': 0.285},
      {'action': 'drive', 'r': 1.0, 'l': -1.0, 'seconds': 0.215},
      {'action': 'drive', 'r': 1.0, 'l': 1.0, 'seconds': 0.285},
      {'action': 'drive', 'r': -1.0, 'l': 1.0, 'seconds': 0.215},
      {'action': 'drive', 'r': 1.0, 'l': 1.0, 'seconds': 0.285},
      {'action': 'drive', 'r': 1.0, 'l': -1.0, 'seconds': 0.215},
      {'action': 'drive', 'r': 1.0, 'l': 1.0, 'seconds': 0.285},
      {'action': 'drive', 'r': -1.0, 'l': 1.0, 'seconds': 0.215},
      {'action': 'drive', 'r': 1.0, 'l': 1.0, 'seconds': 0.285},
      {'action': 'drive', 'r': 1.0, 'l': -1.0, 'seconds': 0.215},
      {'action': 'drive', 'r': 1.0, 'l': 1.0, 'seconds': 0.285},
      {'action': 'drive', 'r': -1.0, 'l': 1.0, 'seconds': 0.215},
      {'action': 'stop'},
    ]),
    'g_turn': _Preset(1.0, [
      {'action': 'drive', 'r': 1.0, 'l': -1.0, 'seconds': 1.0},
      {'action': 'stop'},
    ]),
    'letter_L': _Preset(3.0, [
      {'action': 'drive', 'r': 1.0, 'l': 1.0, 'seconds': 1.3},
      {'action': 'stop', 'seconds': 0.15},
      {'action': 'drive', 'r': 1.0, 'l': -1.0, 'seconds': 0.35},
      {'action': 'stop', 'seconds': 0.1},
      {'action': 'drive', 'r': 1.0, 'l': 1.0, 'seconds': 0.7},
      {'action': 'stop'},
    ]),
    'letter_I': _Preset(2.0, [
      {'action': 'drive', 'r': 1.0, 'l': 1.0, 'seconds': 2.0},
      {'action': 'stop'},
    ]),
    'letter_T': _Preset(3.45, [
      {'action': 'drive', 'r': 1.0, 'l': 1.0, 'seconds': 1.0},
      {'action': 'stop', 'seconds': 0.15},
      {'action': 'drive', 'r': -1.0, 'l': -1.0, 'seconds': 0.7},
      {'action': 'stop', 'seconds': 0.1},
      {'action': 'drive', 'r': 1.0, 'l': -1.0, 'seconds': 0.30},
      {'action': 'stop', 'seconds': 0.1},
      {'action': 'drive', 'r': 1.0, 'l': 1.0, 'seconds': 1.0},
      {'action': 'stop'},
    ]),
    'letter_O': _Preset(1.0, [
      {'action': 'drive', 'r': 1.0, 'l': -1.0, 'seconds': 1.0},
      {'action': 'stop'},
    ]),
    'letter_P': _Preset(3.6, [
      {'action': 'drive', 'r': 1.0, 'l': 1.0, 'seconds': 1.15},
      {'action': 'stop', 'seconds': 0.08},
      {'action': 'drive', 'r': -1.0, 'l': 1.0, 'seconds': 0.30},
      {'action': 'stop', 'seconds': 0.08},
      {'action': 'drive', 'r': 1.0, 'l': 1.0, 'seconds': 0.44},
      {'action': 'stop', 'seconds': 0.08},
      {'action': 'drive', 'r': -1.0, 'l': 1.0, 'seconds': 0.30},
      {'action': 'stop', 'seconds': 0.08},
      {'action': 'drive', 'r': 1.0, 'l': 1.0, 'seconds': 0.44},
      {'action': 'stop', 'seconds': 0.08},
      {'action': 'drive', 'r': -1.0, 'l': 1.0, 'seconds': 0.30},
      {'action': 'stop', 'seconds': 0.08},
      {'action': 'drive', 'r': 1.0, 'l': 1.0, 'seconds': 0.44},
      {'action': 'stop'},
    ]),
  };

  static List<String> get names => _presets.keys.toList();

  /// Builds a routine command for [preset], or null if the name is unknown.
  static Map<String, dynamic>? buildRoutine({
    required String? preset,
    num? duration,
    String? multiplier,
  }) {
    final def = _presets[preset];
    if (def == null) return null;

    final m = _speedTimeScale.containsKey(multiplier) ? multiplier! : 'M';
    final double factor;
    if (_shapePresets.contains(preset)) {
      factor =
          (duration != null && duration > 0) ? duration / def.baseSeconds : _speedTimeScale[m]!;
    } else {
      final total = (duration != null && duration > 0) ? duration : _defaultDuration;
      factor = total / def.baseSeconds;
    }

    final steps = def.steps.map((step) {
      final out = Map<String, dynamic>.from(step);
      final seconds = out['seconds'];
      if (seconds is num) {
        final scaled = (seconds * factor * 100).round() / 100;
        out['seconds'] = scaled < 0.05 ? 0.05 : scaled;
      }
      if (out['action'] == 'drive') out['multiplier'] = m;
      return out;
    }).toList();

    return {'action': 'routine', 'steps': steps};
  }
}

class _Preset {
  final double baseSeconds;
  final List<Map<String, Object>> steps;

  const _Preset(this.baseSeconds, this.steps);
}
