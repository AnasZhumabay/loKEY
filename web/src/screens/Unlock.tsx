import { useEffect, useRef, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { motion, AnimatePresence, useAnimationControls } from 'framer-motion'
import { ClipboardPaste, FileKey, KeyRound, Lock, LockOpen, ScrollText, Timer } from 'lucide-react'
import { useStore, fmtClock } from '../lib/store'
import { vault, VaultError } from '../lib/vault'
import { BackButton, Field, LevelTag, Spinner, Sheet, SheetHeader, CaseGlyph } from '../ui/kit'
import { SplitScreen, SplitAside } from '../ui/split'
import { ScanDots, ErrorVignette, KeyGroupsMeter } from '../ui/delight'

export default function Unlock() {
  const { id = '' } = useParams()
  const store = useStore()
  const nav = useNavigate()
  const c = store.cases.find((x) => x.id === id)
  const [key, setKey] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [success, setSuccess] = useState(false)
  const [lockedUntil, setLockedUntil] = useState<Date | null>(null)
  const [now, setNow] = useState(Date.now())
  const [recover, setRecover] = useState(false)
  const [errWave, setErrWave] = useState(0)
  const fileRef = useRef<HTMLInputElement>(null)
  const shake = useAnimationControls()

  useEffect(() => {
    if (!c && store.casesLoaded) nav('/', { replace: true })
    if (c?.isUnlocked && !success) nav(`/case/${id}`, { replace: true })
  }, [c, store.casesLoaded]) // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => { const st = vault.unlockStatus(id); setLockedUntil(st.lockedUntil ?? null) }, [id])
  useEffect(() => {
    if (!lockedUntil) return
    const t = setInterval(() => { setNow(Date.now()); if (lockedUntil.getTime() <= Date.now()) setLockedUntil(null) }, 500)
    return () => clearInterval(t)
  }, [lockedUntil])

  async function done(unverified: boolean) {
    setSuccess(true)
    await store.refreshCases()
    if (unverified) store.toast('Кейс пустой — ключ проверится при первом файле')
    setTimeout(() => nav(`/case/${id}`, { replace: true }), 900)
  }
  async function attempt(m: { keyString: string } | { keyFile: Uint8Array }) {
    setBusy(true); setError('')
    const minScan = new Promise((r) => setTimeout(r, 650))   // чтобы «сканирование» было видно, как у Face ID в iOS
    try { const r = await vault.unlockCase(id, m); await minScan; await done(r.unverified) } catch (e) {
      await minScan
      if (e instanceof VaultError) {
        if (e.kind === 'lockedOut') setLockedUntil(e.extra?.until ?? null)
        setError(e.kind === 'invalidKeyFormat' && 'keyFile' in m ? `Проверьте, что это ключ именно от кейса «${c?.name}». Ключи разных кейсов не взаимозаменяемы.` : e.message)
        shake.start({ x: [0, -12, 12, -8, 8, -4, 0], transition: { duration: 0.45 } })
        if (e.kind === 'wrongKey' || e.kind === 'lockedOut') setErrWave((w) => w + 1)
      } else store.fail(e)
    } finally { setBusy(false) }
  }
  async function paste() {
    try { setKey((await navigator.clipboard.readText()).trim()) } catch { store.toast('Нет доступа к буферу обмена', 'error') }
  }
  async function onFile(f?: File) {
    if (!f) return
    if (f.size > 4096) { setError('Не удалось прочитать файл ключа'); return }
    attempt({ keyFile: new Uint8Array(await f.arrayBuffer()) })
  }
  const formatKey = (v: string) => {
    const raw = v.toUpperCase().replace(/[^0-9A-Z]/g, '').slice(0, 32)
    return raw.match(/.{1,4}/g)?.join('-') ?? ''
  }

  if (!c) return null
  const left = lockedUntil ? Math.max(0, Math.ceil((lockedUntil.getTime() - now) / 1000)) : 0

  return (
    <SplitScreen gap={18} aside={<SplitAside eyebrow="Открытие кейса" icon={LockOpen} tone={c.level === 'critical' ? 'var(--warn)' : c.level === 'sensitive' ? 'var(--purple)' : 'var(--accent)'}
        title={<>Ключ открывает <em>только здесь</em></>}
        text="Расшифровка идёт в памяти этой вкладки. Закроете вкладку или истечёт таймер — кейс снова заперт."
        chips={['ключ', 'файл .key', '12 слов', 'автоблокировка']}
        points={[
          { icon: KeyRound, title: 'Ключ или файл', text: 'Вставьте ключ или загрузите .key' },
          { icon: ScrollText, title: 'По 12 словам', text: 'Если ключа под рукой нет' },
          { icon: Timer, title: 'Автоблокировка', text: 'Кейс закроется сам по таймеру' },
        ]} />}>
      <div className="row"><BackButton onClick={() => nav('/')} /></div>
      <div style={{ textAlign: 'center' }}>
        <LevelTag level={c.level} />
        <h1 className="h-lg" style={{ fontSize: 32, marginTop: 6 }}>{c.name}</h1>
        {c.foreign && <div className="muted" style={{ fontSize: 13, fontWeight: 600, marginTop: 6 }}>Кейс создан на другом устройстве: название появится, когда вы его переименуете здесь</div>}
      </div>

      <motion.div animate={shake} style={{ display: 'grid', placeItems: 'center' }}>
        <div style={{ width: 188, height: 188, borderRadius: 48, display: 'grid', placeItems: 'center', background: 'var(--card)', position: 'relative', overflow: 'hidden',
          border: `1.5px solid color-mix(in srgb, ${success ? 'var(--accent)' : error ? 'var(--danger)' : 'var(--accent)'} ${success ? 80 : 35}%, transparent)` }}>
          <AnimatePresence mode="wait">
            {success ? (
              <motion.span key="ok" initial={{ scale: 0.4, rotate: -30, opacity: 0 }} animate={{ scale: 1, rotate: 0, opacity: 1 }} transition={{ type: 'spring', stiffness: 260, damping: 12 }} style={{ color: 'var(--accent)' }}>
                <LockOpen size={76} strokeWidth={1.8} />
              </motion.span>
            ) : lockedUntil ? (
              <motion.div key="lock" initial={{ opacity: 0 }} animate={{ opacity: 1 }} style={{ textAlign: 'center' }}>
                <Lock size={40} color="var(--danger)" />
                <div className="caps" style={{ marginTop: 8 }}>До следующей попытки</div>
                <div className="mono" style={{ fontSize: 30, fontWeight: 800 }}>{fmtClock(left)}</div>
              </motion.div>
            ) : (
              <motion.span key="idle" style={{ color: 'var(--accent)' }} animate={busy ? { rotate: [0, 8, -8, 0] } : {}} transition={{ repeat: Infinity, duration: 0.6 }}>
                <CaseGlyph icon={c.icon} size={68} />
              </motion.span>
            )}
          </AnimatePresence>
          {busy && <span style={{ position: 'absolute', inset: 0, display: 'grid', placeItems: 'center', background: 'var(--card)' }}><ScanDots size={150} /></span>}
          {busy && <motion.span initial={{ top: '12%' }} animate={{ top: ['12%', '86%', '12%'] }} transition={{ repeat: Infinity, duration: 1.6, ease: 'easeInOut' }}
            style={{ position: 'absolute', left: 24, right: 24, height: 3, borderRadius: 2, background: 'var(--accent)', boxShadow: '0 0 18px var(--accent)' }} />}
        </div>
      </motion.div>
      <div style={{ textAlign: 'center', fontWeight: 600, color: success ? 'var(--accent)' : 'var(--text2)', minHeight: 22 }} aria-live="polite">
        {success ? 'Кейс разблокирован. Ключ расшифрован в памяти браузера.' : busy ? 'Проверяем ключ…' : lockedUntil ? `Кейс «${c.name}» заблокирован` : 'Кейс закрыт. Названия и содержимое файлов зашифрованы.'}
      </div>

      {!success && <>
        <div className="row" style={{ gap: 14 }}>
          <span style={{ flex: 1, height: 1, background: 'var(--border)' }} /><span className="caps" style={{ letterSpacing: 2.4, fontSize: 13 }}>Ключом</span><span style={{ flex: 1, height: 1, background: 'var(--border)' }} />
        </div>
        <form className="stack" style={{ gap: 12 }} onSubmit={(e) => { e.preventDefault(); attempt({ keyString: key }) }}>
          <Field label="Ключ кейса" mono placeholder="XXXX-XXXX-XXXX-XXXX-…" autoComplete="off" spellCheck={false} autoFocus value={key}
            onChange={(e) => { setKey(formatKey(e.target.value)); setError('') }} error={error} disabled={!!lockedUntil || busy} />
          <KeyGroupsMeter value={key} />
          <div className="row">
            <button type="button" className="btn-secondary" onClick={paste} disabled={!!lockedUntil}><ClipboardPaste size={18} />Вставить</button>
            <button type="button" className="btn-secondary" onClick={() => fileRef.current?.click()} disabled={!!lockedUntil}><FileKey size={18} />Файл .key</button>
            <input ref={fileRef} type="file" accept=".key,application/json" hidden onChange={(e) => { onFile(e.target.files?.[0]); e.target.value = '' }} />
          </div>
          <button className="btn-primary" type="submit" disabled={key.replace(/-/g, '').length < 32 || busy || !!lockedUntil}>{busy ? <Spinner /> : <><KeyRound size={20} />Открыть кейс</>}</button>
        </form>
        <p className="muted" style={{ textAlign: 'center', fontSize: 14, fontWeight: 500, margin: 0 }}>Ключ не покидает браузер. Сервер не может открыть кейс за вас. После 5 неверных попыток кейс закроется на 5 минут.</p>
        {c.isRecoverable && <button className="btn-link" style={{ alignSelf: 'center', fontSize: 17 }} onClick={() => setRecover(true)}>Восстановить по 12 словам</button>}
      </>}
      <ErrorVignette trigger={errWave} />
      <RecoverSheet open={recover} onClose={() => setRecover(false)} caseID={id} caseName={c.name} onDone={() => { setRecover(false); done(false) }} />
    </SplitScreen>
  )
}

function RecoverSheet({ open, onClose, caseID, caseName, onDone }: { open: boolean; onClose: () => void; caseID: string; caseName: string; onDone: () => void }) {
  const store = useStore()
  const [text, setText] = useState('')
  const [busy, setBusy] = useState(false)
  const [err, setErr] = useState('')
  const n = text.trim() ? text.trim().split(/\s+/).length : 0
  async function go() {
    setBusy(true); setErr('')
    try { await vault.recoverCase(caseID, text.split(/\s+/)); onDone() } catch (e) {
      setErr(e instanceof VaultError ? e.message : 'Не удалось восстановить доступ')
      if (!(e instanceof VaultError)) store.fail(e)
    } finally { setBusy(false) }
  }
  return (
    <Sheet open={open} onClose={onClose} label="Восстановление по 12 словам">
      <SheetHeader title="Восстановление по 12 словам" onClose={onClose} subtitle={`Введите фразу восстановления кейса «${caseName}» через пробел в том порядке, в каком вы её записали.`} />
      <label className="field-label" htmlFor="rw">Слова ({Math.min(n, 12)} из 12)</label>
      <div className={`field${err ? ' error' : ''}`}><textarea id="rw" value={text} onChange={(e) => { setText(e.target.value); setErr('') }} placeholder="дом лес река …" spellCheck={false} autoCapitalize="none" /></div>
      {err && <div className="field-error">{err}</div>}
      <button className="btn-primary" style={{ marginTop: 16 }} disabled={n !== 12 || busy} onClick={go}>{busy ? <><Spinner />Проверяем фразу…</> : 'Восстановить доступ'}</button>
    </Sheet>
  )
}
