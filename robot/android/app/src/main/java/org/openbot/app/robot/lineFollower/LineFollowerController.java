package org.openbot.app.robot.lineFollower;

import org.openbot.app.robot.lineFollower.LineFollowerState.StopReason;
import org.openbot.app.robot.vehicle.Control;

/** Decides the motor command per frame; stops on any failure. Thread safe. */
public class LineFollowerController {
  /** Searching this long without the line stops the robot for good. */
  public static final long LINE_LOST_TIMEOUT_MS = 500;
  /** Speed ramps back up over this time once the line is found. */
  public static final long RECOVER_RAMP_MS = 400;
  /** No processed frame for this long while running: camera stalled. */
  public static final long CAMERA_TIMEOUT_MS = 300;
  /** Line lost or confidence below this starts a turn toward the line. */
  public static final double PIVOT_ENTER = 0.3;
  /** Line seen with this confidence ends the turn. */
  public static final double PIVOT_EXIT = 0.5;
  /** Last line offset (%) at least this far from centre sets the turn side. */
  public static final double SIDE_POSITION = 20;
  /** Wheels closer than this were going straight, so creep ahead. */
  public static final double PIVOT_SIDE_MIN = 0.05;
  /** Robot stands still this long before turning. */
  public static final long PIVOT_STOP_MS = 150;
  /** Turning this long without the line: line ended. */
  public static final long PIVOT_TIMEOUT_MS = 6000;
  /** Corner turn starts at this picture row (1 = bottom edge). */
  public static final double CORNER_TRIGGER_ROW = 0.65;
  /** Slowing down starts at this corner row. */
  public static final double CORNER_BRAKE_ROW = 0.35;
  /** Share of speed removed at the trigger row. */
  public static final double CORNER_BRAKE = 0.5;
  /** Corner must be seen this many frames in a row. */
  public static final int CORNER_CONFIRM_FRAMES = 3;
  /** A seen corner's turn side is kept this long. */
  public static final long CORNER_MEMORY_MS = 800;
  /** Corner last seen this low and now gone: it passed under the camera. */
  public static final double CORNER_PASSED_ROW = 0.45;
  /** Corner gone this many frames in a row counts as passed. */
  public static final int CORNER_PASSED_FRAMES = 2;
  /** Creep time after the trigger, so the turn starts on the corner. */
  public static final long CORNER_CREEP_MS = 400;
  /** Corners turning at least this far fold back: pivot early. */
  public static final double SHARP_CORNER_DEG = 100;
  /** Shorter creep for sharp corners. */
  public static final long SHARP_CORNER_CREEP_MS = 150;
  /** Line within this angle counts as lined up after a corner turn. */
  public static final double ALIGN_DEG = 45;
  /** Gyro: a corner turn must turn at least this far before taking a line. */
  public static final double MIN_CORNER_TURN_DEG = 30;
  /** Gyro: a line this close to straight back is the old track. */
  public static final double OLD_LINE_DEG = 30;
  /** Gyro: sharp corner spin stays calm from this far before its angle. */
  public static final double CALM_BEFORE_DEG = 60;
  /** Gyro: spin stays calm until this far past the corner angle. */
  public static final double CALM_AFTER_DEG = 30;
  /** Frames that must agree on a corner side before it is kept after the corner. */
  public static final int CORNER_SIDE_VOTES = 2;
  /** Line seen this many frames in a row without a corner: forget the corner side. */
  public static final int SIDE_FORGET_FRAMES = 10;
  /** Weight of the old mean per frame. */
  public static final double CONFIDENCE_SMOOTHING = 0.5;

  public static final Control STOP = new Control(0, 0);

  private final LineSteering steering;
  private LineFollowerState state = LineFollowerState.IDLE;
  private StopReason reason = StopReason.NONE;
  private long lostSinceMs;
  private long recoverStartMs;
  private long pivotStartMs;
  private double pivotDirection;
  // Last wheel command while following; null until a line is seen.
  private Control lastDrive;
  private double lastPosition;
  private double meanConfidence = 1;
  private int cornerFrames;
  private long cornerStartMs;
  private double cornerDirection;
  // Turn angle (degrees) of the corner being turned, and its creep time.
  private double cornerTurn;
  private long cornerCreepMs;
  private boolean leftOldLine;
  // Last confirmed corner: side, angle, time and row.
  private double lastCornerDirection;
  private double lastCornerTurn;
  private long lastCornerMs;
  private double lastCornerRow;
  private boolean cornerKnown;
  private int cornerMissed;
  // Frames that saw the corner on the right minus on the left.
  private int cornerVotes;
  // Side of the last corner seen, kept until the line is found again; 0 = unknown.
  private double cornerSide;
  private long cornerSeenMs;
  // Spin start time; spin power grows the longer it lasts.
  private long spinStartMs;
  // Gyro heading (degrees) now and at spin start; NaN without gyro.
  private double heading = Double.NaN;
  private double spinStartHeading = Double.NaN;
  // Side of the line end when last seen; NaN until known.
  private double lastEndPct = Double.NaN;
  // Last command was a spin on the spot.
  private boolean spinning;
  private boolean wasSpinning;

