package org.openbot.app.robot.lineFollower;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class HsvRangeTest {

  @Test
  public void normalHue_doesNotWrap() {
    HsvRange range = new HsvRange(40, 85, 80, 255, 50, 255);
    assertFalse(range.wrapsHue());
  }

  @Test
  public void redHue_wrapsAndContainsBothEnds() {
    HsvRange range = new HsvRange(170, 10, 100, 255, 70, 255);
    assertTrue(range.wrapsHue());
    assertTrue(range.contains(175, 200, 200));
    assertTrue(range.contains(5, 200, 200));
    assertFalse(range.contains(90, 200, 200));
  }

  @Test
  public void contains_checksSaturationAndValue() {
    HsvRange range = new HsvRange(40, 85, 80, 255, 50, 255);
    assertTrue(range.contains(60, 100, 100));
    assertFalse(range.contains(60, 40, 100));
    assertFalse(range.contains(60, 100, 20));
  }

  @Test
  public void values_areClampedAndOrdered() {
    HsvRange range = new HsvRange(-5, 300, 255, 10, 400, -1);
    assertEquals(0, range.hMin);
    assertEquals(179, range.hMax);
    assertEquals(10, range.sMin);
    assertEquals(255, range.sMax);
    assertEquals(0, range.vMin);
    assertEquals(255, range.vMax);
  }

  @Test
  public void equalRanges_areEqual() {
    assertEquals(new HsvRange(1, 2, 3, 4, 5, 6), new HsvRange(1, 2, 3, 4, 5, 6));
    assertEquals(
        new HsvRange(1, 2, 3, 4, 5, 6).hashCode(), new HsvRange(1, 2, 3, 4, 5, 6).hashCode());
  }

  @Test
  public void toHsv_usesRangeUnits() {
    assertArrayEquals(new int[] {0, 255, 255}, HsvRange.toHsv(255, 0, 0));
    assertArrayEquals(new int[] {60, 255, 255}, HsvRange.toHsv(0, 255, 0));
    assertArrayEquals(new int[] {120, 255, 128}, HsvRange.toHsv(0, 0, 128));
    assertArrayEquals(new int[] {0, 0, 0}, HsvRange.toHsv(0, 0, 0));
  }

  @Test
  public void fromRgb_blackAndWhite_matchThePresets() {
    assertEquals(ColorPreset.BLACK.getRange(), HsvRange.fromRgb(0, 0, 0));
    HsvRange white = HsvRange.fromRgb(255, 255, 255);
    assertTrue(white.contains(100, 20, 230));
    assertFalse(white.contains(100, 20, 120));
  }

  @Test
  public void fromRgb_colour_keepsItsHue() {
    HsvRange blue = HsvRange.fromRgb(0, 0, 255);
    assertTrue(blue.contains(120, 200, 200));
    assertFalse(blue.contains(60, 200, 200));
    // Red sits at hue 0, so its range wraps.
    assertTrue(HsvRange.fromRgb(255, 0, 0).wrapsHue());
  }

  @Test
  public void text_keepsTheRange() {
    HsvRange range = new HsvRange(170, 10, 100, 255, 70, 255);
    assertEquals(range, HsvRange.fromText(range.toText()));
  }

  @Test
  public void brokenText_givesNoRange() {
    assertNull(HsvRange.fromText(null));
    assertNull(HsvRange.fromText("1,2,3"));
    assertNull(HsvRange.fromText("1,2,3,4,5,x"));
  }
}
