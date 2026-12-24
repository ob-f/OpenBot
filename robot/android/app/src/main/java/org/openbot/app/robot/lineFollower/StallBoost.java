package org.openbot.app.robot.lineFollower;

/** Raises motor power step by step while driving but the picture is still. */
public class StallBoost {
  /** Mean grey change per pixel below this means the picture is still. */
  public static final double STILL_MOTION = 1.5;
  /** Picture still this long while driving = stuck. */
  public static final long STALL_MS = 300;
  /** Extra power added per stuck frame. */
  public static final double STEP = 0.05;
  /** Most extra power. */
  public static final double MAX_BOOST = 0.4;
  /** Extra power removed per moving frame. */
  public static final double DECAY = 0.01;

  private long stillSinceMs = -1;
  private double boost;

  /** driving: wheels told to move; motion: NaN when unknown. Returns boost. */
  public double update(boolean driving, double motion, long nowMs) {
    if (!driving || Double.isNaN(motion)) {
      stillSinceMs = -1;
      return boost;
    }
    if (motion >= STILL_MOTION) {
      stillSinceMs = -1;
      boost = Math.max(0, boost - DECAY);
      return boost;
    }
    if (stillSinceMs < 0) stillSinceMs = nowMs;
    if (nowMs - stillSinceMs >= STALL_MS) boost = Math.min(MAX_BOOST, boost + STEP);
    return boost;
  }

  public double boost() {
    return boost;
  }

  public void reset() {
    stillSinceMs = -1;
    boost = 0;
  }
}
