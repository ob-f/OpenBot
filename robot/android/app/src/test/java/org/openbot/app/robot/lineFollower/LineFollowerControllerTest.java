package org.openbot.app.robot.lineFollower;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;
import org.openbot.app.robot.lineFollower.LineFollowerState.StopReason;
import org.openbot.app.robot.vehicle.Control;

public class LineFollowerControllerTest {
  private LineFollowerController controller;

  @Before
  public void setUp() {
    LineSteering steering = new LineSteering();
    steering.apply(new LineFollowerSettings());
    controller = new LineFollowerController(steering);
  }

  private static LineTrackingResult seen(long t) {
    return new LineTrackingResult(
        true, new boolean[] {true, true, true}, new float[3], new float[3], 0, 0, 0, 1, t);
  }

  private static LineTrackingResult seenRight(long t) {
    return new LineTrackingResult(
        true, new boolean[] {true, true, true}, new float[3], new float[3], 80, 60, 0, 1, t);
  }

  private static LineTrackingResult lost(long t) {
    return new LineTrackingResult(
        false, new boolean[3], new float[3], new float[3], 0, 0, Double.NaN, 0, t);
  }

  private void startRunning() {
    controller.onCameraReady();
    assertTrue(controller.start());
  }

  private static boolean isStop(Control c) {
    return c.getLeft() == 0 && c.getRight() == 0;
  }

  @Test
  public void cannotStartBeforeCamera() {
    assertFalse(controller.start());
    assertEquals(LineFollowerState.IDLE, controller.getState());
  }

  @Test
  public void tracking_drivesForward() {
    startRunning();
    Control c = controller.onFrame(seen(0), 1, 0);
    assertTrue(c.getLeft() > 0 && c.getRight() > 0);
    assertEquals(LineFollowerState.TRACKING, controller.getState());
  }

  private static LineTrackingResult seenLeft(long t) {
    return new LineTrackingResult(
        true, new boolean[] {true, true, true}, new float[3], new float[3], -80, -60, 0, 1, t);
  }

  private static LineTrackingResult weak(long t) {
    return new LineTrackingResult(
        true, new boolean[] {false, false, true}, new float[3], new float[3], 80, 0, 0, 0.2, t);
  }

  // Turning right (left wheel faster), then the line is gone.
  private void pivotRight() {
    startRunning();
    Control last = controller.onFrame(seenRight(0), 1, 0);
    assertTrue(last.getLeft() > last.getRight());
    assertTrue(isStop(controller.onFrame(lost(50), 1, 50)));
    assertEquals(LineFollowerState.PIVOTING, controller.getState());
  }

  @Test
  public void lineLost_stopsThenSpinsRight() {
    pivotRight();
    assertTrue(isStop(controller.onFrame(lost(100), 1, 100)));
    long turnAt = 50 + LineFollowerController.PIVOT_STOP_MS;
    Control c = controller.onFrame(lost(turnAt), 1, turnAt);
    assertEquals(1f, c.getLeft(), 1e-6);
    assertEquals(-LineSteering.SPIN_REVERSE_SHARE, c.getRight(), 1e-6);
  }

  @Test
  public void spinning_isReportedOnlyWhileSpinning() {
    pivotRight();
    assertFalse(controller.isSpinning());
    long turnAt = 50 + LineFollowerController.PIVOT_STOP_MS;
    controller.onFrame(lost(turnAt), 1, turnAt);
    assertTrue(controller.isSpinning());
    controller.stop(StopReason.USER);
    assertFalse(controller.isSpinning());
  }

  @Test
  public void lineLost_whileTurningLeft_spinsLeft() {
    startRunning();
    controller.onFrame(seenLeft(0), 1, 0);
    controller.onFrame(lost(50), 1, 50);
    long turnAt = 50 + LineFollowerController.PIVOT_STOP_MS;
    Control c = controller.onFrame(lost(turnAt), 1, turnAt);
    assertEquals(-LineSteering.SPIN_REVERSE_SHARE, c.getLeft(), 1e-6);
    assertEquals(1f, c.getRight(), 1e-6);
  }

