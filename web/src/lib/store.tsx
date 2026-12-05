// Аналог App/AppStore.swift для веба.
import { createContext, useCallback, useContext, useEffect, useLayoutEffect, useMemo, useRef, useState, ReactNode } from 'react'
import { AnimatePresence, motion } from 'framer-motion'
import { CircleCheck, CircleAlert } from 'lucide-react'
import { api, http, AccountDTO } from './api'
import { vault, VaultCase, VaultError } from './vault'
import { clearThumbs } from '../ui/thumbs'
import { chat } from './chat'

export type Theme = 'dark' | 'light' | 'system'
interface Toast { id: number; text: string; kind: 'ok' | 'error' }
export interface Storage { usedBytes: number; limitBytes: number; perCase: { caseID: string; name: string; level: string; bytes: number }[] }

interface Store {
  account: AccountDTO | null
  booting: boolean
  cases: VaultCase[]
  casesLoaded: boolean
  storage: Storage | null
  secondsLeft: number | null
  lockWave: number
  autoLockMinutes: number
  theme: Theme
  signIn(a: AccountDTO): void
  signOut(): Promise<void>
  refreshCases(): Promise<void>
  refreshStorage(): Promise<void>
  setAccount(a: AccountDTO): void
  lockAll(): void
  lockCase(id: string): void
  setAutoLock(m: number): void
  setTheme(t: Theme): void
  toast(text: string, kind?: 'ok' | 'error'): void
  fail(e: unknown): void
}

const Ctx = createContext<Store | null>(null)
export const useStore = () => { const s = useContext(Ctx); if (!s) throw new Error('no store'); return s }

const pref = (k: string, d: string) => { try { return localStorage.getItem(k) ?? d } catch { return d } }

