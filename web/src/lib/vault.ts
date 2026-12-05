// Веб-порт VaultRepositoryImpl.swift. Тот же формат данных на сервере:
//  - sealed_header = AES-GCM(JSON CaseHeader, ключ аккаунта ЭТОГО устройства)
//  - sealed_metadata = AES-GCM(JSON FileMetadata, ключ кейса); blob = AES-GCM(файл, ключ кейса)
// Ключ аккаунта случайный и живёт только в этом браузере (на iPhone — в Keychain). Поэтому заголовок кейса,
// созданного на телефоне, здесь не читается: имя такого кейса браузер хранит у себя отдельно и сервер не перезаписывает,
// чтобы не сломать телефон. Ключи кейсов — только в памяти вкладки.
import {
  SymKey, importKey, randomBytes, seal, open, caseKey, keyCheck, sha256Hex, generateSecret, formatSecret, parseSecret,
  generateWords, wrapSecret, unwrapSecret, keyFileData, keyFileName, parseKeyFile, KeyFormatError, SEAL_OVERHEAD, SECRET_LENGTH,
  b64, unb64,
} from './crypto'
import { api, APIError, AuditKind, CaseRecord, FileRecord, SecurityLevel, wireDate, AccountDTO } from './api'

export type CaseIcon = 'document' | 'wallet' | 'health' | 'home' | 'travel' | 'work' | 'photo' | 'key'
export type FileKind = 'pdf' | 'jpg' | 'heic' | 'png' | 'video' | 'note' | 'password' | 'card' | 'other'

export interface CaseHeader { name: string; icon: CaseIcon; level: SecurityLevel; favorite: boolean; keyCheck: string }
export interface FileMetadata {
  name: string; kind: FileKind; plainBytes: number; note?: string; favorite: boolean; offline: boolean; contentSha256: string; ocrText?: string
}

export interface VaultCase {
  id: string; name: string; icon: CaseIcon; level: SecurityLevel; favorite: boolean; fileCount: number; bytes: number
  isUnlocked: boolean; updatedAt: Date; createdAt: Date; isRecoverable: boolean; foreign: boolean
}
export interface VaultFile {
  id: string; caseID: string; name: string; kind: FileKind; bytes: number; note?: string; favorite: boolean; offline: boolean
  createdAt: Date; updatedAt: Date; deletedAt?: Date; sealed: boolean
}
export interface NewCaseResult { vaultCase: VaultCase; keyString: string; keyFileName: string; keyFileData: Uint8Array; recoveryWords: string[] }
export interface FileVersion { id: string; name: string; kind: FileKind; bytes: number; createdAt: Date; isCurrent: boolean }
export interface UploadProgress { stage: 'encrypting' | 'uploading' | 'verifying' | 'done'; fraction: number }
export interface AuditEvent { id: string; kind: AuditKind; caseName?: string; deviceName: string; at: Date }

export class VaultError extends Error {
  constructor(public kind: 'wrongKey' | 'invalidKeyFormat' | 'lockedOut' | 'notUnlocked' | 'integrity' | 'quota' | 'auth'
    | 'mfa' | 'recovery' | 'validation' | 'network' | 'server' | 'conflict', message: string, public extra?: { attemptsLeft?: number; until?: Date; limitBytes?: number }) {
    super(message)
  }
}

export const MAX_ATTEMPTS = 5
const LOCKOUT_MS = 300_000