  @Test
  public void lowMeanConfidence_alsoStartsTheTurn() {
    startRunning();
    controller.onFrame(seenRight(0), 1, 0);
    // Mean 0.6, 0.4, 0.3, 0.25: the turn starts once it is below 0.3.
    controller.onFrame(weak(50), 1, 50);
    controller.onFrame(weak(100), 1, 100);
    controller.onFrame(weak(150), 1, 150);
    assertEquals(LineFollowerState.TRACKING, controller.getState());
    controller.onFrame(weak(200), 1, 200);
    assertEquals(LineFollowerState.PIVOTING, controller.getState());
  }

  @Test
  public void pivot_endsAsSoonAsTheLineIsSeen() {
    pivotRight();
    controller.onFrame(lost(100), 1, 100);
    // Weak sighting (0.2) keeps turning; a clear one ends the turn at once.
    controller.onFrame(weak(150), 1, 150);
    assertEquals(LineFollowerState.PIVOTING, controller.getState());
    Control c = controller.onFrame(seen(200), 1, 200);
    assertEquals(LineFollowerState.RECOVERING, controller.getState());
    assertTrue(c.getLeft() > 0 && c.getRight() > 0);
  }

  @Test
  public void pivot_endsLineAfterTimeout() {
    pivotRight();
    controller.onFrame(lost(1000), 1, 1000);
    assertEquals(LineFollowerState.PIVOTING, controller.getState());
    long end = 50 + LineFollowerController.PIVOT_TIMEOUT_MS;
    assertTrue(isStop(controller.onFrame(lost(end), 1, end)));
    assertEquals(StopReason.LINE_ENDED, controller.getStopReason());
  }

  @Test
  public void watchdog_endsLineWhilePivoting() {
    pivotRight();
    long now = 50 + LineFollowerController.PIVOT_TIMEOUT_MS;
    assertTrue(controller.check(now, now, true));
    assertEquals(StopReason.LINE_ENDED, controller.getStopReason());
  }

  @Test
  public void lineLostWhileGoingStraight_creepsInsteadOfTurning() {
    startRunning();
    controller.onFrame(seen(0), 1, 0);
    controller.onFrame(lost(50), 1, 50);
    controller.onFrame(lost(100), 1, 100);
    Control c = controller.onFrame(lost(150), 1, 150);
    assertEquals(LineFollowerState.LINE_LOST, controller.getState());
    assertEquals(c.getLeft(), c.getRight(), 1e-6);
  }

  private static LineTrackingResult withCorner(long t, double rowPct, double angleDeg) {
    return new LineTrackingResult(
        true,
        new boolean[] {true, true, true},
        new float[3],
        new float[3],
        0,
        angleDeg,
        -90,
        1,
        t,
        60,
        90,
        160,
        (float) (rowPct * 180),
        -90,
        rowPct);
  }

  private static LineTrackingResult withRightCorner(long t, double rowPct) {
    return new LineTrackingResult(
        true,
        new boolean[] {true, true, true},
        new float[3],
        new float[3],
        0,
        0,
        90,
        1,
        t,
        260,
        90,
        160,
        (float) (rowPct * 180),
        90,
        rowPct);
  }

  private static LineTrackingResult tilted(long t, double angleDeg) {
    return new LineTrackingResult(
        true, new boolean[] {true, true, true}, new float[3], new float[3], 0, angleDeg, 0, 1, t);
  }

  // Straight line, then a left corner reached on three frames in a row.
  private void reachLeftCorner() {
    startRunning();
    controller.onFrame(withCorner(0, 0.85, 0), 1, 0);
    controller.onFrame(withCorner(50, 0.85, 0), 1, 50);
    assertEquals(LineFollowerState.TRACKING, controller.getState());
    Control c = controller.onFrame(withCorner(100, 0.85, 0), 1, 100);
    assertEquals(LineFollowerState.CORNER_TURN, controller.getState());
    assertEquals(c.getLeft(), c.getRight(), 1e-6);
    assertTrue(c.getLeft() > 0);
  }

  // Line on the right but running off to the left (end point on the left).
  private static LineTrackingResult headingLeft(long t) {
    return new LineTrackingResult(
        true,
        new boolean[] {true, true, true},
        new float[3],
        new float[3],
        63,
        0,
        0,
        1,
        t,
        10,
        150,
        Float.NaN,
        Float.NaN,
        Double.NaN,
        Double.NaN,
        -90);
  }

  private long spinTime(long lostAt) {
    return lostAt + LineFollowerController.PIVOT_STOP_MS;
  }

