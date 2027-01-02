/**
 * Byte-for-byte compatible with Android `app.komnibus.engine.sync.SyncSecretCrypto`
 * and iOS `SyncSecretCrypto.swift`.
 */
export const KENC_MAGIC = new Uint8Array([0x4b, 0x45, 0x4e, 0x43]); // "KENC"
const IV_LENGTH = 12;
const TAG_LENGTH = 16;
const HKDF_SALT = new TextEncoder().encode('komnibus-sync-party-token-v1');
const HKDF_INFO = new TextEncoder().encode('aes-256-gcm');

function toArrayBuffer(bytes: Uint8Array): ArrayBuffer {
  const copy = new Uint8Array(bytes.byteLength);
  copy.set(bytes);
  return copy.buffer;
}

export function encodeBase64Url(bytes: Uint8Array): string {
  let bin = '';
  for (let i = 0; i < bytes.length; i++) {
    bin += String.fromCharCode(bytes[i]);
  }
  return btoa(bin).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

export function decodeBase64Url(encoded: string): Uint8Array | null {
  try {
    let b64 = encoded.replace(/-/g, '+').replace(/_/g, '/');
    const rem = b64.length % 4;
    if (rem !== 0) b64 += '='.repeat(4 - rem);
    const bin = atob(b64);
    const out = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) {
      out[i] = bin.charCodeAt(i);
    }
    return out;
  } catch {
    return null;
  }
}

export function generateSessionKey(): Uint8Array {
  const key = new Uint8Array(32);
  crypto.getRandomValues(key);
  return key;
}

export function decodeKeyUrlSafe(encoded: string): Uint8Array | null {
  const bytes = decodeBase64Url(encoded);
  if (!bytes || bytes.length !== 32) return null;
  return bytes;
}

export function isEncryptedPayload(data: Uint8Array): boolean {
  if (data.length <= KENC_MAGIC.length + IV_LENGTH + TAG_LENGTH) return false;
  for (let i = 0; i < KENC_MAGIC.length; i++) {
    if (data[i] !== KENC_MAGIC[i]) return false;
  }
  return true;
}

export async function encryptBytes(plaintext: Uint8Array, keyBytes: Uint8Array): Promise<Uint8Array> {
  const iv = new Uint8Array(IV_LENGTH);
  crypto.getRandomValues(iv);
  const cryptoKey = await crypto.subtle.importKey(
    'raw',
    toArrayBuffer(keyBytes),
    { name: 'AES-GCM' },
    false,
    ['encrypt']
  );
  const ctWithTag = new Uint8Array(
    await crypto.subtle.encrypt(
      { name: 'AES-GCM', iv: toArrayBuffer(iv) },
      cryptoKey,
      toArrayBuffer(plaintext)
    )
  );
  const out = new Uint8Array(KENC_MAGIC.length + iv.length + ctWithTag.length);
  out.set(KENC_MAGIC, 0);
  out.set(iv, KENC_MAGIC.length);
  out.set(ctWithTag, KENC_MAGIC.length + iv.length);
  return out;
}

export async function decryptBytes(payload: Uint8Array, keyBytes: Uint8Array): Promise<Uint8Array | null> {
  if (!isEncryptedPayload(payload)) return null;
  try {
    const iv = payload.subarray(KENC_MAGIC.length, KENC_MAGIC.length + IV_LENGTH);
    const ctWithTag = payload.subarray(KENC_MAGIC.length + IV_LENGTH);
    const cryptoKey = await crypto.subtle.importKey(
      'raw',
      toArrayBuffer(keyBytes),
      { name: 'AES-GCM' },
      false,
      ['decrypt']
    );
    const plain = await crypto.subtle.decrypt(
      { name: 'AES-GCM', iv: toArrayBuffer(iv) },
      cryptoKey,
      toArrayBuffer(ctWithTag)
    );
    return new Uint8Array(plain);
  } catch {
    return null;
  }
}

export async function derivePartyTokenKey(githubSyncToken: string): Promise<CryptoKey> {
  const rawIkm = new TextEncoder().encode(githubSyncToken.trim());
  const baseKey = await crypto.subtle.importKey('raw', toArrayBuffer(rawIkm), 'HKDF', false, ['deriveKey']);
  return crypto.subtle.deriveKey(
    {
      name: 'HKDF',
      hash: 'SHA-256',
      salt: toArrayBuffer(HKDF_SALT),
      info: toArrayBuffer(HKDF_INFO),
    },
    baseKey,
    { name: 'AES-GCM', length: 256 },
    false,
    ['encrypt', 'decrypt']
  );
}

export async function sealPartyToken(partyToken: string, githubSyncToken: string): Promise<string | null> {
  if (!partyToken || !githubSyncToken) return null;
  try {
    const key = await derivePartyTokenKey(githubSyncToken);
    const iv = new Uint8Array(IV_LENGTH);
    crypto.getRandomValues(iv);
    const ctWithTag = new Uint8Array(
      await crypto.subtle.encrypt(
        { name: 'AES-GCM', iv: toArrayBuffer(iv) },
        key,
        toArrayBuffer(new TextEncoder().encode(partyToken))
      )
    );
    return `v1:${encodeBase64Url(iv)}:${encodeBase64Url(ctWithTag)}`;
  } catch {
    return null;
  }
}

export async function unsealPartyToken(envelope: string, githubSyncToken: string): Promise<string | null> {
  const parts = envelope.split(':');
  if (parts.length !== 3 || parts[0] !== 'v1') return null;
  const iv = decodeBase64Url(parts[1]);
  const ctWithTag = decodeBase64Url(parts[2]);
  if (!iv || !ctWithTag || ctWithTag.length <= TAG_LENGTH) return null;
  try {
    const key = await derivePartyTokenKey(githubSyncToken);
    const plain = await crypto.subtle.decrypt(
      { name: 'AES-GCM', iv: toArrayBuffer(iv) },
      key,
      toArrayBuffer(ctWithTag)
    );
    return new TextDecoder().decode(plain);
  } catch {
    return null;
  }
}
