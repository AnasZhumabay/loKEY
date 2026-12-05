// Вкладки «Избранное» и «Журнал», экран «Корзина».
import { useEffect, useMemo, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { Star, RotateCcw, Trash2, UserCheck, LogOut, UserX, FolderPlus, LockOpen, Lock, ShieldX, FileUp, Undo2, KeyRound, ShieldEllipsis, RefreshCw } from 'lucide-react'
import { useStore, fmtBytes, fmtDate } from '../lib/store'
import { vault, VaultFile, AuditEvent } from '../lib/vault'
import type { AuditKind } from '../lib/api'
import { BackButton, Appear, EmptyNote, Confirm, Spinner, kindLabel } from '../ui/kit'
import { FileRow } from './Case'
import { Swing } from '../ui/delight'

export function Favorites() {
  const store = useStore()
  const nav = useNavigate()
  const [files, setFiles] = useState<VaultFile[] | null>(null)
  const openKey = store.cases.filter((c) => c.isUnlocked).map((c) => c.id).join()
  useEffect(() => { vault.favoriteFiles().then(setFiles).catch((e) => { store.fail(e); setFiles([]) }) }, [openKey]) // eslint-disable-line react-hooks/exhaustive-deps
  const favCases = store.cases.filter((c) => c.favorite)
  const locked = store.cases.filter((c) => !c.isUnlocked).length
  return (
    <div className="screen stack">
      <div className="glow" />
      <h1 className="h-xl" style={{ marginTop: 8 }}>Избранное</h1>
      {favCases.length > 0 && (
        <div className="chips">
          {favCases.map((c) => (
            <button key={c.id} className="chip" onClick={() => nav(c.isUnlocked ? `/case/${c.id}` : `/unlock/${c.id}`)}>
              {c.isUnlocked ? <LockOpen size={14} color="var(--accent)" /> : <Lock size={14} />}{c.name}
            </button>
          ))}
        </div>
      )}
      {!files ? <div className="skeleton" style={{ height: 140 }} /> : !files.length ? (
        <EmptyNote><Swing><Star size={26} style={{ display: 'block', margin: '0 auto 8px' }} /></Swing><br />Отмечайте файлы звёздочкой — они появятся здесь.{locked > 0 && <><br />Файлы из закрытых кейсов ({locked}) не показываются.</>}</EmptyNote>
      ) : (
        <div className="card r24 rows" style={{ padding: '0 16px' }}>
          {files.map((f, i) => <Appear key={f.id} i={i}><FileRow f={f} subtitle={`${vault.caseName(f.caseID)} · ${fmtBytes(f.bytes)}`} onClick={() => nav(`/file/${f.id}`)} /></Appear>)}
        </div>
      )}
      {files && files.length > 0 && locked > 0 && <div className="muted" style={{ fontSize: 13, fontWeight: 600, textAlign: 'center' }}>Ещё {locked} кейс(а) закрыты — их избранное скрыто</div>}
    </div>
  )
}

const kindMeta: Record<AuditKind, { icon: typeof Star; color: string; one: string; many?: string }> = {
  login: { icon: UserCheck, color: 'var(--text2)', one: 'Вход выполнен' },
  logout: { icon: LogOut, color: 'var(--text2)', one: 'Выход из аккаунта' },
  loginFailed: { icon: UserX, color: 'var(--danger)', one: 'Неудачная попытка входа', many: 'Неудачные попытки входа' },
  caseCreated: { icon: FolderPlus, color: 'var(--purple)', one: 'Кейс создан' },
  caseUnlocked: { icon: LockOpen, color: 'var(--accent)', one: 'Кейс открыт' },
  caseLocked: { icon: Lock, color: 'var(--accent)', one: 'Кейс закрыт' },
  unlockFailed: { icon: ShieldX, color: 'var(--danger)', one: 'Неверный ключ', many: 'Неверные ключи' },
  caseDeleted: { icon: Trash2, color: 'var(--danger)', one: 'Кейс удалён' },
  fileAdded: { icon: FileUp, color: 'var(--text2)', one: 'Файл добавлен', many: 'Файлы добавлены' },
  fileTrashed: { icon: Trash2, color: 'var(--warn)', one: 'Файл удалён', many: 'Файлы удалены' },
  fileRestored: { icon: Undo2, color: 'var(--text2)', one: 'Файл восстановлен', many: 'Файлы восстановлены' },
  keyRecovered: { icon: KeyRound, color: 'var(--purple)', one: 'Доступ восстановлен' },
  mfaChanged: { icon: ShieldEllipsis, color: 'var(--text2)', one: 'Двухфакторная защита изменена' },
}
type JFilter = 'all' | 'logins' | 'cases' | 'files' | 'errors'
const jf: { v: JFilter; t: string; k?: AuditKind[] }[] = [
  { v: 'all', t: 'Все' }, { v: 'logins', t: 'Входы', k: ['login', 'logout', 'loginFailed', 'mfaChanged'] },
  { v: 'cases', t: 'Кейсы', k: ['caseCreated', 'caseUnlocked', 'caseLocked', 'caseDeleted', 'keyRecovered'] },
  { v: 'files', t: 'Файлы', k: ['fileAdded', 'fileTrashed', 'fileRestored'] }, { v: 'errors', t: 'Ошибки', k: ['loginFailed', 'unlockFailed'] },
]
function dayTitle(d: Date) {
  const t = new Date(); t.setHours(0, 0, 0, 0)
  const x = new Date(d); x.setHours(0, 0, 0, 0)
  const diff = (t.getTime() - x.getTime()) / 864e5
  return diff === 0 ? 'Сегодня' : diff === 1 ? 'Вчера' : d.toLocaleDateString('ru-RU', { day: 'numeric', month: 'long', year: d.getFullYear() === t.getFullYear() ? undefined : 'numeric' })
}

export function Journal() {
  const [events, setEvents] = useState<AuditEvent[] | null>(null)
  const [filter, setFilter] = useState<JFilter>('all')
  const [err, setErr] = useState('')
  const load = () => { setErr(''); vault.auditLog(300).then(setEvents).catch((e) => { setErr(e.message); setEvents([]) }) }
  useEffect(load, []) // eslint-disable-line react-hooks/exhaustive-deps

  // Склейка подряд идущих одинаковых событий (как в iOS) и группировка по дням.
  const groups = useMemo(() => {
    const f = jf.find((x) => x.v === filter)!
    const list = (events ?? []).filter((e) => !f.k || f.k.includes(e.kind))
    const merged: (AuditEvent & { n: number })[] = []
    for (const e of list) {
      const last = merged[merged.length - 1]
      if (last && last.kind === e.kind && last.caseName === e.caseName && last.deviceName === e.deviceName && Math.abs(+last.at - +e.at) < 10 * 60_000) last.n++
      else merged.push({ ...e, n: 1 })
    }
    const out: { day: string; items: typeof merged }[] = []
    for (const e of merged) {
      const d = dayTitle(e.at)
      if (out[out.length - 1]?.day !== d) out.push({ day: d, items: [] })
      out[out.length - 1].items.push(e)
    }
    return out
  }, [events, filter])
  const week = (events ?? []).filter((e) => Date.now() - +e.at < 7 * 864e5)
  const fails = week.filter((e) => e.kind === 'unlockFailed' || e.kind === 'loginFailed').length

  return (
    <div className="screen medium stack">
      <div className="glow" />
      <div className="row" style={{ marginTop: 8 }}><h1 className="h-xl spacer">Журнал</h1><button className="icon-btn" aria-label="Обновить" onClick={load}><RefreshCw size={18} /></button></div>
      <div className="grid2">
        <div className="card r20" style={{ padding: 16 }}><div className="caps">За 7 дней</div><div style={{ fontSize: 30, fontWeight: 800 }}>{week.length}</div><div className="muted" style={{ fontSize: 13, fontWeight: 600 }}>событий</div></div>
        <div className="card r20" style={{ padding: 16, borderColor: fails ? 'color-mix(in srgb, var(--danger) 40%, transparent)' : undefined }}><div className="caps">Ошибки</div><div style={{ fontSize: 30, fontWeight: 800, color: fails ? 'var(--danger)' : undefined }}>{fails}</div><div className="muted" style={{ fontSize: 13, fontWeight: 600 }}>{fails ? 'проверьте устройства' : 'всё спокойно'}</div></div>
      </div>
      <div className="chips">{jf.map((x) => <button key={x.v} className={`chip${filter === x.v ? ' on' : ''}`} onClick={() => setFilter(x.v)}>{x.t}</button>)}</div>
      {!events ? <div className="skeleton" style={{ height: 240 }} /> : err ? <EmptyNote>{err}</EmptyNote> : !groups.length ? <EmptyNote>Событий пока нет</EmptyNote> : groups.map((g) => (
        <div key={g.day}>
          <div className="caps" style={{ margin: '4px 0 8px 4px' }}>{g.day}</div>
          <div className="card r24 rows" style={{ padding: '0 16px' }}>
            {g.items.map((e, i) => {
              const m = kindMeta[e.kind] ?? kindMeta.login
              const I = m.icon
              return (
                <Appear key={e.id} i={i} className="list-row" style={{ cursor: 'default' }}>
                  <span style={{ width: 40, height: 40, borderRadius: 12, display: 'grid', placeItems: 'center', color: m.color, background: `color-mix(in srgb, ${m.color} 14%, transparent)`, flex: 'none' }}><I size={18} /></span>
                  <span style={{ flex: 1, minWidth: 0 }}>
                    <div style={{ fontWeight: 700, fontSize: 15 }}>{e.n > 1 && m.many ? m.many : m.one}{e.n > 1 && <span className="muted"> ×{e.n}</span>}</div>
                    <div className="muted ellipsis" style={{ fontSize: 13, fontWeight: 500 }}>{[e.caseName, e.deviceName].filter(Boolean).join(' · ')}</div>
                  </span>
                  <span className="muted mono" style={{ fontSize: 12, fontWeight: 600 }}>{e.at.toLocaleTimeString('ru-RU', { hour: '2-digit', minute: '2-digit' })}</span>
                </Appear>
              )
            })}
          </div>
        </div>
      ))}
    </div>
  )
}

export function Trash() {
  const store = useStore()
  const nav = useNavigate()
  const [files, setFiles] = useState<VaultFile[] | null>(null)
  const [busy, setBusy] = useState<string | null>(null)
  const [purge, setPurge] = useState<VaultFile | null>(null)
  const [purgeAll, setPurgeAll] = useState(false)
  const load = () => vault.listTrash().then(setFiles).catch((e) => { store.fail(e); setFiles([]) })
  useEffect(() => { load() }, []) // eslint-disable-line react-hooks/exhaustive-deps
  const days = (f: VaultFile) => Math.max(0, 30 - Math.floor((Date.now() - +(f.deletedAt ?? f.updatedAt)) / 864e5))
  const after = () => { load(); store.refreshCases(); store.refreshStorage() }
  return (
    <div className="screen medium no-tab stack">
      <div className="glow" />
      <div className="row"><BackButton onClick={() => nav(-1)} /></div>
      <div className="row"><h1 className="h-xl spacer">Корзина</h1>{!!files?.length && <button className="btn-link" style={{ color: 'var(--danger)' }} onClick={() => setPurgeAll(true)}>Очистить</button>}</div>
      <p className="sub" style={{ margin: 0 }}>Файлы хранятся здесь 30 дней, потом стираются с сервера. Названия видны только для открытых кейсов.</p>
      {!files ? <div className="skeleton" style={{ height: 160 }} /> : !files.length ? <EmptyNote><Swing><Trash2 size={26} style={{ display: 'block', margin: '0 auto 8px' }} /></Swing><br />Корзина пуста</EmptyNote> : (
        <div className="card r24 rows" style={{ padding: '0 16px' }}>
          {files.map((f, i) => (
            <Appear key={f.id} i={i} className="list-row">
              <span className={`file-badge ${f.kind}`}>{f.sealed ? <Lock size={18} color="var(--muted)" /> : kindLabel[f.kind]}</span>
              <span style={{ flex: 1, minWidth: 0 }}>
                <div className="ellipsis" style={{ fontWeight: 700 }}>{f.sealed ? 'Файл закрытого кейса' : f.name}</div>
                <div className="muted ellipsis" style={{ fontSize: 13, fontWeight: 500 }}>{vault.caseName(f.caseID)} · удалён {fmtDate(f.deletedAt ?? f.updatedAt)} · ещё {days(f)} дн.</div>
              </span>
              <button className="icon-btn" aria-label="Восстановить" disabled={!!busy} onClick={async () => { setBusy(f.id); try { await vault.restoreFile(f.id); store.toast('Файл восстановлен'); after() } catch (e) { store.fail(e) } finally { setBusy(null) } }}>
                {busy === f.id ? <Spinner /> : <RotateCcw size={17} color="var(--accent)" />}
              </button>
              <button className="icon-btn" aria-label="Удалить навсегда" onClick={() => setPurge(f)}><Trash2 size={17} color="var(--danger)" /></button>
            </Appear>
          ))}
        </div>
      )}
      <Confirm open={!!purge} onClose={() => setPurge(null)} danger title="Удалить навсегда?" message="Файл сотрётся с сервера. Отменить нельзя." action="Удалить"
        onConfirm={async () => { if (!purge) return; try { await vault.purgeFile(purge.id); after() } catch (e) { store.fail(e) } }} />
      <Confirm open={purgeAll} onClose={() => setPurgeAll(false)} danger title="Очистить корзину?" message={`${files?.length ?? 0} файл(ов) сотрутся с сервера навсегда.`} action="Очистить"
        onConfirm={async () => { try { for (const f of files ?? []) await vault.purgeFile(f.id); store.toast('Корзина очищена'); after() } catch (e) { store.fail(e) } }} />
    </div>
  )
}