  @Test
  public void lineLost_turnsTowardWhereTheLineWasGoing() {
    startRunning();
    controller.onFrame(headingLeft(0), 1, 0);
    controller.onFrame(lost(50), 1, 50);
    assertEquals(LineFollowerState.PIVOTING, controller.getState());
    Control c = controller.onFrame(lost(spinTime(50)), 1, spinTime(50));
    assertTrue(c.getLeft() < 0 && c.getRight() > 0);
  }

  @Test
  public void lineLostAfterCornerSeen_turnsTowardTheCorner() {
    startRunning();
    controller.onFrame(seenRight(0), 1, 0);
    // Left corner far ahead, then the line on the right side is lost.
    controller.onFrame(withCorner(30, 0.3, 0), 1, 30);
    controller.onFrame(withCorner(50, 0.3, 0), 1, 50);
    controller.onFrame(withCorner(100, 0.3, 0), 1, 100);
    controller.onFrame(seenRight(150), 1, 150);
    controller.onFrame(lost(200), 1, 200);
    assertEquals(LineFollowerState.PIVOTING, controller.getState());
    Control c = controller.onFrame(lost(spinTime(200)), 1, spinTime(200));
    assertTrue(c.getLeft() < 0 && c.getRight() > 0);
  }

  @Test
  public void cornerSeenOnce_stillSetsTheTurnSide() {
    startRunning();
    controller.onFrame(withCorner(0, 0.4, 0), 1, 0);
    // Fast robot: only the corner tip is left, on the other side.
    controller.onFrame(seenRight(50), 1, 50);
    controller.onFrame(lost(100), 1, 100);
    assertEquals(LineFollowerState.PIVOTING, controller.getState());
    Control c = controller.onFrame(lost(spinTime(100)), 1, spinTime(100));
    assertTrue(c.getLeft() < 0 && c.getRight() > 0);
  }

  @Test
  public void knownCornerSide_isKeptUntilTheLineIsFoundAgain() {
    startRunning();
    controller.onFrame(withCorner(0, 0.4, 0), 1, 0);
    controller.onFrame(withCorner(50, 0.4, 0), 1, 50);
    // Long after the corner (well past its memory time) the line is on the right, then gone.
    for (int i = 1; i <= 5; i++) controller.onFrame(seenRight(i * 400 + 50), 1, i * 400 + 50);
    controller.onFrame(lost(2450), 1, 2450);
    assertEquals(LineFollowerState.PIVOTING, controller.getState());
    Control c = controller.onFrame(lost(spinTime(2450)), 1, spinTime(2450));
    assertTrue(c.getLeft() < 0 && c.getRight() > 0);
  }

  @Test
  public void cornerSide_isForgottenAfterASteadyLine() {
    startRunning();
    controller.onFrame(withCorner(0, 0.4, 0), 1, 0);
    controller.onFrame(withCorner(25, 0.4, 0), 1, 25);
    int frames = LineFollowerController.SIDE_FORGET_FRAMES + 2;
    for (int i = 1; i <= frames; i++) controller.onFrame(seenRight(i * 100), 1, i * 100);
    long t = (frames + 1) * 100L;
    controller.onFrame(lost(t), 1, t);
    Control c = controller.onFrame(lost(spinTime(t)), 1, spinTime(t));
    // No corner any more: the line was on the right, so it spins right.
    assertTrue(c.getLeft() > 0 && c.getRight() < 0);
  }

  @Test
  public void oneWrongCornerFrame_doesNotFlipTheTurn() {
    startRunning();
    for (int i = 0; i < 3; i++) controller.onFrame(withCorner(i * 50, 0.5, 0), 1, i * 50);
    controller.onFrame(withRightCorner(150, 0.85), 1, 150);
    assertEquals(LineFollowerState.CORNER_TURN, controller.getState());
    long spinAt =
        150 + LineFollowerController.CORNER_CREEP_MS + LineFollowerController.PIVOT_STOP_MS;
    Control c = controller.onFrame(lost(spinAt), 1, spinAt);
    assertTrue(c.getLeft() < 0 && c.getRight() > 0);
  }