function fromAPI(e: unknown): VaultError {
  if (e instanceof VaultError) return e
  if (e instanceof APIError) {
    switch (e.code) {
      case 'unauthorized': case 'forbidden': return new VaultError('auth', 'Войдите в аккаунт')
      case 'quota_exceeded': return new VaultError('quota', 'Не хватает места в хранилище. Освободите место или выберите тариф', { limitBytes: e.limitBytes })
      case 'integrity_failed': return new VaultError('integrity', 'Не удалось проверить целостность при загрузке')
      case 'mfa_invalid': return new VaultError('mfa', 'Неверный код подтверждения')
      case 'validation': return new VaultError('validation', e.message || 'Проверьте введённые данные')
      case 'network': return new VaultError('network', 'Нет соединения. Проверьте интернет')
      case 'conflict': return new VaultError('conflict', 'Данные изменились на другом устройстве. Обновите и повторите')
      case 'rate_limited': return new VaultError('server', `Слишком много попыток. Повторите через ${e.retryAfter ?? 60} с`)
      case 'not_found': return new VaultError('server', 'Не найдено')
      case 'not_implemented': return new VaultError('server', 'Пока недоступно')
      default: return new VaultError('server', e.message || 'Ошибка сервера. Попробуйте позже')
    }
  }
  return new VaultError('server', 'Внутренняя ошибка')
}
async function mapped<T>(op: () => Promise<T>): Promise<T> {
  try { return await op() } catch (e) { throw fromAPI(e) }
}

// JSON как у Swift LKCoding: snake_case, сортированные ключи, nil-поля не пишутся.
const snake = (k: string) => k.replace(/[A-Z]/g, (c) => '_' + c.toLowerCase())
const camel = (k: string) => k.replace(/_([a-z0-9])/g, (_, c: string) => c.toUpperCase())
function toJSON(o: object): Uint8Array {
  const r: Record<string, unknown> = {}
  for (const k of Object.keys(o).sort((a, b) => (snake(a) < snake(b) ? -1 : 1))) {
    const v = (o as Record<string, unknown>)[k]
    if (v !== undefined && v !== null) r[snake(k)] = v
  }
  return new TextEncoder().encode(JSON.stringify(r))
}
function fromJSON<T>(d: Uint8Array): T {
  const o = JSON.parse(new TextDecoder().decode(d)) as Record<string, unknown>
  const r: Record<string, unknown> = {}
  for (const [k, v] of Object.entries(o)) r[camel(k)] = v
  return r as T
}

const uuid = () => crypto.randomUUID().toLowerCase()

export function kindFor(file: File): FileKind {
  const n = file.name.toLowerCase(), t = file.type
  if (t === 'application/pdf' || n.endsWith('.pdf')) return 'pdf'
  if (n.endsWith('.heic') || n.endsWith('.heif')) return 'heic'
  if (t === 'image/png' || n.endsWith('.png')) return 'png'
  if (t.startsWith('image/')) return 'jpg'
  if (t.startsWith('video/')) return 'video'
  if (t.startsWith('text/') || n.endsWith('.txt') || n.endsWith('.md')) return 'note'
  return 'other'
}

// MARK: Локальные данные браузера
const ls = {
  get: (k: string) => { try { return localStorage.getItem(k) } catch { return null } },
  set: (k: string, v: string) => { try { localStorage.setItem(k, v) } catch { /* квота */ } },
  del: (k: string) => { try { localStorage.removeItem(k) } catch { /* пусто */ } },
}
interface Attempts { failures: number; lockedUntil?: number }

export class Vault {
  private accountID: string | null = null
  private vk: SymKey | null = null
  private unlocked = new Map<string, SymKey>()
  private secrets = new Map<string, Uint8Array>()   // только в памяти, для «Показать ключ»
  private records = new Map<string, CaseRecord>()
  private headers = new Map<string, CaseHeader>()
  private local = new Map<string, CaseHeader>()   // заголовки «чужих» кейсов, только в этом браузере
  private names = new Map<string, string>()
  private fileIndex = new Map<string, FileRecord>()

  // MARK: Сессия
  setAccount(a: AccountDTO | null) {
    if (a?.id !== this.accountID) this.clear()
    this.accountID = a?.id ?? null
  }
  clear() {
    this.unlocked.clear(); this.secrets.clear(); this.records.clear(); this.headers.clear(); this.local.clear(); this.names.clear(); this.fileIndex.clear()
    this.vk = null
  }

