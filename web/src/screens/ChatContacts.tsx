// «Добавить контакт» и «Код безопасности» — порт AddContactView.swift и SafetyNumberView.swift.
import { useEffect, useRef, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { motion, AnimatePresence } from 'framer-motion'
import QRCode from 'qrcode'
import jsQR from 'jsqr'
import { Share2, Copy, ClipboardPaste, CircleAlert, CameraOff, BadgeCheck, ShieldAlert, ShieldCheck, ScanLine, QrCode, Fingerprint, EyeOff } from 'lucide-react'
import { useStore } from '../lib/store'
import { chat, ChatError } from '../lib/chat'
import { ChatGate, useChatVersion } from '../ui/chatKit'
import { BackButton, Segment, Spinner } from '../ui/kit'
import { SplitScreen, SplitAside } from '../ui/split'

function QRImage({ text, size = 230 }: { text: string; size?: number }) {
  const [src, setSrc] = useState<string>('')
  useEffect(() => { QRCode.toDataURL(text, { errorCorrectionLevel: 'M', margin: 1, width: size * 2, color: { dark: '#0E1115', light: '#FFFFFF' } }).then(setSrc) }, [text, size])
  return (
    <motion.div initial={{ scale: 0.9, opacity: 0 }} animate={{ scale: 1, opacity: 1 }} style={{ padding: 16, borderRadius: 28, background: '#fff', boxShadow: '0 0 40px color-mix(in srgb, var(--accent) 25%, transparent)' }}>
      {src ? <img src={src} width={size} height={size} alt="QR-код" style={{ display: 'block', imageRendering: 'pixelated' }} /> : <div style={{ width: size, height: size }} />}
    </motion.div>
  )
}

/** Сканер QR с камеры (jsQR — работает во всех браузерах, где есть камера). */
function QRScanner({ onCode }: { onCode: (s: string) => void }) {
  const video = useRef<HTMLVideoElement>(null)
  const [err, setErr] = useState('')
  useEffect(() => {
    let stream: MediaStream | null = null, raf = 0, last = ''
    const canvas = document.createElement('canvas')
    const ctx = canvas.getContext('2d', { willReadFrequently: true })!
    ;(async () => {
      try {
        stream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: 'environment' }, audio: false })
        const v = video.current!; v.srcObject = stream; await v.play()
        const scan = () => {
          if (v.videoWidth) {
            canvas.width = v.videoWidth; canvas.height = v.videoHeight
            ctx.drawImage(v, 0, 0)
            const img = ctx.getImageData(0, 0, canvas.width, canvas.height)
            const r = jsQR(img.data, img.width, img.height, { inversionAttempts: 'dontInvert' })
            if (r?.data && r.data !== last) { last = r.data; onCode(r.data); setTimeout(() => { last = '' }, 2500) }
          }
          raf = requestAnimationFrame(scan)
        }
        scan()
      } catch { setErr('Нет доступа к камере. Разрешите камеру в браузере или вставьте приглашение ниже.') }
    })()
    return () => { cancelAnimationFrame(raf); stream?.getTracks().forEach((t) => t.stop()) }
  }, [onCode])
  return (
    <div style={{ position: 'relative', height: 320, borderRadius: 28, overflow: 'hidden', background: '#14171c', border: '2px solid color-mix(in srgb, var(--accent) 50%, transparent)' }}>
      {err ? <div className="stack" style={{ height: '100%', alignItems: 'center', justifyContent: 'center', textAlign: 'center', padding: 24, color: 'var(--muted)', gap: 10 }}><CameraOff size={34} /><span style={{ fontWeight: 600, fontSize: 14 }}>{err}</span></div>
        : <video ref={video} playsInline muted style={{ width: '100%', height: '100%', objectFit: 'cover' }} />}
      {!err && <>
        <div style={{ position: 'absolute', inset: 36, borderRadius: 24, border: '3px dashed var(--accent)', opacity: 0.8, pointerEvents: 'none' }} />
        <motion.div animate={{ y: [-90, 90] }} transition={{ duration: 1.4, repeat: Infinity, repeatType: 'reverse', ease: 'easeInOut' }}
          style={{ position: 'absolute', left: '50%', top: '50%', width: 190, height: 2, marginLeft: -95, background: 'var(--accent)', boxShadow: '0 0 12px var(--accent)' }} />
      </>}
    </div>
  )
}

export function AddContact() { return <ChatGate><Add /></ChatGate> }

