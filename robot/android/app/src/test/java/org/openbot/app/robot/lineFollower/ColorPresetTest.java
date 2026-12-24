package org.openbot.app.robot.lineFollower;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ColorPresetTest {

  @Test
  public void black_matchesDarkPixelsOnly() {
    HsvRange black = ColorPreset.BLACK.getRange();
    assertTrue(black.contains(100, 30, 20));
    assertFalse(black.contains(100, 30, 200));
  }

  @Test
  public void white_matchesBrightGreyPixelsOnly() {
    HsvRange white = ColorPreset.WHITE.getRange();
    assertTrue(white.contains(0, 10, 240));
    assertFalse(white.contains(0, 200, 240));
    assertFalse(white.contains(0, 10, 50));
  }

  @Test
  public void red_wrapsHue() {
    assertTrue(ColorPreset.RED.getRange().wrapsHue());
  }

  @Test
  public void colours_matchTheirTypicalHue() {
    assertTrue(ColorPreset.GREEN.getRange().contains(60, 200, 200));
    assertTrue(ColorPreset.BLUE.getRange().contains(110, 200, 200));
    assertTrue(ColorPreset.YELLOW.getRange().contains(28, 200, 200));
    assertFalse(ColorPreset.BLUE.getRange().contains(60, 200, 200));
  }

  @Test
  public void fromName_fallsBackToBlack() {
    assertEquals(ColorPreset.RED, ColorPreset.fromName("RED"));
    assertEquals(ColorPreset.BLACK, ColorPreset.fromName("nope"));
    assertEquals(ColorPreset.BLACK, ColorPreset.fromName(null));
  }
}
