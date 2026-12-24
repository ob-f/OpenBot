package org.openbot.app.robot.lineFollower;

import java.util.Arrays;

/** Turns an ARGB frame into a line mask (non-zero = line). Not thread safe. */
public class LineDetector {
  /** Blobs wider than this share of the image are not a line. */
  public static final double MAX_BLOB_WIDTH = 0.6;
  /** Minimum share of its bounding box a blob must fill. */
  public static final double MIN_FILL = 0.15;

  private static final byte LINE = (byte) 255;
  private static final int HSV_SHIFT = 12;
  private static final int HSV_ROUND = 1 << (HSV_SHIFT - 1);
  private static final int HUES = HsvRange.H_MAX + 1;
  private static final int[] SATURATION_DIVISOR = divisors(255.0);
  private static final int[] HUE_DIVISOR = divisors(HUES / 6.0);

  // Pixel states while blob outlines are traced.
  private static final byte NEW = 1;
  private static final byte OUTLINE = 2;
  private static final byte OUTLINE_RIGHT = -2;
  // The 8 neighbours, counter-clockwise from the right.
  private static final int[] STEP_X = {1, 1, 0, -1, -1, -1, 0, 1};
  private static final int[] STEP_Y = {0, -1, -1, -1, 0, 1, 1, 1};

  private final boolean[] hueOk = new boolean[256];
  private final boolean[] saturationOk = new boolean[256];
  private final boolean[] valueOk = new boolean[256];

  private int width;
  private int height;
  // Buffers are reused every frame.
  private byte[] mask = new byte[0];
  private byte[] scratch = new byte[0];
  private int[] redBlue = new int[0];
  private int[] green = new int[0];
  private byte[] edgeRow = new byte[0];
  // One ROI with an empty 1 pixel border.
  private byte[] band = new byte[0];
  private int stride;
  private final int[] step = new int[8];
  private final Outline outline = new Outline();

  public LineDetector() {
    setRange(ColorPreset.BLACK.getRange());
  }

  public void setRange(HsvRange range) {
    for (int i = 0; i < 256; i++) {
      hueOk[i] =
          range.wrapsHue()
              ? i >= range.hMin || i <= range.hMax
              : i >= range.hMin && i <= range.hMax;
      saturationOk[i] = i >= range.sMin && i <= range.sMax;
      valueOk[i] = i >= range.vMin && i <= range.vMax;
    }
  }

  /** Internal mask, width * height bytes; valid until the next call. */
  public byte[] detect(int[] argb, int width, int height) {
    // The blur needs at least 3 pixels each way.
    if (width < 3 || height < 3) {
      resize(0, 0);
      return mask;
    }
    resize(width, height);
    blurRows(argb);
    blurColumnsAndThreshold();
    // Open removes specks, close fills small holes.
    morph(mask, scratch, true);
    morph(scratch, mask, false);
    morph(mask, scratch, false);
    morph(scratch, mask, true);
    return mask;
  }

  /** Share of mask pixels marked as line, 0-1. */
  public double coverage() {
    if (mask.length == 0) return 0;
    int lit = 0;
    for (byte m : mask) if (m != 0) lit++;
    return lit / (double) mask.length;
  }

  /** Finds line blobs per ROI, skipping small, wide or hollow ones. */
  public void findCandidates(int[] roiTop, int[] roiBottom, double minArea, LineCandidates out) {
    out.clear(width, height);
    for (int roi = 0; roi < LineCandidates.ROI_COUNT; roi++) {
      int top = Math.max(0, roiTop[roi]);
      int bottom = Math.min(height, roiBottom[roi]);
      if (bottom - top < 2) continue;
      copyBand(top, bottom);
      findBlobs(roi, top, bottom - top, minArea, out);
    }
  }

  private void resize(int width, int height) {
    this.width = width;
    this.height = height;
    int size = width * height;
    if (edgeRow.length != width) edgeRow = new byte[width];
    if (mask.length == size) return;
    mask = new byte[size];
    scratch = new byte[size];
    redBlue = new int[size];
    green = new int[size];
  }