function Add() {
  const store = useStore()
  const nav = useNavigate()
  const [mode, setMode] = useState<'mine' | 'scan'>('mine')
  const [pasted, setPasted] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const invite = chat.myInvite()
  async function add(code: string) {
    if (busy) return
    setBusy(true); setError('')
    try { const c = await chat.addContact(code); store.toast('Контакт добавлен'); nav(`/chat/${c.id}`, { replace: true }) }
    catch (e) { setError(e instanceof ChatError ? e.message : 'Не удалось добавить контакт') }
    finally { setBusy(false) }
  }
  return (
    <SplitScreen aside={<SplitAside eyebrow="Новый собеседник" icon={QrCode}
      title={<>Чат, в который <em>никто не войдёт</em></>}
      text="Обменяйтесь кодами лично или ссылкой. В коде только ваш публичный ключ: по нему собеседник зашифрует сообщения для вас."
      chips={['X25519', 'AES-256-GCM', 'ключ на сообщение', 'без прочтений']}
      points={[
        { icon: ShieldCheck, title: 'Сквозное шифрование', text: 'Сервер видит только случайные байты' },
        { icon: Fingerprint, title: 'Код безопасности', text: 'Сверьте его, чтобы исключить подмену' },
        { icon: EyeOff, title: 'Без отметок о прочтении', text: 'Приложение не сообщает, что вы прочли' },
      ]} />}>
      <div className="row"><BackButton onClick={() => nav('/chats')} /><h1 className="h-md spacer" style={{ textAlign: 'center' }}>Добавить контакт</h1><span style={{ width: 44 }} /></div>
      <Segment value={mode} onChange={setMode} options={[{ value: 'mine', label: 'Мой код' }, { value: 'scan', label: 'Сканировать' }]} />
      <AnimatePresence mode="wait">
        {mode === 'mine' ? (
          <motion.div key="m" className="stack" style={{ alignItems: 'center', textAlign: 'center', gap: 14 }} initial={{ opacity: 0, x: -16 }} animate={{ opacity: 1, x: 0 }} exit={{ opacity: 0, x: 16 }}>
            <QRImage text={invite} />
            <b style={{ fontSize: 18 }}>@{store.account?.username}</b>
            <p className="muted" style={{ margin: 0, fontSize: 13, fontWeight: 500 }}>Покажите этот код человеку, с которым хотите общаться. Он отсканирует его в своём loKEY. Или отправьте ему приглашение ссылкой.</p>
            <div className="row" style={{ width: '100%' }}>
              <button className="btn-secondary" onClick={async () => { await navigator.clipboard.writeText(invite); store.toast('Приглашение скопировано') }}><Copy size={17} />Копировать</button>
              {'share' in navigator && <button className="btn-secondary" onClick={() => navigator.share({ text: invite }).catch(() => {})}><Share2 size={17} />Отправить</button>}
            </div>
            <p className="muted" style={{ margin: 0, fontSize: 11, fontWeight: 500 }}>Код содержит только ваш публичный ключ. Он безопасен, но отправляйте его только тем, кому доверяете.</p>
          </motion.div>
        ) : (
          <motion.div key="s" className="stack" style={{ gap: 12 }} initial={{ opacity: 0, x: 16 }} animate={{ opacity: 1, x: 0 }} exit={{ opacity: 0, x: -16 }}>
            <QRScanner onCode={add} />
            <p className="muted" style={{ textAlign: 'center', margin: 0, fontSize: 13, fontWeight: 500 }}>Наведите камеру на QR-код собеседника</p>
          </motion.div>
        )}
      </AnimatePresence>
      <div className="stack" style={{ gap: 8 }}>
        <span className="caps">Или вставьте приглашение</span>
        <div className="row">
          <div className="field mono search" style={{ flex: 1 }}><input value={pasted} onChange={(e) => setPasted(e.target.value)} placeholder="lokey://add?…" aria-label="Приглашение" autoCapitalize="none" spellCheck={false} /></div>
          <button className="icon-btn" style={{ width: 48, height: 48 }} aria-label="Вставить" onClick={async () => { try { setPasted(await navigator.clipboard.readText()) } catch { /* нет доступа */ } }}><ClipboardPaste size={18} /></button>
        </div>
        <button className="btn-primary" disabled={!pasted.trim() || busy} onClick={() => add(pasted)}>{busy ? <Spinner /> : 'Добавить'}</button>
      </div>
      <AnimatePresence>{error && <motion.div initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }} className="row" style={{ gap: 8, color: 'var(--danger)', fontWeight: 600, fontSize: 13 }}><CircleAlert size={16} style={{ flex: 'none' }} />{error}</motion.div>}</AnimatePresence>
    </SplitScreen>
  )
}

export function Safety() { return <ChatGate><SafetyInner /></ChatGate> }

