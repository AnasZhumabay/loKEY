import { useMemo, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { Search, X, SquarePen, Plus, BadgeCheck, Pin, Send, Lock, MessagesSquare, QrCode, PinOff, ShieldCheck, Trash2, MoreHorizontal } from 'lucide-react'
import { motion, AnimatePresence } from 'framer-motion'
import { useStore } from '../lib/store'
import { chat, blockedSet, ChatThread } from '../lib/chat'
import { ChatGate, ChatAvatar, stickerBy, useChatVersion } from '../ui/chatKit'
import { Appear, Confirm, IconButton } from '../ui/kit'

type Filter = 'all' | 'unread' | 'verified'

export function chatTime(at: number) {
  const d = new Date(at), t = new Date()
  const y = new Date(); y.setDate(t.getDate() - 1)
  if (d.toDateString() === t.toDateString()) return d.toLocaleTimeString('ru-RU', { hour: '2-digit', minute: '2-digit' })
  if (d.toDateString() === y.toDateString()) return 'вчера'
  return d.toLocaleDateString('ru-RU', { day: 'numeric', month: 'short' })
}
export function threadPreview(t: ChatThread) {
  const l = t.last
  if (!l) return 'Нажмите, чтобы написать'
  const body = l.deleted ? 'Сообщение удалено' : l.sticker ? `${stickerBy(l.sticker)?.emoji ?? ''} Стикер` : l.attachment ? '📎 ' + l.attachment.name : l.text
  return (l.fromMe ? 'Вы: ' : '') + body
}

export default function ChatList() {
  return (
    <ChatGate>
      <div className="chat-split">
        <List />
        <EmptyPane />
      </div>
    </ChatGate>
  )
}

/** Правая часть на широком экране, пока чат не выбран. */
function EmptyPane() {
  const nav = useNavigate()
  return (
    <section className="chat-empty-pane" aria-label="Чат не выбран">
      <div className="split-grid" />
      <motion.span className="chat-empty-art" initial={{ scale: 0.85, opacity: 0 }} animate={{ scale: 1, opacity: 1 }} transition={{ type: 'spring', stiffness: 180, damping: 16 }}>
        <span className="split-ring r0" /><span className="split-ring r1" />
        <span className="split-core"><MessagesSquare size={48} strokeWidth={1.6} /></span>
      </motion.span>
      <h2 className="h-lg" style={{ marginTop: 8 }}>Выберите чат</h2>
      <p className="sub" style={{ margin: 0, maxWidth: 380, textAlign: 'center' }}>Откройте переписку слева или добавьте нового собеседника по коду-приглашению.</p>
      <button className="btn-secondary" style={{ width: 'auto', padding: '0 22px', marginTop: 6 }} onClick={() => nav('/chats/new')}><QrCode size={18} />Добавить контакт</button>
      <span className="row muted" style={{ gap: 6, fontSize: 12, fontWeight: 600, marginTop: 'auto' }}><Lock size={12} />Сквозное шифрование · сервер видит только шифртекст</span>
    </section>
  )
}

export function List({ activeId }: { activeId?: string }) {
  useChatVersion()
  const store = useStore()
  const nav = useNavigate()
  const [query, setQuery] = useState('')
  const [filter, setFilter] = useState<Filter>('all')
  const [menu, setMenu] = useState<string | null>(null)
  const [remove, setRemove] = useState<ChatThread | null>(null)
  const blocked = blockedSet(store.account?.id)
  const threads = chat.threads().filter((t) => !blocked.has(t.contact.id))
  const unreadTotal = threads.reduce((s, t) => s + t.unread, 0)
  const filtered = useMemo(() => threads.filter((t) => {
    if (filter === 'unread' && !t.unread) return false
    if (filter === 'verified' && !t.contact.verified) return false
    const q = query.trim().toLowerCase()
    return !q || t.contact.name.toLowerCase().includes(q) || (t.last?.text ?? '').toLowerCase().includes(q)
  }), [threads, filter, query]) // eslint-disable-line react-hooks/exhaustive-deps

  return (
    <div className={`chat-pane-list screen medium stack${activeId ? ' has-active' : ''}`}>
      <div className="glow" />
      <header className="row" style={{ marginTop: 8 }}>
        <h1 className="h-xl" style={{ fontSize: 32 }}>Сообщения</h1>
        <AnimatePresence>{unreadTotal > 0 && <motion.span initial={{ scale: 0 }} animate={{ scale: 1 }} exit={{ scale: 0 }} className="pill" style={{ background: 'var(--accent)', color: 'var(--bg)', fontWeight: 800, fontSize: 13, minWidth: 24, justifyContent: 'center' }}>{unreadTotal}</motion.span>}</AnimatePresence>
        <div className="spacer" />
        <IconButton label="Добавить контакт" onClick={() => nav('/chats/new')}><SquarePen size={18} /></IconButton>
      </header>

      <div className="field search" style={{ background: 'rgba(var(--ink), .07)', border: 0 }}>
        <Search size={18} color="var(--muted)" />
        <input placeholder="Поиск" value={query} onChange={(e) => setQuery(e.target.value)} aria-label="Поиск по чатам" />
        {query && <button aria-label="Очистить" onClick={() => setQuery('')} style={{ color: 'var(--muted)' }}><X size={18} /></button>}
      </div>

      {threads.length > 0 && !query && (
        <div className="chips" style={{ gap: 14 }}>
          <button onClick={() => nav('/chats/new')} style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 6, flex: 'none' }} aria-label="Добавить контакт">
            <span style={{ width: 64, height: 64, borderRadius: '50%', border: '1.5px dashed color-mix(in srgb, var(--accent) 50%, transparent)', display: 'grid', placeItems: 'center', color: 'var(--accent)' }}><Plus size={22} strokeWidth={2.6} /></span>
            <span className="muted" style={{ fontSize: 11, fontWeight: 600 }}>Новый</span>
          </button>
          {threads.map((t) => (
            <button key={t.contact.id} className="press" onClick={() => nav(`/chat/${t.contact.id}`)} style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 6, flex: 'none', width: 70 }}>
              <span style={{ position: 'relative', padding: 3, borderRadius: '50%', background: t.unread ? 'linear-gradient(135deg, var(--accent), var(--purple))' : 'rgba(var(--ink), .1)' }}>
                <span style={{ display: 'block', padding: 2, borderRadius: '50%', background: 'var(--bg)' }}><ChatAvatar name={t.contact.name} size={54} /></span>
                {t.contact.verified && <BadgeCheck size={16} fill="var(--accent)" color="var(--bg)" style={{ position: 'absolute', right: 0, bottom: 0 }} />}
              </span>
              <span className="ellipsis" style={{ fontSize: 11, fontWeight: t.unread ? 700 : 600, color: t.unread ? 'var(--text)' : 'var(--muted)', maxWidth: 70 }}>{t.contact.name}</span>
            </button>
          ))}
        </div>
      )}

      {threads.length > 0 && (
        <div className="chips">
          {([['all', 'Все'], ['unread', 'Непрочитанные'], ['verified', 'Проверенные']] as [Filter, string][]).map(([f, t]) => {
            const n = f === 'unread' ? threads.filter((x) => x.unread).length : 0
            return <button key={f} className={`chip${filter === f ? ' on' : ''}`} onClick={() => setFilter(f)}>{t}{n > 0 && <span className="n">{n}</span>}</button>
          })}
        </div>
      )}

      {!threads.length ? (
        <div className="stack" style={{ alignItems: 'center', textAlign: 'center', paddingTop: 30 }}>
          <span style={{ width: 110, height: 110, borderRadius: '50%', display: 'grid', placeItems: 'center', background: 'color-mix(in srgb, var(--accent) 8%, transparent)', color: 'var(--accent)' }}>
            <motion.span animate={{ y: [0, -6, 0] }} transition={{ duration: 2.8, repeat: Infinity, ease: 'easeInOut' }}><MessagesSquare size={40} /></motion.span>
          </span>
          <h2 className="h-md">Пока нет чатов</h2>
          <p className="sub" style={{ margin: 0, maxWidth: 420, fontSize: 14 }}>Добавьте собеседника: отправьте ему свой код или вставьте его код. Так никто посторонний не окажется в чате.</p>
          <button className="btn-primary" style={{ maxWidth: 320, marginTop: 6 }} onClick={() => nav('/chats/new')}><QrCode size={19} />Добавить контакт</button>
        </div>
      ) : !filtered.length ? (
        <div className="muted" style={{ textAlign: 'center', padding: 30, fontWeight: 500, fontSize: 14 }}>{query ? 'Ничего не найдено' : 'В этой категории пока пусто.'}</div>
      ) : (
        <div>
          {filtered.map((t, i) => {
            const unread = t.unread > 0
            return (
              <Appear key={t.contact.id} i={i} style={{ position: 'relative' }}>
                <div className={`chat-row row${activeId === t.contact.id ? ' on' : ''}`} aria-current={activeId === t.contact.id ? 'true' : undefined} onClick={() => nav(`/chat/${t.contact.id}`)} onContextMenu={(e) => { e.preventDefault(); setMenu(t.contact.id) }} role="button" tabIndex={0}
                  onKeyDown={(e) => e.key === 'Enter' && nav(`/chat/${t.contact.id}`)}>
                  <ChatAvatar name={t.contact.name} size={56} />
                  <span style={{ flex: 1, minWidth: 0 }}>
                    <span className="row" style={{ gap: 5 }}>
                      <span className="ellipsis" style={{ fontSize: 16, fontWeight: unread ? 800 : 700 }}>{t.contact.name}</span>
                      {t.contact.verified && <BadgeCheck size={14} fill="var(--accent)" color="var(--bg)" />}
                      {t.contact.pinned && <Pin size={11} color="var(--muted)" />}
                    </span>
                    <span className="row" style={{ gap: 4, fontSize: 14 }}>
                      <span className="ellipsis" style={{ fontWeight: unread ? 600 : 500, color: unread ? 'var(--text)' : 'var(--muted)' }}>{threadPreview(t)}</span>
                      {t.last && <span className="muted" style={{ fontSize: 13, fontWeight: 500, flex: 'none' }}>· {chatTime(t.last.at)}</span>}
                    </span>
                  </span>
                  {unread ? <span style={{ width: 11, height: 11, borderRadius: '50%', background: 'var(--accent)', boxShadow: '0 0 8px color-mix(in srgb, var(--accent) 60%, transparent)' }} />
                    : t.last?.fromMe ? <Send size={13} color="var(--muted)" /> : null}
                  <button className="icon-btn sm chat-row-more" aria-label="Действия" onClick={(e) => { e.stopPropagation(); setMenu(menu === t.contact.id ? null : t.contact.id) }}><MoreHorizontal size={16} /></button>
                </div>
                <AnimatePresence>
                  {menu === t.contact.id && <>
                    <div style={{ position: 'fixed', inset: 0, zIndex: 50 }} onClick={() => setMenu(null)} />
                    <motion.div className="menu" style={{ position: 'absolute', right: 8, top: 60, zIndex: 51 }} initial={{ opacity: 0, scale: 0.94 }} animate={{ opacity: 1, scale: 1 }} exit={{ opacity: 0 }}>
                      <button onClick={() => { chat.setPinned(!t.contact.pinned, t.contact.id); setMenu(null) }}>{t.contact.pinned ? <PinOff size={17} /> : <Pin size={17} />}{t.contact.pinned ? 'Открепить' : 'Закрепить'}</button>
                      <button onClick={() => nav(`/chat/${t.contact.id}/safety`)}><ShieldCheck size={17} />Код безопасности</button>
                      <button className="danger" onClick={() => { setRemove(t); setMenu(null) }}><Trash2 size={17} />Удалить чат</button>
                    </motion.div>
                  </>}
                </AnimatePresence>
              </Appear>
            )
          })}
        </div>
      )}
      <div className="row muted" style={{ justifyContent: 'center', fontSize: 12, fontWeight: 600, gap: 6, paddingTop: 10 }}><Lock size={12} />Все чаты защищены сквозным шифрованием</div>
      <Confirm open={!!remove} onClose={() => setRemove(null)} danger title="Удалить чат?" action={`Удалить чат с ${remove?.contact.name ?? ''}`}
        message="Переписка и ключи этого чата будут стёрты из браузера." onConfirm={() => remove && chat.removeContact(remove.contact.id)} />
    </div>
  )
}
