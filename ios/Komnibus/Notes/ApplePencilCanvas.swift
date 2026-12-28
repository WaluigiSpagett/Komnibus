import SwiftUI
import UIKit

/// Zero-touchSlop Apple Pencil / touch ink canvas with coalesced high-Hz sampling and palm rejection.
public struct ApplePencilCanvasView: UIViewRepresentable {
    @Binding public var strokes: [InkStroke]
    public var inkColorHex: Int64 = 0xFF1E293B
    public var stylusOnly: Bool = false

    public init(strokes: Binding<[InkStroke]>, inkColorHex: Int64 = 0xFF1E293B, stylusOnly: Bool = false) {
        self._strokes = strokes
        self.inkColorHex = inkColorHex
        self.stylusOnly = stylusOnly
    }

    public func makeUIView(context: Context) -> PencilCanvasUIView {
        let view = PencilCanvasUIView()
        view.backgroundColor = .clear
        view.isMultipleTouchEnabled = true
        view.stylusOnly = stylusOnly
        view.inkColorHex = inkColorHex
        view.onStrokeFinished = { stroke in
            strokes.append(stroke)
        }
        return view
    }

    public func updateUIView(_ uiView: PencilCanvasUIView, context: Context) {
        uiView.stylusOnly = stylusOnly
        uiView.inkColorHex = inkColorHex
        uiView.committedStrokes = strokes
        uiView.setNeedsDisplay()
    }
}

public final class PencilCanvasUIView: UIView {
    public var committedStrokes: [InkStroke] = []
    public var stylusOnly: Bool = false
    public var inkColorHex: Int64 = 0xFF1E293B
    public var onStrokeFinished: ((InkStroke) -> Void)?

    private var activePoints: [InkPoint] = []
    private var activeTouch: UITouch?

    public override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent?) {
        // Prioritize Apple Pencil; discard accidental palm stroke if Pencil touches down.
        if let pencil = touches.first(where: { $0.type == .pencil }) {
            activeTouch = pencil
            activePoints = [normalizedPoint(for: pencil)]
            setNeedsDisplay()
            return
        }
        guard !stylusOnly, activeTouch == nil, let touch = touches.first else { return }
        activeTouch = touch
        activePoints = [normalizedPoint(for: touch)]
        setNeedsDisplay()
    }

    public override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard let active = activeTouch, touches.contains(active) else { return }
        let coalesced = event?.coalescedTouches(for: active) ?? [active]
        for t in coalesced {
            InkStrokeGeometry.appendPointIfDistinct(&activePoints, candidate: normalizedPoint(for: t))
        }
        setNeedsDisplay()
    }

    public override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard let active = activeTouch, touches.contains(active) else { return }
        InkStrokeGeometry.appendPointIfDistinct(&activePoints, candidate: normalizedPoint(for: active))
        let finalized = InkStrokeGeometry.finalizeStrokePoints(activePoints)
        if !finalized.isEmpty {
            let stroke = InkStroke(colorHex: inkColorHex, widthNorm: 0.014, points: finalized)
            onStrokeFinished?(stroke)
        }
        activeTouch = nil
        activePoints = []
        setNeedsDisplay()
    }

    public override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent?) {
        if let active = activeTouch, touches.contains(active) {
            activeTouch = nil
            activePoints = []
            setNeedsDisplay()
        }
    }

    public override func draw(_ rect: CGRect) {
        guard let ctx = UIGraphicsGetCurrentContext() else { return }
        for stroke in committedStrokes {
            drawStroke(stroke.points, colorHex: stroke.colorHex, widthNorm: stroke.widthNorm, in: rect, ctx: ctx)
        }
        if !activePoints.isEmpty {
            drawStroke(activePoints, colorHex: inkColorHex, widthNorm: 0.014, in: rect, ctx: ctx)
        }
    }

    private func normalizedPoint(for touch: UITouch) -> InkPoint {
        let loc = touch.location(in: self)
        let nx = Float(loc.x / max(1, bounds.width))
        let ny = Float(loc.y / max(1, bounds.height))
        return InkStrokeGeometry.clampPoint(InkPoint(x: nx, y: ny))
    }

    private func drawStroke(_ points: [InkPoint], colorHex: Int64, widthNorm: Float, in rect: CGRect, ctx: CGContext) {
        guard let first = points.first else { return }
        let color = uiColor(from: colorHex)
        let lineWidth = max(2.0, CGFloat(widthNorm) * min(rect.width, rect.height))
        ctx.setFillColor(color.cgColor)
        ctx.setStrokeColor(color.cgColor)
        ctx.setLineWidth(lineWidth)
        ctx.setLineCap(.round)
        ctx.setLineJoin(.round)

        if InkStrokeGeometry.isDotStroke(points, canvasSize: rect.size) {
            let cx = CGFloat(first.x) * rect.width
            let cy = CGFloat(first.y) * rect.height
            let r = lineWidth * 0.55
            ctx.fillEllipse(in: CGRect(x: cx - r, y: cy - r, width: r * 2, height: r * 2))
            return
        }

        ctx.beginPath()
        ctx.move(to: CGPoint(x: CGFloat(first.x) * rect.width, y: CGFloat(first.y) * rect.height))
        for pt in points.dropFirst() {
            ctx.addLine(to: CGPoint(x: CGFloat(pt.x) * rect.width, y: CGFloat(pt.y) * rect.height))
        }
        ctx.strokePath()
    }

    private func uiColor(from hex: Int64) -> UIColor {
        let r = CGFloat((hex >> 16) & 0xFF) / 255.0
        let g = CGFloat((hex >> 8) & 0xFF) / 255.0
        let b = CGFloat(hex & 0xFF) / 255.0
        return UIColor(red: r, green: g, blue: b, alpha: 1.0)
    }
}

public struct InkStrokesPreview: View {
    public let strokes: [InkStroke]

    public init(strokes: [InkStroke]) {
        self.strokes = strokes
    }

    public var body: some View {
        Canvas { context, size in
            for stroke in strokes {
                guard let first = stroke.points.first else { continue }
                let lineW = max(1.5, CGFloat(stroke.widthNorm) * min(size.width, size.height))
                let color = Color(
                    red: Double((stroke.colorHex >> 16) & 0xFF) / 255.0,
                    green: Double((stroke.colorHex >> 8) & 0xFF) / 255.0,
                    blue: Double(stroke.colorHex & 0xFF) / 255.0
                )
                if InkStrokeGeometry.isDotStroke(stroke.points, canvasSize: size) {
                    let pt = CGPoint(x: CGFloat(first.x) * size.width, y: CGFloat(first.y) * size.height)
                    let r = lineW * 0.55
                    context.fill(Path(ellipseIn: CGRect(x: pt.x - r, y: pt.y - r, width: r * 2, height: r * 2)), with: .color(color))
                } else {
                    var path = Path()
                    path.move(to: CGPoint(x: CGFloat(first.x) * size.width, y: CGFloat(first.y) * size.height))
                    for p in stroke.points.dropFirst() {
                        path.addLine(to: CGPoint(x: CGFloat(p.x) * size.width, y: CGFloat(p.y) * size.height))
                    }
                    context.stroke(path, with: .color(color), style: StrokeStyle(lineWidth: lineW, lineCap: .round, lineJoin: .round))
                }
            }
        }
    }
}
