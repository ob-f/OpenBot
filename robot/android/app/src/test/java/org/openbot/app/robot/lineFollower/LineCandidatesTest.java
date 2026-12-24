package org.openbot.app.robot.lineFollower;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class LineCandidatesTest {

  @Test
  public void fullRoi_keepsTheBiggestBlobs() {
    LineCandidates c = new LineCandidates();
    c.clear(320, 180);
    for (int i = 0; i < LineCandidates.MAX_PER_ROI; i++) c.add(0, i, 0, 10 + i, 5);
    c.add(0, 99, 0, 1, 5);
    c.add(0, 100, 0, 500, 5);
    assertEquals(LineCandidates.MAX_PER_ROI, c.count[0]);
    boolean hasBig = false;
    for (int i = 0; i < c.count[0]; i++) {
      if (c.x[0][i] == 100) hasBig = true;
      assertEquals(false, c.x[0][i] == 99);
    }
    assertEquals(true, hasBig);
  }

  @Test
  public void clear_resetsCounts() {
    LineCandidates c = new LineCandidates();
    c.clear(320, 180);
    c.add(1, 5, 5, 50, 5);
    c.clear(640, 360);
    assertEquals(0, c.count[1]);
    assertEquals(640, c.imageWidth);
  }

  @Test
  public void roiRows_followPercentages() {
    LineFollowerSettings s = new LineFollowerSettings();
    int[] top = new int[3];
    int[] bottom = new int[3];
    s.roiRows(180, top, bottom);
    assertArrayEquals(new int[] {142, 106, 70}, top);
    assertArrayEquals(new int[] {164, 128, 92}, bottom);
  }

  @Test
  public void roiCsv_roundTripAndRejectsBadOrder() {
    LineFollowerSettings s = new LineFollowerSettings();
    s.roiFromCsv("90,60,30,10");
    assertEquals("90,60,30,10", s.roiToCsv());
    s.roiFromCsv("30,60,90,10");
    assertEquals("85,65,45,12", s.roiToCsv());
    s.roiFromCsv(null);
    assertEquals("85,65,45,12", s.roiToCsv());
  }
}
