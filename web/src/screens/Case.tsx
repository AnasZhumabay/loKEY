import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { motion, AnimatePresence } from 'framer-motion'
import { Lock, MoreHorizontal, Search, X, Camera, FileUp, Star, Trash2, FolderInput, Pencil, KeyRound, Copy, Download, NotebookPen, CheckSquare, Square, ShieldCheck, Tag } from 'lucide-react'
import { useStore, fmtBytes, fmtClock, fmtDate, plural, downloadBytes } from '../lib/store'
import { vault, VaultFile, kindFor, UploadProgress, CaseIcon } from '../lib/vault'
import type { SecurityLevel } from '../lib/api'
import { BackButton, CaseGlyph, LevelTag, kindLabel, Sheet, SheetHeader, Field, Confirm, Appear, EmptyNote, Spinner, caseIcons, Segment } from '../ui/kit'
import { useThumb } from '../ui/thumbs'
import { EncryptFlash, crumple } from '../ui/delight'

type Chip = 'all' | 'photo' | 'pdf' | 'notes' | 'fav' | 'offline'
const chips: { v: Chip; t: string }[] = [{ v: 'all', t: 'Все' }, { v: 'photo', t: 'Фото' }, { v: 'pdf', t: 'PDF' }, { v: 'notes', t: 'Заметки' }, { v: 'fav', t: 'Избранное' }, { v: 'offline', t: 'Офлайн' }]
const chipMatch = (f: VaultFile, c: Chip) => c === 'all' || (c === 'photo' ? ['jpg', 'png', 'heic'].includes(f.kind) : c === 'pdf' ? f.kind === 'pdf' : c === 'notes' ? f.kind === 'note' : c === 'fav' ? f.favorite : f.offline)

interface Job { name: string; p: UploadProgress; error?: string }
const MAX_FILE = 2 * 1024 * 1024 * 1024

