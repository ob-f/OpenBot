package org.openbot.app.robot.lineFollower;

import java.util.ArrayDeque;
import java.util.Arrays;
import org.openbot.app.robot.vehicle.Control;

/** Drives the real detector and controller along a line with one corner. Distances in metres. */
final class TrackSimulator {
  private static final int FLOOR = 0xFFC0C0C0;
  private static final int LINE = 0xFF101010;
  private static final long FRAME_MS = 50;
  private static final double AFTER = 1;
  private static final double CAMERA_HEIGHT = 0.15;

  // Phone upright by default.
  int width = 180;
  int height = 320;
  double fovDeg = 45;
  double tiltDeg = 35;
  double tape = 0.025;
  double startOffset = 0;
  /** Length of the line before the corner. */
  double before = 1;
  /** Frames between a picture and its motor command. */
  int delayFrames = 2;
  /** Seconds the motors need to follow a command. */
  double motorLag = 0.1;
  /** Power below which a wheel stands still. */
  double deadPower = 0;
  /** Speed (m/s) at full power. */
  double topSpeed = 0.7;

  /** A slow wheel is pulled along at this share of the other side's speed (4-wheel drive). */
  double drag = 0;
  /** Wheels slip sideways in a turn: the robot turns this many times slower. */
  double slip = 1;

  double wheelTrack = 0.2;
  /** Steers with its front wheels, like the RC truck. */
  boolean carSteering;

  /** Distance along the line after the corner, in metres. */
  double reached;

  /** Furthest from the line on the second half of the way to the corner, in metres. */
  double swing;

  LineFollowerController controller;

  /** Drives until the robot stops; true when it got to the end of the line. */
  boolean run(double cornerDeg, double speed) {
    LineDetector detector = new LineDetector();
    controller = new LineFollowerController();
    controller.setCarSteering(carSteering);
    controller.onCameraReady();
    controller.start();
    double turn = Math.toRadians(cornerDeg);
    double endX = AFTER * Math.sin(turn);
    double endY = before + AFTER * Math.cos(turn);
    double x = startOffset;
    double y = 0;
    // Clockwise from straight ahead, like the corner.
    double heading = 0;
    reached = 0;
    swing = 0;
    double left = 0;
    double right = 0;
    ArrayDeque<Control> delayed = new ArrayDeque<>();
    for (int i = 0; i < delayFrames; i++) delayed.add(LineFollowerController.STOP);
    int[] picture = new int[width * height];
    for (long now = 0; now < 60000; now += FRAME_MS) {
      draw(picture, x, y, heading, endX, endY);
      double position = detector.findLine(picture, width, height);
      delayed.add(controller.onFrame(position, speed, now));
      if (!controller.getState().isRunning()) break;
      Control c = delayed.remove();
      double follow = Math.min(1, FRAME_MS / 1000.0 / Math.max(motorLag, 1e-3));
      left += (turning(c.getLeft()) - left) * follow;
      right += (turning(c.getRight()) - right) * follow;
      double leftWheels = pulled(left, right, c.getLeft());
      double rightWheels = pulled(right, left, c.getRight());
      double forward = (leftWheels + rightWheels) / 2 * topSpeed;
      double turnRate = (leftWheels - rightWheels) * topSpeed / wheelTrack / slip;
      if (carSteering) {
        // Same mix as the firmware: 90 degrees of servo at full difference, 0.3 m wheelbase.
        double wheel = Math.min(Math.toRadians(30), (left - right) * Math.PI / 4);
        wheel = Math.max(-Math.toRadians(30), wheel);
        turnRate = forward * Math.tan(wheel) / 0.3;
      }
      if (y > before / 2 && y < before * 0.95) swing = Math.max(swing, Math.abs(x));
      double seconds = FRAME_MS / 1000.0;
      heading += turnRate * seconds;
      x += forward * Math.sin(heading) * seconds;
      y += forward * Math.cos(heading) * seconds;
      double along = x * Math.sin(turn) + (y - before) * Math.cos(turn);
      double beside = x * Math.cos(turn) - (y - before) * Math.sin(turn);
      if (Math.abs(beside) < 0.1 && Math.cos(heading - turn) > 0.7) {
        reached = Math.max(reached, along);
      }
    }
    return reached > AFTER * 0.6;
  }

  private double turning(double power) {
    return Math.signum(power) * Math.max(0, (Math.abs(power) - deadPower) / (1 - deadPower));
  }

  // Only a wheel driven backwards resists the pull of the other side.
  private double pulled(double wheel, double other, double power) {
    return power < 0 ? wheel : Math.max(wheel, drag * other);
  }

  private void draw(int[] out, double x, double y, double heading, double endX, double endY) {
    Arrays.fill(out, FLOOR);
    double focal = width / 2.0 / Math.tan(Math.toRadians(fovDeg) / 2);
    double sin = Math.sin(Math.toRadians(tiltDeg));
    double cos = Math.cos(Math.toRadians(tiltDeg));
    for (int v = LineDetector.bandTop(height); v < LineDetector.bandBottom(height); v++) {
      double dy = (v - (height - 1) / 2.0) / focal;
      double down = dy * cos + sin;
      if (down <= 1e-6) continue;
      double t = CAMERA_HEIGHT / down;
      double ahead = t * (cos - dy * sin);
      for (int u = 0; u < width; u++) {
        double side = t * (u - (width - 1) / 2.0) / focal;
        double px = x + ahead * Math.sin(heading) + side * Math.cos(heading);
        double py = y + ahead * Math.cos(heading) - side * Math.sin(heading);
        double d =
            Math.min(distance(px, py, 0, 0, 0, before), distance(px, py, 0, before, endX, endY));
        if (d <= tape / 2) out[v * width + u] = LINE;
      }
    }
  }

  // Distance from a point to a line piece.
  private static double distance(double x, double y, double ax, double ay, double bx, double by) {
    double dx = bx - ax;
    double dy = by - ay;
    double t = ((x - ax) * dx + (y - ay) * dy) / (dx * dx + dy * dy);
    t = Math.max(0, Math.min(1, t));
    return Math.hypot(x - ax - t * dx, y - ay - t * dy);
  }
}