  private async vaultKey(): Promise<SymKey> {
    if (this.vk) return this.vk
    if (!this.accountID) throw new VaultError('auth', 'Войдите в аккаунт')
    const name = `lokey.vk.${this.accountID}`
    let raw = ls.get(name)
    if (!raw) { raw = b64(randomBytes(32)); ls.set(name, raw) }
    this.vk = await importKey(unb64(raw))
    return this.vk
  }
  private localHeaderKey(id: string) { return `lokey.lh.${this.accountID}.${id}` }
  private async loadLocalHeader(id: string): Promise<CaseHeader | null> {
    const s = ls.get(this.localHeaderKey(id))
    if (!s) return null
    try { return fromJSON<CaseHeader>(await open(unb64(s), await this.vaultKey())) } catch { return null }
  }
  private async saveLocalHeader(id: string, h: CaseHeader) {
    ls.set(this.localHeaderKey(id), b64(await seal(toJSON(h), await this.vaultKey())))
    this.local.set(id, h)
  }

  private async header(r: CaseRecord): Promise<CaseHeader | null> {
    try { return fromJSON<CaseHeader>(await open(r.sealed_header, await this.vaultKey())) } catch { return null }
  }
  private headerFor(id: string) { return this.headers.get(id) ?? this.local.get(id) }

  private toCase(r: CaseRecord): VaultCase {
    const h = this.headerFor(r.id)
    return {
      id: r.id, name: h?.name ?? 'Кейс с другого устройства', icon: h?.icon ?? 'key', level: h?.level ?? 'standard',
      favorite: h?.favorite ?? false, fileCount: r.file_count, bytes: r.storage_bytes, isUnlocked: this.unlocked.has(r.id),
      updatedAt: new Date(r.updated_at), createdAt: new Date(r.created_at), isRecoverable: !!r.recovery_wrapped_key,
      foreign: !this.headers.has(r.id),
    }
  }

  private async refreshRecords(): Promise<CaseRecord[]> {
    const list = await mapped(() => api.cases.list())
    for (const r of list) {
      this.records.set(r.id, r)
      const h = await this.header(r)
      if (h) { this.headers.set(r.id, h); this.names.set(r.id, h.name) }
      else {
        const l = this.local.get(r.id) ?? (await this.loadLocalHeader(r.id))
        if (l) { this.local.set(r.id, l); this.names.set(r.id, l.name) }
      }
    }
    return list
  }
  private async record(id: string, fresh = false): Promise<CaseRecord> {
    if (!fresh) { const r = this.records.get(id); if (r) return r }
    await this.refreshRecords()
    const r = this.records.get(id)
    if (!r) throw new VaultError('server', 'Кейс не найден')
    return r
  }
  private key(caseID: string): SymKey {
    const k = this.unlocked.get(caseID)
    if (!k) throw new VaultError('notUnlocked', 'Сначала откройте кейс')
    return k
  }
  private audit(kind: AuditKind, caseID: string | null) { api.audit.record(kind, caseID).catch(() => {}) }

  isUnlocked(id: string) { return this.unlocked.has(id) }

  // MARK: Аккаунт
  async storageUsage() {
    const u = await mapped(() => api.account.storage())
    if (u.per_case.some((c) => !this.names.has(c.case_id))) await this.refreshRecords().catch(() => {})
    return {
      usedBytes: u.used_bytes, limitBytes: u.limit_bytes,
      perCase: u.per_case.map((c) => ({ caseID: c.case_id, name: this.names.get(c.case_id) ?? 'Кейс', level: this.headerFor(c.case_id)?.level ?? 'standard' as SecurityLevel, bytes: c.bytes })),
    }
  }
  async auditLog(limit = 200): Promise<AuditEvent[]> {
    const list = await mapped(() => api.audit.list(limit))
    if (list.some((e) => e.case_id && !this.names.has(e.case_id))) await this.refreshRecords().catch(() => {})
    return list.map((e) => ({ id: e.id, kind: e.kind, caseName: e.case_id ? this.names.get(e.case_id) : undefined, deviceName: e.device_name, at: new Date(e.at) }))
  }

  // MARK: Кейсы
  async listCases(): Promise<VaultCase[]> {
    const list = await this.refreshRecords()
    const ids = new Set(list.map((r) => r.id))
    for (const id of [...this.unlocked.keys()]) if (!ids.has(id)) this.unlocked.delete(id)
    return list.filter((r) => !r.deleted_at).map((r) => this.toCase(r))
  }

