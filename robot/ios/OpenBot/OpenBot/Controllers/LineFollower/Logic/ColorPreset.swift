import Foundation

/// Default HSV ranges per colour; custom uses the user's RGB.
enum ColorPreset: String, CaseIterable {
    case black = "BLACK"
    case white = "WHITE"
    case red = "RED"
    case green = "GREEN"
    case blue = "BLUE"
    case yellow = "YELLOW"
    case custom = "CUSTOM"

    /// Nil for custom.
    var range: HsvRange? {
        switch self {
        case .black: return HsvRange(hMin: 0, hMax: 179, sMin: 0, sMax: 255, vMin: 0, vMax: 70)
        case .white: return HsvRange(hMin: 0, hMax: 179, sMin: 0, sMax: 50, vMin: 180, vMax: 255)
        case .red: return HsvRange(hMin: 170, hMax: 10, sMin: 100, sMax: 255, vMin: 70, vMax: 255)
        case .green: return HsvRange(hMin: 40, hMax: 85, sMin: 80, sMax: 255, vMin: 50, vMax: 255)
        case .blue: return HsvRange(hMin: 95, hMax: 130, sMin: 80, sMax: 255, vMin: 50, vMax: 255)
        case .yellow: return HsvRange(hMin: 20, hMax: 35, sMin: 100, sMax: 255, vMin: 100, vMax: 255)
        case .custom: return nil
        }
    }

    /// Unknown or nil names give black.
    static func fromName(_ name: String?) -> ColorPreset {
        guard let name = name else { return .black }
        return ColorPreset(rawValue: name) ?? .black
    }
}
