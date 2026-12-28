package org.openbot.app.robot.lineFollower;

/** Saved Line Follower settings. Plain data. */
public class LineFollowerSettings {
  public static final int MIN_SPEED_PCT = 20;
  public static final int MAX_SPEED_PCT = 100;
  public static final int SPEED_STEP_PCT = 5;

  public ColorPreset preset = ColorPreset.BLACK;
  // Custom line colour, 0xRRGGBB.
  public int customRgb = 0x000000;
  // Motor power on a straight line, in %.
  private int speedPct = 50;

  public int getSpeedPct() {
    return speedPct;
  }

  public void setSpeedPct(int pct) {
    speedPct = Math.max(MIN_SPEED_PCT, Math.min(MAX_SPEED_PCT, pct));
  }

  public HsvRange activeRange() {
    if (preset != ColorPreset.CUSTOM) return preset.getRange();
    return HsvRange.fromRgb(red(), green(), blue());
  }

  public int red() {
    return (customRgb >> 16) & 0xFF;
  }

  public int green() {
    return (customRgb >> 8) & 0xFF;
  }

  public int blue() {
    return customRgb & 0xFF;
  }

  public void setCustomRgb(int r, int g, int b) {
    customRgb = (clampByte(r) << 16) | (clampByte(g) << 8) | clampByte(b);
  }

  private static int clampByte(int value) {
    return Math.max(0, Math.min(255, value));
  }
}
