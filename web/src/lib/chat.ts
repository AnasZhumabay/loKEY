// Веб-порт ChatRepositoryImpl.swift. Формат конвертов и шифртекста тот же, что у iPhone.
// Хранение: IndexedDB. Приватный ключ личности — неизвлекаемый CryptoKey; контакты, сессии и история
// зашифрованы AES-GCM ключом устройства (тоже неизвлекаемый CryptoKey в IndexedDB).
// Ограничение сервера: у аккаунта ОДИН ключ чата и один почтовый ящик. Поэтому чат работает либо на телефоне,
// либо в этом браузере; перенос — только явным действием пользователя (status = 'conflict').
import { api, APIError, ChatEnvelopeDTO, wireDate } from './api'
import { b64, unb64 } from './crypto'
import {
  ChatIdentity, SessionState, generateIdentity, makeSession, seal, open, counterOf, safetyNumber, encodeInvite, decodeInvite,
  encodeVerify, decodeVerify, verifyHash, CHAT_VERSION,
} from './chatCrypto'

export interface ChatAttachment { name: string; bytes: number; data?: Uint8Array }
export interface ChatReaction { emoji: string; fromMe: boolean }
export interface ChatReply { id: string; text: string; fromMe: boolean }
export type MessageState = 'sending' | 'sent' | 'failed'
export interface ChatMessage {
  id: string; contactID: string; fromMe: boolean; text: string; attachment?: ChatAttachment; at: number; state: MessageState
  expiresAt?: number; sticker?: string; reply?: ChatReply; reactions: ChatReaction[]; edited: boolean; deleted: boolean
  counter?: number; cipherBytes: number; ttl?: number; noForward: boolean; system?: { disappear: number | null }
}
export interface ChatContact { id: string; username: string; name: string; safetyNumber: string; verified: boolean; disappearAfter?: number; theme?: string; pinned: boolean }
export interface ChatThread { contact: ChatContact; last?: ChatMessage; unread: number }
export type ChatStatus = 'off' | 'loading' | 'ready' | 'conflict' | 'relogin' | 'unsupported' | 'error'

interface StoredContact { id: string; username: string; name: string; publicKey: Uint8Array; verified: boolean; disappear?: number; theme?: string; pinned?: boolean }
interface Payload { v: number; t: string; ttl?: number; an?: string; ad?: string; k?: string; r?: string; rp?: string; rt?: string; e?: string; s?: string; th?: string; nf?: boolean }

export class ChatError extends Error {}

export const DISAPPEAR_PRESETS: { title: string; seconds?: number }[] = [
  { title: 'Выкл' }, { title: '30 сек', seconds: 30 }, { title: '5 мин', seconds: 300 }, { title: '1 час', seconds: 3600 },
  { title: '1 день', seconds: 86400 }, { title: '1 неделя', seconds: 604800 },
]
const MAX_TTL = 31 * 86400
export function clampTTL(s?: number | null): number | undefined {
  if (s == null || !isFinite(s) || s <= 0) return undefined
  return Math.min(Math.max(s, 1), MAX_TTL)
}
export function ttlTitle(s?: number | null): string {
  if (s == null) return 'Выкл'
  const p = DISAPPEAR_PRESETS.find((x) => x.seconds === s)
  if (p) return p.title
  if (s < 60) return `${Math.round(s)} сек`
  if (s < 3600) return `${Math.round(s / 60)} мин`
  if (s < 86400) return `${Math.round(s / 3600)} ч`
  return `${Math.round(s / 86400)} дн`
}

