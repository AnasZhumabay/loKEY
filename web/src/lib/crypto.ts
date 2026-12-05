// Криптография байт-в-байт как в iOS (loKEY/Core/Crypto/CryptoService.swift, KeyFormat.swift):
// AES-256-GCM в формате combined (nonce 12 ‖ шифртекст ‖ тег 16), HKDF-SHA256, PBKDF2-HMAC-SHA256, SHA-256.
// Файл, зашифрованный на iPhone, открывается здесь и наоборот.
import { RECOVERY_WORDS } from './words'

const subtle = globalThis.crypto.subtle
const enc = new TextEncoder()

export const CASE_KEY_INFO = enc.encode('lokey.case.v1')
export const CHECK_PREFIX = enc.encode('lokey.check')
export const SEAL_OVERHEAD = 28
export const SECRET_LENGTH = 20

export class CryptoError extends Error {}

export function randomBytes(n: number): Uint8Array {
  const out = new Uint8Array(n)
  globalThis.crypto.getRandomValues(out)
  return out
}

export function concat(...parts: Uint8Array[]): Uint8Array {
  const out = new Uint8Array(parts.reduce((s, p) => s + p.length, 0))
  let o = 0
  for (const p of parts) { out.set(p, o); o += p.length }
  return out
}

// Ключ, у которого известны сырые байты (нужны для keyCheck) и CryptoKey для AES-GCM.
export interface SymKey { raw: Uint8Array; key: CryptoKey }

export async function importKey(raw: Uint8Array): Promise<SymKey> {
  if (raw.length !== 32) throw new CryptoError('bad key length')
  const key = await subtle.importKey('raw', raw as BufferSource, { name: 'AES-GCM' }, false, ['encrypt', 'decrypt'])
  return { raw, key }
}

export async function seal(plain: Uint8Array, k: SymKey): Promise<Uint8Array> {
  const iv = randomBytes(12)
  const ct = new Uint8Array(await subtle.encrypt({ name: 'AES-GCM', iv: iv as BufferSource }, k.key, plain as BufferSource))
  return concat(iv, ct)
}

export async function open(combined: Uint8Array, k: SymKey): Promise<Uint8Array> {
  if (combined.length < SEAL_OVERHEAD) throw new CryptoError('malformed')
  try {
    const pt = await subtle.decrypt({ name: 'AES-GCM', iv: combined.subarray(0, 12) as BufferSource }, k.key, combined.subarray(12) as BufferSource)
    return new Uint8Array(pt)
  } catch {
    throw new CryptoError('authenticationFailed')
  }
}

export async function sha256(data: Uint8Array): Promise<Uint8Array> {
  return new Uint8Array(await subtle.digest('SHA-256', data as BufferSource))
}

export function hex(b: Uint8Array): string {
  let s = ''
  for (const x of b) s += x.toString(16).padStart(2, '0')
  return s
}

export async function sha256Hex(data: Uint8Array): Promise<string> { return hex(await sha256(data)) }

/** HKDF-SHA256(секрет кейса 20 байт, salt пустой, info «lokey.case.v1») → 32 байта. */
export async function caseKey(secret: Uint8Array): Promise<SymKey> {
  const ikm = await subtle.importKey('raw', secret as BufferSource, 'HKDF', false, ['deriveBits'])
  const bits = await subtle.deriveBits({ name: 'HKDF', hash: 'SHA-256', salt: new Uint8Array(0), info: CASE_KEY_INFO }, ikm, 256)
  return importKey(new Uint8Array(bits))
}

/** SHA-256(«lokey.check» ‖ ключ кейса), hex — поле key_check в заголовке кейса. */
export async function keyCheck(k: SymKey): Promise<string> { return sha256Hex(concat(CHECK_PREFIX, k.raw)) }

export const DEFAULT_ROUNDS = 600_000

export async function pbkdf2(password: Uint8Array, salt: Uint8Array, rounds: number): Promise<SymKey> {
  const base = await subtle.importKey('raw', password as BufferSource, 'PBKDF2', false, ['deriveBits'])
  const bits = await subtle.deriveBits({ name: 'PBKDF2', hash: 'SHA-256', salt: salt as BufferSource, iterations: rounds }, base, 256)
  return importKey(new Uint8Array(bits))
}

/** Как RecoveryWords.normalize: нижний регистр, ё→е, NFC, разбивка по пробелам. */
export function normalizeWords(words: string[]): string[] {
  return words
    .flatMap((w) => w.split(/\s+/))
    .filter(Boolean)
    .map((w) => w.normalize('NFC').toLowerCase().replaceAll('ё', 'е').normalize('NFC'))
}

