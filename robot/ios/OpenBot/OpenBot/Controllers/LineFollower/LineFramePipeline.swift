import Accelerate
import CoreVideo
import UIKit

/// Camera picture to line position: scales the frame and finds the line.
final class LineFramePipeline {
    struct Frame {
        /// -1 (left) to 1 (right); NaN without a line.
        let position: Double
        let coverage: Double
        let width: Int
        let height: Int
    }

    // Portrait order; landscape swaps it.
    private static let longSide = 320
    private static let shortSide = 180

    private let lock = NSLock()
    private var pendingRange: HsvRange?
    private var resetRequested = false

    private let detector = LineDetector()
    private var scaled: [UInt8] = []
    private var width = 0
    private var height = 0

    /// Line colour for the next frame; any thread.
    func apply(_ range: HsvRange) {
        lock.lock()
        pendingRange = range
        lock.unlock()
    }

    /// Forgets the line followed so far; any thread.
    func requestReset() {
        lock.lock()
        resetRequested = true
        lock.unlock()
    }

    func process(_ pixelBuffer: CVPixelBuffer) -> Frame? {
        guard scale(pixelBuffer) else { return nil }
        takePending()
        let position = scaled.withUnsafeBufferPointer {
            detector.findLine($0.baseAddress!, width: width, height: height)
        }
        return Frame(position: position, coverage: detector.coverage(), width: width, height: height)
    }

    /// Points along the line of the frame processed last, for the screen.
    func path(of frame: Frame) -> [CGPoint] {
        scaled.withUnsafeBufferPointer {
            detector.findPath($0.baseAddress!, width: frame.width, height: frame.height, position: frame.position)
        }
    }

    // Takes the picture down to the analysis size.
    private func scale(_ source: CVPixelBuffer) -> Bool {
        CVPixelBufferLockBaseAddress(source, .readOnly)
        defer { CVPixelBufferUnlockBaseAddress(source, .readOnly) }
        guard let base = CVPixelBufferGetBaseAddress(source) else { return false }
        let sourceWidth = CVPixelBufferGetWidth(source)
        let sourceHeight = CVPixelBufferGetHeight(source)
        let portrait = sourceHeight > sourceWidth
        let newWidth = portrait ? LineFramePipeline.shortSide : LineFramePipeline.longSide
        let newHeight = portrait ? LineFramePipeline.longSide : LineFramePipeline.shortSide
        if newWidth != width || newHeight != height {
            width = newWidth
            height = newHeight
            detector.reset()
            scaled = [UInt8](repeating: 0, count: width * height * 4)
        }
        var from = vImage_Buffer(data: base, height: vImagePixelCount(sourceHeight), width: vImagePixelCount(sourceWidth),
                                 rowBytes: CVPixelBufferGetBytesPerRow(source))
        let size = (width: vImagePixelCount(width), height: vImagePixelCount(height), rowBytes: width * 4)
        let status = scaled.withUnsafeMutableBytes { bytes -> vImage_Error in
            var to = vImage_Buffer(data: bytes.baseAddress, height: size.height, width: size.width, rowBytes: size.rowBytes)
            // Default resampling: the picture is shrunk about 3x and blurred anyway.
            return vImageScale_ARGB8888(&from, &to, nil, vImage_Flags(kvImageNoFlags))
        }
        return status == kvImageNoError
    }

    private func takePending() {
        lock.lock()
        let range = pendingRange
        pendingRange = nil
        let reset = resetRequested
        resetRequested = false
        lock.unlock()
        if let range = range { detector.setRange(range) }
        if reset { detector.reset() }
    }
}
