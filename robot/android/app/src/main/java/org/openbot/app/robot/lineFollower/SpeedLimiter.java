package org.openbot.app.robot.lineFollower;

/** Lowers speed when processing is slow or late. */
public final class SpeedLimiter {
  public static final double FULL_SPEED_FPS = 20;
  public static final double MIN_SCALE_FPS = 8;
  public static final double MIN_SCALE = 0.4;
  /** Below this fps the robot must stop. */
  public static final double STOP_FPS = 5;

  public static final double FULL_SPEED_LATENCY_MS = 80;
  public static final double MIN_SCALE_LATENCY_MS = 250;

  private SpeedLimiter() {}

  /** Speed share 0-1 from fps and latency (ms, 0 if unknown). */
  public static double scale(double fps, double latencyMs) {
    if (fps < STOP_FPS) return 0;
    double fromFps = interpolate(fps, MIN_SCALE_FPS, FULL_SPEED_FPS);
    double fromLatency =
        latencyMs <= 0
            ? 1
            : 1 - interpolate(latencyMs, FULL_SPEED_LATENCY_MS, MIN_SCALE_LATENCY_MS);
    double fps01 = MIN_SCALE + (1 - MIN_SCALE) * fromFps;
    double latency01 = MIN_SCALE + (1 - MIN_SCALE) * fromLatency;
    return Math.min(fps01, latency01);
  }

  /** 0 at low, 1 at high, linear between. */
  private static double interpolate(double value, double low, double high) {
    return Math.max(0, Math.min(1, (value - low) / (high - low)));
  }
}
