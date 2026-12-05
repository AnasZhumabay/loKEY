// Темы, стикеры, эмодзи, аватар и анимации чата — порт Features/Chat/ChatTheme.swift и Delight2 (CipherReveal, ReactionPop).
import { ReactNode, useEffect, useRef, useState, useSyncExternalStore } from 'react'
import { motion } from 'framer-motion'
import { MonitorSmartphone, ShieldAlert, Loader2, LogIn, MessageCircleOff } from 'lucide-react'
import { chat } from '../lib/chat'
import { useStore } from '../lib/store'
import { reduced } from './delight'

export interface ChatTheme { id: string; name: string; mine: [string, string]; wall: { light: string; dark: string }; accent: { light: string; dark: string }; onMine: string }
export const CHAT_THEMES: ChatTheme[] = [
  { id: 'teal', name: 'Бирюза', mine: ['var(--accent)', 'var(--accent-dim)'], wall: { light: '#DDF1EF', dark: '#0E2A2A' }, accent: { light: '#0A7770', dark: '#3EC6BE' }, onMine: 'var(--bg)' },
  { id: 'violet', name: 'Фиалка', mine: ['#9B8CFF', '#5B4BD6'], wall: { light: '#E8E4FB', dark: '#1D1740' }, accent: { light: '#5B4BD6', dark: '#9B8CFF' }, onMine: '#fff' },
  { id: 'sunset', name: 'Закат', mine: ['#FF9A5A', '#F0577A'], wall: { light: '#FBE4E0', dark: '#2E1522' }, accent: { light: '#B8461C', dark: '#FF8A5A' }, onMine: '#fff' },
  { id: 'ocean', name: 'Океан', mine: ['#4DA3FF', '#2F5BFF'], wall: { light: '#E0E9FB', dark: '#0F1F3A' }, accent: { light: '#2A55E0', dark: '#4DA3FF' }, onMine: '#fff' },
  { id: 'mint', name: 'Мята', mine: ['#6FE8B0', '#2BB38A'], wall: { light: '#DDF3E8', dark: '#0E2A22' }, accent: { light: '#157A52', dark: '#6FE8B0' }, onMine: '#0E1115' },
  { id: 'rose', name: 'Роза', mine: ['#FF7EB6', '#D946A8'], wall: { light: '#FAE2EE', dark: '#2C1426' }, accent: { light: '#B52E78', dark: '#FF7EB6' }, onMine: '#fff' },
  { id: 'night', name: 'Ночь', mine: ['var(--night-a)', 'var(--night-b)'], wall: { light: '#E7E9EC', dark: '#171B22' }, accent: { light: '#4A525D', dark: '#A9B0B8' }, onMine: 'var(--bg)' },
]
export const themeBy = (id?: string) => CHAT_THEMES.find((t) => t.id === id) ?? CHAT_THEMES[0]
export function useDark() {
  const { theme } = useStore()
  return theme === 'system' ? !matchMedia('(prefers-color-scheme: light)').matches : theme === 'dark'
}
export function themeVars(t: ChatTheme, dark: boolean): React.CSSProperties {
  return {
    '--ct-a': t.mine[0], '--ct-b': t.mine[1], '--ct-on': t.onMine, '--ct-accent': dark ? t.accent.dark : t.accent.light,
    '--ct-wall': dark ? t.wall.dark : t.wall.light,
  } as React.CSSProperties
}

export interface Sticker { id: string; emoji: string; caption: string; colors: [string, string] }
export const STICKERS: Sticker[] = [
  { id: 'heart', emoji: '❤️', caption: 'Люблю', colors: ['#FF5E7E', '#FF9A9A'] },
  { id: 'lock', emoji: '🔐', caption: 'Закрыто', colors: ['#3EC6BE', '#2A8F8A'] },
  { id: 'key', emoji: '🗝️', caption: 'Мой ключ', colors: ['#FFC857', '#F08A3C'] },
  { id: 'shield', emoji: '🛡️', caption: 'Под защитой', colors: ['#6C8CFF', '#3F5BD6'] },
  { id: 'shh', emoji: '🤫', caption: 'Тсс', colors: ['#A78BFA', '#7C5CE0'] },
  { id: 'eyes', emoji: '👀', caption: 'Смотрю', colors: ['#56D6A0', '#2BA67A'] },
  { id: 'fire', emoji: '🔥', caption: 'Огонь', colors: ['#FF8A3C', '#E5484D'] },
  { id: 'rocket', emoji: '🚀', caption: 'Поехали', colors: ['#5AA9FF', '#7C5CE0'] },
  { id: 'party', emoji: '🎉', caption: 'Ура', colors: ['#FF7EB6', '#FFC857'] },
  { id: 'laugh', emoji: '😂', caption: 'Ха-ха', colors: ['#FFC857', '#FF9A5A'] },
  { id: 'cool', emoji: '😎', caption: 'Круто', colors: ['#4DA3FF', '#3EC6BE'] },
  { id: 'ok', emoji: '👌', caption: 'Окей', colors: ['#6FE8B0', '#3EC6BE'] },
]
export const stickerBy = (id?: string) => STICKERS.find((s) => s.id === id)

