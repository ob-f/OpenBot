package org.openbot.app.robot.lineFollower;

/** Line Follower states; motors move only while running. */
public enum LineFollowerState {
  IDLE,
  READY,
  TRACKING,
  SEARCHING,
  STOPPED,
  ERROR;

  public boolean isRunning() {
    return this == TRACKING || this == SEARCHING;
  }

  /** Why the robot stopped. */
  public enum StopReason {
    NONE,
    USER,
    PAUSED,
    LINE_ENDED,
    CAMERA_STALLED,
    CONNECTION_LOST,
    LOW_FPS,
    MANUAL_OVERRIDE,
    ERROR
  }
}
