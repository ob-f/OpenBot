import Foundation

/// Sets the line colour range from a sample of the line and one of the floor.
enum LineCalibration {
    /// Smallest brightness or saturation difference that is safe to split.
    static let minGap = 30
    /// Smallest hue difference that is safe to split.
    static let minHueGap = 12
    // Hue and saturation of darker colours are mostly noise.
    private static let minColourValue = 40
    private static let maxHueSpread = 14

    /// Range with its limit halfway between both 0xRRGGBB samples; nil when too alike.
    static func between(line lineRgb: Int, floor floorRgb: Int) -> HsvRange? {
        let line = toHsv(lineRgb)
        let floor = toHsv(floorRgb)
        let coloured = isColoured(line)
        let hues = HsvRange.hMaxValue + 1
        var hueSpread = maxHueSpread
        // Limits when the line is told apart by its hue; a shadow may make it much darker.
        var sMin = coloured ? max(40, line[1] - 90) : 0
        var sMax = HsvRange.svMax
        var vMin = max(minColourValue, line[2] - 110)
        var vMax = HsvRange.svMax

        var hueGap = abs(line[0] - floor[0])
        hueGap = min(hueGap, hues - hueGap)
        let bright = min(line[2], floor[2]) >= minColourValue
        let saturationGap = bright ? line[1] - floor[1] : 0
        let valueGap = line[2] - floor[2]
        // Brightness is safer for a dark line, as it may get even darker in a shadow.
        let preferValue = line[2] < 128 && abs(valueGap) >= minGap
        if coloured && isColoured(floor) && hueGap >= minHueGap {
            hueSpread = min(maxHueSpread, hueGap / 2)
        } else if coloured && saturationGap >= minGap {
            sMin = middle(line[1], floor[1])
        } else if !coloured && !preferValue && -saturationGap >= max(minGap, abs(valueGap)) {
            sMax = middle(line[1], floor[1])
        } else if valueGap >= minGap {
            vMin = middle(line[2], floor[2])
            if !coloured { sMax = line[1] + 50 }
        } else if -valueGap >= minGap {
            vMin = 0
            vMax = middle(line[2], floor[2])
        } else {
            return nil
        }
        return HsvRange(hMin: coloured ? (line[0] - hueSpread + hues) % hues : 0,
                        hMax: coloured ? (line[0] + hueSpread) % hues : HsvRange.hMaxValue,
                        sMin: sMin, sMax: sMax, vMin: vMin, vMax: vMax)
    }

    private static func middle(_ a: Int, _ b: Int) -> Int {
        (a + b) / 2
    }

    private static func isColoured(_ hsv: [Int]) -> Bool {
        hsv[1] >= HsvRange.greySaturation && hsv[2] >= minColourValue
    }

    private static func toHsv(_ rgb: Int) -> [Int] {
        HsvRange.toHsv((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF)
    }
}