  @Test
  public void cornerAhead_slowsDownSmoothly() {
    startRunning();
    Control far = controller.onFrame(withCorner(0, 0.2, 0), 1, 0);
    controller.onFrame(withCorner(50, 0.5, 0), 1, 50);
    Control near = controller.onFrame(withCorner(100, 0.6, 0), 1, 100);
    assertEquals(LineFollowerState.TRACKING, controller.getState());
    assertTrue(near.getLeft() < far.getLeft());
    assertEquals(1, LineFollowerController.cornerBrake(0.2), 1e-6);
    assertEquals(0.5, LineFollowerController.cornerBrake(0.65), 1e-6);
  }

  @Test
  public void cornerPassedUnderCamera_turnsAtOnce() {
    startRunning();
    controller.onFrame(withCorner(0, 0.5, 0), 1, 0);
    controller.onFrame(withCorner(50, 0.5, 0), 1, 50);
    controller.onFrame(withCorner(100, 0.5, 0), 1, 100);
    assertEquals(LineFollowerState.TRACKING, controller.getState());
    // One frame without the corner is not enough; two in a row are.
    controller.onFrame(tilted(150, 0), 1, 150);
    assertEquals(LineFollowerState.TRACKING, controller.getState());
    controller.onFrame(tilted(200, 0), 1, 200);
    assertEquals(LineFollowerState.CORNER_TURN, controller.getState());
    long spinAt =
        200 + LineFollowerController.CORNER_CREEP_MS + LineFollowerController.PIVOT_STOP_MS;
    Control c = controller.onFrame(tilted(spinAt, 0), 1, spinAt);
    assertTrue(c.getLeft() < 0 && c.getRight() > 0);
  }

  @Test
  public void spinMs_growsWhileSpinning() {
    pivotRight();
    long turnAt = 50 + LineFollowerController.PIVOT_STOP_MS;
    controller.onFrame(lost(turnAt), 1, turnAt);
    controller.onFrame(lost(turnAt + 500), 1, turnAt + 500);
    assertEquals(500, controller.spinMs(turnAt + 500));
  }

  @Test
  public void pivot_ignoresTheOldLineBehind() {
    pivotRight();
    long turnAt = 50 + LineFollowerController.PIVOT_STOP_MS;
    controller.setHeading(0);
    controller.onFrame(lost(turnAt), 1, turnAt);
    // Turned 160 degrees: the line in view is the track it came from.
    controller.setHeading(160);
    controller.onFrame(seen(turnAt + 50), 1, turnAt + 50);
    assertEquals(LineFollowerState.PIVOTING, controller.getState());
    controller.setHeading(60);
    controller.onFrame(seen(turnAt + 100), 1, turnAt + 100);
    assertEquals(LineFollowerState.RECOVERING, controller.getState());
  }

  @Test
  public void cornerTurn_withGyro_waitsUntilTurnedAway() {
    reachLeftCorner();
    long spinAt = 100 + LineFollowerController.CORNER_CREEP_MS + LineFollowerController.PIVOT_STOP_MS;
    controller.setHeading(0);
    controller.onFrame(tilted(spinAt, 0), 1, spinAt);
    // Old line still lined up after 10 degrees: keep turning.
    controller.setHeading(10);
    controller.onFrame(tilted(spinAt + 50, 0), 1, spinAt + 50);
    assertEquals(LineFollowerState.CORNER_TURN, controller.getState());
    controller.setHeading(80);
    controller.onFrame(tilted(spinAt + 100, 10), 1, spinAt + 100);
    assertEquals(LineFollowerState.RECOVERING, controller.getState());
  }

  @Test
  public void seeingALine_restartsTheSpinRamp() {
    pivotRight();
    long turnAt = 50 + LineFollowerController.PIVOT_STOP_MS;
    controller.onFrame(lost(turnAt), 1, turnAt);
    controller.onFrame(weak(turnAt + 500), 1, turnAt + 500);
    assertEquals(0, controller.spinMs(turnAt + 500));
  }

  // Left corner folding back 135 degrees (like a zig-zag point), reached on three frames.
  private long reachSharpLeftCorner() {
    startRunning();
    for (int i = 0; i < 3; i++) {
      LineTrackingResult r =
          new LineTrackingResult(
              true,
              new boolean[] {true, true, true},
              new float[3],
              new float[3],
              0,
              0,
              -90,
              1,
              i * 50L,
              60,
              90,
              160,
              153,
              -135,
              0.85);
      controller.onFrame(r, 1, i * 50L);
    }
    assertEquals(LineFollowerState.CORNER_TURN, controller.getState());
    // Short creep: already stopped where a 90 degree corner would still creep.
    long stopAt = 100 + LineFollowerController.SHARP_CORNER_CREEP_MS;
    assertTrue(isStop(controller.onFrame(lost(stopAt), 1, stopAt)));
    long spinAt = stopAt + LineFollowerController.PIVOT_STOP_MS;
    controller.setHeading(0);
    Control c = controller.onFrame(lost(spinAt), 1, spinAt);
    assertTrue(c.getLeft() < 0 && c.getRight() > 0);
    return spinAt;
  }

