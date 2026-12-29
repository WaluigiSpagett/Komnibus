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

public final class RemotePageSource: ComicPageSource, @unchecked Sendable {
    private let entryKey: String
    private let pages: [JsPageSourceDto]
    private let session: URLSession
    private let cache: NSCache<NSNumber, NSData>

    public var pageCount: Int { pages.count }

    public init(entryKey: String, pages: [JsPageSourceDto]) {
        self.entryKey = entryKey
        self.pages = pages.sorted { $0.index < $1.index }
        let cfg = URLSessionConfiguration.ephemeral
        cfg.httpCookieStorage = nil
        cfg.httpShouldSetCookies = false
        cfg.urlCache = nil
        cfg.timeoutIntervalForRequest = 20
        cfg.timeoutIntervalForResource = 45
        self.session = URLSession(configuration: cfg)
        let nsCache = NSCache<NSNumber, NSData>()
        nsCache.totalCostLimit = 96 * 1024 * 1024
        self.cache = nsCache
    }

    public func loadPageData(at index: Int) async throws -> Data {
        guard index >= 0 && index < pages.count else { throw URLError(.fileDoesNotExist) }
        let key = NSNumber(value: index)
        if let cached = cache.object(forKey: key) {
            return Data(referencing: cached)
        }
        let page = pages[index]
        guard let url = URL(string: page.imageUrl),
              let scheme = url.scheme?.lowercased(),
              scheme == "http" || scheme == "https" else {
            throw QuickJsError.invalidUrl(page.imageUrl)
        }
        if let host = url.host, QuickJsComicSource.isDisallowedHost(host) {
            throw QuickJsError.ssrfBlocked(host)
        }
        var req = URLRequest(url: url)
        req.httpMethod = "GET"
        var hasUserAgent = false
        for (k, v) in page.headers {
            req.setValue(v, forHTTPHeaderField: k)
            if k.lowercased() == "user-agent" { hasUserAgent = true }
        }
        if !hasUserAgent {
            req.setValue("Komnibus/1.0", forHTTPHeaderField: "User-Agent")
        }
        let (data, resp) = try await session.data(for: req)
        guard let http = resp as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
            throw URLError(.badServerResponse)
        }
        cache.setObject(data as NSData, forKey: key, cost: data.count)
        return data
    }

    public func computeFastFileFingerprint() -> String? {
        "remote_\(entryKey.lowercased())_\(pages.count)"
    }
}
