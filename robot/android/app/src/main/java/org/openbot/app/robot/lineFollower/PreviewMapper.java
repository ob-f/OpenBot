package org.openbot.app.robot.lineFollower;

/** Maps image pixels onto the preview; both are 16:9. */
public final class PreviewMapper {
  private final float scale;
  private final float offsetX;
  private final float offsetY;
  private final int imageWidth;
  private final boolean mirrored;

  public PreviewMapper(
      int viewWidth,
      int viewHeight,
      int imageWidth,
      int imageHeight,
      boolean fitStart,
      boolean mirrored) {
    this.imageWidth = imageWidth;
    this.mirrored = mirrored;
    scale = Math.min(viewWidth / (float) imageWidth, viewHeight / (float) imageHeight);
    float shownWidth = imageWidth * scale;
    float shownHeight = imageHeight * scale;
    offsetX = fitStart ? 0 : (viewWidth - shownWidth) / 2f;
    offsetY = fitStart ? 0 : (viewHeight - shownHeight) / 2f;
  }

  /** Returns {x, y} on the preview for image pixels. */
  public float[] imageToView(float imageX, float imageY) {
    float x = mirrored ? imageWidth - 1 - imageX : imageX;
    return new float[] {x * scale + offsetX, imageY * scale + offsetY};
  }

  /** Returns {x, y} in image pixels for a point on the preview; may be outside the image. */
  public float[] viewToImage(float viewX, float viewY) {
    float x = (viewX - offsetX) / scale;
    return new float[] {mirrored ? imageWidth - 1 - x : x, (viewY - offsetY) / scale};
  }

  public float getScale() {
    return scale;
  }
}