  // 5x5 Gaussian, [1 4 6 4 1] each way; red and blue share one int.
  private void blurRows(int[] argb) {
    for (int y = 0; y < height; y++) {
      int row = y * width;
      for (int x = 0; x < width; x++) {
        int a = argb[row + mirror(x - 2, width)];
        int b = argb[row + mirror(x - 1, width)];
        int c = argb[row + x];
        int d = argb[row + mirror(x + 1, width)];
        int e = argb[row + mirror(x + 2, width)];
        redBlue[row + x] =
            (a & 0xFF00FF)
                + (e & 0xFF00FF)
                + 4 * ((b & 0xFF00FF) + (d & 0xFF00FF))
                + 6 * (c & 0xFF00FF);
        green[row + x] =
            ((a >> 8) & 0xFF)
                + ((e >> 8) & 0xFF)
                + 4 * (((b >> 8) & 0xFF) + ((d >> 8) & 0xFF))
                + 6 * ((c >> 8) & 0xFF);
      }
    }
  }

  private void blurColumnsAndThreshold() {
    for (int y = 0; y < height; y++) {
      int row = y * width;
      int a = mirror(y - 2, height) * width;
      int b = mirror(y - 1, height) * width;
      int d = mirror(y + 1, height) * width;
      int e = mirror(y + 2, height) * width;
      for (int x = 0; x < width; x++) {
        int rb =
            redBlue[a + x]
                + redBlue[e + x]
                + 4 * (redBlue[b + x] + redBlue[d + x])
                + 6 * redBlue[row + x]
                + 0x800080;
        int g =
            green[a + x]
                + green[e + x]
                + 4 * (green[b + x] + green[d + x])
                + 6 * green[row + x]
                + 0x80;
        mask[row + x] = isLine(rb >>> 24, g >> 8, (rb >> 8) & 0xFF) ? LINE : 0;
      }
    }
  }

  // Integer RGB to HSV with H 0-179, then the range check.
  private boolean isLine(int r, int g, int b) {
    int v = Math.max(r, Math.max(g, b));
    if (!valueOk[v]) return false;
    int diff = v - Math.min(r, Math.min(g, b));
    if (!saturationOk[(diff * SATURATION_DIVISOR[v] + HSV_ROUND) >> HSV_SHIFT]) return false;
    int h;
    if (v == r) h = g - b;
    else if (v == g) h = b - r + 2 * diff;
    else h = r - g + 4 * diff;
    h = (h * HUE_DIVISOR[diff] + HSV_ROUND) >> HSV_SHIFT;
    return hueOk[h < 0 ? h + HUES : h];
  }

  // 3x3 cross erode or dilate; pixels outside never change the result.
  private void morph(byte[] src, byte[] dst, boolean erode) {
    Arrays.fill(edgeRow, erode ? LINE : 0);
    int last = width - 1;
    for (int y = 0; y < height; y++) {
      int row = y * width;
      byte[] up = y > 0 ? src : edgeRow;
      byte[] down = y < height - 1 ? src : edgeRow;
      int upRow = y > 0 ? row - width : 0;
      int downRow = y < height - 1 ? row + width : 0;
      for (int x = 0; x < width; x++) {
        int c = src[row + x];
        int l = x > 0 ? src[row + x - 1] : c;
        int r = x < last ? src[row + x + 1] : c;
        int u = up[upRow + x];
        int d = down[downRow + x];
        dst[row + x] = (byte) (erode ? c & l & r & u & d : c | l | r | u | d);
      }
    }
  }

  private void copyBand(int top, int bottom) {
    stride = width + 2;
    int size = stride * (bottom - top + 2);
    if (band.length < size) band = new byte[size];
    Arrays.fill(band, 0, size, (byte) 0);
    for (int y = top; y < bottom; y++) {
      int from = y * width;
      int to = (y - top + 1) * stride + 1;
      for (int x = 0; x < width; x++) if (mask[from + x] != 0) band[to + x] = NEW;
    }
    for (int i = 0; i < 8; i++) step[i] = STEP_Y[i] * stride + STEP_X[i];
  }

