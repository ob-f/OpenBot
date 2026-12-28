import XCTest
@testable import OpenBot

final class LineFollowerSettingsTests: XCTestCase {

    func testDefaultsAreBlackColourAndHalfSpeed() {
        let s = LineFollowerSettings()
        XCTAssertEqual(ColorPreset.black.range, s.activeRange())
        XCTAssertEqual(s.speedPct, 50)
    }

    func testCustomColourIsUsedOnlyWhenCustomIsPicked() {
        let s = LineFollowerSettings()
        s.setCustomRgb(0, 0, 300)
        XCTAssertEqual(s.blue, 255)
        XCTAssertEqual(ColorPreset.black.range, s.activeRange())
        s.preset = .custom
        XCTAssertEqual(HsvRange.fromRgb(0, 0, 255), s.activeRange())
    }

    func testSpeedStaysInRange() {
        let s = LineFollowerSettings()
        s.setSpeedPct(0)
        XCTAssertEqual(s.speedPct, LineFollowerSettings.minSpeedPct)
        s.setSpeedPct(120)
        XCTAssertEqual(s.speedPct, LineFollowerSettings.maxSpeedPct)
    }
}
