import UIKit

/// Draws the band, the picture centre, the line found (start to end) and the status.
final class LineOverlayView: UIView {
    private static let pad: CGFloat = 6
    private static let radius: CGFloat = 6
    private static let font = UIFont.systemFont(ofSize: 14)

    private var path: [CGPoint] = []
    private var mapper: PreviewMapper?
    private var imageWidth = 0
    private var imageHeight = 0
    private var status = ""
    private var statusColor = UIColor.gray
    // Place of the last tap; nil without one.
    private var tapMark: CGPoint?
    /// Gets the place of a tap; nil stops listening.
    var onTap: ((CGPoint) -> Void)? {
        didSet { isUserInteractionEnabled = onTap != nil }
    }
    /// Keeps the status clear of the navigation bar and notch.
    var statusInsets = UIEdgeInsets.zero

    override init(frame: CGRect) {
        super.init(frame: frame)
        backgroundColor = .clear
        isOpaque = false
        isUserInteractionEnabled = false
        addGestureRecognizer(UITapGestureRecognizer(target: self, action: #selector(tapped)))
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    /// Call on the main thread; path is in image pixels, empty without a line.
    func update(path: [CGPoint], mapper: PreviewMapper, imageWidth: Int, imageHeight: Int,
                status: String, statusColor: UIColor) {
        self.path = path
        self.mapper = mapper
        self.imageWidth = imageWidth
        self.imageHeight = imageHeight
        self.status = status
        self.statusColor = statusColor
        setNeedsDisplay()
    }

    /// Marks a tapped place; nil removes the mark.
    func showTapMark(_ place: CGPoint?) {
        tapMark = place
        setNeedsDisplay()
    }

    /// Image pixels under a point of this view; nil before the first picture.
    func imagePoint(at place: CGPoint) -> (x: Int, y: Int)? {
        guard let p = mapper?.viewToImage(Float(place.x), Float(place.y)) else { return nil }
        return (Int(p.x.rounded()), Int(p.y.rounded()))
    }

    @objc private func tapped(_ gesture: UITapGestureRecognizer) {
        onTap?(gesture.location(in: self))
    }

    override func draw(_ rect: CGRect) {
        guard let context = UIGraphicsGetCurrentContext() else { return }
        if let mapper = mapper {
            drawBand(context, mapper)
            drawPath(mapper)
        }
        drawStatus()
        drawTapMark()
    }

    private func drawTapMark() {
        guard let place = tapMark else { return }
        // White around yellow shows on any line and floor.
        for (radius, colour) in [(14, UIColor.white), (12, .yellow), (3.5, .yellow)] as [(CGFloat, UIColor)] {
            colour.setStroke()
            let ring = circle(place, radius)
            ring.lineWidth = 3
            ring.stroke()
        }
    }

    private func point(_ mapper: PreviewMapper, _ x: CGFloat, _ y: CGFloat) -> CGPoint {
        let p = mapper.imageToView(Float(x), Float(y))
        return CGPoint(x: CGFloat(p.x), y: CGFloat(p.y))
    }

    private func drawBand(_ context: CGContext, _ mapper: PreviewMapper) {
        let last = CGFloat(imageWidth - 1)
        let a = point(mapper, 0, CGFloat(LineDetector.bandTop(imageHeight)))
        let b = point(mapper, last, CGFloat(LineDetector.bandBottom(imageHeight)))
        let centre = point(mapper, last / 2, 0).x
        context.setLineWidth(1.5)
        context.setStrokeColor(UIColor(white: 1, alpha: 200.0 / 255.0).cgColor)
        context.stroke(CGRect(x: min(a.x, b.x), y: a.y, width: abs(b.x - a.x), height: b.y - a.y))
        context.setStrokeColor(UIColor.yellow.cgColor)
        context.setLineDash(phase: 0, lengths: [8, 6])
        context.move(to: CGPoint(x: centre, y: a.y))
        context.addLine(to: CGPoint(x: centre, y: b.y))
        context.strokePath()
        context.setLineDash(phase: 0, lengths: [])
    }

    // The robot steers by the big dot; small dots are the path, a ring marks its end.
    private func drawPath(_ mapper: PreviewMapper) {
        let points = path.map { point(mapper, $0.x, $0.y) }
        guard let start = points.first, let end = points.last else { return }
        UIColor.green.setFill()
        UIColor.green.setStroke()
        let line = UIBezierPath()
        line.lineWidth = 3
        line.move(to: start)
        for p in points.dropFirst() {
            line.addLine(to: p)
            dot(p, LineOverlayView.radius / 2)
        }
        line.stroke()
        dot(start, LineOverlayView.radius)
        if points.count > 1 {
            let ring = circle(end, LineOverlayView.radius)
            ring.lineWidth = 3
            ring.stroke()
        }
    }

    private func dot(_ center: CGPoint, _ radius: CGFloat) {
        circle(center, radius).fill()
    }

    private func circle(_ center: CGPoint, _ radius: CGFloat) -> UIBezierPath {
        UIBezierPath(ovalIn: CGRect(x: center.x - radius, y: center.y - radius, width: radius * 2, height: radius * 2))
    }

    private func drawStatus() {
        if status.isEmpty { return }
        let pad = LineOverlayView.pad
        let attributes: [NSAttributedString.Key: Any] = [.font: LineOverlayView.font, .foregroundColor: UIColor.white]
        let size = (status as NSString).size(withAttributes: attributes)
        let chip = CGRect(x: statusInsets.left + pad, y: statusInsets.top + pad, width: size.width + 2 * pad, height: size.height + 2 * pad)
        statusColor.setFill()
        UIBezierPath(roundedRect: chip, cornerRadius: pad).fill()
        (status as NSString).draw(at: CGPoint(x: chip.minX + pad, y: chip.minY + pad), withAttributes: attributes)
    }
}
