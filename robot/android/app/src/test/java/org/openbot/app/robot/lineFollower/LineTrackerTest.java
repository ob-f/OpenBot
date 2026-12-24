package org.openbot.app.robot.lineFollower;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

public class LineTrackerTest {
  private static final int W = 320;
  private static final int H = 180;
  private static final float[] ROI_Y = {153, 117, 81};

  private LineTracker tracker;
  private LineCandidates c;
  private BirdsEyeMapper topDown;

  @Before
  public void setUp() {
    tracker = new LineTracker();
    c = new LineCandidates();
    topDown = new BirdsEyeMapper(W, H, 65, 90);
  }

  /** One blob per ROI at the given x; NaN means no blob in that ROI. */
  private void frame(float bottom, float middle, float top) {
    c.clear(W, H);
    float[] xs = {bottom, middle, top};
    for (int i = 0; i < 3; i++) {
      if (!Float.isNaN(xs[i])) c.add(i, xs[i], ROI_Y[i], 200, 12);
    }
  }

  @Test
  public void centredStraightLine_zeroPositionAndAngle() {
    frame(159.5f, 159.5f, 159.5f);
    LineTrackingResult r = tracker.update(c, topDown, 0);
    assertTrue(r.detected);
    assertEquals(0, r.positionPct, 0.5);
    assertEquals(0, r.angleDeg, 0.5);
    assertEquals(1.0, r.confidence, 1e-9);
  }

  @Test
  public void lineOnTheRight_positivePosition() {
    frame(239.5f, 239.5f, 239.5f);
    LineTrackingResult r = tracker.update(c, topDown, 0);
    assertEquals(50, r.positionPct, 0.5);
  }

  @Test
  public void lineBendingRight_positiveAngle() {
    // Top-down: 36 px right per 36 px forward = 45 degrees.
    frame(160, 196, 232);
    LineTrackingResult r = tracker.update(c, topDown, 0);
    assertEquals(45, r.angleDeg, 0.5);
    assertEquals(0, r.curveDeg, 0.5);
  }

  @Test
  public void curve_isUpperMinusLowerSegmentAngle() {
    frame(160, 160, 196);
    LineTrackingResult r = tracker.update(c, topDown, 0);
    assertEquals(45, r.curveDeg, 0.5);
  }

  @Test
  public void noBlobs_notDetected() {
    frame(Float.NaN, Float.NaN, Float.NaN);
    LineTrackingResult r = tracker.update(c, topDown, 0);
    assertFalse(r.detected);
    assertEquals(0, r.confidence, 0);
  }

  @Test
  public void onlyTopBlob_isNotEnough() {
    frame(Float.NaN, Float.NaN, 160);
    assertFalse(tracker.update(c, topDown, 0).detected);
  }

  @Test
  public void picksBlobNearestToLastPosition() {
    frame(100, 100, 100);
    tracker.update(c, topDown, 0);
    c.clear(W, H);
    c.add(0, 110, ROI_Y[0], 200, 12);
    c.add(0, 300, ROI_Y[0], 900, 12);
    LineTrackingResult r = tracker.update(c, topDown, 33);
    assertEquals(110, r.centroidX[0], 0.01);
  }

  @Test
  public void bigJump_isRejectedWhileRemembered() {
    frame(60, 60, 60);
    tracker.update(c, topDown, 0);
    frame(300, Float.NaN, Float.NaN);
    assertFalse(tracker.update(c, topDown, 33).detected);
  }

  @Test
  public void afterMemoryExpires_newPositionIsAccepted() {
    frame(60, 60, 60);
    tracker.update(c, topDown, 0);
    frame(300, Float.NaN, Float.NaN);
    long later = LineTracker.MEMORY_MS + 1;
    assertTrue(tracker.update(c, topDown, later).detected);
  }

  @Test
  public void upperRoi_followsTheBlobBelow() {
    c.clear(W, H);
    c.add(0, 100, ROI_Y[0], 200, 12);
    c.add(1, 110, ROI_Y[1], 200, 12);
    c.add(1, 250, ROI_Y[1], 200, 12);
    LineTrackingResult r = tracker.update(c, topDown, 0);
    assertEquals(110, r.centroidX[1], 0.01);
    assertEquals(0.8, r.confidence, 1e-9);
  }

  // Line bending right through the zones (x 160, 196, 250) and a dark spot next to the top.
  private LinePath curvedLineWithSpot() {
    byte[] mask = new byte[W * H];
    for (int y = 60; y <= 170; y++) {
      double x;
      if (y >= 153) x = 160;
      else if (y >= 117) x = 160 + (153 - y);
      else x = 196 + (117 - y) * 1.5;
      int xi = (int) Math.round(x);
      LinePathTest.fill(mask, xi - 3, y, Math.min(W - 1, xi + 3), y);
    }
    LinePathTest.fill(mask, 226, 76, 234, 86);
    LinePath path = new LinePath();
    path.set(mask, W, H, 60, 175);
    c.clear(W, H);
    c.add(0, 160, ROI_Y[0], 200, 12, 160, 153);
    c.add(1, 196, ROI_Y[1], 200, 12, 196, 117);
    c.add(2, 250, ROI_Y[2], 200, 12, 250, 81);
    c.add(2, 230, ROI_Y[2], 200, 12, 230, 81);
    return path;
  }

