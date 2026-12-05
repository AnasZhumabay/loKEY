// REST-клиент контракта 1.3.0 (Docs/backend-kit/openapi.yaml). Повторяет LiveBackend.swift:
// JSON snake_case, Bearer-токен, 401 → один refresh → повтор, Data → base64, даты ISO-8601 без долей секунды.
import { b64, unb64 } from './crypto'

export const API_BASE: string = (import.meta.env.VITE_API_BASE as string | undefined) ?? ''

export type SecurityLevel = 'standard' | 'sensitive' | 'critical'
export type AuditKind = 'login' | 'logout' | 'loginFailed' | 'caseCreated' | 'caseUnlocked' | 'caseLocked' | 'unlockFailed'
  | 'caseDeleted' | 'fileAdded' | 'fileTrashed' | 'fileRestored' | 'keyRecovered' | 'mfaChanged'

export interface AccountDTO { id: string; email: string; username: string; backup_email?: string | null; mfa_enabled: boolean; created_at: string }
export interface SessionDTO { access_token: string; refresh_token: string; expires_at: string; account: AccountDTO }
export interface CaseRecord {
  id: string; sealed_header: Uint8Array; recovery_wrapped_key: Uint8Array | null; file_count: number; storage_bytes: number
  revision: number; created_at: string; updated_at: string; deleted_at: string | null
}
export interface FileRecord {
  id: string; case_id: string; sealed_metadata: Uint8Array; ciphertext_size: number; ciphertext_sha256: string
  revision: number; created_at: string; updated_at: string; deleted_at: string | null
}
export interface FileVersionDTO { id: string; file_id: string; sealed_metadata: Uint8Array; ciphertext_size: number; ciphertext_sha256: string; created_at: string }
export interface StorageUsageDTO { used_bytes: number; limit_bytes: number; per_case: { case_id: string; bytes: number }[] }
export interface AuditEventDTO { id: string; kind: AuditKind; case_id?: string | null; device_name: string; ip_hint?: string | null; at: string }
export interface SessionInfoDTO {
  id: string; device_name: string; platform: string; app_version?: string | null; approx_location?: string | null
  created_at: string; last_active_at: string; is_current: boolean
}
export interface PlanDTO { id: string; title: string; storage_bytes: number; price_minor: number; currency: string; period: 'free' | 'month' | 'year' }
export interface SubscriptionDTO { plan_id: string; status: 'active' | 'cancelled' | 'expired'; renews_at?: string | null }
export interface MFASetupDTO { method: 'authenticator' | 'sms'; otpauth_uri?: string | null }

export interface ChatUserDTO { id: string; username: string; identity_key: Uint8Array }
export interface ChatEnvelopeDTO { id: string; sender_id: string; recipient_id: string; version: number; ciphertext: Uint8Array; sent_at: string; expires_at?: string | null }

export type APIErrorCode = 'unauthorized' | 'mfa_invalid' | 'forbidden' | 'not_found' | 'conflict' | 'quota_exceeded'
  | 'integrity_failed' | 'rate_limited' | 'validation' | 'server' | 'not_implemented' | 'network'

export class APIError extends Error {
  constructor(public code: APIErrorCode, message: string, public limitBytes?: number, public retryAfter?: number) { super(message) }
}

/** Дата для сервера: «2025-01-15T10:30:00Z». */
export function wireDate(d = new Date()): string { return d.toISOString().replace(/\.\d{3}Z$/, 'Z') }

const SESSION_KEY = 'lokey.session'

function deviceName(): string {
  const ua = navigator.userAgent
  const browser = /Edg\//.test(ua) ? 'Edge' : /OPR\//.test(ua) ? 'Opera' : /Firefox\//.test(ua) ? 'Firefox'
    : /Chrome\//.test(ua) ? 'Chrome' : /Safari\//.test(ua) ? 'Safari' : 'Браузер'
  const os = /iPhone|iPad/.test(ua) ? 'iOS' : /Android/.test(ua) ? 'Android' : /Mac OS X/.test(ua) ? 'macOS'
    : /Windows/.test(ua) ? 'Windows' : /Linux/.test(ua) ? 'Linux' : ''
  return os ? `${browser} · ${os}` : browser
}