  public LineFollowerController(LineSteering steering) {
    this.steering = steering;
  }

  public synchronized LineFollowerState getState() {
    return state;
  }

  public synchronized StopReason getStopReason() {
    return reason;
  }

  public synchronized void applySettings(LineFollowerSettings settings) {
    steering.apply(settings);
  }

  /** True when the last command spins on the spot. */
  public synchronized boolean isSpinning() {
    return spinning;
  }

  /** Phone gyro heading in degrees, or NaN when there is no gyroscope. */
  public synchronized void setHeading(double degrees) {
    heading = degrees;
  }

  /** Time spent spinning without a line; 0 when not spinning. */
  public synchronized long spinMs(long nowMs) {
    return spinning ? nowMs - spinStartMs : 0;
  }

  /** First frame arrived: the robot can start. */
  public synchronized void onCameraReady() {
    if (state == LineFollowerState.IDLE) state = LineFollowerState.READY;
  }

  /** Returns false when not allowed (camera not ready). */
  public synchronized boolean start() {
    if (state == LineFollowerState.IDLE) return false;
    if (state.isRunning()) return true;
    steering.reset();
    steering.clearLastError();
    lastDrive = null;
    lastPosition = 0;
    meanConfidence = 1;
    cornerFrames = 0;
    cornerKnown = false;
    cornerMissed = 0;
    cornerVotes = 0;
    cornerSide = 0;
    lastEndPct = Double.NaN;
    state = LineFollowerState.TRACKING;
    reason = StopReason.NONE;
    return true;
  }

  public synchronized void stop(StopReason why) {
    steering.reset();
    spinning = false;
    if (why == StopReason.USER || why == StopReason.PAUSED || why == StopReason.MANUAL_OVERRIDE) {
      state = state == LineFollowerState.IDLE ? LineFollowerState.IDLE : LineFollowerState.STOPPED;
    } else if (why == StopReason.LINE_ENDED) {
      state = LineFollowerState.STOPPED;
    } else {
      state = LineFollowerState.ERROR;
    }
    reason = why;
  }

  /** Motor command for one frame; speedScale is 0-1. */
  public synchronized Control onFrame(LineTrackingResult r, double speedScale, long nowMs) {
    wasSpinning = spinning;
    spinning = false;
    if (state.isRunning()) {
      double seen = r.detected ? r.confidence : 0;
      meanConfidence = CONFIDENCE_SMOOTHING * meanConfidence + (1 - CONFIDENCE_SMOOTHING) * seen;
    }
    switch (state) {
      case TRACKING:
      case RECOVERING:
        // Kept every frame, so a turn knows where the line went.
        if (r.detected) remember(r);
        boolean cornerSeen = r.detected && r.hasCorner();
        // A missed frame only lowers the count.
        cornerFrames = cornerSeen ? cornerFrames + 1 : Math.max(0, cornerFrames - 1);
        cornerMissed = cornerSeen ? 0 : cornerMissed + 1;
        if (nowMs - cornerSeenMs > CORNER_MEMORY_MS) cornerVotes = 0;
        if (cornerSeen) {
          cornerVotes += (int) Math.signum(r.cornerTurnDeg);
          cornerSeenMs = nowMs;
          if (Math.abs(cornerVotes) >= CORNER_SIDE_VOTES) cornerSide = Math.signum(cornerVotes);
        }
        // A steady line with no corner: the old corner is behind us.
        if (r.detected && cornerMissed >= SIDE_FORGET_FRAMES) cornerSide = 0;
        if (cornerSeen && cornerFrames >= CORNER_CONFIRM_FRAMES) {
          cornerKnown = true;
          // One bad frame must not flip the side; a tie uses this frame.
          lastCornerDirection = Math.signum(cornerVotes != 0 ? cornerVotes : r.cornerTurnDeg);
          lastCornerTurn = Math.abs(r.cornerTurnDeg);
          lastCornerMs = nowMs;
          lastCornerRow = r.cornerRowPct;
          if (r.cornerRowPct >= CORNER_TRIGGER_ROW) {
            return startCorner(nowMs, speedScale * (1 - CORNER_BRAKE));
          }
        }
        // Fast robot: the corner went under the camera between frames.
        boolean cornerGone = cornerMissed >= CORNER_PASSED_FRAMES;
        if (cornerGone && cornerRecent(nowMs) && lastCornerRow >= CORNER_PASSED_ROW) {
          return startCorner(nowMs, speedScale * (1 - CORNER_BRAKE));
        }
        if (shouldPivot(r, nowMs)) return pivot(nowMs);
        if (!r.detected) return lose(nowMs, speedScale);
        return follow(r, cornerSeen ? speedScale * cornerBrake(r.cornerRowPct) : speedScale, nowMs);
      case LINE_LOST:
        if (shouldPivot(r, nowMs)) return pivot(nowMs);
        if (r.detected) return recover(r, speedScale, nowMs);
        if (nowMs - lostSinceMs >= LINE_LOST_TIMEOUT_MS) {
          stop(StopReason.LINE_ENDED);
          return STOP;
        }
        return creep(speedScale);
      case PIVOTING:
        if (r.detected && r.confidence >= PIVOT_EXIT && !isOldLine(r, pivotDirection)) {
          return recover(r, speedScale, nowMs);
        }
        if (nowMs - pivotStartMs >= PIVOT_TIMEOUT_MS) {
          stop(StopReason.LINE_ENDED);
          return STOP;
        }
        if (nowMs - pivotStartMs < PIVOT_STOP_MS) return STOP;
        return spin(pivotDirection, speedScale, nowMs, r.detected);
      case CORNER_TURN:
        return cornerTurn(r, nowMs, speedScale);
      default:
        return STOP;
    }
  }

