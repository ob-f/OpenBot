package org.openbot.app.robot.lineFollower;

/** Default HSV ranges per colour; CUSTOM uses the user's RGB. */
public enum ColorPreset {
  BLACK(new HsvRange(0, 179, 0, 255, 0, 70)),
  WHITE(new HsvRange(0, 179, 0, 50, 180, 255)),
  RED(new HsvRange(170, 10, 100, 255, 70, 255)),
  GREEN(new HsvRange(40, 85, 80, 255, 50, 255)),
  BLUE(new HsvRange(95, 130, 80, 255, 50, 255)),
  YELLOW(new HsvRange(20, 35, 100, 255, 100, 255)),
  // CUSTOM has no fixed range.
  CUSTOM(null);

  private final HsvRange range;

  ColorPreset(HsvRange range) {
    this.range = range;
  }

  /** Null for CUSTOM. */
  public HsvRange getRange() {
    return range;
  }

  public static ColorPreset fromName(String name) {
    for (ColorPreset preset : values()) {
      if (preset.name().equals(name)) return preset;
    }
    return BLACK;
  }
}
