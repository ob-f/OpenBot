package org.openbot.app.robot.lineFollower;

import java.util.Arrays;

/** Finds the line in one band near the bottom of an ARGB picture. Not thread safe. */
public class LineDetector {
  /** The band, as shares of the picture height. */
  public static final double BAND_TOP = 0.7;

  public static final double BAND_BOTTOM = 0.9;
  /** Smaller blobs (share of the band) are specks. */
  public static final double MIN_LINE_SHARE = 0.01;
  /** Bigger blobs (share of the band) are shadow or floor. */
  public static final double MAX_LINE_SHARE = 0.5;
  /** The path on the screen ends here, as a share of the picture height. */
  public static final double PATH_TOP = 0.1;
  // The path is traced in a smaller picture, about this many cells wide.
  private static final int PATH_COLUMNS = 120;

  private static final byte LINE = (byte) 255;
  private static final int HSV_SHIFT = 12;
  private static final int HSV_ROUND = 1 << (HSV_SHIFT - 1);
  private static final int HUES = HsvRange.H_MAX + 1;
  private static final int[] SATURATION_DIVISOR = divisors(255.0);
  private static final int[] HUE_DIVISOR = divisors(HUES / 6.0);

  private final boolean[] hueOk = new boolean[256];
  private final boolean[] saturationOk = new boolean[256];
  private final boolean[] valueOk = new boolean[256];

  // Size of the band; buffers are reused every frame.
  private int width;
  private int height;
  private byte[] mask = new byte[0];
  private byte[] scratch = new byte[0];
  private int[] redBlue = new int[0];
  private int[] green = new int[0];
  private byte[] edgeRow = new byte[0];
  // Where the line was last seen, -1 to 1.
  private double lastPosition;
  // Columns of the blob found last.
  private int blobLeft;
  private int blobRight;
  private final PathTracer tracer = new PathTracer();
  private boolean[] cells = new boolean[0];

  public LineDetector() {
    setRange(ColorPreset.BLACK.getRange());
  }

  public static int bandTop(int imageHeight) {
    return (int) Math.round(BAND_TOP * imageHeight);
  }

