package org.openbot.app.robot.lineFollower;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Random;
import org.junit.Test;

public class LineDetectorTest {
  private static final int WIDTH = 64;
  private static final int HEIGHT = 48;
  private static final int[] ROI_TOP = {30, 15, 0};
  private static final int[] ROI_BOTTOM = {48, 30, 15};
  private static final int[] ALL_TOP = {0, 0, 0};
  private static final int[] ALL_BOTTOM = {HEIGHT, HEIGHT, HEIGHT};
  private static final int GREY = 0xFF808080;
  private static final int RED = 0xFFDC1E1E;

  private final LineDetector detector = new LineDetector();
  private final LineCandidates out = new LineCandidates();

  private static int[] frame(int background) {
    int[] pixels = new int[WIDTH * HEIGHT];
    Arrays.fill(pixels, background);
    return pixels;
  }

  private static void rect(int[] pixels, int x, int y, int w, int h, int colour) {
    for (int row = y; row < y + h; row++) {
      Arrays.fill(pixels, row * WIDTH + x, row * WIDTH + x + w, colour);
    }
  }

  private byte[] detect(int[] pixels, ColorPreset preset) {
    detector.setRange(preset.getRange());
    return detector.detect(pixels, WIDTH, HEIGHT);
  }

  private void find(int[] top, int[] bottom, double minArea) {
    detector.findCandidates(top, bottom, minArea, out);
  }

  @Test
  public void redBar_hasExactCentreWidthAndArea() {
    int[] pixels = frame(GREY);
    rect(pixels, 28, 0, 8, HEIGHT, RED);
    byte[] mask = detect(pixels, ColorPreset.RED);
    int left = 0;
    while (mask[left] == 0) left++;
    int right = WIDTH - 1;
    while (mask[right] == 0) right--;
    find(ROI_TOP, ROI_BOTTOM, 20);
    assertEquals(WIDTH, out.imageWidth);
    assertEquals(HEIGHT, out.imageHeight);
    for (int roi = 0; roi < LineCandidates.ROI_COUNT; roi++) {
      int rows = ROI_BOTTOM[roi] - ROI_TOP[roi];
      assertEquals(1, out.count[roi]);
      assertEquals(31.5, out.x[roi][0], 1e-3);
      assertEquals(ROI_TOP[roi] + (rows - 1) / 2.0, out.y[roi][0], 1e-3);
      assertEquals(right - left + 1, out.width[roi][0], 0);
      // The outline runs through the pixel centres.
      assertEquals((right - left) * (rows - 1), out.area[roi][0], 0);
      assertEquals(left, out.seedX[roi][0]);
      assertEquals(ROI_TOP[roi], out.seedY[roi][0]);
    }
  }

  @Test
  public void everyPreset_findsItsColour() {
    int[] lines = {0xFF101010, 0xFFF5F5F5, RED, 0xFF28A03C, 0xFF2350B4, 0xFFDCBE28};
    for (int i = 0; i < lines.length; i++) {
      ColorPreset preset = ColorPreset.values()[i];
      int[] pixels = frame(GREY);
      rect(pixels, 10, 0, 8, HEIGHT, lines[i]);
      detect(pixels, preset);
      find(ROI_TOP, ROI_BOTTOM, 20);
      assertEquals(preset.name(), 1, out.count[0]);
      assertEquals(preset.name(), 13.5, out.x[0][0], 0.5);
    }
  }

  @Test
  public void customColour_isFound() {
    int[] pixels = frame(0xFFF0F0F0);
    rect(pixels, 40, 0, 8, HEIGHT, 0xFFA040C0);
    detector.setRange(HsvRange.fromRgb(0xA0, 0x40, 0xC0, 50));
    detector.detect(pixels, WIDTH, HEIGHT);
    find(ROI_TOP, ROI_BOTTOM, 20);
    assertEquals(1, out.count[0]);
    assertEquals(43.5, out.x[0][0], 0.5);
  }

  @Test
  public void redPreset_matchesBothSidesOfTheHueWrap() {
    int[] pixels = frame(GREY);
    rect(pixels, 8, 0, 8, HEIGHT, 0xFFDC143C);
    rect(pixels, 40, 0, 8, HEIGHT, 0xFFDC3C14);
    detect(pixels, ColorPreset.RED);
    find(ROI_TOP, ROI_BOTTOM, 20);
    assertEquals(2, out.count[0]);
  }

