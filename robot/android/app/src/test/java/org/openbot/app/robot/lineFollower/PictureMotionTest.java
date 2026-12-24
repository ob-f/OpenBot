package org.openbot.app.robot.lineFollower;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import org.junit.Test;

public class PictureMotionTest {
  private final PictureMotion motion = new PictureMotion();

  private static int[] grey(int size, int level) {
    int[] pixels = new int[size];
    Arrays.fill(pixels, 0xFF000000 | level * 0x010101);
    return pixels;
  }

  @Test
  public void firstPicture_isUnknown() {
    assertEquals(Double.NaN, motion.update(grey(128, 50), 16, 8), 0);
    motion.update(grey(128, 50), 16, 8);
    motion.reset();
    assertEquals(Double.NaN, motion.update(grey(128, 50), 16, 8), 0);
  }

  @Test
  public void reportsMeanGreyChange() {
    motion.update(grey(128, 50), 16, 8);
    assertEquals(0, motion.update(grey(128, 50), 16, 8), 0);
    assertEquals(10, motion.update(grey(128, 60), 16, 8), 0);
    // Half of the picture changes by 20.
    int[] half = grey(128, 60);
    Arrays.fill(half, 0, 64, 0xFF282828);
    assertEquals(10, motion.update(half, 16, 8), 0);
  }

  @Test
  public void sizeChange_startsAgain() {
    motion.update(grey(128, 50), 16, 8);
    assertEquals(Double.NaN, motion.update(grey(128, 90), 8, 16), 0);
    assertEquals(Double.NaN, motion.update(grey(4, 90), 2, 2), 0);
  }
}
