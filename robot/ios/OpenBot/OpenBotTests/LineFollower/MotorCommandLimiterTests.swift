import XCTest
@testable import OpenBot

final class MotorCommandLimiterTests: XCTestCase {

    func testFirstCommandIsSent() {
        XCTAssertTrue(MotorCommandLimiter().shouldSend(left: 0.5, right: 0.5, nowMs: 0))
    }

    func testDriveCommandsAreRateLimited() {
        let l = MotorCommandLimiter()
        XCTAssertTrue(l.shouldSend(left: 0.5, right: 0.5, nowMs: 0))
        XCTAssertFalse(l.shouldSend(left: 0.6, right: 0.4, nowMs: MotorCommandLimiter.intervalMs - 1))
        XCTAssertTrue(l.shouldSend(left: 0.6, right: 0.4, nowMs: MotorCommandLimiter.intervalMs))
    }

    func testStopIsSentAtOnce() {
        let l = MotorCommandLimiter()
        _ = l.shouldSend(left: 0.5, right: 0.5, nowMs: 0)
        XCTAssertTrue(l.shouldSend(left: 0, right: 0, nowMs: 5))
    }

    func testSameCommandIsRepeatedOnlyAfterRepeatTime() {
        let l = MotorCommandLimiter()
        _ = l.shouldSend(left: 0.5, right: 0.5, nowMs: 0)
        XCTAssertFalse(l.shouldSend(left: 0.5, right: 0.5, nowMs: 100))
        XCTAssertTrue(l.shouldSend(left: 0.5, right: 0.5, nowMs: MotorCommandLimiter.repeatMs))
    }

    func testResetSendsNextCommandAtOnce() {
        let l = MotorCommandLimiter()
        _ = l.shouldSend(left: 0.5, right: 0.5, nowMs: 0)
        l.reset()
        XCTAssertTrue(l.shouldSend(left: 0.5, right: 0.5, nowMs: 10))
    }

    func testEveryPictureIsSentAt30Fps() {
        XCTAssertLessThan(MotorCommandLimiter.intervalMs, 1000 / 30)
    }
}
