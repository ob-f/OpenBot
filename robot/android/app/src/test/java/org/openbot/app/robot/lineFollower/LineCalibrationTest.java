package org.openbot.app.robot.lineFollower;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public class LineCalibrationTest {

  private static boolean contains(HsvRange range, int rgb) {
    int[] hsv = HsvRange.toHsv((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF);
    return range.contains(hsv[0], hsv[1], hsv[2]);
  }

  @Test
  public void range_hasTheLineButNotTheFloor() {
    int[][] pairs = {
      {0x101010, 0xC0C0C0}, // black on light grey
      {0x5A5A5A, 0xAAAAAA}, // black in bright light
      {0x141414, 0x414141}, // black on a dark floor
      {0x201C18, 0x9A6B3C}, // black on wood
      {0xF0F0F0, 0x707070}, // white on grey
      {0xF0F0F0, 0xE6C832}, // white on yellow
      {0xC81E1E, 0xC8C8C8}, // red on grey
      {0xC81E1E, 0x101010}, // red on black
      {0xC81E1E, 0x9A6B3C}, // red on wood
      {0xDCBE28, 0xB47832}, // yellow on wood
      {0x1E3C8C, 0x78A0FA}, // dark blue on light blue
      {0x28A03C, 0xE0E0E0}, // green on white
    };
    for (int[] pair : pairs) {
      String name = String.format("%06X on %06X", pair[0], pair[1]);
      HsvRange range = LineCalibration.between(pair[0], pair[1]);
      assertNotNull(name, range);
      assertTrue(name, contains(range, pair[0]));
      assertFalse(name, contains(range, pair[1]));
    }
  }

  @Test
  public void limit_isHalfwayBetweenLineAndFloor() {
    assertEquals(100, LineCalibration.between(0x282828, 0xA0A0A0).vMax);
    assertEquals(150, LineCalibration.between(0xDCDCDC, 0x505050).vMin);
  }

  @Test
  public void blackLineOnWood_isStillFoundInAShadow() {
    HsvRange range = LineCalibration.between(0x322D28, 0x9A6B3C);
    assertTrue(contains(range, 0x141210));
    assertFalse(contains(range, 0x9A6B3C));
  }

  @Test
  public void alikeColours_areRefused() {
    assertNull(LineCalibration.between(0x808080, 0x808080));
    assertNull(LineCalibration.between(0x646464, 0x787878));
    assertNull(LineCalibration.between(0xC81E1E, 0xC32323));
  }

  @Test
  public void calibration_findsLinesThatTheBlackPresetMisses() {
    // Bright light and a dark floor.
    int[][] pairs = {{0x5A5A5A, 0xAAAAAA}, {0x141414, 0x414141}};
    for (int[] pair : pairs) {
      int[] pixels = new int[101 * 100];
      Arrays.fill(pixels, pair[1]);
      for (int row = 0; row < 100; row++) {
        Arrays.fill(pixels, row * 101 + 71, row * 101 + 80, pair[0]);
      }
      LineDetector detector = new LineDetector();
      assertTrue(Double.isNaN(detector.findLine(pixels, 101, 100)));
      detector.setRange(LineCalibration.between(pair[0], pair[1]));
      assertEquals(0.5, detector.findLine(pixels, 101, 100), 0.02);
    }
  }
}
