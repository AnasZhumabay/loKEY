// Векторы сделаны настоящим кодом iOS (ChatCrypto.swift, ChatPayload.swift).
import { describe, it, expect } from 'vitest'
import v from './ios-chat-vectors.json'
import { identityFromRaw, makeSession, open, seal, safetyNumber, decodeInvite, encodeInvite, verifyHash } from '../chatCrypto'
import { unb64, b64 } from '../crypto'

const h = (s: string) => Uint8Array.from(s.match(/../g)!.map((x) => parseInt(x, 16)))

describe('чат: совместимость с iOS', () => {
  it('B расшифровывает сообщения A, в том числе не по порядку', async () => {
    const bob = await identityFromRaw(h(v.bPriv), h(v.bPub))
    let st = await makeSession(bob, h(v.aPub))
    const r3 = await open(unb64(v.msgs[2]), st, 'alice', 'bob'); st = r3.state
    const r1 = await open(unb64(v.msgs[0]), st, 'alice', 'bob'); st = r1.state
    const r2 = await open(unb64(v.msgs[1]), st, 'alice', 'bob'); st = r2.state
    const p1 = JSON.parse(new TextDecoder().decode(r1.plain))
    expect(p1.t).toBe('Привет из iPhone 👋'); expect(p1.ttl).toBe(300); expect(p1.rp).toBe('abc'); expect(p1.v).toBe(1)
    expect(JSON.parse(new TextDecoder().decode(r2.plain)).s).toBe('heart')
    const p3 = JSON.parse(new TextDecoder().decode(r3.plain))
    expect(p3.nf).toBe(true); expect(new TextDecoder().decode(unb64(p3.ad))).toBe('файл')
    await expect(open(unb64(v.msgs[0]), st, 'alice', 'bob')).rejects.toThrow()        // повтор
    await expect(open(unb64(v.msgs[1]), await makeSession(bob, h(v.aPub)), 'mallory', 'bob')).rejects.toThrow()  // подмена отправителя
  })
  it('код безопасности, приглашение и хэш сверки совпадают', async () => {
    expect(await safetyNumber(h(v.bPub), h(v.aPub))).toBe(v.safety)
    const inv = decodeInvite(v.invite)!
    expect(inv.id).toBe('alice-id'); expect(inv.username).toBe('Алиса К'); expect(Array.from(inv.key)).toEqual(Array.from(h(v.aPub)))
    expect(decodeInvite(encodeInvite('alice-id', 'Алиса К', h(v.aPub)))!.username).toBe('Алиса К')
    expect(await verifyHash(v.safety)).toBe(v.verifyHash)
  })
  it('печатает ответ B для проверки в Swift', async () => {
    const bob = await identityFromRaw(h(v.bPriv), h(v.bPub))
    const st = await makeSession(bob, h(v.aPub))
    const p = { v: 1, t: 'Ответ из браузера', k: 'react', r: 'm1', e: '❤️', rp: 'q1' }
    const r = await seal(new TextEncoder().encode(JSON.stringify(p)), st, 'bob', 'alice')
    console.log('JS_CHAT=' + b64(r.ciphertext))
  })
})
