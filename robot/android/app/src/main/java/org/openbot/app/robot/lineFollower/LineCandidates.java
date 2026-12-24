package org.openbot.app.robot.lineFollower;

/** Line blobs per ROI (0 = bottom, 1 = middle, 2 = top); reused each frame. */
public final class LineCandidates {
  public static final int ROI_COUNT = 3;
  public static final int MAX_PER_ROI = 8;

  public int imageWidth;
  public int imageHeight;
  public final int[] count = new int[ROI_COUNT];
  public final float[][] x = new float[ROI_COUNT][MAX_PER_ROI];
  public final float[][] y = new float[ROI_COUNT][MAX_PER_ROI];
  public final float[][] area = new float[ROI_COUNT][MAX_PER_ROI];
  public final float[][] width = new float[ROI_COUNT][MAX_PER_ROI];
  // A pixel inside the blob, to tell which line it belongs to.
  public final int[][] seedX = new int[ROI_COUNT][MAX_PER_ROI];
  public final int[][] seedY = new int[ROI_COUNT][MAX_PER_ROI];

  public void clear(int imageWidth, int imageHeight) {
    this.imageWidth = imageWidth;
    this.imageHeight = imageHeight;
    for (int i = 0; i < ROI_COUNT; i++) count[i] = 0;
  }

  /** Adds a blob, using its centre as seed. */
  public void add(int roi, float cx, float cy, float blobArea, float blobWidth) {
    add(roi, cx, cy, blobArea, blobWidth, Math.round(cx), Math.round(cy));
  }

  /** Adds a blob; a full ROI drops its smallest blob. */
  public void add(
      int roi, float cx, float cy, float blobArea, float blobWidth, int seedPx, int seedPy) {
    int n = count[roi];
    int slot = n;
    if (n == MAX_PER_ROI) {
      slot = 0;
      for (int i = 1; i < n; i++) if (area[roi][i] < area[roi][slot]) slot = i;
      if (area[roi][slot] >= blobArea) return;
    } else {
      count[roi] = n + 1;
    }
    x[roi][slot] = cx;
    y[roi][slot] = cy;
    area[roi][slot] = blobArea;
    width[roi][slot] = blobWidth;
    seedX[roi][slot] = seedPx;
    seedY[roi][slot] = seedPy;
  }
}
