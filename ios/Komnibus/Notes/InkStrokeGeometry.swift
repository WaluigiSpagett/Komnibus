import CoreGraphics
import Foundation

public enum InkStrokeGeometry {
    public static let dotMaxNormalizedLength: Float = 0.0045
    public static let dotMaxPixelLength: Float = 2.5
    public static let dotCompatEpsilon: Float = 0.002
    public static let defaultMinNormalizedDelta: Float = 0.0005

    public static func clampPoint(_ pt: InkPoint) -> InkPoint {
        InkPoint(x: min(1, max(0, pt.x)), y: min(1, max(0, pt.y)))
    }

    public static func totalNormalizedLength(_ points: [InkPoint]) -> Float {
        guard points.count >= 2 else { return 0 }
        var total: Float = 0
        for i in 1..<points.count {
            total += hypotf(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y)
        }
        return total
    }

    public static func totalPixelLength(_ points: [InkPoint], canvasSize: CGSize) -> Float {
        guard points.count >= 2 else { return 0 }
        let w = Float(canvasSize.width)
        let h = Float(canvasSize.height)
        var total: Float = 0
        for i in 1..<points.count {
            total += hypotf((points[i].x - points[i - 1].x) * w, (points[i].y - points[i - 1].y) * h)
        }
        return total
    }

    public static func isDotStroke(_ points: [InkPoint], canvasSize: CGSize? = nil) -> Bool {
        if points.isEmpty { return false }
        if points.count == 1 { return true }
        if totalNormalizedLength(points) <= dotMaxNormalizedLength { return true }
        if let canvasSize, totalPixelLength(points, canvasSize: canvasSize) <= dotMaxPixelLength { return true }
        return false
    }

    /// Produces a backward-compatible 2-point dot for taps/sub-pixel strokes so older Android
    /// devices still render them while v1.3.5+ / iOS renders crisp circles.
    public static func finalizeStrokePoints(_ rawPoints: [InkPoint]) -> [InkPoint] {
        guard let firstRaw = rawPoints.first else { return [] }
        let clamped = rawPoints.map(clampPoint)
        if isDotStroke(clamped) {
            let p0 = clampPoint(firstRaw)
            let p1x = p0.x + dotCompatEpsilon <= 1 ? p0.x + dotCompatEpsilon : max(0, p0.x - dotCompatEpsilon)
            return [p0, InkPoint(x: p1x, y: p0.y)]
        }
        var deduped: [InkPoint] = [clamped[0]]
        for pt in clamped.dropFirst() {
            if let last = deduped.last, last != pt {
                deduped.append(pt)
            }
        }
        return deduped
    }

    public static func appendPointIfDistinct(
        _ points: inout [InkPoint],
        candidate: InkPoint,
        minDelta: Float = defaultMinNormalizedDelta
    ) {
        let clamped = clampPoint(candidate)
        if let last = points.last {
            if hypotf(clamped.x - last.x, clamped.y - last.y) < minDelta {
                return
            }
        }
        points.append(clamped)
    }
}
