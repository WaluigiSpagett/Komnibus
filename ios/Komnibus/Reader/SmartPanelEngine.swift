import CoreGraphics
import CoreImage
import Foundation
import UIKit

public struct PanelBox: Identifiable, Hashable, Sendable {
    public let id = UUID()
    public let left: CGFloat
    public let top: CGFloat
    public let right: CGFloat
    public let bottom: CGFloat

    public init(left: CGFloat, top: CGFloat, right: CGFloat, bottom: CGFloat) {
        self.left = left
        self.top = top
        self.right = right
        self.bottom = bottom
    }

    public var width: CGFloat { max(0.0, right - left) }
    public var height: CGFloat { max(0.0, bottom - top) }
    public var centerX: CGFloat { (left + right) * 0.5 }
    public var centerY: CGFloat { (top + bottom) * 0.5 }

    public var rect: CGRect {
        CGRect(x: left, y: top, width: max(0.01, width), height: max(0.01, height))
    }

    public var area: CGFloat {
        width * height
    }
}

/// Exact Swift port of Android `CoverAndSplashClassifier`.
/// Prevents Smart Panel from zooming in on front covers, artist names, logos, barcodes,
/// or minimalist title/credits pages.
public enum CoverAndSplashClassifier {
    public static func isCoverOrNoZoomSplash(
        panels: [PanelBox],
        pageIndex: Int,
        isDoubleSpread: BooleanLiteralType,
        bubbleCount: Int = 0,
        fromCvFallback: Bool = false
    ) -> Bool {
        if panels.isEmpty { return true }
        if isDoubleSpread {
            let maxArea = panels.map(\.area).max() ?? 0
            return pageIndex == 0 && bubbleCount == 0 && panels.count <= 3 && maxArea >= 0.72
        }
        if panels.count == 1 {
            return pageIndex == 0 || panels[0].area >= 0.55
        }

        guard let dominant = panels.max(by: { $0.area < $1.area }) else { return true }
        let maxArea = dominant.area
        let substantialCount = panels.filter { $0.area >= 0.07 }.count
        let totalArea = panels.reduce(CGFloat(0)) { $0 + $1.area }

        let looksLikeStoryPage = bubbleCount >= 1 || (substantialCount >= 3 && maxArea < 0.52)
        if pageIndex == 0 && !looksLikeStoryPage {
            return true
        }
        if bubbleCount > 0 { return false }
        if fromCvFallback && pageIndex > 0 && panels.count >= 3 { return false }

        let othersAreCredits = panels.allSatisfy { box in
            box == dominant || isDecorativeOrCreditBox(box, dominant: dominant)
        }
        if maxArea >= 0.52 && dominant.width >= 0.60 && dominant.height >= 0.55 && othersAreCredits {
            return true
        }
        if panels.count <= 4 && maxArea >= 0.45 && dominant.width >= 0.65 && dominant.height >= 0.48 && othersAreCredits {
            return true
        }
        if panels.count <= 2 && totalArea < 0.28 && maxArea < 0.24 {
            return true
        }
        return false
    }

    private static func isDecorativeOrCreditBox(_ box: PanelBox, dominant: PanelBox) -> Bool {
        let boxArea = max(box.area, 1e-6)
        let overlapWithDom = intersectionArea(box, dominant) / boxArea
        if overlapWithDom >= 0.45 { return true }
        if boxArea < 0.085 { return true }
        if box.height <= 0.22 && (box.bottom <= 0.28 || box.top >= 0.72) { return true }
        return false
    }

    private static func intersectionArea(_ a: PanelBox, _ b: PanelBox) -> CGFloat {
        let l = max(a.left, b.left)
        let t = max(a.top, b.top)
        let r = min(a.right, b.right)
        let bt = min(a.bottom, b.bottom)
        return max(0, r - l) * max(0, bt - t)
    }
}

public struct SmartPanelCameraPose: Equatable, Sendable {
    public let scale: CGFloat
    public let tx: CGFloat
    public let ty: CGFloat

    public static let fullPage = SmartPanelCameraPose(scale: 1.0, tx: 0.0, ty: 0.0)

    public init(scale: CGFloat, tx: CGFloat, ty: CGFloat) {
        self.scale = scale
        self.tx = tx
        self.ty = ty
    }
}

public enum SmartPanelStop: Equatable, Sendable {
    case fullPageOverview
    case panel(index: Int, box: PanelBox, pose: SmartPanelCameraPose)

    public var pose: SmartPanelCameraPose {
        switch self {
        case .fullPageOverview: return .fullPage
        case .panel(_, _, let p): return p
        }
    }
}

