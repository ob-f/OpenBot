import XCTest
@testable import OpenBot

final class LineCalibrationTests: XCTestCase {

    private func contains(_ range: HsvRange, _ rgb: Int) -> Bool {
        let hsv = HsvRange.toHsv((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF)
        return range.contains(hsv[0], hsv[1], hsv[2])
    }

    func testRangeHasTheLineButNotTheFloor() throws {
        let pairs = [
            (0x101010, 0xC0C0C0), // black on light grey
            (0x5A5A5A, 0xAAAAAA), // black in bright light
            (0x141414, 0x414141), // black on a dark floor
            (0x201C18, 0x9A6B3C), // black on wood
            (0xF0F0F0, 0x707070), // white on grey
            (0xF0F0F0, 0xE6C832), // white on yellow
            (0xC81E1E, 0xC8C8C8), // red on grey
            (0xC81E1E, 0x101010), // red on black
            (0xC81E1E, 0x9A6B3C), // red on wood
            (0xDCBE28, 0xB47832), // yellow on wood
            (0x1E3C8C, 0x78A0FA), // dark blue on light blue
            (0x28A03C, 0xE0E0E0) // green on white
        ]
        for (line, floor) in pairs {
            let name = String(format: "%06X on %06X", line, floor)
            let range = try XCTUnwrap(LineCalibration.between(line: line, floor: floor), name)
            XCTAssertTrue(contains(range, line), name)
            XCTAssertFalse(contains(range, floor), name)
        }
    }

    func testLimitIsHalfwayBetweenLineAndFloor() {
        XCTAssertEqual(LineCalibration.between(line: 0x282828, floor: 0xA0A0A0)?.vMax, 100)
        XCTAssertEqual(LineCalibration.between(line: 0xDCDCDC, floor: 0x505050)?.vMin, 150)
    }

    func testBlackLineOnWoodIsStillFoundInAShadow() throws {
        let range = try XCTUnwrap(LineCalibration.between(line: 0x322D28, floor: 0x9A6B3C))
        XCTAssertTrue(contains(range, 0x141210))
        XCTAssertFalse(contains(range, 0x9A6B3C))
    }

    func testAlikeColoursAreRefused() {
        XCTAssertNil(LineCalibration.between(line: 0x808080, floor: 0x808080))
        XCTAssertNil(LineCalibration.between(line: 0x646464, floor: 0x787878))
        XCTAssertNil(LineCalibration.between(line: 0xC81E1E, floor: 0xC32323))
    }

    func testCalibrationFindsLinesThatTheBlackPresetMisses() throws {
        // Bright light and a dark floor; greys, so every byte is the same.
        for (line, floor) in [(UInt8(0x5A), UInt8(0xAA)), (0x14, 0x41)] {
            var picture = [UInt8](repeating: floor, count: 101 * 100 * 4)
            for row in 0..<100 {
                for column in 71..<80 {
                    for byte in 0..<4 { picture[(row * 101 + column) * 4 + byte] = line }
                }
            }
            let detector = LineDetector()
            XCTAssertTrue(detector.findLine(picture, width: 101, height: 100).isNaN)
            let range = try XCTUnwrap(LineCalibration.between(line: Int(line) * 0x010101, floor: Int(floor) * 0x010101))
            detector.setRange(range)
            XCTAssertEqual(detector.findLine(picture, width: 101, height: 100), 0.5, accuracy: 0.02)
        }
    }

    func testAverageUsesOnlyPixelsInThePicture() {
        // Blue, green, red, alpha.
        let picture: [UInt8] = [1, 2, 3, 255, 3, 4, 5, 255]
        XCTAssertEqual(LineFramePipeline.average(picture, width: 2, height: 1, x: 0, y: 0), 0x040302)
        XCTAssertNil(LineFramePipeline().colour(atX: 0, y: 0))
    }
}
