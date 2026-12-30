import Foundation

/// Maps image pixels onto the preview, which fits or fills (crops) the picture.
final class PreviewMapper {
    private(set) var scale: Float
    private let offsetX: Float
    private let offsetY: Float
    private let imageWidth: Int
    private let mirrored: Bool

    init(viewWidth: Int, viewHeight: Int, imageWidth: Int, imageHeight: Int, fitStart: Bool, mirrored: Bool, fill: Bool = false) {
        self.imageWidth = imageWidth
        self.mirrored = mirrored
        let scaleX = Float(viewWidth) / Float(imageWidth)
        let scaleY = Float(viewHeight) / Float(imageHeight)
        scale = fill ? Swift.max(scaleX, scaleY) : Swift.min(scaleX, scaleY)
        let shownWidth = Float(imageWidth) * scale
        let shownHeight = Float(imageHeight) * scale
        let atStart = fitStart && !fill
        offsetX = atStart ? 0 : (Float(viewWidth) - shownWidth) / 2
        offsetY = atStart ? 0 : (Float(viewHeight) - shownHeight) / 2
    }

    /// Returns the point on the preview for image pixels.
    func imageToView(_ imageX: Float, _ imageY: Float) -> (x: Float, y: Float) {
        let x = mirrored ? Float(imageWidth - 1) - imageX : imageX
        return (x * scale + offsetX, imageY * scale + offsetY)
    }

    /// Returns the image pixels for a point on the preview; may be outside the image.
    func viewToImage(_ viewX: Float, _ viewY: Float) -> (x: Float, y: Float) {
        let x = (viewX - offsetX) / scale
        return (mirrored ? Float(imageWidth - 1) - x : x, (viewY - offsetY) / scale)
    }
}