export default function CaseScreen() {
  const { id = '' } = useParams()
  const [params, setParams] = useSearchParams()
  const store = useStore()
  const nav = useNavigate()
  const c = store.cases.find((x) => x.id === id)
  const [files, setFiles] = useState<VaultFile[] | null>(null)
  const [query, setQuery] = useState('')
  const [chip, setChip] = useState<Chip>('all')
  const [jobs, setJobs] = useState<Job[]>([])
  const [fresh, setFresh] = useState<Set<string>>(new Set())
  const [dragging, setDragging] = useState(false)
  const [menu, setMenu] = useState(false)
  const [selecting, setSelecting] = useState(false)
  const [selected, setSelected] = useState<Set<string>>(new Set())
  const [sheet, setSheet] = useState<null | 'rename' | 'key' | 'delete' | 'move' | 'note' | 'trashSel' | 'look'>(null)
  const uploadRef = useRef<HTMLInputElement>(null)
  const cameraRef = useRef<HTMLInputElement>(null)

  const load = useCallback(async () => {
    try { setFiles(await vault.listFiles(id)) } catch (e) { store.fail(e) }
  }, [id]) // eslint-disable-line react-hooks/exhaustive-deps

  useEffect(() => {
    if (!c) { if (store.casesLoaded) nav('/', { replace: true }); return }
    if (!c.isUnlocked) { if (location.pathname === `/case/${id}`) nav(`/unlock/${id}`, { replace: true }); return }
    load()
  }, [c?.isUnlocked, store.casesLoaded]) // eslint-disable-line react-hooks/exhaustive-deps

  useEffect(() => {
    const intent = params.get('intent')
    if (!intent || !c?.isUnlocked) return
    setParams({}, { replace: true })
    setTimeout(() => (intent === 'camera' ? cameraRef : uploadRef).current?.click(), 150)
  }, [c?.isUnlocked]) // eslint-disable-line react-hooks/exhaustive-deps

  const upload = useCallback(async (list: File[]) => {
    if (!list.length) return
    for (const f of list) {
      if (f.size > MAX_FILE) { store.toast(`«${f.name}» больше 2 ГБ`, 'error'); continue }
      const idx = jobs.length
      setJobs((j) => [...j, { name: f.name, p: { stage: 'encrypting', fraction: 0 } }])
      try {
        const data = new Uint8Array(await f.arrayBuffer())
        const name = f.name.replace(/\.[^.]{1,5}$/, '') || f.name
        const added = await vault.addFile(id, name, kindFor(f), data, undefined, (p) => setJobs((j) => j.map((x) => (x.name === f.name ? { ...x, p } : x))))
        setFresh((s) => new Set(s).add(added.id))
        setTimeout(() => setFresh((s) => { const n = new Set(s); n.delete(added.id); return n }), 2000)
      } catch (e) {
        setJobs((j) => j.map((x) => (x.name === f.name ? { ...x, error: (e as Error).message } : x)))
        store.fail(e)
      }
      void idx
    }
    await load(); store.refreshCases(); store.refreshStorage()
    setTimeout(() => setJobs((j) => j.filter((x) => x.error)), 1400)
  }, [id, jobs.length, load, store])

  // Перетаскивание файлов в окно
  useEffect(() => {
    let depth = 0
    const has = (e: DragEvent) => !!e.dataTransfer?.types.includes('Files')
    const enter = (e: DragEvent) => { if (!has(e)) return; e.preventDefault(); depth++; setDragging(true) }
    const leave = (e: DragEvent) => { if (!has(e)) return; depth--; if (depth <= 0) { depth = 0; setDragging(false) } }
    const over = (e: DragEvent) => { if (has(e)) e.preventDefault() }
    const drop = (e: DragEvent) => { if (!has(e)) return; e.preventDefault(); depth = 0; setDragging(false); upload([...(e.dataTransfer?.files ?? [])]) }
    window.addEventListener('dragenter', enter); window.addEventListener('dragleave', leave); window.addEventListener('dragover', over); window.addEventListener('drop', drop)
    return () => { window.removeEventListener('dragenter', enter); window.removeEventListener('dragleave', leave); window.removeEventListener('dragover', over); window.removeEventListener('drop', drop) }
  }, [upload])
  // Вставка файлов из буфера (Cmd+V)
  useEffect(() => {
    const onPaste = (e: ClipboardEvent) => {
      const fs = [...(e.clipboardData?.files ?? [])]
      if (fs.length && !(e.target instanceof HTMLInputElement || e.target instanceof HTMLTextAreaElement)) { e.preventDefault(); upload(fs) }
    }
    window.addEventListener('paste', onPaste)
    return () => window.removeEventListener('paste', onPaste)
  }, [upload])

  const visible = useMemo(() => {
    const q = query.trim().toLowerCase()
    return (files ?? []).filter((f) => chipMatch(f, chip) && (!q || f.name.toLowerCase().includes(q) || (f.note ?? '').toLowerCase().includes(q)))
      .sort((a, b) => +b.createdAt - +a.createdAt)
  }, [files, query, chip])

  if (!c || !c.isUnlocked) return null
  const total = (files ?? []).reduce((s, f) => s + f.bytes, 0)
  const toggle = (fid: string) => setSelected((s) => { const n = new Set(s); n.has(fid) ? n.delete(fid) : n.add(fid); return n })

  async function trashSelected() {
    try {
      await vault.trashFiles([...selected])
      setFiles((fs) => (fs ?? []).filter((f) => !selected.has(f.id)))   // сначала «сминание», потом перезагрузка
      store.toast(`В корзине: ${selected.size}`); setSelected(new Set()); setSelecting(false); setTimeout(load, 500); store.refreshCases(); store.refreshStorage() } catch (e) { store.fail(e) }
  }

  return (
    <div className="screen stack" style={{ paddingBottom: 140 }}>
      <div className="glow" />
      <div className="row">
        <BackButton onClick={() => nav('/')} />
        <div className="spacer" />
        <button className="row press" onClick={() => { store.lockCase(id); nav('/') }} aria-label="Закрыть кейс"
          style={{ height: 44, padding: '0 16px', borderRadius: 999, background: 'var(--card)', border: '1px solid var(--border)', color: 'var(--accent)', fontWeight: 700, fontSize: 15, gap: 8 }}>
          <Lock size={15} strokeWidth={2.6} />Закрыть{store.secondsLeft != null && <><span style={{ opacity: 0.6 }}>·</span><span className="mono">{fmtClock(store.secondsLeft)}</span></>}
        </button>
        <div style={{ position: 'relative' }}>
          <button className="icon-btn" aria-label="Ещё" aria-expanded={menu} onClick={() => setMenu(!menu)}><MoreHorizontal size={20} /></button>
          <AnimatePresence>
            {menu && <>
              <div style={{ position: 'fixed', inset: 0, zIndex: 50 }} onClick={() => setMenu(false)} />
              <motion.div className="menu" style={{ position: 'absolute', right: 0, top: 52, zIndex: 51 }} initial={{ opacity: 0, scale: 0.92, y: -6 }} animate={{ opacity: 1, scale: 1, y: 0 }} exit={{ opacity: 0, scale: 0.95 }} transition={{ duration: 0.16 }}>
                <button onClick={() => { setMenu(false); setSheet('note') }}><NotebookPen size={18} />Новая заметка</button>
                <button onClick={() => { setMenu(false); setSelecting(true) }}><CheckSquare size={18} />Выбрать файлы</button>
                <button onClick={async () => { setMenu(false); await vault.updateCase(id, { favorite: !c.favorite }).catch(store.fail); store.refreshCases() }}><Star size={18} />{c.favorite ? 'Убрать из избранного' : 'В избранное'}</button>
                <button onClick={() => { setMenu(false); setSheet('rename') }}><Pencil size={18} />Переименовать</button>
                <button onClick={() => { setMenu(false); setSheet('look') }}><Tag size={18} />Значок и защита</button>
                <button onClick={() => { setMenu(false); setSheet('key') }}><KeyRound size={18} />Показать ключ</button>
                <button className="danger" onClick={() => { setMenu(false); setSheet('delete') }}><Trash2 size={18} />Удалить кейс</button>
              </motion.div>
            </>}
          </AnimatePresence>
        </div>
      </div>

      <div className="row" style={{ gap: 16, alignItems: 'center' }}>
        <span style={{ width: 80, height: 80, flex: 'none', borderRadius: 24, display: 'grid', placeItems: 'center', background: 'var(--card)', color: 'var(--accent)' }}><CaseGlyph icon={c.icon} size={40} /></span>
        <div style={{ minWidth: 0 }}>
          <LevelTag level={c.level} />
          <h1 className="h-lg ellipsis" style={{ fontSize: 34 }}>{c.name}</h1>
          <div className="sub row" style={{ fontSize: 14, gap: 6, flexWrap: 'wrap' }}>
            {files ? <>{files.length} {plural(files.length, 'файл', 'файла', 'файлов')} · {fmtBytes(total)} · <ShieldCheck size={14} color="var(--accent)" />целостность проверена</> : 'Расшифровываем список…'}
          </div>
        </div>
      </div>

      <div className="field search">
        <Search size={18} color="var(--muted)" />
        <input placeholder="Поиск в кейсе" value={query} onChange={(e) => setQuery(e.target.value)} aria-label="Поиск в кейсе" />
        {query && <button aria-label="Очистить" onClick={() => setQuery('')} style={{ color: 'var(--muted)' }}><X size={18} /></button>}
      </div>
      <div className="chips">
        {chips.map((x) => <button key={x.v} className={`chip${chip === x.v ? ' on' : ''}`} aria-pressed={chip === x.v} onClick={() => setChip(x.v)}>{x.t}</button>)}
      </div>

      {jobs.length > 0 && (
        <div className="card r20" style={{ padding: 14 }}>
          {jobs.map((j, i) => (
            <div key={i} style={{ padding: '6px 0' }}>
              <div className="row" style={{ fontSize: 14, fontWeight: 700 }}>
                <span className="ellipsis spacer">{j.name}</span>
                <span className="muted" style={{ fontSize: 12 }}>{j.error ? 'Ошибка' : { encrypting: 'Шифруем', uploading: 'Загружаем', verifying: 'Проверяем', done: 'Готово' }[j.p.stage]}</span>
              </div>
              <div className="bar" style={{ marginTop: 6 }}><i style={{ width: `${j.error ? 100 : j.p.stage === 'encrypting' ? 10 + j.p.fraction * 15 : j.p.stage === 'uploading' ? 25 + j.p.fraction * 65 : j.p.stage === 'verifying' ? 95 : 100}%`, background: j.error ? 'var(--danger)' : undefined }} /></div>
            </div>
          ))}
        </div>
      )}

      {!files ? (
        <div className="stack" style={{ gap: 10 }}>{[0, 1, 2].map((i) => <div key={i} className="skeleton" style={{ height: 64, borderRadius: 16 }} />)}</div>
      ) : !visible.length ? (
        <EmptyNote>{files.length ? 'Ничего не найдено' : 'Перетащите файлы сюда или нажмите «Загрузить». Всё шифруется до отправки.'}</EmptyNote>
      ) : (
        <div className="rows">
          <AnimatePresence initial={false}>
            {visible.map((f, i) => (
              <Appear key={f.id} i={i} exit={crumple.exit}>
                <FileRow f={f} fresh={fresh.has(f.id)} selecting={selecting} selected={selected.has(f.id)} onClick={() => (selecting ? toggle(f.id) : nav(`/file/${f.id}`))} />
              </Appear>
            ))}
          </AnimatePresence>
        </div>
      )}

      <div className="action-bar">
        <div className="row" style={{ maxWidth: 720, marginLeft: 'auto', gap: 14 }}>
          {selecting ? <>
            <button className="btn-secondary" onClick={() => { setSelecting(false); setSelected(new Set()) }}>Готово</button>
            <button className="btn-secondary" disabled={!selected.size} onClick={() => setSheet('move')}><FolderInput size={18} />Переместить</button>
            <button className="btn-primary danger" style={{ minHeight: 52 }} disabled={!selected.size} onClick={() => setSheet('trashSel')}><Trash2 size={18} />{selected.size || ''}</button>
          </> : <>
            <button className="btn-secondary" style={{ minHeight: 56 }} onClick={() => cameraRef.current?.click()}><Camera size={20} />Снять</button>
            <button className="btn-primary" onClick={() => uploadRef.current?.click()}><FileUp size={20} />Загрузить</button>
          </>}
        </div>
      </div>
      <input ref={uploadRef} type="file" multiple hidden onChange={(e) => { upload([...(e.target.files ?? [])]); e.target.value = '' }} />
      <input ref={cameraRef} type="file" accept="image/*" capture="environment" hidden onChange={(e) => { upload([...(e.target.files ?? [])]); e.target.value = '' }} />

      <AnimatePresence>
        {dragging && (
          <motion.div className="dropzone" initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }}>
            <motion.div initial={{ scale: 0.9 }} animate={{ scale: 1.04 }} transition={{ repeat: Infinity, repeatType: 'reverse', duration: 0.8 }}>
              <FileUp size={44} color="var(--accent)" />
              <h2 className="h-md" style={{ marginTop: 12 }}>Отпустите, чтобы зашифровать</h2>
              <div className="sub">в кейс «{c.name}»</div>
            </motion.div>
          </motion.div>
        )}
      </AnimatePresence>

      <RenameSheet open={sheet === 'rename'} onClose={() => setSheet(null)} initial={c.name} title="Переименовать кейс"
        onSave={async (v) => { await vault.updateCase(id, { name: v }); store.refreshCases() }} />
      <LookSheet open={sheet === 'look'} onClose={() => setSheet(null)} icon={c.icon} level={c.level}
        onSave={async (icon, level) => { await vault.updateCase(id, { icon, level }); store.refreshCases() }} />
      <KeySheet open={sheet === 'key'} onClose={() => setSheet(null)} caseID={id} />
      <DeleteSheet open={sheet === 'delete'} onClose={() => setSheet(null)} name={c.name} bytes={total} count={files?.length ?? 0}
        onDelete={async () => { await vault.purgeCase(id); await store.refreshCases(); store.refreshStorage(); store.toast('Кейс удалён'); nav('/', { replace: true }) }} />
      <MoveSheet open={sheet === 'move'} onClose={() => setSheet(null)} from={id}
        onMove={async (to) => { await vault.moveFiles([...selected], to); store.toast('Файлы перемещены'); setSelected(new Set()); setSelecting(false); load(); store.refreshCases() }} />
      <NoteSheet open={sheet === 'note'} onClose={() => setSheet(null)}
        onSave={async (title, body) => { await vault.addFile(id, title, 'note', new TextEncoder().encode(body), undefined, () => {}); load(); store.refreshCases(); store.refreshStorage() }} />
      <Confirm open={sheet === 'trashSel'} onClose={() => setSheet(null)} danger title={`Переместить в корзину: ${selected.size}?`} message="Файлы хранятся в корзине 30 дней." action="В корзину" onConfirm={trashSelected} />
    </div>
  )
}

