import UIKit

/// Colour picker: saturation/brightness square above a hue bar.
final class ColorPickerView: UIView {
    private static let barHeight: CGFloat = 28
    private static let barGap: CGFloat = 12
    private static let hues: [UIColor] = [
        UIColor(red: 1, green: 0, blue: 0, alpha: 1), UIColor(red: 1, green: 1, blue: 0, alpha: 1),
        UIColor(red: 0, green: 1, blue: 0, alpha: 1), UIColor(red: 0, green: 1, blue: 1, alpha: 1),
        UIColor(red: 0, green: 0, blue: 1, alpha: 1), UIColor(red: 1, green: 0, blue: 1, alpha: 1),
        UIColor(red: 1, green: 0, blue: 0, alpha: 1)
    ]

    var onColorChanged: ((UIColor) -> Void)?

    private var hue: CGFloat = 60.0 / 360.0
    private var saturation: CGFloat = 1
    private var brightness: CGFloat = 1
    private var draggingBar = false

    // Room for the round handle, so it is never cut at the edges.
    private static let inset: CGFloat = 11

    private var square: CGRect {
        let inset = ColorPickerView.inset
        return CGRect(x: inset, y: inset, width: bounds.width - 2 * inset,
                      height: bounds.height - ColorPickerView.barHeight - ColorPickerView.barGap - inset)
    }

    private var bar: CGRect {
        let inset = ColorPickerView.inset
        return CGRect(x: inset, y: bounds.height - ColorPickerView.barHeight, width: bounds.width - 2 * inset, height: ColorPickerView.barHeight)
    }

    override init(frame: CGRect) {
        super.init(frame: frame)
        backgroundColor = .clear
        isOpaque = false
    }

    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    /// Moves the pickers to this colour without calling the listener.
    func setColor(_ color: UIColor) {
        var h: CGFloat = 0, s: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
        color.getHue(&h, saturation: &s, brightness: &b, alpha: &a)
        // Grey has no hue, so keep the shown one.
        if s > 0 && b > 0 { hue = h }
        saturation = s
        brightness = b
        setNeedsDisplay()
    }

    override func draw(_ rect: CGRect) {
        guard let context = UIGraphicsGetCurrentContext() else { return }
        drawSquare(context)
        drawBar(context)
        drawSquareHandle(context)
        drawBarHandle(context)
    }

    private func drawSquare(_ context: CGContext) {
        let area = square
        let pure = UIColor(hue: hue, saturation: 1, brightness: 1, alpha: 1)
        fill(context, area, [UIColor.white, pure], from: CGPoint(x: area.minX, y: 0), to: CGPoint(x: area.maxX, y: 0))
        fill(context, area, [UIColor(white: 0, alpha: 0), UIColor.black],
             from: CGPoint(x: 0, y: area.minY), to: CGPoint(x: 0, y: area.maxY))
    }

    private func drawBar(_ context: CGContext) {
        let area = bar
        fill(context, area, ColorPickerView.hues, from: CGPoint(x: area.minX, y: 0), to: CGPoint(x: area.maxX, y: 0))
    }

    private func fill(_ context: CGContext, _ area: CGRect, _ colors: [UIColor], from: CGPoint, to: CGPoint) {
        let cgColors = colors.map { $0.cgColor } as CFArray
        guard let gradient = CGGradient(colorsSpace: CGColorSpaceCreateDeviceRGB(), colors: cgColors, locations: nil) else { return }
        context.saveGState()
        context.clip(to: area)
        context.drawLinearGradient(gradient, start: from, end: to, options: [.drawsBeforeStartLocation, .drawsAfterEndLocation])
        context.restoreGState()
    }

    private func drawSquareHandle(_ context: CGContext) {
        let area = square
        let x = area.minX + saturation * area.width
        let y = area.minY + (1 - brightness) * area.height
        context.setLineWidth(2)
        context.setStrokeColor(UIColor.white.cgColor)
        context.strokeEllipse(in: CGRect(x: x - 9, y: y - 9, width: 18, height: 18))
        context.setStrokeColor(UIColor.darkGray.cgColor)
        context.strokeEllipse(in: CGRect(x: x - 11, y: y - 11, width: 22, height: 22))
    }

    private func drawBarHandle(_ context: CGContext) {
        let area = bar
        let x = area.minX + hue * area.width
        context.setFillColor(UIColor.darkGray.cgColor)
        context.fill(CGRect(x: x - 5, y: area.minY, width: 10, height: area.height))
        context.setFillColor(UIColor.white.cgColor)
        context.fill(CGRect(x: x - 3, y: area.minY, width: 6, height: area.height))
    }

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard let point = touches.first?.location(in: self) else { return }
        draggingBar = point.y >= square.maxY + 6
        pick(point)
    }

    override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard let point = touches.first?.location(in: self) else { return }
        pick(point)
    }

    private func pick(_ point: CGPoint) {
        if draggingBar {
            hue = min(1, max(0, (point.x - bar.minX) / bar.width)) * 0.9999
        } else {
            let area = square
            saturation = min(1, max(0, (point.x - area.minX) / area.width))
            brightness = 1 - min(1, max(0, (point.y - area.minY) / area.height))
        }
        setNeedsDisplay()
        onColorChanged?(UIColor(hue: hue, saturation: saturation, brightness: brightness, alpha: 1))
    }
}
