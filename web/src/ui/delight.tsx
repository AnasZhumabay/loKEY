// Веб-версии анимаций из iOS (DesignSystem/Delight.swift, Delight2.swift).
// Все учитывают «Уменьшить движение»: framer-motion через MotionConfig, CSS через prefers-reduced-motion.
import { ReactNode, useEffect, useRef, useState } from 'react'
import { motion, useReducedMotion, AnimatePresence } from 'framer-motion'
import { Lock } from 'lucide-react'
import { Wordmark } from './kit'

export const reduced = () => typeof matchMedia !== 'undefined' && matchMedia('(prefers-reduced-motion: reduce)').matches

/** Волна замков: печать-замок на карточке при «Закрыть все», с задержкой по индексу. */
export function LockWaveStamp({ trigger, delay, radius = 24 }: { trigger: number; delay: number; radius?: number }) {
  const rm = useReducedMotion()
  const first = useRef(trigger)   // волна только на новое «Закрыть все», не при каждом показе экрана
  if (!trigger || rm || trigger === first.current) return null
  return (
    <motion.div key={trigger} aria-hidden style={{ position: 'absolute', inset: 0, borderRadius: radius, display: 'grid', placeItems: 'center', pointerEvents: 'none', zIndex: 3,
      background: 'color-mix(in srgb, var(--accent) 22%, transparent)' }}
      initial={{ opacity: 0, scale: 0.3 }}
      animate={{ opacity: [0, 1, 1, 0], scale: [0.3, 1.08, 1, 1, 0.85] }}
      transition={{ delay, duration: 1.18, times: [0, 0.1, 0.79, 1], scale: { delay, duration: 1.18, times: [0, 0.24, 0.41, 0.79, 1] } }}>
      <motion.span style={{ position: 'absolute', width: 60, height: 60, borderRadius: '50%', border: '3px solid var(--accent)' }}
        initial={{ scale: 0.6, opacity: 0 }} animate={{ scale: [0.6, 2.2], opacity: [0.9, 0] }} transition={{ delay: delay + 0.1, duration: 0.6, ease: 'easeOut' }} />
      <span style={{ width: 58, height: 58, borderRadius: '50%', background: 'var(--accent)', display: 'grid', placeItems: 'center', boxShadow: '0 0 24px color-mix(in srgb, var(--accent) 50%, transparent)' }}>
        <Lock size={26} strokeWidth={3} color="#fff" fill="#fff" />
      </span>
    </motion.div>
  )
}

/** Поверх иконки нового файла бегут случайные символы, затем защёлкивается замок и всё растворяется. */
const GLYPHS = '0123456789ABCDEF#%&@'
export function EncryptFlash({ radius = 16 }: { radius?: number }) {
  const [t, setT] = useState(0)
  const start = useRef(performance.now())
  useEffect(() => {
    if (reduced()) { setT(9); return }
    const id = setInterval(() => setT((performance.now() - start.current) / 1000), 50)
    return () => clearInterval(id)
  }, [])
  if (t > 1.6) return null
  const rand = () => Array.from({ length: 3 }, () => GLYPHS[Math.floor(Math.random() * GLYPHS.length)]).join('')
  const lockScale = t < 1.1 ? 0.6 + (t - 0.9) * 3 : 1.2 - Math.min(0.2, t - 1.1)
  return (
    <span aria-hidden style={{ position: 'absolute', inset: 0, borderRadius: radius, background: 'var(--card2)', display: 'grid', placeItems: 'center',
      opacity: t < 1.25 ? 1 : Math.max(0, 1 - (t - 1.25) / 0.35), pointerEvents: 'none' }}>
      {t < 0.9
        ? <span className="mono" style={{ fontSize: 11, fontWeight: 700, lineHeight: 1.05, color: 'var(--accent)', textAlign: 'center' }}>{rand()}<br />{rand()}<br />{rand()}</span>
        : <Lock size={20} strokeWidth={3} color="var(--accent)" style={{ transform: `scale(${lockScale})` }} />}
    </span>
  )
}

