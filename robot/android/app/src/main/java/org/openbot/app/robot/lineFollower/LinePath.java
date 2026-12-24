package org.openbot.app.robot.lineFollower;

import java.util.Arrays;

/** Follows one connected line in the mask from the robot to its far end. */
public class LinePath {
  /** Pixels are grouped in bands of this many steps to find the centre line. */
  public static final int END_BAND = 3;

  private byte[] mask = new byte[0];
  private int width;
  private int height;
  private int top;
  private int bottom;
  private int[] steps = new int[0];
  private int[] queue = new int[0];
  private boolean traced;
  private float endX = Float.NaN;
  private float endY = Float.NaN;
  private float cornerX = Float.NaN;
  private float cornerY = Float.NaN;
  private double cornerOffset;
  private int length;

  /** Mask pixels (non-zero = line), row by row. */
  public void set(byte[] mask, int width, int height, int top, int bottom) {
    this.mask = mask;
    this.width = width;
    this.height = height;
    this.top = Math.max(0, top);
    this.bottom = Math.min(height, bottom);
    int size = width * height;
    if (steps.length != size) {
      steps = new int[size];
      queue = new int[size];
    }
    clearResult();
  }

  /** Walks the line from a pixel on it. */
  public boolean trace(int seedX, int seedY) {
    return trace(seedX, seedY, seedX, seedY);
  }

  /** Walks the line from the seed; false when the seed is not a line pixel. */
  public boolean trace(int seedX, int seedY, float startX, float startY) {
    clearResult();
    if (!isLinePixel(seedX, seedY)) return false;
    Arrays.fill(steps, -1);
    int head = 0;
    int tail = 0;
    int seed = seedY * width + seedX;
    steps[seed] = 0;
    queue[tail++] = seed;
    int far = 0;
    while (head < tail) {
      int p = queue[head++];
      int x = p % width;
      int y = p / width;
      int next = steps[p] + 1;
      for (int dy = -1; dy <= 1; dy++) {
        for (int dx = -1; dx <= 1; dx++) {
          int nx = x + dx;
          int ny = y + dy;
          if ((dx == 0 && dy == 0) || !isLinePixel(nx, ny)) continue;
          int n = ny * width + nx;
          if (steps[n] >= 0) continue;
          steps[n] = next;
          queue[tail++] = n;
          if (next > far) far = next;
        }
      }
    }
    // Centre line: mean position of the pixels in each distance band.
    int bins = far / END_BAND + 1;
    double[] sumX = new double[bins];
    double[] sumY = new double[bins];
    int[] count = new int[bins];
    for (int i = 0; i < tail; i++) {
      int p = queue[i];
      int b = steps[p] / END_BAND;
      sumX[b] += p % width;
      sumY[b] += p / width;
      count[b]++;
    }
    endX = (float) (sumX[bins - 1] / count[bins - 1]);
    endY = (float) (sumY[bins - 1] / count[bins - 1]);
    length = far;
    findCorner(startX, startY, sumX, sumY, count);
    traced = true;
    return true;
  }

  // Corner: the centre line point farthest from the start-to-end chord.
  private void findCorner(float startX, float startY, double[] sumX, double[] sumY, int[] count) {
    double dx = endX - startX;
    double dy = endY - startY;
    double chord = Math.hypot(dx, dy);
    if (chord < 1) return;
    double best = -1;
    for (int b = 0; b < count.length; b++) {
      if (count[b] == 0) continue;
      double x = sumX[b] / count[b];
      double y = sumY[b] / count[b];
      double off = Math.abs((x - startX) * dy - (y - startY) * dx) / chord;
      if (off > best) {
        best = off;
        cornerX = (float) x;
        cornerY = (float) y;
      }
    }
    cornerOffset = best;
  }

  private void clearResult() {
    traced = false;
    endX = Float.NaN;
    endY = Float.NaN;
    cornerX = Float.NaN;
    cornerY = Float.NaN;
    cornerOffset = 0;
    length = 0;
  }

  public boolean contains(int x, int y) {
    if (!traced || x < 0 || y < 0 || x >= width || y >= height) return false;
    return steps[y * width + x] >= 0;
  }

  public boolean isTraced() {
    return traced;
  }

  /** End point in image pixels; NaN when nothing was traced. */
  public float endX() {
    return endX;
  }

  public float endY() {
    return endY;
  }

  /** Point where the line bends most; NaN when nothing was traced. */
  public float cornerX() {
    return cornerX;
  }

  public float cornerY() {
    return cornerY;
  }

  /** Corner distance (px) from the start-to-end chord; 0 = straight. */
  public double cornerOffset() {
    return cornerOffset;
  }

  /** Steps from start to end point along the line. */
  public int length() {
    return length;
  }

  private boolean isLinePixel(int x, int y) {
    if (x < 0 || x >= width || y < top || y >= bottom) return false;
    return mask[y * width + x] != 0;
  }
}
