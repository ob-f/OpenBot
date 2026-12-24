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

  /** Range around an RGB colour; sensitivity 0-100 widens it. */
  public static HsvRange fromRgb(int r, int g, int b, int sensitivity) {
    int[] hsv = toHsv(r, g, b);
    double t = Math.max(0, Math.min(100, sensitivity)) / 100.0;
    int h = hsv[0];
    int sat = hsv[1];
    int v = hsv[2];
    if (sat < GREY_SATURATION) {
      if (v < 128) return new HsvRange(0, H_MAX, 0, SV_MAX, 0, round(v + 40 + 60 * t));
      return new HsvRange(0, H_MAX, 0, round(sat + 30 + 40 * t), round(v - 40 - 60 * t), SV_MAX);
    }
    int half = round(8 + 12 * t);
    return new HsvRange(
        Math.floorMod(h - half, H_MAX + 1),
        Math.floorMod(h + half, H_MAX + 1),
        Math.max(40, round(sat - 60 - 60 * t)),
        SV_MAX,
        Math.max(40, round(v - 80 - 60 * t)),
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