  @Test
  public void flatColour_matchesHsvRange() {
    Random random = new Random(1);
    for (ColorPreset preset : ColorPreset.values()) {
      if (preset == ColorPreset.CUSTOM) continue;
      for (int i = 0; i < 300; i++) {
        int rgb = random.nextInt(0x1000000);
        int[] hsv = HsvRange.toHsv(rgb >> 16, (rgb >> 8) & 0xFF, rgb & 0xFF);
        // Skip colours on the edge of the range, where rounding decides.
        if (nearEdge(preset.getRange(), hsv)) continue;
        byte[] mask = detect(frame(0xFF000000 | rgb), preset);
        boolean expected = preset.getRange().contains(hsv[0], hsv[1], hsv[2]);
        assertEquals(preset + " " + Integer.toHexString(rgb), expected, mask[0] != 0);
      }
    }
  }

  private static boolean nearEdge(HsvRange r, int[] hsv) {
    return Math.abs(hsv[0] - r.hMin) <= 1
        || Math.abs(hsv[0] - r.hMax) <= 1
        || Math.abs(hsv[1] - r.sMin) <= 1
        || Math.abs(hsv[1] - r.sMax) <= 1;
  }

  @Test
  public void wideSmallAndHollowBlobs_areRejected() {
    int[] wide = frame(GREY);
    rect(wide, 0, 32, WIDTH, 10, RED);
    detect(wide, ColorPreset.RED);
    find(ROI_TOP, ROI_BOTTOM, 20);
    assertEquals(0, out.count[0]);

    int[] small = frame(GREY);
    rect(small, 30, 36, 4, 4, RED);
    detect(small, ColorPreset.RED);
    find(ROI_TOP, ROI_BOTTOM, 5);
    assertEquals(1, out.count[0]);
    find(ROI_TOP, ROI_BOTTOM, 100);
    assertEquals(0, out.count[0]);

    int[] diagonal = frame(GREY);
    for (int i = 0; i < 36; i++) rect(diagonal, 10 + i, 6 + i, 3, 1, RED);
    detect(diagonal, ColorPreset.RED);
    find(ALL_TOP, ALL_BOTTOM, 10);
    assertTrue(detector.coverage() > 0);
    assertEquals(0, out.count[0]);
  }

  @Test
  public void hole_countsAsFilledAndHidesBlobsInside() {
    int[] pixels = frame(GREY);
    rect(pixels, 10, 6, 34, 34, RED);
    detect(pixels, ColorPreset.RED);
    find(ALL_TOP, ALL_BOTTOM, 10);
    float area = out.area[0][0];
    rect(pixels, 16, 12, 22, 22, GREY);
    rect(pixels, 23, 19, 8, 8, RED);
    detect(pixels, ColorPreset.RED);
    find(ALL_TOP, ALL_BOTTOM, 10);
    assertEquals(1, out.count[0]);
    assertEquals(area, out.area[0][0], 0);
    assertEquals(26.5, out.x[0][0], 1e-3);
  }

  @Test
  public void openAndClose_removeSpecksAndFillHoles() {
    int[] speck = frame(GREY);
    rect(speck, 20, 20, 1, 1, RED);
    detect(speck, ColorPreset.RED);
    assertEquals(0, detector.coverage(), 0);

    int[] hole = frame(GREY);
    rect(hole, 10, 10, 20, 12, RED);
    rect(hole, 19, 15, 2, 2, GREY);
    byte[] mask = detect(hole, ColorPreset.RED);
    assertTrue(mask[15 * WIDTH + 19] != 0);
    assertTrue(mask[16 * WIDTH + 20] != 0);
  }

  @Test
  public void coverage_isShareOfLinePixels() {
    assertEquals(0, new LineDetector().coverage(), 0);
    detect(frame(GREY), ColorPreset.BLACK);
    find(ROI_TOP, ROI_BOTTOM, 20);
    assertEquals(0, detector.coverage(), 0);
    assertArrayEquals(new int[3], out.count);
    int[] half = frame(GREY);
    rect(half, 0, 0, WIDTH / 2, HEIGHT, RED);
    detect(half, ColorPreset.RED);
    assertEquals(0.5, detector.coverage(), 0.02);
  }

  @Test
  public void sizeChange_andTinyPictures_areSafe() {
    byte[] first = detect(frame(GREY), ColorPreset.BLACK);
    assertSame(first, detect(frame(GREY), ColorPreset.BLACK));
    // Same pixel count, other shape.
    detector.detect(new int[WIDTH * HEIGHT], HEIGHT, WIDTH);
    find(ALL_TOP, new int[] {WIDTH, WIDTH, WIDTH}, 20);
    assertEquals(HEIGHT, out.imageWidth);
    assertNotSame(first, detector.detect(new int[2 * 9], 2, 9));
    find(ALL_TOP, ALL_BOTTOM, 20);
    assertEquals(0, detector.coverage(), 0);
    assertArrayEquals(new int[3], out.count);
  }
}
