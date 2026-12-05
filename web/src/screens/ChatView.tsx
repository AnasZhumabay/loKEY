import { useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { motion, AnimatePresence } from 'framer-motion'
import {
  ChevronLeft, BadgeCheck, Lock, Timer, MoreHorizontal, Palette, ShieldCheck, Eraser, Hand, UserMinus, Plus, Smile, Keyboard, ArrowUp, Check,
  Reply, Copy, Pencil, Info, Trash2, X, Ban, FileText, Download, ShieldAlert, Clock, CircleAlert, Delete, Send, Undo2, Hourglass, Paperclip,
} from 'lucide-react'
import { useStore, fmtBytes, downloadBytes } from '../lib/store'
import { chat, blockedSet, setBlocked, ChatMessage, DISAPPEAR_PRESETS, ttlTitle, ChatError } from '../lib/chat'
import { vault, VaultFile } from '../lib/vault'
import {
  ChatGate, ChatAvatar, CHAT_THEMES, themeBy, themeVars, useDark, StickerView, stickerBy, STICKERS, QUICK_EMOJI, EMOJI_CATEGORIES, isBigEmoji, CipherReveal, useChatVersion,
} from '../ui/chatKit'
import { Sheet, SheetHeader, Confirm, Spinner, KindIcon, kindTint } from '../ui/kit'
import { LockToggle } from '../ui/delight'
import { List } from './ChatList'

export default function ChatView() {
  const { id = '' } = useParams()
  return (
    <ChatGate>
      <div className="chat-split has-conv">
        <List activeId={id} />
        <Conversation />
      </div>
    </ChatGate>
  )
}

const sameDay = (a: number, b: number) => new Date(a).toDateString() === new Date(b).toDateString()
function dayTitle(at: number) {
  const d = new Date(at), t = new Date(), y = new Date(); y.setDate(t.getDate() - 1)
  return sameDay(at, +t) ? 'Сегодня' : sameDay(at, +y) ? 'Вчера' : d.toLocaleDateString('ru-RU', { day: 'numeric', month: 'long' })
}
const hm = (at: number) => new Date(at).toLocaleTimeString('ru-RU', { hour: '2-digit', minute: '2-digit' })
function preview(m: ChatMessage) { return m.deleted ? 'Сообщение удалено' : m.sticker ? 'Стикер' : m.attachment ? '📎 ' + m.attachment.name : m.text }
const canForward = (m: ChatMessage) => !m.noForward && !m.deleted && !m.system
export function countdownText(sec: number) {
  const t = Math.max(0, Math.ceil(sec))
  if (t < 60) return `${t} с`
  if (t < 3600) return `${Math.floor(t / 60)} мин ${t % 60} с`
  if (t < 86400) return `${Math.floor(t / 3600)} ч ${Math.floor((t % 3600) / 60)} мин`
  return `${Math.floor(t / 86400)} дн ${Math.floor((t % 86400) / 3600)} ч`
}

function Conversation() {
  useChatVersion()
  const { id = '' } = useParams()
  const store = useStore()
  const nav = useNavigate()
  const dark = useDark()
  const contact = chat.contact(id)
  const messages = chat.messages(id)
  const blocked = blockedSet(store.account?.id).has(id)
  const theme = themeBy(contact?.theme)
  const [draft, setDraft] = useState('')
  const [panel, setPanel] = useState<null | 'emoji' | 'stickers'>(null)
  const [menuOpen, setMenuOpen] = useState(false)
  const [menuMsg, setMenuMsg] = useState<ChatMessage | null>(null)
  const [editing, setEditing] = useState<ChatMessage | null>(null)
  const [replying, setReplying] = useState<ChatMessage | null>(null)
  const [info, setInfo] = useState<ChatMessage | null>(null)
  const [del, setDel] = useState<ChatMessage | null>(null)
  const [sheet, setSheet] = useState<null | 'attach' | 'theme' | 'clear' | 'remove' | 'block' | 'ttl'>(null)
  const [msgTTL, setMsgTTL] = useState<{ set: boolean; v?: number }>({ set: false })
  const [sending, setSending] = useState(false)
  const [highlight, setHighlight] = useState<string | null>(null)
  const listRef = useRef<HTMLDivElement>(null)
  const inputRef = useRef<HTMLTextAreaElement>(null)
  const [, tick] = useState(0)

  useEffect(() => { if (!contact) nav('/chats', { replace: true }) }, [contact]) // eslint-disable-line react-hooks/exhaustive-deps
  // Опрос почтового ящика, пока открыта переписка.
  useEffect(() => {
    let alive = true
    const loop = async () => { while (alive) { await chat.sync(); chat.markRead(id); tick((x) => x + 1); await new Promise((r) => setTimeout(r, 1000)) } }
    loop()
    return () => { alive = false }
  }, [id])
  // Таймер входящего исчезающего стартует при первом показе.
  useEffect(() => {
    const ids = messages.filter((m) => !m.fromMe && m.ttl && m.expiresAt == null).map((m) => m.id)
    if (ids.length) chat.messageShown(ids, id)
  }, [messages.length]) // eslint-disable-line react-hooks/exhaustive-deps
  useLayoutEffect(() => { listRef.current?.scrollTo({ top: listRef.current.scrollHeight, behavior: 'smooth' }) }, [messages.length, panel])
  const fitInput = () => { const t = inputRef.current; if (t) { t.style.height = 'auto'; t.style.height = Math.min(t.scrollHeight, 132) + 'px' } }
  useEffect(fitInput, [draft])
  // Высота зависит от шрифта и ширины: пересчитываем после загрузки шрифта и при изменении окна.
  useEffect(() => {
    document.fonts?.ready.then(fitInput)
    addEventListener('resize', fitInput)
    return () => removeEventListener('resize', fitInput)
  }, []) // eslint-disable-line react-hooks/exhaustive-deps

  const effectiveTTL = msgTTL.set ? msgTTL.v : contact?.disappearAfter
  const canSend = !!draft.trim() && !sending

  async function send(o: { text?: string; sticker?: string }) {
    const t = (o.text ?? '').trim()
    if ((!t && !o.sticker) || sending) return
    const opts = msgTTL.set ? { overrideTTL: true, ttl: msgTTL.v ?? null } : {}
    setMsgTTL({ set: false })
    const reply = replying?.id
    if (!o.sticker) setDraft('')
    setReplying(null); setSending(true)
    try { await chat.send({ text: t, sticker: o.sticker, replyTo: reply, ...opts }, id) } catch (e) { store.toast(e instanceof ChatError ? e.message : 'Не удалось отправить', 'error') }
    finally { setSending(false) }
  }
  async function submit() {
    const t = draft.trim(); if (!t) return
    if (editing) {
      const e = editing; setEditing(null); setDraft('')
      try { await chat.edit(e.id, t, id) } catch (er) { store.toast(er instanceof ChatError ? er.message : 'Не удалось изменить', 'error') }
    } else send({ text: t })
  }
  async function toggleReaction(m: ChatMessage, emoji: string) {
    const mine = m.reactions.find((r) => r.fromMe)?.emoji
    setMenuMsg(null)
    try { await chat.react(m.id, mine === emoji ? null : emoji, id) } catch (e) { store.toast(e instanceof ChatError ? e.message : 'Не удалось', 'error') }
  }
  const canEdit = (m: ChatMessage) => m.fromMe && !m.deleted && !m.sticker && !m.attachment && Date.now() - m.at <= 15 * 60_000
  function scrollToMsg(mid: string) {
    document.getElementById('m-' + mid)?.scrollIntoView({ behavior: 'smooth', block: 'center' })
    setHighlight(mid); setTimeout(() => setHighlight(null), 1200)
  }
  function block(on: boolean) {
    if (!store.account) return
    setBlocked(store.account.id, id, on)
    if (on) setPanel(null)
    store.toast(on ? `${contact?.name} заблокирован(а)` : `${contact?.name} разблокирован(а)`)
  }

  if (!contact) return null
  const vars = themeVars(theme, dark)

  return (
    <div className="chat-screen" style={vars}>
      <div className="chat-wall" />
      {/* Шапка */}
      <header className="chat-top">
        <button className="icon-btn" aria-label="Назад" onClick={() => nav('/chats')}><ChevronLeft size={22} /></button>
        <ChatAvatar name={contact.name} size={40} />
        <div style={{ minWidth: 0, flex: 1 }}>
          <div className="row" style={{ gap: 5 }}><b className="ellipsis" style={{ fontSize: 16 }}>{contact.name}</b>{contact.verified && <BadgeCheck size={14} fill="var(--ct-accent)" color="var(--bg)" />}</div>
          <div className="row" style={{ gap: 4, fontSize: 11, fontWeight: 600, color: 'var(--ct-accent)' }}>
            {contact.disappearAfter ? <><Timer size={11} />Сообщения исчезают</> : <><Lock size={11} />Защищённый чат</>}
          </div>
        </div>
        <div style={{ position: 'relative' }}>
          <button className="icon-btn" aria-label="Меню чата" aria-expanded={menuOpen} onClick={() => setMenuOpen(!menuOpen)}><MoreHorizontal size={20} /></button>
          <AnimatePresence>
            {menuOpen && <>
              <div style={{ position: 'fixed', inset: 0, zIndex: 50 }} onClick={() => setMenuOpen(false)} />
              <motion.div className="menu" style={{ position: 'absolute', right: 0, top: 52, zIndex: 51, minWidth: 250 }} initial={{ opacity: 0, scale: 0.94, y: -6 }} animate={{ opacity: 1, scale: 1, y: 0 }} exit={{ opacity: 0 }}>
                <button onClick={() => { setMenuOpen(false); setSheet('theme') }}><Palette size={17} />Тема чата</button>
                <button onClick={() => { setMenuOpen(false); nav(`/chat/${id}/safety`) }}><ShieldCheck size={17} />Код безопасности</button>
                <button onClick={() => { setMenuOpen(false); setSheet('ttl') }}><Timer size={17} />Исчезающие сообщения<span className="spacer" /><span className="muted" style={{ fontSize: 13 }}>{ttlTitle(contact.disappearAfter)}</span></button>
                <button onClick={() => { setMenuOpen(false); setSheet('clear') }}><Eraser size={17} />Очистить историю</button>
                {blocked ? <button onClick={() => { setMenuOpen(false); block(false) }}><Hand size={17} />Разблокировать</button>
                  : <button className="danger" onClick={() => { setMenuOpen(false); setSheet('block') }}><Hand size={17} />Заблокировать</button>}
                <button className="danger" onClick={() => { setMenuOpen(false); setSheet('remove') }}><UserMinus size={17} />Удалить контакт</button>
              </motion.div>
            </>}
          </AnimatePresence>
        </div>
      </header>

      {/* Лента */}
      <div className="chat-list" ref={listRef}>
        <div className="chat-inner">
          <div className="stack" style={{ alignItems: 'center', gap: 8, marginBottom: 10 }}>
            <div className="row" style={{ gap: 8, padding: 12, borderRadius: 16, fontSize: 12, fontWeight: 600, color: 'var(--ct-accent)', background: 'color-mix(in srgb, var(--ct-accent) 9%, transparent)', maxWidth: 520 }}>
              <Lock size={12} style={{ flex: 'none' }} />Сообщения защищены сквозным шифрованием. Прочитать их можете только вы и собеседник.
            </div>
            {!contact.verified && (
              <button className="row press" onClick={() => nav(`/chat/${id}/safety`)} style={{ gap: 6, height: 34, padding: '0 12px', borderRadius: 999, fontSize: 12, fontWeight: 700, color: 'var(--warn)', background: 'color-mix(in srgb, var(--warn) 10%, transparent)' }}>
                <ShieldAlert size={14} />Контакт не проверен. Сверьте код безопасности
              </button>
            )}
          </div>
          <AnimatePresence initial={false}>
            {messages.map((m, i) => {
              const prev = messages[i - 1], next = messages[i + 1]
              const showDay = !prev || !sameDay(prev.at, m.at)
              const first = !prev || prev.fromMe !== m.fromMe || !sameDay(prev.at, m.at) || m.at - prev.at > 300_000 || !!prev.system
              const last = !next || next.fromMe !== m.fromMe || next.at - m.at > 300_000 || !!next.system
              return (
                <motion.div key={m.id} layout="position" id={'m-' + m.id}
                  initial={{ opacity: 0, x: m.fromMe ? 30 : -30, scale: 0.92 }} animate={{ opacity: 1, x: 0, scale: 1 }}
                  exit={{ opacity: 0, x: 30, y: -18, filter: 'blur(3px)', scale: 0.96, transition: { duration: 0.45 } }}
                  transition={{ type: 'spring', stiffness: 420, damping: 32 }}>
                  {showDay && <div className="chat-day"><span>{dayTitle(m.at)}</span></div>}
                  {m.system ? (
                    <div className="chat-day"><span style={{ color: 'var(--ct-accent)', background: 'color-mix(in srgb, var(--ct-accent) 10%, transparent)' }}><Timer size={11} style={{ verticalAlign: -1, marginRight: 4 }} />{m.text}</span></div>
                  ) : (
                    <MessageRow m={m} first={first} last={last} highlighted={highlight === m.id} topGap={first && !!prev}
                      onMenu={() => !m.deleted && setMenuMsg(m)} onDouble={() => !m.deleted && toggleReaction(m, '❤️')}
                      onReply={() => { setReplying(m); setEditing(null); inputRef.current?.focus() }} onReplyTap={scrollToMsg} />
                  )}
                </motion.div>
              )
            })}
          </AnimatePresence>
        </div>
      </div>

      {/* Ввод */}
      {blocked ? (
        <div className="chat-input stack" style={{ alignItems: 'center', gap: 8, padding: '14px 20px' }}>
          <span className="sub" style={{ fontSize: 14 }}>Вы заблокировали {contact.name}</span>
          <button className="btn-link" style={{ color: 'var(--ct-accent)' }} onClick={() => block(false)}>Разблокировать</button>
        </div>
      ) : (
        <div className="chat-input">
          <div className="chat-inner">
            <AnimatePresence>
              {(editing || replying) && (
                <motion.div className="row" initial={{ opacity: 0, y: 10 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0, y: 10 }} style={{ gap: 10, padding: '8px 4px 0' }}>
                  <span style={{ width: 3, height: 34, borderRadius: 2, background: 'var(--ct-accent)' }} />
                  {editing ? <Pencil size={16} color="var(--ct-accent)" /> : <Reply size={16} color="var(--ct-accent)" />}
                  <span style={{ flex: 1, minWidth: 0 }}>
                    <div style={{ fontSize: 12, fontWeight: 800, color: 'var(--ct-accent)' }}>{editing ? 'Изменение сообщения' : replying!.fromMe ? 'Ответ себе' : `Ответ ${contact.name}`}</div>
                    <div className="muted ellipsis" style={{ fontSize: 13, fontWeight: 500 }}>{editing ? editing.text : preview(replying!)}</div>
                  </span>
                  <button aria-label="Отменить" onClick={() => { if (editing) setDraft(''); setEditing(null); setReplying(null) }} style={{ color: 'var(--muted)', width: 40, height: 40, display: 'grid', placeItems: 'center' }}><X size={18} /></button>
                </motion.div>
              )}
            </AnimatePresence>
            {!editing && (draft || msgTTL.set || effectiveTTL != null) && (
              <TTLChip value={effectiveTTL} onPick={(v) => setMsgTTL(v === 'chat' ? { set: false } : { set: true, v: v ?? undefined })} />
            )}
            <div className="row" style={{ alignItems: 'flex-end', gap: 10, padding: '8px 0 10px' }}>
              <button className="chat-round mine" aria-label="Прикрепить файл из кейса" onClick={() => { setPanel(null); setSheet('attach') }}><Plus size={20} strokeWidth={2.6} /></button>
              <div className="chat-field">
                <textarea ref={inputRef} rows={1} placeholder="Сообщение" value={draft} aria-label="Сообщение" onChange={(e) => setDraft(e.target.value)} onFocus={() => setPanel(null)}
                  onKeyDown={(e) => { if (e.key === 'Enter' && !e.shiftKey && !e.nativeEvent.isComposing) { e.preventDefault(); submit() } if (e.key === 'Escape') { setEditing(null); setReplying(null) } }} />
                <button aria-label="Эмодзи и стикеры" onClick={() => { if (panel) { setPanel(null); inputRef.current?.focus() } else setPanel('emoji') }}
                  style={{ width: 42, height: 42, display: 'grid', placeItems: 'center', color: panel ? 'var(--ct-accent)' : 'var(--muted)' }}>{panel ? <Keyboard size={20} /> : <Smile size={20} />}</button>
              </div>
              <motion.button whileTap={{ scale: 0.86 }} className={`chat-round${canSend || editing ? ' mine' : ''}`} aria-label={canSend ? 'Отправить' : 'Отправить сердце'}
                onClick={() => (canSend || editing ? submit() : send({ sticker: 'heart' }))} style={{ width: 44, height: 44, background: canSend || editing ? undefined : 'transparent' }}>
                <AnimatePresence mode="wait" initial={false}>
                  <motion.span key={editing ? 'e' : canSend ? 's' : 'h'} initial={{ scale: 0.4, opacity: 0 }} animate={{ scale: 1, opacity: 1 }} exit={{ scale: 0.4, opacity: 0 }} style={{ display: 'grid', fontSize: 24 }}>
                    {editing ? <Check size={20} strokeWidth={3} /> : canSend ? <ArrowUp size={20} strokeWidth={3} /> : '❤️'}
                  </motion.span>
                </AnimatePresence>
              </motion.button>
            </div>
          </div>
          <AnimatePresence>
            {panel && (
              <motion.div initial={{ height: 0, opacity: 0 }} animate={{ height: 300, opacity: 1 }} exit={{ height: 0, opacity: 0 }} style={{ overflow: 'hidden' }}>
                <EmojiPanel mode={panel} onMode={setPanel} onEmoji={(e) => setDraft((d) => d + e)} onBackspace={() => setDraft((d) => [...d].slice(0, -1).join(''))}
                  onSticker={(s) => send({ sticker: s })} />
              </motion.div>
            )}
          </AnimatePresence>
        </div>
      )}

      {/* Меню сообщения */}
      <AnimatePresence>
        {menuMsg && (
          <MessageMenu m={menuMsg} canEdit={canEdit(menuMsg)} onClose={() => setMenuMsg(null)} onReact={(e) => toggleReaction(menuMsg, e)}
            onReply={() => { setReplying(menuMsg); setEditing(null); setMenuMsg(null); inputRef.current?.focus() }}
            onCopy={async () => { await navigator.clipboard.writeText(menuMsg.text); store.toast('Скопировано'); setMenuMsg(null) }}
            onEdit={() => { setEditing(menuMsg); setReplying(null); setDraft(menuMsg.text); setPanel(null); setMenuMsg(null); setTimeout(() => inputRef.current?.focus(), 50) }}
            onInfo={() => { setInfo(menuMsg); setMenuMsg(null) }} onDelete={() => { setDel(menuMsg); setMenuMsg(null) }} />
        )}
      </AnimatePresence>

      <AttachSheet open={sheet === 'attach'} onClose={() => setSheet(null)} defaultTTL={contact.disappearAfter}
        onSend={async (att, o) => { const reply = replying?.id; await chat.send({ text: '', attachment: att, replyTo: reply, ...o }, id); setReplying(null) }} />
      <ThemeSheet open={sheet === 'theme'} onClose={() => setSheet(null)} current={theme.id} onPick={(t) => chat.setTheme(t, id)} />
      <InfoSheet m={info} onClose={() => setInfo(null)} contactName={contact.name} />
      <Sheet open={sheet === 'ttl'} onClose={() => setSheet(null)} label="Исчезающие сообщения">
        <SheetHeader title="Исчезающие сообщения" onClose={() => setSheet(null)} subtitle="Таймер для новых сообщений в этом чате. Собеседник увидит изменение." />
        <div className="stack" style={{ gap: 8 }}>
          {DISAPPEAR_PRESETS.map((p) => (
            <button key={p.title} className={`chip${contact.disappearAfter === p.seconds ? ' on' : ''}`} style={{ height: 48, justifyContent: 'center' }}
              onClick={() => { chat.setDisappear(p.seconds ?? null, id); setSheet(null) }}>{p.title}</button>
          ))}
        </div>
      </Sheet>
      <Sheet open={!!del} onClose={() => setDel(null)} label="Удалить сообщение">
        <SheetHeader title="Удалить сообщение?" onClose={() => setDel(null)} subtitle={del?.fromMe ? '«Удалить у всех» заменит сообщение у собеседника пометкой об удалении.' : 'Сообщение исчезнет только в этом браузере.'} />
        <div className="stack" style={{ gap: 10 }}>
          <button className="btn-primary danger" onClick={async () => { const m = del!; setDel(null); await chat.delete(m.id, false, id) }}>Удалить у меня</button>
          {del?.fromMe && <button className="btn-primary danger" onClick={async () => { const m = del!; setDel(null); try { await chat.delete(m.id, true, id) } catch (e) { store.toast(e instanceof ChatError ? e.message : 'Не удалось удалить', 'error') } }}>Удалить у всех</button>}
          <button className="btn-secondary" onClick={() => setDel(null)}>Отмена</button>
        </div>
      </Sheet>
      <Confirm open={sheet === 'clear'} onClose={() => setSheet(null)} danger title="Очистить историю?" message="Сообщения удалятся только в этом браузере." action="Очистить у меня" onConfirm={() => chat.clearHistory(id)} />
      <Confirm open={sheet === 'remove'} onClose={() => setSheet(null)} danger title="Удалить контакт?" message="Переписка и ключи этого чата будут стёрты из браузера." action="Удалить"
        onConfirm={async () => { await chat.removeContact(id); nav('/chats', { replace: true }) }} />
      <Confirm open={sheet === 'block'} onClose={() => setSheet(null)} danger title={`Заблокировать ${contact.name}?`} action="Заблокировать" onConfirm={() => block(true)}
        message="Чат исчезнет из списка, писать в него будет нельзя. Контакт не узнает о блокировке. Разблокировать можно в меню этого чата." />
    </div>
  )
}

// MARK: Строка сообщения
function MessageRow({ m, first, last, highlighted, topGap, onMenu, onDouble, onReply, onReplyTap }: {
  m: ChatMessage; first: boolean; last: boolean; highlighted: boolean; topGap: boolean; onMenu: () => void; onDouble: () => void; onReply: () => void; onReplyTap: (id: string) => void
}) {
  const press = useRef<ReturnType<typeof setTimeout> | null>(null)
  const startX = useRef<number | null>(null)
  const [dx, setDx] = useState(0)
  return (
    <div className={`msg-row${m.fromMe ? ' me' : ''}`} style={{ paddingTop: topGap ? 8 : 0 }}
      onDoubleClick={onDouble} onContextMenu={(e) => { e.preventDefault(); onMenu() }}
      onPointerDown={(e) => { if (e.pointerType === 'touch') { press.current = setTimeout(onMenu, 380); startX.current = e.clientX } }}
      onPointerMove={(e) => {
        if (startX.current == null) return
        const d = e.clientX - startX.current
        if (Math.abs(d) > 8 && press.current) { clearTimeout(press.current); press.current = null }
        const v = m.fromMe ? Math.min(0, d) : Math.max(0, d)
        setDx(Math.max(-70, Math.min(70, v * 0.6)))
      }}
      onPointerUp={() => { if (press.current) clearTimeout(press.current); press.current = null; if (Math.abs(dx) > 42 && !m.deleted) onReply(); setDx(0); startX.current = null }}
      onPointerCancel={() => { if (press.current) clearTimeout(press.current); setDx(0); startX.current = null }}>
      <div className="msg-col" style={{ transform: `translateX(${dx}px)`, transition: dx ? 'none' : 'transform .3s var(--spring)' }}>
        <div style={{ position: 'relative' }}>
          <Bubble m={m} first={first} last={last} onReplyTap={onReplyTap} highlighted={highlighted} />
          {(m.ttl != null || m.expiresAt != null) && !m.deleted && <span className="msg-ring" style={m.fromMe ? { left: -8 } : { right: -8 }}><Ring m={m} /></span>}
          <AnimatePresence>
            {m.reactions.length > 0 && (
              <motion.span key={m.reactions.map((r) => r.emoji).join()} className="msg-reacts" style={m.fromMe ? { left: -8 } : { right: -8 }}
                initial={{ scale: 0 }} animate={{ scale: [0, 1.7, 0.9, 1] }} exit={{ scale: 0 }} transition={{ duration: 0.52 }}>
                {m.reactions.map((r, i) => <span key={i}>{r.emoji}</span>)}
                <motion.i className="msg-reacts-ring" initial={{ scale: 0.5, opacity: 0.9 }} animate={{ scale: 2.4, opacity: 0 }} transition={{ duration: 0.5 }} />
              </motion.span>
            )}
          </AnimatePresence>
        </div>
        {last && (
          <div className="msg-meta">
            {m.edited && <span>изменено</span>}
            {(m.ttl != null || m.expiresAt != null) && <Timer size={10} />}
            {m.noForward && <Lock size={10} aria-label="Пересылка запрещена" />}
            <span className="mono">{hm(m.at)}</span>
            {m.fromMe && (m.state === 'sending' ? <Clock size={10} /> : m.state === 'sent' ? <Check size={11} strokeWidth={3} /> : <CircleAlert size={11} color="var(--danger)" />)}
          </div>
        )}
      </div>
      {!m.deleted && (
        <div className="msg-hover">
          <button aria-label="Ответить" onClick={onReply}><Reply size={15} /></button>
          <button aria-label="Меню сообщения" onClick={onMenu}><MoreHorizontal size={15} /></button>
        </div>
      )}
      <span className="msg-swipe" style={{ opacity: Math.min(1, Math.abs(dx) / 40) }}><Reply size={18} /></span>
    </div>
  )
}

function Ring({ m }: { m: ChatMessage }) {
  const [, t] = useState(0)
  useEffect(() => { const i = setInterval(() => t((x) => x + 1), 1000); return () => clearInterval(i) }, [])
  const left = m.expiresAt != null ? Math.max(0, (m.expiresAt - Date.now()) / 1000) : null
  const f = left == null ? 1 : m.ttl ? Math.min(1, left / m.ttl) : 0
  return (
    <svg width="14" height="14" viewBox="0 0 14 14" style={{ transform: 'rotate(-90deg)', display: 'block' }} aria-label={left == null ? 'Исчезнет после показа' : `Исчезнет через ${countdownText(left)}`}>
      <circle cx="7" cy="7" r="6" fill="none" stroke="var(--ct-accent)" strokeOpacity=".25" strokeWidth="2" />
      <circle cx="7" cy="7" r="6" fill="none" stroke="var(--ct-accent)" strokeWidth="2" strokeLinecap="round" strokeDasharray={`${37.7 * f} 37.7`} style={{ transition: 'stroke-dasharray 1s linear' }} />
    </svg>
  )
}

function Bubble({ m, first = true, last = true, onReplyTap, highlighted }: { m: ChatMessage; first?: boolean; last?: boolean; onReplyTap?: (id: string) => void; highlighted?: boolean }) {
  const radius = m.fromMe ? `22px ${first ? 22 : 6}px 6px 22px` : `${first ? 22 : 6}px 22px 22px 6px`
  void last
  const quote = m.reply && (
    <button className="msg-quote" onClick={(e) => { e.stopPropagation(); onReplyTap?.(m.reply!.id) }} style={{ background: m.fromMe && !m.sticker ? 'rgba(0,0,0,.14)' : 'rgba(var(--ink), .06)', color: m.fromMe && !m.sticker ? 'var(--ct-on)' : 'var(--text2)' }}>
      <span style={{ width: 3, alignSelf: 'stretch', borderRadius: 2, background: m.fromMe && !m.sticker ? 'var(--ct-on)' : 'var(--ct-accent)', opacity: 0.8 }} />
      <span style={{ minWidth: 0 }}><b style={{ fontSize: 11 }}>{m.reply.fromMe ? 'Вы' : 'Собеседник'}</b><span className="ellipsis2" style={{ fontSize: 12, opacity: 0.85 }}>{m.reply.text}</span></span>
    </button>
  )
  if (m.deleted) return <div className="bubble deleted" style={{ borderRadius: radius }}><Ban size={13} />Сообщение удалено</div>
  const st = stickerBy(m.sticker)
  if (st) return <div className="stack" style={{ gap: 4, alignItems: m.fromMe ? 'flex-end' : 'flex-start' }}>{quote}<StickerView s={st} size={128} /></div>
  if (!m.attachment && !m.reply && isBigEmoji(m.text)) return <div style={{ fontSize: 58, lineHeight: 1.1, padding: '2px 0' }}>{m.text}</div>
  const fresh = Date.now() - m.at < 2000
  return (
    <div className={`bubble${m.fromMe ? ' mine' : ''}${highlighted ? ' hl' : ''}`} style={{ borderRadius: radius }}>
      {quote}
      {m.attachment && (
        <div className="row" style={{ gap: 10 }}>
          <FileText size={22} color={m.fromMe ? 'var(--ct-on)' : 'var(--ct-accent)'} />
          <span style={{ minWidth: 0, flex: 1 }}><b className="ellipsis" style={{ fontSize: 14, display: 'block' }}>{m.attachment.name}</b><span style={{ fontSize: 11, opacity: 0.7 }}>{fmtBytes(m.attachment.bytes)}</span></span>
          {m.attachment.data && (m.fromMe || canForward(m)) && (
            <button aria-label="Скачать" onClick={(e) => { e.stopPropagation(); downloadBytes(m.attachment!.data!, m.attachment!.name) }} style={{ width: 34, height: 34, borderRadius: '50%', display: 'grid', placeItems: 'center', background: 'rgba(0,0,0,.12)' }}><Download size={16} /></button>
          )}
        </div>
      )}
      {m.text && <div style={{ fontSize: 15, fontWeight: 500, lineHeight: 1.4 }}><CipherReveal text={m.text} fresh={fresh} /></div>}
      {m.noForward && <div className="row" style={{ gap: 4, fontSize: 10, fontWeight: 700, opacity: 0.75 }}><Lock size={10} />Без пересылки</div>}
    </div>
  )
}

// MARK: Меню сообщения (как в Instagram)
function MessageMenu({ m, canEdit, onClose, onReact, onReply, onCopy, onEdit, onInfo, onDelete }: {
  m: ChatMessage; canEdit: boolean; onClose: () => void; onReact: (e: string) => void; onReply: () => void; onCopy: () => void; onEdit: () => void; onInfo: () => void; onDelete: () => void
}) {
  useEffect(() => { const k = (e: KeyboardEvent) => e.key === 'Escape' && onClose(); addEventListener('keydown', k); return () => removeEventListener('keydown', k) }, [onClose])
  const mine = m.reactions.find((r) => r.fromMe)?.emoji
  const act = (icon: React.ReactNode, t: string, f: () => void, danger = false) => (
    <button className={danger ? 'danger' : ''} onClick={f}><span className="spacer">{t}</span>{icon}</button>
  )
  return (
    <motion.div className="msg-menu-bg" initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }} onClick={onClose} role="dialog" aria-label="Меню сообщения">
      <motion.div className="stack" style={{ gap: 12, alignItems: m.fromMe ? 'flex-end' : 'flex-start', width: 'min(560px, 100%)' }} onClick={(e) => e.stopPropagation()}
        initial={{ scale: 0.9, opacity: 0 }} animate={{ scale: 1, opacity: 1 }} exit={{ scale: 0.92, opacity: 0 }} transition={{ type: 'spring', stiffness: 420, damping: 30 }}>
        <div className="row" style={{ gap: 4, padding: 6, borderRadius: 999, background: 'var(--card)', border: '1px solid var(--border)', boxShadow: '0 6px 28px rgba(0,0,0,.4)' }}>
          {QUICK_EMOJI.map((e, i) => (
            <motion.button key={e} whileHover={{ scale: 1.25 }} whileTap={{ scale: 1.35 }} initial={{ scale: 0.3 }} animate={{ scale: 1 }} transition={{ delay: i * 0.04, type: 'spring', stiffness: 500, damping: 18 }}
              onClick={() => onReact(e)} aria-label={`Реакция ${e}`} style={{ width: 44, height: 44, borderRadius: '50%', fontSize: 28, background: mine === e ? 'color-mix(in srgb, var(--ct-accent) 25%, transparent)' : 'transparent' }}>{e}</motion.button>
          ))}
        </div>
        <div style={{ pointerEvents: 'none', maxWidth: '86%' }}><Bubble m={m} /></div>
        <div className="menu" style={{ width: 240, background: 'var(--card)' }}>
          {act(<Reply size={16} />, 'Ответить', onReply)}
          {m.text && (m.fromMe || canForward(m)) && act(<Copy size={16} />, 'Копировать', onCopy)}
          {canEdit && act(<Pencil size={16} />, 'Изменить', onEdit)}
          {act(<Info size={16} />, 'Сведения', onInfo)}
          {act(<Trash2 size={16} />, 'Удалить', onDelete, true)}
        </div>
      </motion.div>
    </motion.div>
  )
}

