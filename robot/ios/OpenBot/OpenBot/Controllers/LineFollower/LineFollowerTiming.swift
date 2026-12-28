import Foundation

/// Frame rate and time to find the line in one picture; used on the processing queue only.
final class LineFollowerTiming {
    // A longer gap is time away from the screen, not a slow frame.
    private static let maxGapMs: Int64 = 1000

    private(set) var latencyMs = 0.0
    private var avgFrameIntervalMs = 0.0
    private var lastFrameMs: Int64 = 0

    /// 0 until known.
    var fps: Double {
        avgFrameIntervalMs > 0 ? 1000.0 / avgFrameIntervalMs : 0
    }

    func recordFrame(startMs: Int64, doneMs: Int64) {
        let interval = startMs - lastFrameMs
        if lastFrameMs > 0 && interval <= LineFollowerTiming.maxGapMs {
            avgFrameIntervalMs = LineFollowerTiming.average(avgFrameIntervalMs, Double(interval))
        }
        lastFrameMs = startMs
        latencyMs = LineFollowerTiming.average(latencyMs, Double(doneMs - startMs))
    }

    private static func average(_ old: Double, _ new: Double) -> Double {
        old <= 0 ? new : 0.9 * old + 0.1 * new
    }
}
