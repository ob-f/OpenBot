import XCTest
@testable import OpenBot

final class ColorPresetTests: XCTestCase {

    func testBlackMatchesDarkPixelsOnly() throws {
        let black = try XCTUnwrap(ColorPreset.black.range)
        XCTAssertTrue(black.contains(100, 30, 20))
        XCTAssertFalse(black.contains(100, 30, 200))
    }

    func testWhiteMatchesBrightGreyPixelsOnly() throws {
        let white = try XCTUnwrap(ColorPreset.white.range)
        XCTAssertTrue(white.contains(0, 10, 240))
        XCTAssertFalse(white.contains(0, 200, 240))
        XCTAssertFalse(white.contains(0, 10, 50))
    }

    func testRedWrapsHue() throws {
        XCTAssertTrue(try XCTUnwrap(ColorPreset.red.range).wrapsHue)
    }

    func testColoursMatchTheirTypicalHue() throws {
        XCTAssertTrue(try XCTUnwrap(ColorPreset.green.range).contains(60, 200, 200))
        XCTAssertTrue(try XCTUnwrap(ColorPreset.blue.range).contains(110, 200, 200))
        XCTAssertTrue(try XCTUnwrap(ColorPreset.yellow.range).contains(28, 200, 200))
        XCTAssertFalse(try XCTUnwrap(ColorPreset.blue.range).contains(60, 200, 200))
    }

    func testFromNameFallsBackToBlack() {
        XCTAssertEqual(ColorPreset.fromName("RED"), .red)
        XCTAssertEqual(ColorPreset.fromName("nope"), .black)
        XCTAssertEqual(ColorPreset.fromName(nil), .black)
    }
}