  @Test
  public void sharpCorner_shortCreepThenSpin() {
    reachSharpLeftCorner();
    assertTrue(LineFollowerController.SHARP_CORNER_CREEP_MS < LineFollowerController.CORNER_CREEP_MS);
  }

  @Test
  public void sharpCorner_acceptsNewLineAt130Degrees() {
    long spinAt = reachSharpLeftCorner();
    controller.setHeading(130);
    controller.onFrame(tilted(spinAt + 50, -5), 1, spinAt + 50);
    assertEquals(LineFollowerState.RECOVERING, controller.getState());
  }

  @Test
  public void sharpCorner_stillIgnoresTheOldTrack() {
    long spinAt = reachSharpLeftCorner();
    // Turned 160 degrees left; the line 20 degrees further left points straight back.
    controller.setHeading(160);
    controller.onFrame(tilted(spinAt + 50, -20), 1, spinAt + 50);
    assertEquals(LineFollowerState.CORNER_TURN, controller.getState());
  }

  @Test
  public void sharpCorner_spinsCalmNearItsAngle() {
    long spinAt = reachSharpLeftCorner();
    controller.setHeading(40);
    controller.onFrame(lost(spinAt + 300), 1, spinAt + 300);
    assertEquals(300, controller.spinMs(spinAt + 300));
    controller.setHeading(100);
    controller.onFrame(lost(spinAt + 600), 1, spinAt + 600);
    assertEquals(0, controller.spinMs(spinAt + 600));
  }

  @Test
  public void cornerFarAhead_keepsFollowing() {
    startRunning();
    for (int i = 0; i < 5; i++) controller.onFrame(withCorner(i * 50, 0.5, 0), 1, i * 50);
    assertEquals(LineFollowerState.TRACKING, controller.getState());
  }

  @Test
  public void cornerReached_creepsStopsThenSpinsToward() {
    reachLeftCorner();
    long stopAt = 100 + LineFollowerController.CORNER_CREEP_MS;
    assertTrue(isStop(controller.onFrame(tilted(stopAt, 0), 1, stopAt)));
    long spinAt = stopAt + LineFollowerController.PIVOT_STOP_MS;
    Control c = controller.onFrame(tilted(spinAt, 0), 1, spinAt);
    assertTrue(c.getLeft() < 0 && c.getRight() > 0);
    assertEquals(LineFollowerState.CORNER_TURN, controller.getState());
  }

  @Test
  public void cornerTurn_endsWhenNewLineIsLinedUp() {
    reachLeftCorner();
    long spinAt = 100 + LineFollowerController.CORNER_CREEP_MS + LineFollowerController.PIVOT_STOP_MS;
    controller.onFrame(tilted(spinAt, 70), 1, spinAt);
    assertEquals(LineFollowerState.CORNER_TURN, controller.getState());
    Control c = controller.onFrame(tilted(spinAt + 50, 5), 1, spinAt + 50);
    assertEquals(LineFollowerState.RECOVERING, controller.getState());
    assertTrue(c.getLeft() > 0 && c.getRight() > 0);
  }

  @Test
  public void cornerTurn_stopsAfterTimeout() {
    reachLeftCorner();
    long end = 100 + LineFollowerController.CORNER_CREEP_MS + LineFollowerController.PIVOT_STOP_MS
        + LineFollowerController.PIVOT_TIMEOUT_MS;
    assertTrue(isStop(controller.onFrame(lost(end), 1, end)));
    assertEquals(StopReason.LINE_ENDED, controller.getStopReason());
  }

  @Test
  public void lineLostOnStraight_creepsForward() {
    startRunning();
    controller.onFrame(seen(0), 1, 0);
    Control c = controller.onFrame(lost(50), 1, 50);
    assertEquals(LineSteering.SEARCH_SPEED, c.getLeft(), 1e-6);
    assertEquals(LineSteering.SEARCH_SPEED, c.getRight(), 1e-6);
  }

