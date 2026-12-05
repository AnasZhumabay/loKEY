// Меню сайта: боковая панель на компьютере, шапка с выезжающим меню на телефоне.
import { ReactNode, useEffect, useState } from 'react'
import { NavLink, useLocation, useNavigate } from 'react-router-dom'
import { motion, AnimatePresence } from 'framer-motion'
import { MessagesSquare } from 'lucide-react'
import { chat, blockedSet } from '../lib/chat'
import { useChatVersion } from './chatKit'
import { LayoutGrid, Star, Activity, Trash2, SlidersHorizontal, Plus, Lock, LogOut, Menu, X, Moon, Sun, MonitorSmartphone, LockOpen } from 'lucide-react'
import { useStore, fmtBytes, fmtClock } from '../lib/store'
import { flushSync } from 'react-dom'
import { Brand, CaseGlyph } from './kit'
import { bumpFor, BumpKind, themeReveal, FinalSeconds } from './delight'

const NAV = [
  { to: '/', icon: LayoutGrid, title: 'Кейсы', end: true, bump: 'cases' as BumpKind },
  { to: '/chats', icon: MessagesSquare, title: 'Сообщения', bump: 'plain' as BumpKind },
  { to: '/favorites', icon: Star, title: 'Избранное', bump: 'favorites' as BumpKind },
  { to: '/journal', icon: Activity, title: 'Журнал', bump: 'journal' as BumpKind },
  { to: '/trash', icon: Trash2, title: 'Корзина', bump: 'plain' as BumpKind },
  { to: '/settings', icon: SlidersHorizontal, title: 'Настройки', end: true, bump: 'settings' as BumpKind },
  { to: '/settings/sessions', icon: MonitorSmartphone, title: 'Устройства', bump: 'plain' as BumpKind },
]

function MenuContent({ onNavigate }: { onNavigate?: () => void }) {
  const store = useStore()
  const nav = useNavigate()
  const open = store.cases.filter((c) => c.isUnlocked)
  const s = store.storage
  const go = (to: string) => { nav(to); onNavigate?.() }
  const dark = store.theme === 'system' ? !matchMedia('(prefers-color-scheme: light)').matches : store.theme === 'dark'
  const [bumps, setBumps] = useState<Record<string, number>>({})
  useChatVersion()
  const chatUnread = chat.status === 'ready' ? chat.unreadTotal(blockedSet(store.account?.id)) : 0

  return (
    <div className="side-inner">
      <button className="side-brand" onClick={() => go('/')} aria-label="loKEY — на главную"><Brand size={24} /></button>

      <button className="btn-primary side-new" onClick={() => go('/new')}><Plus size={20} strokeWidth={2.6} />Новый кейс</button>

      <nav className="side-nav" aria-label="Разделы">
        {NAV.map((n) => {
          const I = n.icon
          return (
            <NavLink key={n.to} to={n.to} end={n.end} onClick={() => { setBumps((b) => ({ ...b, [n.to]: (b[n.to] ?? 0) + 1 })); onNavigate?.() }} className={({ isActive }) => `side-link${isActive ? ' on' : ''}`}>
              {({ isActive }) => <>
                {isActive && <motion.span layoutId={onNavigate ? 'sidePillM' : 'sidePill'} className="side-pill" transition={{ type: 'spring', stiffness: 500, damping: 38 }} />}
                <motion.span key={bumps[n.to] ?? 0} style={{ display: 'grid' }} initial={false} animate={bumps[n.to] ? bumpFor(n.bump) : {}} transition={{ duration: 0.55, ease: 'easeOut' }}>
                  <I size={20} strokeWidth={isActive ? 2.4 : 2} />
                </motion.span>
                <span className="spacer">{n.title}</span>
                {n.to === '/' && store.cases.length > 0 && <span className="side-count">{store.cases.length}</span>}
                {n.to === '/chats' && chatUnread > 0 && <motion.span key={chatUnread} initial={{ scale: 0.5 }} animate={{ scale: 1 }} className="side-count" style={{ background: 'var(--accent)', color: 'var(--bg)' }}>{chatUnread}</motion.span>}
              </>}
            </NavLink>
          )
        })}
      </nav>

      {open.length > 0 && (
        <div className="side-section">
          <div className="caps row" style={{ margin: '0 12px 6px' }}>
            <span className="spacer">Открытые</span>
            {store.secondsLeft != null && <FinalSeconds seconds={store.secondsLeft}><span className="mono" style={{ color: 'inherit', letterSpacing: 0 }}>{fmtClock(store.secondsLeft)}</span></FinalSeconds>}
          </div>
          {open.slice(0, 6).map((c) => (
            <NavLink key={c.id} to={`/case/${c.id}`} onClick={onNavigate} className={({ isActive }) => `side-link small${isActive ? ' on' : ''}`}>
              <span style={{ color: 'var(--accent)', display: 'grid' }}><CaseGlyph icon={c.icon} size={17} /></span>
              <span className="spacer ellipsis">{c.name}</span>
              <LockOpen size={13} color="var(--accent)" />
            </NavLink>
          ))}
          <button className="side-link small" onClick={() => { store.lockAll(); store.toast('Все кейсы закрыты') }} style={{ color: 'var(--accent)' }}>
            <Lock size={17} /><span className="spacer">Закрыть все</span><kbd className="kbd">⇧⌘L</kbd>
          </button>
        </div>
      )}

      <div className="spacer" />

      {s && (
        <button className="side-storage" onClick={() => go('/settings/plans')}>
          <div className="row" style={{ fontSize: 13, fontWeight: 700 }}><span className="spacer">Хранилище</span><span className="muted mono">{fmtBytes(s.usedBytes)} / {fmtBytes(s.limitBytes)}</span></div>
          <div className="bar" style={{ height: 6, marginTop: 8 }}><i style={{ width: `${Math.max(1, Math.min(100, (s.usedBytes / Math.max(1, s.limitBytes)) * 100))}%` }} /></div>
        </button>
      )}

      {store.account && (
        <div className="side-user">
          <span className="avatar">{store.account.username.slice(0, 1).toUpperCase()}</span>
          <span style={{ minWidth: 0, flex: 1 }}>
            <div className="ellipsis" style={{ fontWeight: 800, fontSize: 14 }}>@{store.account.username}</div>
            <div className="muted ellipsis" style={{ fontSize: 12, fontWeight: 500 }}>{store.account.email}</div>
          </span>
          <button className="icon-btn sm" aria-label={dark ? 'Светлая тема' : 'Тёмная тема'} title="Тема" onClick={(e) => themeReveal(e, () => flushSync(() => store.setTheme(dark ? 'light' : 'dark')))}>{dark ? <Sun size={16} /> : <Moon size={16} />}</button>
          <button className="icon-btn sm" aria-label="Выйти" title="Выйти" onClick={() => store.signOut()}><LogOut size={16} /></button>
        </div>
      )}
    </div>
  )
}

