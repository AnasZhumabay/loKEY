import { useEffect, useRef, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { motion } from 'framer-motion'
import { Star, Download, Trash2, Pencil, History, FolderInput, ShieldCheck, ShieldAlert, Save, FileQuestion, RotateCcw, Eye } from 'lucide-react'
import { useStore, fmtBytes, fmtDateTime, downloadBytes } from '../lib/store'
import { vault, VaultFile, FileVersion, FileKind } from '../lib/vault'
import { BackButton, Spinner, Sheet, SheetHeader, Confirm, kindLabel } from '../ui/kit'
import { RenameSheet, MoveSheet } from './Case'

const MIME: Partial<Record<FileKind, string>> = { pdf: 'application/pdf', jpg: 'image/jpeg', png: 'image/png', heic: 'image/heic', video: 'video/mp4', note: 'text/plain;charset=utf-8' }
const EXT: Partial<Record<FileKind, string>> = { pdf: '.pdf', jpg: '.jpg', png: '.png', heic: '.heic', video: '.mov', note: '.txt' }

export default function FileViewer() {
  const { id = '' } = useParams()
  const store = useStore()
  const nav = useNavigate()
  const [file, setFile] = useState<VaultFile | null>(null)
  const [data, setData] = useState<Uint8Array | null>(null)
  const [url, setUrl] = useState<string | null>(null)
  const [state, setState] = useState<'loading' | 'ok' | 'integrity' | 'locked' | 'error'>('loading')
  const [note, setNote] = useState('')
  const [text, setText] = useState('')
  const [sheet, setSheet] = useState<null | 'rename' | 'move' | 'versions' | 'trash'>(null)
  const [saving, setSaving] = useState(false)
  const urlRef = useRef<string | null>(null)

  async function load() {
    setState('loading')
    try {
      const r = await vault.openFile(id)
      setFile(r.file); setData(r.data); setNote(r.file.note ?? '')
      if (r.file.kind === 'note') setText(new TextDecoder().decode(r.data))
      if (urlRef.current) URL.revokeObjectURL(urlRef.current)
      urlRef.current = URL.createObjectURL(new Blob([r.data as BlobPart], { type: MIME[r.file.kind] ?? 'application/octet-stream' }))
      setUrl(urlRef.current)
      setState('ok')
    } catch (e) {
      const k = (e as { kind?: string }).kind
      setState(k === 'integrity' ? 'integrity' : k === 'notUnlocked' ? 'locked' : 'error')
      if (k !== 'integrity' && k !== 'notUnlocked') store.fail(e)
    }
  }
  useEffect(() => { load(); return () => { if (urlRef.current) URL.revokeObjectURL(urlRef.current) } }, [id]) // eslint-disable-line react-hooks/exhaustive-deps
  // Закрыли кейс (автоблокировка или «Закрыть все») — убираем расшифрованное и уходим.
  useEffect(() => {
    if (file && location.pathname === `/file/${id}` && !store.cases.find((c) => c.id === file.caseID)?.isUnlocked) {
      if (urlRef.current) URL.revokeObjectURL(urlRef.current)
      setData(null); setUrl(null)
      nav(`/unlock/${file.caseID}`, { replace: true })
    }
  }, [store.cases]) // eslint-disable-line react-hooks/exhaustive-deps

  async function patch(p: Parameters<typeof vault.updateFile>[1], ok?: string) {
    try { const f = await vault.updateFile(id, p); setFile(f); if (ok) store.toast(ok) } catch (e) { store.fail(e) }
  }
  async function saveText() {
    setSaving(true)
    try { const f = await vault.replaceFileContent(id, new TextEncoder().encode(text), () => {}); setFile(f); store.toast('Новая версия сохранена') } catch (e) { store.fail(e) } finally { setSaving(false) }
  }
  const filename = (f: VaultFile) => f.name + (EXT[f.kind] && !f.name.toLowerCase().endsWith(EXT[f.kind]!) ? EXT[f.kind] : '')
  const caseName = file ? store.cases.find((c) => c.id === file.caseID)?.name : ''

  return (
    <div className="screen stack" style={{ paddingBottom: 48 }}>
      <div className="glow" />
      <div className="row">
        <BackButton onClick={() => (file ? nav(`/case/${file.caseID}`) : nav(-1))} />
        <div className="spacer" style={{ minWidth: 0, textAlign: 'center' }}>
          <div className="ellipsis" style={{ fontWeight: 800, fontSize: 17 }}>{file?.name ?? ' '}</div>
          <div className="muted ellipsis" style={{ fontSize: 12, fontWeight: 600 }}>{caseName}</div>
        </div>
        <button className="icon-btn" aria-label={file?.favorite ? 'Убрать из избранного' : 'В избранное'} disabled={!file} onClick={() => file && patch({ favorite: !file.favorite }, file.favorite ? 'Убрано из избранного' : 'В избранном')}>
          <motion.span key={String(file?.favorite)} initial={{ scale: 0.4 }} animate={{ scale: 1 }} transition={{ type: 'spring', stiffness: 400, damping: 10 }} style={{ display: 'grid' }}>
            <Star size={19} fill={file?.favorite ? 'var(--warn)' : 'none'} color={file?.favorite ? 'var(--warn)' : 'currentColor'} />
          </motion.span>
        </button>
      </div>

      <div className="viewer">
      <div className="stack" style={{ gap: 16 }}>
      <div className="card r28" style={{ minHeight: 320, display: 'grid', placeItems: 'center', overflow: 'hidden', background: 'var(--card)' }}>
        {state === 'loading' && <div className="stack" style={{ alignItems: 'center', gap: 10 }}><Spinner size={28} /><span className="muted" style={{ fontWeight: 600 }}>Скачиваем и расшифровываем…</span></div>}
        {state === 'integrity' && <div className="stack" style={{ alignItems: 'center', gap: 8, padding: 24, textAlign: 'center' }}><ShieldAlert size={40} color="var(--danger)" /><b>Файл изменён или повреждён</b><span className="muted">Проверка SHA-256 не прошла — содержимое не показываем.</span></div>}
        {state === 'locked' && <div className="stack" style={{ alignItems: 'center', gap: 12 }}><span className="muted" style={{ fontWeight: 600 }}>Кейс закрыт</span><button className="btn-secondary" onClick={() => nav(-1)}>Назад</button></div>}
        {state === 'error' && <button className="btn-secondary" style={{ width: 'auto' }} onClick={load}><RotateCcw size={17} />Попробовать снова</button>}
        {state === 'ok' && file && url && <Preview file={file} url={url} text={text} setText={setText} />}
      </div>
      {state === 'ok' && file?.kind === 'note' && (
        <button className="btn-primary" onClick={saveText} disabled={saving || text === new TextDecoder().decode(data ?? new Uint8Array())}>{saving ? <Spinner /> : <><Save size={19} />Сохранить как новую версию</>}</button>
      )}
      </div>

      <div className="viewer-side stack" style={{ gap: 16 }}>
      {state === 'ok' && file && <>
        <div className="row card r20" style={{ padding: 14, gap: 12 }}>
          <ShieldCheck size={22} color="var(--accent)" />
          <div className="spacer">
            <div style={{ fontWeight: 700, fontSize: 15 }}>Целостность проверена</div>
            <div className="muted" style={{ fontSize: 13, fontWeight: 500 }}>{kindLabel[file.kind]} · {fmtBytes(file.bytes)} · добавлен {fmtDateTime(file.createdAt)}</div>
          </div>
        </div>
        <div>
          <label className="field-label" htmlFor="fnote">Заметка к файлу</label>
          <div className="field"><textarea id="fnote" value={note} onChange={(e) => setNote(e.target.value)} placeholder="Например, оригинал — в сейфе дома" rows={3} style={{ minHeight: 70 }}
            onBlur={() => note !== (file.note ?? '') && patch({ note }, 'Заметка сохранена')} /></div>
        </div>
        <div className="grid2">
          <Action icon={<Download size={19} />} label="Скачать" onClick={() => data && downloadBytes(data, filename(file), MIME[file.kind])} />
          <Action icon={<Pencil size={19} />} label="Переименовать" onClick={() => setSheet('rename')} />
          <Action icon={<History size={19} />} label="Версии" onClick={() => setSheet('versions')} />
          <Action icon={<FolderInput size={19} />} label="Переместить" onClick={() => setSheet('move')} />
        </div>
        <button className="btn-secondary" style={{ color: 'var(--danger)' }} onClick={() => setSheet('trash')}><Trash2 size={18} />В корзину</button>
      </>}
      </div>
      </div>

      {file && <>
        <RenameSheet open={sheet === 'rename'} onClose={() => setSheet(null)} initial={file.name} title="Переименовать файл" onSave={async (v) => { setFile(await vault.updateFile(id, { name: v })) }} />
        <MoveSheet open={sheet === 'move'} onClose={() => setSheet(null)} from={file.caseID}
          onMove={async (to) => { await vault.moveFiles([id], to); store.toast('Файл перемещён'); store.refreshCases(); nav(`/case/${to}`, { replace: true }) }} />
        <VersionsSheet open={sheet === 'versions'} onClose={() => setSheet(null)} file={file} onRestored={load} />
        <Confirm open={sheet === 'trash'} onClose={() => setSheet(null)} danger title="Переместить в корзину?" message="Файл можно будет восстановить в течение 30 дней." action="В корзину"
          onConfirm={async () => { try { await vault.trashFiles([id]); store.toast('Файл в корзине'); store.refreshCases(); store.refreshStorage(); nav(`/case/${file.caseID}`, { replace: true }) } catch (e) { store.fail(e) } }} />
      </>}
    </div>
  )
}

function Action({ icon, label, onClick }: { icon: React.ReactNode; label: string; onClick: () => void }) {
  return <button className="card r20 press row" onClick={onClick} style={{ height: 58, padding: '0 16px', fontWeight: 700, fontSize: 15, gap: 10 }}><span style={{ color: 'var(--accent)', display: 'grid' }}>{icon}</span>{label}</button>
}

function Preview({ file, url, text, setText }: { file: VaultFile; url: string; text: string; setText: (s: string) => void }) {
  if (file.kind === 'jpg' || file.kind === 'png') return <img src={url} alt={file.name} style={{ maxWidth: '100%', maxHeight: 'calc(100vh - 150px)', display: 'block', objectFit: 'contain' }} />
  if (file.kind === 'pdf') return <iframe src={url} title={file.name} style={{ width: '100%', height: 'calc(100vh - 150px)', minHeight: 480, border: 0, background: '#fff' }} />
  if (file.kind === 'video') return <video src={url} controls playsInline style={{ width: '100%', maxHeight: '70vh', background: '#000' }} />
  if (file.kind === 'note') return (
    <textarea value={text} onChange={(e) => setText(e.target.value)} aria-label="Текст заметки"
      style={{ width: '100%', minHeight: 320, border: 0, outline: 0, resize: 'vertical', background: 'transparent', padding: 20, fontSize: 16, lineHeight: 1.6 }} />
  )
  return (
    <div className="stack" style={{ alignItems: 'center', gap: 10, padding: 32, textAlign: 'center' }}>
      <FileQuestion size={44} color="var(--muted)" />
      <b>{file.kind === 'heic' ? 'HEIC браузер не показывает' : 'Предпросмотра нет'}</b>
      <span className="muted">Скачайте файл — он сохранится уже расшифрованным.</span>
    </div>
  )
}

function VersionsSheet({ open, onClose, file, onRestored }: { open: boolean; onClose: () => void; file: VaultFile; onRestored: () => void }) {
  const store = useStore()
  const [list, setList] = useState<FileVersion[] | null>(null)
  const [busy, setBusy] = useState<string | null>(null)
  useEffect(() => { if (open) { setList(null); vault.listVersions(file.id).then(setList).catch((e) => { store.fail(e); setList([]) }) } }, [open, file.id]) // eslint-disable-line react-hooks/exhaustive-deps
  return (
    <Sheet open={open} onClose={onClose} label="Версии">
      <SheetHeader title="Версии" onClose={onClose} subtitle="Каждая версия зашифрована и проверяется по SHA-256." />
      {!list ? <div style={{ display: 'grid', placeItems: 'center', padding: 24 }}><Spinner /></div> : (
        <div className="card r20" style={{ padding: '0 14px' }}>
          {list.map((v) => (
            <div key={v.id} className="list-row">
              <span className="spacer">
                <div style={{ fontWeight: 700 }}>{v.isCurrent ? 'Текущая' : fmtDateTime(v.createdAt)}</div>
                <div className="muted" style={{ fontSize: 13, fontWeight: 500 }}>{v.name} · {fmtBytes(v.bytes)}</div>
              </span>
              <button className="icon-btn" aria-label="Скачать версию" onClick={async () => {
                try { downloadBytes(await vault.openVersion(file.id, v.id), v.name) } catch (e) { store.fail(e) }
              }}><Eye size={17} /></button>
              {!v.isCurrent && <button className="btn-link" disabled={!!busy} onClick={async () => {
                setBusy(v.id); try { await vault.restoreVersion(file.id, v.id); store.toast('Версия восстановлена'); onClose(); onRestored() } catch (e) { store.fail(e) } finally { setBusy(null) }
              }}>{busy === v.id ? <Spinner /> : 'Вернуть'}</button>}
            </div>
          ))}
        </div>
      )}
    </Sheet>
  )
}