/** Сминание при удалении: файл сжимается, поворачивается и улетает вниз-вправо, к корзине. */
export const crumple = {
  initial: false as const,
  exit: { scaleX: 0.08, scaleY: 0.05, rotate: 38, x: 150, y: 320, filter: 'blur(3px)', opacity: 0, transition: { duration: 0.45, ease: 'easeIn' as const } },
}

/** Смена темы кругом из точки нажатия (View Transitions API; без неё — мгновенно). */
export function themeReveal(e: { clientX: number; clientY: number } | null, change: () => void) {
  const doc = document as Document & { startViewTransition?: (cb: () => void) => { ready: Promise<void> } }
  if (!doc.startViewTransition || reduced() || !e) { change(); return }
  const x = e.clientX, y = e.clientY
  const r = Math.hypot(Math.max(x, innerWidth - x), Math.max(y, innerHeight - y)) + 20
  const vt = doc.startViewTransition(change)
  vt.ready.then(() => {
    document.documentElement.animate(
      { clipPath: [`circle(1px at ${x}px ${y}px)`, `circle(${r}px at ${x}px ${y}px)`] },
      { duration: 650, easing: 'cubic-bezier(.65,0,.35,1)', pseudoElement: '::view-transition-new(root)' },
    )
  }).catch(() => {})
}

/** Своё движение у каждого пункта меню при нажатии. */
export type BumpKind = 'cases' | 'favorites' | 'journal' | 'settings' | 'plain'
export function bumpFor(kind: BumpKind) {
  switch (kind) {
    case 'favorites': return { rotate: [0, 216], scale: [1, 0.85, 1.12, 1] }
    case 'settings': return { rotate: [0, 90, 0], scale: [1, 0.85, 1.12, 1] }
    case 'cases': return { y: [0, -7, 0], scale: [1, 0.85, 1.12, 1] }
    case 'journal': return { scaleX: [1, 1.35, 1], scale: [1, 0.85, 1.12, 1] }
    default: return { scale: [1, 0.85, 1.12, 1] }
  }
}

/** Сетка точек-сканер: по ней бежит волна, пока идёт проверка ключа. */
export function ScanDots({ size = 150, color = 'var(--accent)' }: { size?: number; color?: string }) {
  const ref = useRef<HTMLCanvasElement>(null)
  useEffect(() => {
    const cv = ref.current
    if (!cv || reduced()) return
    const dpr = devicePixelRatio || 1
    cv.width = size * dpr; cv.height = size * dpr
    const ctx = cv.getContext('2d')!
    const col = getComputedStyle(cv).color
    let raf = 0
    const draw = (now: number) => {
      const t = now / 1000
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
      ctx.clearRect(0, 0, size, size)
      const n = 9, step = size / n
      for (let r = 0; r < n; r++) for (let c = 0; c < n; c++) {
        const x = (c + 0.5) * step, y = (r + 0.5) * step
        const d = Math.hypot(x - size / 2, y - size / 2) / (size / 2)
        if (d > 1) continue
        const wave = 0.5 + 0.5 * Math.sin(d * 9 - t * 6)
        ctx.globalAlpha = 0.25 + 0.6 * wave
        ctx.fillStyle = col
        ctx.beginPath(); ctx.arc(x, y, 1.2 + 1.8 * wave, 0, Math.PI * 2); ctx.fill()
      }
      raf = requestAnimationFrame(draw)
    }
    raf = requestAnimationFrame(draw)
    return () => cancelAnimationFrame(raf)
  }, [size])
  return <canvas ref={ref} aria-hidden style={{ width: size, height: size, color, pointerEvents: 'none' }} />
}

/** Красная вспышка по краям экрана при ошибке. */
export function ErrorVignette({ trigger }: { trigger: number }) {
  if (!trigger) return null
  return (
    <motion.div key={trigger} aria-hidden initial={{ opacity: 0 }} animate={{ opacity: [0, 0.9, 0] }} transition={{ duration: 0.72, times: [0, 0.17, 1] }}
      style={{ position: 'fixed', inset: 0, zIndex: 95, pointerEvents: 'none', boxShadow: 'inset 0 0 60px 18px var(--danger)', borderRadius: 0 }} />
  )
}

