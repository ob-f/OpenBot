package org.openbot.app.robot.lineFollower;

/** Mean grey change per pixel between pictures, from small copies of them. */
public class PictureMotion {
  private static final int BLOCK = 4;

  private int[] last = new int[0];
  private int[] current = new int[0];
  private int lastWidth;
  private boolean hasLast;

  public void reset() {
    hasLast = false;
  }

  /** NaN on the first picture or after a size change. */
  public double update(int[] argb, int width, int height) {
    int columns = width / BLOCK;
    int rows = height / BLOCK;
    int count = columns * rows;
    if (count == 0) return Double.NaN;
    if (current.length != count || lastWidth != width) {
      current = new int[count];
      last = new int[count];
      lastWidth = width;
      hasLast = false;
    }
    long change = 0;
    for (int row = 0; row < rows; row++) {
      for (int column = 0; column < columns; column++) {
        int i = row * columns + column;
        current[i] = blockGrey(argb, width, column * BLOCK, row * BLOCK);
        change += Math.abs(current[i] - last[i]);
      }
    }
    double motion = hasLast ? change / (double) count : Double.NaN;
    int[] swap = last;
    last = current;
    current = swap;
    hasLast = true;
    return motion;
  }

  private static int blockGrey(int[] argb, int width, int left, int top) {
    int sum = 0;
    for (int y = top; y < top + BLOCK; y++) {
      for (int x = left; x < left + BLOCK; x++) sum += grey(argb[y * width + x]);
    }
    return (sum + BLOCK * BLOCK / 2) / (BLOCK * BLOCK);
  }

  // Usual luma weights (0.299, 0.587, 0.114) in 15 bits.
  private static int grey(int argb) {
    int r = (argb >> 16) & 0xFF;
    int g = (argb >> 8) & 0xFF;
    int b = argb & 0xFF;
    return (9798 * r + 19235 * g + 3735 * b + (1 << 14)) >> 15;
  }
}
