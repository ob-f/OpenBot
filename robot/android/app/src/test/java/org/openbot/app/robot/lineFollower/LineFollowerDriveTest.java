package org.openbot.app.robot.lineFollower;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.openbot.app.robot.lineFollower.LineFollowerState.StopReason;

/** Simulated drives over corners of many angles, on both sides and at several speeds. */
public class LineFollowerDriveTest {
  // Slow, Normal and Fast.
  private static final double[] SPEEDS = {128 / 255.0, 192 / 255.0, 1};
  private static final int[] ANGLES = {0, 30, 60, 90, 105};

  private static void assertFollows(TrackSimulator robot, int cornerDeg, double speed) {
    String name = cornerDeg + " degrees at speed " + speed;
    assertTrue(name, robot.run(cornerDeg, speed));
  }

  @Test
  public void corners_uprightPhone() {
    for (double speed : SPEEDS) {
      for (int angle : ANGLES) {
        assertFollows(new TrackSimulator(), angle, speed);
        assertFollows(new TrackSimulator(), -angle, speed);
      }
    }
  }

  @Test
  public void corners_sidewaysPhone() {
    for (double speed : SPEEDS) {
      for (int angle : ANGLES) {
        for (int side = -1; side <= 1; side += 2) {
          TrackSimulator robot = new TrackSimulator();
          robot.width = 320;
          robot.height = 180;
          robot.fovDeg = 65;
          assertFollows(robot, side * angle, speed);
        }
      }
    }
  }

  @Test
  public void wideRobotAndWideTape_followRightAngles() {
    for (double speed : SPEEDS) {
      TrackSimulator robot = new TrackSimulator();
      robot.wheelTrack = 0.3;
      assertFollows(robot, 90, speed);
      robot = new TrackSimulator();
      robot.tape = 0.05;
      assertFollows(robot, -90, speed);
    }
  }

  @Test
  public void fourWheelDrive_turnsAlthoughSlowWheelsArePulledAlong() {
    // Motors that always turn, and motors that need half power like the 520.
    for (double deadPower : new double[] {0, 0.48}) {
      for (int angle : new int[] {30, 60, 90}) {
        for (int side = -1; side <= 1; side += 2) {
          for (double speed : SPEEDS) {
            TrackSimulator robot = new TrackSimulator();
            robot.width = 320;
            robot.height = 180;
            robot.fovDeg = 65;
            robot.tape = 0.04;
            robot.deadPower = deadPower;
            robot.drag = 0.85;
            robot.slip = 1.5;
            robot.delayFrames = 4;
            assertFollows(robot, side * angle, speed);
          }
        }
      }
    }
  }

  @Test
  public void carSteering_followsGentleCurves() {
    TrackSimulator robot = new TrackSimulator();
    robot.carSteering = true;
    assertFollows(robot, 30, 0.5);
    assertFollows(robot, -30, 0.5);
  }

  @Test
  public void straightLine_doesNotSwing() {
    // Motors that always turn, and motors that need half power like the 520.
    for (double deadPower : new double[] {0, 0.48}) {
      TrackSimulator robot = new TrackSimulator();
      robot.startOffset = 0.03;
      robot.before = 2;
      robot.motorLag = 0.15;
      robot.delayFrames = 3;
      robot.deadPower = deadPower;
      assertFollows(robot, 0, 0.6);
      assertTrue("swing " + robot.swing, robot.swing < 0.01);
    }
  }

  @Test
  public void straightLineEnd_stopsTheRobotThere() {
    for (double speed : SPEEDS) {
      TrackSimulator robot = new TrackSimulator();
      assertFollows(robot, 0, speed);
      assertEquals(StopReason.LINE_ENDED, robot.controller.getStopReason());
      assertTrue("overshoot " + robot.reached, robot.reached < 1.3);
    }
  }
}
