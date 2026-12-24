package org.openbot.app.robot.lineFollower;

/** Projects image pixels onto the floor using the camera tilt (0-90 degrees). */
public final class BirdsEyeMapper {
  /** Typical horizontal field of view of a phone camera. */
  public static final double DEFAULT_HFOV_DEG = 65;
  /** Camera height in cm; only scales distances. */
  public static final double DEFAULT_HEIGHT_CM = 15;

  private final double cx;
  private final double cy;
  private final double focal;
  private final double sinPitch;
  private final double cosPitch;
  private final double height;

  public BirdsEyeMapper(int imageWidth, int imageHeight, double hfovDeg, double tiltDownDeg) {
    cx = (imageWidth - 1) / 2.0;
    cy = (imageHeight - 1) / 2.0;
    focal = (imageWidth / 2.0) / Math.tan(Math.toRadians(hfovDeg) / 2);
    sinPitch = Math.sin(Math.toRadians(tiltDownDeg));
    cosPitch = Math.cos(Math.toRadians(tiltDownDeg));
    height = DEFAULT_HEIGHT_CM;
  }

  /** Writes {lateral, forward} into out; false above the horizon. */
  public boolean toGround(double u, double v, double[] out) {
    double dx = (u - cx) / focal;
    double dy = (v - cy) / focal;
    // Ray rotated by the camera pitch; y down, z forward.
    double down = dy * cosPitch + sinPitch;
    double forward = -dy * sinPitch + cosPitch;
    if (down <= 1e-6) return false;
    double t = height / down;
    out[0] = t * dx;
    out[1] = t * forward;
    return true;
  }
}
