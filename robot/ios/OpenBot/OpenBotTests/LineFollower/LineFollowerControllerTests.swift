import XCTest
@testable import OpenBot

final class LineFollowerControllerTests: XCTestCase {
    private let lost = Double.nan
    private let speed = 0.5
    private let turn = LineFollowerController.turnPower
    private let controller = LineFollowerController()

    private func start() {
        controller.onCameraReady()
        XCTAssertTrue(controller.start())
    }

    @discardableResult
    private func frame(_ position: Double, _ nowMs: Int64) -> Control {
        controller.onFrame(position: position, speed: speed, nowMs: nowMs)
    }

    // The same position twice, so the line is not moving.
    private func steady(_ position: Double, _ nowMs: Int64) -> Control {
        frame(position, nowMs)
        return frame(position, nowMs + 50)
    }

    private func assertWheels(_ left: Double, _ right: Double, _ c: Control, line: UInt = #line) {
        XCTAssertEqual(Double(c.getLeft()), left, accuracy: 1e-6, line: line)
        XCTAssertEqual(Double(c.getRight()), right, accuracy: 1e-6, line: line)
    }

    func testCannotStartBeforeCamera() {
        XCTAssertFalse(controller.start())
        XCTAssertEqual(controller.state, .idle)
    }

    func testCentredLineDrivesStraightAtTheSetSpeed() {
        start()
        assertWheels(speed, speed, frame(0, 0))
    }

    func testOffCentreLineSlowsAndTurns() {
        start()
        assertWheels(speed / 2 + turn / 2, speed / 2 - turn / 2, steady(0.5, 0))
        assertWheels(speed / 2 - turn / 2, speed / 2 + turn / 2, steady(-0.5, 100))
    }

    func testLineAtTheEdgeTurnsOnTheSpotWithTheSamePowerAtEverySpeed() {
        for speed in [128 / 255.0, 192 / 255.0, 1] {
            start()
            _ = controller.onFrame(position: 1, speed: speed, nowMs: 0)
            assertWheels(turn, -turn, controller.onFrame(position: 1, speed: speed, nowMs: 50))
            controller.stop(.user)
        }
    }

    func testZeroSpeedNeverTurns() {
        start()
        assertWheels(0, 0, controller.onFrame(position: 1, speed: 0, nowMs: 0))
        assertWheels(0, 0, controller.onFrame(position: lost, speed: 0, nowMs: 50))
    }

    func testCarSteeringNeverStopsTheInnerWheel() {
        controller.setCarSteering(true)
        start()
        let slowest = speed * LineFollowerController.carInnerShare
        assertWheels(speed, slowest, steady(1, 200))
        assertWheels(slowest, speed, steady(-1, 300))
    }

    func testRobotTypeComesFromTheBoardReply() {
        XCTAssertEqual(LineFollowerController.robotType(fromInfo: "fRC_CAR:v:i:\n"), "RC_CAR")
        XCTAssertNil(LineFollowerController.robotType(fromInfo: ""))
        XCTAssertNil(LineFollowerController.robotType(fromInfo: "f:v:"))
        XCTAssertNil(LineFollowerController.robotType(fromInfo: "v12.0"))
    }

    func testLineComingBackToTheCentreEasesTheTurn() {
        start()
        let turning = steady(0.4, 0).getRight()
        XCTAssertGreaterThan(frame(0.35, 100).getRight(), turning + 0.05)
    }

    func testLostToASideTurnsThereUntilTheLineIsBack() {
        start()
        frame(-0.5, 0)
        let c = frame(lost, 50)
        XCTAssertEqual(controller.state, .searching)
        // On the spot, also after a while.
        assertWheels(-turn, turn, c)
        assertWheels(-turn, turn, frame(lost, 2000))
        assertWheels(speed, speed, frame(0, 2050))
        XCTAssertEqual(controller.state, .tracking)
    }

    func testSideIsKeptWhenACornerLeavesInTheCentre() {
        start()
        frame(0.5, 0)
        frame(0.05, 50)
        let c = frame(lost, 100)
        XCTAssertGreaterThan(c.getLeft(), c.getRight())
    }

    func testSideIsForgottenOnASteadyLine() {
        start()
        frame(0.5, 0)
        let later = LineFollowerController.sideMemoryMs + 50
        frame(0, later)
        assertWheels(speed, speed, frame(lost, later + 50))
    }

    func testLostToASideStopsAfterTheSearch() {
        start()
        frame(0.5, 0)
        frame(lost, 50)
        frame(lost, 49 + LineFollowerController.searchTimeoutMs)
        XCTAssertEqual(controller.state, .searching)
        assertWheels(0, 0, frame(lost, 50 + LineFollowerController.searchTimeoutMs))
        XCTAssertEqual(controller.stopReason, .lineEnded)
    }

    func testLostInTheCentreStopsSoon() {
        start()
        frame(0, 0)
        // One missed frame does not stop the robot.
        assertWheels(speed, speed, frame(lost, 50))
        assertWheels(0, 0, frame(lost, 50 + LineFollowerController.lineLostTimeoutMs))
        XCTAssertEqual(controller.state, .stopped)
        XCTAssertEqual(controller.stopReason, .lineEnded)
    }

    func testLineNeverSeenStaysStillAndStops() {
        start()
        assertWheels(0, 0, frame(lost, 0))
        frame(lost, LineFollowerController.lineLostTimeoutMs)
        XCTAssertEqual(controller.stopReason, .lineEnded)
    }

    func testRestartForgetsTheLastSide() {
        start()
        frame(0.5, 0)
        controller.stop(.user)
        XCTAssertTrue(controller.start())
        assertWheels(0, 0, frame(lost, 50))
    }

    func testWatchdogStopsOnCameraStall() {
        start()
        XCTAssertFalse(controller.check(nowMs: 300, lastFrameMs: 0, connected: true))
        XCTAssertTrue(controller.check(nowMs: 301, lastFrameMs: 0, connected: true))
        XCTAssertEqual(controller.stopReason, .cameraStalled)
        XCTAssertEqual(controller.state, .error)
    }

    func testWatchdogStopsOnConnectionLoss() {
        start()
        XCTAssertTrue(controller.check(nowMs: 0, lastFrameMs: 0, connected: false))
        XCTAssertEqual(controller.stopReason, .connectionLost)
    }

    func testWatchdogEndsALongSearch() {
        start()
        frame(0.5, 0)
        frame(lost, 50)
        let end = 50 + LineFollowerController.searchTimeoutMs
        XCTAssertFalse(controller.check(nowMs: end - 1, lastFrameMs: end - 1, connected: true))
        XCTAssertTrue(controller.check(nowMs: end, lastFrameMs: end, connected: true))
        XCTAssertEqual(controller.stopReason, .lineEnded)
    }

    func testWatchdogIgnoresWhenNotRunning() {
        XCTAssertFalse(controller.check(nowMs: 1000, lastFrameMs: 0, connected: false))
    }

    func testStoppedRobotNeverDrivesUntilRestarted() {
        let reasons: [LineFollowerState.StopReason] = [.user, .paused, .lineEnded, .cameraStalled, .connectionLost,
                                                       .lowFps, .manualOverride, .error]
        for why in reasons {
            start()
            controller.stop(why)
            XCTAssertFalse(controller.state.isRunning)
            assertWheels(0, 0, frame(0, 0))
        }
        start()
        assertWheels(speed, speed, frame(0, 0))
    }
}