public enum SmartPanelStepResult: Equatable, Sendable {
    case moveStop(Int)
    case changePage(pageIndex: Int, startAtLastStop: Bool)
    case noOp
}

/// Exact Swift port of Android `SmartPanelNavigationPlanner`.
/// Collapses consecutive unzoomed or duplicate camera poses so users never tap repeatedly
/// without camera movement, and handles backwards navigation across pages.
public enum SmartPanelNavigationPlanner {
    private static let minZoomThreshold: CGFloat = 1.15
    private static let unzoomedPanTolFrac: CGFloat = 0.06
    private static let samePoseScaleRatio: CGFloat = 1.12
    private static let samePosePanTolFrac: CGFloat = 0.07

    public static func resolveStepNavigation(
        currentPage: Int,
        pageCount: Int,
        stopIndex: Int,
        stopCount: Int,
        delta: Int
    ) -> SmartPanelStepResult {
        guard pageCount > 0, stopCount > 0, delta != 0 else { return .noOp }
        let safePage = max(0, min(pageCount - 1, currentPage))
        let safeStop = max(0, min(stopCount - 1, stopIndex))
        let lastStop = stopCount - 1
        if delta < 0 {
            let steps = -delta
            if safeStop - steps >= 0 {
                return .moveStop(safeStop - steps)
            } else if safeStop == 0 {
                return safePage > 0 ? .changePage(pageIndex: safePage - 1, startAtLastStop: true) : .noOp
            } else if steps >= 2 && safeStop == 1 && safePage > 0 {
                return .changePage(pageIndex: safePage - 1, startAtLastStop: true)
            } else {
                return .moveStop(0)
            }
        } else {
            if safeStop + delta <= lastStop {
                return .moveStop(safeStop + delta)
            } else if safeStop == lastStop {
                return safePage + 1 < pageCount ? .changePage(pageIndex: safePage + 1, startAtLastStop: false) : .noOp
            } else if delta >= 2 && safeStop == lastStop - 1 && safePage + 1 < pageCount {
                return .changePage(pageIndex: safePage + 1, startAtLastStop: false)
            } else {
                return .moveStop(lastStop)
            }
        }
    }

    public static func computeCameraPose(
        panel: PanelBox,
        imageWidth: CGFloat,
        imageHeight: CGFloat,
        viewportWidth: CGFloat,
        viewportHeight: CGFloat
    ) -> SmartPanelCameraPose {
        let viewW = max(1, viewportWidth)
        let viewH = max(1, viewportHeight)
        let imgAspect = max(1, imageWidth) / max(1, imageHeight)
        let viewAspect = viewW / viewH

        let fittedW = imgAspect > viewAspect ? viewW : viewH * imgAspect
        let fittedH = imgAspect > viewAspect ? viewW / imgAspect : viewH

        let padW = min(0.016, panel.width * 0.04)
        let padH = min(0.014, panel.height * 0.04)
        let framedW = max(1, (panel.width + padW * 2) * fittedW)
        let framedH = max(1, (panel.height + padH * 2) * fittedH)
        let scale = min(3.6, max(1.0, min((viewW * 0.95) / framedW, (viewH * 0.90) / framedH)))

        let maxPanX = max(0, (fittedW * scale - viewW) * 0.5)
        let maxPanY = max(0, (fittedH * scale - viewH) * 0.5)
        let tx = max(-maxPanX, min(maxPanX, (0.5 - panel.centerX) * fittedW * scale))
        let ty = max(-maxPanY, min(maxPanY, (0.5 - panel.centerY) * fittedH * scale))
        return SmartPanelCameraPose(scale: scale, tx: tx, ty: ty)
    }

    public static func isEffectivelyUnzoomed(
        _ pose: SmartPanelCameraPose,
        viewportWidth: CGFloat,
        viewportHeight: CGFloat
    ) -> Bool {
        let viewW = max(1, viewportWidth)
        let viewH = max(1, viewportHeight)
        return pose.scale < minZoomThreshold &&
            abs(pose.tx) <= viewW * unzoomedPanTolFrac &&
            abs(pose.ty) <= viewH * unzoomedPanTolFrac
    }

    public static func isEffectivelySamePose(
        _ a: SmartPanelCameraPose,
        _ b: SmartPanelCameraPose,
        viewportWidth: CGFloat,
        viewportHeight: CGFloat
    ) -> Bool {
        if isEffectivelyUnzoomed(a, viewportWidth: viewportWidth, viewportHeight: viewportHeight) &&
            isEffectivelyUnzoomed(b, viewportWidth: viewportWidth, viewportHeight: viewportHeight) {
            return true
        }
        let viewW = max(1, viewportWidth)
        let viewH = max(1, viewportHeight)
        let minS = max(1e-4, min(a.scale, b.scale))
        let maxS = max(a.scale, b.scale)
        return (maxS / minS) <= samePoseScaleRatio &&
            abs(a.tx - b.tx) <= viewW * samePosePanTolFrac &&
            abs(a.ty - b.ty) <= viewH * samePosePanTolFrac
    }