// MARK: IndexedDB
function idb(): Promise<IDBDatabase> {
  return new Promise((res, rej) => {
    const r = indexedDB.open('lokey-chat', 1)
    r.onupgradeneeded = () => r.result.createObjectStore('kv')
    r.onsuccess = () => res(r.result)
    r.onerror = () => rej(r.error)
  })
}
async function kvGet<T>(key: string): Promise<T | undefined> {
  const db = await idb()
  return new Promise((res, rej) => { const q = db.transaction('kv').objectStore('kv').get(key); q.onsuccess = () => res(q.result as T); q.onerror = () => rej(q.error) })
}
async function kvSet(key: string, val: unknown): Promise<void> {
  const db = await idb()
  return new Promise((res, rej) => { const t = db.transaction('kv', 'readwrite'); t.objectStore('kv').put(val, key); t.oncomplete = () => res(); t.onerror = () => rej(t.error) })
}
async function kvDel(key: string): Promise<void> {
  const db = await idb()
  return new Promise((res) => { const t = db.transaction('kv', 'readwrite'); t.objectStore('kv').delete(key); t.oncomplete = () => res(); t.onerror = () => res() })
}

// JSON с байтами
const replacer = (_k: string, v: unknown) => (v instanceof Uint8Array ? { $b: b64(v) } : v)
const reviver = (_k: string, v: unknown) => (v && typeof v === 'object' && '$b' in (v as object) ? unb64((v as { $b: string }).$b) : v)

const uuid = () => crypto.randomUUID().toLowerCase()
const now = () => Date.now()

function snippet(m: ChatMessage): string {
  if (m.deleted) return 'Сообщение удалено'
  if (m.sticker) return 'Стикер'
  if (m.attachment) return '📎 ' + m.attachment.name
  return m.text.slice(0, 80)
}

type Listener = () => void

class Chat {
  status: ChatStatus = 'off'
  statusMessage = ''
  private me: string | null = null
  private myName = ''
  private identity: ChatIdentity | null = null
  private deviceKey: CryptoKey | null = null
  private contacts = new Map<string, StoredContact>()
  private safety = new Map<string, string>()
  private sessions = new Map<string, SessionState>()
  private history = new Map<string, ChatMessage[]>()
  private unread = new Map<string, number>()
  private seen = new Set<string>()
  private pending = new Map<string, ChatEnvelopeDTO>()
  private listeners = new Set<Listener>()
  private syncing = false
  private saveTimer: ReturnType<typeof setTimeout> | null = null
  version = 0

  subscribe(l: Listener) { this.listeners.add(l); return () => { this.listeners.delete(l) } }
  private emit() { this.version++; this.listeners.forEach((l) => l()) }
  private setStatus(s: ChatStatus, msg = '') { this.status = s; this.statusMessage = msg; this.emit() }

  get myID() { return this.me }

  // MARK: Настройка
  async configure(accountID: string, username: string): Promise<void> {
    if (this.me === accountID && (this.status === 'ready' || this.status === 'loading')) return
    this.reset()
    this.me = accountID; this.myName = username
    this.setStatus('loading')
    try {
      // X25519 в WebCrypto: Chrome 133+, Safari 17+, Firefox 130+.
      try { await crypto.subtle.generateKey({ name: 'X25519' }, false, ['deriveBits']) } catch { this.setStatus('unsupported'); return }
      let id = await kvGet<ChatIdentity>(`id:${accountID}`)
      if (!id) { id = await generateIdentity(); await kvSet(`id:${accountID}`, id) }
      this.identity = id
      let dk = await kvGet<CryptoKey>(`dk:${accountID}`)
      if (!dk) { dk = await crypto.subtle.generateKey({ name: 'AES-GCM', length: 256 }, false, ['encrypt', 'decrypt']) as CryptoKey; await kvSet(`dk:${accountID}`, dk) }
      this.deviceKey = dk
      await this.load()
      try {
        await api.chat.registerIdentity(id.publicKey)
      } catch (e) {
        if (e instanceof APIError && e.code === 'conflict') { this.setStatus('conflict'); return }
        throw e
      }
      this.setStatus('ready')
      this.sync()
    } catch (e) {
      this.setStatus('error', e instanceof APIError && e.message ? e.message : 'Не удалось подключить чат')
    }
  }