export function FileRow({ f, onClick, selecting, selected, subtitle, fresh }: { f: VaultFile; onClick: () => void; selecting?: boolean; selected?: boolean; subtitle?: string; fresh?: boolean }) {
  const thumb = useThumb(f)
  return (
    <button className="list-row" onClick={onClick} aria-pressed={selecting ? selected : undefined}>
      {selecting && (selected ? <CheckSquare size={22} color="var(--accent)" /> : <Square size={22} color="var(--muted)" />)}
      <span className={`file-badge ${f.kind}`} style={{ position: 'relative' }}>{thumb ? <img src={thumb} alt="" /> : kindLabel[f.kind]}{fresh && <EncryptFlash />}</span>
      <span style={{ minWidth: 0, flex: 1 }}>
        <div className="row" style={{ gap: 6 }}><span className="ellipsis" style={{ fontSize: 17, fontWeight: 700 }}>{f.name}</span>{f.favorite && <Star size={14} fill="var(--warn)" color="var(--warn)" style={{ flex: 'none' }} />}</div>
        <div className="muted ellipsis" style={{ fontSize: 14, fontWeight: 500 }}>{subtitle ?? `${fmtBytes(f.bytes)} · ${fmtDate(f.createdAt)}`}</div>
      </span>
    </button>
  )
}

