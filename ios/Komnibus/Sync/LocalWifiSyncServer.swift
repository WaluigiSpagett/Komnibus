import CoreImage.CIFilterBuiltins
import Foundation
import Network
import UIKit

public struct ParsedWifiSyncQr: Equatable, Sendable {
    public let endpointUrl: String
    public let sessionKey: Data?
}

public struct ActiveWifiSyncSession {
    public let qrPayload: String
    public let endpointUrl: String
    public let stop: () -> Void
}

public enum LocalWifiSyncServer {
    public static let qrPrefix = "komnibus://sync?url="
    private static let encoder = JSONEncoder()
    private static let decoder = JSONDecoder()

    public static func encodeQrPayload(endpointUrl: String, sessionKey: Data? = nil) -> String {
        let allowed = CharacterSet.urlQueryAllowed.subtracting(CharacterSet(charactersIn: "&=?+"))
        let encoded = endpointUrl.addingPercentEncoding(withAllowedCharacters: allowed) ?? endpointUrl
        let base = qrPrefix + encoded
        if let key = sessionKey, !key.isEmpty {
            return "\(base)&k=\(SyncSecretCrypto.encodeKeyUrlSafe(key))"
        }
        return base
    }

    public static func parseQr(_ rawQr: String) -> ParsedWifiSyncQr? {
        let trimmed = rawQr.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.hasPrefix(qrPrefix) {
            let rest = String(trimmed.dropFirst(qrPrefix.count))
            let parts = rest.components(separatedBy: "&k=")
            let encodedUrl = parts[0]
            let rawKey = parts.count > 1 ? parts[1].components(separatedBy: "&").first : nil
            guard let endpoint = encodedUrl.removingPercentEncoding,
                  endpoint.hasPrefix("http://") || endpoint.hasPrefix("https://") else {
                return nil
            }
            let key = rawKey.flatMap { SyncSecretCrypto.decodeKeyUrlSafe($0) }
            return ParsedWifiSyncQr(endpointUrl: endpoint, sessionKey: key)
        }
        if (trimmed.hasPrefix("http://") || trimmed.hasPrefix("https://")) && trimmed.contains("/sync?") {
            return ParsedWifiSyncQr(endpointUrl: trimmed, sessionKey: nil)
        }
        return nil
    }

    public static func renderQrImage(from payload: String, scale: CGFloat = 8) -> UIImage? {
        let context = CIContext()
        let filter = CIFilter.qrCodeGenerator()
        filter.message = Data(payload.utf8)
        filter.correctionLevel = "M"
        guard let output = filter.outputImage else { return nil }
        let scaled = output.transformed(by: CGAffineTransform(scaleX: scale, y: scale))
        guard let cg = context.createCGImage(scaled, from: scaled.extent) else { return nil }
        return UIImage(cgImage: cg)
    }

    public static func findLocalIPv4() -> String? {
        var address: String?
        var ifaddr: UnsafeMutablePointer<ifaddrs>?
        guard getifaddrs(&ifaddr) == 0, let firstAddr = ifaddr else { return nil }
        defer { freeifaddrs(ifaddr) }
        for ptr in sequence(first: firstAddr, next: { $0.pointee.ifa_next }) {
            let flags = Int32(ptr.pointee.ifa_flags)
            let addr = ptr.pointee.ifa_addr.pointee
            if (flags & (IFF_UP | IFF_RUNNING | IFF_LOOPBACK)) == (IFF_UP | IFF_RUNNING),
               addr.sa_family == UInt8(AF_INET) {
                let name = String(cString: ptr.pointee.ifa_name)
                if name == "en0" || address == nil {
                    var hostname = [CChar](repeating: 0, count: Int(NI_MAXHOST))
                    getnameinfo(ptr.pointee.ifa_addr, socklen_t(addr.sa_len), &hostname, socklen_t(hostname.count), nil, 0, NI_NUMERICHOST)
                    address = String(cString: hostname)
                }
            }
        }
        return address
    }

