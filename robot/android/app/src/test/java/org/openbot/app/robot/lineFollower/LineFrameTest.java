package org.openbot.app.robot.lineFollower;

import static org.junit.Assert.assertArrayEquals;

import org.junit.Test;

public class LineFrameTest {
  // 1 2 3
  // 4 5 6
  private static final int[] PICTURE = {1, 2, 3, 4, 5, 6};

  private static int[] rotate(int rotation) {
    int[] out = new int[PICTURE.length];
    LineFrame.rotate(PICTURE, 3, 2, rotation, out);
    return out;
  }

  @Test
  public void rotate_turnsClockwise() {
    assertArrayEquals(new int[] {4, 1, 5, 2, 6, 3}, rotate(90));
    assertArrayEquals(new int[] {6, 5, 4, 3, 2, 1}, rotate(180));
    assertArrayEquals(new int[] {3, 6, 2, 5, 1, 4}, rotate(270));
  }
}
