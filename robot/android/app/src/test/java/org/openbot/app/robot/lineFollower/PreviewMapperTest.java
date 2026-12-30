package org.openbot.app.robot.lineFollower;

import static org.junit.Assert.assertArrayEquals;

import org.junit.Test;

public class PreviewMapperTest {

  @Test
  public void sameAspect_scalesOnly() {
    PreviewMapper m = new PreviewMapper(1280, 720, 320, 180, false, false);
    assertArrayEquals(new float[] {320, 180}, m.imageToView(80, 45), 0.01f);
  }

  @Test
  public void fitCenter_skipsSideBars() {
    // 16:9 picture in a wider view leaves 160 px bars left and right.
    PreviewMapper m = new PreviewMapper(1600, 720, 320, 180, false, false);
    assertArrayEquals(new float[] {160, 0}, m.imageToView(0, 0), 0.01f);
  }

  @Test
  public void fitStart_hasNoOffset() {
    PreviewMapper m = new PreviewMapper(720, 1600, 180, 320, true, false);
    assertArrayEquals(new float[] {360, 640}, m.imageToView(90, 160), 0.01f);
  }

  @Test
  public void mirrored_flipsX() {
    PreviewMapper m = new PreviewMapper(320, 180, 320, 180, false, true);
    assertArrayEquals(new float[] {10, 20}, m.imageToView(309, 20), 0.01f);
  }

  @Test
  public void viewToImage_undoesImageToView() {
    PreviewMapper m = new PreviewMapper(1600, 720, 320, 180, false, true);
    float[] view = m.imageToView(40, 70);
    assertArrayEquals(new float[] {40, 70}, m.viewToImage(view[0], view[1]), 0.01f);
  }
}
