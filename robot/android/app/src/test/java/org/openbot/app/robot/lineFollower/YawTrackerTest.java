package org.openbot.app.robot.lineFollower;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class YawTrackerTest {
  private static final long STEP_NS = 10_000_000L;

  // Feeds one second of a constant gyro rate in 10 ms steps, after the start time.
  private static long turn(YawTracker yaw, float x, float y, float z, long startNs) {
    long t = startNs;
    for (int i = 0; i < 100; i++) {
      t += STEP_NS;
      yaw.onGyro(x, y, z, t);
    }
    return t;
  }

  @Test
  public void noGravity_headingUnknown() {
    YawTracker yaw = new YawTracker();
    yaw.onGyro(0, 0, 1, STEP_NS);
    assertTrue(Double.isNaN(yaw.headingDeg()));
  }

  @Test
  public void turnAroundUpAxis_isCounted() {
    YawTracker yaw = new YawTracker();
    yaw.onGravity(0, 0, 9.8f);
    yaw.onGyro(0, 0, 0, 0);
    turn(yaw, 0, 0, (float) Math.PI / 2, 0);
    assertEquals(90, yaw.headingDeg(), 1e-3);
  }

  @Test
  public void tiltedPhone_onlyUpAxisCounts() {
    YawTracker yaw = new YawTracker();
    // Phone upright: up is the device y axis; turning around x (tilting) is ignored.
    yaw.onGravity(0, 9.8f, 0);
    yaw.onGyro(0, 0, 0, 0);
    long t = turn(yaw, 1, 0, 0, 0);
    assertEquals(0, yaw.headingDeg(), 1e-9);
    turn(yaw, 0, (float) Math.PI, 0, t);
    assertEquals(180, yaw.headingDeg(), 1e-3);
  }

  @Test
  public void longGap_isSkipped() {
    YawTracker yaw = new YawTracker();
    yaw.onGravity(0, 0, 9.8f);
    yaw.onGyro(0, 0, 0, 0);
    yaw.onGyro(0, 0, 1, 2_000_000_000L);
    assertEquals(0, yaw.headingDeg(), 1e-9);
  }
}
