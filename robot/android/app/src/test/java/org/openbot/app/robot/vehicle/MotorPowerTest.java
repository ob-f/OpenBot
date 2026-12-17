package org.openbot.app.robot.vehicle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MotorPowerTest {
  private static final int SLOW = 128;
  private static final int FAST = 255;

  // Real motor power after the multiplier, 0-1.
  private static double power(float command, int multiplier) {
    return Math.abs(command) * multiplier / 255.0;
  }

  @Test
  public void smallCommand_stillMovesInEveryMode() {
    for (int m : new int[] {SLOW, 192, FAST}) {
      Control c = MotorPower.compensate(new Control(0.15f, -0.15f), m, 0, false);
      assertTrue(power(c.getLeft(), m) >= MotorPower.MIN_POWER - 1e-6);
      assertTrue(c.getRight() < 0);
    }
  }

  @Test
  public void fullCommand_staysFull() {
    Control c = MotorPower.compensate(new Control(1f, -1f), SLOW, 0, false);
    assertEquals(1f, c.getLeft(), 1e-6);
    assertEquals(-1f, c.getRight(), 1e-6);
  }

  @Test
  public void tinyCommand_keepsWheelStill() {
    Control c = MotorPower.compensate(new Control(0.05f, 0f), FAST, 0, false);
    assertEquals(0f, c.getLeft(), 0);
    assertEquals(0f, c.getRight(), 0);
  }

  @Test
  public void fasterWheel_staysFaster() {
    Control c = MotorPower.compensate(new Control(0.8f, 0.4f), FAST, 0, false);
    assertTrue(c.getLeft() > c.getRight());
  }

  @Test
  public void slowMode_belowMinPower_usesFullCommand() {
    assertEquals(1, MotorPower.lift(0.5, 1), 1e-9);
  }

  @Test
  public void spin_usesSamePowerInEveryMode() {
    for (int m : new int[] {SLOW, 192, FAST}) {
      Control c = MotorPower.compensate(new Control(0.3f, -0.3f), m, 0, true);
      double expected = Math.min(MotorPower.SPIN_POWER, m / 255.0);
      assertEquals(expected, power(c.getLeft(), m), 1e-6);
      assertEquals(expected, power(c.getRight(), m), 1e-6);
      assertTrue(c.getRight() < 0);
    }
  }

  @Test
  public void boost_raisesTheFloor() {
    Control plain = MotorPower.compensate(new Control(0.15f, 0.15f), FAST, 0, false);
    Control boosted = MotorPower.compensate(new Control(0.15f, 0.15f), FAST, 0.2, false);
    assertTrue(boosted.getLeft() > plain.getLeft());
    assertTrue(power(boosted.getLeft(), FAST) >= MotorPower.MIN_POWER + 0.2 - 1e-6);
  }

  @Test
  public void forRobot_picksTheTtProfileOnlyForTtTypes() {
    assertEquals(MotorPower.TT, MotorPower.forRobot("RTR_TT"));
    assertEquals(MotorPower.TT, MotorPower.forRobot("RTR_TT2"));
    assertEquals(MotorPower.DEFAULT, MotorPower.forRobot("RTR_520"));
    assertEquals(MotorPower.DEFAULT, MotorPower.forRobot(""));
    assertEquals(MotorPower.DEFAULT, MotorPower.forRobot(null));
  }

  @Test
  public void ttProfile_isGentlerThanDefault() {
    Control tt = MotorPower.compensate(new Control(0.15f, 0.15f), 192, 0, false, MotorPower.TT);
    Control std = MotorPower.compensate(new Control(0.15f, 0.15f), 192, 0, false);
    assertTrue(tt.getLeft() < std.getLeft());
    Control ttSpin = MotorPower.compensate(new Control(0.3f, -0.3f), 192, 0, true, MotorPower.TT);
    Control stdSpin = MotorPower.compensate(new Control(0.3f, -0.3f), 192, 0, true);
    assertTrue(ttSpin.getLeft() < stdSpin.getLeft());
  }

  @Test
  public void limit_leavesCommandsAloneWhenUnderTheCap() {
    Control c = new Control(0.8f, -0.4f);
    assertEquals(c, MotorPower.limit(c, 192, MotorPower.DEFAULT));
  }

  @Test
  public void limit_scalesBothWheelsTogetherKeepingTheirRatio() {
    MotorPower.Profile half = new MotorPower.Profile(0.5, 0.65, 0.85, 0.5);
    Control c = MotorPower.limit(new Control(1f, 0.5f), 255, half);
    assertEquals(0.5f, c.getLeft(), 1e-6);
    assertEquals(0.25f, c.getRight(), 1e-6);
  }

  @Test
  public void spinRamp_growsToFullPower() {
    assertEquals(0, MotorPower.spinRamp(0), 1e-9);
    assertEquals(MotorPower.SPIN_RAMP_PER_S / 2, MotorPower.spinRamp(500), 1e-9);
    assertEquals(
        MotorPower.SPIN_MAX_POWER - MotorPower.SPIN_POWER, MotorPower.spinRamp(10000), 1e-9);
  }
}
