import Foundation
@testable import OpenBot

/// Drives the real detector and controller along a line with one corner. Distances in metres.
final class TrackSimulator {
    private static let floor: UInt8 = 0xC0
    private static let line: UInt8 = 0x10
    private static let frameMs: Int64 = 50
    private static let after = 1.0
    private static let cameraHeight = 0.15

    // Phone upright by default.
    var width = 180
    var height = 320
    var fovDeg = 45.0
    var tiltDeg = 35.0
    var tape = 0.025
    var startOffset = 0.0
    /// Length of the line before the corner.
    var before = 1.0
    /// Frames between a picture and its motor command.
    var delayFrames = 2
    /// Seconds the motors need to follow a command.
    var motorLag = 0.1
    /// Power below which a wheel stands still.
    var deadPower = 0.0
    /// Speed (m/s) at full power.
    var topSpeed = 0.7
    /// A slow wheel is pulled along at this share of the other side's speed (4-wheel drive).
    var drag = 0.0
    /// Wheels slip sideways in a turn: the robot turns this many times slower.
    var slip = 1.0
    var wheelTrack = 0.2
    /// Steers with its front wheels, like the RC truck.
    var carSteering = false

    /// Distance along the line after the corner, in metres.
    private(set) var reached = 0.0
    /// Furthest from the line on the second half of the way to the corner, in metres.
    private(set) var swing = 0.0
    private(set) var controller = LineFollowerController()

    /// Phone on its side, as most robots carry it.
    func turnPhone() {
        width = 320
        height = 180
        fovDeg = 65
    }

    /// Drives until the robot stops; true when it got to the end of the line.
    func run(cornerDeg: Double, speed: Double) -> Bool {
        let detector = LineDetector()
        controller = LineFollowerController()
        controller.setCarSteering(carSteering)
        controller.onCameraReady()
        controller.start()
        let turn = cornerDeg * .pi / 180
        let end = (x: TrackSimulator.after * sin(turn), y: before + TrackSimulator.after * cos(turn))
        var x = startOffset
        var y = 0.0
        // Clockwise from straight ahead, like the corner.
        var heading = 0.0
        reached = 0
        swing = 0
        var left = 0.0
        var right = 0.0
        var delayed = [Control](repeating: LineFollowerController.stop, count: delayFrames)
        var picture = [UInt8](repeating: 0, count: width * height * 4)
        let seconds = Double(TrackSimulator.frameMs) / 1000
        for now in stride(from: Int64(0), to: 60000, by: Int64.Stride(TrackSimulator.frameMs)) {
            draw(&picture, x, y, heading, end)
            let position = detector.findLine(picture, width: width, height: height)
            delayed.append(controller.onFrame(position: position, speed: speed, nowMs: now))
            if !controller.state.isRunning { break }
            let c = delayed.removeFirst()
            let follow = min(1, seconds / max(motorLag, 1e-3))
            left += (turning(Double(c.getLeft())) - left) * follow
            right += (turning(Double(c.getRight())) - right) * follow
            let leftWheels = pulled(left, right, Double(c.getLeft()))
            let rightWheels = pulled(right, left, Double(c.getRight()))
            let forward = (leftWheels + rightWheels) / 2 * topSpeed
            var turnRate = (leftWheels - rightWheels) * topSpeed / wheelTrack / slip
            if carSteering {
                // Same mix as the firmware: 90 degrees of servo at full difference, 0.3 m wheelbase.
                let wheel = max(-Double.pi / 6, min(Double.pi / 6, (left - right) * .pi / 4))
                turnRate = forward * tan(wheel) / 0.3
            }
            if y > before / 2 && y < before * 0.95 { swing = max(swing, abs(x)) }
            heading += turnRate * seconds
            x += forward * sin(heading) * seconds
            y += forward * cos(heading) * seconds
            let along = x * sin(turn) + (y - before) * cos(turn)
            let beside = x * cos(turn) - (y - before) * sin(turn)
            if abs(beside) < 0.1 && cos(heading - turn) > 0.7 { reached = max(reached, along) }
        }
        return reached > TrackSimulator.after * 0.6
    }

    private func turning(_ power: Double) -> Double {
        let turned = max(0, (abs(power) - deadPower) / (1 - deadPower))
        return power < 0 ? -turned : turned
    }

    // Only a wheel driven backwards resists the pull of the other side.
    private func pulled(_ wheel: Double, _ other: Double, _ power: Double) -> Double {
        power < 0 ? wheel : max(wheel, drag * other)
    }

    private func draw(_ out: inout [UInt8], _ x: Double, _ y: Double, _ heading: Double, _ end: (x: Double, y: Double)) {
        let focal = Double(width) / 2 / tan(fovDeg * .pi / 360)
        let tilt = tiltDeg * .pi / 180
        out.withUnsafeMutableBufferPointer { pixels in
            memset(pixels.baseAddress!, Int32(TrackSimulator.floor), pixels.count)
            for v in LineDetector.bandTop(height)..<LineDetector.bandBottom(height) {
                let dy = (Double(v) - Double(height - 1) / 2) / focal
                let down = dy * cos(tilt) + sin(tilt)
                if down <= 1e-6 { continue }
                let t = TrackSimulator.cameraHeight / down
                let ahead = t * (cos(tilt) - dy * sin(tilt))
                for u in 0..<width {
                    let side = t * (Double(u) - Double(width - 1) / 2) / focal
                    let px = x + ahead * sin(heading) + side * cos(heading)
                    let py = y + ahead * cos(heading) - side * sin(heading)
                    let d = min(TrackSimulator.distance(px, py, 0, 0, 0, before),
                                TrackSimulator.distance(px, py, 0, before, end.x, end.y))
                    if d <= tape / 2 { memset(pixels.baseAddress! + (v * width + u) * 4, Int32(TrackSimulator.line), 4) }
                }
            }
        }
    }

    // Distance from a point to a line piece.
    private static func distance(_ x: Double, _ y: Double, _ ax: Double, _ ay: Double, _ bx: Double, _ by: Double) -> Double {
        let dx = bx - ax
        let dy = by - ay
        let t = max(0, min(1, ((x - ax) * dx + (y - ay) * dy) / (dx * dx + dy * dy)))
        return hypot(x - ax - t * dx, y - ay - t * dy)
    }
}
