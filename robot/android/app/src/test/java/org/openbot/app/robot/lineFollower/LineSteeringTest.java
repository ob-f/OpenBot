package org.openbot.app.robot.lineFollower;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;
import org.openbot.app.robot.vehicle.Control;
import org.openbot.app.robot.vehicle.MotorPower;

public class LineSteeringTest {
  private LineSteering steering;
  private LineFollowerSettings s;

  @Before
  public void setUp() {
    s = new LineFollowerSettings();
    steering = new LineSteering();
    steering.apply(s);
  }

  private static LineTrackingResult line(double positionPct, double angleDeg) {
    return line(positionPct, angleDeg, 0);
  }

  private static LineTrackingResult line(double positionPct, double angleDeg, double curveDeg) {
    return new LineTrackingResult(
        true,
        new boolean[] {true, true, true},
        new float[3],
        new float[3],
        positionPct,
        angleDeg,
        curveDeg,
        1,
        0);
  }

  @Test
  public void centredLine_drivesStraightAtBaseSpeed() {
    Control c = steering.compute(line(0, 0), 1, 0);
    assertEquals(0.5f, c.getLeft(), 1e-6);
    assertEquals(0.5f, c.getRight(), 1e-6);
  }

  @Test
  public void lineOnTheRight_turnsRight() {
    Control c = steering.compute(line(40, 0), 1, 0);
    assertTrue(c.getLeft() > c.getRight());
    // 0.3 * 0.4 = 0.12 turn.
    assertEquals(0.62f, c.getLeft(), 1e-6);
    assertEquals(0.38f, c.getRight(), 1e-6);
  }

  @Test
  public void angleTerm_weighsMoreThanPosition() {
    double fromAngle = LineSteering.combinedError(line(0, 30), s.kAngle, s.kPos);
    double fromPosition = LineSteering.combinedError(line(30, 0), s.kAngle, s.kPos);
    assertTrue(fromAngle > fromPosition);
  }

  @Test
  public void lineToTheLeft_turnsLeft() {
    Control c = steering.compute(line(-20, -20), 1, 0);
    assertTrue(c.getRight() > c.getLeft());
  }

  @Test
  public void bigAngle_slowsDown() {
    Control straight = steering.compute(line(0, 0), 1, 0);
    steering.reset();
    Control curve = steering.compute(line(0, 60), 1, 0);
    double straightAvg = (straight.getLeft() + straight.getRight()) / 2.0;
    double curveAvg = (curve.getLeft() + curve.getRight()) / 2.0;
    assertTrue(curveAvg < straightAvg);
  }

  @Test
  public void bendAhead_slowsDownAndSteersEarly() {
    Control c = steering.compute(line(0, 0, 60), 1, 0);
    // Full bend: base 0.5 * (1 - 0.6) = 0.2; look-ahead 0.8 * 0.5 * 50 / 90 turns right.
    assertEquals(0.5 * (1 - LineSteering.CURVE_SLOWDOWN), (c.getLeft() + c.getRight()) / 2.0, 1e-6);
    assertEquals(0.8 * 0.5 * 50 / 90, (c.getLeft() - c.getRight()) / 2.0, 1e-6);
  }

  @Test
  public void lookAhead_growsWithSpeed() {
    LineTrackingResult bend = line(0, 0, 40);
    assertEquals(0.8 * 0.5 * 30 / 90, steering.lookAhead(bend, 1), 1e-9);
    assertEquals(0.8 * 0.2 * 30 / 90, steering.lookAhead(bend, 0.4), 1e-9);
    assertTrue(steering.lookAhead(line(0, 0, -40), 1) < 0);
    assertEquals(0, steering.lookAhead(line(0, 0, Double.NaN), 1), 1e-9);
  }

  @Test
  public void cornerAhead_brakesButDoesNotCutTheCorner() {
    LineTrackingResult corner =
        new LineTrackingResult(
            true,
            new boolean[] {true, true, true},
            new float[3],
            new float[3],
            0,
            0,
            -90,
            1,
            0,
            60,
            90,
            160,
            90,
            -90,
            0.5);
    assertEquals(0, steering.lookAhead(corner, 1), 1e-9);
    Control c = steering.compute(corner, 1, 0);
    assertEquals(0.5 * (1 - LineSteering.CURVE_SLOWDOWN), c.getLeft(), 1e-6);
    assertEquals(c.getLeft(), c.getRight(), 1e-6);
  }

  @Test
  public void smallTurnChange_isSmoothed() {
    steering.compute(line(10, 0), 1, 0);
    Control c = steering.compute(line(20, 0), 1, 50);
    // Turn goes from 0.03 toward 0.06, only half way in one frame.
    assertEquals(0.045, (c.getLeft() - c.getRight()) / 2.0, 1e-6);
  }

  @Test
  public void bigTurnChange_passesAtOnce() {
    steering.compute(line(0, 0), 1, 0);
    Control c = steering.compute(line(0, 30), 1, 50);
    assertEquals(30 / 90.0, (c.getLeft() - c.getRight()) / 2.0, 1e-6);
  }

  @Test
  public void reset_clearsSmoothing() {
    steering.compute(line(10, 0), 1, 0);
    steering.reset();
    Control c = steering.compute(line(20, 0), 1, 50);
    assertEquals(0.06, (c.getLeft() - c.getRight()) / 2.0, 1e-6);
  }

  @Test
  public void smallBend_doesNotSlowDown() {
    Control c = steering.compute(line(0, 0, LineSteering.CURVE_START_DEG), 1, 0);
    assertEquals(0.5f, c.getLeft(), 1e-6);
  }

