import XCTest
@testable import OpenBot

final class PreviewMapperTests: XCTestCase {

    func testSameAspectScalesOnly() {
        let m = PreviewMapper(viewWidth: 1280, viewHeight: 720, imageWidth: 320, imageHeight: 180, fitStart: false, mirrored: false)
        let p = m.imageToView(80, 45)
        XCTAssertEqual(p.x, 320, accuracy: 0.01)
        XCTAssertEqual(p.y, 180, accuracy: 0.01)
    }

    func testFitCenterSkipsSideBars() {
        // 16:9 picture in a wider view leaves 160 px bars left and right.
        let m = PreviewMapper(viewWidth: 1600, viewHeight: 720, imageWidth: 320, imageHeight: 180, fitStart: false, mirrored: false)
        let p = m.imageToView(0, 0)
        XCTAssertEqual(p.x, 160, accuracy: 0.01)
        XCTAssertEqual(p.y, 0, accuracy: 0.01)
    }

    func testFitStartHasNoOffset() {
        let m = PreviewMapper(viewWidth: 720, viewHeight: 1600, imageWidth: 180, imageHeight: 320, fitStart: true, mirrored: false)
        let p = m.imageToView(90, 160)
        XCTAssertEqual(p.x, 360, accuracy: 0.01)
        XCTAssertEqual(p.y, 640, accuracy: 0.01)
    }

    func testFillCropsSides() {
        // 16:9 picture filling a taller view is scaled to its height and cropped left and right.
        let m = PreviewMapper(viewWidth: 390, viewHeight: 844, imageWidth: 180, imageHeight: 320, fitStart: true, mirrored: false, fill: true)
        let p = m.imageToView(90, 0)
        XCTAssertEqual(m.scale, 844.0 / 320.0, accuracy: 0.001)
        XCTAssertEqual(p.x, 195, accuracy: 0.5)
        XCTAssertEqual(p.y, 0, accuracy: 0.01)
    }

    func testMirroredFlipsX() {
        let m = PreviewMapper(viewWidth: 320, viewHeight: 180, imageWidth: 320, imageHeight: 180, fitStart: false, mirrored: true)
        let p = m.imageToView(309, 20)
        XCTAssertEqual(p.x, 10, accuracy: 0.01)
        XCTAssertEqual(p.y, 20, accuracy: 0.01)
    }

    func testViewToImageUndoesImageToView() {
        let m = PreviewMapper(viewWidth: 390, viewHeight: 844, imageWidth: 180, imageHeight: 320, fitStart: false, mirrored: true, fill: true)
        let view = m.imageToView(40, 70)
        let p = m.viewToImage(view.x, view.y)
        XCTAssertEqual(p.x, 40, accuracy: 0.01)
        XCTAssertEqual(p.y, 70, accuracy: 0.01)
    }
}
