package org.openbot.app.robot.lineFollower;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

public class StallBoostTest {
  private StallBoost boost;

  @Before
  public void setUp() {
    boost = new StallBoost();
  }

  @Test
  public void moving_noBoost() {
    for (long t = 0; t < 1000; t += 50) boost.update(true, 5, t);
    assertEquals(0, boost.boost(), 1e-9);
  }

  @Test
  public void stuck_raisesPowerAfterStallTime() {
    boost.update(true, 0.5, 0);
    assertEquals(0, boost.update(true, 0.5, StallBoost.STALL_MS - 1), 1e-9);
    assertEquals(StallBoost.STEP, boost.update(true, 0.5, StallBoost.STALL_MS), 1e-9);
    for (long t = StallBoost.STALL_MS; t < 10000; t += 50) boost.update(true, 0.5, t);
    assertEquals(StallBoost.MAX_BOOST, boost.boost(), 1e-9);
  }

  @Test
  public void movingAgain_lowersPowerSlowly() {
    for (long t = 0; t < 1000; t += 50) boost.update(true, 0.5, t);
    double stuck = boost.boost();
    double after = boost.update(true, 5, 1000);
    assertEquals(stuck - StallBoost.DECAY, after, 1e-9);
  }

  @Test
  public void notDriving_neverCountsAsStuck() {
    for (long t = 0; t < 1000; t += 50) boost.update(false, 0, t);
    assertEquals(0, boost.boost(), 1e-9);
  }

  @Test
  public void reset_clearsBoost() {
    for (long t = 0; t < 1000; t += 50) boost.update(true, 0, t);
    assertTrue(boost.boost() > 0);
    boost.reset();
    assertEquals(0, boost.boost(), 1e-9);
  }
}