  @Test
  public void turn_isLimitedByMaxCorrection() {
    s.maxCorrection = 0.2;
    Control c = steering.compute(line(100, 90), 1, 0);
    // Line at the edge: no forward drive; turn capped at 0.2.
    assertEquals(0.2f, c.getLeft(), 1e-6);
    assertEquals(-0.2f, c.getRight(), 1e-6);
  }

  @Test
  public void fullTurn_letsInnerWheelReverse() {
    s.maxCorrection = 1;
    s.minSpeed = 0;
    Control c = steering.compute(line(100, 90), 1, 0);
    assertEquals(-LineSteering.PIVOT_REVERSE, c.getRight(), 1e-6);
    assertTrue(c.getLeft() > 0.9f);
  }

  @Test
  public void search_creepsStraight() {
    Control c = steering.search(0.5);
    assertEquals(LineSteering.SEARCH_SPEED * 0.5, c.getLeft(), 1e-6);
    assertEquals(c.getLeft(), c.getRight(), 1e-6);
  }

  @Test
  public void pivot_spinsOnItsAxis() {
    Control right = steering.pivot(1, 1);
    assertEquals(1f, right.getLeft(), 1e-6);
    assertEquals(-LineSteering.SPIN_REVERSE_SHARE, right.getRight(), 1e-6);
    s.maxSpeed = 0.8;
    Control left = steering.pivot(-1, 0.5);
    assertEquals(-0.4 * LineSteering.SPIN_REVERSE_SHARE, left.getLeft(), 1e-6);
    assertEquals(0.4f, left.getRight(), 1e-6);
  }

  @Test
  public void lastError_isKeptAfterResetAndClearedOnRequest() {
    assertTrue(Double.isNaN(steering.lastError()));
    steering.compute(line(40, 0), 1, 0);
    steering.reset();
    assertEquals(0.12, steering.lastError(), 1e-9);
    steering.clearLastError();
    assertTrue(Double.isNaN(steering.lastError()));
  }

  @Test
  public void speedScale_lowersBaseSpeed() {
    Control c = steering.compute(line(0, 0), 0.4, 0);
    assertEquals(0.2f, c.getLeft(), 1e-6);
  }

  @Test
  public void slowBendAhead_neverStopsBothWheels() {
    s.baseSpeed = 0.3;
    steering.apply(s);
    for (double scale : new double[] {1, 0.6, 0.4}) {
      for (double bend : new double[] {0, 30, 60}) {
        steering.reset();
        Control c = steering.compute(line(13, -5, bend), scale, 0);
        // The outer wheel always turns; only the inner one may be slow in a turn.
        assertTrue(Math.max(c.getLeft(), c.getRight()) >= MotorPower.DEADZONE);
      }
    }
  }

  @Test
  public void zeroSpeedScale_stillStops() {
    Control c = steering.compute(line(0, 0), 0, 0);
    assertEquals(0, c.getLeft(), 1e-6);
    assertEquals(0, c.getRight(), 1e-6);
  }

  @Test
  public void mix_keepsTheTurnAtTopSpeed() {
    Control c = LineSteering.mix(0.9, 0.3, -1, 1);
    assertEquals(1.0f, c.getLeft(), 1e-6);
    assertEquals(0.4f, c.getRight(), 1e-6);
  }

  @Test
  public void mix_respectsMinSpeed() {
    Control c = LineSteering.mix(0.1, 0.6, -0.2, 1);
    assertEquals(0.7f, c.getLeft(), 1e-6);
    assertEquals(-0.2f, c.getRight(), 1e-6);
  }

  @Test
  public void steeringGain_scalesTheTurn() {
    s.steeringGain = 2;
    Control c = steering.compute(line(40, 0), 1, 0);
    assertEquals(0.74f, c.getLeft(), 1e-6);
  }

  @Test
  public void edgeShare_growsTowardThePictureEdge() {
    assertEquals(0, LineSteering.edgeShare(line(40, 0)), 1e-9);
    assertEquals(0.5, LineSteering.edgeShare(line(-60, 0)), 1e-9);
    assertEquals(1, LineSteering.edgeShare(line(95, 0)), 1e-9);
  }

  @Test
  public void lineAtTheEdge_turnsInPlaceWithoutDrivingOn() {
    Control c = steering.compute(line(80, 0), 1, 0);
    // Outer wheel forward, inner wheel backward: turning on the spot.
    assertTrue(c.getLeft() > 0);
    assertTrue(c.getRight() < 0);
  }

  @Test
  public void lineNearEdge_turnsTowardItEvenWhenAngledAway() {
    Control c = steering.compute(line(60, -30), 1, 0);
    assertTrue(c.getLeft() > c.getRight());
  }

  @Test
  public void steeringCsv_roundTripAndClamp() {
    s.kPos = 1.5;
    s.maxFps = 99;
    LineFollowerSettings back = new LineFollowerSettings();
    back.steeringFromCsv(s.steeringToCsv());
    assertEquals(1.5, back.kPos, 1e-9);
    assertEquals(30, back.maxFps);
    back.steeringFromCsv("broken");
    assertEquals(1.5, back.kPos, 1e-9);
  }

  @Test
  public void steeringCsv_readsOldSavesWithPidValues() {
    LineFollowerSettings back = new LineFollowerSettings();
    back.steeringFromCsv("PID,1.0,0.5,0.1,0.6,0.0,0.0,0.3,1.2,0.6,-0.2,1.0,20");
    assertEquals(0.5, back.kPos, 1e-9);
    assertEquals(0.1, back.kD, 1e-9);
    assertEquals(1.2, back.steeringGain, 1e-9);
    assertEquals(20, back.maxFps);
  }
}