  async createCase(name: string, icon: CaseIcon, level: SecurityLevel): Promise<NewCaseResult> {
    const trimmed = name.trim()
    if (!trimmed) throw new VaultError('validation', 'Введите название кейса')
    const vk = await this.vaultKey()
    const id = uuid()
    const secret = generateSecret()
    const ck = await caseKey(secret)
    const words = generateWords()
    const h: CaseHeader = { name: trimmed, icon, level, favorite: false, keyCheck: await keyCheck(ck) }
    const now = wireDate()
    const rec: CaseRecord = {
      id, sealed_header: await seal(toJSON(h), vk), recovery_wrapped_key: await wrapSecret(secret, words),
      file_count: 0, storage_bytes: 0, revision: 0, created_at: now, updated_at: now, deleted_at: null,
    }
    const created = await mapped(() => api.cases.create(rec))
    this.unlocked.set(id, ck); this.secrets.set(id, secret); this.records.set(id, created); this.headers.set(id, h); this.names.set(id, h.name)
    this.audit('caseCreated', id)
    return { vaultCase: this.toCase(created), keyString: formatSecret(secret), keyFileName: keyFileName(trimmed), keyFileData: keyFileData(id, secret), recoveryWords: words }
  }

  async updateCase(id: string, patch: Partial<Pick<CaseHeader, 'name' | 'icon' | 'level' | 'favorite'>>): Promise<VaultCase> {
    if (patch.name !== undefined) {
      patch.name = patch.name.trim()
      if (!patch.name) throw new VaultError('validation', 'Введите название кейса')
    }
    const own = this.headers.get(id)
    if (!own) {
      // Кейс с телефона: меняем только локальную копию, чтобы телефон не потерял свой заголовок.
      const base = this.local.get(id) ?? { name: 'Кейс с другого устройства', icon: 'key' as CaseIcon, level: 'standard' as SecurityLevel, favorite: false, keyCheck: '' }
      const h = { ...base, ...patch }
      await this.saveLocalHeader(id, h)
      this.names.set(id, h.name)
      return this.toCase(await this.record(id))
    }
    const rec = await this.record(id, true)
    return this.toCase(await this.writeHeader(id, rec, { ...own, ...patch }))
  }
  private async writeHeader(id: string, rec: CaseRecord, h: CaseHeader): Promise<CaseRecord> {
    const sealed = await seal(toJSON(h), await this.vaultKey())
    const updated = await mapped(() => api.cases.update({ ...rec, sealed_header: sealed }, rec.revision))
    this.records.set(id, updated); this.headers.set(id, h); this.names.set(id, h.name)
    return updated
  }

  // MARK: Попытки
  private attemptsKey(id: string) { return `lokey.att.${this.accountID}.${id}` }
  private attempts(id: string): Attempts {
    try { return JSON.parse(ls.get(this.attemptsKey(id)) ?? '') as Attempts } catch { return { failures: 0 } }
  }
  private setAttempts(id: string, a: Attempts | null) { if (a) ls.set(this.attemptsKey(id), JSON.stringify(a)); else ls.del(this.attemptsKey(id)) }

  unlockStatus(id: string): { attemptsLeft: number; lockedUntil?: Date } {
    let a = this.attempts(id)
    if (a.lockedUntil) {
      if (a.lockedUntil > Date.now()) return { attemptsLeft: 0, lockedUntil: new Date(a.lockedUntil) }
      this.setAttempts(id, null); a = { failures: 0 }
    }
    return { attemptsLeft: Math.max(0, MAX_ATTEMPTS - a.failures) }
  }

  /** Проверка ключа: по key_check заголовка, а для кейса с телефона — пробной расшифровкой метаданных файла. */
  private async verifyKey(id: string, ck: SymKey): Promise<boolean | null> {
    const h = this.headerFor(id)
    if (h?.keyCheck) return (await keyCheck(ck)) === h.keyCheck
    const files = await mapped(() => api.files.list(id))
    const all = files.length ? files : (await mapped(() => api.files.trash())).filter((f) => f.case_id === id)
    if (!all.length) return null
    try { await open(all[0].sealed_metadata, ck); return true } catch { return false }
  }

