import CoreGraphics
import Foundation
import ImageIO
import UIKit

public struct DecodedPage: @unchecked Sendable {
    public let pageIndex: Int
    public let image: UIImage
    public let rawWidth: Int
    public let rawHeight: Int
}

public actor PageBitmapPipeline {
    public static let maxEdgePx: Int = 3840

    private let source: ComicPageSource
    private var cache: [Int: DecodedPage] = [:]
    private var rawBytesCache: [Int: Data] = [:]
    private let maxCachedPages = 8

    public init(source: ComicPageSource) {
        self.source = source
    }

    public func loadPage(at index: Int) async -> DecodedPage? {
        if let cached = cache[index] { return cached }
        guard let data = try? await source.loadPageData(at: index) else { return nil }
        rawBytesCache[index] = data
        if rawBytesCache.count > maxCachedPages {
            if let oldest = rawBytesCache.keys.first(where: { $0 != index }) {
                rawBytesCache.removeValue(forKey: oldest)
            }
        }
        guard let cgSource = CGImageSourceCreateWithData(data as CFData, nil) else { return nil }
        let props = CGImageSourceCopyPropertiesAtIndex(cgSource, 0, nil) as? [CFString: Any]
        let rawW = props?[kCGImagePropertyPixelWidth] as? Int ?? 0
        let rawH = props?[kCGImagePropertyPixelHeight] as? Int ?? 0

        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: Self.maxEdgePx,
            kCGImageSourceShouldCacheImmediately: true,
        ]
        guard let cgImage = CGImageSourceCreateThumbnailAtIndex(cgSource, 0, options as CFDictionary) else {
            return nil
        }
        let decoded = DecodedPage(
            pageIndex: index,
            image: UIImage(cgImage: cgImage),
            rawWidth: rawW > 0 ? rawW : cgImage.width,
            rawHeight: rawH > 0 ? rawH : cgImage.height
        )
        cache[index] = decoded
        if cache.count > maxCachedPages {
            if let oldest = cache.keys.first(where: { $0 != index }) {
                cache.removeValue(forKey: oldest)
            }
        }
        return decoded
    }

    /// Decodes a zoomed panel region at 1:1 native resolution when the source image exceeds 3840px.
    public func loadNativeRegion(
        pageIndex: Int,
        normalizedRect: CGRect
    ) async -> UIImage? {
        guard let data = rawBytesCache[pageIndex],
              let cgSource = CGImageSourceCreateWithData(data as CFData, nil),
              let fullCg = CGImageSourceCreateImageAtIndex(cgSource, 0, nil) else {
            return nil
        }
        guard max(fullCg.width, fullCg.height) > Self.maxEdgePx else { return nil }
        let cropRect = CGRect(
            x: normalizedRect.origin.x * CGFloat(fullCg.width),
            y: normalizedRect.origin.y * CGFloat(fullCg.height),
            width: normalizedRect.size.width * CGFloat(fullCg.width),
            height: normalizedRect.size.height * CGFloat(fullCg.height)
        ).integral
        guard let cropped = fullCg.cropping(to: cropRect) else { return nil }
        return UIImage(cgImage: cropped)
    }
}