  /** Watchdog; true when it just stopped the robot. */
  public synchronized boolean check(long nowMs, long lastFrameMs, boolean connected) {
    if (!state.isRunning()) return false;
    if (!connected) {
      stop(StopReason.CONNECTION_LOST);
      return true;
    }
    if (nowMs - lastFrameMs > CAMERA_TIMEOUT_MS) {
      stop(StopReason.CAMERA_STALLED);
      return true;
    }
    boolean lostTooLong =
        state == LineFollowerState.LINE_LOST && nowMs - lostSinceMs >= LINE_LOST_TIMEOUT_MS;
    boolean pivotTooLong =
        state == LineFollowerState.PIVOTING && nowMs - pivotStartMs >= PIVOT_TIMEOUT_MS;
    boolean cornerTooLong =
        state == LineFollowerState.CORNER_TURN && nowMs - cornerStartMs >= cornerTimeoutMs();
    if (lostTooLong || pivotTooLong || cornerTooLong) {
      stop(StopReason.LINE_ENDED);
      return true;
    }
    return false;
  }

  // 1 far from the corner, less as it gets closer.
  static double cornerBrake(double rowPct) {
    double near = (rowPct - CORNER_BRAKE_ROW) / (CORNER_TRIGGER_ROW - CORNER_BRAKE_ROW);
    return 1 - CORNER_BRAKE * Math.max(0, Math.min(1, near));
  }

  private Control follow(LineTrackingResult r, double speedScale, long nowMs) {
    double ramp = 1;
    if (state == LineFollowerState.RECOVERING) {
      double progress = (nowMs - recoverStartMs) / (double) RECOVER_RAMP_MS;
      if (progress >= 1) state = LineFollowerState.TRACKING;
      ramp = 0.4 + 0.6 * Math.min(1, Math.max(0, progress));
    }
    lastDrive = steering.compute(r, speedScale * ramp, r.timestampMs);
    remember(r);
    return lastDrive;
  }

  private Control recover(LineTrackingResult r, double speedScale, long nowMs) {
    steering.reset();
    cornerSide = 0;
    state = LineFollowerState.RECOVERING;
    recoverStartMs = nowMs;
    lastDrive = steering.compute(r, speedScale * 0.4, r.timestampMs);
    remember(r);
    return lastDrive;
  }

  private void remember(LineTrackingResult r) {
    lastPosition = r.positionPct;
    if (!Double.isNaN(r.endPositionPct)) lastEndPct = r.endPositionPct;
  }

  private boolean cornerRecent(long nowMs) {
    return cornerKnown && nowMs - lastCornerMs <= CORNER_MEMORY_MS;
  }

