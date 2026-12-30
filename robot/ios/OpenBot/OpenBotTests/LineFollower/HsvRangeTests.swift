import XCTest
@testable import OpenBot

final class HsvRangeTests: XCTestCase {

    func testNormalHueDoesNotWrap() {
        let range = HsvRange(hMin: 40, hMax: 85, sMin: 80, sMax: 255, vMin: 50, vMax: 255)
        XCTAssertFalse(range.wrapsHue)
    }

    func testRedHueWraps() {
        let range = HsvRange(hMin: 170, hMax: 10, sMin: 100, sMax: 255, vMin: 70, vMax: 255)
        XCTAssertTrue(range.wrapsHue)
    }

    func testRedHueContainsBothEnds() {
        let range = HsvRange(hMin: 170, hMax: 10, sMin: 100, sMax: 255, vMin: 70, vMax: 255)
        XCTAssertTrue(range.contains(175, 200, 200))
        XCTAssertTrue(range.contains(5, 200, 200))
        XCTAssertFalse(range.contains(90, 200, 200))
    }

    func testContainsChecksSaturationAndValue() {
        let range = HsvRange(hMin: 40, hMax: 85, sMin: 80, sMax: 255, vMin: 50, vMax: 255)
        XCTAssertTrue(range.contains(60, 100, 100))
        XCTAssertFalse(range.contains(60, 40, 100))
        XCTAssertFalse(range.contains(60, 100, 20))
    }

    func testValuesAreClampedAndOrdered() {
        let range = HsvRange(hMin: -5, hMax: 300, sMin: 255, sMax: 10, vMin: 400, vMax: -1)
        XCTAssertEqual(range.hMin, 0)
        XCTAssertEqual(range.hMax, 179)
        XCTAssertEqual(range.sMin, 10)
        XCTAssertEqual(range.sMax, 255)
        XCTAssertEqual(range.vMin, 0)
        XCTAssertEqual(range.vMax, 255)
    }

    func testEqualRangesAreEqual() {
        XCTAssertEqual(HsvRange(hMin: 1, hMax: 2, sMin: 3, sMax: 4, vMin: 5, vMax: 6),
                       HsvRange(hMin: 1, hMax: 2, sMin: 3, sMax: 4, vMin: 5, vMax: 6))
        XCTAssertEqual(HsvRange(hMin: 1, hMax: 2, sMin: 3, sMax: 4, vMin: 5, vMax: 6).hashValue,
                       HsvRange(hMin: 1, hMax: 2, sMin: 3, sMax: 4, vMin: 5, vMax: 6).hashValue)
    }

    func testToHsvUsesRangeUnits() {
        XCTAssertEqual(HsvRange.toHsv(255, 0, 0), [0, 255, 255])
        XCTAssertEqual(HsvRange.toHsv(0, 255, 0), [60, 255, 255])
        XCTAssertEqual(HsvRange.toHsv(0, 0, 128), [120, 255, 128])
        XCTAssertEqual(HsvRange.toHsv(0, 0, 0), [0, 0, 0])
    }

    func testFromRgbBlackAndWhiteMatchThePresets() {
        XCTAssertEqual(ColorPreset.black.range, HsvRange.fromRgb(0, 0, 0))
        let white = HsvRange.fromRgb(255, 255, 255)
        XCTAssertTrue(white.contains(100, 20, 230))
        XCTAssertFalse(white.contains(100, 20, 120))
    }

    func testFromRgbColourKeepsItsHue() {
        let blue = HsvRange.fromRgb(0, 0, 255)
        XCTAssertTrue(blue.contains(120, 200, 200))
        XCTAssertFalse(blue.contains(60, 200, 200))
        // Red sits at hue 0, so its range wraps.
        XCTAssertTrue(HsvRange.fromRgb(255, 0, 0).wrapsHue)
    }

    func testTextKeepsTheRange() {
        let range = HsvRange(hMin: 170, hMax: 10, sMin: 100, sMax: 255, vMin: 70, vMax: 255)
        XCTAssertEqual(range, HsvRange.fromText(range.toText()))
    }

    func testBrokenTextGivesNoRange() {
        XCTAssertNil(HsvRange.fromText(nil))
        XCTAssertNil(HsvRange.fromText("1,2,3"))
        XCTAssertNil(HsvRange.fromText("1,2,3,4,5,x"))
    }
}
