package org.openbot.app.robot.lineFollower;

/** Sets the line colour range from a sample of the line and one of the floor. */
public final class LineCalibration {
  /** Smallest brightness or saturation difference that is safe to split. */
  static final int MIN_GAP = 30;
  /** Smallest hue difference that is safe to split. */
  static final int MIN_HUE_GAP = 12;
  // Hue and saturation of darker colours are mostly noise.
  private static final int MIN_COLOUR_VALUE = 40;
  private static final int MAX_HUE_SPREAD = 14;

  private LineCalibration() {}

  /** Range with its limit halfway between both 0xRRGGBB samples; null when too alike. */
  public static HsvRange between(int lineRgb, int floorRgb) {
    int[] line = toHsv(lineRgb);
    int[] floor = toHsv(floorRgb);
    boolean coloured = isColoured(line);
    int hueSpread = MAX_HUE_SPREAD;
    // Limits when the line is told apart by its hue; a shadow may make it much darker.
    int sMin = coloured ? Math.max(40, line[1] - 90) : 0;
    int sMax = HsvRange.SV_MAX;
    int vMin = Math.max(MIN_COLOUR_VALUE, line[2] - 110);
    int vMax = HsvRange.SV_MAX;

    int hueGap = Math.abs(line[0] - floor[0]);
    hueGap = Math.min(hueGap, HsvRange.H_MAX + 1 - hueGap);
    boolean bright = Math.min(line[2], floor[2]) >= MIN_COLOUR_VALUE;
    int saturationGap = bright ? line[1] - floor[1] : 0;
    int valueGap = line[2] - floor[2];
    // Brightness is safer for a dark line, as it may get even darker in a shadow.
    boolean preferValue = line[2] < 128 && Math.abs(valueGap) >= MIN_GAP;
    if (coloured && isColoured(floor) && hueGap >= MIN_HUE_GAP) {
      hueSpread = Math.min(MAX_HUE_SPREAD, hueGap / 2);
    } else if (coloured && saturationGap >= MIN_GAP) {
      sMin = middle(line[1], floor[1]);
    } else if (!coloured
        && !preferValue
        && -saturationGap >= Math.max(MIN_GAP, Math.abs(valueGap))) {
      sMax = middle(line[1], floor[1]);
    } else if (valueGap >= MIN_GAP) {
      vMin = middle(line[2], floor[2]);
      if (!coloured) sMax = line[1] + 50;
    } else if (-valueGap >= MIN_GAP) {
      vMin = 0;
      vMax = middle(line[2], floor[2]);
    } else {
      return null;
    }
    int hMin = coloured ? Math.floorMod(line[0] - hueSpread, HsvRange.H_MAX + 1) : 0;
    int hMax = coloured ? (line[0] + hueSpread) % (HsvRange.H_MAX + 1) : HsvRange.H_MAX;
    return new HsvRange(hMin, hMax, sMin, sMax, vMin, vMax);
  }

  private static int middle(int a, int b) {
    return (a + b) / 2;
  }

  private static boolean isColoured(int[] hsv) {
    return hsv[1] >= HsvRange.GREY_SATURATION && hsv[2] >= MIN_COLOUR_VALUE;
  }

  private static int[] toHsv(int rgb) {
    return HsvRange.toHsv((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF);
  }
}
