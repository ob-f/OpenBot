package org.openbot.app.robot.lineFollower;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.openbot.app.robot.lineFollower.LineFollowerState.StopReason;
import org.openbot.app.robot.vehicle.Control;

public class LineFollowerControllerTest {
  private static final double LOST = Double.NaN;
  private static final double SPEED = 0.5;
  private static final double TURN = LineFollowerController.TURN_POWER;

  private final LineFollowerController controller = new LineFollowerController();

  private void start() {
    controller.onCameraReady();
    assertTrue(controller.start());
  }

  private Control frame(double position, long nowMs) {
    return controller.onFrame(position, SPEED, nowMs);
  }

  private static void assertWheels(double left, double right, Control c) {
    assertEquals(left, c.getLeft(), 1e-6);
    assertEquals(right, c.getRight(), 1e-6);
  }

  @Test
  public void cannotStartBeforeCamera() {
    assertFalse(controller.start());
    assertEquals(LineFollowerState.IDLE, controller.getState());
  }

  @Test
  public void centredLine_drivesStraightAtTheSetSpeed() {
    start();
    assertWheels(SPEED, SPEED, frame(0, 0));
  }

  @Test
  public void offCentreLine_slowsAndTurns() {
    start();
    assertWheels(SPEED / 2 + TURN / 2, SPEED / 2 - TURN / 2, steady(0.5, 0));
    assertWheels(SPEED / 2 - TURN / 2, SPEED / 2 + TURN / 2, steady(-0.5, 100));
  }

  @Test
  public void lineAtTheEdge_turnsOnTheSpotWithTheSamePowerAtEverySpeed() {
    for (double speed : new double[] {128 / 255.0, 192 / 255.0, 1}) {
      start();
      controller.onFrame(1, speed, 0);
      assertWheels(TURN, -TURN, controller.onFrame(1, speed, 50));
      controller.stop(StopReason.USER);
    }
  }

  @Test
  public void zeroSpeed_neverTurns() {
    start();
    assertWheels(0, 0, controller.onFrame(1, 0, 0));
    assertWheels(0, 0, controller.onFrame(LOST, 0, 50));
  }

  @Test
  public void carSteering_neverStopsTheInnerWheel() {
    controller.setCarSteering(true);
    start();
    double slowest = SPEED * LineFollowerController.CAR_INNER_SHARE;
    assertWheels(SPEED, slowest, steady(1, 200));
    assertWheels(slowest, SPEED, steady(-1, 300));
  }

  // The same position twice, so the line is not moving.
  private Control steady(double position, long nowMs) {
    frame(position, nowMs);
    return frame(position, nowMs + 50);
  }

  @Test
  public void lineComingBackToTheCentre_easesTheTurn() {
    start();
    double turning = steady(0.4, 0).getRight();
    assertTrue(frame(0.35, 100).getRight() > turning + 0.05);
  }

  @Test
  public void lostToASide_turnsThereUntilTheLineIsBack() {
    start();
    frame(-0.5, 0);
    Control c = frame(LOST, 50);
    assertEquals(LineFollowerState.SEARCHING, controller.getState());
    // On the spot, also after a while.
    assertWheels(-TURN, TURN, c);
    assertWheels(-TURN, TURN, frame(LOST, 2000));
    assertWheels(SPEED, SPEED, frame(0, 2050));
    assertEquals(LineFollowerState.TRACKING, controller.getState());
  }

  @Test
  public void side_isKeptWhenACornerLeavesInTheCentre() {
    start();
    frame(0.5, 0);
    frame(0.05, 50);
    Control c = frame(LOST, 100);
    assertTrue(c.getLeft() > c.getRight());
  }

  @Test
  public void side_isForgottenOnASteadyLine() {
    start();
    frame(0.5, 0);
    long later = LineFollowerController.SIDE_MEMORY_MS + 50;
    frame(0, later);
    assertWheels(SPEED, SPEED, frame(LOST, later + 50));
  }

  @Test
  public void lostToASide_stopsAfterTheSearch() {
    start();
    frame(0.5, 0);
    frame(LOST, 50);
    frame(LOST, 49 + LineFollowerController.SEARCH_TIMEOUT_MS);
    assertEquals(LineFollowerState.SEARCHING, controller.getState());
    assertWheels(0, 0, frame(LOST, 50 + LineFollowerController.SEARCH_TIMEOUT_MS));
    assertEquals(StopReason.LINE_ENDED, controller.getStopReason());
  }

  @Test
  public void lostInTheCentre_stopsSoon() {
    start();
    frame(0, 0);
    // One missed frame does not stop the robot.
    assertWheels(SPEED, SPEED, frame(LOST, 50));
    assertWheels(0, 0, frame(LOST, 50 + LineFollowerController.LINE_LOST_TIMEOUT_MS));
    assertEquals(LineFollowerState.STOPPED, controller.getState());
    assertEquals(StopReason.LINE_ENDED, controller.getStopReason());
  }

  @Test
  public void lineNeverSeen_staysStillAndStops() {
    start();
    assertWheels(0, 0, frame(LOST, 0));
    frame(LOST, LineFollowerController.LINE_LOST_TIMEOUT_MS);
    assertEquals(StopReason.LINE_ENDED, controller.getStopReason());
  }

  @Test
  public void restart_forgetsTheLastSide() {
    start();
    frame(0.5, 0);
    controller.stop(StopReason.USER);
    assertTrue(controller.start());
    assertWheels(0, 0, frame(LOST, 50));
  }

  @Test
  public void watchdog_stopsOnCameraStall() {
    start();
    assertFalse(controller.check(300, 0, true));
    assertTrue(controller.check(301, 0, true));
    assertEquals(StopReason.CAMERA_STALLED, controller.getStopReason());
    assertEquals(LineFollowerState.ERROR, controller.getState());
  }

  @Test
  public void watchdog_stopsOnConnectionLoss() {
    start();
    assertTrue(controller.check(0, 0, false));
    assertEquals(StopReason.CONNECTION_LOST, controller.getStopReason());
  }

  @Test
  public void watchdog_endsALongSearch() {
    start();
    frame(0.5, 0);
    frame(LOST, 50);
    long end = 50 + LineFollowerController.SEARCH_TIMEOUT_MS;
    assertFalse(controller.check(end - 1, end - 1, true));
    assertTrue(controller.check(end, end, true));
    assertEquals(StopReason.LINE_ENDED, controller.getStopReason());
  }

  @Test
  public void watchdog_ignoresWhenNotRunning() {
    assertFalse(controller.check(1000, 0, false));
  }

  @Test
  public void stoppedRobot_neverDrivesUntilRestarted() {
    for (StopReason why : StopReason.values()) {
      if (why == StopReason.NONE) continue;
      start();
      controller.stop(why);
      assertFalse(controller.getState().isRunning());
      assertWheels(0, 0, frame(0, 0));
    }
    start();
    assertWheels(SPEED, SPEED, frame(0, 0));
  }
}