function SafetyInner() {
  useChatVersion()
  const { id = '' } = useParams()
  const nav = useNavigate()
  const store = useStore()
  const c = chat.contact(id)
  const [mode, setMode] = useState<'mine' | 'scan'>('mine')
  const [qr, setQr] = useState('')
  const [result, setResult] = useState<'match' | 'mismatch' | 'wrongContact' | 'invalid' | null>(null)
  const [pasted, setPasted] = useState('')
  useEffect(() => { chat.verificationQR(id).then((s) => setQr(s ?? '')) }, [id])
  if (!c) return null
  async function check(s: string) { setResult(await chat.verify(s, id)) }
  const groups = c.safetyNumber.split('\n')
  return (
    <SplitScreen aside={<SplitAside eyebrow="Проверка собеседника" icon={Fingerprint} tone={c.verified ? 'var(--accent)' : 'var(--warn)'}
      title={c.verified ? <>Контакт <em>проверен</em></> : <>Сверьте <em>60 цифр</em></>}
      text="Код безопасности одинаковый у вас и у собеседника. Если цифры совпали при личной встрече или по видеосвязи, между вами нет посредника."
      chips={['SHA-256', '60 цифр', 'QR-сверка']}
      points={[
        { icon: ScanLine, title: 'Сканируйте QR', text: 'Самый быстрый способ сверки' },
        { icon: ShieldAlert, title: 'Не совпало?', text: 'Не пишите ничего важного в этот чат' },
      ]} />}>
      <div className="row"><BackButton onClick={() => nav(`/chat/${id}`)} /><h1 className="h-md spacer" style={{ textAlign: 'center' }}>Код безопасности</h1><span style={{ width: 44 }} /></div>
      <div className="card r24 stack" style={{ padding: 20, alignItems: 'center', gap: 12, textAlign: 'center' }}>
        <div className="row" style={{ gap: 6 }}><b>Чат с {c.name}</b>{c.verified && <BadgeCheck size={16} fill="var(--accent)" color="var(--bg)" />}</div>
        <div className="mono" aria-label={'Код безопасности: ' + c.safetyNumber.replace(/\n/g, ' ')} style={{ fontSize: 19, fontWeight: 700, lineHeight: 1.7, letterSpacing: 1 }}>
          {groups.map((g, i) => <div key={i}>{g}</div>)}
        </div>
        <p className="muted" style={{ margin: 0, fontSize: 13, fontWeight: 500 }}>Сверьте эти цифры с собеседником лично или по звонку. Если они совпадают, то ваш разговор не перехвачен. Если нет, не доверяйте чату.</p>
        {!c.verified ? <button className="btn-primary" onClick={() => { chat.markVerified(id, true); store.toast('Контакт отмечен проверенным') }}><ShieldCheck size={18} />Отметить как проверенный</button>
          : <button className="btn-link" onClick={() => chat.markVerified(id, false)}>Снять отметку о проверке</button>}
      </div>
      <h2 className="h-sm" style={{ marginTop: 6 }}>Сверить по QR</h2>
      <Segment value={mode} onChange={(m) => { setMode(m); setResult(null) }} options={[{ value: 'mine', label: 'Мой QR' }, { value: 'scan', label: 'Сканировать' }]} />
      {mode === 'mine' ? (
        <div className="stack" style={{ alignItems: 'center', gap: 12, textAlign: 'center' }}>
          {qr && <QRImage text={qr} size={210} />}
          <p className="muted" style={{ margin: 0, fontSize: 13, fontWeight: 500 }}>Покажите этот код собеседнику: пусть откроет «Сверить по QR» → «Сканировать». Потом отсканируйте его код.</p>
        </div>
      ) : (
        <div className="stack" style={{ gap: 10 }}>
          {!result && <QRScanner onCode={check} />}
          <div className="row">
            <div className="field mono search" style={{ flex: 1 }}><input value={pasted} onChange={(e) => setPasted(e.target.value)} placeholder="lokey://verify?…" aria-label="Код сверки" /></div>
            <button className="icon-btn" style={{ width: 48, height: 48 }} aria-label="Вставить из буфера" onClick={async () => { try { const s = await navigator.clipboard.readText(); setPasted(s); check(s) } catch { /* */ } }}><ClipboardPaste size={18} /></button>
          </div>
          {pasted && !result && <button className="btn-secondary" onClick={() => check(pasted)}><ScanLine size={17} />Проверить</button>}
          <AnimatePresence>
            {result && (
              <motion.div initial={{ scale: 0.9, opacity: 0 }} animate={{ scale: 1, opacity: 1 }} className="card r20 stack" style={{ padding: 16, gap: 8, alignItems: 'center', textAlign: 'center',
                borderColor: result === 'match' ? 'var(--accent)' : 'var(--danger)' }}>
                {result === 'match' ? <ShieldCheck size={34} color="var(--accent)" /> : <ShieldAlert size={34} color="var(--danger)" />}
                <b>{result === 'match' ? 'Коды совпали: между вами нет подмены ключа.' : result === 'mismatch' ? 'Код не совпал — возможна подмена' : result === 'wrongContact' ? 'Это QR другого собеседника' : 'Это не QR проверки loKEY'}</b>
                {result === 'mismatch' && <span className="muted" style={{ fontSize: 13 }}>Не доверяйте этому чату. Сверьте цифры кода вручную по звонку или при встрече.</span>}
                <button className="btn-link" onClick={() => { setResult(null); setPasted('') }}>Сканировать снова</button>
              </motion.div>
            )}
          </AnimatePresence>
          <p className="muted" style={{ textAlign: 'center', margin: 0, fontSize: 12 }}>Или сверьте цифры выше вручную.</p>
        </div>
      )}
    </SplitScreen>
  )
}