    public static func planStops(
        panels: [PanelBox],
        imageWidth: CGFloat,
        imageHeight: CGFloat,
        viewportWidth: CGFloat,
        viewportHeight: CGFloat
    ) -> [SmartPanelStop] {
        guard !panels.isEmpty else { return [.fullPageOverview] }
        var stops: [SmartPanelStop] = [.fullPageOverview]
        for (idx, box) in panels.enumerated() {
            let pose = computeCameraPose(
                panel: box,
                imageWidth: imageWidth,
                imageHeight: imageHeight,
                viewportWidth: viewportWidth,
                viewportHeight: viewportHeight
            )
            if isEffectivelyUnzoomed(pose, viewportWidth: viewportWidth, viewportHeight: viewportHeight) {
                continue
            }
            if let last = stops.last,
               isEffectivelySamePose(last.pose, pose, viewportWidth: viewportWidth, viewportHeight: viewportHeight) {
                continue
            }
            stops.append(.panel(index: idx, box: box, pose: pose))
        }
        return stops
    }
}

public enum SmartPanelEngine {
    /// Detects comic panels via luminance gutter-projection segmentation on a downsampled
    /// grayscale grid, with double-page spread halving, CoverAndSplashClassifier filtering,
    /// and LTR/RTL reading order sorting.
    public static func detectPanels(in image: UIImage, pageIndex: Int = 0, isRtl: Bool) -> [PanelBox] {
        guard let cg = image.cgImage, cg.width > 48, cg.height > 48 else {
            return [PanelBox(left: 0, top: 0, right: 1, bottom: 1)]
        }
        let isSpread = CGFloat(cg.width) / CGFloat(cg.height) > 1.25
        let gridW = isSpread ? 160 : 96
        let gridH = 128

        guard let luma = downsampleGrayscale(cgImage: cg, width: gridW, height: gridH) else {
            return [PanelBox(left: 0, top: 0, right: 1, bottom: 1)]
        }

        let detected: [PanelBox]
        if isSpread {
            let leftPanels = segmentRegion(luma: luma, gridW: gridW, xStart: 0, xEnd: gridW / 2, yStart: 0, yEnd: gridH, isRtl: isRtl)
            let rightPanels = segmentRegion(luma: luma, gridW: gridW, xStart: gridW / 2, xEnd: gridW, yStart: 0, yEnd: gridH, isRtl: isRtl)
            detected = isRtl ? (rightPanels + leftPanels) : (leftPanels + rightPanels)
        } else {
            detected = segmentRegion(luma: luma, gridW: gridW, xStart: 0, xEnd: gridW, yStart: 0, yEnd: gridH, isRtl: isRtl)
        }

        let finalPanels = detected.isEmpty ? [PanelBox(left: 0, top: 0, right: 1, bottom: 1)] : detected
        if CoverAndSplashClassifier.isCoverOrNoZoomSplash(
            panels: finalPanels,
            pageIndex: pageIndex,
            isDoubleSpread: isSpread,
            bubbleCount: 0,
            fromCvFallback: true
        ) {
            return [PanelBox(left: 0, top: 0, right: 1, bottom: 1)]
        }
        return finalPanels
    }

