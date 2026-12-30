package org.openbot.app.robot.lineFollower;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class LineFollowerSettingsTest {

  @Test
  public void defaultColour_isBlack() {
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
    assertEquals(HsvRange.fromRgb(0, 0, 255), s.activeRange());
  }

  @Test
  public void calibration_replacesTheRangeOfItsColourOnly() {
    HsvRange range = new HsvRange(0, 179, 0, 255, 0, 110);
    LineFollowerSettings s = new LineFollowerSettings();
    s.calibrated.put(ColorPreset.BLACK, range);
    assertEquals(range, s.activeRange());
    s.preset = ColorPreset.RED;
    assertEquals(ColorPreset.RED.getRange(), s.activeRange());
  }

  @Test
  public void newCustomColour_forgetsItsCalibration() {
    LineFollowerSettings s = new LineFollowerSettings();
    s.preset = ColorPreset.CUSTOM;
    s.calibrated.put(ColorPreset.CUSTOM, new HsvRange(0, 179, 0, 255, 0, 110));
    s.setCustomRgb(0, 0, 255);
    assertEquals(HsvRange.fromRgb(0, 0, 255), s.activeRange());
  }
}
