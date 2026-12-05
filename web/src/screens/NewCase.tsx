import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { motion, AnimatePresence } from 'framer-motion'
import { Copy, Download, Check, X, KeyRound, ShieldCheck, KeySquare, ScrollText } from 'lucide-react'
import { useStore, downloadBytes } from '../lib/store'
import { vault, CaseIcon, NewCaseResult } from '../lib/vault'
import type { SecurityLevel } from '../lib/api'
import { Field, caseIcons, CaseGlyph, LevelTag, Spinner, Confirm } from '../ui/kit'
import { SplitScreen, SplitAside } from '../ui/split'
import { LockToggle } from '../ui/delight'

const levels: { v: SecurityLevel; d: string }[] = [
  { v: 'standard', d: 'Обычные документы. Открывается ключом или по 12 словам.' },
  { v: 'sensitive', d: 'Финансы и здоровье. Дополнительная проверка при открытии.' },
  { v: 'critical', d: 'Самое важное. Строгие лимиты попыток и короткая автоблокировка.' },
]

export default function NewCase() {
  const store = useStore()
  const nav = useNavigate()
  const [name, setName] = useState('')
  const [icon, setIcon] = useState<CaseIcon>('document')
  const [level, setLevel] = useState<SecurityLevel>('standard')
  const [busy, setBusy] = useState(false)
  const [err, setErr] = useState('')
  const [res, setRes] = useState<NewCaseResult | null>(null)
  const [saved, setSaved] = useState(false)
  const [ack, setAck] = useState(false)
  const [confirmClose, setConfirmClose] = useState(false)

  async function create() {
    if (!name.trim()) { setErr('Введите название кейса'); return }
    setBusy(true); setErr('')
    try {
      const r = await vault.createCase(name, icon, level)
      setRes(r)
      store.refreshCases()
    } catch (e) { store.fail(e) } finally { setBusy(false) }
  }
  const copy = async (t: string) => { await navigator.clipboard.writeText(t); store.toast('Скопировано') }
  const close = () => (res && !ack ? setConfirmClose(true) : nav(res ? `/case/${res.vaultCase.id}` : '/', { replace: true }))

  return (
    <SplitScreen gap={22} aside={<SplitAside eyebrow="Новый кейс" icon={KeyRound} tone="var(--accent)"
        title={<>Свой ключ <em>у каждой</em> папки</>}
        text="Кейс — это зашифрованная папка. Ключ создаётся прямо в браузере и никогда не уходит на сервер."
        chips={['AES-256-GCM', 'HKDF-SHA256', '12 слов', 'zero-knowledge']}
        points={[
          { icon: ShieldCheck, title: 'Шифрование до отправки', text: 'Сервер хранит только шифртекст' },
          { icon: KeySquare, title: 'Ключ только у вас', text: 'Его нельзя сбросить по почте' },
          { icon: ScrollText, title: '12 слов', text: 'Запасной способ открыть кейс' },
        ]} />}>
      <div className="row">
        <span className="caps">{res ? 'Шаг 2 из 2' : 'Шаг 1 из 2'}</span>
        <div className="spacer" />
        <button className="icon-btn" aria-label="Закрыть" onClick={close}><X size={18} /></button>
      </div>
      <AnimatePresence mode="wait">
        {!res ? (
          <motion.div key="s1" className="stack" style={{ gap: 22 }} initial={{ opacity: 0, x: 20 }} animate={{ opacity: 1, x: 0 }} exit={{ opacity: 0, x: -20 }}>
            <div>
              <h1 className="h-xl">Новый кейс</h1>
              <p className="sub" style={{ margin: '8px 0 0' }}>У каждого кейса свой ключ. Файлы шифруются в браузере.</p>
            </div>
            <Field label="Название" placeholder="Например, Поездки" value={name} maxLength={60} autoFocus error={err}
              onChange={(e) => { setName(e.target.value); setErr('') }} onKeyDown={(e) => e.key === 'Enter' && create()} />
            <div>
              <span className="field-label">Значок</span>
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, 1fr)', gap: 10 }}>
                {(Object.keys(caseIcons) as CaseIcon[]).map((k) => (
                  <button key={k} className="card r20 press" onClick={() => setIcon(k)} aria-pressed={icon === k} aria-label={caseIcons[k].title}
                    style={{ height: 72, display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 6, fontSize: 11, fontWeight: 700,
                      color: icon === k ? 'var(--accent)' : 'var(--text2)', borderColor: icon === k ? 'var(--accent)' : undefined,
                      background: icon === k ? 'color-mix(in srgb, var(--accent) 10%, var(--card))' : undefined }}>
                    <CaseGlyph icon={k} size={22} />{caseIcons[k].title}
                  </button>
                ))}
              </div>
            </div>
            <div>
              <span className="field-label">Уровень защиты</span>
              <div className="stack" style={{ gap: 10 }}>
                {levels.map((l) => (
                  <button key={l.v} className="card r20 press" onClick={() => setLevel(l.v)} aria-pressed={level === l.v}
                    style={{ padding: 14, textAlign: 'left', display: 'flex', gap: 12, alignItems: 'center', borderColor: level === l.v ? 'var(--accent)' : undefined }}>
                    <span className="spacer"><LevelTag level={l.v} /><div className="sub" style={{ fontSize: 14, marginTop: 4 }}>{l.d}</div></span>
                    <span style={{ width: 24, height: 24, borderRadius: '50%', border: `2px solid ${level === l.v ? 'var(--accent)' : 'rgba(var(--ink), .2)'}`, display: 'grid', placeItems: 'center' }}>
                      {level === l.v && <span style={{ width: 12, height: 12, borderRadius: '50%', background: 'var(--accent)' }} />}
                    </span>
                  </button>
                ))}
              </div>
            </div>
            <button className="btn-primary" onClick={create} disabled={busy}>{busy ? <><Spinner />Шифруем…</> : <><KeyRound size={20} />Создать ключ</>}</button>
          </motion.div>
        ) : (
          <motion.div key="s2" className="stack" style={{ gap: 20 }} initial={{ opacity: 0, x: 20 }} animate={{ opacity: 1, x: 0 }}>
            <h1 className="h-xl">Ключ кейса<br />«{res.vaultCase.name}» готов</h1>
            <motion.div className="card r28" initial={{ rotateX: 70, opacity: 0 }} animate={{ rotateX: 0, opacity: 1 }} transition={{ type: 'spring', stiffness: 140, damping: 14 }}
              style={{ padding: 18, background: 'linear-gradient(140deg, color-mix(in srgb, var(--accent) 22%, var(--card)), var(--card))' }}>
              <div className="caps" style={{ color: 'var(--accent)' }}>Ключ · AES-256</div>
              <div className="mono" style={{ fontSize: 20, fontWeight: 700, letterSpacing: 1, margin: '12px 0', overflowWrap: 'break-word', lineHeight: 1.5 }} aria-label={`Ключ кейса: ${res.keyString}`}>{res.keyString}</div>
              <div className="sub" style={{ fontSize: 13 }}>Ключ живёт только в памяти этой вкладки. Сделайте копию — мы её не храним.</div>
              <div className="row" style={{ marginTop: 14 }}>
                <button className="btn-secondary" style={{ minHeight: 46 }} onClick={() => copy(res.keyString)}><Copy size={17} />Копировать</button>
                <button className="btn-secondary" style={{ minHeight: 46 }} onClick={() => { downloadBytes(res.keyFileData, res.keyFileName); setSaved(true) }}>
                  {saved ? <><Check size={17} color="var(--accent)" />Ключ сохранён</> : <><Download size={17} />Сохранить .key</>}
                </button>
              </div>
            </motion.div>
            <div className="card r24" style={{ padding: 18 }}>
              <div className="row"><h2 className="h-sm spacer">Фраза восстановления</h2><button className="btn-link" onClick={() => copy(res.recoveryWords.join(' '))}><Copy size={15} /></button></div>
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, 1fr)', gap: 8, marginTop: 12 }}>
                {res.recoveryWords.map((w, i) => (
                  <motion.div key={i} initial={{ opacity: 0, y: 8 }} animate={{ opacity: 1, y: 0 }} transition={{ delay: 0.25 + i * 0.04 }}
                    style={{ background: 'var(--card2)', borderRadius: 12, padding: '9px 10px', fontSize: 14, fontWeight: 700 }} aria-label={`Слово ${i + 1}: ${w}`}>
                    <span className="muted mono" style={{ fontSize: 11, marginRight: 6 }}>{i + 1}</span>{w}
                  </motion.div>
                ))}
              </div>
              <p className="sub" style={{ fontSize: 13, marginBottom: 0 }}>Без ключа и фразы файлы этого кейса не восстановить никому — даже поддержке loKEY.</p>
            </div>
            <div className="row card r20" style={{ padding: 14, fontWeight: 700, fontSize: 15, cursor: 'pointer' }} onClick={() => setAck(!ack)}>
              <span className="spacer">Я сохранил ключ и фразу в надёжном месте</span>
              <span onClick={(e) => e.stopPropagation()}><LockToggle checked={ack} onChange={setAck} label="Я сохранил ключ и фразу в надёжном месте" /></span>
            </div>
            <button className="btn-primary" disabled={!ack} onClick={() => nav(`/case/${res.vaultCase.id}`, { replace: true })}>Открыть кейс</button>
          </motion.div>
        )}
      </AnimatePresence>
      <Confirm open={confirmClose} onClose={() => setConfirmClose(false)} title="Закрыть без подтверждения?" danger action="Закрыть"
        message="Кейс уже создан. Ключ можно будет выгрузить позже из меню кейса, но фразу восстановления вы больше не увидите."
        onConfirm={() => nav('/', { replace: true })} />
    </SplitScreen>
  )
}