  async unlockCase(id: string, method: { keyString: string } | { keyFile: Uint8Array }): Promise<{ unverified: boolean }> {
    const st = this.unlockStatus(id)
    if (st.lockedUntil) throw new VaultError('lockedOut', 'Кейс заблокирован из-за неверных попыток', { until: st.lockedUntil })
    await this.record(id)
    let secret: Uint8Array
    try {
      if ('keyString' in method) secret = parseSecret(method.keyString)
      else {
        const f = parseKeyFile(method.keyFile)
        if (f.caseID !== id) throw new KeyFormatError()
        secret = f.secret
      }
    } catch { throw new VaultError('invalidKeyFormat', 'Ключ неполный или в неверном формате') }
    const ck = await caseKey(secret)
    const ok = await this.verifyKey(id, ck)
    if (ok === false) {
      const a = this.attempts(id)
      const n = a.failures + 1
      this.audit('unlockFailed', id)
      if (n >= MAX_ATTEMPTS) {
        const until = Date.now() + LOCKOUT_MS
        this.setAttempts(id, { failures: n, lockedUntil: until })
        throw new VaultError('lockedOut', 'Кейс заблокирован из-за неверных попыток', { until: new Date(until) })
      }
      this.setAttempts(id, { failures: n })
      throw new VaultError('wrongKey', `Ключ не подошёл. Осталось попыток: ${MAX_ATTEMPTS - n}`, { attemptsLeft: MAX_ATTEMPTS - n })
    }
    this.setAttempts(id, null)
    this.unlocked.set(id, ck); this.secrets.set(id, secret)
    if (!this.headers.has(id) && !this.local.get(id)?.keyCheck) {
      const base = this.local.get(id) ?? { name: 'Кейс с другого устройства', icon: 'key' as CaseIcon, level: 'standard' as SecurityLevel, favorite: false, keyCheck: '' }
      await this.saveLocalHeader(id, { ...base, keyCheck: await keyCheck(ck) })
    }
    this.audit('caseUnlocked', id)
    return { unverified: ok === null }
  }

  async recoverCase(id: string, words: string[]): Promise<void> {
    const rec = await this.record(id, true)
    let secret: Uint8Array
    try {
      if (!rec.recovery_wrapped_key) throw new Error()
      secret = await unwrapSecret(rec.recovery_wrapped_key, words)
      if (secret.length !== SECRET_LENGTH) throw new Error()
    } catch { throw new VaultError('recovery', 'Фразы восстановления не подошли') }
    const ck = await caseKey(secret)
    const known = this.headerFor(id)
    if (known?.keyCheck && (await keyCheck(ck)) !== known.keyCheck) throw new VaultError('recovery', 'Фразы восстановления не подошли')
    this.unlocked.set(id, ck); this.secrets.set(id, secret)
    if (!this.headers.has(id)) {
      const base = this.local.get(id) ?? { name: 'Восстановленный кейс', icon: 'key' as CaseIcon, level: 'standard' as SecurityLevel, favorite: false, keyCheck: '' }
      await this.saveLocalHeader(id, { ...base, keyCheck: await keyCheck(ck) })
      this.names.set(id, base.name)
    }
    this.setAttempts(id, null)
    this.audit('keyRecovered', id)
  }

  lockCase(id: string) { this.secrets.delete(id); if (this.unlocked.delete(id)) this.audit('caseLocked', id) }
  lockAll() { const ids = [...this.unlocked.keys()]; this.unlocked.clear(); this.secrets.clear(); ids.forEach((id) => this.audit('caseLocked', id)) }

  exportKey(caseID: string): { keyString: string; fileName: string; fileData: Uint8Array } {
    this.key(caseID)
    const s = this.secrets.get(caseID)
    if (!s) throw new VaultError('server', 'Ключ недоступен в этом браузере')
    return { keyString: formatSecret(s), fileName: keyFileName(this.caseName(caseID)), fileData: keyFileData(caseID, s) }
  }

