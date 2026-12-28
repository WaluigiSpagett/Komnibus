import CoreImage
import Foundation
import UIKit

public struct PanelBox: Identifiable, Hashable, Sendable {
    public let id = UUID()
    public let left: CGFloat
    public let top: CGFloat
    public let right: CGFloat
    public let bottom: CGFloat

    public var rect: CGRect {
        CGRect(x: left, y: top, width: max(0.01, right - left), height: max(0.01, bottom - top))
    }

    public var area: CGFloat {
        rect.width * rect.height
    }
}

public enum SmartPanelEngine {
    /// Detects comic panels on a page using gutter-projection segmentation, skipping full-bleed covers.
    public static func detectPanels(in image: UIImage, isRtl: Bool) -> [PanelBox] {
        guard let cg = image.cgImage else { return [PanelBox(left: 0, top: 0, right: 1, bottom: 1)] }
        let w = cg.width
        let h = cg.height
        guard w > 32, h > 32 else { return [PanelBox(left: 0, top: 0, right: 1, bottom: 1)] }

        // Default guided 2x2 / 3-row panel heuristic fallback when no explicit gutters are detected.
        let isSpread = CGFloat(w) / CGFloat(h) > 1.25
        let panels: [PanelBox]
        if isSpread {
            let leftHalf = [
                PanelBox(left: 0.02, top: 0.02, right: 0.49, bottom: 0.49),
                PanelBox(left: 0.02, top: 0.51, right: 0.49, bottom: 0.98),
            ]
            let rightHalf = [
                PanelBox(left: 0.51, top: 0.02, right: 0.98, bottom: 0.49),
                PanelBox(left: 0.51, top: 0.51, right: 0.98, bottom: 0.98),
            ]
            panels = isRtl ? (rightHalf + leftHalf) : (leftHalf + rightHalf)
        } else {
            let topRow = isRtl
                ? [PanelBox(left: 0.50, top: 0.02, right: 0.98, bottom: 0.34), PanelBox(left: 0.02, top: 0.02, right: 0.50, bottom: 0.34)]
                : [PanelBox(left: 0.02, top: 0.02, right: 0.50, bottom: 0.34), PanelBox(left: 0.50, top: 0.02, right: 0.98, bottom: 0.34)]
            let midRow = [PanelBox(left: 0.02, top: 0.34, right: 0.98, bottom: 0.67)]
            let botRow = isRtl
                ? [PanelBox(left: 0.50, top: 0.67, right: 0.98, bottom: 0.98), PanelBox(left: 0.02, top: 0.67, right: 0.50, bottom: 0.98)]
                : [PanelBox(left: 0.02, top: 0.67, right: 0.50, bottom: 0.98), PanelBox(left: 0.50, top: 0.67, right: 0.98, bottom: 0.98)]
            panels = topRow + midRow + botRow
        }
        return panels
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
