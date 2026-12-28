import XCTest
@testable import OpenBot

final class LineDetectorTests: XCTestCase {
    private static let width = 101
    private static let height = 100
    private static let grey = 0x808080
    private static let red = 0xDC1E1E

    private let width = LineDetectorTests.width
    private let height = LineDetectorTests.height
    private let grey = LineDetectorTests.grey
    private let red = LineDetectorTests.red
    private let detector = LineDetector()
    // 0xRRGGBB per pixel.
    private var picture = [Int](repeating: LineDetectorTests.grey, count: LineDetectorTests.width * LineDetectorTests.height)

    override func setUp() {
        detector.setRange(ColorPreset.red.range!)
    }

    private func rect(_ x: Int, _ y: Int, _ w: Int, _ h: Int, _ colour: Int) {
        for row in y..<(y + h) { for column in x..<(x + w) { picture[row * width + column] = colour } }
    }

    private func clear() {
        rect(0, 0, width, height, grey)
    }

    private var bgra: [UInt8] {
        picture.flatMap { [UInt8($0 & 0xFF), UInt8(($0 >> 8) & 0xFF), UInt8($0 >> 16), 255] }
    }

    private func find() -> Double {
        bgra.withUnsafeBufferPointer { detector.findLine($0.baseAddress!, width: width, height: height) }
    }

    private func path() -> [CGPoint] {
        let position = find()
        return bgra.withUnsafeBufferPointer {
            detector.findPath($0.baseAddress!, width: width, height: height, position: position)
        }
    }

    // Every point and the line between two points must be on the tape.
    private func assertOnLine(_ path: [CGPoint], line: UInt = #line) {
        for (a, b) in zip(path, path.dropFirst()) {
            for k in 0...10 {
                let x = Int((a.x + (b.x - a.x) * CGFloat(k) / 10).rounded())
                let y = Int((a.y + (b.y - a.y) * CGFloat(k) / 10).rounded())
                XCTAssertEqual(picture[y * width + x], red, "off the line at \(x), \(y)", line: line)
            }
        }
    }

    func testPositionGoesFromLeftToRight() {
        XCTAssertTrue(find().isNaN)
        rect(46, 0, 9, height, red)
        XCTAssertEqual(find(), 0, accuracy: 0.01)
        clear()
        rect(71, 0, 9, height, red)
        XCTAssertEqual(find(), 0.5, accuracy: 0.01)
        clear()
        rect(21, 0, 9, height, red)
        XCTAssertEqual(find(), -0.5, accuracy: 0.01)
    }

    func testCoverageIsTheShareOfTheBandInTheLineColour() {
        XCTAssertEqual(detector.coverage(), 0)
        _ = find()
        XCTAssertEqual(detector.coverage(), 0)
        rect(40, 0, 20, height, red)
        _ = find()
        XCTAssertEqual(detector.coverage(), 20.0 / Double(width), accuracy: 0.02)
    }

    func testEveryPresetFindsItsColour() {
        let lines = [0x101010, 0xF5F5F5, red, 0x28A03C, 0x2350B4, 0xDCBE28]
        for (preset, colour) in zip(ColorPreset.allCases, lines) {
            detector.setRange(preset.range!)
            rect(71, 0, 9, height, colour)
            XCTAssertEqual(find(), 0.5, accuracy: 0.02, preset.rawValue)
        }
    }

    func testCustomColourIsFound() {
        detector.setRange(HsvRange.fromRgb(0xA0, 0x40, 0xC0))
        rect(71, 0, 9, height, 0xA040C0)
        XCTAssertEqual(find(), 0.5, accuracy: 0.02)
    }

    func testRedPresetMatchesBothSidesOfTheHueWrap() {
        rect(71, 0, 9, height, 0xDC143C)
        XCTAssertEqual(find(), 0.5, accuracy: 0.02)
        rect(71, 0, 9, height, 0xDC3C14)
        XCTAssertEqual(find(), 0.5, accuracy: 0.02)
    }

