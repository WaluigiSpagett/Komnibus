import Foundation

public struct LivePullRelease: Identifiable, Hashable, Sendable {
    public let id: String
    public let title: String
    public let publisher: String
    public let releaseDate: String
    public let coverUrl: String?

    public init(id: String, title: String, publisher: String, releaseDate: String, coverUrl: String? = nil) {
        self.id = id
        self.title = title
        self.publisher = publisher
        self.releaseDate = releaseDate
        self.coverUrl = coverUrl
    }
}

/// Fetches live weekly mainstream comic releases from FreshComics with cover art,
/// publisher tagging, and variant/reprint deduplication (matching Android BuiltInCalendarFetcher).
public enum PullListService {
    private static let variantMarkers = ["variant", "1:25", "1:50", "1:100", "2nd print", "3rd print", "virgin", "foil", "blank cover", "ratio", "incentive", "facsimile"]

    public static func currentWednesdayIso(now: Date = Date()) -> String {
        let cal = Calendar(identifier: .gregorian)
        let weekday = cal.component(.weekday, from: now) // 1 = Sun, 4 = Wed
        let delta = 4 - weekday
        let wed = cal.date(byAdding: .day, value: delta, to: now) ?? now
        let fmt = DateFormatter()
        fmt.calendar = cal
        fmt.locale = Locale(identifier: "en_US_POSIX")
        fmt.dateFormat = "yyyy-MM-dd"
        return fmt.string(from: wed)
    }

    public static func fetchThisWeek(now: Date = Date()) async -> [LivePullRelease] {
        let iso = currentWednesdayIso(now: now)
        guard let url = URL(string: "https://freshcomics.us/issues/\(iso)") else {
            return fallbackReleases(releaseDate: iso)
        }
        var req = URLRequest(url: url)
        req.timeoutInterval = 12
        req.setValue("Mozilla/5.0 (iPad; CPU OS 17_0 like Mac OS X) AppleWebKit/605.1.15", forHTTPHeaderField: "User-Agent")
        do {
            let (data, resp) = try await URLSession.shared.data(for: req)
            guard let http = resp as? HTTPURLResponse, http.statusCode == 200,
                  let html = String(data: data, encoding: .utf8) else {
                return fallbackReleases(releaseDate: iso)
            }
            let parsed = parseFreshComicsHtml(html, releaseDate: iso)
            return parsed.isEmpty ? fallbackReleases(releaseDate: iso) : parsed
        } catch {
            return fallbackReleases(releaseDate: iso)
        }
    }

    /// Parses FreshComics issue anchor tags (`<a href="/issue/..."><img src="..." alt="..."></a>`)
    /// and collapses variant/reprint covers to a single main entry per issue.
    public static func parseFreshComicsHtml(_ html: String, releaseDate: String) -> [LivePullRelease] {
        let pattern = #"<a\s+[^>]*href="/issue/([^"]+)"[^>]*>\s*<img\s+[^>]*src="([^"]+)"[^>]*alt="([^"]+)"[^>]*>"#
        guard let regex = try? NSRegularExpression(pattern: pattern, options: [.caseInsensitive, .dotMatchesLineSeparators]) else {
            return []
        }
        let nsHtml = html as NSString
        let matches = regex.matches(in: html, options: [], range: NSRange(location: 0, length: nsHtml.length))

        var seenKeys = Set<String>()
        var results: [LivePullRelease] = []

        for match in matches {
            guard match.numberOfRanges >= 4 else { continue }
            let slug = nsHtml.substring(with: match.range(at: 1))
            let imgUrl = nsHtml.substring(with: match.range(at: 2))
            let rawAlt = nsHtml.substring(with: match.range(at: 3))
                .replacingOccurrences(of: "&amp;", with: "&")
                .replacingOccurrences(of: "&#39;", with: "'")
                .replacingOccurrences(of: "&quot;", with: "\"")
                .trimmingCharacters(in: .whitespacesAndNewlines)

            if isVariantOrReprint(rawAlt) { continue }
            let cleanTitle = stripCoverSuffix(rawAlt)
            let dedupKey = cleanTitle.lowercased()
            if seenKeys.contains(dedupKey) || cleanTitle.isEmpty { continue }
            seenKeys.insert(dedupKey)

            let publisher = inferPublisher(slug: slug, title: cleanTitle)
            results.append(LivePullRelease(
                id: slug,
                title: cleanTitle,
                publisher: publisher,
                releaseDate: releaseDate,
                coverUrl: imgUrl.hasPrefix("http") ? imgUrl : nil
            ))
            if results.count >= 40 { break }
        }
        return results
    }

    public static func isVariantOrReprint(_ title: String) -> Bool {
        let lower = title.lowercased()
        return variantMarkers.contains { lower.contains($0) }
    }

    private static func stripCoverSuffix(_ title: String) -> String {
        if let idx = title.range(of: " (")?.lowerBound {
            return String(title[..<idx]).trimmingCharacters(in: .whitespaces)
        }
        return title
    }

    private static func inferPublisher(slug: String, title: String) -> String {
        let s = (slug + " " + title).lowercased()
        if s.contains("spider-man") || s.contains("x-men") || s.contains("avengers") || s.contains("daredevil") || s.contains("wolverine") || s.contains("venom") || s.contains("moon knight") || s.contains("jean grey") || s.contains("new mutants") || s.contains("marvel") || s.contains("prh-") {
            return "Marvel"
        }
        if s.contains("spawn") || s.contains("invincible") || s.contains("saga") || s.contains("exquisite corpses") || s.contains("die:") || s.contains("that texas blood") || s.contains("w0rldtr33") || s.contains("white sky") || s.contains("image") {
            return "Image"
        }
        if s.contains("batman") || s.contains("superman") || s.contains("wonder woman") || s.contains("justice league") || s.contains("catwoman") || s.contains("metamorpho") || s.contains("supergirl") || s.contains("flash") || s.contains("green lantern") || s.contains("nightwing") || s.contains("dc comics") || s.contains("absolute ") {
            return "DC"
        }
        return "Indie"
    }

    public static func fallbackReleases(releaseDate: String = "This Week") -> [LivePullRelease] {
        PullListCatalog.defaultMainstream.map {
            LivePullRelease(id: $0.id, title: $0.title, publisher: $0.publisher, releaseDate: releaseDate, coverUrl: nil)
        }
    }
}