function phraseData(words: string[]): Uint8Array { return enc.encode(normalizeWords(words).join(' ')) }

export function generateWords(): string[] {
  return Array.from(randomBytes(12), (b) => RECOVERY_WORDS[b])
}

/** salt(16) ‖ rounds(UInt32 BE) ‖ AES-GCM(secret) */
export async function wrapSecret(secret: Uint8Array, words: string[], rounds = DEFAULT_ROUNDS): Promise<Uint8Array> {
  const salt = randomBytes(16)
  const kek = await pbkdf2(phraseData(words), salt, rounds)
  const r = new Uint8Array(4)
  new DataView(r.buffer).setUint32(0, rounds, false)
  return concat(salt, r, await seal(secret, kek))
}

export async function unwrapSecret(wrapped: Uint8Array, words: string[]): Promise<Uint8Array> {
  if (wrapped.length <= 20 + SEAL_OVERHEAD) throw new CryptoError('malformed')
  const salt = wrapped.subarray(0, 16)
  const r = new DataView(wrapped.buffer, wrapped.byteOffset + 16, 4).getUint32(0, false)
  if (r < 1_000 || r > 5_000_000) throw new CryptoError('malformed')
  const kek = await pbkdf2(phraseData(words), salt, r)
  return open(wrapped.subarray(20), kek)
}

// MARK: Формат ключа кейса — Crockford Base32, 32 символа группами по 4.
const ALPHABET = '0123456789ABCDEFGHJKMNPQRSTVWXYZ'

export function generateSecret(): Uint8Array { return randomBytes(SECRET_LENGTH) }

export function formatSecret(secret: Uint8Array): string {
  let out = ''
  let buffer = 0, bits = 0
  for (const b of secret) {
    buffer = (buffer << 8) | b; bits += 8
    while (bits >= 5) { bits -= 5; out += ALPHABET[(buffer >> bits) & 31] }
    buffer &= (1 << bits) - 1
  }
  if (bits > 0) out += ALPHABET[(buffer << (5 - bits)) & 31]
  return out.match(/.{1,4}/g)!.join('-')
}

export class KeyFormatError extends Error {}

/** Терпимый разбор: регистр, пробелы, дефисы; O→0, I/L→1. */
export function parseSecret(s: string): Uint8Array {
  const cleaned = [...s.toUpperCase()].filter((c) => !/\s/.test(c) && c !== '-')
    .map((c) => (c === 'O' ? '0' : c === 'I' || c === 'L' ? '1' : c))
  if (cleaned.length !== 32) throw new KeyFormatError()
  const bytes: number[] = []
  let buffer = 0, bits = 0
  for (const c of cleaned) {
    const v = ALPHABET.indexOf(c)
    if (v < 0) throw new KeyFormatError()
    buffer = (buffer << 5) | v; bits += 5
    if (bits >= 8) { bits -= 8; bytes.push((buffer >> bits) & 255); buffer &= (1 << bits) - 1 }
  }
  if (bytes.length !== SECRET_LENGTH) throw new KeyFormatError()
  return new Uint8Array(bytes)
}

/** .key-файл: {"case":…,"key":…,"v":1} с сортированными ключами, как JSONEncoder(.sortedKeys). */
export function keyFileData(caseID: string, secret: Uint8Array): Uint8Array {
  return enc.encode(JSON.stringify({ case: caseID, key: formatSecret(secret), v: 1 }))
}

export function parseKeyFile(data: Uint8Array): { caseID: string; secret: Uint8Array } {
  let f: { v?: number; case?: string; key?: string }
  try { f = JSON.parse(new TextDecoder().decode(data)) } catch { throw new KeyFormatError() }
  if (f.v !== 1 || typeof f.case !== 'string' || typeof f.key !== 'string') throw new KeyFormatError()
  return { caseID: f.case, secret: parseSecret(f.key) }
}

export function keyFileName(caseName: string): string {
  const slug = [...caseName].map((c) => (/[\p{L}\p{N}]/u.test(c) ? c : '-')).join('')
  return `loKEY-${slug || 'key'}.key`
}

// MARK: base64
export function b64(bytes: Uint8Array): string {
  let s = ''
  for (let i = 0; i < bytes.length; i += 0x8000) s += String.fromCharCode(...bytes.subarray(i, i + 0x8000))
  return btoa(s)
}
export function unb64(s: string): Uint8Array {
  const bin = atob(s)
  const out = new Uint8Array(bin.length)
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i)
  return out
}
