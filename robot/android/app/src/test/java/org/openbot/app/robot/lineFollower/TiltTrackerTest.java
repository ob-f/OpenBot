package org.openbot.app.robot.lineFollower;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class TiltTrackerTest {
  private static final float G = 9.81f;

  @Test
  public void noGravityYet_usesDefault() {
    assertEquals(TiltTracker.DEFAULT_DEG, new TiltTracker().tiltDeg(false), 1e-9);
  }

  @Test
  public void uprightPhone_looksLevel() {
    TiltTracker t = new TiltTracker();
    t.onGravity(0, G, 0);
    assertEquals(0, t.tiltDeg(false), 1e-6);
  }

  @Test
  public void phoneFlatOnItsBack_looksStraightDown() {
    TiltTracker t = new TiltTracker();
    t.onGravity(0, 0, G);
    assertEquals(90, t.tiltDeg(false), 1e-6);
  }

  @Test
  public void leaningForward_givesThatAngle() {
    TiltTracker t = new TiltTracker();
    double a = Math.toRadians(30);
    t.onGravity(0, (float) (G * Math.cos(a)), (float) (G * Math.sin(a)));
    assertEquals(30, t.tiltDeg(false), 1e-4);
  }

  @Test
  public void landscapePhone_givesTheSameAngle() {
    TiltTracker t = new TiltTracker();
    double a = Math.toRadians(30);
    t.onGravity((float) (G * Math.cos(a)), 0, (float) (G * Math.sin(a)));
    assertEquals(30, t.tiltDeg(false), 1e-4);
  }

  @Test
  public void frontCamera_looksTheOtherWay() {
    TiltTracker t = new TiltTracker();
    t.onGravity(0, 0, G);
    assertEquals(0, t.tiltDeg(true), 1e-6);
  }

  @Test
  public void tiltedUp_isLevel() {
    TiltTracker t = new TiltTracker();
    t.onGravity(0, 0, -G);
    assertEquals(0, t.tiltDeg(false), 1e-6);
  }

  @Test
  public void bumps_moveTheAngleOnlySlowly() {
    TiltTracker t = new TiltTracker();
    t.onGravity(0, G, 0);
    t.onGravity(0, 0, G);
    assertEquals(true, t.tiltDeg(false) < 20);
  }
}
