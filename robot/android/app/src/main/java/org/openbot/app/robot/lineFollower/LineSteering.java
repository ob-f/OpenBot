package org.openbot.app.robot.lineFollower;

import org.openbot.app.robot.vehicle.Control;

/** Turns line position and angle into left/right wheel speeds (-1 to 1). */
public class LineSteering {
  /** At 60 degrees or more the base speed drops by this share. */
  public static final double CURVE_SLOWDOWN = 0.6;

  public static final double CURVE_FULL_DEG = 60;
  /** Bends below this count as straight. */
  public static final double CURVE_START_DEG = 10;
  /** At full turn the base speed drops by a further share. */
  public static final double TURN_SLOWDOWN = 0.5;
  /** At full turn the inner wheel may reverse to this speed. */
  public static final double PIVOT_REVERSE = 0.3;
  /** Inner wheel runs back at this share of the outer one when searching. */
  public static final double SPIN_REVERSE_SHARE = 1.0;
  /** Line this far off centre (%) starts the edge guard. */
  public static final double EDGE_START = 40;
  /** Line this far off centre (%): turn only, no forward drive. */
  public static final double EDGE_FULL = 80;
  /** Extra pull toward the line at the edge. */
  public static final double EDGE_GAIN = 1.0;
  /** Extra steering from the bend ahead at full speed. */
  public static final double LOOKAHEAD_GAIN = 0.8;
  /** Turn changes below this are noise and get smoothed. */
  public static final double SMOOTH_BAND = 0.15;
  /** Share of a small turn change applied per frame; 1 = no smoothing. */
  public static final double SMOOTHING = 0.5;
  /** Least forward speed while following, so no wheel falls in the motor dead zone. */
  public static final double MIN_DRIVE = 0.15;
  /** Forward speed while the line is lost on a straight. */
  public static final double SEARCH_SPEED = 0.25;

  private final PidController pid = new PidController(1, 0, 0);
  private LineFollowerSettings s = new LineFollowerSettings();
  private double lastError = Double.NaN;
  private double lastTurn = Double.NaN;

  public void apply(LineFollowerSettings settings) {
    s = settings;
  }

  public void reset() {
    pid.reset();
    lastTurn = Double.NaN;
  }

  /** Forgets the last seen line position. */
  public void clearLastError() {
    lastError = Double.NaN;
  }

  /** Error of the last computed frame; NaN when no line was seen since clearLastError(). */
  public double lastError() {
    return lastError;
  }

  /** Weighted error: angle plus position term, about -1.3 to 1.3. */
  public static double combinedError(LineTrackingResult r, double kAngle, double kPos) {
    return kAngle * r.angleDeg / 90.0 + kPos * r.positionPct / 100.0;
  }

  /** speedScale (0-1) lowers the base speed. */
  public Control compute(LineTrackingResult r, double speedScale, long timeMs) {
    double gain = Math.max(0.01, s.steeringGain);
    pid.setGains(1, 0, s.kD);
    pid.setOutputLimit(s.maxCorrection / gain);
    // Edge guard: near the picture edge, less forward and more turn.
    double edge = edgeShare(r);
    double error =
        combinedError(r, s.kAngle, s.kPos)
            + lookAhead(r, speedScale)
            + EDGE_GAIN * edge * r.positionPct / 100.0;
    lastError = error;
    double turn = clamp(gain * pid.update(error, timeMs), -s.maxCorrection, s.maxCorrection);
    turn = smooth(turn);

    // Upper zones see bends early, so brake for them.
    double bend = Math.abs(r.angleDeg);
    if (!Double.isNaN(r.curveDeg)) bend = Math.max(bend, Math.abs(r.curveDeg));
    double curve = clamp((bend - CURVE_START_DEG) / (CURVE_FULL_DEG - CURVE_START_DEG), 0, 1);
    double base = s.baseSpeed * clamp(speedScale, 0, 1) * (1 - CURVE_SLOWDOWN * curve) * (1 - edge);

    // Turn above half the max: slow down more, inner wheel may reverse.
    double sharp = clamp((Math.abs(turn) / s.maxCorrection - 0.5) / 0.5, 0, 1);
    base *= 1 - TURN_SLOWDOWN * sharp;
    // Slowing down for bends or a slow phone must never stop the wheels.
    if (edge < 1 && speedScale > 0) base = Math.max(base, Math.min(MIN_DRIVE, s.baseSpeed));
    double minSpeed = Math.min(s.minSpeed, -PIVOT_REVERSE * sharp);
    return mix(base, turn, minSpeed, s.maxSpeed);
  }

  /** 0 with the line near the centre, 1 at EDGE_FULL or beyond. */
  static double edgeShare(LineTrackingResult r) {
    return clamp((Math.abs(r.positionPct) - EDGE_START) / (EDGE_FULL - EDGE_START), 0, 1);
  }

  /** Steers toward the bend ahead; grows with speed. */
  double lookAhead(LineTrackingResult r, double speedScale) {
    // A sharp corner is turned on the spot, not cut early.
    if (Double.isNaN(r.curveDeg) || r.hasCorner()) return 0;
    double bend = Math.max(0, Math.abs(r.curveDeg) - CURVE_START_DEG) * Math.signum(r.curveDeg);
    double speed = clamp(s.baseSpeed * clamp(speedScale, 0, 1), 0, 1);
    return LOOKAHEAD_GAIN * speed * bend / 90.0;
  }

  // Small jumps (noise) are smoothed; big ones (corners) pass at once.
  private double smooth(double turn) {
    if (!Double.isNaN(lastTurn) && Math.abs(turn - lastTurn) < SMOOTH_BAND) {
      turn = lastTurn + SMOOTHING * (turn - lastTurn);
    }
    lastTurn = turn;
    return turn;
  }

  /** Creeps straight ahead while the line is lost on a straight. */
  public Control search(double speedScale) {
    double forward = Math.min(s.baseSpeed, SEARCH_SPEED) * clamp(speedScale, 0, 1);
    return new Control((float) forward, (float) forward);
  }

  /** Spin on the spot: outer wheel forward, inner back; above 0 turns right. */
  public Control pivot(double direction, double speedScale) {
    float outer = (float) (s.maxSpeed * clamp(speedScale, 0, 1));
    float inner = (float) (-SPIN_REVERSE_SHARE * outer);
    return direction > 0 ? new Control(outer, inner) : new Control(inner, outer);
  }

  /** Left = base + turn, right = base - turn, within the speed limits. */
  static Control mix(double base, double turn, double minSpeed, double maxSpeed) {
    double left = base + turn;
    double right = base - turn;
    double high = Math.max(left, right);
    if (high > maxSpeed) {
      left -= high - maxSpeed;
      right -= high - maxSpeed;
    }
    return new Control(
        (float) clamp(left, minSpeed, maxSpeed), (float) clamp(right, minSpeed, maxSpeed));
  }

  private static double clamp(double value, double min, double max) {
    return Math.max(min, Math.min(max, value));
  }
}