const statusCode: Record<number, APIErrorCode> = { 400: 'validation', 401: 'unauthorized', 403: 'forbidden', 404: 'not_found', 409: 'conflict', 413: 'quota_exceeded', 422: 'integrity_failed', 429: 'rate_limited' }

// Поля Data в DTO
const BYTES_IN = ['sealed_header', 'recovery_wrapped_key', 'sealed_metadata', 'identity_key', 'ciphertext']
function decodeBytes<T>(o: unknown): T {
  if (Array.isArray(o)) return o.map((x) => decodeBytes(x)) as T
  if (o && typeof o === 'object') {
    const r: Record<string, unknown> = { ...(o as Record<string, unknown>) }
    for (const k of BYTES_IN) if (typeof r[k] === 'string') r[k] = unb64(r[k] as string)
    return r as T
  }
  return o as T
}
function encodeBody(o: unknown): string {
  return JSON.stringify(o, (_k, v) => (v instanceof Uint8Array ? b64(v) : v))
}

type Listener = () => void

class HTTP {
  private session: SessionDTO | null = null
  private refreshing: Promise<SessionDTO> | null = null
  private listeners = new Set<Listener>()

  constructor() {
    try { const s = localStorage.getItem(SESSION_KEY); if (s) this.session = JSON.parse(s) } catch { /* пусто */ }
  }
  onSignedOut(l: Listener) { this.listeners.add(l); return () => this.listeners.delete(l) }
  current() { return this.session }
  setSession(s: SessionDTO | null) {
    this.session = s
    if (s) localStorage.setItem(SESSION_KEY, JSON.stringify(s)); else localStorage.removeItem(SESSION_KEY)
  }

  private async refresh(): Promise<SessionDTO> {
    if (this.refreshing) return this.refreshing
    const rt = this.session?.refresh_token
    if (!rt) throw new APIError('unauthorized', '')
    this.refreshing = (async () => {
      try {
        const s = await this.request<SessionDTO>('POST', '/v1/auth/refresh', { body: { refresh_token: rt }, auth: false, retry: false })
        this.setSession(s)
        return s
      } catch (e) {
        // Сессию стираем, только если сервер отказал; сбой сети не разлогинивает.
        if (e instanceof APIError && ['unauthorized', 'forbidden', 'mfa_invalid'].includes(e.code)) {
          this.setSession(null)
          this.listeners.forEach((l) => l())
          throw new APIError('unauthorized', '')
        }
        throw e
      } finally { this.refreshing = null }
    })()
    return this.refreshing
  }

  async raw(method: string, path: string, opts: {
    body?: BodyInit | null; contentType?: string; headers?: Record<string, string>; auth?: boolean; retry?: boolean
    query?: Record<string, string>; onProgress?: (f: number) => void
  } = {}): Promise<Response> {
    const { auth = true, retry = true } = opts
    const url = new URL(API_BASE + path, location.origin)
    if (opts.query) for (const [k, v] of Object.entries(opts.query)) url.searchParams.set(k, v)
    const headers: Record<string, string> = {
      Accept: path.endsWith('/blob') ? 'application/octet-stream' : 'application/json',
      'X-Platform': 'web', 'X-Device-Name': deviceName(), 'X-App-Version': 'web-0.1', ...opts.headers,
    }
    if (opts.contentType) headers['Content-Type'] = opts.contentType
    if (auth) {
      const tok = this.session?.access_token
      if (!tok) throw new APIError('unauthorized', '')
      headers.Authorization = `Bearer ${tok}`
    }
    let resp: Response
    try {
      if (opts.onProgress && opts.body instanceof Blob) resp = await xhrUpload(method, url.toString(), headers, opts.body, opts.onProgress)
      else resp = await fetch(url, { method, headers, body: opts.body ?? undefined, cache: 'no-store', credentials: 'omit' })
    } catch {
      throw new APIError('network', 'Нет соединения. Проверьте интернет')
    }
    if (resp.status === 401 && auth && retry) {
      await this.refresh()
      return this.raw(method, path, { ...opts, retry: false })
    }
    if (!resp.ok) {
      let env: { code?: string; message?: string; limit_bytes?: number; retry_after_seconds?: number } = {}
      try { env = await resp.json() } catch { /* без конверта */ }
      const code = (env.code as APIErrorCode) ?? statusCode[resp.status] ?? 'server'
      throw new APIError(code, env.message ?? '', env.limit_bytes ?? undefined,
        env.retry_after_seconds ?? (Number(resp.headers.get('Retry-After')) || undefined))
    }
    return resp
  }

