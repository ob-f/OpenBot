package org.openbot.app.robot.lineFollower;

import org.openbot.app.robot.lineFollower.LineFollowerState.StopReason;
import org.openbot.app.robot.vehicle.Control;

/** Steers toward the line, turns back to it when lost, stops on any failure. Thread safe. */
public class LineFollowerController {
  /** Steers for where the line will be after this many seconds, so the robot does not swing. */
  public static final double DAMPING_S = 0.15;
  /** Power to turn on the spot, as a share of full power. */
  public static final double TURN_POWER = 165 / 255.0;
  /** Slowest inner wheel of a robot that steers like a car, as a share of the speed. */
  public static final double CAR_INNER_SHARE = 0.1;
  /** Line at least this far off centre counts as being on that side. */
  public static final double SIDE_MIN = 0.2;
  /** The side is remembered this long, as a sharp corner leaves the picture in the centre. */
  public static final long SIDE_MEMORY_MS = 500;
  /** Lost to one side for this long: line ended. */
  public static final long SEARCH_TIMEOUT_MS = 5000;
  /** Lost in the centre for this long: line ended. */
  public static final long LINE_LOST_TIMEOUT_MS = 300;
  /** No processed frame for this long while running: camera stalled. */
  public static final long CAMERA_TIMEOUT_MS = 300;

  public static final Control STOP = new Control(0, 0);

  private LineFollowerState state = LineFollowerState.IDLE;
  private StopReason reason = StopReason.NONE;
  private long lostSinceMs;
  // Last line position, -1 (left) to 1 (right); NaN until seen.
  private double lastPosition = Double.NaN;
  private long lastSeenMs;
  // Side the line was last on: -1 left, 1 right, 0 centre.
  private double side;
  private boolean carSteering;
  private long sideSeenMs;

  public synchronized LineFollowerState getState() {
    return state;
  }

  public synchronized StopReason getStopReason() {
    return reason;
  }

  /** A robot that steers like a car (RC truck) cannot turn on the spot. */
  public synchronized void setCarSteering(boolean carSteering) {
    this.carSteering = carSteering;
  }

  /** First frame arrived: the robot can start. */
  public synchronized void onCameraReady() {
    if (state == LineFollowerState.IDLE) state = LineFollowerState.READY;
  }

  /** Returns false when not allowed (camera not ready). */
  public synchronized boolean start() {
    if (state == LineFollowerState.IDLE) return false;
    if (state.isRunning()) return true;
    lastPosition = Double.NaN;
    side = 0;
    state = LineFollowerState.TRACKING;
    reason = StopReason.NONE;
    return true;
  }

  public synchronized void stop(StopReason why) {
    if (why == StopReason.USER || why == StopReason.PAUSED || why == StopReason.MANUAL_OVERRIDE) {
      state = state == LineFollowerState.IDLE ? LineFollowerState.IDLE : LineFollowerState.STOPPED;
    } else if (why == StopReason.LINE_ENDED) {
      state = LineFollowerState.STOPPED;
    } else {
      state = LineFollowerState.ERROR;
    }
    reason = why;
  }

  /** Motor command for one frame; position is -1 to 1 or NaN, speed is a share of full power. */
  public synchronized Control onFrame(double position, double speed, long nowMs) {
    if (!state.isRunning()) return STOP;
    if (!Double.isNaN(position)) {
      double ahead = position + DAMPING_S * changePerSecond(position, nowMs);
      state = LineFollowerState.TRACKING;
      lastPosition = position;
      lastSeenMs = nowMs;
      rememberSide(position, nowMs);
      return steer(Math.max(-1, Math.min(1, ahead)), speed);
    }
    if (state == LineFollowerState.TRACKING) {
      state = LineFollowerState.SEARCHING;
      lostSinceMs = nowMs;
    }
    if (searchedTooLong(nowMs)) {
      stop(StopReason.LINE_ENDED);
      return STOP;
    }
    // Line never seen since start: stay still.
    if (Double.isNaN(lastPosition)) return STOP;
    // With a known side, turn on the spot to it.
    return steer(side != 0 ? side : lastPosition, speed);
  }

  /** Watchdog; true when it just stopped the robot. */
  public synchronized boolean check(long nowMs, long lastFrameMs, boolean connected) {
    if (!state.isRunning()) return false;
    if (!connected) stop(StopReason.CONNECTION_LOST);
    else if (nowMs - lastFrameMs > CAMERA_TIMEOUT_MS) stop(StopReason.CAMERA_STALLED);
    else if (searchedTooLong(nowMs)) stop(StopReason.LINE_ENDED);
    return !state.isRunning();
  }

  private boolean searchedTooLong(long nowMs) {
    long timeout = side != 0 ? SEARCH_TIMEOUT_MS : LINE_LOST_TIMEOUT_MS;
    return state == LineFollowerState.SEARCHING && nowMs - lostSinceMs >= timeout;
  }

  // 0 for the first picture with the line.
  private double changePerSecond(double position, long nowMs) {
    boolean known = state == LineFollowerState.TRACKING && !Double.isNaN(lastPosition);
    if (!known || nowMs <= lastSeenMs) return 0;
    return (position - lastPosition) * 1000 / (nowMs - lastSeenMs);
  }

  private void rememberSide(double position, long nowMs) {
    if (Math.abs(position) >= SIDE_MIN) {
      side = Math.signum(position);
      sideSeenMs = nowMs;
    } else if (nowMs - sideSeenMs > SIDE_MEMORY_MS) {
      side = 0;
    }
  }

  // Slows down as the line moves off centre; the turning power is the same at every speed.
  private Control steer(double position, double speed) {
    if (speed <= 0) return STOP;
    double off = Math.abs(position);
    if (carSteering) {
      double inner = speed * Math.max(CAR_INNER_SHARE, 1 - off);
      return position > 0
          ? new Control((float) speed, (float) inner)
          : new Control((float) inner, (float) speed);
    }
    double forward = speed * (1 - off);
    double turn = TURN_POWER * position;
    return new Control((float) (forward + turn), (float) (forward - turn));
  }
}
