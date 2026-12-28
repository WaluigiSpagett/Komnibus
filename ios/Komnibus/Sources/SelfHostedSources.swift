import Foundation

public struct SelfHostedServerConfig: Codable, Identifiable, Hashable, Sendable {
    public enum Kind: String, Codable, CaseIterable, Sendable {
        case komga = "Komga"
        case kavita = "Kavita"
        case opds = "OPDS"
    }

    public var id: String = UUID().uuidString
    public var name: String
    public var kind: Kind
    public var baseUrl: String
    public var username: String
}

public final class SelfHostedClient: Sendable {
    private let session: URLSession

    public init(session: URLSession = .shared) {
        self.session = session
    }

    public func testConnection(baseUrl: String, authHeader: String?) async throws -> Bool {
        guard let url = URL(string: baseUrl) else { throw URLError(.badURL) }
        var req = URLRequest(url: url)
        req.httpMethod = "GET"
        if let authHeader, !authHeader.isEmpty {
            req.setValue(authHeader, forHTTPHeaderField: "Authorization")
        }
        let (_, resp) = try await session.data(for: req)
        guard let http = resp as? HTTPURLResponse else { return false }
        return (200..<400).contains(http.statusCode)
    }
}