  // Outer outlines only (Suzuki border following); blobs inside a hole are skipped.
  private void findBlobs(int roi, int top, int rows, double minArea, LineCandidates out) {
    double maxWidth = MAX_BLOB_WIDTH * width;
    for (int y = 0; y < rows; y++) {
      int row = (y + 1) * stride + 1;
      boolean inside = false;
      for (int x = 0; x < width; x++) {
        int p = row + x;
        if (band[p] == NEW && band[p - 1] == 0 && !inside) {
          outline.trace(p, x, y);
          if (outline.isLine(minArea, maxWidth)) {
            out.add(
                roi,
                outline.centreX(),
                outline.centreY() + top,
                (float) outline.area(),
                outline.width(),
                x,
                y + top);
          }
        }
        if (band[p] == OUTLINE) inside = true;
        else if (band[p] == OUTLINE_RIGHT) inside = false;
      }
    }
  }

  private static int mirror(int i, int size) {
    if (i < 0) return -i;
    return i < size ? i : 2 * size - 2 - i;
  }

  private static int[] divisors(double scale) {
    int[] table = new int[256];
    for (int i = 1; i < 256; i++) table[i] = (int) Math.round(scale * (1 << HSV_SHIFT) / i);
    return table;
  }

  /** Area, centre and box of one blob, from the polygon through its outer pixels. */
  private final class Outline {
    private int minX;
    private int maxX;
    private int minY;
    private int maxY;
    // Twice the area and six times the first moments.
    private long area2;
    private long momentX6;
    private long momentY6;

    // start is the first pixel of the blob in reading order.
    void trace(int start, int x, int y) {
      minX = maxX = x;
      minY = maxY = y;
      area2 = momentX6 = momentY6 = 0;
      int s = 4;
      int first;
      do {
        s = (s - 1) & 7;
        first = start + step[s];
      } while (band[first] == 0 && s != 4);
      if (s == 4) {
        band[start] = OUTLINE_RIGHT;
        return;
      }
      int current = start;
      while (true) {
        int from = s;
        int next;
        do {
          s++;
          next = current + step[s & 7];
        } while (band[next] == 0);
        s &= 7;
        // The search passed the empty pixel on the right: a right edge.
        if (s != 0 && s - 1 < from) band[current] = OUTLINE_RIGHT;
        else if (band[current] == NEW) band[current] = OUTLINE;
        int nextX = x + STEP_X[s];
        int nextY = y + STEP_Y[s];
        addEdge(x, y, nextX, nextY);
        x = nextX;
        y = nextY;
        if (next == start && current == first) return;
        current = next;
        s = (s + 4) & 7;
      }
    }

    private void addEdge(int x0, int y0, int x1, int y1) {
      long cross = (long) x0 * y1 - (long) x1 * y0;
      area2 += cross;
      momentX6 += cross * (x0 + x1);
      momentY6 += cross * (y0 + y1);
      minX = Math.min(minX, x1);
      maxX = Math.max(maxX, x1);
      minY = Math.min(minY, y1);
      maxY = Math.max(maxY, y1);
    }

    boolean isLine(double minArea, double maxWidth) {
      boolean solid = area() >= MIN_FILL * width() * (maxY - minY + 1);
      return area() >= minArea && width() <= maxWidth && solid;
    }

    double area() {
      return Math.abs(area2) / 2.0;
    }

    int width() {
      return maxX - minX + 1;
    }

    // One pixel thin blobs have no area; use the box centre.
    float centreX() {
      return (float) (area2 != 0 ? momentX6 / (3.0 * area2) : minX + width() / 2.0);
    }

    float centreY() {
      return (float) (area2 != 0 ? momentY6 / (3.0 * area2) : minY + (maxY - minY + 1) / 2.0);
    }
  }
}
