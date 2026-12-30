import Foundation

/// Saved Line Follower settings. Plain data.
final class LineFollowerSettings {
    static let minSpeedPct = 20
    static let maxSpeedPct = 100
    static let speedStepPct = 5

    var preset = ColorPreset.black
    // Custom line colour, 0xRRGGBB.
    var customRgb = 0x000000
    // Motor power on a straight line, in %.
    private(set) var speedPct = 50

    func setSpeedPct(_ pct: Int) {
        speedPct = max(LineFollowerSettings.minSpeedPct, min(LineFollowerSettings.maxSpeedPct, pct))
    }

    /// Calibrated ranges; they replace the default range of their colour.
    var calibrated: [ColorPreset: HsvRange] = [:]

    func activeRange() -> HsvRange {
        calibrated[preset] ?? preset.range ?? HsvRange.fromRgb(red, green, blue)
    }

    var red: Int { (customRgb >> 16) & 0xFF }
    var green: Int { (customRgb >> 8) & 0xFF }
    var blue: Int { customRgb & 0xFF }

    /// Also forgets the calibration of the earlier custom colour.
    func setCustomRgb(_ r: Int, _ g: Int, _ b: Int) {
        calibrated[.custom] = nil
        customRgb = (clampByte(r) << 16) | (clampByte(g) << 8) | clampByte(b)
    }

    private func clampByte(_ value: Int) -> Int {
        max(0, min(255, value))
    }
}
