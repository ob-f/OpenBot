import Foundation

/// Finds the line in one band near the bottom of a BGRA picture. Not thread safe.
final class LineDetector {
    /// The band, as shares of the picture height.
    static let bandTopShare = 0.7
    static let bandBottomShare = 0.9
    /// Smaller blobs (share of the band) are specks.
    static let minLineShare = 0.01
    /// Bigger blobs (share of the band) are shadow or floor.
    static let maxLineShare = 0.5
    /// The path on the screen ends here, as a share of the picture height.
    static let pathTop = 0.1
    // The path is traced in a smaller picture, about this many cells wide.
    private static let pathColumns = 120

    private static let hsvShift: Int32 = 12
    private static let hueCount = 180

    // Size of the band.
    private var width = 0
    private var height = 0

    // Buffers are reused every frame and only grow.
    private var capacity = 0
    private var mask = UnsafeMutablePointer<UInt8>.allocate(capacity: 0)
    private var scratch = UnsafeMutablePointer<UInt8>.allocate(capacity: 0)
    private var blurRows = UnsafeMutablePointer<UInt16>.allocate(capacity: 0)
    private var blurredRow = UnsafeMutablePointer<UInt8>.allocate(capacity: 0)
    private var edgeRow = UnsafeMutablePointer<UInt8>.allocate(capacity: 0)

    private let saturationDivisor = UnsafeMutablePointer<Int32>.allocate(capacity: 256)
    private let hueDivisor = UnsafeMutablePointer<Int32>.allocate(capacity: 256)
    // 255 where the channel value is inside the range, else 0.
    private let hueInRange = UnsafeMutablePointer<UInt8>.allocate(capacity: 256)
    private let saturationInRange = UnsafeMutablePointer<UInt8>.allocate(capacity: 256)
    private let valueInRange = UnsafeMutablePointer<UInt8>.allocate(capacity: 256)

    // Where the line was last seen, -1 to 1.
    private var lastPosition = 0.0
    // Columns of the blob found last.
    private var blobLeft = 0
    private var blobRight = 0
    private let tracer = PathTracer()
    private var cells: [Bool] = []

    init() {
        let scale = Double(1 << LineDetector.hsvShift)
        for i in 0..<256 {
            saturationDivisor[i] = i == 0 ? 0 : Int32((255.0 * scale / Double(i)).rounded())
            hueDivisor[i] = i == 0 ? 0 : Int32((Double(LineDetector.hueCount) * scale / (6.0 * Double(i))).rounded())
        }
        setRange(ColorPreset.black.range!)
    }

    deinit {
        mask.deallocate()
        scratch.deallocate()
        blurRows.deallocate()
        blurredRow.deallocate()
        edgeRow.deallocate()
        saturationDivisor.deallocate()
        hueDivisor.deallocate()
        hueInRange.deallocate()
        saturationInRange.deallocate()
        valueInRange.deallocate()
    }

    static func bandTop(_ imageHeight: Int) -> Int {
        Int((bandTopShare * Double(imageHeight)).rounded())
    }

    static func bandBottom(_ imageHeight: Int) -> Int {
        Int((bandBottomShare * Double(imageHeight)).rounded())
    }

    func setRange(_ range: HsvRange) {
        for i in 0..<256 {
            let hueOk = range.wrapsHue ? i >= range.hMin || i <= range.hMax : i >= range.hMin && i <= range.hMax
            hueInRange[i] = hueOk ? 255 : 0
            saturationInRange[i] = i >= range.sMin && i <= range.sMax ? 255 : 0
            valueInRange[i] = i >= range.vMin && i <= range.vMax ? 255 : 0
        }
    }

    /// Forgets the last position, so the line closest to the centre is picked.
    func reset() {
        lastPosition = 0
    }