// MARK: Таймер следующего сообщения
function TTLChip({ value, onPick }: { value?: number; onPick: (v: number | null | 'chat') => void }) {
  const [open, setOpen] = useState(false)
  return (
    <div style={{ position: 'relative', padding: '6px 0 0' }}>
      <button className="row" onClick={() => setOpen(!open)} aria-label="Таймер исчезновения сообщения"
        style={{ gap: 5, height: 30, padding: '0 12px', borderRadius: 999, fontSize: 12, fontWeight: 700, color: value == null ? 'var(--muted)' : 'var(--ct-accent)', background: value == null ? 'rgba(var(--ink), .07)' : 'color-mix(in srgb, var(--ct-accent) 14%, transparent)' }}>
        <Timer size={12} />Таймер: {ttlTitle(value)}
      </button>
      <AnimatePresence>
        {open && <>
          <div style={{ position: 'fixed', inset: 0, zIndex: 50 }} onClick={() => setOpen(false)} />
          <motion.div className="menu" style={{ position: 'absolute', bottom: 40, left: 0, zIndex: 51 }} initial={{ opacity: 0, y: 6 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0 }}>
            <button onClick={() => { onPick('chat'); setOpen(false) }}><Undo2 size={16} />Как в чате</button>
            {DISAPPEAR_PRESETS.map((p) => <button key={p.title} onClick={() => { onPick(p.seconds ?? null); setOpen(false) }}><Timer size={16} />{p.title}</button>)}
          </motion.div>
        </>}
      </AnimatePresence>
    </div>
  )
}