/** 8 ячеек по 4 символа: заполненная группа «защёлкивается», полный ключ — волна подсветки. */
export function KeyGroupsMeter({ value }: { value: string }) {
  const filled = Math.min(8, Math.floor(value.replace(/-/g, '').length / 4))
  const [wave, setWave] = useState(0)
  const prev = useRef(filled)
  useEffect(() => {
    if (filled === 8 && prev.current < 8) setWave((w) => w + 1)
    prev.current = filled
  }, [filled])
  return (
    <div className="row" style={{ gap: 5 }} role="img" aria-label={`Введено групп ключа: ${filled} из 8`}>
      {Array.from({ length: 8 }, (_, i) => (
        <motion.span key={`${i}-${wave}`} style={{ flex: 1, height: 6, borderRadius: 3, background: i < filled ? 'var(--accent)' : 'rgba(var(--ink), .1)' }}
          initial={false}
          animate={{ scaleY: wave && filled === 8 ? [1, 1.6, 1] : i < filled ? 1 : 0.7 }}
          transition={wave && filled === 8 ? { delay: i * 0.05, duration: 0.37 } : { type: 'spring', stiffness: 500, damping: 12 }} />
      ))}
    </div>
  )
}

/** Пульс и красный цвет таймера в последние 10 секунд автоблокировки. */
export function FinalSeconds({ seconds, children }: { seconds: number | null; children: ReactNode }) {
  const last = seconds != null && seconds <= 10 && seconds > 0
  return (
    <motion.span key={last ? seconds : 'idle'} style={{ display: 'inline-flex', color: last ? 'var(--danger)' : 'var(--accent)' }}
      initial={last ? { scale: 1 } : false} animate={last ? { scale: [1, 1.18, 1] } : { scale: 1 }} transition={{ duration: 0.42 }}>
      {children}
    </motion.span>
  )
}

/** Медленное покачивание, как у ключа на брелоке (живые пустые экраны). */
export function Swing({ children }: { children: ReactNode }) {
  return (
    <motion.div style={{ transformOrigin: 'top center', display: 'inline-block' }} animate={{ rotate: [-9, 9] }}
      transition={{ duration: 1.6, repeat: Infinity, repeatType: 'reverse', ease: 'easeInOut' }}>
      {children}
    </motion.div>
  )
}

/** Переключатель-замок: в кружке замок, при включении он защёлкивается. */
export function LockToggle({ checked, onChange, label }: { checked: boolean; onChange: (v: boolean) => void; label: string }) {
  return (
    <button type="button" role="switch" aria-checked={checked} aria-label={label} onClick={() => onChange(!checked)}
      style={{ width: 56, height: 34, flex: 'none', borderRadius: 17, padding: 3, background: checked ? 'var(--accent)' : 'var(--track)', transition: 'background .25s', display: 'flex' }}>
      <motion.span layout transition={{ type: 'spring', stiffness: 600, damping: 30 }}
        style={{ width: 28, height: 28, borderRadius: '50%', background: '#fff', display: 'grid', placeItems: 'center', marginLeft: checked ? 'auto' : 0, boxShadow: '0 2px 6px rgba(0,0,0,.25)' }}>
        <motion.span key={String(checked)} initial={{ scale: 0.4, rotate: -30 }} animate={{ scale: 1, rotate: 0 }} transition={{ type: 'spring', stiffness: 500, damping: 12 }} style={{ display: 'grid' }}>
          <Lock size={14} strokeWidth={3} color={checked ? 'var(--accent-dim)' : '#8B939E'} />
        </motion.span>
      </motion.span>
    </button>
  )
}

