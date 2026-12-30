package org.openbot.app.robot.lineFollower;

import android.graphics.Bitmap;

/** Upright ARGB pixels of the camera picture; buffers are reused every frame. */
public class LineFrame {
  private int[] raw = new int[0];
  private int[] rotated = new int[0];
  private int[] pixels = raw;
  private int width;
  private int height;

  /** Copies the picture and turns it clockwise by rotation (0, 90, 180 or 270). */
  public void load(Bitmap image, int rotation) {
    int w = image.getWidth();
    int h = image.getHeight();
    if (raw.length != w * h) raw = new int[w * h];
    image.getPixels(raw, 0, w, 0, 0, w, h);
    boolean turned = rotation == 90 || rotation == 270;
    width = turned ? h : w;
    height = turned ? w : h;
    if (!turned && rotation != 180) {
      pixels = raw;
      return;
    }
    if (rotated.length != raw.length) rotated = new int[raw.length];
    rotate(raw, w, h, rotation, rotated);
    pixels = rotated;
  }

  /** Turns a picture clockwise by 90, 180 or 270 degrees. */
  static void rotate(int[] src, int width, int height, int rotation, int[] dst) {
    int first;
    int stepX;
    int stepY;
    // Where the first pixel goes, and the way right and down from it.
    if (rotation == 90) {
      first = height - 1;
      stepX = height;
      stepY = -1;
    } else if (rotation == 270) {
      first = (width - 1) * height;
      stepX = -height;
      stepY = 1;
    } else {
      first = width * height - 1;
      stepX = -1;
      stepY = -width;
    }
    for (int y = 0; y < height; y++) {
      int to = first + y * stepY;
      for (int i = y * width; i < (y + 1) * width; i++, to += stepX) dst[to] = src[i];
    }
  }

  /** Average 0xRRGGBB of the 5x5 pixels around a point; null outside the picture. */
  public Integer colourAt(int x, int y) {
    if (x < 0 || y < 0 || x >= width || y >= height) return null;
    return average(pixels, width, height, x, y);
  }

  static int average(int[] pixels, int width, int height, int x, int y) {
    int r = 0;
    int g = 0;
    int b = 0;
    int count = 0;
    for (int row = Math.max(0, y - 2); row <= Math.min(height - 1, y + 2); row++) {
      for (int column = Math.max(0, x - 2); column <= Math.min(width - 1, x + 2); column++) {
        int argb = pixels[row * width + column];
        r += (argb >> 16) & 0xFF;
        g += (argb >> 8) & 0xFF;
        b += argb & 0xFF;
        count++;
      }
    }
    return (r / count) << 16 | (g / count) << 8 | b / count;
  }

  /** width * height pixels, row by row; valid until the next load. */
  public int[] pixels() {
    return pixels;
  }

  public int width() {
    return width;
  }

  public int height() {
    return height;
  }
}
