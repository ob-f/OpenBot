package org.openbot.app.robot.lineFollower;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BirdsEyeMapperTest {
  private final double[] out = new double[2];

  @Test
  public void lookingStraightDown_isATopDownView() {
    BirdsEyeMapper m = new BirdsEyeMapper(320, 180, 65, 90);
    assertTrue(m.toGround(159.5, 89.5, out));
    assertEquals(0, out[0], 1e-6);
    assertEquals(0, out[1], 1e-6);
    // Right of centre is to the right, higher in the picture is further ahead.
    assertTrue(m.toGround(260, 40, out));
    assertTrue(out[0] > 0);
    assertTrue(out[1] > 0);
  }

  @Test
  public void level_centreRowIsTheHorizon() {
    BirdsEyeMapper m = new BirdsEyeMapper(320, 180, 65, 0);
    assertFalse(m.toGround(159.5, 89.5, out));
    assertFalse(m.toGround(159.5, 10, out));
    assertTrue(m.toGround(159.5, 170, out));
  }

  @Test
  public void tilted_centreRowHitsTheFloorAtHeightOverTan() {
    BirdsEyeMapper m = new BirdsEyeMapper(320, 180, 65, 30);
    assertTrue(m.toGround(159.5, 89.5, out));
    double expected = BirdsEyeMapper.DEFAULT_HEIGHT_CM / Math.tan(Math.toRadians(30));
    assertEquals(0, out[0], 1e-9);
    assertEquals(expected, out[1], 1e-6);
  }

  @Test
  public void lowerRows_areCloser() {
    BirdsEyeMapper m = new BirdsEyeMapper(320, 180, 65, 15);
    m.toGround(160, 170, out);
    double near = out[1];
    m.toGround(160, 120, out);
    assertTrue(near < out[1]);
  }

  @Test
  public void tiltedStraightLine_staysStraightOnTheFloor() {
    // A floor line parallel to the robot at 5 cm right, seen in perspective.
    BirdsEyeMapper m = new BirdsEyeMapper(320, 180, 65, 30);
    double focal = 160 / Math.tan(Math.toRadians(32.5));
    double[][] pts = new double[3][];
    double[] rows = {160, 130, 100};
    for (int i = 0; i < 3; i++) {
      m.toGround(159.5, rows[i], out);
      double z = out[1];
      // Pixel column of the point (5 cm, z): u = cx + focal * x / depth.
      double dy = (rows[i] - 89.5) / focal;
      double depth =
          BirdsEyeMapper.DEFAULT_HEIGHT_CM
              / (dy * Math.cos(Math.toRadians(30)) + Math.sin(Math.toRadians(30)));
      double u = 159.5 + focal * 5 / depth;
      m.toGround(u, rows[i], out);
      pts[i] = new double[] {out[0], out[1]};
      assertEquals(z, out[1], 1e-6);
    }
    assertEquals(0, LineTracker.fitAngle(pts), 0.01);
    assertEquals(5, pts[0][0], 1e-6);
  }
}