  async purgeCase(id: string) {
    await mapped(() => api.cases.purge(id))
    this.unlocked.delete(id); this.secrets.delete(id); this.records.delete(id); this.headers.delete(id); ls.del(this.localHeaderKey(id)); this.local.delete(id)
    for (const [fid, r] of this.fileIndex) if (r.case_id === id) this.fileIndex.delete(fid)
    this.setAttempts(id, null)
    this.audit('caseDeleted', id)
  }

  // MARK: Файлы
  private async metadata(r: FileRecord | { id: string; sealed_metadata: Uint8Array }, k: SymKey): Promise<FileMetadata> {
    try { return fromJSON<FileMetadata>(await open(r.sealed_metadata, k)) } catch { throw new VaultError('integrity', 'Файл изменён или повреждён') }
  }
  private toFile(r: FileRecord, m: FileMetadata | null): VaultFile {
    return {
      id: r.id, caseID: r.case_id, name: m?.name ?? 'Зашифрованный файл', kind: m?.kind ?? 'other', bytes: m?.plainBytes ?? r.ciphertext_size,
      note: m?.note, favorite: m?.favorite ?? false, offline: m?.offline ?? false, createdAt: new Date(r.created_at),
      updatedAt: new Date(r.updated_at), deletedAt: r.deleted_at ? new Date(r.deleted_at) : undefined, sealed: !m,
    }
  }
  private async decodeList(list: FileRecord[]): Promise<VaultFile[]> {
    return Promise.all(list.map(async (r) => {
      this.fileIndex.set(r.id, r)
      const k = this.unlocked.get(r.case_id)
      return this.toFile(r, k ? await this.metadata(r, k).catch(() => null) : null)
    }))
  }

  async listFiles(caseID: string): Promise<VaultFile[]> {
    this.key(caseID)
    return this.decodeList(await mapped(() => api.files.list(caseID)))
  }
  async favoriteFiles(): Promise<VaultFile[]> {
    const out: VaultFile[] = []
    for (const id of [...this.unlocked.keys()].sort()) out.push(...(await this.listFiles(id)).filter((f) => f.favorite))
    return out
  }
  caseName(id: string) { return this.names.get(id) ?? 'Кейс' }

  async addFile(caseID: string, name: string, kind: FileKind, data: Uint8Array, note: string | undefined, progress: (p: UploadProgress) => void): Promise<VaultFile> {
    const k = this.key(caseID)
    progress({ stage: 'encrypting', fraction: 0 })
    const usage = await mapped(() => api.account.storage())
    if (usage.used_bytes + data.length + SEAL_OVERHEAD > usage.limit_bytes) {
      throw new VaultError('quota', 'Не хватает места в хранилище. Освободите место или выберите тариф', { limitBytes: usage.limit_bytes })
    }
    const meta: FileMetadata = { name, kind, plainBytes: data.length, note: note || undefined, favorite: false, offline: false, contentSha256: await sha256Hex(data) }
    const blob = await seal(data, k)
    const sha = await sha256Hex(blob)
    const now = wireDate()
    const rec: FileRecord = {
      id: uuid(), case_id: caseID, sealed_metadata: await seal(toJSON(meta), k), ciphertext_size: blob.length, ciphertext_sha256: sha,
      revision: 0, created_at: now, updated_at: now, deleted_at: null,
    }
    progress({ stage: 'encrypting', fraction: 1 })
    const created = await mapped(() => api.files.create(rec))
    progress({ stage: 'uploading', fraction: 0 })
    try {
      await mapped(() => api.files.upload(created.id, blob, sha, (f) => progress({ stage: 'uploading', fraction: f })))
    } catch (e) {
      api.files.purge(created.id).catch(() => {})
      throw e
    }
    progress({ stage: 'verifying', fraction: 0.5 })
    if (created.ciphertext_sha256 !== sha) throw new VaultError('integrity', 'Не удалось проверить целостность при загрузке')
    progress({ stage: 'done', fraction: 1 })
    this.fileIndex.set(created.id, created)
    return this.toFile(created, meta)
  }