export function RenameSheet({ open, onClose, initial, title, onSave }: { open: boolean; onClose: () => void; initial: string; title: string; onSave: (v: string) => Promise<void> }) {
  const store = useStore()
  const [v, setV] = useState(initial)
  const [busy, setBusy] = useState(false)
  useEffect(() => { if (open) setV(initial) }, [open, initial])
  return (
    <Sheet open={open} onClose={onClose} label={title}>
      <SheetHeader title={title} onClose={onClose} />
      <form onSubmit={async (e) => { e.preventDefault(); setBusy(true); try { await onSave(v); onClose() } catch (er) { store.fail(er) } finally { setBusy(false) } }}>
        <Field label="Название" value={v} onChange={(e) => setV(e.target.value)} maxLength={80} />
        <button className="btn-primary" style={{ marginTop: 16 }} disabled={!v.trim() || busy}>{busy ? <Spinner /> : 'Сохранить'}</button>
      </form>
    </Sheet>
  )
}

function LookSheet({ open, onClose, icon, level, onSave }: { open: boolean; onClose: () => void; icon: CaseIcon; level: SecurityLevel; onSave: (i: CaseIcon, l: SecurityLevel) => Promise<void> }) {
  const store = useStore()
  const [i, setI] = useState(icon)
  const [l, setL] = useState(level)
  useEffect(() => { if (open) { setI(icon); setL(level) } }, [open, icon, level])
  return (
    <Sheet open={open} onClose={onClose} label="Значок и защита">
      <SheetHeader title="Значок и защита" onClose={onClose} />
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, 1fr)', gap: 10 }}>
        {(Object.keys(caseIcons) as CaseIcon[]).map((k) => (
          <button key={k} className="card r16 press" aria-label={caseIcons[k].title} aria-pressed={i === k} onClick={() => setI(k)}
            style={{ height: 60, display: 'grid', placeItems: 'center', color: i === k ? 'var(--accent)' : 'var(--text2)', borderColor: i === k ? 'var(--accent)' : undefined }}><CaseGlyph icon={k} size={22} /></button>
        ))}
      </div>
      <div style={{ marginTop: 16 }}>
        <Segment value={l} onChange={setL} options={[{ value: 'standard', label: 'Standard' }, { value: 'sensitive', label: 'Sensitive' }, { value: 'critical', label: 'Critical' }]} />
      </div>
      <button className="btn-primary" style={{ marginTop: 18 }} onClick={async () => { try { await onSave(i, l); onClose() } catch (e) { store.fail(e) } }}>Сохранить</button>
    </Sheet>
  )
}

