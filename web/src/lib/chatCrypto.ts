// Порт loKEY/Core/Chat/ChatCrypto.swift и ChatPayload.swift (кодеки приглашения и сверки).
// Схема: identity X25519; ключи цепочек = HKDF(DH(my, their)); mk = HMAC(ck, 0x01), ck' = HMAC(ck, 0x02);
// AES-256-GCM, AAD = from ‖ 0 ‖ to ‖ 0 ‖ счётчик (UInt32 BE); шифртекст = счётчик (4) ‖ nonce ‖ ct ‖ tag.
import { concat, sha256, b64 } from './crypto'

const subtle = globalThis.crypto.subtle
const enc = new TextEncoder()
export const CHAT_VERSION = 1
export const MAX_SKIP = 200

export interface SessionState { sendKey: Uint8Array; sendIndex: number; recvKey: Uint8Array; recvIndex: number; skipped: Record<number, Uint8Array> }
export interface ChatIdentity { privateKey: CryptoKey; publicKey: Uint8Array }

export class ChatCryptoError extends Error {
  constructor(public kind: 'badKey' | 'malformed' | 'tooFarAhead' | 'replay' | 'authFailed') { super(kind) }
}

/** Data.lexicographicallyPrecedes: побайтово, при равном префиксе короче — раньше. */
export function precedes(a: Uint8Array, b: Uint8Array): boolean {
  const n = Math.min(a.length, b.length)
  for (let i = 0; i < n; i++) if (a[i] !== b[i]) return a[i] < b[i]
  return a.length < b.length
}

const b64url = (d: Uint8Array) => b64(d).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
function fromB64url(s: string): Uint8Array | null {
  try {
    let t = s.replace(/-/g, '+').replace(/_/g, '/')
    while (t.length % 4) t += '='
    const bin = atob(t)
    return Uint8Array.from(bin, (c) => c.charCodeAt(0))
  } catch { return null }
}
export { b64url, fromB64url }

/** Новая личность. Приватный ключ неизвлекаемый: хранится в IndexedDB как CryptoKey, наружу байты не уходят. */
export async function generateIdentity(): Promise<ChatIdentity> {
  const kp = (await subtle.generateKey({ name: 'X25519' }, false, ['deriveBits'])) as CryptoKeyPair
  const pub = new Uint8Array(await subtle.exportKey('raw', kp.publicKey))
  return { privateKey: kp.privateKey, publicKey: pub }
}

/** Только для тестов совместимости: личность из сырых 32 байт (как Curve25519.KeyAgreement.PrivateKey(rawRepresentation:)). */
export async function identityFromRaw(priv: Uint8Array, pub: Uint8Array): Promise<ChatIdentity> {
  const key = await subtle.importKey('jwk', { kty: 'OKP', crv: 'X25519', d: b64url(priv), x: b64url(pub) }, { name: 'X25519' }, false, ['deriveBits'])
  return { privateKey: key, publicKey: pub }
}

async function hmac(key: Uint8Array, data: Uint8Array): Promise<Uint8Array> {
  const k = await subtle.importKey('raw', key as BufferSource, { name: 'HMAC', hash: 'SHA-256' }, false, ['sign'])
  return new Uint8Array(await subtle.sign('HMAC', k, data as BufferSource))
}

export async function makeSession(mine: ChatIdentity, theirPublic: Uint8Array): Promise<SessionState> {
  if (theirPublic.length !== 32) throw new ChatCryptoError('badKey')
  let theirs: CryptoKey
  try { theirs = await subtle.importKey('raw', theirPublic as BufferSource, { name: 'X25519' }, false, []) } catch { throw new ChatCryptoError('badKey') }
  const secret = new Uint8Array(await subtle.deriveBits({ name: 'X25519', public: theirs }, mine.privateKey, 256))
  const myPub = mine.publicKey
  const iAmLow = precedes(myPub, theirPublic)
  const [lo, hi] = iAmLow ? [myPub, theirPublic] : [theirPublic, myPub]
  const salt = await sha256(concat(lo, hi))
  const ikm = await subtle.importKey('raw', secret as BufferSource, 'HKDF', false, ['deriveBits'])
  const okm = new Uint8Array(await subtle.deriveBits({ name: 'HKDF', hash: 'SHA-256', salt: salt as BufferSource, info: enc.encode('lokey.chat.v1') }, ikm, 512))
  const first = okm.slice(0, 32), second = okm.slice(32)
  return { sendKey: iAmLow ? first : second, sendIndex: 0, recvKey: iAmLow ? second : first, recvIndex: 0, skipped: {} }
}

async function step(ck: Uint8Array): Promise<{ mk: Uint8Array; next: Uint8Array }> {
  return { mk: await hmac(ck, new Uint8Array([1])), next: await hmac(ck, new Uint8Array([2])) }
}

function aad(from: string, to: string, n: number): Uint8Array {
  const c = new Uint8Array(4); new DataView(c.buffer).setUint32(0, n, false)
  return concat(enc.encode(from), new Uint8Array([0]), enc.encode(to), new Uint8Array([0]), c)
}

