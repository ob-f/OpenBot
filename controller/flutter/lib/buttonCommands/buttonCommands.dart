import 'dart:async';

import '../globals.dart';

/// Which blinker the controller last turned on.
enum IndicatorSide { left, right, off }

/// JSON commands we send to the bot over the socket.
class ButtonCommands {
  static final StreamController<IndicatorSide> _indicatorChanges =
      StreamController<IndicatorSide>.broadcast();

  /// Emits on every indicator command, from buttons or voice.
  static Stream<IndicatorSide> get indicatorChanges => _indicatorChanges.stream;

  static void toSwitchCamera() {
    clientSocket?.writeln("{command: SWITCH_CAMERA}");
  }

  static void toLeftIndicator() {
    clientSocket?.writeln("{command: INDICATOR_LEFT}");
    _indicatorChanges.add(IndicatorSide.left);
  }

  static void toRightIndicator() {
    clientSocket?.writeln("{command: INDICATOR_RIGHT}");
    _indicatorChanges.add(IndicatorSide.right);
  }

  static void toStopIndicator() {
    clientSocket?.writeln("{command: INDICATOR_STOP}");
    _indicatorChanges.add(IndicatorSide.off);
  }

  /// Robot headlights, 0–100 (same as Robot Info slider).
  static void setLedBrightness(int percent) {
    clientSocket?.writeln("LIGHT:${percent.clamp(0, 100)}");
  }
}