  private async locate(id: string): Promise<FileRecord> {
    const r = this.fileIndex.get(id)
    if (r) return r
    for (const c of await this.refreshRecords()) {
      if (!this.unlocked.has(c.id)) continue
      ;(await mapped(() => api.files.list(c.id))).forEach((f) => this.fileIndex.set(f.id, f))
    }
    ;(await mapped(() => api.files.trash())).forEach((f) => this.fileIndex.set(f.id, f))
    const f = this.fileIndex.get(id)
    if (!f) throw new VaultError('server', 'Не найдено')
    return f
  }
  private async fresh(id: string): Promise<FileRecord> {
    const r = await this.locate(id)
    const f = (await mapped(() => api.files.list(r.case_id))).find((x) => x.id === id)
    if (f) { this.fileIndex.set(id, f); return f }
    return r
  }

  /** Скачать, сверить хэши, расшифровать — только в памяти. */
  async openFile(id: string): Promise<{ data: Uint8Array; meta: FileMetadata; file: VaultFile }> {
    const r = await this.locate(id)
    const k = this.key(r.case_id)
    const blob = await mapped(() => api.files.download(r.id))
    if ((await sha256Hex(blob)) !== r.ciphertext_sha256) throw new VaultError('integrity', 'Файл изменён или повреждён')
    let plain: Uint8Array
    try { plain = await open(blob, k) } catch { throw new VaultError('integrity', 'Файл изменён или повреждён') }
    const m = await this.metadata(r, k)
    if ((await sha256Hex(plain)) !== m.contentSha256) throw new VaultError('integrity', 'Файл изменён или повреждён')
    return { data: plain, meta: m, file: this.toFile(r, m) }
  }
  async fileInfo(id: string): Promise<VaultFile> {
    const r = await this.fresh(id)
    const k = this.unlocked.get(r.case_id)
    return this.toFile(r, k ? await this.metadata(r, k).catch(() => null) : null)
  }

  async updateFile(id: string, patch: { name?: string; note?: string; favorite?: boolean; offline?: boolean }): Promise<VaultFile> {
    const r = await this.fresh(id)
    const k = this.key(r.case_id)
    const m = await this.metadata(r, k)
    if (patch.name !== undefined) m.name = patch.name.trim() || m.name
    if (patch.note !== undefined) m.note = patch.note || undefined
    if (patch.favorite !== undefined) m.favorite = patch.favorite
    if (patch.offline !== undefined) m.offline = patch.offline
    const sealed = await seal(toJSON(m), k)
    const u = await mapped(() => api.files.update({ ...r, sealed_metadata: sealed }, r.revision))
    this.fileIndex.set(id, u)
    return this.toFile(u, m)
  }