function KeySheet({ open, onClose, caseID }: { open: boolean; onClose: () => void; caseID: string }) {
  const store = useStore()
  let k: ReturnType<typeof vault.exportKey> | null = null
  let err = ''
  if (open) { try { k = vault.exportKey(caseID) } catch (e) { err = (e as Error).message } }
  return (
    <Sheet open={open} onClose={onClose} label="Ключ кейса">
      <SheetHeader title="Ключ кейса" onClose={onClose} subtitle="Любой, у кого есть этот ключ и доступ к аккаунту, откроет кейс." />
      {k ? <>
        <div className="card r20 mono" style={{ padding: 16, fontSize: 18, fontWeight: 700, letterSpacing: 1, overflowWrap: 'break-word', lineHeight: 1.5, background: 'var(--card2)' }}>{k.keyString}</div>
        <div className="row" style={{ marginTop: 14 }}>
          <button className="btn-secondary" onClick={async () => { await navigator.clipboard.writeText(k!.keyString); store.toast('Скопировано') }}><Copy size={17} />Копировать</button>
          <button className="btn-secondary" onClick={() => downloadBytes(k!.fileData, k!.fileName)}><Download size={17} />Файл .key</button>
        </div>
      </> : <p className="sub">{err || 'Ключ недоступен'}. Откройте кейс ключом заново, чтобы его можно было показать.</p>}
    </Sheet>
  )
}