export function StoreProvider({ children }: { children: ReactNode }) {
  const [account, setAccountState] = useState<AccountDTO | null>(http.current()?.account ?? null)
  const [booting, setBooting] = useState(!!http.current())
  const [cases, setCases] = useState<VaultCase[]>([])
  const [casesLoaded, setCasesLoaded] = useState(false)
  const [storage, setStorage] = useState<Storage | null>(null)
  const [toasts, setToasts] = useState<Toast[]>([])
  const [theme, setThemeState] = useState<Theme>(pref('lokey.theme', 'dark') as Theme)
  const [autoLockMinutes, setAutoLockMinutes] = useState(Number(pref('lokey.autolock', '15')))
  const [secondsLeft, setSecondsLeft] = useState<number | null>(null)
  const [lockWave, setLockWave] = useState(0)
  const lastActive = useRef(Date.now())

  const toast = useCallback((text: string, kind: 'ok' | 'error' = 'ok') => {
    const id = Date.now() + Math.random()
    setToasts((t) => [...t.slice(-2), { id, text, kind }])
    setTimeout(() => setToasts((t) => t.filter((x) => x.id !== id)), kind === 'error' ? 4200 : 2600)
  }, [])
  const fail = useCallback((e: unknown) => {
    toast(e instanceof VaultError ? e.message : e instanceof Error && e.message ? e.message : 'Что-то пошло не так', 'error')
  }, [toast])

  const reset = useCallback(() => {
    vault.setAccount(null); setAccountState(null); setCases([]); setCasesLoaded(false); setStorage(null)
  }, [])

  const refreshCases = useCallback(async () => {
    try { setCases(await vault.listCases()); setCasesLoaded(true) } catch (e) {
      if (e instanceof VaultError && e.kind === 'auth') return
      fail(e)
    }
  }, [fail])
  const refreshStorage = useCallback(async () => { try { setStorage(await vault.storageUsage()) } catch { /* не критично */ } }, [])

  // Восстановление сессии
  useEffect(() => {
    const off = http.onSignedOut(() => { chat.reset(); reset() })
    if (http.current()) {
      vault.setAccount(http.current()!.account)
      api.account.me().then((a) => { vault.setAccount(a); setAccountState(a) }).catch(() => { if (!http.current()) reset() }).finally(() => setBooting(false))
    }
    return () => { off() }
  }, [reset])

  useEffect(() => { if (account) { refreshCases(); refreshStorage() } }, [account?.id]) // eslint-disable-line react-hooks/exhaustive-deps

  // Тема (layout-эффект: нужен синхронно для смены темы кругом)
  useLayoutEffect(() => {
    const apply = () => {
      const t = theme === 'system' ? (matchMedia('(prefers-color-scheme: light)').matches ? 'light' : 'dark') : theme
      document.documentElement.dataset.theme = t
      document.querySelector('meta[name="theme-color"]')?.setAttribute('content', t === 'light' ? '#F4F5F7' : '#0E1115')
    }
    apply()
    const mq = matchMedia('(prefers-color-scheme: light)')
    mq.addEventListener('change', apply)
    return () => mq.removeEventListener('change', apply)
  }, [theme])

  const lockAll = useCallback(() => {
    vault.lockAll(); clearThumbs()
    setCases((cs) => { if (cs.some((c) => c.isUnlocked)) setLockWave((w) => w + 1); return cs.map((c) => ({ ...c, isUnlocked: false })) })
  }, [])
  const lockCase = useCallback((id: string) => {
    vault.lockCase(id); clearThumbs(id)
    setCases((cs) => cs.map((c) => (c.id === id ? { ...c, isUnlocked: false } : c)))
  }, [])

  // Автоблокировка по бездействию + при уходе со вкладки надолго
  useEffect(() => {
    const bump = () => { lastActive.current = Date.now() }
    const evs = ['pointerdown', 'keydown', 'wheel', 'touchstart'] as const
    evs.forEach((e) => window.addEventListener(e, bump, { passive: true }))
    const t = setInterval(() => {
      const anyOpen = cases.some((c) => c.isUnlocked)
      if (!anyOpen) { setSecondsLeft(null); return }
      const left = Math.max(0, Math.round(autoLockMinutes * 60 - (Date.now() - lastActive.current) / 1000))
      setSecondsLeft(left)
      if (left === 0) { lockAll(); toast('Кейсы закрыты автоматически') }
    }, 1000)
    return () => { evs.forEach((e) => window.removeEventListener(e, bump)); clearInterval(t) }
  }, [cases, autoLockMinutes, lockAll, toast])

  // Сочетание клавиш «закрыть все»: Shift+Cmd/Ctrl+L
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if ((e.metaKey || e.ctrlKey) && e.shiftKey && e.key.toLowerCase() === 'l') { e.preventDefault(); lockAll(); toast('Все кейсы закрыты') }
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [lockAll, toast])

  const value = useMemo<Store>(() => ({
    account, booting, cases, casesLoaded, storage, secondsLeft, lockWave, autoLockMinutes, theme,
    signIn: (a) => { vault.setAccount(a); setAccountState(a) },
    signOut: async () => {
      vault.lockAll(); clearThumbs(); chat.reset()
      try { await api.auth.logout() } catch { /* всё равно выходим */ }
      http.setSession(null)
      reset()
    },
    refreshCases, refreshStorage,
    setAccount: (a) => setAccountState(a),
    lockAll, lockCase,
    setAutoLock: (m) => { setAutoLockMinutes(m); localStorage.setItem('lokey.autolock', String(m)) },
    setTheme: (t) => { setThemeState(t); localStorage.setItem('lokey.theme', t) },
    toast, fail,
  }), [account, booting, cases, casesLoaded, storage, secondsLeft, lockWave, autoLockMinutes, theme, refreshCases, refreshStorage, lockAll, lockCase, toast, fail, reset])

  return (
    <Ctx.Provider value={value}>
      {children}
      <div className="toasts" aria-live="polite">
        <AnimatePresence>
          {toasts.map((t) => (
            <motion.div key={t.id} className={`toast ${t.kind}`} initial={{ opacity: 0, y: -16, scale: 0.96 }} animate={{ opacity: 1, y: 0, scale: 1 }} exit={{ opacity: 0, y: -10 }}>
              {t.kind === 'ok' ? <CircleCheck size={18} color="var(--accent)" /> : <CircleAlert size={18} color="var(--danger)" />}
              {t.text}
            </motion.div>
          ))}
        </AnimatePresence>
      </div>
    </Ctx.Provider>
  )
}

export function fmtBytes(n: number): string {
  if (n < 1000) return `${n} Б`
  const u = ['KB', 'MB', 'GB', 'TB']
  let v = n / 1000, i = 0
  while (v >= 1000 && i < u.length - 1) { v /= 1000; i++ }
  return `${v >= 100 || i === 0 ? Math.round(v) : v.toFixed(1).replace('.0', '')} ${u[i]}`
}
export const fmtClock = (s: number) => `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`
export function plural(n: number, one: string, few: string, many: string) {
  const m10 = n % 10, m100 = n % 100
  return m10 === 1 && m100 !== 11 ? one : m10 >= 2 && m10 <= 4 && (m100 < 10 || m100 >= 20) ? few : many
}
export const fmtDate = (d: Date) => d.toLocaleDateString('ru-RU', { day: 'numeric', month: 'short' })
export const fmtDateTime = (d: Date) => d.toLocaleString('ru-RU', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })

export function downloadBytes(data: Uint8Array, name: string, type = 'application/octet-stream') {
  const url = URL.createObjectURL(new Blob([data as BlobPart], { type }))
  const a = document.createElement('a')
  a.href = url; a.download = name; a.rel = 'noopener'
  document.body.appendChild(a); a.click(); a.remove()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}
