package org.openbot.app.robot.lineFollower;

/** Robot heading in degrees from the gyro; NaN until gravity and gyro known. */
public class YawTracker {
  private final double[] up = new double[3];
  private boolean hasUp;
  private long lastGyroNs;
  private boolean hasGyro;
  private double headingDeg = Double.NaN;

  /** Gravity sensor values in device axes. */
  public synchronized void onGravity(float x, float y, float z) {
    double n = Math.sqrt(x * x + y * y + z * z);
    if (n < 1e-3) return;
    up[0] = x / n;
    up[1] = y / n;
    up[2] = z / n;
    hasUp = true;
  }

  /** Gyroscope rad/s (device axes) at the sensor timestamp. */
  public synchronized void onGyro(float x, float y, float z, long timestampNs) {
    if (!hasUp) return;
    if (!hasGyro) {
      hasGyro = true;
      lastGyroNs = timestampNs;
      headingDeg = 0;
      return;
    }
    double dt = (timestampNs - lastGyroNs) / 1e9;
    lastGyroNs = timestampNs;
    if (dt <= 0 || dt > 0.5) return;
    double yawRate = x * up[0] + y * up[1] + z * up[2];
    headingDeg += Math.toDegrees(yawRate * dt);
  }

  public synchronized double headingDeg() {
    return headingDeg;
  }
}
