import Foundation

/// Line Follower states; motors move only while running.
enum LineFollowerState {
    case idle
    case ready
    case tracking
    case searching
    case stopped
    case error

    var isRunning: Bool {
        self == .tracking || self == .searching
    }

    /// Why the robot stopped.
    enum StopReason {
        case none
        case user
        case paused
        case lineEnded
        case cameraStalled
        case connectionLost
        case lowFps
        case manualOverride
        case error
    }
}
