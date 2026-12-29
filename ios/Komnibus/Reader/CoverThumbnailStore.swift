import Foundation
import ImageIO
import SwiftUI
import UIKit

/// Extracts and caches page-1 JPEG cover thumbnails under Application Support/Komnibus/covers/.
public actor CoverThumbnailStore {
    public static let shared = CoverThumbnailStore()

    private let coversDir: URL
    private var memoryCache: [String: UIImage] = [:]

    public init() {
        let base = (try? FileManager.default.url(
            for: .applicationSupportDirectory,
            in: .userDomainMask,
            appropriateFor: nil,
            create: true
        )) ?? FileManager.default.temporaryDirectory
        self.coversDir = base.appendingPathComponent("Komnibus/covers", isDirectory: true)
        try? FileManager.default.createDirectory(at: coversDir, withIntermediateDirectories: true)
    }

    public func thumbnail(for work: Work) async -> UIImage? {
        if let cached = memoryCache[work.id] { return cached }
        let fileUrl = coversDir.appendingPathComponent("\(work.id).jpg")
        if let data = try? Data(contentsOf: fileUrl), let img = UIImage(data: data) {
            memoryCache[work.id] = img
            return img
        }
        guard let bookmark = work.localBookmarkData else { return nil }
        var isStale = false
        guard let url = try? URL(
            resolvingBookmarkData: bookmark,
            options: [],
            relativeTo: nil,
            bookmarkDataIsStale: &isStale
        ) else {
            return nil
        }
        let accessed = url.startAccessingSecurityScopedResource()
        defer { if accessed { url.stopAccessingSecurityScopedResource() } }
        guard let source = try? LocalArchivePageSource(url: url),
              source.pageCount > 0,
              let pageData = try? await source.loadPageData(at: 0),
              let cgSource = CGImageSourceCreateWithData(pageData as CFData, nil) else {
            return nil
        }
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: 520,
        ]
        guard let cgThumb = CGImageSourceCreateThumbnailAtIndex(cgSource, 0, options as CFDictionary) else {
            return nil
        }
        let uiThumb = UIImage(cgImage: cgThumb)
        if let jpeg = uiThumb.jpegData(compressionQuality: 0.82) {
            try? jpeg.write(to: fileUrl, options: .atomic)
        }
        memoryCache[work.id] = uiThumb
        return uiThumb
    }
}

public struct WorkCoverImage: View {
    public let work: Work
    public let palette: KomnibusPaletteSpec
    @State private var image: UIImage?

    public init(work: Work, palette: KomnibusPaletteSpec) {
        self.work = work
        self.palette = palette
    }

    public var body: some View {
        ZStack {
            palette.elevated
            if let image {
                Image(uiImage: image)
                    .resizable()
                    .scaledToFill()
            } else if let coverUrl = work.coverUrl, let url = URL(string: coverUrl) {
                AsyncImage(url: url) { phase in
                    switch phase {
                    case .success(let img):
                        img.resizable().scaledToFill()
                    default:
                        placeholder
                    }
                }
            } else {
                placeholder
            }
        }
        .clipped()
        .task(id: work.id) {
            image = await CoverThumbnailStore.shared.thumbnail(for: work)
        }
    }

    private var placeholder: some View {
        Image(systemName: "book.closed.fill")
            .font(.largeTitle)
            .foregroundStyle(palette.primary)
    }
}
