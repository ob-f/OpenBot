import Foundation

/// Steers toward the line, turns back to it when lost, stops on any failure. Thread safe.
final class LineFollowerController {
    typealias StopReason = LineFollowerState.StopReason

    /// Steers for where the line will be after this many seconds, so the robot does not swing.
    static let dampingS = 0.15
    /// Power to turn on the spot, as a share of full power.
    static let turnPower = 165 / 255.0
    /// Slowest inner wheel of a robot that steers like a car, as a share of the speed.
    static let carInnerShare = 0.1
    /// Line at least this far off centre counts as being on that side.
    static let sideMin = 0.2
    /// The side is remembered this long, as a sharp corner leaves the picture in the centre.
    static let sideMemoryMs: Int64 = 500
    /// Lost to one side for this long: line ended.
    static let searchTimeoutMs: Int64 = 5000
    /// Lost in the centre for this long: line ended.
    static let lineLostTimeoutMs: Int64 = 300
    /// No processed frame for this long while running: camera stalled.
    static let cameraTimeoutMs: Int64 = 300

    static let stop = Control(left: 0, right: 0)

    private let lock = NSRecursiveLock()
    private var currentState = LineFollowerState.idle
    private var currentReason = StopReason.none
    private var lostSinceMs: Int64 = 0
    // Last line position, -1 (left) to 1 (right); NaN until seen.
    private var lastPosition = Double.nan
    private var lastSeenMs: Int64 = 0
    // Side the line was last on: -1 left, 1 right, 0 centre.
    private var side = 0.0
    private var sideSeenMs: Int64 = 0
    private var carSteering = false

    var state: LineFollowerState {
        locked { currentState }
    }

    var stopReason: StopReason {
        locked { currentReason }
    }

    /// A robot that steers like a car (RC truck) cannot turn on the spot.
    func setCarSteering(_ carSteering: Bool) {
        locked { self.carSteering = carSteering }
    }

    /// Robot type from the board's `f` reply (`f<type>:...`); nil until it has answered.
    static func robotType(fromInfo info: String) -> String? {
        let text = info.trimmingCharacters(in: .whitespacesAndNewlines)
        guard text.first == "f", let end = text.firstIndex(of: ":") else { return nil }
        let type = String(text[text.index(after: text.startIndex)..<end])
        return type.isEmpty ? nil : type
    }

    /// First frame arrived: the robot can start.
    func onCameraReady() {
        locked {
            if currentState == .idle { currentState = .ready }
        }
    }

    /// Returns false when not allowed (camera not ready).
    @discardableResult
    func start() -> Bool {
        locked {
            if currentState == .idle { return false }
            if currentState.isRunning { return true }
            lastPosition = .nan
            side = 0
            currentState = .tracking
            currentReason = .none
            return true
        }
    }

    func stop(_ why: StopReason) {
        locked {
            switch why {
            case .user, .paused, .manualOverride:
                currentState = currentState == .idle ? .idle : .stopped
            case .lineEnded:
                currentState = .stopped
            default:
                currentState = .error
            }
            currentReason = why
        }
    }

    /// Motor command for one frame; position is -1 to 1 or NaN, speed is a share of full power.
    func onFrame(position: Double, speed: Double, nowMs: Int64) -> Control {
        locked {
            if !currentState.isRunning { return LineFollowerController.stop }
            if !position.isNaN {
                let ahead = position + LineFollowerController.dampingS * changePerSecond(position, nowMs)
                currentState = .tracking
                lastPosition = position
                lastSeenMs = nowMs
                rememberSide(position, nowMs)
                return steer(max(-1, min(1, ahead)), speed)
            }
            if currentState == .tracking {
                currentState = .searching
                lostSinceMs = nowMs
            }
            if searchedTooLong(nowMs) {
                stop(.lineEnded)
                return LineFollowerController.stop
            }
            // Line never seen since start: stay still.
            if lastPosition.isNaN { return LineFollowerController.stop }
            // With a known side, turn on the spot to it.
            return steer(side != 0 ? side : lastPosition, speed)
        }
    }

    /// Watchdog; true when it just stopped the robot.
    func check(nowMs: Int64, lastFrameMs: Int64, connected: Bool) -> Bool {
        locked {
            if !currentState.isRunning { return false }
            if !connected {
                stop(.connectionLost)
            } else if nowMs - lastFrameMs > LineFollowerController.cameraTimeoutMs {
                stop(.cameraStalled)
            } else if searchedTooLong(nowMs) {
                stop(.lineEnded)
            }
            return !currentState.isRunning
        }
    }

    private func locked<T>(_ body: () -> T) -> T {
        lock.lock()
        defer { lock.unlock() }
        return body()
    }

    private func searchedTooLong(_ nowMs: Int64) -> Bool {
        let timeout = side != 0 ? LineFollowerController.searchTimeoutMs : LineFollowerController.lineLostTimeoutMs
        return currentState == .searching && nowMs - lostSinceMs >= timeout
    }

    // 0 for the first picture with the line.
    private func changePerSecond(_ position: Double, _ nowMs: Int64) -> Double {
        let known = currentState == .tracking && !lastPosition.isNaN
        if !known || nowMs <= lastSeenMs { return 0 }
        return (position - lastPosition) * 1000 / Double(nowMs - lastSeenMs)
    }

    private func rememberSide(_ position: Double, _ nowMs: Int64) {
        if abs(position) >= LineFollowerController.sideMin {
            side = position > 0 ? 1 : -1
            sideSeenMs = nowMs
        } else if nowMs - sideSeenMs > LineFollowerController.sideMemoryMs {
            side = 0
        }
    }

    // Slows down as the line moves off centre; the turning power is the same at every speed.
    private func steer(_ position: Double, _ speed: Double) -> Control {
        if speed <= 0 { return LineFollowerController.stop }
        let off = abs(position)
        if carSteering {
            let inner = speed * max(LineFollowerController.carInnerShare, 1 - off)
            return position > 0
                ? Control(left: Float(speed), right: Float(inner))
                : Control(left: Float(inner), right: Float(speed))
        }
        let forward = speed * (1 - off)
        let turn = LineFollowerController.turnPower * position
        return Control(left: Float(forward + turn), right: Float(forward - turn))
    }
}
