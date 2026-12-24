package org.openbot.app.robot.lineFollower;

import androidx.annotation.Nullable;
import java.util.Arrays;

/** Picks the line blob per ROI and measures the line. */
public class LineTracker {
  /** Largest sideways jump, as a share of the image width. */
  public static final double MAX_JUMP_FRACTION = 0.3;
  /** How long the last line position is remembered. */
  public static final long MEMORY_MS = 300;
  /** Corner must sit this share of the image width off the chord. */
  public static final double CORNER_MIN_OFFSET = 0.05;
  /** Bends at or above this many degrees count as a corner. */
  public static final double CORNER_MIN_DEG = 60;
  /** Blobs thinner than this share of the tape width are seams. */
  public static final double THIN_SHARE = 0.4;
  /** Blobs smaller than this share of the tape area are specks. */
  public static final double SPECK_SHARE = 0.25;
  /** Line this far (px) past a bend on the straight way: a crossing. */
  public static final int CROSSING_CHECK_PX = 12;
  /** At a T-junction the robot turns this way (degrees). */
  public static final double JUNCTION_TURN_DEG = -90;
  /** Weight of the old tape width and area per frame. */
  public static final double WIDTH_SMOOTHING = 0.8;

  private static final double[] ROI_WEIGHTS = {0.5, 0.3, 0.2};
  private static final int N = LineCandidates.ROI_COUNT;

  private final float[] lastX = new float[N];
  // Tape width per zone, kept across resets; NaN until learned.
  private final float[] lineWidth = {Float.NaN, Float.NaN, Float.NaN};
  // Tape area per zone; NaN until learned.
  private final float[] lineArea = {Float.NaN, Float.NaN, Float.NaN};
  private long lastSeenMs;
  private boolean hasLast;
  private final double[] ground = new double[2];
  // The last bend checked was a crossing.
  private boolean crossing;
  // Where the line meets the bar of a T-junction, in image pixels.
  private final float[] junction = new float[2];

  public LineTracker() {
    reset();
  }

  public final void reset() {
    Arrays.fill(lastX, Float.NaN);
    hasLast = false;
  }

  public LineTrackingResult update(LineCandidates c, BirdsEyeMapper mapper, long timestampMs) {
    return update(c, null, mapper, timestampMs);
  }

