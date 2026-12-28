import Foundation

/// Walks along the line in a small line / no line picture. For the screen only, not for driving.
final class PathTracer {
    /// A thinner line (cells) is too far away to trust.
    static let minWidth = 2.0

    private static let maxPoints = 80
    // Step length, as a share of the line width; the look-ahead circle must be wider than the line.
    private static let stepShare = 0.8
    private static let minStep = 3.0
    // Turns up to this are followed; more would walk back.
    private static let maxTurn = 110 * Double.pi / 180
    // More line than this on the circle is a shadow or furniture.
    private static let maxArc = 150 * Double.pi / 180
    // Points closer than this (cells) to a straight line are left out.
    private static let straight = 0.5

    typealias Point = (x: Double, y: Double)

    private var line: [Bool] = []
    private var width = 0
    private var height = 0
    private var points: [Point] = []

    /// Starts at a line cell and heads up the picture. Returns the points from the one closest to
    /// the dot on: few on straight parts, more in curves.
    func trace(_ line: [Bool], width: Int, height: Int, start: Point, dot: Point) -> [Point] {
        self.line = line
        self.width = width
        self.height = height
        walk(from: start)
        var first = 0
        for i in 1..<max(1, points.count) where distance(i, dot) < distance(first, dot) { first = i }
        points[first] = dot
        smooth(from: first)
        var keep = [Bool](repeating: false, count: points.count)
        keep[first] = true
        keep[points.count - 1] = true
        keepBends(first, points.count - 1, &keep)
        return (first..<points.count).filter { keep[$0] }.map { points[$0] }
    }

    private func walk(from start: Point) {
        var p = start
        var heading = -Double.pi / 2
        var width = lineWidth(p)
        points.removeAll(keepingCapacity: true)
        while points.count < PathTracer.maxPoints {
            points.append(p)
            if width < PathTracer.minWidth { break }
            var step = max(PathTracer.minStep, PathTracer.stepShare * width)
            // At the edge only part of the line is seen, which would bend the path.
            if !isInside(p.x + step * cos(heading), p.y + step * sin(heading)) { break }
            var next = nextHeading(p, heading, step)
            if next == nil {
                // In a crossing the ways only separate on a bigger circle.
                step *= 1.6
                next = nextHeading(p, heading, step)
            }
            guard let direction = next else { break }
            let to: Point = (p.x + step * cos(direction), p.y + step * sin(direction))
            if !isOnLine(p, to) || wasHere(to, step) { break }
            p = to
            heading = direction
            // Crossings and holes must not change the width much.
            width = max(0.7 * width, min(1.1 * width, lineWidth(p)))
        }
    }

    // Direction of the line on a circle around the point: the piece closest to straight on.
    private func nextHeading(_ p: Point, _ heading: Double, _ radius: Double) -> Double? {
        let angleStep = 0.5 / radius
        var best: Double?
        var start: Double?
        var last = 0.0
        var turn = -PathTracer.maxTurn
        while turn <= PathTracer.maxTurn + 2 * angleStep {
            let angle = heading + turn
            if turn <= PathTracer.maxTurn && isLine(p.x + radius * cos(angle), p.y + radius * sin(angle)) {
                if start == nil { start = turn }
                last = turn
            } else if let from = start, turn - last > 1.5 * angleStep {
                if last - from > PathTracer.maxArc { return nil }
                let middle = (from + last) / 2
                let clear = (last - from) * radius + 0.5 >= PathTracer.minWidth
                if clear && abs(middle) < abs(best ?? .infinity) { best = middle }
                start = nil
            }
            turn += angleStep
        }
        return best.map { heading + $0 }
    }

    // The drawn piece must lie on the line, not jump over floor.
    private func isOnLine(_ from: Point, _ to: Point) -> Bool {
        let steps = Int((2 * hypot(to.x - from.x, to.y - from.y)).rounded(.up))
        var misses = 0
        for i in 0..<steps {
            let share = Double(i + 1) / Double(steps)
            if !isLine(from.x + (to.x - from.x) * share, from.y + (to.y - from.y) * share) { misses += 1 }
        }
        return Double(misses) <= 0.2 * Double(steps)
    }

    private func wasHere(_ p: Point, _ step: Double) -> Bool {
        (0..<(points.count - 1)).contains { distance($0, p) < 0.7 * step }
    }

    // Shortest way across the line through this point, of 4 directions.
    private func lineWidth(_ p: Point) -> Double {
        var shortest = Double.infinity
        for i in 0..<4 {
            let dx = cos(Double(i) * Double.pi / 4) / 2
            let dy = sin(Double(i) * Double.pi / 4) / 2
            var steps = 1
            for way in [1.0, -1.0] {
                var k = way
                while isLine(p.x + k * dx, p.y + k * dy) {
                    steps += 1
                    k += way
                }
            }
            shortest = min(shortest, Double(steps) / 2)
        }
        return shortest
    }

    private func isInside(_ x: Double, _ y: Double) -> Bool {
        let column = cell(x)
        let row = cell(y)
        return column >= 0 && row >= 0 && column < width && row < height
    }

    private func isLine(_ x: Double, _ y: Double) -> Bool {
        isInside(x, y) && line[cell(y) * width + cell(x)]
    }

    private func cell(_ value: Double) -> Int {
        Int((value + 0.5).rounded(.down))
    }

    private func distance(_ i: Int, _ p: Point) -> Double {
        hypot(points[i].x - p.x, points[i].y - p.y)
    }

    private func smooth(from first: Int) {
        var before = points[first]
        var i = first + 1
        while i < points.count - 1 {
            let old = points[i]
            let after = points[i + 1]
            points[i] = ((before.x + 2 * old.x + after.x) / 4, (before.y + 2 * old.y + after.y) / 4)
            before = old
            i += 1
        }
    }

    // Keeps the points a straight line between from and to would miss.
    private func keepBends(_ from: Int, _ to: Int, _ keep: inout [Bool]) {
        let a = points[from]
        let dx = points[to].x - a.x
        let dy = points[to].y - a.y
        let length = hypot(dx, dy)
        var farthest = PathTracer.straight
        var bend = -1
        var i = from + 1
        while i < to {
            let off = length == 0 ? distance(i, a) : abs(dx * (points[i].y - a.y) - dy * (points[i].x - a.x)) / length
            if off > farthest {
                farthest = off
                bend = i
            }
            i += 1
        }
        if bend < 0 { return }
        keep[bend] = true
        keepBends(from, bend, &keep)
        keepBends(bend, to, &keep)
    }
}
