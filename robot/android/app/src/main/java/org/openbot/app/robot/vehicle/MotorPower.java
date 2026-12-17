package org.openbot.app.robot.vehicle;

/** Per-robot motor power: lifts weak wheel commands and limits strong ones. */
public final class MotorPower {
  /** Least motor power (share of full) that still turns the wheels. */
  public static final double MIN_POWER = 0.5;
  /** Commands below this mean the wheel stays still. */
  public static final double DEADZONE = 0.1;
  /** Real motor power when spinning on the spot, in every speed mode. */
  public static final double SPIN_POWER = 0.65;
  /** Spin power added per second while the line is not found. */
  public static final double SPIN_RAMP_PER_S = 0.15;
  /** Spin power limit, so the camera can still see the line. */
  public static final double SPIN_MAX_POWER = 0.85;

  /** Motor power limits of one robot type, as shares of full power. */
  public static final class Profile {
    final double minPower;
    final double spinPower;
    final double spinMaxPower;
    final double maxPower;

    Profile(double minPower, double spinPower, double spinMaxPower, double maxPower) {
      this.minPower = minPower;
      this.spinPower = spinPower;
      this.spinMaxPower = spinMaxPower;
      this.maxPower = maxPower;
    }
  }

  public static final Profile DEFAULT = new Profile(MIN_POWER, SPIN_POWER, SPIN_MAX_POWER, 1);
  /** TT motors are fast: lower floor and gentler spin. */
  public static final Profile TT = new Profile(0.2, 0.3, 0.4, 1);

  private MotorPower() {}

  /** Profile for the robot type the board reports; unknown types use DEFAULT. */
  public static Profile forRobot(String vehicleType) {
    if ("RTR_TT".equals(vehicleType) || "RTR_TT2".equals(vehicleType)) return TT;
    return DEFAULT;
  }

  /** Extra spin power after spinning this long, up to full. */
  public static double spinRamp(long spinMs) {
    return spinRamp(spinMs, DEFAULT);
  }

  public static double spinRamp(long spinMs, Profile p) {
    return Math.min(p.spinMaxPower - p.spinPower, SPIN_RAMP_PER_S * Math.max(0, spinMs) / 1000.0);
  }

  public static Control compensate(Control c, int multiplier, double boost, boolean spin) {
    return compensate(c, multiplier, boost, spin, DEFAULT);
  }

  /** multiplier is the speed mode value (0-255); boost 0-1; spin uses the profile spin power. */
  public static Control compensate(
      Control c, int multiplier, double boost, boolean spin, Profile p) {
    double share = multiplier / 255.0;
    if (share <= 0) return c;
    if (spin) {
      double command = Math.min(1, Math.min(1, p.spinPower + boost) / share);
      return new Control(
          (float) (Math.signum(c.getLeft()) * command),
          (float) (Math.signum(c.getRight()) * command));
    }
    double floor = Math.min(1, (p.minPower + boost) / share);
    return new Control((float) lift(c.getLeft(), floor), (float) lift(c.getRight(), floor));
  }

  /** Scales both wheels down together if the faster one would pass the profile's max power. */
  public static Control limit(Control c, int multiplier, Profile p) {
    double share = multiplier / 255.0;
    double peak = Math.max(Math.abs(c.getLeft()), Math.abs(c.getRight()));
    if (share <= 0 || peak == 0) return c;
    double allowed = p.maxPower / share;
    if (peak <= allowed) return c;
    double k = allowed / peak;
    return new Control((float) (c.getLeft() * k), (float) (c.getRight() * k));
  }

  // Maps DEADZONE..1 onto floor..1; smaller values stop the wheel.
  static double lift(double value, double floor) {
    double a = Math.min(1, Math.abs(value));
    if (a < DEADZONE) return 0;
    double t = (a - DEADZONE) / (1 - DEADZONE);
    return Math.signum(value) * (floor + (1 - floor) * t);
  }
}