    func testLineOutsideTheBandIsIgnored() {
        let top = LineDetector.bandTop(height)
        let bottom = LineDetector.bandBottom(height)
        rect(46, 0, 9, top - 5, red)
        rect(46, bottom + 5, 9, height - bottom - 5, red)
        XCTAssertTrue(find().isNaN)
    }

    func testSpecksAndCoveredFloorAreNoLine() {
        rect(50, 80, 3, 3, red)
        XCTAssertTrue(find().isNaN)
        rect(0, 0, width, height, red)
        XCTAssertTrue(find().isNaN)
    }

    func testCornerBarMovesThePositionToItsSide() {
        rect(46, 80, 9, 20, red)
        rect(46, 74, 55, 6, red)
        XCTAssertGreaterThan(find(), LineFollowerController.sideMin)
    }

    func testTwoLinesKeepsTheOneItFollowed() {
        rect(66, 0, 9, height, red)
        XCTAssertEqual(find(), 0.4, accuracy: 0.01)
        rect(31, 0, 9, height, red)
        XCTAssertEqual(find(), 0.4, accuracy: 0.01)
        // After a reset the line closest to the centre wins.
        detector.reset()
        XCTAssertEqual(find(), -0.3, accuracy: 0.01)
    }

    func testPathIsTwoPointsOnAStraightLine() {
        XCTAssertTrue(path().isEmpty)
        // Slants to the right going up.
        for y in 0..<height { rect(66 - y / 4, y, 9, 1, red) }
        let path = path()
        assertOnLine(path)
        XCTAssertLessThanOrEqual(path.count, 3)
        XCTAssertLessThan(path.last!.y, 30)
    }

    func testPathHasMorePointsInACurve() {
        // Quarter circle to the right, radius 50.
        for y in 0..<height {
            for x in 0..<width {
                let r = hypot(Double(x - 90), Double(y - 80))
                if y > 80 ? x >= 36 && x <= 44 : r >= 46 && r <= 54 { picture[y * width + x] = red }
            }
        }
        let path = path()
        assertOnLine(path)
        XCTAssertGreaterThanOrEqual(path.count, 5)
        XCTAssertGreaterThan(path.last!.x, 75)
    }

    func testPathGoesRoundASharpCorner() {
        rect(20, 40, 9, 60, red)
        rect(20, 40, 81, 9, red)
        let path = path()
        assertOnLine(path)
        XCTAssertGreaterThan(path.last!.x, 85)
        XCTAssertEqual(path.last!.y, 44, accuracy: 2)
    }

    func testPathGoesStraightOverACrossing() {
        rect(46, 0, 9, height, red)
        rect(0, 45, width, 9, red)
        let path = path()
        assertOnLine(path)
        XCTAssertEqual(path.last!.x, 50, accuracy: 2)
        XCTAssertLessThan(path.last!.y, 30)
    }

    func testPathStopsWhereTheLineIsNotClear() {
        rect(46, 60, 9, 40, red)
        // Too thin to trust.
        rect(50, 0, 1, 60, red)
        XCTAssertGreaterThan(path().last!.y, 50)
        // Runs into something big in the same colour.
        rect(0, 0, width, 60, red)
        XCTAssertGreaterThan(path().last!.y, 45)
    }

    func testPathStopsWhereTheLineEnds() {
        rect(46, 60, 9, 40, red)
        // Another line further up that does not touch it.
        rect(80, 0, 9, 60, red)
        let path = path()
        XCTAssertEqual(path.last!.x, 50, accuracy: 1)
        XCTAssertGreaterThan(path.last!.y, 45)
    }

    func testPathDoesNotChangeTheFollowedLine() {
        rect(66, 0, 9, height, red)
        let position = find()
        _ = path()
        XCTAssertEqual(find(), position)
    }

    func testTinyPicturesAreSafe() {
        let pixels = [UInt8](repeating: 0, count: 9 * 9 * 4)
        XCTAssertTrue(detector.findLine(pixels, width: 2, height: 9).isNaN)
        XCTAssertTrue(detector.findLine(pixels, width: 9, height: 5).isNaN)
    }
}
