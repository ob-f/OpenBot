package org.openbot.app.robot.lineFollower;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class LineFollowerSettingsTest {

  @Test
  public void defaults_areBlackColour() {
    LineFollowerSettings s = new LineFollowerSettings();
    assertEquals(ColorPreset.BLACK.getRange(), s.activeRange());
  }

  @Test
  public void customColour_isUsedOnlyWhenCustomIsPicked() {
    LineFollowerSettings s = new LineFollowerSettings();
    s.setCustomRgb(0, 0, 300);
    assertEquals(255, s.blue());
    assertEquals(ColorPreset.BLACK.getRange(), s.activeRange());
    s.preset = ColorPreset.CUSTOM;
    assertEquals(HsvRange.fromRgb(0, 0, 255, s.sensitivity), s.activeRange());
    assertEquals(s.customRgb, s.copy().customRgb);
  }

  @Test
  public void copy_isIndependent() {
    LineFollowerSettings s = new LineFollowerSettings();
    LineFollowerSettings c = s.copy();
    assertNotSame(s, c);
    c.sensitivity = 90;
    assertEquals(LineFollowerSettings.DEFAULT_SENSITIVITY, s.sensitivity);
  }
}
