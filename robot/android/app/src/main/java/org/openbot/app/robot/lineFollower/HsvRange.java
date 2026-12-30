package org.openbot.app.robot.lineFollower;

/** HSV range: H 0-179, S and V 0-255; hMin > hMax wraps. */
public final class HsvRange {
  public static final int H_MAX = 179;
  public static final int SV_MAX = 255;

  public final int hMin;
  public final int hMax;
  public final int sMin;
  public final int sMax;
  public final int vMin;
  public final int vMax;

  public HsvRange(int hMin, int hMax, int sMin, int sMax, int vMin, int vMax) {
    this.hMin = clamp(hMin, H_MAX);
    this.hMax = clamp(hMax, H_MAX);
    this.sMin = clamp(Math.min(sMin, sMax), SV_MAX);
    this.sMax = clamp(Math.max(sMin, sMax), SV_MAX);
    this.vMin = clamp(Math.min(vMin, vMax), SV_MAX);
    this.vMax = clamp(Math.max(vMin, vMax), SV_MAX);
  }

  /** Below this saturation (0-255) the hue does not matter. */
  public static final int GREY_SATURATION = 60;

  /** Range around an RGB colour. */
  public static HsvRange fromRgb(int r, int g, int b) {
    int[] hsv = toHsv(r, g, b);
    int h = hsv[0];
    int sat = hsv[1];
    int v = hsv[2];
    if (sat < GREY_SATURATION) {
      if (v < 128) return new HsvRange(0, H_MAX, 0, SV_MAX, 0, v + 70);
      return new HsvRange(0, H_MAX, 0, sat + 50, v - 70, SV_MAX);
    }
    return new HsvRange(
        Math.floorMod(h - 14, H_MAX + 1),
        Math.floorMod(h + 14, H_MAX + 1),
        Math.max(40, sat - 90),
        SV_MAX,
        Math.max(40, v - 110),
        SV_MAX);
  }

  /** RGB (0-255) to HSV in the same units. */
  static int[] toHsv(int r, int g, int b) {
    int max = Math.max(r, Math.max(g, b));
    int min = Math.min(r, Math.min(g, b));
    int delta = max - min;
    double deg;
    if (delta == 0) deg = 0;
    else if (max == r) deg = 60.0 * (g - b) / delta;
    else if (max == g) deg = 60.0 * (b - r) / delta + 120;
    else deg = 60.0 * (r - g) / delta + 240;
    if (deg < 0) deg += 360;
    int sat = max == 0 ? 0 : round(255.0 * delta / max);
    return new int[] {round(deg / 2) % (H_MAX + 1), sat, max};
  }

  private static int round(double value) {
    return (int) Math.round(value);
  }

  public boolean wrapsHue() {
    return hMin > hMax;
  }

  public boolean contains(int h, int s, int v) {
    boolean hueOk = wrapsHue() ? (h >= hMin || h <= hMax) : (h >= hMin && h <= hMax);
    return hueOk && s >= sMin && s <= sMax && v >= vMin && v <= vMax;
  }

  /** Text for saving; fromText reads it back. */
  public String toText() {
    return hMin + "," + hMax + "," + sMin + "," + sMax + "," + vMin + "," + vMax;
  }

  /** Null when the text is missing or broken. */
  public static HsvRange fromText(String text) {
    if (text == null) return null;
    String[] parts = text.split(",");
    if (parts.length != 6) return null;
    int[] n = new int[parts.length];
    try {
      for (int i = 0; i < n.length; i++) n[i] = Integer.parseInt(parts[i]);
    } catch (NumberFormatException e) {
      return null;
    }
    return new HsvRange(n[0], n[1], n[2], n[3], n[4], n[5]);
  }

  private static int clamp(int value, int max) {
    return Math.max(0, Math.min(max, value));
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) return true;
    if (!(o instanceof HsvRange)) return false;
    HsvRange r = (HsvRange) o;
    return hMin == r.hMin
        && hMax == r.hMax
        && sMin == r.sMin
        && sMax == r.sMax
        && vMin == r.vMin
        && vMax == r.vMax;
  }

  @Override
  public int hashCode() {
    return ((((hMin * 31 + hMax) * 31 + sMin) * 31 + sMax) * 31 + vMin) * 31 + vMax;
  }
}