  // 1 right, -1 left, 0 unknown; from corner, line end, line, wheels.
  private double turnSide(long nowMs) {
    if (lastDrive == null) return 0;
    if (cornerRecent(nowMs) && lastCornerDirection != 0) return lastCornerDirection;
    // Corner side kept until the line is found again; a single sighting only briefly.
    if (cornerSide != 0) return cornerSide;
    if (cornerVotes != 0 && nowMs - cornerSeenMs <= CORNER_MEMORY_MS) {
      return Math.signum(cornerVotes);
    }
    if (Math.abs(lastEndPct) >= SIDE_POSITION) return Math.signum(lastEndPct);
    if (Math.abs(lastPosition) >= SIDE_POSITION) return Math.signum(lastPosition);
    double diff = lastDrive.getLeft() - lastDrive.getRight();
    return Math.abs(diff) < PIVOT_SIDE_MIN ? 0 : Math.signum(diff);
  }

  // Line gone or barely seen while turning (overshot corner).
  private boolean shouldPivot(LineTrackingResult r, long nowMs) {
    return (!r.detected || meanConfidence < PIVOT_ENTER) && turnSide(nowMs) != 0;
  }

  // Stops first; the turn starts after PIVOT_STOP_MS.
  private Control pivot(long nowMs) {
    state = LineFollowerState.PIVOTING;
    pivotStartMs = nowMs;
    pivotDirection = turnSide(nowMs);
    steering.reset();
    return STOP;
  }

  // Corner reached: creep onto it, stop, then spin toward the new line.
  private Control startCorner(long nowMs, double speedScale) {
    state = LineFollowerState.CORNER_TURN;
    cornerStartMs = nowMs;
    cornerDirection = lastCornerDirection;
    cornerTurn = lastCornerTurn;
    cornerCreepMs = cornerTurn >= SHARP_CORNER_DEG ? SHARP_CORNER_CREEP_MS : CORNER_CREEP_MS;
    cornerKnown = false;
    cornerVotes = 0;
    cornerSide = 0;
    leftOldLine = false;
    cornerFrames = 0;
    steering.reset();
    return steering.search(speedScale);
  }

  private Control cornerTurn(LineTrackingResult r, long nowMs, double speedScale) {
    long t = nowMs - cornerStartMs;
    if (t < cornerCreepMs) return steering.search(speedScale);
    if (t < cornerCreepMs + PIVOT_STOP_MS) return STOP;
    if (t >= cornerTimeoutMs()) {
      stop(StopReason.LINE_ENDED);
      return STOP;
    }
    boolean aligned = r.detected && Math.abs(r.angleDeg) <= ALIGN_DEG;
    // The old line looks lined up at first; wait until the spin turned away.
    double turned = turnedDeg();
    if (Double.isNaN(turned) ? !aligned : turned >= MIN_CORNER_TURN_DEG) leftOldLine = true;
    if (leftOldLine && aligned && r.confidence >= PIVOT_EXIT && !isOldLine(r, cornerDirection)) {
      return recover(r, speedScale, nowMs);
    }
    // Sharp corner: no power ramp near its angle, to avoid blur.
    boolean calm =
        cornerTurn >= SHARP_CORNER_DEG
            && !Double.isNaN(turned)
            && turned >= cornerTurn - CALM_BEFORE_DEG
            && turned <= cornerTurn + CALM_AFTER_DEG;
    return spin(cornerDirection, speedScale, nowMs, r.detected || calm);
  }

  // calm restarts the power ramp, so the robot slows down near a line.
  private Control spin(double direction, double speedScale, long nowMs, boolean calm) {
    if (!wasSpinning) spinStartHeading = heading;
    if (!wasSpinning || calm) spinStartMs = nowMs;
    spinning = true;
    return steering.pivot(direction, speedScale);
  }

  // How far the current spin has turned (gyro); NaN when unknown.
  private double turnedDeg() {
    if (!wasSpinning || Double.isNaN(heading) || Double.isNaN(spinStartHeading)) return Double.NaN;
    return Math.abs(heading - spinStartHeading);
  }

  // Line points back the way the robot came: the old track.
  private boolean isOldLine(LineTrackingResult r, double direction) {
    double turned = turnedDeg();
    if (Double.isNaN(turned)) return false;
    double lineDeg = Math.signum(direction) * turned + r.angleDeg;
    double fromStart = Math.abs((lineDeg % 360 + 540) % 360 - 180);
    return fromStart >= 180 - OLD_LINE_DEG;
  }

  private long cornerTimeoutMs() {
    return cornerCreepMs + PIVOT_STOP_MS + PIVOT_TIMEOUT_MS;
  }

  private Control lose(long nowMs, double speedScale) {
    state = LineFollowerState.LINE_LOST;
    lostSinceMs = nowMs;
    steering.reset();
    return creep(speedScale);
  }

  // Line never seen since start: stay still.
  private Control creep(double speedScale) {
    if (lastDrive == null) return STOP;
    return steering.search(speedScale);
  }
}
