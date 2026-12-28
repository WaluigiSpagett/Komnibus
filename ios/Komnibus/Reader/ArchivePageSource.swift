import Foundation
import PDFKit
import UIKit
import ZIPFoundation

public protocol ComicPageSource: Sendable {
    var pageCount: Int { get }
    func loadPageData(at index: Int) async throws -> Data
    func computeFastFileFingerprint() -> String?
}

public final class LocalArchivePageSource: ComicPageSource, @unchecked Sendable {
    private enum Backing {
        case cbz(url: URL, entries: [String])
        case pdf(url: URL, count: Int)
        case folder(urls: [URL])
    }

    private let backing: Backing
    private let sourceUrl: URL

    public var pageCount: Int {
        switch backing {
        case .cbz(_, let entries): return entries.count
        case .pdf(_, let count): return count
        case .folder(let urls): return urls.count
        }
    }

    public init(url: URL) throws {
        self.sourceUrl = url
        let ext = url.pathExtension.lowercased()
        var isDir: ObjCBool = false
        if FileManager.default.fileExists(atPath: url.path, isDirectory: &isDir), isDir.boolValue {
            let contents = try FileManager.default.contentsOfDirectory(at: url, includingPropertiesForKeys: nil)
                .filter { Self.isImageExtension($0.pathExtension) }
                .sorted { $0.lastPathComponent.localizedStandardCompare($1.lastPathComponent) == .orderedAscending }
            self.backing = .folder(urls: contents)
        } else if ext == "pdf" {
            guard let doc = PDFDocument(url: url) else {
                throw NSError(domain: "Komnibus", code: 1, userInfo: [NSLocalizedDescriptionKey: "Unable to open PDF."])
            }
            self.backing = .pdf(url: url, count: doc.pageCount)
        } else {
            let archive = try Archive(url: url, accessMode: .read)
            let imageEntries = archive
                .filter { $0.type == .file && !($0.path.contains("__MACOSX")) && Self.isImageExtension(URL(fileURLWithPath: $0.path).pathExtension) }
                .map { $0.path }
                .sorted { $0.localizedStandardCompare($1) == .orderedAscending }
            self.backing = .cbz(url: url, entries: imageEntries)
        }
    }

    public func loadPageData(at index: Int) async throws -> Data {
        switch backing {
        case .cbz(let url, let entries):
            guard index >= 0 && index < entries.count else { throw URLError(.fileDoesNotExist) }
            let targetPath = entries[index]
            let archive = try Archive(url: url, accessMode: .read)
            guard let entry = archive[targetPath] else { throw URLError(.fileDoesNotExist) }
            var data = Data()
            _ = try archive.extract(entry) { chunk in
                data.append(chunk)
            }
            return data

        case .pdf(let url, let count):
            guard index >= 0 && index < count,
                  let doc = PDFDocument(url: url),
                  let page = doc.page(at: index) else {
                throw URLError(.fileDoesNotExist)
            }
            let bounds = page.bounds(for: .mediaBox)
            let scale: CGFloat = min(2.5, 3840.0 / max(bounds.width, bounds.height, 1))
            let size = CGSize(width: bounds.width * scale, height: bounds.height * scale)
            let renderer = UIGraphicsImageRenderer(size: size)
            let image = renderer.image { ctx in
                UIColor.white.setFill()
                ctx.fill(CGRect(origin: .zero, size: size))
                ctx.cgContext.translateBy(x: 0, y: size.height)
                ctx.cgContext.scaleBy(x: scale, y: -scale)
                page.draw(with: .mediaBox, to: ctx.cgContext)
            }
            return image.jpegData(compressionQuality: 0.92) ?? Data()

        case .folder(let urls):
            guard index >= 0 && index < urls.count else { throw URLError(.fileDoesNotExist) }
            return try Data(contentsOf: urls[index])
        }
    }

    public func computeFastFileFingerprint() -> String? {
        guard let attrs = try? FileManager.default.attributesOfItem(atPath: sourceUrl.path),
              let size = attrs[.size] as? NSNumber else {
            return nil
        }
        return "\(sourceUrl.lastPathComponent.lowercased())_\(size.int64Value)"
    }

    private static func isImageExtension(_ ext: String) -> Bool {
        ["jpg", "jpeg", "png", "webp", "gif", "heic", "avif", "bmp"].contains(ext.lowercased())
    }
}