// MARK: Смайлики и стикеры
function EmojiPanel({ mode, onMode, onEmoji, onBackspace, onSticker }: { mode: 'emoji' | 'stickers'; onMode: (m: 'emoji' | 'stickers') => void; onEmoji: (e: string) => void; onBackspace: () => void; onSticker: (id: string) => void }) {
  const [cat, setCat] = useState(0)
  return (
    <div className="chat-inner" style={{ height: 300, display: 'flex', flexDirection: 'column' }}>
      <div className="row" style={{ gap: 8, paddingTop: 8 }}>
        {(['emoji', 'stickers'] as const).map((m) => (
          <button key={m} onClick={() => onMode(m)} style={{ height: 32, padding: '0 14px', borderRadius: 999, fontSize: 13, fontWeight: 700, color: mode === m ? 'var(--bg)' : 'var(--text2)', background: mode === m ? 'var(--ct-accent)' : 'rgba(var(--ink), .07)' }}>
            {m === 'emoji' ? 'Смайлики' : 'Стикеры'}</button>
        ))}
        <div className="spacer" />
        {mode === 'emoji' && <button aria-label="Стереть" onClick={onBackspace} style={{ width: 44, height: 36, display: 'grid', placeItems: 'center', color: 'var(--text2)' }}><Delete size={20} /></button>}
      </div>
      {mode === 'emoji' ? <>
        <div className="row" style={{ gap: 6, padding: '6px 0' }}>
          {EMOJI_CATEGORIES.map(([name, icon], i) => (
            <button key={name} aria-label={name} title={name} onClick={() => setCat(i)} style={{ width: 40, height: 34, borderRadius: 999, fontSize: 17, background: cat === i ? 'color-mix(in srgb, var(--ct-accent) 14%, transparent)' : 'transparent', filter: cat === i ? 'none' : 'grayscale(.6)' }}>{icon}</button>
          ))}
        </div>
        <div style={{ overflowY: 'auto', flex: 1, display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(44px, 1fr))', alignContent: 'start', paddingBottom: 12 }}>
          {EMOJI_CATEGORIES[cat][2].map((e, i) => <motion.button key={i} whileHover={{ scale: 1.3 }} whileTap={{ scale: 1.3 }} onClick={() => onEmoji(e)} style={{ fontSize: 30, height: 46 }}>{e}</motion.button>)}
        </div>
      </> : (
        <div style={{ overflowY: 'auto', flex: 1, display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(110px, 1fr))', gap: 12, padding: '12px 0', justifyItems: 'center' }}>
          {STICKERS.map((s) => <motion.button key={s.id} whileTap={{ scale: 0.92 }} whileHover={{ scale: 1.04 }} onClick={() => onSticker(s.id)} aria-label={'Стикер ' + s.caption}><StickerView s={s} size={104} animated={false} /></motion.button>)}
        </div>
      )}
    </div>
  )
}

// MARK: Файл из кейса
function AttachSheet({ open, onClose, defaultTTL, onSend }: { open: boolean; onClose: () => void; defaultTTL?: number; onSend: (att: { name: string; bytes: number; data: Uint8Array }, o: { overrideTTL?: boolean; ttl?: number | null; noForward?: boolean }) => Promise<void> }) {
  const store = useStore()
  const opened = store.cases.filter((c) => c.isUnlocked)
  const [sel, setSel] = useState<string | null>(null)
  const [files, setFiles] = useState<VaultFile[] | null>(null)
  const [phase, setPhase] = useState<{ k: 'idle' | 'dec' | 'send' | 'fail' | 'done'; name?: string; msg?: string }>({ k: 'idle' })
  const [ttl, setTTL] = useState<{ set: boolean; v?: number }>({ set: false })
  const [nf, setNf] = useState(false)
  const busy = phase.k === 'dec' || phase.k === 'send'
  useEffect(() => { if (open) { setPhase({ k: 'idle' }); setSel((s) => s ?? opened[0]?.id ?? null) } }, [open]) // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => { if (open && sel) { setFiles(null); vault.listFiles(sel).then(setFiles).catch(() => setFiles([])) } }, [open, sel])
  async function pick(f: VaultFile) {
    setPhase({ k: 'dec', name: f.name })
    try {
      const { data } = await vault.openFile(f.id)
      setPhase({ k: 'send', name: f.name })
      await onSend({ name: f.name, bytes: data.length, data }, ttl.set ? { overrideTTL: true, ttl: ttl.v ?? null, noForward: nf } : { noForward: nf })
      setPhase({ k: 'done' })
      setTimeout(onClose, 650)
    } catch (e) { setPhase({ k: 'fail', msg: e instanceof Error && e.message ? e.message : 'Не удалось отправить файл' }) }
  }
  return (
    <Sheet open={open} onClose={() => !busy && onClose()} label="Из кейса">
      <SheetHeader title="Из кейса" onClose={() => !busy && onClose()} />
      {!opened.length ? <p className="sub" style={{ textAlign: 'center', padding: 24 }}>Нет открытых кейсов. Откройте кейс, чтобы отправить файл из него.</p> : <div className="stack" style={{ gap: 14 }}>
        <div className="card r20 stack" style={{ padding: 14, gap: 10, background: 'var(--raised)' }}>
          <span className="muted" style={{ fontSize: 12, fontWeight: 500 }}>Максимум 5 МБ. Файл остаётся в кейсе, копия уходит собеседнику в зашифрованном виде.</span>
          <div className="row"><Timer size={16} /><b className="spacer" style={{ fontSize: 14 }}>Самоуничтожение</b>
            <select value={ttl.set ? String(ttl.v ?? 'off') : 'chat'} onChange={(e) => setTTL(e.target.value === 'chat' ? { set: false } : { set: true, v: e.target.value === 'off' ? undefined : Number(e.target.value) })}
              style={{ background: 'transparent', color: 'var(--accent)', fontWeight: 700, border: 0, fontSize: 13 }} aria-label="Таймер самоуничтожения">
              <option value="chat">{defaultTTL == null ? 'Как в чате' : `Как в чате (${ttlTitle(defaultTTL)})`}</option>
              {DISAPPEAR_PRESETS.map((p) => <option key={p.title} value={p.seconds ?? 'off'}>{p.title}</option>)}
            </select>
          </div>
          <div className="row" style={{ alignItems: 'flex-start' }}>
            <span className="spacer"><b className="row" style={{ gap: 6, fontSize: 14 }}><Lock size={14} />Запретить пересылку</b>
              <span className="muted" style={{ fontSize: 11, fontWeight: 500 }}>Приложение собеседника скроет «Копировать» и сохранение. Это вежливая пометка: она не остановит изменённое приложение или скриншот.</span></span>
            <LockToggle checked={nf} onChange={setNf} label="Запретить пересылку" />
          </div>
        </div>
        <div className="chips">{opened.map((c) => <button key={c.id} disabled={busy} className={`chip${sel === c.id ? ' on' : ''}`} onClick={() => setSel(c.id)}>{c.name}</button>)}</div>
        {(phase.k === 'dec' || phase.k === 'send') && <div className="row card r16" style={{ padding: 12, gap: 10, background: 'color-mix(in srgb, var(--accent) 9%, transparent)' }}><Spinner /><span><b style={{ fontSize: 13 }}>{phase.k === 'dec' ? 'Расшифровка в памяти…' : 'Шифрование и отправка…'}</b><div className="muted ellipsis" style={{ fontSize: 12 }}>{phase.name}</div></span></div>}
        {phase.k === 'fail' && <div className="row" style={{ gap: 8, color: 'var(--danger)', fontWeight: 700, fontSize: 13 }}><CircleAlert size={16} />{phase.msg}</div>}
        {phase.k === 'done' && <motion.div initial={{ scale: 0.8 }} animate={{ scale: 1 }} className="row" style={{ justifyContent: 'center', gap: 8, color: 'var(--accent)', fontWeight: 800 }}><Check size={18} />Отправлено</motion.div>}
        {!files ? <div className="skeleton" style={{ height: 120 }} /> : !files.length ? <p className="muted" style={{ textAlign: 'center' }}>В этом кейсе нет файлов.</p> : (
          <div className="stack" style={{ gap: 6 }}>
            {files.map((f) => {
              const big = f.bytes > 5_000_000
              return (
                <button key={f.id} disabled={busy || big} onClick={() => pick(f)} className="row card r16 press" style={{ padding: 12, gap: 12, opacity: big ? 0.4 : 1, background: 'var(--raised)', textAlign: 'left' }}>
                  <span style={{ width: 36, height: 36, borderRadius: 10, display: 'grid', placeItems: 'center', color: kindTint(f.kind), background: `color-mix(in srgb, ${kindTint(f.kind)} 14%, transparent)` }}><KindIcon kind={f.kind} /></span>
                  <span style={{ minWidth: 0 }}><b className="ellipsis" style={{ display: 'block', fontSize: 15 }}>{f.name}</b><span className="muted" style={{ fontSize: 12 }}>{big ? 'Больше 5 МБ' : fmtBytes(f.bytes)}</span></span>
                </button>
              )
            })}
          </div>
        )}
      </div>}
    </Sheet>
  )
}

// MARK: Тема чата
function ThemeSheet({ open, onClose, current, onPick }: { open: boolean; onClose: () => void; current: string; onPick: (id: string) => void }) {
  const dark = useDark()
  const [sel, setSel] = useState(current)
  useEffect(() => { if (open) setSel(current) }, [open, current])
  const t = themeBy(sel)
  return (
    <Sheet open={open} onClose={onClose} label="Тема чата">
      <SheetHeader title="Тема чата" onClose={onClose} />
      <div style={{ ...themeVars(t, dark), height: 120, borderRadius: 22, padding: 16, display: 'flex', flexDirection: 'column', justifyContent: 'center', gap: 8, border: '1px solid var(--border)', background: 'linear-gradient(var(--bg), var(--ct-wall))', transition: 'all .3s' }}>
        <span style={{ alignSelf: 'flex-start', padding: '9px 14px', borderRadius: 999, background: 'var(--card)', fontSize: 14, fontWeight: 500 }}>Как тебе эта тема?</span>
        <span style={{ alignSelf: 'flex-end', padding: '9px 14px', borderRadius: 999, background: 'linear-gradient(135deg, var(--ct-a), var(--ct-b))', color: 'var(--ct-on)', fontSize: 14, fontWeight: 500 }}>Выглядит отлично ✨</span>
      </div>
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, 1fr)', gap: 14, marginTop: 16 }}>
        {CHAT_THEMES.map((th) => (
          <button key={th.id} onClick={() => { setSel(th.id); onPick(th.id) }} aria-pressed={sel === th.id} style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 6 }}>
            <motion.span whileTap={{ scale: 0.9 }} style={{ ...themeVars(th, dark), width: 52, height: 52, borderRadius: '50%', display: 'grid', placeItems: 'center', background: 'linear-gradient(135deg, var(--ct-a), var(--ct-b))', color: 'var(--ct-on)',
              boxShadow: sel === th.id ? '0 0 0 3px var(--card), 0 0 0 5px var(--text)' : 'none' }}>{sel === th.id && <Check size={18} strokeWidth={3} />}</motion.span>
            <span style={{ fontSize: 11, fontWeight: 600, color: sel === th.id ? 'var(--text)' : 'var(--muted)' }}>{th.name}</span>
          </button>
        ))}
      </div>
      <p className="muted" style={{ textAlign: 'center', fontSize: 12, fontWeight: 500, marginBottom: 0 }}>Тема меняется у вас и у собеседника: выбор передаётся внутри зашифрованного сообщения.</p>
    </Sheet>
  )
}