export const QUICK_EMOJI = ['❤️', '😂', '😮', '😢', '👍', '🔥']
export const EMOJI_CATEGORIES: [string, string, string[]][] = [
  ['Частые', '🕘', ['😀','😂','🥹','😍','😘','😎','🤔','😅','😭','🥳','🙏','👍','👏','🔥','❤️','✨','💯','🎉','👀','🤝']],
  ['Лица', '😊', ['😀','😃','😄','😁','😆','😅','🤣','😂','🙂','🙃','😉','😊','😇','🥰','😍','🤩','😘','😋','😛','😜','🤪','🤗','🤭','🤫','🤔','🤐','😐','😶','🙄','😏','😴','🥱','😌','😪','🤤','😷','🤒','🤕','🤢','🥵','🥶','🥴','😵','🤯','🤠','🥳','😎','🤓','🧐','😕','😟','🙁','😮','😲','🥺','😢','😭','😱','😖','😞','😤','😡','🤬','😈','💀']],
  ['Жесты', '✋', ['👍','👎','👌','🤌','✌️','🤞','🤟','🤘','🤙','👈','👉','👆','👇','☝️','✋','🤚','🖐️','🖖','👋','🤝','🙏','👏','🙌','🫶','💪','🫡','🤲','✍️','🫰','🤏']],
  ['Сердца', '❤️', ['❤️','🧡','💛','💚','💙','💜','🖤','🤍','🤎','💔','❣️','💕','💞','💓','💗','💖','💘','💝','💟','♥️','😻','💑','💌','🫶','🥰','😍','😘']],
  ['Предметы', '🔑', ['🔐','🔒','🔓','🗝️','🔑','🛡️','📱','💻','⌨️','🖥️','📷','🎧','📎','📁','📄','💳','🪪','🧾','🔔','💡','⏰','⌛','🔋','📡','🧲','🛠️','🧩','🎁','📦','🚀']],
  ['Символы', '#️⃣', ['✅','❌','⚠️','❓','❗','💤','💬','💭','🔔','➕','➖','✔️','♻️','⭐','🌟','⚡','💥','🎯','🏆','🔝','🆗','🆒','🔴','🟢','🔵','🟣','🟠','⚪','⚫','🔶']],
]
/** Одно–три эмодзи без текста показываем крупно, без пузыря. */
export function isBigEmoji(s: string): boolean {
  const t = s.trim()
  if (!t) return false
  const seg = [...new Intl.Segmenter('ru', { granularity: 'grapheme' }).segment(t)].map((x) => x.segment)
  return seg.length <= 3 && seg.every((g) => /\p{Extended_Pictographic}/u.test(g))
}

export function ChatAvatar({ name, size = 44 }: { name: string; size?: number }) {
  return (
    <span aria-hidden style={{ width: size, height: size, flex: 'none', borderRadius: '50%', display: 'grid', placeItems: 'center', color: 'var(--bg)', fontWeight: 800,
      fontSize: size * 0.42, background: 'linear-gradient(135deg, var(--accent), var(--purple))' }}>{name.slice(0, 1).toUpperCase()}</span>
  )
}

export function StickerView({ s, size = 120, animated = true }: { s: Sticker; size?: number; animated?: boolean }) {
  return (
    <div role="img" aria-label={'Стикер: ' + s.caption} style={{ width: size, height: size, borderRadius: size * 0.28, display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 4,
      background: `linear-gradient(135deg, ${s.colors[0]}, ${s.colors[1]})`, border: '1px solid rgba(255,255,255,.25)', boxShadow: `0 4px 10px ${s.colors[0]}66` }}>
      <motion.span style={{ fontSize: size * 0.52, lineHeight: 1 }} animate={animated ? { rotate: [-6, 6], scale: [1, 1.08] } : undefined}
        transition={{ duration: 1.1, repeat: Infinity, repeatType: 'reverse', ease: 'easeInOut' }}>{s.emoji}</motion.span>
      <span style={{ fontSize: size * 0.11, fontWeight: 800, color: '#fff' }}>{s.caption}</span>
    </div>
  )
}

