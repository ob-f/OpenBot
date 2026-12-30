package org.openbot.app.robot.lineFollower;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public class LineDetectorTest {
  private static final int WIDTH = 101;
  private static final int HEIGHT = 100;
  private static final int GREY = 0xFF808080;
  private static final int RED = 0xFFDC1E1E;

  private final LineDetector detector = new LineDetector();
  private final int[] pixels = new int[WIDTH * HEIGHT];

  public LineDetectorTest() {
    detector.setRange(ColorPreset.RED.getRange());
    Arrays.fill(pixels, GREY);
  }

  private void rect(int x, int y, int w, int h, int colour) {
    for (int row = y; row < y + h; row++) {
      Arrays.fill(pixels, row * WIDTH + x, row * WIDTH + x + w, colour);
    }
  }

  private double find() {
    return detector.findLine(pixels, WIDTH, HEIGHT);
  }

  @Test
  public void position_goesFromLeftToRight() {
    assertTrue(Double.isNaN(find()));
    rect(46, 0, 9, HEIGHT, RED);
    assertEquals(0, find(), 0.01);
    Arrays.fill(pixels, GREY);
    rect(71, 0, 9, HEIGHT, RED);
    assertEquals(0.5, find(), 0.01);
    Arrays.fill(pixels, GREY);
    rect(21, 0, 9, HEIGHT, RED);
    assertEquals(-0.5, find(), 0.01);
  }

  @Test
  public void coverage_isTheShareOfTheBandInTheLineColour() {
    find();
    assertEquals(0, detector.coverage(), 0);
    rect(40, 0, 20, HEIGHT, RED);
    find();
    assertEquals(20.0 / WIDTH, detector.coverage(), 0.02);
  }

  @Test
  public void everyPreset_findsItsColour() {
    int[] lines = {0xFF101010, 0xFFF5F5F5, RED, 0xFF28A03C, 0xFF2350B4, 0xFFDCBE28};
    for (int i = 0; i < lines.length; i++) {
      ColorPreset preset = ColorPreset.values()[i];
      detector.setRange(preset.getRange());
      rect(71, 0, 9, HEIGHT, lines[i]);
      assertEquals(preset.name(), 0.5, find(), 0.02);
    }
  }

  @Test
  public void customColour_isFound() {
    detector.setRange(HsvRange.fromRgb(0xA0, 0x40, 0xC0));
    rect(71, 0, 9, HEIGHT, 0xFFA040C0);
    assertEquals(0.5, find(), 0.02);
  }

  @Test
  public void redPreset_matchesBothSidesOfTheHueWrap() {
    rect(71, 0, 9, HEIGHT, 0xFFDC143C);
    assertEquals(0.5, find(), 0.02);
    rect(71, 0, 9, HEIGHT, 0xFFDC3C14);
    assertEquals(0.5, find(), 0.02);
  }

  @Test
  public void lineOutsideTheBand_isIgnored() {
    int top = LineDetector.bandTop(HEIGHT);
    int bottom = LineDetector.bandBottom(HEIGHT);
    rect(46, 0, 9, top - 5, RED);
    rect(46, bottom + 5, 9, HEIGHT - bottom - 5, RED);
    assertTrue(Double.isNaN(find()));
  }

  @Test
  public void specksAndCoveredFloor_areNoLine() {
    rect(50, 80, 3, 3, RED);
    assertTrue(Double.isNaN(find()));
    rect(0, 0, WIDTH, HEIGHT, RED);
    assertTrue(Double.isNaN(find()));
  }

  @Test
  public void cornerBar_movesThePositionToItsSide() {
    rect(46, 80, 9, 20, RED);
    rect(46, 74, 55, 6, RED);
    assertTrue(find() > LineFollowerController.SIDE_MIN);
  }

  @Test
  public void twoLines_keepsTheOneItFollowed() {
    rect(66, 0, 9, HEIGHT, RED);
    assertEquals(0.4, find(), 0.01);
    rect(31, 0, 9, HEIGHT, RED);
    assertEquals(0.4, find(), 0.01);
    // After a reset the line closest to the centre wins.
    detector.reset();
    assertEquals(-0.3, find(), 0.01);
  }

  private float[] path() {
    return detector.findPath(pixels, WIDTH, HEIGHT, find());
  }

  // Every point and the line between two points must be on the tape.
  private void assertOnLine(float[] path) {
    for (int i = 2; i < path.length; i += 2) {
      for (int k = 0; k <= 10; k++) {
        int x = Math.round(path[i - 2] + (path[i] - path[i - 2]) * k / 10);
        int y = Math.round(path[i - 1] + (path[i + 1] - path[i - 1]) * k / 10);
        assertEquals("off the line at " + x + ", " + y, RED, pixels[y * WIDTH + x]);
      }
    }
  }

  @Test
  public void path_isTwoPointsOnAStraightLine() {
    assertEquals(0, path().length);
    // Slants to the right going up.
    for (int y = 0; y < HEIGHT; y++) rect(66 - y / 4, y, 9, 1, RED);
    float[] path = path();
    assertOnLine(path);
    assertTrue("points " + path.length / 2, path.length / 2 <= 3);
    assertTrue(path[path.length - 1] < 30);
  }

  @Test
  public void path_hasMorePointsInACurve() {
    // Quarter circle to the right, radius 50.
    for (int y = 0; y < HEIGHT; y++) {
      for (int x = 0; x < WIDTH; x++) {
        double r = Math.hypot(x - 90, y - 80);
        if (y > 80 ? x >= 36 && x <= 44 : r >= 46 && r <= 54) pixels[y * WIDTH + x] = RED;
      }
    }
    float[] path = path();
    assertOnLine(path);
    assertTrue("points " + path.length / 2, path.length / 2 >= 5);
    assertTrue(path[path.length - 2] > 75);
  }

  @Test
  public void path_goesRoundASharpCorner() {
    rect(20, 40, 9, 60, RED);
    rect(20, 40, 81, 9, RED);
    float[] path = path();
    assertOnLine(path);
    assertTrue(path[path.length - 2] > 85);
    assertEquals(44, path[path.length - 1], 2);
  }

  @Test
  public void path_goesStraightOverACrossing() {
    rect(46, 0, 9, HEIGHT, RED);
    rect(0, 45, WIDTH, 9, RED);
    float[] path = path();
    assertOnLine(path);
    assertEquals(50, path[path.length - 2], 2);
    assertTrue(path[path.length - 1] < 30);
  }

  @Test
  public void path_stopsWhereTheLineIsNotClear() {
    rect(46, 60, 9, 40, RED);
    // Too thin to trust.
    rect(50, 0, 1, 60, RED);
    assertTrue(path()[path().length - 1] > 50);
    // Runs into something big in the same colour.
    rect(0, 0, WIDTH, 60, RED);
    assertTrue(path()[path().length - 1] > 45);
  }

  @Test
  public void path_stopsWhereTheLineEnds() {
    rect(46, 60, 9, 40, RED);
    // Another line further up that does not touch it.
    rect(80, 0, 9, 60, RED);
    float[] path = path();
    assertEquals(50, path[path.length - 2], 1);
    assertTrue(path[path.length - 1] > 45);
  }

  @Test
  public void path_doesNotChangeTheFollowedLine() {
    rect(66, 0, 9, HEIGHT, RED);
    double position = find();
    detector.findPath(pixels, WIDTH, HEIGHT, position);
    assertEquals(position, find(), 0);
  }

  @Test
  public void tinyPictures_areSafe() {
    assertTrue(Double.isNaN(detector.findLine(new int[2 * 9], 2, 9)));
    assertTrue(Double.isNaN(detector.findLine(new int[9 * 5], 9, 5)));
  }
}