async function gcm(mode: 'encrypt' | 'decrypt', key: Uint8Array, iv: Uint8Array, data: Uint8Array, ad: Uint8Array): Promise<Uint8Array> {
  const k = await subtle.importKey('raw', key as BufferSource, 'AES-GCM', false, [mode])
  const p = { name: 'AES-GCM', iv: iv as BufferSource, additionalData: ad as BufferSource }
  return new Uint8Array(mode === 'encrypt' ? await subtle.encrypt(p, k, data as BufferSource) : await subtle.decrypt(p, k, data as BufferSource))
}

/** Шифрует и возвращает НОВОЕ состояние (старое не трогаем — его можно отбросить при сбое). */
export async function seal(plain: Uint8Array, state: SessionState, from: string, to: string): Promise<{ ciphertext: Uint8Array; state: SessionState }> {
  const n = state.sendIndex
  const { mk, next } = await step(state.sendKey)
  const iv = crypto.getRandomValues(new Uint8Array(12))
  const ct = await gcm('encrypt', mk, iv, plain, aad(from, to, n))
  const c = new Uint8Array(4); new DataView(c.buffer).setUint32(0, n, false)
  return { ciphertext: concat(c, iv, ct), state: { ...state, sendKey: next, sendIndex: (n + 1) >>> 0 } }
}

export function counterOf(ct: Uint8Array): number { return ct.length >= 4 ? new DataView(ct.buffer, ct.byteOffset, 4).getUint32(0, false) : 0 }

/** Расшифровывает; новое состояние возвращается только при успешной проверке. */
export async function open(data: Uint8Array, state: SessionState, from: string, to: string): Promise<{ plain: Uint8Array; state: SessionState }> {
  if (data.length <= 4 + 28) throw new ChatCryptoError('malformed')
  const n = counterOf(data)
  const iv = data.subarray(4, 16), body = data.subarray(16)
  const ad = aad(from, to, n)
  const dec = async (k: Uint8Array) => { try { return await gcm('decrypt', k, iv, body, ad) } catch { throw new ChatCryptoError('authFailed') } }
  const skippedKey = state.skipped[n]
  if (skippedKey) {
    const plain = await dec(skippedKey)
    const skipped = { ...state.skipped }; delete skipped[n]
    return { plain, state: { ...state, skipped } }
  }
  if (n < state.recvIndex) throw new ChatCryptoError('replay')
  if (n - state.recvIndex > MAX_SKIP) throw new ChatCryptoError('tooFarAhead')
  let ck = state.recvKey, idx = state.recvIndex
  const newSkipped: Record<number, Uint8Array> = {}
  while (idx < n) { const s = await step(ck); newSkipped[idx] = s.mk; ck = s.next; idx++ }
  const { mk, next } = await step(ck)
  const plain = await dec(mk)
  let skipped = { ...state.skipped, ...newSkipped }
  const keys = Object.keys(skipped).map(Number).sort((a, b) => a - b)
  if (keys.length > MAX_SKIP * 2) for (const k of keys.slice(0, keys.length - MAX_SKIP)) delete skipped[k]
  skipped = { ...skipped }
  return { plain, state: { sendKey: state.sendKey, sendIndex: state.sendIndex, recvKey: next, recvIndex: (n + 1) >>> 0, skipped } }
}

/** 60 цифр кода безопасности: одинаковы у обоих собеседников. */
export async function safetyNumber(a: Uint8Array, b: Uint8Array): Promise<string> {
  const [lo, hi] = precedes(a, b) ? [a, b] : [b, a]
  const d1 = await sha256(concat(enc.encode('lokey.safety.v1'), lo, hi))
  const digest = concat(d1, await sha256(d1))
  let out = ''
  for (let g = 0; g < 12; g++) {
    let chunk = 0
    for (let i = 0; i < 5; i++) chunk = chunk * 256 + digest[g * 5 + i]
    out += String(chunk % 100_000).padStart(5, '0')
    if (g < 11) out += g % 4 === 3 ? '\n' : ' '
  }
  return out
}

// MARK: Приглашение lokey://add?id=&u=&k=
export function encodeInvite(id: string, username: string, key: Uint8Array): string {
  const q = new URLSearchParams({ id, u: username, k: b64url(key) })
  return `lokey://add?${q.toString().replace(/\+/g, '%20')}`
}
export function decodeInvite(s: string): { id: string; username: string; key: Uint8Array } | null {
  const t = s.trim()
  const m = /^lokey:\/\/add\?(.*)$/i.exec(t)
  if (!m) return null
  const q = new URLSearchParams(m[1])
  const id = q.get('id'), u = q.get('u'), k = q.get('k')
  if (!id || u == null || !k) return null
  const key = fromB64url(k)
  if (!key || key.length !== 32) return null
  return { id, username: u, key }
}

// MARK: Сверка по QR lokey://verify?a=&b=&h=
export async function verifyHash(safety: string): Promise<string> {
  const digits = safety.replace(/\D/g, '')
  return b64url(await sha256(enc.encode('lokey.verify.v1|' + digits)))
}
export async function encodeVerify(myID: string, theirID: string, safety: string): Promise<string> {
  return `lokey://verify?${new URLSearchParams({ a: myID, b: theirID, h: await verifyHash(safety) }).toString()}`
}
export function decodeVerify(s: string): { a: string; b: string; h: string } | null {
  const m = /^lokey:\/\/verify\?(.*)$/i.exec(s.trim())
  if (!m) return null
  const q = new URLSearchParams(m[1])
  const a = q.get('a'), b = q.get('b'), h = q.get('h')
  return a && b && h ? { a, b, h } : null
}