  async listVersions(fileID: string): Promise<FileVersion[]> {
    const r = await this.fresh(fileID)
    const k = this.key(r.case_id)
    const cur = await this.metadata(r, k)
    const out: FileVersion[] = [{ id: 'current', name: cur.name, kind: cur.kind, bytes: cur.plainBytes, createdAt: new Date(r.updated_at), isCurrent: true }]
    for (const v of await mapped(() => api.files.versions(fileID))) {
      const m = await this.metadata(v, k).catch(() => null)
      out.push({ id: v.id, name: m?.name ?? 'Версия', kind: m?.kind ?? 'other', bytes: m?.plainBytes ?? v.ciphertext_size, createdAt: new Date(v.created_at), isCurrent: false })
    }
    return out
  }
  async openVersion(fileID: string, versionID: string): Promise<Uint8Array> {
    if (versionID === 'current') return (await this.openFile(fileID)).data
    const r = await this.fresh(fileID)
    const k = this.key(r.case_id)
    const v = (await mapped(() => api.files.versions(fileID))).find((x) => x.id === versionID)
    if (!v) throw new VaultError('server', 'Версия не найдена')
    const blob = await mapped(() => api.files.downloadVersion(versionID))
    if ((await sha256Hex(blob)) !== v.ciphertext_sha256) throw new VaultError('integrity', 'Файл изменён или повреждён')
    let plain: Uint8Array
    try { plain = await open(blob, k) } catch { throw new VaultError('integrity', 'Файл изменён или повреждён') }
    const m = await this.metadata(v, k)
    if ((await sha256Hex(plain)) !== m.contentSha256) throw new VaultError('integrity', 'Файл изменён или повреждён')
    return plain
  }
  async restoreVersion(fileID: string, versionID: string): Promise<VaultFile> {
    const r = await this.fresh(fileID)
    const k = this.key(r.case_id)
    const u = await mapped(() => api.files.restoreVersion(fileID, versionID))
    this.fileIndex.set(fileID, u)
    return this.toFile(u, await this.metadata(u, k).catch(() => null))
  }
  async replaceFileContent(fileID: string, data: Uint8Array, progress: (p: UploadProgress) => void): Promise<VaultFile> {
    const r = await this.fresh(fileID)
    const k = this.key(r.case_id)
    progress({ stage: 'encrypting', fraction: 0 })
    const m = await this.metadata(r, k)
    m.plainBytes = data.length; m.contentSha256 = await sha256Hex(data)
    const blob = await seal(data, k)
    const sha = await sha256Hex(blob)
    const updated = await mapped(async () => api.files.replace(fileID, { sealed_metadata: await seal(toJSON(m), k), ciphertext_size: blob.length, ciphertext_sha256: sha, expected_revision: r.revision }))
    try {
      progress({ stage: 'uploading', fraction: 0 })
      await mapped(() => api.files.upload(fileID, blob, sha, (f) => progress({ stage: 'uploading', fraction: f })))
    } catch (e) {
      const prev = (await api.files.versions(fileID).catch(() => []))[0]
      if (prev) await api.files.restoreVersion(fileID, prev.id).then((b) => this.fileIndex.set(fileID, b)).catch(() => {})
      throw e
    }
    progress({ stage: 'done', fraction: 1 })
    this.fileIndex.set(fileID, updated)
    return this.toFile(updated, m)
  }

  async moveFiles(ids: string[], toCaseID: string) {
    const target = this.key(toCaseID)
    for (const id of ids) {
      const r = await this.locate(id)
      if (r.case_id === toCaseID) continue
      const { data, meta } = await this.openFile(id)
      const blob = await seal(data, target)
      const sha = await sha256Hex(blob)
      const now = wireDate()
      const created = await mapped(async () => api.files.create({
        id: uuid(), case_id: toCaseID, sealed_metadata: await seal(toJSON(meta), target), ciphertext_size: blob.length,
        ciphertext_sha256: sha, revision: 0, created_at: now, updated_at: now, deleted_at: null,
      }))
      try { await mapped(() => api.files.upload(created.id, blob, sha)) } catch (e) { api.files.purge(created.id).catch(() => {}); throw e }
      this.fileIndex.set(created.id, created)
      await mapped(() => api.files.softDelete(r.id))
      this.fileIndex.delete(r.id)
    }
  }
  async trashFiles(ids: string[]) {
    // fileAdded / fileTrashed / fileRestored сервер пишет в журнал сам (клиенту их слать нельзя).
    for (const id of ids) { await mapped(() => api.files.softDelete(id)); this.fileIndex.delete(id) }
  }
  async listTrash(): Promise<VaultFile[]> { return this.decodeList(await mapped(() => api.files.trash())) }
  async restoreFile(id: string) { const r = await mapped(() => api.files.restore(id)); this.fileIndex.set(id, r) }
  async purgeFile(id: string) { await mapped(() => api.files.purge(id)); this.fileIndex.delete(id) }

  async searchAll(q: string): Promise<{ file: VaultFile; caseName: string }[]> {
    const t = q.trim().toLowerCase()
    if (!t) return []
    const out: { file: VaultFile; caseName: string }[] = []
    for (const id of this.unlocked.keys()) {
      const files = await this.listFiles(id).catch(() => [])
      for (const f of files) if (f.name.toLowerCase().includes(t) || (f.note ?? '').toLowerCase().includes(t)) out.push({ file: f, caseName: this.caseName(id) })
    }
    return out
  }
  lockedCount() { return [...this.records.values()].filter((r) => !r.deleted_at && !this.unlocked.has(r.id)).length }
}

export const vault = new Vault()
