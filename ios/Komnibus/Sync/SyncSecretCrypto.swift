import CryptoKit
import Foundation

/// Byte-for-byte compatible with Android `app.komnibus.engine.sync.SyncSecretCrypto`.
public enum SyncSecretCrypto {
    public static let magicHeader = Data([0x4B, 0x45, 0x4E, 0x43]) // "KENC"
    private static let ivLength = 12
    private static let hkdfSalt = Data("komnibus-sync-party-token-v1".utf8)
    private static let hkdfInfo = Data("aes-256-gcm".utf8)

    public static func generateSessionKey() -> Data {
        let key = SymmetricKey(size: .bits256)
        return key.withUnsafeBytes { Data($0) }
    }

    public static func encodeKeyUrlSafe(_ key: Data) -> String {
        key.base64EncodedString()
            .replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: "=", with: "")
    }

    public static func decodeKeyUrlSafe(_ encoded: String) -> Data? {
        var b64 = encoded
            .replacingOccurrences(of: "-", with: "+")
            .replacingOccurrences(of: "_", with: "/")
        let rem = b64.count % 4
        if rem != 0 {
            b64 += String(repeating: "=", count: 4 - rem)
        }
        guard let data = Data(base64Encoded: b64), data.count == 32 else { return nil }
        return data
    }

    public static func isEncryptedPayload(_ data: Data) -> Bool {
        data.count > magicHeader.count + ivLength + 16 && data.prefix(magicHeader.count) == magicHeader
    }

    public static func encryptBytes(_ plaintext: Data, keyData: Data) throws -> Data {
        let key = SymmetricKey(data: keyData)
        let sealed = try AES.GCM.seal(plaintext, using: key)
        var out = Data()
        out.append(magicHeader)
        out.append(contentsOf: sealed.nonce)
        out.append(sealed.ciphertext)
        out.append(sealed.tag)
        return out
    }

    public static func decryptBytes(_ payload: Data, keyData: Data) -> Data? {
        guard isEncryptedPayload(payload) else { return nil }
        let body = payload.dropFirst(magicHeader.count)
        let iv = body.prefix(ivLength)
        let tag = body.suffix(16)
        let ciphertext = body.dropFirst(ivLength).dropLast(16)
        guard let nonce = try? AES.GCM.Nonce(data: iv),
              let box = try? AES.GCM.SealedBox(nonce: nonce, ciphertext: ciphertext, tag: tag) else {
            return nil
        }
        let key = SymmetricKey(data: keyData)
        return try? AES.GCM.open(box, using: key)
    }

    public static func derivePartyTokenKey(githubSyncToken: String) -> SymmetricKey {
        let inputKey = SymmetricKey(data: Data(githubSyncToken.trimmingCharacters(in: .whitespacesAndNewlines).utf8))
        return HKDF<SHA256>.deriveKey(
            inputKeyMaterial: inputKey,
            salt: hkdfSalt,
            info: hkdfInfo,
            outputByteCount: 32
        )
    }

    public static func sealPartyToken(_ partyToken: String, githubSyncToken: String) -> String? {
        guard !partyToken.isEmpty, !githubSyncToken.isEmpty else { return nil }
        let key = derivePartyTokenKey(githubSyncToken: githubSyncToken)
        guard let sealed = try? AES.GCM.seal(Data(partyToken.utf8), using: key) else { return nil }
        let ivB64 = encodeKeyUrlSafe(Data(sealed.nonce))
        var ctAndTag = Data()
        ctAndTag.append(sealed.ciphertext)
        ctAndTag.append(sealed.tag)
        let ctB64 = encodeKeyUrlSafe(ctAndTag)
        return "v1:\(ivB64):\(ctB64)"
    }

    public static func unsealPartyToken(_ envelope: String, githubSyncToken: String) -> String? {
        let parts = envelope.split(separator: ":")
        guard parts.count == 3, parts[0] == "v1" else { return nil }
        guard let iv = decodeBase64Url(String(parts[1])),
              let ctAndTag = decodeBase64Url(String(parts[2])),
              ctAndTag.count > 16 else {
            return nil
        }
        let tag = ctAndTag.suffix(16)
        let ct = ctAndTag.dropLast(16)
        guard let nonce = try? AES.GCM.Nonce(data: iv),
              let box = try? AES.GCM.SealedBox(nonce: nonce, ciphertext: ct, tag: tag) else {
            return nil
        }
        let key = derivePartyTokenKey(githubSyncToken: githubSyncToken)
        guard let plain = try? AES.GCM.open(box, using: key) else { return nil }
        return String(data: plain, encoding: .utf8)
    }

    private static func decodeBase64Url(_ s: String) -> Data? {
        var b64 = s.replacingOccurrences(of: "-", with: "+").replacingOccurrences(of: "_", with: "/")
        let rem = b64.count % 4
        if rem != 0 { b64 += String(repeating: "=", count: 4 - rem) }
        return Data(base64Encoded: b64)
    }
}