  @Test
  public void upperZone_ignoresDarkSpotNotJoinedToTheLine() {
    LinePath path = curvedLineWithSpot();
    assertEquals(250, tracker.update(c, path, topDown, 0).centroidX[2], 0.01);
  }

  @Test
  public void withoutPath_darkSpotNearTheGuessWins() {
    curvedLineWithSpot();
    assertEquals(230, tracker.update(c, topDown, 0).centroidX[2], 0.01);
  }

  @Test
  public void lTurnAhead_reportsLeftCorner() {
    byte[] mask = new byte[W * H];
    LinePathTest.fill(mask, 158, 88, 162, 170);
    LinePathTest.fill(mask, 60, 88, 162, 92);
    LinePath path = new LinePath();
    path.set(mask, W, H, 60, 175);
    c.clear(W, H);
    c.add(0, 160, ROI_Y[0], 200, 12, 160, 153);
    c.add(1, 160, ROI_Y[1], 200, 12, 160, 117);
    LineTrackingResult r = tracker.update(c, path, topDown, 0);
    assertTrue(r.hasCorner());
    assertEquals(-90, r.cornerTurnDeg, 10);
    assertEquals(0.5, r.cornerRowPct, 0.05);
    assertEquals(-90, r.curveDeg, 10);
    assertEquals(61, r.endX, 3);
  }

  @Test
  public void crossing_isNotACorner() {
    byte[] mask = new byte[W * H];
    LinePathTest.fill(mask, 157, 60, 163, 170);
    LinePathTest.fill(mask, 0, 97, W - 1, 103);
    LinePath path = new LinePath();
    path.set(mask, W, H, 60, 175);
    frame(160, 160, 160);
    LineTrackingResult r = tracker.update(c, path, topDown, 0);
    assertFalse(r.hasCorner());
  }

  private LineTrackingResult barAhead(int barLeft, int barRight) {
    byte[] mask = new byte[W * H];
    LinePathTest.fill(mask, 157, 100, 163, 170);
    LinePathTest.fill(mask, barLeft, 94, barRight, 100);
    LinePath path = new LinePath();
    path.set(mask, W, H, 60, 175);
    c.clear(W, H);
    c.add(0, 160, ROI_Y[0], 200, 7, 160, 153);
    c.add(1, 160, ROI_Y[1], 200, 7, 160, 117);
    return tracker.update(c, path, topDown, 0);
  }

  @Test
  public void tJunction_turnsLeft() {
    LineTrackingResult r = barAhead(40, 280);
    assertTrue(r.hasCorner());
    assertEquals(LineTracker.JUNCTION_TURN_DEG, r.cornerTurnDeg, 1e-9);
    assertEquals(97, r.cornerY, 4);
    assertTrue(r.endPositionPct < 0);
  }

  @Test
  public void rightCorner_isNotAJunction() {
    LineTrackingResult r = barAhead(157, 300);
    assertTrue(r.hasCorner());
    assertTrue(r.cornerTurnDeg > 0);
  }

  @Test
  public void straightLine_hasEndButNoCorner() {
    byte[] mask = new byte[W * H];
    LinePathTest.fill(mask, 158, 60, 162, 170);
    LinePath path = new LinePath();
    path.set(mask, W, H, 60, 175);
    frame(160, 160, 160);
    LineTrackingResult r = tracker.update(c, path, topDown, 0);
    assertFalse(r.hasCorner());
    assertEquals(61, r.endY, 3);
  }

  @Test
  public void thinSeam_isIgnoredOnceTapeWidthIsKnown() {
    frame(160, 160, 160);
    tracker.update(c, topDown, 0);
    c.clear(W, H);
    c.add(0, 150, ROI_Y[0], 40, 3);
    c.add(0, 200, ROI_Y[0], 200, 12);
    assertEquals(200, tracker.update(c, topDown, 50).centroidX[0], 0.01);
  }

  @Test
  public void smallSpeck_isIgnoredOnceTapeWidthIsKnown() {
    frame(160, 160, 160);
    tracker.update(c, topDown, 0);
    c.clear(W, H);
    // As wide as the tape but tiny (a seam crossing): skipped.
    c.add(0, 150, ROI_Y[0], 30, 12);
    c.add(0, 200, ROI_Y[0], 200, 12);
    assertEquals(200, tracker.update(c, topDown, 50).centroidX[0], 0.01);
  }

  @Test
  public void wideSlantedTape_isNotTakenForASpeck() {
    // Wide tape cut by a short zone: area is far below width squared.
    c.clear(W, H);
    c.add(0, 160, ROI_Y[0], 1100, 55);
    tracker.update(c, topDown, 0);
    c.clear(W, H);
    c.add(0, 170, ROI_Y[0], 1000, 60);
    assertTrue(tracker.update(c, topDown, 50).roiFound[0]);
  }

  @Test
  public void fitAngle_needsTwoPoints() {
    assertEquals(0, LineTracker.fitAngle(new double[][] {{5, 5}, null, null}), 0);
  }
}