export default function Shell({ children }: { children: ReactNode }) {
  const [drawer, setDrawer] = useState(false)
  const store = useStore()
  useChatVersion()
  // Чат: ключи готовятся после входа; почтовый ящик проверяется в фоне (в открытой переписке — чаще, см. ChatView).
  useEffect(() => { if (store.account) chat.configure(store.account.id, store.account.username) }, [store.account?.id]) // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => {
    const t = setInterval(() => { if (document.visibilityState === 'visible') chat.sync() }, 4000)
    return () => clearInterval(t)
  }, [])
  const mobileUnread = chat.status === 'ready' ? chat.unreadTotal(blockedSet(store.account?.id)) : 0
  const loc = useLocation()
  const nav = useNavigate()
  useEffect(() => { setDrawer(false) }, [loc.pathname])
  useEffect(() => {
    if (!drawer) return
    const k = (e: KeyboardEvent) => { if (e.key === 'Escape') setDrawer(false) }
    window.addEventListener('keydown', k)
    document.body.style.overflow = 'hidden'
    return () => { window.removeEventListener('keydown', k); document.body.style.overflow = '' }
  }, [drawer])

  return (
    <div className="app">
      <aside className="sidebar"><MenuContent /></aside>

      <header className="topbar">
        <button className="icon-btn" aria-label="Меню" aria-expanded={drawer} onClick={() => setDrawer(true)}><Menu size={20} /></button>
        <button onClick={() => nav('/')} aria-label="На главную"><Brand size={20} /></button>
        <div className="spacer" />
        <button className="icon-btn" aria-label="Сообщения" onClick={() => nav('/chats')}><MessagesSquare size={18} />{mobileUnread > 0 && <span className="pill" style={{ position: 'absolute', top: -4, right: -4, height: 18, minWidth: 18, padding: '0 5px', background: 'var(--accent)', color: 'var(--bg)', fontSize: 10, fontWeight: 800, justifyContent: 'center' }}>{mobileUnread}</span>}</button>
        <button className="icon-btn" aria-label="Новый кейс" onClick={() => nav('/new')} style={{ background: 'var(--accent)', color: 'var(--bg)', borderColor: 'transparent' }}><Plus size={20} strokeWidth={2.6} /></button>
      </header>

      <AnimatePresence>
        {drawer && <>
          <motion.div className="drawer-backdrop" initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }} onClick={() => setDrawer(false)} />
          <motion.aside className="drawer" role="dialog" aria-modal="true" aria-label="Меню"
            initial={{ x: '-100%' }} animate={{ x: 0 }} exit={{ x: '-100%' }} transition={{ type: 'spring', stiffness: 380, damping: 38 }}>
            <button className="icon-btn" aria-label="Закрыть меню" onClick={() => setDrawer(false)} style={{ position: 'absolute', top: 16, right: 16, zIndex: 2 }}><X size={18} /></button>
            <MenuContent onNavigate={() => setDrawer(false)} />
          </motion.aside>
        </>}
      </AnimatePresence>

      <main className="main">{children}</main>
    </div>
  )
}