/** Знак loKEY, который рисуется штрихом (для заставки). */
function AnimatedMark({ width }: { width: number }) {
  return (
    <svg width={width} height={(width * 137) / 244} viewBox="0 0 244 137" aria-hidden>
      <motion.path d="M14 122 L142 14 L142 122" fill="none" stroke="var(--text)" strokeWidth="26" strokeLinecap="round" strokeLinejoin="round"
        initial={{ pathLength: 0 }} animate={{ pathLength: 1 }} transition={{ duration: 0.7, ease: 'easeInOut' }} />
      <motion.circle cx="198" cy="92" r="30" fill="none" stroke="var(--accent)" strokeWidth="26" style={{ transformBox: 'fill-box', transformOrigin: 'center' }}
        initial={{ scale: 0, opacity: 0 }} animate={{ scale: 1, opacity: 1 }} transition={{ type: 'spring', stiffness: 380, damping: 14, delay: 0.6 }} />
    </svg>
  )
}

/** Заставка: логотип рисуется, «вдыхает», затем его «o» раскрывается порталом, сквозь который виден сайт.
 *  Держится, пока приложение не готово (ready), но не меньше ~1,5 с. Показывается один раз за сеанс вкладки. */
export function LaunchSplash({ ready, onFinish }: { ready: boolean; onFinish: () => void }) {
  const W = 130
  const started = useRef(performance.now())
  const [phase, setPhase] = useState<'show' | 'inhale' | 'portal'>('show')
  const [hole, setHole] = useState(0)
  useEffect(() => {
    if (!ready) return
    const wait = Math.max(0, 1550 - (performance.now() - started.current))
    const t1 = setTimeout(() => {
      if (reduced()) { onFinish(); return }
      setPhase('inhale')
      setTimeout(() => {
        setPhase('portal')
        const s = performance.now()
        const tick = () => {
          const p = Math.min(1, (performance.now() - s) / 700)
          const e = p < 0.5 ? 4 * p * p * p : 1 - Math.pow(-2 * p + 2, 3) / 2
          setHole(e)
          if (p < 1) requestAnimationFrame(tick); else onFinish()
        }
        requestAnimationFrame(tick)
      }, 160)
    }, wait)
    return () => clearTimeout(t1)
  }, [ready]) // eslint-disable-line react-hooks/exhaustive-deps

  // центр «o» в знаке: (198/244, 92/137) от рамки логотипа
  const H = (W * 137) / 244
  const cx = innerWidth / 2 + (198 / 244 - 0.5) * W
  const cy = innerHeight / 2 - 20 + (92 / 137 - 0.5) * H
  const far = Math.hypot(Math.max(cx, innerWidth - cx), Math.max(cy, innerHeight - cy)) + 30
  const r = hole * far
  const mask = `radial-gradient(circle at ${cx}px ${cy}px, transparent ${r}px, #000 ${r + 1}px)`
  return (
    <div aria-hidden style={{ position: 'fixed', inset: 0, zIndex: 100, pointerEvents: phase === 'portal' ? 'none' : 'auto' }}>
      <div style={{ position: 'absolute', inset: 0, background: 'var(--bg)', WebkitMaskImage: mask, maskImage: mask }}>
        <div className="glow" style={{ position: 'absolute' }} />
      </div>
      <AnimatePresence>
        <motion.div style={{ position: 'absolute', left: 0, right: 0, top: innerHeight / 2 - 20 - H / 2, display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 18,
          transformOrigin: `${50 + (198 / 244 - 0.5) * W / innerWidth * 100}% ${H * 0.35}px` }}
          animate={phase === 'show' ? { scale: 1, opacity: 1 } : phase === 'inhale' ? { scale: 0.9, opacity: 1 } : { scale: 9, opacity: 0 }}
          transition={phase === 'portal' ? { scale: { duration: 0.7, ease: [0.7, 0, 0.3, 1] }, opacity: { duration: 0.35, delay: 0.1 } } : { duration: 0.16 }}>
          <AnimatedMark width={W} />
          <motion.div initial={{ opacity: 0, y: 8 }} animate={{ opacity: 1, y: 0 }} transition={{ delay: 0.9, duration: 0.5 }}><Wordmark size={22} /></motion.div>
        </motion.div>
      </AnimatePresence>
    </div>
  )
}