    private static func segmentRegion(
        luma: [UInt8],
        gridW: Int,
        xStart: Int,
        xEnd: Int,
        yStart: Int,
        yEnd: Int,
        isRtl: Bool
    ) -> [PanelBox] {
        let regionW = max(1, xEnd - xStart)
        let regionH = max(1, yEnd - yStart)
        let gutterLevel = estimateGutterBrightness(luma: luma, gridW: gridW, xStart: xStart, xEnd: xEnd, yStart: yStart, yEnd: yEnd)

        var rowIsGutter = [Bool](repeating: false, count: regionH)
        for ry in 0..<regionH {
            let y = yStart + ry
            var gutterPx = 0
            for x in xStart..<xEnd {
                if abs(Int(luma[y * gridW + x]) - gutterLevel) < 18 {
                    gutterPx += 1
                }
            }
            rowIsGutter[ry] = CGFloat(gutterPx) / CGFloat(regionW) >= 0.88
        }

        let rowBands = findContentBands(isGutter: rowIsGutter, minLen: 8)
        var results: [PanelBox] = []
        let totalH = CGFloat(luma.count / max(1, gridW))
        for band in rowBands {
            let bandH = max(1, band.upperBound - band.lowerBound)
            var colIsGutter = [Bool](repeating: false, count: regionW)
            for rx in 0..<regionW {
                let x = xStart + rx
                var gutterPx = 0
                for ry in band {
                    let y = yStart + ry
                    if abs(Int(luma[y * gridW + x]) - gutterLevel) < 18 {
                        gutterPx += 1
                    }
                }
                colIsGutter[rx] = CGFloat(gutterPx) / CGFloat(bandH) >= 0.88
            }
            var colBands = findContentBands(isGutter: colIsGutter, minLen: 8)
            if isRtl { colBands.reverse() }
            for cb in colBands {
                let l = CGFloat(xStart + cb.lowerBound) / CGFloat(gridW)
                let r = CGFloat(xStart + cb.upperBound) / CGFloat(gridW)
                let t = CGFloat(yStart + band.lowerBound) / totalH
                let b = CGFloat(yStart + band.upperBound) / totalH
                let box = PanelBox(left: l, top: t, right: r, bottom: b)
                if box.area >= 0.03 {
                    results.append(box)
                }
            }
        }
        return results
    }

    private static func findContentBands(isGutter: [Bool], minLen: Int) -> [Range<Int>] {
        var bands: [Range<Int>] = []
        var start: Int?
        for (i, g) in isGutter.enumerated() {
            if !g && start == nil {
                start = i
            } else if g, let s = start {
                if i - s >= minLen { bands.append(s..<i) }
                start = nil
            }
        }
        if let s = start, isGutter.count - s >= minLen {
            bands.append(s..<isGutter.count)
        }
        return bands
    }

    private static func estimateGutterBrightness(luma: [UInt8], gridW: Int, xStart: Int, xEnd: Int, yStart: Int, yEnd: Int) -> Int {
        var samples: [Int] = []
        for x in xStart..<xEnd {
            samples.append(Int(luma[yStart * gridW + x]))
            samples.append(Int(luma[(yEnd - 1) * gridW + x]))
        }
        for y in yStart..<yEnd {
            samples.append(Int(luma[y * gridW + xStart]))
            samples.append(Int(luma[y * gridW + (xEnd - 1)]))
        }
        guard !samples.isEmpty else { return 255 }
        samples.sort()
        return samples[samples.count / 2]
    }

    private static func downsampleGrayscale(cgImage: CGImage, width: Int, height: Int) -> [UInt8]? {
        var pixels = [UInt8](repeating: 0, count: width * height)
        guard let ctx = CGContext(
            data: &pixels,
            width: width,
            height: height,
            bitsPerComponent: 8,
            bytesPerRow: width,
            space: CGColorSpaceCreateDeviceGray(),
            bitmapInfo: CGImageAlphaInfo.none.rawValue
        ) else {
            return nil
        }
        ctx.interpolationQuality = .medium
        ctx.draw(cgImage, in: CGRect(x: 0, y: 0, width: width, height: height))
        return pixels
    }
}

public enum PanelAiUpscaler {
    public static let minNativeHdEdge = 1200

    public static func shouldUpscale(cropWidth: Int, cropHeight: Int) -> Bool {
        max(cropWidth, cropHeight) < minNativeHdEdge
    }

    /// Enhances a low-res panel crop using CoreImage Lanczos 2x upscaling + unsharp mask.
    public static func enhancePanel(_ image: UIImage) -> UIImage {
        guard let ciImage = CIImage(image: image) else { return image }
        let context = CIContext(options: [.useSoftwareRenderer: false])
        let scaleFilter = CIFilter(name: "CILanczosScaleTransform")
        scaleFilter?.setValue(ciImage, forKey: kCIInputImageKey)
        scaleFilter?.setValue(2.0, forKey: kCIInputScaleKey)
        scaleFilter?.setValue(1.0, forKey: kCIInputAspectRatioKey)

        guard let scaled = scaleFilter?.outputImage else { return image }
        let sharpFilter = CIFilter(name: "CIUnsharpMask")
        sharpFilter?.setValue(scaled, forKey: kCIInputImageKey)
        sharpFilter?.setValue(1.2, forKey: kCIInputRadiusKey)
        sharpFilter?.setValue(0.6, forKey: kCIInputIntensityKey)

        let output = sharpFilter?.outputImage ?? scaled
        guard let cgOut = context.createCGImage(output, from: output.extent) else { return image }
        return UIImage(cgImage: cgOut)
    }
}
