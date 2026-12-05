// Компоненты дизайн-системы — веб-аналоги DesignSystem/Components.swift.
import { ReactNode, useEffect, useRef, useState, InputHTMLAttributes, forwardRef } from 'react'
import { motion, AnimatePresence } from 'framer-motion'
import {
  IdCard, CreditCard, HeartPulse, House, Plane, Briefcase, Image, KeyRound, FileText, Video, NotebookText, Eye, EyeOff, X, ChevronLeft, Loader2,
} from 'lucide-react'
import type { CaseIcon, FileKind } from '../lib/vault'
import type { SecurityLevel } from '../lib/api'

export function BrandMark({ width = 36, stem = 'var(--text)', ring = 'var(--accent)', className }: { width?: number; stem?: string; ring?: string; className?: string }) {
  return (
    <svg width={width} height={(width * 137) / 244} viewBox="0 0 244 137" className={className} aria-label="loKEY" role="img">
      <path d="M14 122 L142 14 L142 122" fill="none" stroke={stem} strokeWidth="26" strokeLinecap="round" strokeLinejoin="round" />
      <circle cx="198" cy="92" r="30" fill="none" stroke={ring} strokeWidth="26" />
    </svg>
  )
}
export function Wordmark({ size = 22 }: { size?: number }) {
  return <span className="wordmark" style={{ fontSize: size, letterSpacing: -size * 0.02 }}><b>lo</b>KEY</span>
}
export function Brand({ size = 22 }: { size?: number }) {
  return <div className="row" style={{ gap: 10 }}><BrandMark width={size * 1.64} /><Wordmark size={size} /></div>
}

export const caseIcons: Record<CaseIcon, { Icon: typeof IdCard; title: string }> = {
  document: { Icon: IdCard, title: 'Документы' }, wallet: { Icon: CreditCard, title: 'Финансы' }, health: { Icon: HeartPulse, title: 'Здоровье' },
  home: { Icon: House, title: 'Дом' }, travel: { Icon: Plane, title: 'Поездки' }, work: { Icon: Briefcase, title: 'Работа' },
  photo: { Icon: Image, title: 'Фото' }, key: { Icon: KeyRound, title: 'Ключи' },
}
export function CaseGlyph({ icon, size = 20 }: { icon: CaseIcon; size?: number }) {
  const { Icon } = caseIcons[icon] ?? caseIcons.key
  return <Icon size={size} strokeWidth={2.2} />
}

export const levelTitle: Record<SecurityLevel, string> = { standard: 'STANDARD', sensitive: 'SENSITIVE', critical: 'CRITICAL' }
export const levelColor: Record<SecurityLevel, string> = { standard: 'var(--muted)', sensitive: 'var(--purple)', critical: 'var(--warn)' }
export function LevelTag({ level }: { level: SecurityLevel }) { return <span className={`level ${level}`}>{levelTitle[level]}</span> }

export const kindLabel: Record<FileKind, string> = { pdf: 'PDF', jpg: 'JPG', heic: 'HEIC', png: 'PNG', video: 'MOV', note: 'NOTE', password: 'PASS', card: 'CARD', other: 'FILE' }
export function KindIcon({ kind, size = 16 }: { kind: FileKind; size?: number }) {
  const I = kind === 'jpg' || kind === 'heic' || kind === 'png' ? Image : kind === 'video' ? Video : kind === 'note' ? NotebookText
    : kind === 'password' ? KeyRound : kind === 'card' ? CreditCard : FileText
  return <I size={size} strokeWidth={2.2} />
}
export const kindTint = (k: FileKind) => (k === 'pdf' ? 'var(--warn)' : 'var(--accent)')

export function IconButton({ label, onClick, children, badge }: { label: string; onClick?: () => void; children: ReactNode; badge?: number }) {
  return (
    <button className="icon-btn" aria-label={label} title={label} onClick={onClick}>
      {children}
      {!!badge && <span className="pill" style={{ position: 'absolute', top: -4, right: -4, height: 18, minWidth: 18, padding: '0 5px', background: 'var(--accent)', color: 'var(--bg)', fontSize: 10, fontWeight: 800, justifyContent: 'center' }}>{badge}</span>}
    </button>
  )
}
export function BackButton({ onClick }: { onClick: () => void }) {
  return <IconButton label="Назад" onClick={onClick}><ChevronLeft size={22} strokeWidth={2.4} /></IconButton>
}

export function Spinner({ size = 18 }: { size?: number }) { return <Loader2 size={size} className="spin" aria-label="Загрузка" /> }

