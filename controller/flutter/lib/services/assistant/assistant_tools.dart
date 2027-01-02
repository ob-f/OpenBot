import 'perform_presets.dart';

/// Gemini function declarations and their mapping to robot commands.
class AssistantTools {
  AssistantTools._();

  static const List<String> _speeds = ['S', 'M', 'F'];
  static const List<String> _sides = ['left', 'right', 'stop'];

  static final List<Map<String, dynamic>> declarations = [
    {
      'name': 'drive',
      'description': 'Move the OpenBot rover. r = right motor, l = left motor.',
      'parameters': _object({
        'r': _number('Right motor -1.0 to 1.0'),
        'l': _number('Left motor -1.0 to 1.0'),
        'seconds': _number('Auto-stop after N seconds. Omit for continuous.'),
        'multiplier': _enum(_speeds,
            'Speed tier: S=slow, M=medium, F=fast. Use M when the user does not mention speed.'),
      }, required: [
        'r',
        'l',
        'multiplier'
      ]),
    },
    {
      'name': 'stop',
      'description': 'Stop the robot immediately.',
      'parameters': _object({}),
    },
    {
      'name': 'indicator',
      'description': 'Control turn signal indicators.',
      'parameters': _object({
        'side': _enum(_sides, 'Which indicator, or stop to turn them off.'),
        'seconds': _number('Auto-stop indicator after N seconds. Omit for continuous.'),
      }, required: [
        'side'
      ]),
    },
    {
      'name': 'lights',
      'description': 'Control vehicle headlights (front/back LED brightness).',
      'parameters': _object({
        'percent': _number(
            'Brightness 0-100. Use 0 to turn off. Default 50 when user says on without a level.'),
        'seconds': _number('Auto turn off after N seconds. Omit to leave on until changed.'),
      }, required: [
        'percent'
      ]),
    },
    {
      'name': 'camera',
      'description': 'Switch between front and rear camera.',
      'parameters': _object({}),
    },
    {
      'name': 'perform',
      'description':
          'Whitelist-only: random*, zigzag, Mercedes G-turn (tank spin), draw letter L/I/T/O/P. NOT for plain turn/forward — use drive().',
      'parameters': _object({
        'preset': _enum(PerformPresets.names,
            'g_turn=Mercedes tank spin in place (speech must say G turn); movement requires "random".'),
        'duration': _number('Total seconds. Default 8 if user did not specify.'),
        'multiplier': _enum(_speeds, 'Speed for drive steps. Default M.'),
      }, required: [
        'preset'
      ]),
    },
    {
      'name': 'routine',
      'description': 'Execute a multi-step timed sequence of robot commands.',
      'parameters': _object({
        'steps': {
          'type': 'ARRAY',
          'items': _object({
            'action': _enum(['drive', 'stop', 'indicator', 'lights'], 'Step type.'),
            'r': _number('Right motor -1.0 to 1.0'),
            'l': _number('Left motor -1.0 to 1.0'),
            'multiplier': _enum(_speeds, 'Speed tier for drive steps.'),
            'side': _enum(_sides, 'Indicator side.'),
            'percent': _number('Headlight brightness 0-100'),
            'seconds': _number('How long this step lasts.'),
          }, required: [
            'action'
          ]),
        },
      }, required: [
        'steps'
      ]),
    },
  ];

  /// Turns a Gemini function call into a robot command, or null if unknown.
  static Map<String, dynamic>? toCommand(String name, Map<String, dynamic> args) {
    switch (name) {
      case 'drive':
      case 'stop':
      case 'indicator':
      case 'lights':
      case 'camera':
        return {...args, 'action': name};
      case 'perform':
        final preset = args['preset'];
        final duration = args['duration'];
        final multiplier = args['multiplier'];
        return PerformPresets.buildRoutine(
              preset: preset is String ? preset : null,
              duration: duration is num ? duration : null,
              multiplier: multiplier is String ? multiplier : null,
            ) ??
            {'action': 'stop'};
      case 'routine':
        final steps = args['steps'];
        return {
          'action': 'routine',
          'steps': steps is List
              ? steps.whereType<Map>().map((s) => Map<String, dynamic>.from(s)).toList()
              : <Map<String, dynamic>>[],
        };
      default:
        return null;
    }
  }

  static Map<String, dynamic> _object(Map<String, dynamic> properties,
      {List<String> required = const []}) {
    return {
      'type': 'OBJECT',
      'properties': properties,
      if (required.isNotEmpty) 'required': required,
    };
  }

  static Map<String, dynamic> _number(String description) =>
      {'type': 'NUMBER', 'description': description};

  static Map<String, dynamic> _enum(List<String> values, String description) =>
      {'type': 'STRING', 'enum': values, 'description': description};
}
