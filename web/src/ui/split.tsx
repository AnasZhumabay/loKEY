// Двухколоночный экран для широких окон: слева смысловая панель (заголовок, иллюстрация, тезисы), справа — форма.
// На узком экране панель скрыта и остаётся обычная колонка, как в iOS.
import { ReactNode } from 'react'
import { motion, useReducedMotion } from 'framer-motion'
import type { LucideIcon } from 'lucide-react'
import { Brand } from './kit'

export interface SplitPoint { icon: LucideIcon; title: string; text: string }

export function SplitScreen({ aside, children, className = '', gap }: { aside: ReactNode; children: ReactNode; className?: string; gap?: number }) {
  return (
    <div className="split">
      <div className="glow" />
      <aside className="split-aside" aria-hidden={false}>{aside}</aside>
      <div className={`split-main screen narrow no-tab stack ${className}`} style={gap ? { gap } : undefined}>{children}</div>
    </div>
  )
}

/** Содержимое левой панели. */
export function SplitAside({ eyebrow, title, text, icon: Icon, chips = [], points = [], tone = 'var(--accent)', brand = false }: {
  brand?: boolean; eyebrow: string; title: ReactNode; text?: string; icon: LucideIcon; chips?: string[]; points?: SplitPoint[]; tone?: string
}) {
  const reduce = useReducedMotion()
  return (
    <div className="split-panel" style={{ '--tone': tone } as React.CSSProperties}>
      <div className="split-grid" />
      <div className="split-head">
        {brand && <Brand size={22} />}
        <span className="split-eyebrow"><i />{eyebrow}</span>
      </div>

      <div className="split-art" aria-hidden>
        {[0, 1, 2].map((i) => (
          <motion.span key={i} className={`split-ring r${i}`} animate={reduce ? undefined : { rotate: i % 2 ? -360 : 360 }}
            transition={{ duration: 60 + i * 30, repeat: Infinity, ease: 'linear' }} />
        ))}
        <motion.span className="split-core" initial={{ scale: 0.85, opacity: 0 }} animate={{ scale: 1, opacity: 1 }} transition={{ type: 'spring', stiffness: 180, damping: 16 }}>
          <Icon size={54} strokeWidth={1.6} />
        </motion.span>
        <div className="split-chips">
        {chips.map((c, i) => (
          <motion.span key={c} className={`split-chip c${i}`} initial={{ opacity: 0, y: 8 }} animate={reduce ? { opacity: 1, y: 0 } : { opacity: 1, y: [0, -6, 0] }}
            transition={reduce ? { delay: 0.2 + i * 0.1 } : { opacity: { delay: 0.2 + i * 0.12 }, y: { duration: 5 + i, repeat: Infinity, ease: 'easeInOut', delay: i * 0.6 } }}>
            <i />{c}
          </motion.span>
        ))}
        </div>
      </div>

      <div className="split-copy">
        <h2 className="split-title">{title}</h2>
        {text && <p className="split-text">{text}</p>}
        {points.length > 0 && (
          <ul className="split-points">
            {points.map(({ icon: P, title: t, text: d }, i) => (
              <motion.li key={t} initial={{ opacity: 0, x: -10 }} animate={{ opacity: 1, x: 0 }} transition={{ delay: 0.15 + i * 0.07 }}>
                <span className="split-point-icon"><P size={17} /></span>
                <span><b>{t}</b><span>{d}</span></span>
              </motion.li>
            ))}
          </ul>
        )}
      </div>
    </div>
  )
}
