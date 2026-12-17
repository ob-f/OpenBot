package org.openbot.app.robot.vehicle;

/** One place where autonomous drivers send wheel commands, shaped for the connected robot. */
public final class MotorDriver {
  private static final long REQUEST_INTERVAL_MS = 2000;
  private static long lastRequestMs;

  private MotorDriver() {}

  /** Sends a command, limited to the robot's max power. */
  public static void drive(Vehicle vehicle, Control control) {
    MotorPower.Profile profile = MotorPower.forRobot(vehicle.getVehicleType());
    vehicle.setControl(MotorPower.limit(control, vehicle.getSpeedMultiplier(), profile));
  }

  public static void drive(Vehicle vehicle, float left, float right) {
    drive(vehicle, new Control(left, right));
  }

  /** Lifts weak wheel commands to the robot's floor; spins use its spin power. */
  public static Control lift(Vehicle vehicle, Control control, double boost, boolean spinning) {
    return MotorPower.compensate(
        control, vehicle.getSpeedMultiplier(), boost, spinning, profile(vehicle));
  }

  /** Extra spin power after spinning this long, for the robot's profile. */
  public static double spinRamp(Vehicle vehicle, long spinMs) {
    return MotorPower.spinRamp(spinMs, profile(vehicle));
  }

  // Only lift and spinRamp (line follower) use this, so only they ask the board for the type.
  private static MotorPower.Profile profile(Vehicle vehicle) {
    String type = vehicle.getVehicleType();
    if (type == null || type.isEmpty()) requestType(vehicle);
    return MotorPower.forRobot(type);
  }

  // The type is only known once the board answers, so ask again until it does.
  private static void requestType(Vehicle vehicle) {
    long now = System.currentTimeMillis();
    if (now - lastRequestMs < REQUEST_INTERVAL_MS) return;
    lastRequestMs = now;
    vehicle.requestVehicleConfig();
  }
}
