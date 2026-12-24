package org.openbot.app.robot.lineFollower;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PidControllerTest {

  @Test
  public void pOnly_isProportional() {
    PidController pid = new PidController(0.5, 0, 0);
    assertEquals(0.25, pid.update(0.5, 0), 1e-9);
    assertEquals(-0.1, pid.update(-0.2, 50), 1e-9);
  }

  @Test
  public void output_isClampedToLimit() {
    PidController pid = new PidController(5, 0, 0);
    pid.setOutputLimit(0.6);
    assertEquals(0.6, pid.update(1, 0), 1e-9);
    assertEquals(-0.6, pid.update(-1, 50), 1e-9);
  }

  @Test
  public void integral_usesRealTimeStep() {
    PidController pid = new PidController(0, 1, 0);
    pid.update(0.5, 0);
    assertEquals(0.05, pid.update(0.5, 100), 1e-9);
    assertEquals(0.15, pid.update(0.5, 300), 1e-9);
  }

  @Test
  public void longGap_isClampedToMaxDt() {
    PidController pid = new PidController(0, 1, 0);
    pid.update(1, 0);
    assertEquals(PidController.MAX_DT_S, pid.update(1, 5000), 1e-9);
  }

  @Test
  public void antiWindup_stopsIntegralWhileSaturated() {
    PidController pid = new PidController(1, 1, 0);
    pid.setOutputLimit(0.5);
    pid.update(1, 0);
    for (int t = 100; t <= 2000; t += 100) pid.update(1, t);
    // Error flips: output follows at once instead of unwinding a big integral.
    assertTrue(pid.update(-1, 2100) < 0);
  }

  @Test
  public void derivative_reactsToChangeAndIsSmoothed() {
    PidController pid = new PidController(0, 0, 0.1);
    pid.update(0, 0);
    // Raw derivative 10/s, smoothed to 5/s, times kd 0.1.
    assertEquals(0.5, pid.update(1, 100), 1e-9);
  }

  @Test
  public void sameTimestamp_repeatsLastOutput() {
    PidController pid = new PidController(1, 0, 0);
    pid.update(0.3, 0);
    assertEquals(0.3, pid.update(0.9, 0), 1e-9);
  }

  @Test
  public void reset_clearsState() {
    PidController pid = new PidController(0, 1, 0);
    pid.update(1, 0);
    pid.update(1, 100);
    pid.reset();
    assertEquals(0, pid.update(1, 200), 1e-9);
  }

  @Test
  public void negativeGains_areTreatedAsZero() {
    PidController pid = new PidController(-1, -1, -1);
    assertEquals(0, pid.update(1, 0), 0);
  }
}