  /** Перенести чат этого аккаунта в браузер: на сервере меняется ключ, очередь старого ключа стирается. */
  async takeOver(): Promise<void> {
    if (!this.identity) return
    try {
      await api.chat.resetIdentity(this.identity.publicKey)
      this.setStatus('ready')
      this.sync()
    } catch (e) {
      if (e instanceof APIError && e.code === 'forbidden') { this.setStatus('relogin'); return }
      this.setStatus('error', e instanceof APIError && e.message ? e.message : 'Не удалось перенести чат')
    }
  }

  reset() {
    this.me = null; this.identity = null; this.deviceKey = null
    this.contacts.clear(); this.safety.clear(); this.sessions.clear(); this.history.clear(); this.unread.clear(); this.seen.clear(); this.pending.clear()
    this.status = 'off'; this.emit()
  }

  // MARK: Хранение
  private async load() {
    const blob = await kvGet<{ iv: Uint8Array; ct: ArrayBuffer }>(`st:${this.me}`)
    if (!blob || !this.deviceKey) return
    try {
      const plain = await crypto.subtle.decrypt({ name: 'AES-GCM', iv: blob.iv as BufferSource }, this.deviceKey, blob.ct)
      const s = JSON.parse(new TextDecoder().decode(plain), reviver) as {
        contacts: StoredContact[]; sessions: [string, SessionState][]; history: [string, ChatMessage[]][]; unread: [string, number][]; seen: string[]; pending: [string, ChatEnvelopeDTO][]
      }
      for (const c of s.contacts) this.contacts.set(c.id, c)
      this.sessions = new Map(s.sessions); this.history = new Map(s.history); this.unread = new Map(s.unread)
      this.seen = new Set(s.seen.slice(-2000)); this.pending = new Map(s.pending)
      for (const msgs of this.history.values()) for (const m of msgs) if (m.state === 'sending') m.state = 'failed'
      for (const c of this.contacts.values()) await this.computeSafety(c)
    } catch { /* повреждено — начинаем с чистого листа, ключ личности остаётся */ }
  }
  private waiting: (() => void)[] = []
  /** Отложенная запись (склейка частых изменений); все ожидающие завершаются вместе. */
  private save(): Promise<void> {
    return new Promise((resolve) => {
      this.waiting.push(resolve)
      if (this.saveTimer) clearTimeout(this.saveTimer)
      this.saveTimer = setTimeout(async () => {
        const w = this.waiting; this.waiting = []
        try { await this.saveNow() } finally { w.forEach((r) => r()) }
      }, 150)
    })
  }
  touch() { this.emit() }
  private async saveNow() {
    if (!this.me || !this.deviceKey) return
    const s = {
      contacts: [...this.contacts.values()], sessions: [...this.sessions], history: [...this.history], unread: [...this.unread],
      seen: [...this.seen].slice(-2000), pending: [...this.pending],
    }
    const iv = crypto.getRandomValues(new Uint8Array(12))
    const ct = await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, this.deviceKey, new TextEncoder().encode(JSON.stringify(s, replacer)))
    await kvSet(`st:${this.me}`, { iv, ct })
  }
  private async computeSafety(c: StoredContact) {
    if (this.identity) this.safety.set(c.id, await safetyNumber(this.identity.publicKey, c.publicKey))
  }

  private domain(c: StoredContact): ChatContact {
    return { id: c.id, username: c.username, name: c.name, safetyNumber: this.safety.get(c.id) ?? '', verified: c.verified, disappearAfter: c.disappear, theme: c.theme, pinned: !!c.pinned }
  }
  private ready(): { me: string; id: ChatIdentity } {
    if (!this.me || !this.identity || this.status !== 'ready') throw new ChatError('Чат ещё настраивается. Попробуйте через секунду.')
    return { me: this.me, id: this.identity }
  }
  private mapped<T>(p: Promise<T>): Promise<T> {
    return p.catch((e) => {
      if (e instanceof APIError) throw new ChatError(e.code === 'network' ? 'Нет соединения. Проверьте интернет' : e.code === 'not_found' ? 'Пользователь не найден' : e.message || 'Ошибка сервера')
      throw e
    })
  }

  // MARK: Контакты
  myInvite(): string {
    const { me, id } = this.ready()
    return encodeInvite(me, this.myName, id.publicKey)
  }

  async addContact(invite: string): Promise<ChatContact> {
    const { me, id } = this.ready()
    const inv = decodeInvite(invite)
    if (!inv) throw new ChatError('Это не приглашение loKEY. Скопируйте код из раздела «Мой код».')
    if (inv.id === me) throw new ChatError('Это ваш собственный код. Нужен код собеседника.')
    const existing = this.contacts.get(inv.id)
    if (existing) {
      if (b64(existing.publicKey) !== b64(inv.key)) throw new ChatError('Ключ в приглашении не совпал с ключом контакта. Возможна подмена, не доверяйте этому чату.')
      existing.verified = true; await this.save(); this.emit()
      return this.domain(existing)
    }
    const server = await this.mapped(api.chat.findUser(inv.id))
    if (b64(server.identity_key) !== b64(inv.key)) throw new ChatError('Ключ в приглашении не совпал с серверным. Контакт не добавлен.')
    let st: SessionState
    try { st = await makeSession(id, inv.key) } catch { throw new ChatError('Это не приглашение loKEY.') }
    const c: StoredContact = { id: inv.id, username: server.username, name: server.username, publicKey: inv.key, verified: false }
    this.contacts.set(c.id, c); this.sessions.set(c.id, st); await this.computeSafety(c)
    await this.save(); this.emit()
    return this.domain(c)
  }

  contact(id: string): ChatContact | undefined { const c = this.contacts.get(id); return c && this.domain(c) }

  threads(): ChatThread[] {
    this.expireDue()
    return [...this.contacts.values()].map((c) => {
      const h = this.history.get(c.id) ?? []
      return { contact: this.domain(c), last: h[h.length - 1], unread: this.unread.get(c.id) ?? 0 }
    }).sort((a, b) => (a.contact.pinned !== b.contact.pinned ? (a.contact.pinned ? -1 : 1) : (b.last?.at ?? 0) - (a.last?.at ?? 0)))
  }
  messages(contactID: string): ChatMessage[] { this.expireDue(); return [...(this.history.get(contactID) ?? [])] }
  unreadTotal(exclude: Set<string>): number { let n = 0; for (const [k, v] of this.unread) if (!exclude.has(k)) n += v; return n }
  markRead(contactID: string) { if (this.unread.get(contactID)) { this.unread.set(contactID, 0); this.save(); this.emit() } }

  // MARK: Исчезающие
  private expireDue(): number {
    const t = now(); let removed = 0
    for (const [cid, msgs] of this.history) {
      const keep = msgs.filter((m) => (m.expiresAt ?? Infinity) > t)
      if (keep.length !== msgs.length) { removed += msgs.length - keep.length; this.history.set(cid, keep) }
    }
    if (removed) this.save()
    return removed
  }
  /** Таймер входящего стартует при ПЕРВОМ показе. */
  messageShown(ids: string[], contactID: string) {
    const h = this.history.get(contactID); if (!h) return
    let changed = false
    for (const m of h) if (ids.includes(m.id) && !m.fromMe && m.expiresAt == null && m.ttl) { m.expiresAt = now() + m.ttl * 1000; changed = true }
    if (changed) { this.save(); this.emit() }
  }

  // MARK: Отправка
  private async deliver(p: Payload, id: string, to: string, at: number): Promise<{ counter: number; bytes: number }> {
    const { me } = this.ready()
    const state = this.sessions.get(to)
    if (!state) throw new ChatError('Контакт не найден.')
    const r = await seal(new TextEncoder().encode(JSON.stringify(p)), state, me, to)
    this.sessions.set(to, r.state)
    await this.saveNow()          // ключ уже потрачен — состояние сохраняем до отправки
    const env: ChatEnvelopeDTO = { id, sender_id: me, recipient_id: to, version: CHAT_VERSION, ciphertext: r.ciphertext, sent_at: wireDate(new Date(at)), expires_at: wireDate(new Date(at + 30 * 86400_000)) }
    try { await this.mapped(api.chat.send(env)) } catch (e) { this.pending.set(id, env); await this.save(); throw e }
    return { counter: counterOf(r.ciphertext), bytes: r.ciphertext.length }
  }

  async send(o: { text: string; attachment?: ChatAttachment; sticker?: string; replyTo?: string; ttl?: number | null; overrideTTL?: boolean; noForward?: boolean }, contactID: string): Promise<ChatMessage> {
    this.ready()
    const c = this.contacts.get(contactID)
    if (!c || !this.sessions.has(contactID)) throw new ChatError('Контакт не найден.')
    if (o.attachment && o.attachment.bytes > 5_000_000) throw new ChatError('Вложение слишком большое (до 5 МБ).')
    const at = now()
    const id = uuid()
    const ttl = clampTTL(o.overrideTTL ? o.ttl : c.disappear)
    let reply: ChatReply | undefined
    const orig = o.replyTo ? this.history.get(contactID)?.find((m) => m.id === o.replyTo) : undefined
    if (orig) reply = { id: orig.id, text: snippet(orig), fromMe: orig.fromMe }
    const p: Payload = { v: 1, t: o.text }
    if (ttl) p.ttl = ttl
    if (o.attachment) { p.an = o.attachment.name; if (o.attachment.data) p.ad = b64(o.attachment.data) }
    if (o.sticker) p.s = o.sticker
    if (reply) { p.rp = reply.id; p.rt = reply.text }
    if (o.noForward) p.nf = true
    const msg: ChatMessage = {
      id, contactID, fromMe: true, text: o.text, attachment: o.attachment, at, state: 'sending', expiresAt: ttl ? at + ttl * 1000 : undefined,
      sticker: o.sticker, reply, reactions: [], edited: false, deleted: false, cipherBytes: 0, ttl, noForward: !!o.noForward,
    }
    this.push(contactID, msg); this.emit()
    try {
      const r = await this.deliver(p, id, contactID, at)
      msg.counter = r.counter; msg.cipherBytes = r.bytes; msg.state = 'sent'
    } catch (e) { msg.state = 'failed'; await this.save(); this.emit(); throw e }
    await this.save(); this.emit()
    return msg
  }
  private push(cid: string, m: ChatMessage) { const h = this.history.get(cid) ?? []; h.push(m); this.history.set(cid, h) }
  private find(cid: string, id: string) { return this.history.get(cid)?.find((m) => m.id === id) }

  private async control(kind: string, to: string, extra: Partial<Payload> = {}) {
    await this.deliver({ v: 1, t: '', k: kind, ...extra }, uuid(), to, now())
  }

  async edit(messageID: string, text: string, contactID: string) {
    const m = this.find(contactID, messageID)
    if (!m || !m.fromMe || m.deleted || m.sticker || m.attachment) throw new ChatError('Сообщение не найдено')
    if (now() - m.at > 15 * 60_000) throw new ChatError('Сообщение можно изменить только в течение 15 минут.')
    const t = text.trim(); if (!t) return
    await this.control('edit', contactID, { r: messageID, t })
    m.text = t; m.edited = true
    await this.save(); this.emit()
  }

  async delete(messageID: string, forEveryone: boolean, contactID: string) {
    const h = this.history.get(contactID); if (!h) return
    const i = h.findIndex((m) => m.id === messageID); if (i < 0) return
    if (forEveryone && h[i].fromMe) {
      await this.control('del', contactID, { r: messageID })
      tombstone(h[i])
    } else h.splice(i, 1)
    await this.save(); this.emit()
  }

  async react(messageID: string, emoji: string | null, contactID: string) {
    const m = this.find(contactID, messageID); if (!m || m.deleted) return
    await this.control('react', contactID, { r: messageID, e: emoji ?? '' })
    m.reactions = m.reactions.filter((r) => !r.fromMe)
    if (emoji) m.reactions.push({ emoji, fromMe: true })
    await this.save(); this.emit()
  }

  async setTheme(id: string | null, contactID: string) {
    const c = this.contacts.get(contactID); if (!c) return
    c.theme = id ?? undefined; await this.save(); this.emit()
    await this.control('theme', contactID, { th: id ?? '' }).catch(() => {})
  }
  async setPinned(pinned: boolean, contactID: string) { const c = this.contacts.get(contactID); if (c) { c.pinned = pinned; await this.save(); this.emit() } }

  async setDisappear(seconds: number | null, contactID: string) {
    const c = this.contacts.get(contactID); if (!c) return
    const v = clampTTL(seconds)
    if (c.disappear === v) return
    c.disappear = v
    this.appendSystem(v ?? null, true, contactID)
    await this.save(); this.emit()
    await this.control('ttl', contactID, { ttl: v ?? 0 }).catch(() => {})
  }
  private appendSystem(v: number | null, fromMe: boolean, cid: string) {
    this.push(cid, { id: uuid(), contactID: cid, fromMe, text: v == null ? 'Исчезающие сообщения: выкл' : 'Исчезающие сообщения: ' + ttlTitle(v), at: now(), state: 'sent',
      reactions: [], edited: false, deleted: false, cipherBytes: 0, noForward: false, system: { disappear: v } })
  }
  async markVerified(contactID: string, v: boolean) { const c = this.contacts.get(contactID); if (c) { c.verified = v; await this.save(); this.emit() } }
  async clearHistory(contactID: string) { this.history.set(contactID, []); this.unread.set(contactID, 0); await this.save(); this.emit() }
  async removeContact(id: string) {
    this.contacts.delete(id); this.sessions.delete(id); this.history.delete(id); this.unread.delete(id); this.safety.delete(id)
    await this.save(); this.emit()
  }

  // MARK: Сверка по QR
  async verificationQR(contactID: string): Promise<string | null> {
    const c = this.contacts.get(contactID)
    if (!c || !this.me) return null
    return encodeVerify(this.me, contactID, this.safety.get(contactID) ?? '')
  }
  async verify(scanned: string, contactID: string): Promise<'match' | 'mismatch' | 'wrongContact' | 'invalid'> {
    const c = this.contacts.get(contactID)
    const p = decodeVerify(scanned)
    if (!c || !this.me || !p) return 'invalid'
    if (p.a !== contactID || p.b !== this.me) return 'wrongContact'
    const ok = p.h === (await verifyHash(this.safety.get(contactID) ?? ''))
    c.verified = ok; await this.save(); this.emit()
    return ok ? 'match' : 'mismatch'
  }

  // MARK: Приём
  async sync(): Promise<number> {
    if (this.syncing || this.status !== 'ready' || !this.me || !this.identity) return 0
    this.syncing = true
    const me = this.me
    let added = 0
    try {
      for (const [id, env] of [...this.pending]) {
        try {
          await api.chat.send(env); this.pending.delete(id)
          const m = this.find(env.recipient_id, id); if (m) m.state = 'sent'
        } catch { /* позже */ }
      }
      let envs: ChatEnvelopeDTO[]
      try { envs = await api.chat.fetch(100) } catch (e) {
        if (e instanceof APIError && e.code === 'unauthorized') this.setStatus('off')
        return 0
      }
      if (!envs.length) { if (this.pending.size === 0) await this.save(); return 0 }
      const acked: string[] = []
      for (const e of envs.sort((a, b) => a.sent_at.localeCompare(b.sent_at))) {
        if (e.recipient_id !== me || e.version !== CHAT_VERSION || this.seen.has(e.id)) { acked.push(e.id); continue }
        if (!this.contacts.has(e.sender_id)) {
          let u
          try { u = await api.chat.findUser(e.sender_id) } catch (err) { if (err instanceof APIError && err.code === 'not_found') acked.push(e.id); continue }
          let st: SessionState
          try { st = await makeSession(this.identity, u.identity_key) } catch { acked.push(e.id); continue }
          const c: StoredContact = { id: u.id, username: u.username, name: u.username, publicKey: u.identity_key, verified: false }
          this.contacts.set(c.id, c); this.sessions.set(c.id, st); await this.computeSafety(c)
        }
        const state = this.sessions.get(e.sender_id)
        if (!state) { acked.push(e.id); continue }
        let p: Payload
        try {
          const r = await open(e.ciphertext, state, e.sender_id, me)
          p = JSON.parse(new TextDecoder().decode(r.plain)) as Payload
          this.sessions.set(e.sender_id, r.state)
        } catch { this.seen.add(e.id); acked.push(e.id); continue }
        this.seen.add(e.id); acked.push(e.id)
        const sid = e.sender_id
        const h = this.history.get(sid) ?? []
        switch (p.k) {
          case 'edit': { const m = h.find((x) => x.id === p.r && !x.fromMe && !x.deleted); if (m) { m.text = p.t; m.edited = true } break }
          case 'del': { const m = h.find((x) => x.id === p.r && !x.fromMe); if (m) tombstone(m); break }
          case 'react': { const m = h.find((x) => x.id === p.r); if (m) { m.reactions = m.reactions.filter((r) => r.fromMe); if (p.e) m.reactions.push({ emoji: p.e, fromMe: false }) } break }
          case 'theme': { const c = this.contacts.get(sid); if (c && p.th != null) c.theme = p.th || undefined; break }
          case 'ttl': { const c = this.contacts.get(sid); const v = clampTTL(p.ttl); if (c && c.disappear !== v) { c.disappear = v; this.appendSystem(v ?? null, false, sid) } break }
          default: {
            const att = p.an ? { name: p.an, bytes: p.ad ? unb64(p.ad).length : 0, data: p.ad ? unb64(p.ad) : undefined } : undefined
            let reply: ChatReply | undefined
            if (p.rp) { const o = h.find((x) => x.id === p.rp); reply = o ? { id: o.id, text: snippet(o), fromMe: o.fromMe } : { id: p.rp, text: p.rt ?? '', fromMe: false } }
            this.push(sid, {
              id: e.id, contactID: sid, fromMe: false, text: p.t, attachment: att, at: Date.parse(e.sent_at), state: 'sent', sticker: p.s, reply,
              reactions: [], edited: false, deleted: false, counter: counterOf(e.ciphertext), cipherBytes: e.ciphertext.length, ttl: clampTTL(p.ttl), noForward: !!p.nf,
            })
            this.unread.set(sid, (this.unread.get(sid) ?? 0) + 1)
            added++
          }
        }
      }
      await this.saveNow()
      if (acked.length) await api.chat.ack(acked).catch(() => {})
      this.emit()
      return added
    } finally { this.syncing = false }
  }

  /** Стереть данные чата этого браузера (ключ личности тоже). */
  async wipeLocal(accountID: string) {
    await kvDel(`st:${accountID}`); await kvDel(`id:${accountID}`); await kvDel(`dk:${accountID}`)
  }
}

function tombstone(m: ChatMessage) { m.deleted = true; m.text = ''; m.attachment = undefined; m.sticker = undefined; m.reactions = []; m.reply = undefined }

export const chat = new Chat()

// MARK: Заблокированные контакты (локально, как в iOS)
export function blockedSet(accountID: string | undefined): Set<string> {
  try { return new Set(JSON.parse(localStorage.getItem(`lokey.blocked.${accountID}`) ?? '[]')) } catch { return new Set() }
}
export function setBlocked(accountID: string, contactID: string, on: boolean) {
  const s = blockedSet(accountID)
  if (on) s.add(contactID); else s.delete(contactID)
  localStorage.setItem(`lokey.blocked.${accountID}`, JSON.stringify([...s]))
  chat.touch()
}
