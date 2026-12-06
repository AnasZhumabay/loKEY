import { ReactNode, useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { ChevronRight, Mail, ShieldCheck, MonitorSmartphone, HardDrive, Timer, Palette, Trash2, Info, LogOut, Smartphone, Laptop, Moon, Sun, MonitorCog, Check, Keyboard, Copy } from 'lucide-react'
import { flushSync } from 'react-dom'
import { useStore, fmtBytes, fmtDateTime, Theme } from '../lib/store'
import { themeReveal } from '../ui/delight'
import { api, SessionInfoDTO, PlanDTO, SubscriptionDTO } from '../lib/api'
import { BackButton, Sheet, SheetHeader, Field, Confirm, Spinner, Appear, EmptyNote, Brand } from '../ui/kit'

function Row({ icon, title, value, onClick, danger }: { icon: ReactNode; title: string; value?: ReactNode; onClick?: () => void; danger?: boolean }) {
  return (
    <button className="list-row" onClick={onClick} style={{ color: danger ? 'var(--danger)' : undefined, minHeight: 58 }}>
      <span style={{ width: 36, height: 36, borderRadius: 11, display: 'grid', placeItems: 'center', flex: 'none', color: danger ? 'var(--danger)' : 'var(--accent)', background: `color-mix(in srgb, ${danger ? 'var(--danger)' : 'var(--accent)'} 13%, transparent)` }}>{icon}</span>
      <span className="spacer" style={{ fontWeight: 700, fontSize: 16 }}>{title}</span>
      {value != null && <span className="muted ellipsis" style={{ fontSize: 14, fontWeight: 600, maxWidth: '45%' }}>{value}</span>}
      {!danger && <ChevronRight size={17} color="var(--muted)" />}
    </button>
  )
}
function Group({ title, children }: { title?: string; children: ReactNode }) {
  return <div>{title && <div className="caps" style={{ margin: '0 0 8px 4px' }}>{title}</div>}<div className="card r24 rows" style={{ padding: '0 16px' }}>{children}</div></div>
}

export default function Settings() {
  const store = useStore()
  const nav = useNavigate()
  const a = store.account
  const [sheet, setSheet] = useState<null | 'email' | 'mfa' | 'autolock' | 'theme' | 'logout' | 'about'>(null)
  const s = store.storage
  useEffect(() => { store.refreshStorage() }, []) // eslint-disable-line react-hooks/exhaustive-deps
  if (!a) return null
  const autolockLabel = store.autoLockMinutes >= 60 ? `${store.autoLockMinutes / 60} ч` : `${store.autoLockMinutes} мин`
  const themeLabel = { dark: 'Тёмная', light: 'Светлая', system: 'Как в системе' }[store.theme]

  return (
    <div className="screen medium stack" style={{ gap: 20 }}>
      <div className="glow" />
      <h1 className="h-xl" style={{ marginTop: 8 }}>Настройки</h1>
      <Appear className="card r28 row" style={{ padding: 18, gap: 14 }}>
        <span style={{ width: 56, height: 56, borderRadius: '50%', display: 'grid', placeItems: 'center', background: 'var(--accent)', color: 'var(--bg)', fontWeight: 800, fontSize: 22 }}>{a.username.slice(0, 1).toUpperCase()}</span>
        <span style={{ minWidth: 0, flex: 1 }}>
          <div className="ellipsis" style={{ fontWeight: 800, fontSize: 19 }}>@{a.username}</div>
          <div className="muted ellipsis" style={{ fontSize: 14, fontWeight: 500 }}>{a.email}</div>
        </span>
        {a.mfa_enabled && <span className="pill" style={{ color: 'var(--accent)', background: 'color-mix(in srgb, var(--accent) 14%, transparent)' }}><ShieldCheck size={13} />2FA</span>}
      </Appear>

      {s && (
        <div className="card r24" style={{ padding: 16 }}>
          <div className="row"><HardDrive size={18} color="var(--accent)" /><b className="spacer">Хранилище</b><span className="mono muted" style={{ fontSize: 13, fontWeight: 700 }}>{fmtBytes(s.usedBytes)} из {fmtBytes(s.limitBytes)}</span></div>
          <div className="bar" style={{ marginTop: 12 }}><i style={{ width: `${Math.min(100, (s.usedBytes / Math.max(s.limitBytes, 1)) * 100)}%` }} /></div>
          <button className="btn-link" style={{ marginTop: 4 }} onClick={() => nav('/settings/plans')}>Тарифы<ChevronRight size={15} /></button>
        </div>
      )}

      <Group title="Центр аккаунта">
        <Row icon={<Mail size={18} />} title="Запасной email" value={a.backup_email || 'Не указан'} onClick={() => setSheet('email')} />
        <Row icon={<ShieldCheck size={18} />} title="Двухфакторная защита" value={a.mfa_enabled ? 'Включена' : 'Выключена'} onClick={() => setSheet('mfa')} />
        <Row icon={<MonitorSmartphone size={18} />} title="Устройства" onClick={() => nav('/settings/sessions')} />
      </Group>
      <Group title="Защита">
        <Row icon={<Timer size={18} />} title="Автоблокировка" value={autolockLabel} onClick={() => setSheet('autolock')} />
        <Row icon={<Keyboard size={18} />} title="Закрыть все" value="⇧⌘L" onClick={() => { store.lockAll(); store.toast('Все кейсы закрыты') }} />
        <Row icon={<Trash2 size={18} />} title="Корзина" onClick={() => nav('/trash')} />
      </Group>
      <Group title="Приложение">
        <Row icon={<Palette size={18} />} title="Оформление" value={themeLabel} onClick={() => setSheet('theme')} />
        <Row icon={<Info size={18} />} title="О loKEY" onClick={() => setSheet('about')} />
      </Group>
      <Group><Row icon={<LogOut size={18} />} title="Выйти из аккаунта" danger onClick={() => setSheet('logout')} /></Group>

      <BackupEmailSheet open={sheet === 'email'} onClose={() => setSheet(null)} />
      <MFASheet open={sheet === 'mfa'} onClose={() => setSheet(null)} />
      <Sheet open={sheet === 'autolock'} onClose={() => setSheet(null)} label="Автоблокировка">
        <SheetHeader title="Автоблокировка" onClose={() => setSheet(null)} subtitle="Через сколько закрывать открытые кейсы без действий" />
        <div className="stack" style={{ gap: 8 }}>
          {[1, 5, 15, 30, 60].map((m) => (
            <button key={m} className={`chip${store.autoLockMinutes === m ? ' on' : ''}`} style={{ height: 50, justifyContent: 'center' }} onClick={() => { store.setAutoLock(m); setSheet(null) }}>{m >= 60 ? '1 час' : `${m} мин`}</button>
          ))}
        </div>
      </Sheet>
      <Sheet open={sheet === 'theme'} onClose={() => setSheet(null)} label="Оформление">
        <SheetHeader title="Оформление" onClose={() => setSheet(null)} />
        <div className="grid2" style={{ gridTemplateColumns: 'repeat(3, 1fr)' }}>
          {([['dark', Moon, 'Тёмная'], ['light', Sun, 'Светлая'], ['system', MonitorCog, 'Системная']] as [Theme, typeof Moon, string][]).map(([t, I, l]) => (
            <button key={t} className="card r20 press" aria-pressed={store.theme === t} onClick={(e) => themeReveal(e, () => flushSync(() => store.setTheme(t)))}
              style={{ height: 96, display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 8, fontWeight: 700, fontSize: 14, borderColor: store.theme === t ? 'var(--accent)' : undefined, color: store.theme === t ? 'var(--accent)' : undefined }}>
              <I size={24} />{l}
            </button>
          ))}
        </div>
      </Sheet>
      <Sheet open={sheet === 'about'} onClose={() => setSheet(null)} label="О loKEY">
        <div className="stack" style={{ alignItems: 'center', textAlign: 'center', gap: 12, padding: '8px 0 4px' }}>
          <Brand size={30} />
          <p className="sub" style={{ margin: 0 }}>Файлы шифруются в браузере (AES-256-GCM), у каждого кейса свой ключ. Сервер хранит только шифртекст и не может открыть кейс за вас.</p>
          <div className="muted mono" style={{ fontSize: 12 }}>Веб-версия 0.1 · контракт 1.3.0</div>
          <button className="btn-secondary" onClick={() => setSheet(null)}>Закрыть</button>
        </div>
      </Sheet>
      <Confirm open={sheet === 'logout'} onClose={() => setSheet(null)} title="Выйти из аккаунта?" message="Все кейсы будут закрыты. Ключи останутся у вас." action="Выйти" danger onConfirm={() => store.signOut()} />
    </div>
  )
}

function BackupEmailSheet({ open, onClose }: { open: boolean; onClose: () => void }) {
  const store = useStore()
  const [v, setV] = useState('')
  const [busy, setBusy] = useState(false)
  useEffect(() => { if (open) setV(store.account?.backup_email ?? '') }, [open]) // eslint-disable-line react-hooks/exhaustive-deps
  return (
    <Sheet open={open} onClose={onClose} label="Запасной email">
      <SheetHeader title="Запасной email" onClose={onClose} subtitle="Для восстановления доступа к аккаунту. Ключи кейсов это не затрагивает." />
      <form onSubmit={async (e) => {
        e.preventDefault(); setBusy(true)
        try { store.setAccount(await api.account.updateBackupEmail(v.trim() || null)); store.toast('Сохранено'); onClose() } catch (er) { store.fail(er) } finally { setBusy(false) }
      }}>
        <Field label="Email" type="email" placeholder="backup@example.com" value={v} onChange={(e) => setV(e.target.value)} />
        <button className="btn-primary" style={{ marginTop: 16 }} disabled={busy}>{busy ? <Spinner /> : 'Сохранить'}</button>
      </form>
    </Sheet>
  )
}

function MFASheet({ open, onClose }: { open: boolean; onClose: () => void }) {
  const store = useStore()
  const [busy, setBusy] = useState(false)
  const [uri, setUri] = useState<string | null>(null)
  useEffect(() => { if (open) setUri(null) }, [open])
  const enabled = !!store.account?.mfa_enabled
  const secret = uri ? new URL(uri).searchParams.get('secret') : null
  async function toggle() {
    setBusy(true)
    try {
      const r = await api.account.setMFA(!enabled, 'authenticator')
      store.setAccount(await api.account.me())
      if (!enabled && r?.otpauth_uri) setUri(r.otpauth_uri)
      else { store.toast(enabled ? 'Двухфакторная защита выключена' : 'Включено'); onClose() }
    } catch (e) { store.fail(e) } finally { setBusy(false) }
  }
  return (
    <Sheet open={open} onClose={onClose} label="Двухфакторная защита">
      <SheetHeader title="Двухфакторная защита" onClose={onClose} subtitle="При входе понадобится код из приложения-аутентификатора." />
      {uri ? (
        <div className="stack" style={{ gap: 12 }}>
          <p className="sub" style={{ margin: 0 }}>Добавьте ключ в Google Authenticator, 1Password или другое приложение. На телефоне можно нажать ссылку.</p>
          <div className="card r16 mono" style={{ padding: 14, background: 'var(--card2)', wordBreak: 'break-all', fontWeight: 700, fontSize: 16, letterSpacing: 1 }}>{secret}</div>
          <div className="row">
            <button className="btn-secondary" onClick={async () => { await navigator.clipboard.writeText(secret ?? uri); store.toast('Скопировано') }}><Copy size={17} />Копировать</button>
            <a className="btn-secondary" href={uri}>Открыть</a>
          </div>
          <button className="btn-primary" onClick={onClose}><Check size={19} />Готово</button>
        </div>
      ) : (
        <button className={`btn-primary${enabled ? ' danger' : ''}`} onClick={toggle} disabled={busy}>{busy ? <Spinner /> : enabled ? 'Выключить' : 'Включить'}</button>
      )}
    </Sheet>
  )
}

export function Sessions() {
  const store = useStore()
  const nav = useNavigate()
  const [list, setList] = useState<SessionInfoDTO[] | null>(null)
  const [confirmAll, setConfirmAll] = useState(false)
  const load = () => api.account.sessions().then(setList).catch((e) => { store.fail(e); setList([]) })
  useEffect(() => { load() }, []) // eslint-disable-line react-hooks/exhaustive-deps
  const others = (list ?? []).filter((s) => !s.is_current)
  return (
    <div className="screen medium no-tab stack">
      <div className="glow" />
      <div className="row"><BackButton onClick={() => nav(-1)} /></div>
      <h1 className="h-xl">Устройства</h1>
      <p className="sub" style={{ margin: 0 }}>Где выполнен вход в аккаунт. Если устройство незнакомо — завершите сеанс и смените пароль.</p>
      {!list ? <div className="skeleton" style={{ height: 160 }} /> : !list.length ? <EmptyNote>Нет данных о сеансах</EmptyNote> : (
        <div className="card r24 rows" style={{ padding: '0 16px' }}>
          {list.map((s, i) => (
            <Appear key={s.id} i={i} className="list-row">
              <span style={{ width: 40, height: 40, borderRadius: 12, display: 'grid', placeItems: 'center', background: 'var(--card2)', color: s.is_current ? 'var(--accent)' : 'var(--text2)', flex: 'none' }}>
                {s.platform === 'ios' || s.platform === 'android' ? <Smartphone size={19} /> : <Laptop size={19} />}
              </span>
              <span style={{ flex: 1, minWidth: 0 }}>
                <div className="ellipsis" style={{ fontWeight: 700 }}>{s.device_name}{s.is_current && <span style={{ color: 'var(--accent)', fontSize: 13 }}> · это устройство</span>}</div>
                <div className="muted ellipsis" style={{ fontSize: 13, fontWeight: 500 }}>{[s.approx_location, `активен ${fmtDateTime(new Date(s.last_active_at))}`].filter(Boolean).join(' · ')}</div>
              </span>
              {!s.is_current && <button className="btn-link" style={{ color: 'var(--danger)' }} onClick={async () => { try { await api.account.revokeSession(s.id); store.toast('Сеанс завершён'); load() } catch (e) { store.fail(e) } }}>Завершить</button>}
            </Appear>
          ))}
        </div>
      )}
      {others.length > 0 && <button className="btn-secondary" style={{ color: 'var(--danger)' }} onClick={() => setConfirmAll(true)}>Завершить остальные сеансы</button>}
      <Confirm open={confirmAll} onClose={() => setConfirmAll(false)} danger title="Завершить остальные сеансы?" message="На других устройствах придётся войти заново." action="Завершить"
        onConfirm={async () => { try { await api.account.revokeOthers(); store.toast('Готово'); load() } catch (e) { store.fail(e) } }} />
    </div>
  )
}

export function Plans() {
  const store = useStore()
  const nav = useNavigate()
  const [plans, setPlans] = useState<PlanDTO[] | null>(null)
  const [sub, setSub] = useState<SubscriptionDTO | null>(null)
  useEffect(() => {
    api.billing.plans().then(setPlans).catch((e) => { store.fail(e); setPlans([]) })
    api.billing.subscription().then(setSub).catch(() => {})
  }, []) // eslint-disable-line react-hooks/exhaustive-deps
  const price = (p: PlanDTO) => p.period === 'free' ? 'Бесплатно' : `${new Intl.NumberFormat('ru-RU', { style: 'currency', currency: p.currency, maximumFractionDigits: 0 }).format(p.price_minor / 100)} / ${p.period === 'month' ? 'мес' : 'год'}`
  return (
    <div className="screen medium no-tab stack">
      <div className="glow" />
      <div className="row"><BackButton onClick={() => nav(-1)} /></div>
      <h1 className="h-xl">Тарифы</h1>
      <p className="sub" style={{ margin: 0 }}>Место нужно только под шифртекст. Оформить подписку можно в приложении loKEY на iPhone — она действует и здесь.</p>
      {!plans ? <div className="skeleton" style={{ height: 200 }} /> : plans.map((p, i) => {
        const current = sub?.plan_id === p.id && sub.status !== 'expired'
        return (
          <Appear key={p.id} i={i} className="card r24 row" style={{ padding: 18, gap: 14, borderColor: current ? 'var(--accent)' : undefined }}>
            <span style={{ flex: 1 }}>
              <div style={{ fontWeight: 800, fontSize: 19 }}>{p.title}</div>
              <div className="muted" style={{ fontWeight: 600 }}>{fmtBytes(p.storage_bytes)} · {price(p)}</div>
              {current && sub?.renews_at && <div className="muted" style={{ fontSize: 13, marginTop: 4 }}>{sub.status === 'cancelled' ? 'Действует до' : 'Продлится'} {fmtDateTime(new Date(sub.renews_at))}</div>}
            </span>
            {current && <span className="pill" style={{ color: 'var(--accent)', background: 'color-mix(in srgb, var(--accent) 14%, transparent)' }}><Check size={13} />Текущий</span>}
          </Appear>
        )
      })}
    </div>
  )
}
