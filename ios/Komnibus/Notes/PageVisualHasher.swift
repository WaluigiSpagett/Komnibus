import CoreGraphics
import Foundation
import UIKit

public enum VisualAlignmentResult: Equatable, Sendable {
    case noHash
    case matchedExact(hammingDistance: Int)
    case matchedShifted(offset: Int, hammingDistance: Int)
    case unmatched(bestDistance: Int)
}

public enum PageVisualHasher {
    public static let gridW = 9
    public static let gridH = 8
    public static let defaultMaxHammingDistance = 12

    public static func computeFullPageDHashOrNull(image: UIImage) -> Int64? {
        guard let cg = image.cgImage, cg.width > 1, cg.height > 1 else { return nil }
        guard let luma = downsampleToLumaGrid(cgImage: cg) else { return nil }
        if isFlatLuma(luma) { return nil }
        return computeDHashFromLuma(width: gridW, height: gridH, luma: luma)
    }

    public static func computeDHashFromLuma(width: Int, height: Int, luma: [Int]) -> Int64 {
        guard width >= 2, height >= 2, luma.count >= width * height else { return 0 }
        var hash: UInt64 = 0
        var bitIndex = 0
        for gy in 0..<8 {
            let sy = (gy * (height - 1)) / 7
            for gx in 0..<8 {
                let sxLeft = (gx * (width - 1)) / 8
                let sxRight = ((gx + 1) * (width - 1)) / 8
                let left = luma[sy * width + sxLeft]
                let right = luma[sy * width + sxRight]
                if left > right {
                    hash |= (1 &<< bitIndex)
                }
                bitIndex += 1
            }
        }
        return Int64(bitPattern: hash)
    }

    public static func isFlatLuma(_ luma: [Int], minSpread: Int = 8) -> Bool {
        guard let minV = luma.min(), let maxV = luma.max() else { return true }
        return (maxV - minV) < minSpread
    }

    public static func hammingDistance(_ a: Int64, _ b: Int64) -> Int {
        (UInt64(bitPattern: a) ^ UInt64(bitPattern: b)).nonzeroBitCount
    }

    public static func resolveNotePageAlignment(
        note: PageNote,
        currentPageIndex: Int,
        pageHashes: [Int: Int64],
        maxDistance: Int = defaultMaxHammingDistance
    ) -> VisualAlignmentResult {
        guard let expected = note.pageVisualHash else { return .noHash }
        let exactDist = pageHashes[currentPageIndex].map { hammingDistance(expected, $0) }
        if let exactDist, exactDist <= maxDistance {
            return .matchedExact(hammingDistance: exactDist)
        }
        var bestOffset = 0
        var bestDist = exactDist ?? Int.max
        for offset in [-1, 1, -2, 2] {
            guard let candidate = pageHashes[currentPageIndex + offset] else { continue }
            let d = hammingDistance(expected, candidate)
            if d < bestDist {
                bestDist = d
                bestOffset = offset
            }
        }
        if bestOffset != 0 && bestDist <= maxDistance {
            return .matchedShifted(offset: bestOffset, hammingDistance: bestDist)
        }
        if exactDist == nil {
            return .noHash
        }
        return .unmatched(bestDistance: bestDist)
    }

    public static func isNoteTrustedForPage(
        note: PageNote,
        currentPageIndex: Int,
        pageHashes: [Int: Int64],
        myAuthorId: String,
        activeFileFingerprint: String?,
        maxDistance: Int = defaultMaxHammingDistance
    ) -> Bool {
        if let fp = activeFileFingerprint, !fp.isEmpty, note.fileFingerprint == fp {
            return true
        }
        if note.authorId == myAuthorId && ((activeFileFingerprint ?? "").isEmpty || (note.fileFingerprint ?? "").isEmpty) {
            return true
        }
        let alignment = resolveNotePageAlignment(
            note: note,
            currentPageIndex: currentPageIndex,
            pageHashes: pageHashes,
            maxDistance: maxDistance
        )
        switch alignment {
        case .unmatched, .matchedShifted:
            return false
        case .noHash, .matchedExact:
            return true
        }
    }

    private static func downsampleToLumaGrid(cgImage: CGImage) -> [Int]? {
        let colorSpace = CGColorSpaceCreateDeviceRGB()
        var pixels = [UInt8](repeating: 0, count: gridW * gridH * 4)
        guard let ctx = CGContext(
            data: &pixels,
            width: gridW,
            height: gridH,
            bitsPerComponent: 8,
            bytesPerRow: gridW * 4,
            space: colorSpace,
            bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
        ) else {
            return nil
        }
        ctx.interpolationQuality = .high
        ctx.draw(cgImage, in: CGRect(x: 0, y: 0, width: gridW, height: gridH))
        var luma = [Int](repeating: 0, count: gridW * gridH)
        for i in 0..<(gridW * gridH) {
            let r = Int(pixels[i * 4])
            let g = Int(pixels[i * 4 + 1])
            let b = Int(pixels[i * 4 + 2])
            luma[i] = (r * 299 + g * 587 + b * 114) / 1000
        }
        return luma
    }
}