function DeleteSheet({ open, onClose, name, bytes, count, onDelete }: { open: boolean; onClose: () => void; name: string; bytes: number; count: number; onDelete: () => Promise<void> }) {
  const store = useStore()
  const [v, setV] = useState('')
  const [busy, setBusy] = useState(false)
  useEffect(() => { if (open) setV('') }, [open])
  return (
    <Sheet open={open} onClose={onClose} label="Удалить кейс">
      <SheetHeader title={`Удалить «${name}»?`} onClose={onClose} subtitle={`${count} ${plural(count, 'файл', 'файла', 'файлов')} · ${fmtBytes(bytes)} будут стёрты с сервера навсегда. Отменить нельзя.`} />
      <Field label={`Введите «${name}», чтобы подтвердить`} value={v} onChange={(e) => setV(e.target.value)} autoComplete="off" />
      <button className="btn-primary danger" style={{ marginTop: 16 }} disabled={v.trim() !== name || busy}
        onClick={async () => { setBusy(true); try { await onDelete() } catch (e) { store.fail(e) } finally { setBusy(false) } }}>{busy ? <Spinner /> : 'Удалить навсегда'}</button>
    </Sheet>
  )
}

export function MoveSheet({ open, onClose, from, onMove }: { open: boolean; onClose: () => void; from: string; onMove: (to: string) => Promise<void> }) {
  const store = useStore()
  const [busy, setBusy] = useState<string | null>(null)
  const targets = store.cases.filter((c) => c.isUnlocked && c.id !== from)
  return (
    <Sheet open={open} onClose={onClose} label="Переместить">
      <SheetHeader title="Переместить в кейс" onClose={onClose} subtitle="Файлы перешифруются ключом выбранного кейса. Показаны только открытые кейсы." />
      {!targets.length ? <EmptyNote>Откройте другой кейс, чтобы переместить файлы в него.</EmptyNote> : (
        <div className="card r20" style={{ padding: '0 14px' }}>
          {targets.map((t) => (
            <button key={t.id} className="list-row" disabled={!!busy} onClick={async () => { setBusy(t.id); try { await onMove(t.id); onClose() } catch (e) { store.fail(e) } finally { setBusy(null) } }}>
              <span style={{ color: 'var(--accent)' }}><CaseGlyph icon={t.icon} /></span><span className="spacer" style={{ fontWeight: 700 }}>{t.name}</span>{busy === t.id ? <Spinner /> : <LevelTag level={t.level} />}
            </button>
          ))}
        </div>
      )}
    </Sheet>
  )
}

function NoteSheet({ open, onClose, onSave }: { open: boolean; onClose: () => void; onSave: (t: string, b: string) => Promise<void> }) {
  const store = useStore()
  const [t, setT] = useState('')
  const [b, setB] = useState('')
  const [busy, setBusy] = useState(false)
  useEffect(() => { if (open) { setT(''); setB('') } }, [open])
  return (
    <Sheet open={open} onClose={onClose} label="Новая заметка">
      <SheetHeader title="Новая заметка" onClose={onClose} subtitle="Текст шифруется так же, как файлы." />
      <Field label="Заголовок" value={t} onChange={(e) => setT(e.target.value)} placeholder="Например, Пин-коды" />
      <label className="field-label" htmlFor="nb" style={{ marginTop: 14 }}>Текст</label>
      <div className="field"><textarea id="nb" value={b} onChange={(e) => setB(e.target.value)} rows={6} /></div>
      <button className="btn-primary" style={{ marginTop: 16 }} disabled={!t.trim() || busy}
        onClick={async () => { setBusy(true); try { await onSave(t.trim(), b); onClose(); store.toast('Заметка зашифрована') } catch (e) { store.fail(e) } finally { setBusy(false) } }}>{busy ? <Spinner /> : 'Сохранить'}</button>
    </Sheet>
  )
}
