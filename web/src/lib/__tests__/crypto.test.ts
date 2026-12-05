// Векторы получены из Swift CryptoKit/CommonCrypto (тот же код, что в CryptoService.swift).
import { describe, it, expect } from 'vitest'
import v from './ios-vectors.json'
import { caseKey, keyCheck, open, unb64, hex, unwrapSecret, formatSecret, parseSecret, seal, b64, wrapSecret, keyFileData, parseKeyFile } from '../crypto'

const secret = Uint8Array.from(v.secret.match(/../g)!.map((h) => parseInt(h, 16)))
const words = ['дом', 'лес', 'река', 'мост', 'свет', 'ветер', 'огонь', 'камень', 'птица', 'ключ', 'дверь', 'окно']

describe('совместимость с iOS', () => {
  it('HKDF ключ кейса и key_check', async () => {
    const k = await caseKey(secret)
    expect(hex(k.raw)).toBe(v.caseKey)
    expect(await keyCheck(k)).toBe(v.check)
  })
  it('открывает AES-GCM combined из Swift', async () => {
    const k = await caseKey(secret)
    expect(new TextDecoder().decode(await open(unb64(v.sealed), k))).toBe('привет loKEY')
  })
  it('разворачивает секрет по 12 словам (PBKDF2)', async () => {
    expect(hex(await unwrapSecret(unb64(v.wrapped), words.map((w) => w.toUpperCase().replace('Е', 'Ё'))))).toBe(v.secret)
  })
  it('свой wrap разворачивается', async () => {
    const w = await wrapSecret(secret, words, 2000)
    expect(hex(await unwrapSecret(w, words))).toBe(v.secret)
  })
  it('формат ключа Crockford Base32', () => {
    const s = formatSecret(secret)
    expect(s).toMatch(/^([0-9A-Z]{4}-){7}[0-9A-Z]{4}$/)
    expect(hex(parseSecret(s.toLowerCase().replaceAll('-', ' ')))).toBe(v.secret)
    expect(hex(parseSecret('7F3K-QX92-LM8D-A41Z-H6TP-2WRC-9VBN-E05J')).length).toBe(40)
    const f = parseKeyFile(keyFileData('abc', secret))
    expect(f.caseID).toBe('abc')
  })
  it('печатает шифртекст для проверки в Swift', async () => {
    const k = await caseKey(secret)
    console.log('JS_SEALED=' + b64(await seal(new TextEncoder().encode('из браузера'), k)))
  })
})
