import XCTest
@testable import OpenBot

/// Simulated drives over corners of many angles, on both sides and at several speeds.
final class LineFollowerDriveTests: XCTestCase {
    // Slow, Normal and Fast.
    private let speeds = [128 / 255.0, 192 / 255.0, 1]
    private let angles = [0.0, 30, 60, 90, 105]

    private func assertFollows(_ robot: TrackSimulator, _ cornerDeg: Double, _ speed: Double, line: UInt = #line) {
        XCTAssertTrue(robot.run(cornerDeg: cornerDeg, speed: speed), "\(cornerDeg) degrees at speed \(speed)", line: line)
    }

    // All corners to both sides at all speeds, at the same time to save time.
    private func assertFollowsAllCorners(_ prepare: @escaping (TrackSimulator) -> Void) {
        let drives = speeds.flatMap { speed in angles.flatMap { [($0, speed), (-$0, speed)] } }
        let lock = NSLock()
        DispatchQueue.concurrentPerform(iterations: drives.count) { i in
            let robot = TrackSimulator()
            prepare(robot)
            let follows = robot.run(cornerDeg: drives[i].0, speed: drives[i].1)
            lock.lock()
            XCTAssertTrue(follows, "\(drives[i].0) degrees at speed \(drives[i].1)")
            lock.unlock()
        }
    }

    func testCornersWithUprightPhone() {
        assertFollowsAllCorners { _ in }
    }

    func testCornersWithSidewaysPhone() {
        assertFollowsAllCorners { $0.turnPhone() }
    }

    func testWideRobotAndWideTapeFollowRightAngles() {
        for speed in speeds {
            let wide = TrackSimulator()
            wide.wheelTrack = 0.3
            assertFollows(wide, 90, speed)
            let wideTape = TrackSimulator()
            wideTape.tape = 0.05
            assertFollows(wideTape, -90, speed)
        }
    }

    func testFourWheelDriveTurnsAlthoughSlowWheelsArePulledAlong() {
        // Motors that always turn, and motors that need half power like the 520.
        for deadPower in [0, 0.48] {
            for angle in [-90.0, -60, -30, 30, 60, 90] {
                for speed in speeds {
                    let robot = TrackSimulator()
                    robot.turnPhone()
                    robot.tape = 0.04
                    robot.deadPower = deadPower
                    robot.drag = 0.85
                    robot.slip = 1.5
                    robot.delayFrames = 4
                    assertFollows(robot, angle, speed)
                }
            }
        }
    }

    func testCarSteeringFollowsGentleCurves() {
        let robot = TrackSimulator()
        robot.carSteering = true
        assertFollows(robot, 30, 0.5)
        assertFollows(robot, -30, 0.5)
    }

    func testStraightLineDoesNotSwing() {
        for deadPower in [0, 0.48] {
            let robot = TrackSimulator()
            robot.startOffset = 0.03
            robot.before = 2
            robot.motorLag = 0.15
            robot.delayFrames = 3
            robot.deadPower = deadPower
            assertFollows(robot, 0, 0.6)
            XCTAssertLessThan(robot.swing, 0.01)
        }
    }

    func testStraightLineEndStopsTheRobotThere() {
        for speed in speeds {
            let robot = TrackSimulator()
            assertFollows(robot, 0, speed)
            XCTAssertEqual(robot.controller.stopReason, .lineEnded)
            XCTAssertLessThan(robot.reached, 1.3)
        }
    }
}
