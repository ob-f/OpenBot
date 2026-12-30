import Foundation

/// HSV range: H 0-179, S and V 0-255; hMin > hMax wraps.
struct HsvRange: Hashable {
    static let hMaxValue = 179
    static let svMax = 255
    /// Below this saturation (0-255) the hue does not matter.
    static let greySaturation = 60

    let hMin: Int
    let hMax: Int
    let sMin: Int
    let sMax: Int
    let vMin: Int
    let vMax: Int

    init(hMin: Int, hMax: Int, sMin: Int, sMax: Int, vMin: Int, vMax: Int) {
        self.hMin = HsvRange.clamp(hMin, HsvRange.hMaxValue)
        self.hMax = HsvRange.clamp(hMax, HsvRange.hMaxValue)
        self.sMin = HsvRange.clamp(Swift.min(sMin, sMax), HsvRange.svMax)
        self.sMax = HsvRange.clamp(Swift.max(sMin, sMax), HsvRange.svMax)
        self.vMin = HsvRange.clamp(Swift.min(vMin, vMax), HsvRange.svMax)
        self.vMax = HsvRange.clamp(Swift.max(vMin, vMax), HsvRange.svMax)
    }

    /// Range around an RGB colour.
    static func fromRgb(_ r: Int, _ g: Int, _ b: Int) -> HsvRange {
        let hsv = toHsv(r, g, b)
        let h = hsv[0]
        let sat = hsv[1]
        let v = hsv[2]
        if sat < greySaturation {
            if v < 128 { return HsvRange(hMin: 0, hMax: hMaxValue, sMin: 0, sMax: svMax, vMin: 0, vMax: v + 70) }
            return HsvRange(hMin: 0, hMax: hMaxValue, sMin: 0, sMax: sat + 50, vMin: v - 70, vMax: svMax)
        }
        return HsvRange(hMin: floorMod(h - 14, hMaxValue + 1), hMax: floorMod(h + 14, hMaxValue + 1),
                        sMin: Swift.max(40, sat - 90), sMax: svMax,
                        vMin: Swift.max(40, v - 110), vMax: svMax)
    }

    /// RGB (0-255) to HSV in the same units.
    static func toHsv(_ r: Int, _ g: Int, _ b: Int) -> [Int] {
        let maxC = Swift.max(r, Swift.max(g, b))
        let minC = Swift.min(r, Swift.min(g, b))
        let delta = maxC - minC
        var deg: Double
        if delta == 0 { deg = 0 }
        else if maxC == r { deg = 60.0 * Double(g - b) / Double(delta) }
        else if maxC == g { deg = 60.0 * Double(b - r) / Double(delta) + 120 }
        else { deg = 60.0 * Double(r - g) / Double(delta) + 240 }
        if deg < 0 { deg += 360 }
        let sat = maxC == 0 ? 0 : round(255.0 * Double(delta) / Double(maxC))
        return [round(deg / 2) % (hMaxValue + 1), sat, maxC]
    }

    var wrapsHue: Bool {
        hMin > hMax
    }

    func contains(_ h: Int, _ s: Int, _ v: Int) -> Bool {
        let hueOk = wrapsHue ? (h >= hMin || h <= hMax) : (h >= hMin && h <= hMax)
        return hueOk && s >= sMin && s <= sMax && v >= vMin && v <= vMax
    }

    /// Text for saving; fromText reads it back.
    func toText() -> String {
        [hMin, hMax, sMin, sMax, vMin, vMax].map(String.init).joined(separator: ",")
    }

    /// Nil when the text is missing or broken.
    static func fromText(_ text: String?) -> HsvRange? {
        guard let parts = text?.components(separatedBy: ",") else { return nil }
        let n = parts.compactMap { Int($0) }
        if parts.count != 6 || n.count != 6 { return nil }
        return HsvRange(hMin: n[0], hMax: n[1], sMin: n[2], sMax: n[3], vMin: n[4], vMax: n[5])
    }

    private static func clamp(_ value: Int, _ max: Int) -> Int {
        Swift.max(0, Swift.min(max, value))
    }

    private static func round(_ value: Double) -> Int {
        Int(value.rounded())
    }

    private static func floorMod(_ a: Int, _ b: Int) -> Int {
        ((a % b) + b) % b
    }
}
