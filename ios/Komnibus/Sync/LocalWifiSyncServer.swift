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
}