    /// Line position from -1 (left edge) to 1 (right edge); NaN when there is no line.
    func findLine(_ pixels: UnsafePointer<UInt8>, width imageWidth: Int, height imageHeight: Int) -> Double {
        let top = LineDetector.bandTop(imageHeight)
        let rows = LineDetector.bandBottom(imageHeight) - top
        // The blur needs at least 3 pixels each way.
        if imageWidth < 3 || rows < 3 { return .nan }
        reserve(imageWidth, rows)
        width = imageWidth
        height = rows
        blurHorizontally(pixels + top * width * 4)
        blurVerticallyAndThreshold()
        // Open removes specks, close fills small holes.
        morph(mask, scratch, erode: true)
        morph(scratch, mask, erode: false)
        morph(mask, scratch, erode: false)
        morph(scratch, mask, erode: true)
        let position = nearestBlob(lastPosition)
        if !position.isNaN { lastPosition = position }
        return position
    }

    /// Share of the band in the line colour, 0-1; call after findLine.
    func coverage() -> Double {
        let total = width * height
        if total == 0 { return 0 }
        var lit = 0
        var i = 0
        while i < total {
            if mask[i] != 0 { lit += 1 }
            i += 1
        }
        return Double(lit) / Double(total)
    }

    // Per-pixel loops below use while loops, raw pointers and no generic min/max:
    // Debug builds (no Swift optimisation) run them many times faster that way.

    /// Points along the line from the steering point up; call after findLine. For the screen only,
    /// not for driving.
    func findPath(_ pixels: UnsafePointer<UInt8>, width imageWidth: Int, height imageHeight: Int,
                  position: Double) -> [CGPoint] {
        if position.isNaN { return [] }
        let dotX = (position + 1) / 2 * Double(width - 1)
        let dotY = Double(LineDetector.bandTop(imageHeight)) + Double(height - 1) / 2
        let size = max(1, imageWidth / LineDetector.pathColumns)
        let top = Int(LineDetector.pathTop * Double(imageHeight))
        let columns = imageWidth / size
        let rows = (LineDetector.bandBottom(imageHeight) - top) / size
        markCells(pixels, top: top, size: size, columns: columns, rows: rows)
        // Cell centres to picture pixels.
        let shift = Double(size - 1) / 2
        let dot = (x: (dotX - shift) / Double(size), y: (dotY - Double(top) - shift) / Double(size))
        let bandRow = (LineDetector.bandTop(imageHeight) - top) / size
        guard let start = lowestCell(columns: columns, rows: rows, bandRow: bandRow, size: size, near: dot.x) else {
            return [CGPoint(x: dotX, y: dotY)]
        }
        return tracer.trace(cells, width: columns, height: rows, start: start, dot: dot).map {
            CGPoint(x: $0.x * Double(size) + shift, y: $0.y * Double(size) + shift + Double(top))
        }
    }

    // Each cell is the average colour of size x size pixels.
    private func markCells(_ pixels: UnsafePointer<UInt8>, top: Int, size: Int, columns: Int, rows: Int) {
        if cells.count != columns * rows { cells = [Bool](repeating: false, count: columns * rows) }
        let area = Int32(size * size)
        let w = width
        cells.withUnsafeMutableBufferPointer { out in
            var row = 0
            while row < rows {
                var column = 0
                while column < columns {
                    var r: Int32 = 0
                    var g: Int32 = 0
                    var b: Int32 = 0
                    var y = 0
                    while y < size {
                        var p = pixels + ((top + row * size + y) * w + column * size) * 4
                        var x = 0
                        while x < size {
                            b += Int32(p[0])
                            g += Int32(p[1])
                            r += Int32(p[2])
                            p += 4
                            x += 1
                        }
                        y += 1
                    }
                    out[row * columns + column] = lineByte(r / area, g / area, b / area) != 0
                    column += 1
                }
                row += 1
            }
        }
    }

