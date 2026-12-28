package org.openbot.app.robot.lineFollower;

import java.util.Arrays;

/** Walks along the line in a small line / no line picture. For the screen only, not for driving. */
class PathTracer {
  /** A thinner line (cells) is too far away to trust. */
  static final double MIN_WIDTH = 2;

  private static final int MAX_POINTS = 80;
  // Step length, as a share of the line width; the look-ahead circle must be wider than the line.
  private static final double STEP = 0.8;
  private static final double MIN_STEP = 3;
  // Turns up to this are followed; more would walk back.
  private static final double MAX_TURN = Math.toRadians(110);
  // More line than this on the circle is a shadow or furniture.
  private static final double MAX_ARC = Math.toRadians(150);
  // Points closer than this (cells) to a straight line are left out.
  private static final double STRAIGHT = 0.5;

  private boolean[] line;
  private int width;
  private int height;
  private final double[] xs = new double[MAX_POINTS];
  private final double[] ys = new double[MAX_POINTS];

  /**
   * Starts at a line cell and heads up the picture. Returns x, y pairs from the point closest to
   * (dotX, dotY) on: few on straight parts, more in curves.
   */
  double[] trace(boolean[] line, int width, int height, int startX, int startY, double[] dot) {
    this.line = line;
    this.width = width;
    this.height = height;
    int count = walk(startX, startY);
    int first = 0;
    for (int i = 1; i < count; i++) {
      if (distance(i, dot[0], dot[1]) < distance(first, dot[0], dot[1])) first = i;
    }
    xs[first] = dot[0];
    ys[first] = dot[1];
    smooth(first, count);
    boolean[] keep = new boolean[count];
    keep[first] = true;
    keep[count - 1] = true;
    keepBends(first, count - 1, keep);
    double[] path = new double[2 * count];
    int size = 0;
    for (int i = first; i < count; i++) {
      if (!keep[i]) continue;
      path[size++] = xs[i];
      path[size++] = ys[i];
    }
    return Arrays.copyOf(path, size);
  }

  private int walk(double x, double y) {
    double heading = -Math.PI / 2;
    double lineWidth = lineWidth(x, y);
    int count = 0;
    while (count < MAX_POINTS) {
      xs[count] = x;
      ys[count] = y;
      count++;
      if (lineWidth < MIN_WIDTH) break;
      double step = Math.max(MIN_STEP, STEP * lineWidth);
      // At the edge only part of the line is seen, which would bend the path.
      if (!isInside(x + step * Math.cos(heading), y + step * Math.sin(heading))) break;
      double next = nextHeading(x, y, heading, step);
      // In a crossing the ways only separate on a bigger circle.
      if (Double.isNaN(next)) next = nextHeading(x, y, heading, step *= 1.6);
      if (Double.isNaN(next)) break;
      double nextX = x + step * Math.cos(next);
      double nextY = y + step * Math.sin(next);
      if (!isOnLine(x, y, nextX, nextY) || wasHere(nextX, nextY, count, step)) break;
      x = nextX;
      y = nextY;
      heading = next;
      // Crossings and holes must not change the width much.
      lineWidth = Math.max(0.7 * lineWidth, Math.min(1.1 * lineWidth, lineWidth(x, y)));
    }
    return count;
  }

  // Direction of the line on a circle around the point: the piece closest to straight on.
  private double nextHeading(double x, double y, double heading, double radius) {
    double angleStep = 0.5 / radius;
    double best = Double.NaN;
    double start = Double.NaN;
    double last = Double.NaN;
    for (double turn = -MAX_TURN; turn <= MAX_TURN + 2 * angleStep; turn += angleStep) {
      double angle = heading + turn;
      boolean hit =
          turn <= MAX_TURN && isLine(x + radius * Math.cos(angle), y + radius * Math.sin(angle));
      if (hit) {
        if (Double.isNaN(start)) start = turn;
        last = turn;
      } else if (!Double.isNaN(start) && turn - last > 1.5 * angleStep) {
        if (last - start > MAX_ARC) return Double.NaN;
        double middle = (start + last) / 2;
        boolean clear = (last - start) * radius + 0.5 >= MIN_WIDTH;
        if (clear && (Double.isNaN(best) || Math.abs(middle) < Math.abs(best))) best = middle;
        start = Double.NaN;
      }
    }
    return heading + best;
  }

  // The drawn piece must lie on the line, not jump over floor.
  private boolean isOnLine(double x, double y, double toX, double toY) {
    int steps = (int) Math.ceil(2 * Math.hypot(toX - x, toY - y));
    int misses = 0;
    for (int i = 1; i <= steps; i++) {
      if (!isLine(x + (toX - x) * i / steps, y + (toY - y) * i / steps)) misses++;
    }
    return misses <= 0.2 * steps;
  }

  private boolean wasHere(double x, double y, int count, double step) {
    for (int i = 0; i < count - 1; i++) if (distance(i, x, y) < 0.7 * step) return true;
    return false;
  }

  // Shortest way across the line through this point, of 4 directions.
  private double lineWidth(double x, double y) {
    double shortest = Double.MAX_VALUE;
    for (int i = 0; i < 4; i++) {
      double dx = Math.cos(i * Math.PI / 4) / 2;
      double dy = Math.sin(i * Math.PI / 4) / 2;
      int steps = 1;
      for (int k = 1; isLine(x + k * dx, y + k * dy); k++) steps++;
      for (int k = 1; isLine(x - k * dx, y - k * dy); k++) steps++;
      shortest = Math.min(shortest, steps / 2.0);
    }
    return shortest;
  }

  private boolean isInside(double x, double y) {
    return Math.round(x) >= 0
        && Math.round(y) >= 0
        && Math.round(x) < width
        && Math.round(y) < height;
  }

  private boolean isLine(double x, double y) {
    return isInside(x, y) && line[(int) Math.round(y) * width + (int) Math.round(x)];
  }

  private double distance(int i, double x, double y) {
    return Math.hypot(xs[i] - x, ys[i] - y);
  }

  private void smooth(int first, int count) {
    double x = xs[first];
    double y = ys[first];
    for (int i = first + 1; i < count - 1; i++) {
      double oldX = xs[i];
      double oldY = ys[i];
      xs[i] = (x + 2 * oldX + xs[i + 1]) / 4;
      ys[i] = (y + 2 * oldY + ys[i + 1]) / 4;
      x = oldX;
      y = oldY;
    }
  }

  // Keeps the points a straight line between from and to would miss.
  private void keepBends(int from, int to, boolean[] keep) {
    double dx = xs[to] - xs[from];
    double dy = ys[to] - ys[from];
    double length = Math.hypot(dx, dy);
    double farthest = STRAIGHT;
    int bend = -1;
    for (int i = from + 1; i < to; i++) {
      double off =
          length == 0
              ? distance(i, xs[from], ys[from])
              : Math.abs(dx * (ys[i] - ys[from]) - dy * (xs[i] - xs[from])) / length;
      if (off > farthest) {
        farthest = off;
        bend = i;
      }
    }
    if (bend < 0) return;
    keep[bend] = true;
    keepBends(from, bend, keep);
    keepBends(bend, to, keep);
  }
}
