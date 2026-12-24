package org.openbot.app.robot.lineFollower;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

public class LinePathTest {
  static final int W = 320;
  static final int H = 180;

  private byte[] mask;
  private LinePath path;

  @Before
  public void setUp() {
    mask = new byte[W * H];
    path = new LinePath();
  }

  static void fill(byte[] mask, int x0, int y0, int x1, int y1) {
    for (int y = y0; y <= y1; y++) {
      for (int x = x0; x <= x1; x++) mask[y * W + x] = (byte) 255;
    }
  }

  @Test
  public void straightLine_endsAtTopWithoutCorner() {
    fill(mask, 158, 60, 162, 170);
    path.set(mask, W, H, 60, 175);
    assertTrue(path.trace(160, 165, 160, 165));
    assertEquals(160, path.endX(), 1.5);
    assertEquals(61, path.endY(), 2);
    assertTrue(path.cornerOffset() < 3);
  }

  @Test
  public void lTurn_findsCornerAndEnd() {
    fill(mask, 158, 88, 162, 170);
    fill(mask, 60, 88, 162, 92);
    path.set(mask, W, H, 60, 175);
    assertTrue(path.trace(160, 165, 160, 165));
    assertEquals(61, path.endX(), 2);
    assertEquals(90, path.endY(), 2);
    assertEquals(160, path.cornerX(), 4);
    assertEquals(90, path.cornerY(), 4);
    assertTrue(path.cornerOffset() > 40);
  }

  @Test
  public void separateBlob_isNotPartOfTheLine() {
    fill(mask, 158, 60, 162, 170);
    fill(mask, 200, 70, 210, 80);
    path.set(mask, W, H, 60, 175);
    path.trace(160, 165);
    assertTrue(path.contains(160, 70));
    assertFalse(path.contains(205, 75));
  }

  @Test
  public void startOffTheLine_tracesNothing() {
    fill(mask, 158, 60, 162, 170);
    path.set(mask, W, H, 60, 175);
    assertFalse(path.trace(100, 100));
    assertFalse(path.isTraced());
    assertTrue(Float.isNaN(path.endX()));
  }

  @Test
  public void rowsOutsideTheRegion_areIgnored() {
    fill(mask, 158, 20, 162, 170);
    path.set(mask, W, H, 60, 175);
    path.trace(160, 165);
    assertEquals(60, path.endY(), 2);
    assertFalse(path.contains(160, 30));
  }
}