  /** Starts at the blob closest to the robot; upper zones use only its line. */
  public LineTrackingResult update(
      LineCandidates c, @Nullable LinePath path, BirdsEyeMapper mapper, long timestampMs) {
    boolean memory = hasLast && timestampMs - lastSeenMs <= MEMORY_MS;
    float maxJump = (float) (MAX_JUMP_FRACTION * c.imageWidth);
    boolean[] found = new boolean[N];
    float startWidth = 0;
    float[] xs = new float[N];
    float[] ys = new float[N];
    Arrays.fill(xs, Float.NaN);
    Arrays.fill(ys, Float.NaN);

    for (int i = 0; i < N; i++) {
      float expected;
      boolean hasReference;
      if (i > 0 && found[i - 1]) {
        float slope = i > 1 && found[i - 2] ? xs[i - 1] - xs[i - 2] : 0;
        expected = xs[i - 1] + slope;
        hasReference = true;
      } else if (memory && !Float.isNaN(lastX[i])) {
        expected = lastX[i];
        hasReference = true;
      } else {
        expected = c.imageWidth / 2f;
        hasReference = false;
      }
      LinePath line = path != null && path.isTraced() ? path : null;
      int best = nearest(c, i, expected, line, lineWidth[i], lineArea[i]);
      if (best < 0) continue;
      // Same connected line: no jump limit.
      if (line == null && hasReference && Math.abs(c.x[i][best] - expected) > maxJump) continue;
      found[i] = true;
      xs[i] = c.x[i][best];
      ys[i] = c.y[i][best];
      lineWidth[i] = learn(lineWidth[i], c.width[i][best]);
      lineArea[i] = learn(lineArea[i], c.area[i][best]);
      if (path != null && line == null) {
        path.trace(c.seedX[i][best], c.seedY[i][best], xs[i], ys[i]);
        startWidth = c.width[i][best];
      }
    }

    boolean detected = found[0] || found[1];
    if (detected) {
      System.arraycopy(xs, 0, lastX, 0, N);
      lastSeenMs = timestampMs;
      hasLast = true;
    }

    double positionPct = 0;
    double confidence = 0;
    for (int i = 0; i < N; i++) {
      if (found[i]) confidence += ROI_WEIGHTS[i];
    }
    for (int i = 0; i < N; i++) {
      if (found[i]) {
        double half = c.imageWidth / 2.0;
        positionPct = clamp((xs[i] - (c.imageWidth - 1) / 2.0) / half * 100, -100, 100);
        break;
      }
    }
    double angleDeg = 0;
    double curveDeg = Double.NaN;
    float endX = Float.NaN;
    float endY = Float.NaN;
    double turnDeg = Double.NaN;
    double endPct = Double.NaN;
    float cornerX = Float.NaN;
    float cornerY = Float.NaN;
    if (detected) {
      double[][] pts = groundPoints(found, xs, ys, mapper);
      angleDeg = fitAngle(pts);
      if (pts[0] != null && pts[1] != null && pts[2] != null) {
        curveDeg = segmentAngle(pts[1], pts[2]) - segmentAngle(pts[0], pts[1]);
      }
      if (path != null && path.isTraced()) {
        endX = path.endX();
        endY = path.endY();
        if (isJunction(path, found, xs, ys, startWidth)) {
          crossing = false;
          turnDeg = JUNCTION_TURN_DEG;
          cornerX = junction[0];
          cornerY = junction[1];
          endPct = Math.signum(JUNCTION_TURN_DEG) * 100;
        } else {
          turnDeg = cornerTurn(c, path, startWidth, found, xs, ys, mapper);
          cornerX = path.cornerX();
          cornerY = path.cornerY();
          // At a crossing the end point may be on a side arm, so skip its side.
          if (!crossing) {
            endPct =
                clamp((endX - (c.imageWidth - 1) / 2.0) / (c.imageWidth / 2.0) * 100, -100, 100);
          }
        }
        // A corner ahead sets the bend, so the robot brakes early.
        if (!Double.isNaN(turnDeg)) curveDeg = clamp(turnDeg, -90, 90);
      }
    } else {
      confidence = 0;
    }
    boolean corner = !Double.isNaN(turnDeg);
    return new LineTrackingResult(
        detected,
        found,
        xs,
        ys,
        positionPct,
        angleDeg,
        curveDeg,
        confidence,
        timestampMs,
        endX,
        endY,
        corner ? cornerX : Float.NaN,
        corner ? cornerY : Float.NaN,
        turnDeg,
        corner ? cornerY / (double) c.imageHeight : Double.NaN,
        endPct);
  }

  // Turn (degrees, + right) from start->corner to corner->end; NaN if none.
  private double cornerTurn(
      LineCandidates c,
      LinePath path,
      float startWidth,
      boolean[] found,
      float[] xs,
      float[] ys,
      BirdsEyeMapper mapper) {
    crossing = false;
    // Wide lines need a bigger offset, so their width is no corner.
    double minPx = Math.max(CORNER_MIN_OFFSET * c.imageWidth, startWidth);
    if (path.cornerOffset() < minPx) return Double.NaN;
    int first = found[0] ? 0 : 1;
    crossing = goesStraightOn(path, xs[first], ys[first], startWidth);
    if (crossing) return Double.NaN;
    double[] start = new double[2];
    double[] corner = new double[2];
    double[] end = new double[2];
    if (!mapper.toGround(xs[first], ys[first], start)
        || !mapper.toGround(path.cornerX(), path.cornerY(), corner)
        || !mapper.toGround(path.endX(), path.endY(), end)) {
      return Double.NaN;
    }
    double turn = segmentAngle(corner, end) - segmentAngle(start, corner);
    turn = (turn + 540) % 360 - 180;
    return Math.abs(turn) >= CORNER_MIN_DEG ? turn : Double.NaN;
  }