type FieldProps = InputHTMLAttributes<HTMLInputElement> & { label?: string; error?: string; mono?: boolean; trailing?: ReactNode; leading?: ReactNode; secure?: boolean }
export const Field = forwardRef<HTMLInputElement, FieldProps>(function Field({ label, error, mono, trailing, leading, secure, id, className, ...rest }, ref) {
  const [shown, setShown] = useState(false)
  const fid = id ?? (label ? 'f-' + label.replace(/\s+/g, '-') : undefined)
  return (
    <div className={className}>
      {label && <label className="field-label" htmlFor={fid}>{label}</label>}
      <div className={`field${error ? ' error' : ''}${mono ? ' mono' : ''}`}>
        {leading}
        <input ref={ref} id={fid} {...rest} type={secure ? (shown ? 'text' : 'password') : rest.type} aria-invalid={!!error} />
        {secure && (
          <button type="button" aria-label={shown ? 'Скрыть пароль' : 'Показать пароль'} onClick={() => setShown(!shown)} style={{ color: 'var(--muted)', width: 44, height: 44, display: 'grid', placeItems: 'center', marginRight: -10 }}>
            {shown ? <EyeOff size={22} /> : <Eye size={22} />}
          </button>
        )}
        {trailing}
      </div>
      {error && <div className="field-error" role="alert">{error}</div>}
    </div>
  )
})

export function Segment<T extends string>({ value, options, onChange }: { value: T; options: { value: T; label: string }[]; onChange: (v: T) => void }) {
  const i = Math.max(0, options.findIndex((o) => o.value === value))
  return (
    <div className="segment" role="tablist">
      <span className="thumb" style={{ left: `calc(5px + ${i} * (100% - 10px) / ${options.length})`, width: `calc((100% - 10px) / ${options.length})` }} />
      {options.map((o) => (
        <button key={o.value} type="button" role="tab" aria-selected={o.value === value} className={o.value === value ? 'on' : ''} onClick={() => onChange(o.value)}>{o.label}</button>
      ))}
    </div>
  )
}

/** Нижний лист / модальное окно. */
export function Sheet({ open, onClose, children, label }: { open: boolean; onClose: () => void; children: ReactNode; label?: string }) {
  const ref = useRef<HTMLDivElement>(null)
  useEffect(() => {
    if (!open) return
    const prev = document.activeElement as HTMLElement | null
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') onClose() }
    window.addEventListener('keydown', onKey)
    setTimeout(() => ref.current?.querySelector<HTMLElement>('input, textarea, button:not([data-skip])')?.focus(), 60)
    return () => { window.removeEventListener('keydown', onKey); prev?.focus?.() }
  }, [open, onClose])
  return (
    <AnimatePresence>
      {open && (
        <motion.div className="overlay" initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }} onMouseDown={(e) => { if (e.target === e.currentTarget) onClose() }}>
          <motion.div ref={ref} className="sheet" role="dialog" aria-modal="true" aria-label={label}
            initial={{ y: 60, opacity: 0, scale: 0.98 }} animate={{ y: 0, opacity: 1, scale: 1 }} exit={{ y: 40, opacity: 0 }}
            transition={{ type: 'spring', stiffness: 420, damping: 34 }}>
            <div className="grabber" />
            {children}
          </motion.div>
        </motion.div>
      )}
    </AnimatePresence>
  )
}
export function SheetHeader({ title, onClose, subtitle }: { title: string; onClose: () => void; subtitle?: string }) {
  return (
    <div className="row" style={{ alignItems: 'flex-start', marginBottom: 16 }}>
      <div className="spacer">
        <h2 className="h-md">{title}</h2>
        {subtitle && <div className="sub" style={{ marginTop: 4, fontSize: 14 }}>{subtitle}</div>}
      </div>
      <button className="icon-btn" data-skip aria-label="Закрыть" onClick={onClose} style={{ width: 36, height: 36 }}><X size={18} /></button>
    </div>
  )
}

/** Подтверждение (аналог confirmationDialog). */
export function Confirm({ open, title, message, action, danger, onConfirm, onClose }: {
  open: boolean; title: string; message?: string; action: string; danger?: boolean; onConfirm: () => void; onClose: () => void
}) {
  return (
    <Sheet open={open} onClose={onClose} label={title}>
      <h2 className="h-md" style={{ marginBottom: 8 }}>{title}</h2>
      {message && <p className="sub" style={{ marginTop: 0 }}>{message}</p>}
      <div className="stack" style={{ gap: 10, marginTop: 18 }}>
        <button className={`btn-primary${danger ? ' danger' : ''}`} onClick={() => { onConfirm(); onClose() }}>{action}</button>
        <button className="btn-secondary" onClick={onClose}>Отмена</button>
      </div>
    </Sheet>
  )
}

/** Появление элементов списка с задержкой (lkAppear). */
export function Appear({ i = 0, children, className, style, exit }: { i?: number; children: ReactNode; className?: string; style?: React.CSSProperties; exit?: object }) {
  return (
    <motion.div className={className} style={style} initial={{ opacity: 0, y: 14, scale: 0.98 }} animate={{ opacity: 1, y: 0, scale: 1 }} exit={exit as never}
      transition={{ type: 'spring', stiffness: 380, damping: 30, delay: Math.min(i, 12) * 0.035 }}>
      {children}
    </motion.div>
  )
}

export function EmptyNote({ children }: { children: ReactNode }) {
  return <div className="dashed muted" style={{ padding: '28px 16px', textAlign: 'center', fontWeight: 600, fontSize: 14 }}>{children}</div>
}