  @Test
  public void lineNeverSeen_staysStill() {
    startRunning();
    assertTrue(isStop(controller.onFrame(lost(0), 1, 0)));
    assertEquals(LineFollowerState.LINE_LOST, controller.getState());
  }

  @Test
  public void restart_forgetsLastSide() {
    startRunning();
    controller.onFrame(seenRight(0), 1, 0);
    controller.stop(StopReason.USER);
    assertTrue(controller.start());
    assertTrue(isStop(controller.onFrame(lost(50), 1, 50)));
  }

  @Test
  public void lineEnds_afterTimeout() {
    startRunning();
    controller.onFrame(seen(0), 1, 0);
    controller.onFrame(lost(50), 1, 50);
    controller.onFrame(lost(300), 1, 300);
    assertEquals(LineFollowerState.LINE_LOST, controller.getState());
    controller.onFrame(lost(600), 1, 50 + LineFollowerController.LINE_LOST_TIMEOUT_MS);
    assertEquals(LineFollowerState.STOPPED, controller.getState());
    assertEquals(StopReason.LINE_ENDED, controller.getStopReason());
    assertTrue(isStop(controller.onFrame(seen(700), 1, 700)));
  }

  @Test
  public void lineBackInTime_recoversWithSlowerSpeed() {
    startRunning();
    Control normal = controller.onFrame(seen(0), 1, 0);
    controller.onFrame(lost(50), 1, 50);
    Control back = controller.onFrame(seen(100), 1, 100);
    assertEquals(LineFollowerState.RECOVERING, controller.getState());
    assertTrue(back.getLeft() < normal.getLeft());
    controller.onFrame(seen(600), 1, 100 + LineFollowerController.RECOVER_RAMP_MS);
    assertEquals(LineFollowerState.TRACKING, controller.getState());
  }

  @Test
  public void watchdog_stopsOnCameraStall() {
    startRunning();
    assertTrue(controller.check(1000, 1000 - LineFollowerController.CAMERA_TIMEOUT_MS - 1, true));
    assertEquals(LineFollowerState.ERROR, controller.getState());
    assertEquals(StopReason.CAMERA_STALLED, controller.getStopReason());
  }

  @Test
  public void watchdog_stopsOnConnectionLoss() {
    startRunning();
    assertTrue(controller.check(1000, 1000, false));
    assertEquals(StopReason.CONNECTION_LOST, controller.getStopReason());
  }

  @Test
  public void watchdog_endsLineWithoutFrames() {
    startRunning();
    controller.onFrame(lost(0), 1, 0);
    assertTrue(controller.check(LineFollowerController.LINE_LOST_TIMEOUT_MS, 400, true));
    assertEquals(StopReason.LINE_ENDED, controller.getStopReason());
  }

  @Test
  public void watchdog_ignoresWhenNotRunning() {
    controller.onCameraReady();
    assertFalse(controller.check(10_000, 0, false));
    assertEquals(LineFollowerState.READY, controller.getState());
  }

  @Test
  public void stoppedAndErrorStates_neverDrive() {
    startRunning();
    controller.stop(StopReason.USER);
    assertEquals(LineFollowerState.STOPPED, controller.getState());
    assertTrue(isStop(controller.onFrame(seen(0), 1, 0)));
    controller.start();
    controller.stop(StopReason.ERROR);
    assertEquals(LineFollowerState.ERROR, controller.getState());
    assertTrue(isStop(controller.onFrame(seen(10), 1, 10)));
  }

  @Test
  public void restartAfterLineEnded_works() {
    startRunning();
    controller.stop(StopReason.LINE_ENDED);
    assertTrue(controller.start());
    assertEquals(LineFollowerState.TRACKING, controller.getState());
    assertEquals(StopReason.NONE, controller.getStopReason());
  }

  @Test
  public void stateFlags() {
    assertTrue(LineFollowerState.LINE_LOST.isRunning());
    assertTrue(LineFollowerState.PIVOTING.isRunning());
    assertTrue(LineFollowerState.CORNER_TURN.isRunning());
    assertTrue(LineFollowerState.RECOVERING.isRunning());
    assertFalse(LineFollowerState.STOPPED.isRunning());
  }
}
