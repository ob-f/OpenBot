import Foundation

/// Rate-limits commands: stops go at once, others every interval.
final class MotorCommandLimiter {
    // Shorter than one picture at 30 fps, so no command is skipped.
    static let intervalMs: Int64 = 25
    /// A command is re-sent after this long so it never goes stale.
    static let repeatMs: Int64 = 250

    private static let same: Float = 0.01

    private var lastSentMs = Int64.min / 2
    private var lastLeft: Float = 0
    private var lastRight: Float = 0
    private var sentAny = false

    /// True when this command should be sent now.
    func shouldSend(left: Float, right: Float, nowMs: Int64) -> Bool {
        let isStop = left == 0 && right == 0
        let changed = !sentAny || abs(left - lastLeft) > MotorCommandLimiter.same
            || abs(right - lastRight) > MotorCommandLimiter.same
        let send: Bool
        if isStop {
            send = changed || nowMs - lastSentMs >= MotorCommandLimiter.repeatMs
        } else if nowMs - lastSentMs < MotorCommandLimiter.intervalMs {
            send = false
        } else {
            send = changed || nowMs - lastSentMs >= MotorCommandLimiter.repeatMs
        }
        if send {
            lastSentMs = nowMs
            lastLeft = left
            lastRight = right
            sentAny = true
        }
        return send
    }

    func reset() {
        sentAny = false
        lastSentMs = Int64.min / 2
    }
}