  async request<T>(method: string, path: string, opts: { body?: unknown; headers?: Record<string, string>; auth?: boolean; retry?: boolean; query?: Record<string, string> } = {}): Promise<T> {
    const resp = await this.raw(method, path, {
      ...opts, body: opts.body === undefined ? undefined : encodeBody(opts.body),
      contentType: opts.body === undefined ? undefined : 'application/json',
    })
    if (resp.status === 204) return undefined as T
    const text = await resp.text()
    if (!text) return undefined as T
    try { return decodeBytes<T>(JSON.parse(text)) } catch { throw new APIError('server', 'Некорректный ответ сервера') }
  }
}

function xhrUpload(method: string, url: string, headers: Record<string, string>, body: Blob, onProgress: (f: number) => void): Promise<Response> {
  return new Promise((resolve, reject) => {
    const x = new XMLHttpRequest()
    x.open(method, url)
    for (const [k, v] of Object.entries(headers)) x.setRequestHeader(k, v)
    x.upload.onprogress = (e) => { if (e.lengthComputable) onProgress(e.loaded / e.total) }
    x.onload = () => resolve(new Response(x.status === 204 ? null : x.responseText, { status: x.status, headers: { 'Content-Type': x.getResponseHeader('Content-Type') ?? '' } }))
    x.onerror = () => reject(new TypeError('network'))
    x.send(body)
  })
}

export const http = new HTTP()