    /// Starts a one-shot bidirectional local Wi-Fi HTTP sync server supporting both encrypted
    /// `KENC` AES-256-GCM payloads (preserving party tokens & sync config) and legacy plain JSON.
    public static func startOneShot(
        hostSnapshotProvider: @escaping () -> KomnibusSyncSnapshot,
        onMerged: @escaping (KomnibusSyncSnapshot) -> Void
    ) async throws -> ActiveWifiSyncSession {
        guard let hostIp = findLocalIPv4() else {
            throw NSError(domain: "Komnibus", code: 20, userInfo: [NSLocalizedDescriptionKey: "Connect to a Wi-Fi network first."])
        }
        let token = UUID().uuidString.replacingOccurrences(of: "-", with: "").prefix(16)
        let sessionKey = SyncSecretCrypto.generateSessionKey()
        let queue = DispatchQueue(label: "app.komnibus.wifi-sync")
        let listener = try NWListener(using: .tcp)

        return try await withCheckedThrowingContinuation { continuation in
            var resumed = false
            listener.newConnectionHandler = { conn in
                conn.start(queue: queue)
                receiveFullHttpRequest(conn: conn, buffer: Data()) { rawRequest in
                    handleHttpRequest(
                        rawRequest: rawRequest,
                        token: String(token),
                        sessionKey: sessionKey,
                        hostSnapshotProvider: hostSnapshotProvider,
                        onMerged: onMerged
                    ) { responseData in
                        conn.send(content: responseData, completion: .contentProcessed { _ in
                            conn.cancel()
                        })
                    }
                }
            }
            listener.stateUpdateHandler = { state in
                switch state {
                case .ready:
                    guard !resumed else { return }
                    resumed = true
                    let port = listener.port?.rawValue ?? 0
                    let endpointUrl = "http://\(hostIp):\(port)/sync?t=\(token)"
                    let qr = encodeQrPayload(endpointUrl: endpointUrl, sessionKey: sessionKey)
                    continuation.resume(returning: ActiveWifiSyncSession(
                        qrPayload: qr,
                        endpointUrl: endpointUrl,
                        stop: { listener.cancel() }
                    ))
                case .failed(let err):
                    guard !resumed else { return }
                    resumed = true
                    continuation.resume(throwing: err)
                default:
                    break
                }
            }
            listener.start(queue: queue)
        }
    }

    private static func receiveFullHttpRequest(conn: NWConnection, buffer: Data, completion: @escaping (Data) -> Void) {
        conn.receive(minimumIncompleteLength: 1, maximumLength: 65536) { data, _, isComplete, error in
            var updated = buffer
            if let data { updated.append(data) }
            let separator = Data("\r\n\r\n".utf8)
            if let range = updated.range(of: separator) {
                let headerStr = String(data: updated[..<range.lowerBound], encoding: .utf8) ?? ""
                let contentLength = headerStr
                    .split(separator: "\r\n")
                    .first(where: { $0.lowercased().hasPrefix("content-length:") })
                    .flatMap { Int($0.split(separator: ":")[1].trimmingCharacters(in: .whitespaces)) } ?? 0
                let bodyLen = updated.count - range.upperBound
                if bodyLen >= contentLength || isComplete || error != nil {
                    completion(updated)
                    return
                }
            }
            if isComplete || error != nil {
                completion(updated)
                return
            }
            receiveFullHttpRequest(conn: conn, buffer: updated, completion: completion)
        }
    }

    private static func handleHttpRequest(
        rawRequest: Data,
        token: String,
        sessionKey: Data,
        hostSnapshotProvider: () -> KomnibusSyncSnapshot,
        onMerged: (KomnibusSyncSnapshot) -> Void,
        send: (Data) -> Void
    ) {
        let separator = Data("\r\n\r\n".utf8)
        guard let range = rawRequest.range(of: separator) else {
            send(Data("HTTP/1.1 400 Bad Request\r\nContent-Length: 0\r\n\r\n".utf8))
            return
        }
        let headerStr = String(data: rawRequest[..<range.lowerBound], encoding: .utf8) ?? ""
        let requestLine = headerStr.split(separator: "\r\n").first.map(String.init) ?? ""
        guard requestLine.hasPrefix("POST "), requestLine.contains("t=\(token)") else {
            send(Data("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\n\r\n".utf8))
            return
        }
        let body = Data(rawRequest[range.upperBound...])
        let isEncrypted = SyncSecretCrypto.isEncryptedPayload(body)
        do {
            let plainData: Data
            if isEncrypted {
                guard let dec = SyncSecretCrypto.decryptBytes(body, keyData: sessionKey) else {
                    send(Data("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\n\r\n".utf8))
                    return
                }
                plainData = dec
            } else {
                plainData = body
            }
            let peerSnap = try decoder.decode(KomnibusSyncSnapshot.self, from: plainData)
            let hostSnap = hostSnapshotProvider()
            let merged = SyncMergeEngine.merge(hostSnap, peerSnap)
            onMerged(merged)
            let outSnap = isEncrypted ? merged : merged.sanitizedForRemoteSync()
            let outPlain = try encoder.encode(outSnap)
            let respBody = isEncrypted ? try SyncSecretCrypto.encryptBytes(outPlain, keyData: sessionKey) : outPlain
            let contentType = isEncrypted ? "application/octet-stream" : "application/json; charset=utf-8"
            var resp = Data("HTTP/1.1 200 OK\r\nContent-Type: \(contentType)\r\nContent-Length: \(respBody.count)\r\nConnection: close\r\n\r\n".utf8)
            resp.append(respBody)
            send(resp)
        } catch {
            send(Data("HTTP/1.1 500 Internal Server Error\r\nContent-Length: 0\r\n\r\n".utf8))
        }
    }
}
