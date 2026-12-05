import { FormEvent, useState } from 'react'
import { motion, AnimatePresence } from 'framer-motion'
import { ShieldCheck, ChevronLeft, LockKeyhole, KeyRound, MessagesSquare } from 'lucide-react'
import { api, APIError, http } from '../lib/api'
import { useStore } from '../lib/store'
import { Brand, Field, Segment, Spinner } from '../ui/kit'
import { SplitScreen, SplitAside } from '../ui/split'

type Mode = 'login' | 'register' | 'mfa' | 'reset' | 'resetConfirm'

function message(e: unknown): string {
  if (e instanceof APIError) {
    if (e.code === 'unauthorized') return 'Неверный email или пароль'
    if (e.code === 'mfa_invalid') return 'Неверный код подтверждения'
    if (e.code === 'network') return 'Нет соединения. Проверьте интернет'
    if (e.code === 'rate_limited') return `Слишком много попыток. Повторите через ${e.retryAfter ?? 60} с`
    if (e.code === 'conflict') return 'Такой email или имя уже заняты'
    if (e.message) return e.message
  }
  return 'Что-то пошло не так'
}

export default function Auth() {
  const store = useStore()
  const [mode, setMode] = useState<Mode>('login')
  const [identifier, setIdentifier] = useState('')
  const [email, setEmail] = useState('')
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [code, setCode] = useState('')
  const [challenge, setChallenge] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [fieldErr, setFieldErr] = useState<Record<string, string>>({})
  const [info, setInfo] = useState('')

  const go = (m: Mode) => { setMode(m); setError(''); setFieldErr({}); setCode('') }

  async function submit(e: FormEvent) {
    e.preventDefault()
    setError('')
    const fe: Record<string, string> = {}
    if (mode === 'login') {
      if (!identifier.trim()) fe.identifier = 'Введите email или имя'
      if (!password) fe.password = 'Ваш пароль'
    } else if (mode === 'register') {
      if (!/^\S+@\S+\.\S+$/.test(email.trim())) fe.email = 'Проверьте адрес почты'
      if (username.trim().length < 3) fe.username = 'Минимум 3 символа'
      if (password.length < 8) fe.password = 'Минимум 8 символов'
    } else if (mode === 'mfa') {
      if (!/^\d{6}$/.test(code)) fe.code = 'Введите 6 цифр'
    } else if (mode === 'reset') {
      if (!/^\S+@\S+\.\S+$/.test(email.trim())) fe.email = 'Проверьте адрес почты'
    } else if (mode === 'resetConfirm') {
      if (!/^\d{6}$/.test(code)) fe.code = 'Введите код из 6 цифр'
      if (password.length < 8) fe.password = 'Пароль не короче 8 символов'
    }
    setFieldErr(fe)
    if (Object.keys(fe).length) return
    setBusy(true)
    try {
      if (mode === 'login') {
        const r = await api.auth.login(identifier.trim(), password)
        if (r.session) { http.setSession(r.session); store.signIn(r.session.account) }
        else if (r.mfa_challenge_id) { setChallenge(r.mfa_challenge_id); go('mfa') }
      } else if (mode === 'register') {
        const s = await api.auth.register(email.trim(), username.trim(), password)
        http.setSession(s); store.signIn(s.account)
      } else if (mode === 'mfa') {
        const s = await api.auth.verifyMFA(challenge, code)
        http.setSession(s); store.signIn(s.account)
      } else if (mode === 'reset') {
        await api.auth.requestPasswordReset(email.trim())
        go('resetConfirm')
      } else if (mode === 'resetConfirm') {
        await api.auth.confirmPasswordReset(email.trim(), code, password)
        setPassword(''); setIdentifier(email.trim()); setInfo('Войдите с новым паролем. Остальные устройства вышли из аккаунта.')
        go('login')
      }
    } catch (err) {
      setError(mode === 'reset' ? 'Не удалось отправить письмо' : mode === 'resetConfirm' && !(err instanceof APIError && err.message) ? 'Не удалось сменить пароль' : message(err))
    } finally { setBusy(false) }
  }

  const title = { login: 'С возвращением', register: 'Создайте аккаунт', mfa: 'Код подтверждения', reset: 'Сброс пароля', resetConfirm: 'Сброс пароля' }[mode]
  const subtitle = {
    login: 'Войдите, чтобы открыть свои кейсы.',
    register: 'Аккаунт хранит список кейсов. Файлы шифруются ключами кейсов.',
    mfa: 'Введите 6 цифр из приложения-аутентификатора.',
    reset: 'Укажите email аккаунта — отправим код для сброса пароля. Ключи кейсов это не затрагивает.',
    resetConfirm: `Если такой аккаунт есть, мы отправили на ${email.trim()} код из 6 цифр. Введите его и новый пароль.`,
  }[mode]

  return (
    <SplitScreen className="auth-main" aside={<SplitAside brand eyebrow="Сквозное шифрование" icon={LockKeyhole}
      title={<>Ваши документы. <em>Ваши ключи.</em></>}
      text="loKEY хранит паспорта, договоры и фото так, что их не может прочитать никто, кроме вас. Даже мы."
      chips={['AES-256-GCM', 'PBKDF2 · 600 000', 'X25519', 'zero-knowledge']}
      points={[
        { icon: ShieldCheck, title: 'Шифрование в браузере', text: 'Файлы закрываются до отправки' },
        { icon: KeyRound, title: 'Ключ у каждого кейса', text: 'Один украденный ключ не откроет всё' },
        { icon: MessagesSquare, title: 'Защищённый чат', text: 'Переписка с телефоном и сайтом' },
      ]} />}>
      <div className="row" style={{ marginBottom: 44 }}>
        {(mode === 'mfa' || mode === 'reset' || mode === 'resetConfirm') && (
          <button className="icon-btn" aria-label="Назад" onClick={() => go('login')} style={{ marginRight: 8 }}><ChevronLeft size={22} /></button>
        )}
        <span className="split-hide"><Brand size={30} /></span>
      </div>
      <AnimatePresence mode="wait">
        <motion.form key={mode} onSubmit={submit} noValidate className="stack" style={{ gap: 20 }}
          initial={{ opacity: 0, x: 18 }} animate={{ opacity: 1, x: 0 }} exit={{ opacity: 0, x: -18 }} transition={{ duration: 0.22 }}>
          <div>
            <h1 className="h-xl" style={{ fontSize: 40 }}>{title}</h1>
            <p className="sub" style={{ fontSize: 17, margin: '10px 0 0' }}>{subtitle}</p>
          </div>
          {info && mode === 'login' && <div className="card r16" style={{ padding: 14, fontSize: 14, fontWeight: 600, borderColor: 'color-mix(in srgb, var(--accent) 40%, transparent)' }}>{info}</div>}
          {(mode === 'login' || mode === 'register') && (
            <Segment value={mode} onChange={(m) => go(m)} options={[{ value: 'login', label: 'Вход' }, { value: 'register', label: 'Создать аккаунт' }]} />
          )}
          {mode === 'login' && <>
            <Field label="Email или имя пользователя" placeholder="name@example.com" autoComplete="username" value={identifier} onChange={(e) => setIdentifier(e.target.value)} error={fieldErr.identifier} autoFocus />
            <Field label="Пароль" placeholder="Ваш пароль" secure autoComplete="current-password" value={password} onChange={(e) => setPassword(e.target.value)} error={fieldErr.password} />
            <div style={{ textAlign: 'right', marginTop: -6 }}>
              <button type="button" className="btn-link" onClick={() => { setEmail(identifier.includes('@') ? identifier : email); go('reset') }}>Забыли пароль?</button>
            </div>
          </>}
          {mode === 'register' && <>
            <Field label="Email" placeholder="name@example.com" type="email" autoComplete="email" value={email} onChange={(e) => setEmail(e.target.value)} error={fieldErr.email} autoFocus />
            <Field label="Имя пользователя" placeholder="например, anas" autoComplete="username" value={username} onChange={(e) => setUsername(e.target.value)} error={fieldErr.username} />
            <Field label="Пароль" placeholder="не короче 8 символов" secure autoComplete="new-password" value={password} onChange={(e) => setPassword(e.target.value)} error={fieldErr.password} />
          </>}
          {mode === 'mfa' && (
            <Field label="Код" placeholder="000000" inputMode="numeric" autoComplete="one-time-code" maxLength={6} mono value={code} onChange={(e) => setCode(e.target.value.replace(/\D/g, ''))} error={fieldErr.code} autoFocus />
          )}
          {mode === 'reset' && (
            <Field label="Email" placeholder="name@example.com" type="email" autoComplete="email" value={email} onChange={(e) => setEmail(e.target.value)} error={fieldErr.email} autoFocus />
          )}
          {mode === 'resetConfirm' && <>
            <Field label="Код из письма" placeholder="000000" inputMode="numeric" autoComplete="one-time-code" maxLength={6} mono value={code} onChange={(e) => setCode(e.target.value.replace(/\D/g, ''))} error={fieldErr.code} autoFocus />
            <Field label="Новый пароль" placeholder="не короче 8 символов" secure autoComplete="new-password" value={password} onChange={(e) => setPassword(e.target.value)} error={fieldErr.password} />
          </>}
          {error && <div className="field-error" role="alert" style={{ fontSize: 14, margin: 0 }}>{error}</div>}
          <button className="btn-primary" type="submit" disabled={busy} style={{ marginTop: 12 }}>
            {busy ? <Spinner /> : mode === 'login' ? 'Войти' : mode === 'register' ? 'Создать аккаунт' : mode === 'reset' ? 'Отправить код' : 'Подтвердить'}
          </button>
          <div className="row muted" style={{ justifyContent: 'center', fontSize: 14, fontWeight: 600, gap: 8 }}>
            <ShieldCheck size={18} color="var(--accent)" /> Сквозное шифрование · AES-256-GCM
          </div>
        </motion.form>
      </AnimatePresence>
    </SplitScreen>
  )
}
