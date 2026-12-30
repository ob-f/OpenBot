package org.openbot.app.robot.lineFollower;

/** Rate-limits commands: stops go at once, others every interval. */
public class MotorCommandLimiter {
  // Shorter than one picture at 30 fps, so no command is skipped.
  public static final long USB_INTERVAL_MS = 25;
  public static final long BLUETOOTH_INTERVAL_MS = 60;
  /** A command is re-sent after this long so it never goes stale. */
  public static final long REPEAT_MS = 250;

  private static final float SAME = 0.01f;

  private long intervalMs = USB_INTERVAL_MS;
  private long lastSentMs = Long.MIN_VALUE / 2;
  private float lastLeft;
  private float lastRight;
  private boolean sentAny;

  public void setIntervalMs(long intervalMs) {
    this.intervalMs = Math.max(0, intervalMs);
  }

  /** True when this command should be sent now. */
  public boolean shouldSend(float left, float right, long nowMs) {
    boolean isStop = left == 0 && right == 0;
    boolean changed =
        !sentAny || Math.abs(left - lastLeft) > SAME || Math.abs(right - lastRight) > SAME;
    boolean send;
    if (isStop) send = changed || nowMs - lastSentMs >= REPEAT_MS;
    else if (nowMs - lastSentMs < intervalMs) send = false;
    else send = changed || nowMs - lastSentMs >= REPEAT_MS;
    if (send) {
      lastSentMs = nowMs;
      lastLeft = left;
      lastRight = right;
      sentAny = true;
    }
    return send;
  }

  public void reset() {
    sentAny = false;
    lastSentMs = Long.MIN_VALUE / 2;
  }
}