// MARK: Сведения
function InfoSheet({ m, onClose, contactName }: { m: ChatMessage | null; onClose: () => void; contactName: string }) {
  const [, t] = useState(0)
  useEffect(() => { if (!m?.expiresAt) return; const i = setInterval(() => t((x) => x + 1), 1000); return () => clearInterval(i) }, [m])
  const rows = useMemo(() => {
    if (!m) return []
    const r: [React.ReactNode, string, string][] = [
      [<Send size={16} />, 'Отправитель', m.fromMe ? 'Вы' : contactName],
      [<Clock size={16} />, 'Время', new Date(m.at).toLocaleString('ru-RU')],
      [<Check size={16} />, 'Статус', !m.fromMe ? 'Получено и расшифровано' : m.state === 'sending' ? 'Отправляется' : m.state === 'sent' ? 'Принято сервером' : 'Не отправлено'],
    ]
    if (m.edited) r.push([<Pencil size={16} />, 'Правка', 'Сообщение было изменено'])
    if (m.expiresAt) r.push([<Timer size={16} />, 'Исчезнет', new Date(m.expiresAt).toLocaleString('ru-RU', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })])
    else if (m.ttl) r.push([<Timer size={16} />, 'Исчезнет', m.fromMe ? `Через ${ttlTitle(m.ttl)}` : `Через ${ttlTitle(m.ttl)} после показа`])
    if (m.noForward) r.push([<Lock size={16} />, 'Пересылка', 'Запрещена отправителем (пометка клиента)'])
    if (m.reactions.length) r.push([<Smile size={16} />, 'Реакции', m.reactions.map((x) => (x.fromMe ? 'Вы ' : '') + x.emoji).join('  ')])
    return r
  }, [m, contactName])
  return (
    <Sheet open={!!m} onClose={onClose} label="Сведения">
      <SheetHeader title="Сведения" onClose={onClose} />
      {m && <div className="stack" style={{ gap: 16 }}>
        <div style={{ display: 'flex', justifyContent: m.fromMe ? 'flex-end' : 'flex-start' }}><Bubble m={m} /></div>
        <div className="card r20 rows" style={{ padding: '0 14px' }}>
          {m.expiresAt && <div className="row" style={{ minHeight: 48, gap: 12 }}><Hourglass size={16} /><b className="spacer" style={{ fontSize: 14 }}>Исчезнет через</b><span className="mono" style={{ color: 'var(--ct-accent, var(--accent))', fontWeight: 700, fontSize: 13 }}>{countdownText((m.expiresAt - Date.now()) / 1000)}</span></div>}
          {rows.map(([i, k, v]) => <div key={k} className="row" style={{ minHeight: 48, gap: 12 }}><span style={{ color: 'var(--text2)', display: 'grid' }}>{i}</span><b className="spacer" style={{ fontSize: 14 }}>{k}</b><span className="muted" style={{ fontSize: 13, textAlign: 'right' }}>{v}</span></div>)}
        </div>
        <div className="stack" style={{ gap: 10, padding: 14, borderRadius: 20, background: 'color-mix(in srgb, var(--accent) 6%, transparent)' }}>
          <b className="row" style={{ gap: 6, color: 'var(--accent)', fontSize: 13 }}><ShieldCheck size={15} />Шифрование</b>
          <div className="row" style={{ fontSize: 13 }}><b className="spacer">Алгоритм</b><span className="mono">AES-256-GCM</span></div>
          {m.counter != null && <div className="row" style={{ fontSize: 13 }}><b className="spacer">Ключ сообщения</b><span className="mono">№{m.counter} в цепочке (одноразовый)</span></div>}
          {m.cipherBytes > 0 && <div className="row" style={{ fontSize: 13 }}><b className="spacer">Размер шифртекста</b><span className="mono">{m.cipherBytes} Б</span></div>}
          <span className="muted" style={{ fontSize: 12, fontWeight: 500 }}>Сервер видел только случайные байты. Подтверждений прочтения нет: приложение не сообщает, открыл ли собеседник сообщение.</span>
        </div>
      </div>}
    </Sheet>
  )
}

export { Paperclip }
