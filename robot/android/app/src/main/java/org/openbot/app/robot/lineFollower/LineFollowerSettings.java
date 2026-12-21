package org.openbot.app.robot.lineFollower;

/** All saved Line Follower settings. Plain data; copy() before another thread. */
public class LineFollowerSettings {
  public static final int DEFAULT_SENSITIVITY = 50;
  public static final int DEFAULT_MIN_CONTOUR_AREA = 60;
  public static final int[] DEFAULT_ROI_CENTERS_PCT = {85, 65, 45};
  public static final int DEFAULT_ROI_HEIGHT_PCT = 12;
  // Above SpeedLimiter.STOP_FPS, so it never stops the robot.
  public static final int MIN_MAX_FPS = 8;

  public ColorPreset preset = ColorPreset.BLACK;
  // Custom line colour, 0xRRGGBB.
  public int customRgb = 0x000000;
  public int sensitivity = DEFAULT_SENSITIVITY;
  public int minContourArea = DEFAULT_MIN_CONTOUR_AREA;
  // ROI centres (bottom, middle, top) and height, in % of the image height.
  public int[] roiCentersPct = DEFAULT_ROI_CENTERS_PCT.clone();
  public int roiHeightPct = DEFAULT_ROI_HEIGHT_PCT;

  // Steering: angle and position weights plus damping (D).
  public double kAngle = 1.0;
  public double kPos = 0.3;
  public double kD = 0;
  // Speeds are wheel commands from -1 to 1.
  public double baseSpeed = 0.5;
  public double steeringGain = 1.0;
  public double maxCorrection = 0.6;
  public double minSpeed = -0.2;
  public double maxSpeed = 1.0;
  public int maxFps = 20;

  public HsvRange activeRange() {
    if (preset != ColorPreset.CUSTOM) return preset.getRange();
    return HsvRange.fromRgb(red(), green(), blue(), sensitivity);
  }

  public int red() {
    return (customRgb >> 16) & 0xFF;
  }

  public int green() {
    return (customRgb >> 8) & 0xFF;
  }

  public int blue() {
    return customRgb & 0xFF;
  }

  public void setCustomRgb(int r, int g, int b) {
    customRgb = (clampByte(r) << 16) | (clampByte(g) << 8) | clampByte(b);
  }

  private static int clampByte(int value) {
    return Math.max(0, Math.min(255, value));
  }

  /** Fills the pixel rows of each ROI for this image height. */
  public void roiRows(int imageHeight, int[] top, int[] bottom) {
    for (int i = 0; i < LineCandidates.ROI_COUNT; i++) {
      double center = imageHeight * roiCentersPct[i] / 100.0;
      double half = imageHeight * roiHeightPct / 200.0;
      top[i] = (int) Math.max(0, Math.round(center - half));
      bottom[i] = (int) Math.min(imageHeight, Math.round(center + half));
    }
  }

  public String roiToCsv() {
    return roiCentersPct[0] + "," + roiCentersPct[1] + "," + roiCentersPct[2] + "," + roiHeightPct;
  }

  /** Reads ROIs; keeps them ordered and inside the image, else defaults. */
  public void roiFromCsv(String csv) {
    roiCentersPct = DEFAULT_ROI_CENTERS_PCT.clone();
    roiHeightPct = DEFAULT_ROI_HEIGHT_PCT;
    if (csv == null) return;
    String[] p = csv.split(",");
    if (p.length != 4) return;
    try {
      int bottom = Integer.parseInt(p[0]);
      int middle = Integer.parseInt(p[1]);
      int top = Integer.parseInt(p[2]);
      int height = Integer.parseInt(p[3]);
      if (bottom > middle && middle > top && top >= 0 && bottom <= 100 && height >= 2) {
        roiCentersPct = new int[] {bottom, middle, top};
        roiHeightPct = Math.min(30, height);
      }
    } catch (NumberFormatException e) {
      // Keep defaults.
    }
  }

  public String steeringToCsv() {
    return kAngle
        + ","
        + kPos
        + ","
        + kD
        + ","
        + baseSpeed
        + ","
        + steeringGain
        + ","
        + maxCorrection
        + ","
        + minSpeed
        + ","
        + maxSpeed
        + ","
        + maxFps;
  }

  /** Reads steering values; keeps defaults when the text is broken. */
  public void steeringFromCsv(String csv) {
    if (csv == null) return;
    String[] p = csv.split(",");
    if (p.length != 9) return;
    try {
      double[] v = new double[9];
      for (int i = 0; i < 9; i++) v[i] = Double.parseDouble(p[i]);
      kAngle = v[0];
      kPos = v[1];
      kD = v[2];
      baseSpeed = v[3];
      steeringGain = v[4];
      maxCorrection = v[5];
      minSpeed = v[6];
      maxSpeed = v[7];
      maxFps = (int) v[8];
      clampSteering();
    } catch (NumberFormatException e) {
      // Keep defaults.
    }
  }

  /** Keeps steering values inside the UI ranges. */
  public void clampSteering() {
    kAngle = clamp(kAngle, 0, 3);
    kPos = clamp(kPos, 0, 3);
    kD = clamp(kD, 0, 1);
    baseSpeed = clamp(baseSpeed, 0, 1);
    steeringGain = clamp(steeringGain, 0.2, 2);
    maxCorrection = clamp(maxCorrection, 0.1, 1);
    maxSpeed = clamp(maxSpeed, 0.1, 1);
    minSpeed = clamp(minSpeed, -1, maxSpeed);
    maxFps = (int) clamp(maxFps, MIN_MAX_FPS, 30);
  }

  private static double clamp(double value, double min, double max) {
    return Math.max(min, Math.min(max, value));
  }

  public LineFollowerSettings copy() {
    LineFollowerSettings c = new LineFollowerSettings();
    c.preset = preset;
    c.customRgb = customRgb;
    c.sensitivity = sensitivity;
    c.minContourArea = minContourArea;
    c.roiCentersPct = roiCentersPct.clone();
    c.roiHeightPct = roiHeightPct;
    c.kAngle = kAngle;
    c.kPos = kPos;
    c.kD = kD;
    c.baseSpeed = baseSpeed;
    c.steeringGain = steeringGain;
    c.maxCorrection = maxCorrection;
    c.minSpeed = minSpeed;
    c.maxSpeed = maxSpeed;
    c.maxFps = maxFps;
    return c;
  }
}