  public static int bandBottom(int imageHeight) {
    return (int) Math.round(BAND_BOTTOM * imageHeight);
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

  /** Forgets the last position, so the line closest to the centre is picked. */
  public void reset() {
    lastPosition = 0;
  }

  /** Line position from -1 (left edge) to 1 (right edge); NaN when there is no line. */
  public double findLine(int[] argb, int imageWidth, int imageHeight) {
    int top = bandTop(imageHeight);
    int rows = bandBottom(imageHeight) - top;
    // The blur needs at least 3 pixels each way.
    if (imageWidth < 3 || rows < 3) return Double.NaN;
    resize(imageWidth, rows);
    markLine(argb, top);
    double position = nearestBlob(lastPosition);
    if (!Double.isNaN(position)) lastPosition = position;
    return position;
  }

  /** Share of the band in the line colour, 0-1; call after findLine. */
  public double coverage() {
    if (mask.length == 0) return 0;
    int lit = 0;
    for (byte m : mask) if (m != 0) lit++;
    return lit / (double) mask.length;
  }

  /**
   * Points (x, y) along the line from the steering point up; call after findLine. For the screen
   * only, not for driving.
   */
  public float[] findPath(int[] argb, int imageWidth, int imageHeight, double position) {
    if (Double.isNaN(position)) return new float[0];
    float dotX = (float) ((position + 1) / 2 * (width - 1));
    float dotY = bandTop(imageHeight) + (height - 1) / 2f;
    int size = Math.max(1, imageWidth / PATH_COLUMNS);
    int top = (int) (PATH_TOP * imageHeight);
    int columns = imageWidth / size;
    int rows = (bandBottom(imageHeight) - top) / size;
    markCells(argb, top, size, columns, rows);
    // Cell centres to picture pixels.
    double shift = (size - 1) / 2.0;
    double[] dot = {(dotX - shift) / size, (dotY - top - shift) / size};
    int start = lowestCell(columns, rows, (bandTop(imageHeight) - top) / size, size, dot[0]);
    if (start < 0) return new float[] {dotX, dotY};
    double[] traced = tracer.trace(cells, columns, rows, start % columns, start / columns, dot);
    float[] path = new float[traced.length];
    for (int i = 0; i < path.length; i += 2) {
      path[i] = (float) (traced[i] * size + shift);
      path[i + 1] = (float) (traced[i + 1] * size + shift + top);
    }
    return path;
  }

  // Each cell is the average colour of size x size pixels.
  private void markCells(int[] argb, int top, int size, int columns, int rows) {
    if (cells.length != columns * rows) cells = new boolean[columns * rows];
    int area = size * size;
    for (int row = 0; row < rows; row++) {
      for (int column = 0; column < columns; column++) {
        int r = 0;
        int g = 0;
        int b = 0;
        int corner = (top + row * size) * width + column * size;
        for (int y = 0; y < size; y++) {
          for (int i = corner + y * width; i < corner + y * width + size; i++) {
            r += (argb[i] >> 16) & 0xFF;
            g += (argb[i] >> 8) & 0xFF;
            b += argb[i] & 0xFF;
          }
        }
        cells[row * columns + column] = isLine(r / area, g / area, b / area);
      }
    }
  }

  // Middle of the lowest piece of the found line in the band; -1 without one.
  private int lowestCell(int columns, int rows, int bandRow, int size, double near) {
    int left = blobLeft / size;
    int right = Math.min(columns - 1, blobRight / size);
    for (int row = rows - 1; row >= bandRow; row--) {
      int best = -1;
      int start = -1;
      for (int x = left; x <= right + 1; x++) {
        if (x <= right && cells[row * columns + x]) {
          if (start < 0) start = x;
        } else if (start >= 0) {
          int middle = (start + x - 1) / 2;
          boolean wide = x - start >= PathTracer.MIN_WIDTH;
          if (wide && (best < 0 || Math.abs(middle - near) < Math.abs(best - near))) best = middle;
          start = -1;
        }
      }
      if (best >= 0) return row * columns + best;
    }
    return -1;
  }

  // Fills the mask for the band that starts at this picture row.
  private void markLine(int[] argb, int top) {
    blurRows(argb, top * width);
    blurColumnsAndThreshold();
    // Open removes specks, close fills small holes.
    morph(mask, scratch, true);
    morph(scratch, mask, false);
    morph(mask, scratch, false);
    morph(scratch, mask, true);
  }

  // Blobs are runs of columns with line pixels; takes the one closest to near.
  private double nearestBlob(double near) {
    double best = Double.NaN;
    long pixels = 0;
    long sumX = 0;
    int start = 0;
    for (int x = 0; x <= width; x++) {
      int count = x < width ? linePixels(x) : 0;
      if (count > 0) {
        if (pixels == 0) start = x;
        pixels += count;
        sumX += (long) count * x;
        continue;
      }
      double share = pixels / (double) mask.length;
      if (share >= MIN_LINE_SHARE && share <= MAX_LINE_SHARE) {
        double position = 2.0 * sumX / pixels / (width - 1) - 1;
        if (Double.isNaN(best) || Math.abs(position - near) < Math.abs(best - near)) {
          best = position;
          blobLeft = start;
          blobRight = x - 1;
        }
      }
      pixels = 0;
      sumX = 0;
    }
    return best;
  }

  private int linePixels(int x) {
    int count = 0;
    for (int i = x; i < mask.length; i += width) if (mask[i] != 0) count++;
    return count;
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
  private void blurRows(int[] argb, int offset) {
    for (int y = 0; y < height; y++) {
      int row = y * width;
      int from = offset + row;
      for (int x = 0; x < width; x++) {
        int a = argb[from + mirror(x - 2, width)];
        int b = argb[from + mirror(x - 1, width)];
        int c = argb[from + x];
        int d = argb[from + mirror(x + 1, width)];
        int e = argb[from + mirror(x + 2, width)];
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

  private static int mirror(int i, int size) {
    if (i < 0) return -i;
    return i < size ? i : 2 * size - 2 - i;
  }

  private static int[] divisors(double scale) {
    int[] table = new int[256];
    for (int i = 1; i < 256; i++) table[i] = (int) Math.round(scale * (1 << HSV_SHIFT) / i);
    return table;
  }
}