    // Middle of the lowest piece of the found line in the band.
    private func lowestCell(columns: Int, rows: Int, bandRow: Int, size: Int, near: Double) -> PathTracer.Point? {
        let left = blobLeft / size
        let right = min(columns - 1, blobRight / size)
        for row in stride(from: rows - 1, through: bandRow, by: -1) {
            var best: Double?
            var start = -1
            for x in left...(right + 1) {
                if x <= right && cells[row * columns + x] {
                    if start < 0 { start = x }
                } else if start >= 0 {
                    let middle = Double((start + x - 1) / 2)
                    let wide = Double(x - start) >= PathTracer.minWidth
                    if wide && abs(middle - near) < abs((best ?? .infinity) - near) { best = middle }
                    start = -1
                }
            }
            if let best = best { return (best, Double(row)) }
        }
        return nil
    }

    // Blobs are runs of columns with line pixels; takes the one closest to near.
    private func nearestBlob(_ near: Double) -> Double {
        var best = Double.nan
        var pixels = 0
        var sumX = 0
        var start = 0
        var x = 0
        while x <= width {
            let count = x < width ? linePixels(x) : 0
            if count > 0 {
                if pixels == 0 { start = x }
                pixels += count
                sumX += count * x
            } else if pixels > 0 {
                let share = Double(pixels) / Double(width * height)
                if share >= LineDetector.minLineShare && share <= LineDetector.maxLineShare {
                    let position = 2 * Double(sumX) / Double(pixels) / Double(width - 1) - 1
                    if best.isNaN || abs(position - near) < abs(best - near) {
                        best = position
                        blobLeft = start
                        blobRight = x - 1
                    }
                }
                pixels = 0
                sumX = 0
            }
            x += 1
        }
        return best
    }

    private func linePixels(_ x: Int) -> Int {
        var count = 0
        var i = x
        while i < width * height {
            if mask[i] != 0 { count += 1 }
            i += width
        }
        return count
    }

    private func reserve(_ width: Int, _ height: Int) {
        let needed = width * height
        if needed <= capacity { return }
        mask.deallocate()
        scratch.deallocate()
        blurRows.deallocate()
        blurredRow.deallocate()
        edgeRow.deallocate()
        capacity = needed
        mask = .allocate(capacity: needed)
        scratch = .allocate(capacity: needed)
        blurRows = .allocate(capacity: needed * 3)
        blurredRow = .allocate(capacity: needed)
        edgeRow = .allocate(capacity: needed)
    }

    @inline(__always)
    private func reflect(_ i: Int, _ n: Int) -> Int {
        i < 0 ? -i : (i >= n ? 2 * n - 2 - i : i)
    }

    /// Horizontal pass of the 5x5 Gaussian ([1 4 6 4 1] / 16).
    /// Output is interleaved RGB scaled by 16.
    private func blurHorizontally(_ pixels: UnsafePointer<UInt8>) {
        let rOffset = 2
        let bOffset = 0
        let w = width
        var y = 0
        while y < height {
            let src = pixels + y * w * 4
            let dst = blurRows + y * w * 3
            var x = 0
            while x < w {
                // Edge pixels mirror inside the row.
                let x0 = (x >= 2 ? x - 2 : 2 - x) * 4
                let x1 = (x >= 1 ? x - 1 : 1 - x) * 4
                let x2 = x * 4
                let x3 = (x + 1 < w ? x + 1 : 2 * w - 3 - x) * 4
                let x4 = (x + 2 < w ? x + 2 : 2 * w - 4 - x) * 4
                let o = x * 3
                var c = rOffset
                dst[o] = (UInt16(src[x0 + c]) &+ UInt16(src[x4 + c])) &* 16
                    &+ (UInt16(src[x1 + c]) &+ UInt16(src[x3 + c])) &* 64 &+ UInt16(src[x2 + c]) &* 96
                c = 1
                dst[o + 1] = (UInt16(src[x0 + c]) &+ UInt16(src[x4 + c])) &* 16
                    &+ (UInt16(src[x1 + c]) &+ UInt16(src[x3 + c])) &* 64 &+ UInt16(src[x2 + c]) &* 96
                c = bOffset
                dst[o + 2] = (UInt16(src[x0 + c]) &+ UInt16(src[x4 + c])) &* 16
                    &+ (UInt16(src[x1 + c]) &+ UInt16(src[x3 + c])) &* 64 &+ UInt16(src[x2 + c]) &* 96
                x += 1
            }
            y += 1
        }
    }