export const api = {
  auth: {
    register: (email: string, username: string, password: string) =>
      http.request<SessionDTO>('POST', '/v1/auth/register', { body: { email, username, password }, auth: false }),
    login: (identifier: string, password: string) =>
      http.request<{ session?: SessionDTO; mfa_challenge_id?: string }>('POST', '/v1/auth/login', { body: { identifier, password }, auth: false }),
    verifyMFA: (challenge_id: string, code: string) =>
      http.request<SessionDTO>('POST', '/v1/auth/mfa/verify', { body: { challenge_id, code }, auth: false }),
    logout: () => http.request<void>('POST', '/v1/auth/logout'),
    requestPasswordReset: (email: string) => http.request<void>('POST', '/v1/auth/password-reset', { body: { email }, auth: false }),
    confirmPasswordReset: (email: string, code: string, new_password: string) =>
      http.request<void>('POST', '/v1/auth/password-reset/confirm', { body: { email, code, new_password }, auth: false }),
  },
  account: {
    me: () => http.request<AccountDTO>('GET', '/v1/account'),
    updateBackupEmail: (backup_email: string | null) => http.request<AccountDTO>('PATCH', '/v1/account', { body: { backup_email } }),
    setMFA: (enabled: boolean, method: 'authenticator' | 'sms') => http.request<MFASetupDTO | undefined>('PUT', '/v1/account/mfa', { body: { enabled, method } }),
    storage: () => http.request<StorageUsageDTO>('GET', '/v1/account/storage'),
    sessions: () => http.request<SessionInfoDTO[]>('GET', '/v1/account/sessions'),
    revokeSession: (id: string) => http.request<void>('DELETE', `/v1/account/sessions/${id}`),
    revokeOthers: () => http.request<void>('POST', '/v1/account/sessions/revoke-others'),
  },
  cases: {
    list: () => http.request<CaseRecord[]>('GET', '/v1/cases'),
    create: (r: CaseRecord) => http.request<CaseRecord>('POST', '/v1/cases', { body: r }),
    update: (r: CaseRecord, expected: number) => http.request<CaseRecord>('PUT', `/v1/cases/${r.id}`, { body: r, headers: { 'If-Match': String(expected) } }),
    purge: (id: string) => http.request<void>('DELETE', `/v1/cases/${id}`),
  },
  files: {
    list: (caseId: string) => http.request<FileRecord[]>('GET', `/v1/cases/${caseId}/files`),
    trash: () => http.request<FileRecord[]>('GET', '/v1/trash/files'),
    create: (r: FileRecord) => http.request<FileRecord>('POST', '/v1/files', { body: r }),
    update: (r: FileRecord, expected: number) => http.request<FileRecord>('PUT', `/v1/files/${r.id}`, { body: r, headers: { 'If-Match': String(expected) } }),
    upload: async (id: string, blob: Uint8Array, sha: string, onProgress?: (f: number) => void) => {
      await http.raw('PUT', `/v1/files/${id}/blob`, { body: new Blob([blob as BlobPart]), contentType: 'application/octet-stream', headers: { 'X-Content-SHA256': sha }, onProgress: onProgress ?? (() => {}) })
    },
    download: async (id: string) => new Uint8Array(await (await http.raw('GET', `/v1/files/${id}/blob`)).arrayBuffer()),
    softDelete: (id: string) => http.request<void>('POST', `/v1/files/${id}/trash`),
    restore: (id: string) => http.request<FileRecord>('POST', `/v1/files/${id}/restore`, { body: {} }),
    purge: (id: string) => http.request<void>('DELETE', `/v1/files/${id}`),
    versions: (id: string) => http.request<FileVersionDTO[]>('GET', `/v1/files/${id}/versions`),
    replace: (id: string, body: { sealed_metadata: Uint8Array; ciphertext_size: number; ciphertext_sha256: string; expected_revision: number }) =>
      http.request<FileRecord>('POST', `/v1/files/${id}/versions`, { body }),
    downloadVersion: async (vid: string) => new Uint8Array(await (await http.raw('GET', `/v1/file-versions/${vid}/blob`)).arrayBuffer()),
    restoreVersion: (id: string, vid: string) => http.request<FileRecord>('POST', `/v1/files/${id}/versions/${vid}/restore`, { body: {} }),
  },
  audit: {
    list: (limit: number) => http.request<AuditEventDTO[]>('GET', '/v1/audit', { query: { limit: String(limit) } }),
    record: (kind: AuditKind, case_id: string | null) => http.request<void>('POST', '/v1/audit', { body: { kind, case_id } }),
  },
  chat: {
    registerIdentity: (public_key: Uint8Array) => http.request<ChatUserDTO>('PUT', '/v1/chat/identity', { body: { public_key } }),
    resetIdentity: (public_key: Uint8Array) => http.request<ChatUserDTO>('PUT', '/v1/chat/identity/reset', { body: { public_key } }),
    findUser: (id: string) => http.request<ChatUserDTO>('GET', `/v1/chat/users/${encodeURIComponent(id)}`),
    send: (env: ChatEnvelopeDTO) => http.request<void>('POST', '/v1/chat/messages', { body: env }),
    fetch: (limit = 100) => http.request<ChatEnvelopeDTO[]>('GET', '/v1/chat/messages', { query: { limit: String(limit) } }),
    ack: (ids: string[]) => http.request<void>('POST', '/v1/chat/messages/ack', { body: { ids } }),
  },
  billing: {
    plans: () => http.request<PlanDTO[]>('GET', '/v1/billing/plans'),
    subscription: () => http.request<SubscriptionDTO>('GET', '/v1/billing/subscription'),
    cancel: () => http.request<SubscriptionDTO>('POST', '/v1/billing/cancel', { body: {} }),
  },
}
