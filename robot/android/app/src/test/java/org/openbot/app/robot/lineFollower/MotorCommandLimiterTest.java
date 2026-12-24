package org.openbot.app.robot.lineFollower;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MotorCommandLimiterTest {

  @Test
  public void firstCommand_isSent() {
    assertTrue(new MotorCommandLimiter().shouldSend(0.5f, 0.5f, 0));
  }

  @Test
  public void driveCommands_areRateLimited() {
    MotorCommandLimiter l = new MotorCommandLimiter();
    l.setIntervalMs(60);
    assertTrue(l.shouldSend(0.5f, 0.5f, 0));
    assertFalse(l.shouldSend(0.6f, 0.4f, 30));
    assertTrue(l.shouldSend(0.6f, 0.4f, 60));
  }

  @Test
  public void stop_isSentAtOnce() {
    MotorCommandLimiter l = new MotorCommandLimiter();
    l.setIntervalMs(60);
    l.shouldSend(0.5f, 0.5f, 0);
    assertTrue(l.shouldSend(0, 0, 5));
  }

  @Test
  public void sameCommand_isRepeatedOnlyAfterRepeatTime() {
    MotorCommandLimiter l = new MotorCommandLimiter();
    l.shouldSend(0.5f, 0.5f, 0);
    assertFalse(l.shouldSend(0.5f, 0.5f, 100));
    assertTrue(l.shouldSend(0.5f, 0.5f, MotorCommandLimiter.REPEAT_MS));
  }

  @Test
  public void reset_sendsNextCommandAtOnce() {
    MotorCommandLimiter l = new MotorCommandLimiter();
    l.setIntervalMs(60);
    l.shouldSend(0.5f, 0.5f, 0);
    l.reset();
    assertTrue(l.shouldSend(0.5f, 0.5f, 10));
  }

  @Test
  public void speedLimiter_fullSpeedWhenFastAndQuick() {
    assertEquals(1, SpeedLimiter.scale(25, 50), 1e-9);
    assertEquals(1, SpeedLimiter.scale(20, 0), 1e-9);
  }

  @Test
  public void speedLimiter_slowsOnLowFps() {
    assertEquals(SpeedLimiter.MIN_SCALE, SpeedLimiter.scale(8, 0), 1e-9);
    assertEquals(0.7, SpeedLimiter.scale(14, 0), 1e-9);
  }

  @Test
  public void speedLimiter_slowsOnHighLatency() {
    assertEquals(SpeedLimiter.MIN_SCALE, SpeedLimiter.scale(30, 400), 1e-9);
    assertTrue(SpeedLimiter.scale(30, 150) < 1);
  }

  @Test
  public void speedLimiter_stopsBelowStopFps() {
    assertEquals(0, SpeedLimiter.scale(4.9, 0), 0);
  }
}