    /// Vertical pass, then the colour check.
    private func blurVerticallyAndThreshold() {
        let w = width
        let rowSize = w * 3
        let blurred = blurredRow
        var y = 0
        while y < height {
            let r0 = blurRows + reflect(y - 2, height) * rowSize
            let r1 = blurRows + reflect(y - 1, height) * rowSize
            let r2 = blurRows + y * rowSize
            let r3 = blurRows + reflect(y + 1, height) * rowSize
            let r4 = blurRows + reflect(y + 2, height) * rowSize
            var i = 0
            while i < rowSize {
                let sum = (UInt32(r0[i]) &+ UInt32(r4[i])) &* 16
                    &+ (UInt32(r1[i]) &+ UInt32(r3[i])) &* 64 &+ UInt32(r2[i]) &* 96
                blurred[i] = UInt8((sum &+ 32768) >> 16)
                i += 1
            }
            let out = mask + y * w
            var x = 0
            while x < w {
                out[x] = lineByte(Int32(blurred[x * 3]), Int32(blurred[x * 3 + 1]), Int32(blurred[x * 3 + 2]))
                x += 1
            }
            y += 1
        }
    }

    // Integer RGB to HSV with H 0-179, then the range check; 255 = line.
    @inline(__always)
    private func lineByte(_ r: Int32, _ g: Int32, _ b: Int32) -> UInt8 {
        let shift = LineDetector.hsvShift
        let round = Int32(1) << (shift - 1)
        let v = r > g ? (r > b ? r : b) : (g > b ? g : b)
        let low = r < g ? (r < b ? r : b) : (g < b ? g : b)
        let diff = v - low
        let s = (diff &* saturationDivisor[Int(v)] &+ round) >> shift
        var h: Int32
        if v == r {
            h = g - b
        } else if v == g {
            h = b - r + 2 * diff
        } else {
            h = r - g + 4 * diff
        }
        h = (h &* hueDivisor[Int(diff)] &+ round) >> shift
        if h < 0 { h += Int32(LineDetector.hueCount) }
        return hueInRange[Int(h)] & saturationInRange[Int(s)] & valueInRange[Int(v)]
    }

    /// 3x3 cross erode or dilate of a 0/255 image; outside pixels never change the result.
    private func morph(_ src: UnsafeMutablePointer<UInt8>, _ dst: UnsafeMutablePointer<UInt8>, erode: Bool) {
        let w = width
        memset(edgeRow, erode ? 255 : 0, w)
        var y = 0
        while y < height {
            let up = y > 0 ? UnsafePointer(src + (y - 1) * w) : UnsafePointer(edgeRow)
            let row = UnsafePointer(src + y * w)
            let down = y < height - 1 ? UnsafePointer(src + (y + 1) * w) : UnsafePointer(edgeRow)
            let out = dst + y * w
            var x = 1
            if erode {
                out[0] = row[0] & row[1] & up[0] & down[0]
                while x < w - 1 {
                    out[x] = row[x] & row[x - 1] & row[x + 1] & up[x] & down[x]
                    x += 1
                }
                out[w - 1] = row[w - 1] & row[w - 2] & up[w - 1] & down[w - 1]
            } else {
                out[0] = row[0] | row[1] | up[0] | down[0]
                while x < w - 1 {
                    out[x] = row[x] | row[x - 1] | row[x + 1] | up[x] | down[x]
                    x += 1
                }
                out[w - 1] = row[w - 1] | row[w - 2] | up[w - 1] | down[w - 1]
            }
            y += 1
        }
    }
}