  // T-junction: the line ends in a bar going left and right.
  private boolean isJunction(LinePath path, boolean[] found, float[] xs, float[] ys, float width) {
    int first = found[0] ? 0 : 1;
    if (first + 1 >= N || !found[first + 1] || width <= 0) return false;
    double dx = xs[first + 1] - xs[first];
    double dy = ys[first + 1] - ys[first];
    double len = Math.hypot(dx, dy);
    if (len < 1) return false;
    dx /= len;
    dy /= len;
    // Walk up the line to where it ends (far edge of the bar).
    int steps = 0;
    while (steps < 1000
        && path.contains(
            (int) Math.round(xs[first] + dx * (steps + 1)),
            (int) Math.round(ys[first] + dy * (steps + 1)))) {
      steps++;
    }
    double bx = xs[first] + dx * (steps - width / 2.0);
    double by = ys[first] + dy * (steps - width / 2.0);
    for (int side = -1; side <= 1; side += 2) {
      for (int k = 1; k <= 3; k++) {
        double d = side * (width + CROSSING_CHECK_PX * k / 3.0);
        if (!path.contains((int) Math.round(bx - dy * d), (int) Math.round(by + dx * d))) {
          return false;
        }
      }
    }
    junction[0] = (float) bx;
    junction[1] = (float) by;
    return true;
  }

  // True when the line also goes straight on past the bend (crossing).
  private static boolean goesStraightOn(LinePath path, float startX, float startY, float width) {
    double dx = path.cornerX() - startX;
    double dy = path.cornerY() - startY;
    double len = Math.hypot(dx, dy);
    if (len < 1) return false;
    for (int k = 1; k <= 3; k++) {
      double d = len + width + CROSSING_CHECK_PX * k / 3.0;
      int x = (int) Math.round(startX + dx / len * d);
      int y = (int) Math.round(startY + dy / len * d);
      if (!path.contains(x, y)) return false;
    }
    return true;
  }

  // Smoothed tape size; much bigger values (corner) are skipped.
  private static float learn(float known, float value) {
    if (Float.isNaN(known)) return value;
    if (value > 2 * known) return known;
    return (float) (WIDTH_SMOOTHING * known + (1 - WIDTH_SMOOTHING) * value);
  }

  private static int nearest(
      LineCandidates c,
      int roi,
      float expected,
      @Nullable LinePath line,
      float tapeWidth,
      float tapeArea) {
    int best = -1;
    float bestDistance = Float.MAX_VALUE;
    for (int k = 0; k < c.count[roi]; k++) {
      if (!Float.isNaN(tapeWidth) && c.width[roi][k] < THIN_SHARE * tapeWidth) continue;
      if (!Float.isNaN(tapeArea) && c.area[roi][k] < SPECK_SHARE * tapeArea) continue;
      if (line != null && !line.contains(c.seedX[roi][k], c.seedY[roi][k])) continue;
      float d = Math.abs(c.x[roi][k] - expected);
      if (d < bestDistance) {
        bestDistance = d;
        best = k;
      }
    }
    return best;
  }

  private double[][] groundPoints(boolean[] found, float[] xs, float[] ys, BirdsEyeMapper mapper) {
    double[][] pts = new double[N][];
    for (int i = 0; i < N; i++) {
      if (found[i] && mapper.toGround(xs[i], ys[i], ground)) {
        pts[i] = new double[] {ground[0], ground[1]};
      }
    }
    return pts;
  }

  /** Least-squares fit of lateral = a + b * forward; returns atan(b) in degrees. */
  static double fitAngle(double[][] pts) {
    int n = 0;
    double sz = 0, sx = 0, szz = 0, szx = 0;
    for (double[] p : pts) {
      if (p == null) continue;
      n++;
      sz += p[1];
      sx += p[0];
      szz += p[1] * p[1];
      szx += p[1] * p[0];
    }
    if (n < 2) return 0;
    double denominator = n * szz - sz * sz;
    if (Math.abs(denominator) < 1e-9) return 0;
    double slope = (n * szx - sz * sx) / denominator;
    return Math.toDegrees(Math.atan(slope));
  }

  private static double segmentAngle(double[] near, double[] far) {
    return Math.toDegrees(Math.atan2(far[0] - near[0], far[1] - near[1]));
  }

  private static double clamp(double value, double min, double max) {
    return Math.max(min, Math.min(max, value));
  }
}
