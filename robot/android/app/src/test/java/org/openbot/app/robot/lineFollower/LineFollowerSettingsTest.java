package org.openbot.app.robot.lineFollower;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class LineFollowerSettingsTest {

  @Test
  public void defaults_areBlackColourAndHalfSpeed() {
    LineFollowerSettings s = new LineFollowerSettings();
    assertEquals(ColorPreset.BLACK.getRange(), s.activeRange());
    assertEquals(50, s.getSpeedPct());
  }

  @Test
  public void customColour_isUsedOnlyWhenCustomIsPicked() {
    LineFollowerSettings s = new LineFollowerSettings();
    s.setCustomRgb(0, 0, 300);
    assertEquals(255, s.blue());
    assertEquals(ColorPreset.BLACK.getRange(), s.activeRange());
    s.preset = ColorPreset.CUSTOM;
    assertEquals(HsvRange.fromRgb(0, 0, 255), s.activeRange());
  }

  @Test
  public void speed_staysInRange() {
    LineFollowerSettings s = new LineFollowerSettings();
    s.setSpeedPct(0);
    assertEquals(LineFollowerSettings.MIN_SPEED_PCT, s.getSpeedPct());
    s.setSpeedPct(120);
    assertEquals(LineFollowerSettings.MAX_SPEED_PCT, s.getSpeedPct());
  }
}