/** Свежее сообщение на мгновение показывается шифром и «расшифровывается». */
const GL = '0123456789ABCDEF#%&@*'
export function CipherReveal({ text, fresh }: { text: string; fresh: boolean }) {
  const [shown, setShown] = useState(fresh && !reduced() ? scramble(text, 0) : text)
  const start = useRef(performance.now())
  useEffect(() => {
    if (!fresh || reduced()) { setShown(text); return }
    let raf = 0
    const tick = () => {
      const t = (performance.now() - start.current) / 1000
      if (t >= 0.7) { setShown(text); return }
      setShown(scramble(text, Math.floor(text.length * Math.max(0, (t - 0.15) / 0.55))))
      raf = requestAnimationFrame(tick)
    }
    raf = requestAnimationFrame(tick)
    return () => cancelAnimationFrame(raf)
  }, [text, fresh])
  return <span aria-label={text} style={{ whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' }}>{shown}</span>
}
function scramble(t: string, revealed: number) {
  return [...t].map((ch, i) => (i < revealed || ch === ' ' || ch === '\n' ? ch : GL[Math.floor(Math.random() * GL.length)])).join('')
}

/** Подписка на изменения чата. */
export function useChatVersion() {
  return useSyncExternalStore((l) => chat.subscribe(l), () => chat.version)
}

/** Экраны, пока чат не готов: подключение, перенос с другого устройства, повторный вход. */
export function ChatGate({ children }: { children: ReactNode }) {
  useChatVersion()
  const store = useStore()
  const [busy, setBusy] = useState(false)
  const s = chat.status
  if (s === 'ready') return <>{children}</>
  const box = (icon: ReactNode, title: string, text: string, action?: ReactNode) => (
    <div className="screen narrow stack" style={{ minHeight: '80vh', justifyContent: 'center', alignItems: 'center', textAlign: 'center' }}>
      <div className="glow" />
      <span style={{ width: 96, height: 96, borderRadius: '50%', display: 'grid', placeItems: 'center', background: 'color-mix(in srgb, var(--accent) 10%, transparent)', color: 'var(--accent)' }}>{icon}</span>
      <h1 className="h-lg">{title}</h1>
      <p className="sub" style={{ margin: 0, maxWidth: 440 }}>{text}</p>
      {action}
    </div>
  )
  if (s === 'loading' || s === 'off') return box(<Loader2 size={38} className="spin" />, 'Подключаем чат', 'Готовим ключи шифрования в этом браузере…')
  if (s === 'unsupported') return box(<MessageCircleOff size={38} />, 'Браузер не поддерживает чат', 'Нужен X25519 в WebCrypto: Chrome 133+, Safari 17+ или Firefox 130+. Обновите браузер.')
  if (s === 'relogin') return box(<LogIn size={38} />, 'Нужен свежий вход', 'Сервер разрешает перенести ключ чата только в первые 10 минут после входа по паролю. Выйдите и войдите снова, затем повторите.',
    <button className="btn-primary" style={{ maxWidth: 320 }} onClick={() => store.signOut()}>Выйти и войти заново</button>)
  if (s === 'error') return box(<ShieldAlert size={38} />, 'Чат недоступен', chat.statusMessage || 'Не удалось подключиться к серверу.',
    <button className="btn-secondary" style={{ maxWidth: 320 }} onClick={() => store.account && chat.configure(store.account.id, store.account.username)}>Повторить</button>)
  // conflict
  return box(<MonitorSmartphone size={38} />, 'Чат открыт на другом устройстве',
    'У аккаунта один ключ чата, и сейчас он на другом устройстве (например, на iPhone). Можно перенести чат в этот браузер: новые сообщения будут приходить сюда, а на том устройстве перестанут. Непрочитанные сообщения для старого ключа сервер удалит — их всё равно нельзя было бы расшифровать здесь.',
    <div className="stack" style={{ gap: 10, width: '100%', maxWidth: 360 }}>
      <button className="btn-primary" disabled={busy} onClick={async () => { setBusy(true); await chat.takeOver(); setBusy(false) }}>{busy ? <Loader2 className="spin" size={18} /> : 'Перенести чат в этот браузер'}</button>
      <span className="muted" style={{ fontSize: 13, fontWeight: 600 }}>Собеседники увидят новый код безопасности — его стоит сверить заново.</span>
    </div>)
}
