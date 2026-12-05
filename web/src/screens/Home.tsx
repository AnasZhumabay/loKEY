import { useEffect, useMemo, useRef, useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { motion, AnimatePresence } from 'framer-motion'
import { Search, X, User, ShieldCheck, Lock, LockOpen, Camera, Upload, FolderPlus, KeyRound, ArrowDownUp, Trash2 } from 'lucide-react'
import { useStore, fmtBytes, fmtClock, plural } from '../lib/store'
import { LockWaveStamp, FinalSeconds, Swing } from '../ui/delight'
import { vault, VaultCase, VaultFile } from '../lib/vault'
import { BrandMark, CaseGlyph, LevelTag, levelColor, IconButton, KindIcon, kindTint, Appear, EmptyNote, Sheet, SheetHeader } from '../ui/kit'

type Filter = 'all' | 'open' | 'locked' | 'favorites'
type Sort = 'name' | 'date' | 'size' | 'level'
const filters: { v: Filter; t: string }[] = [{ v: 'all', t: 'Все' }, { v: 'open', t: 'Открытые' }, { v: 'locked', t: 'Закрытые' }, { v: 'favorites', t: 'Избранное' }]
const sorts: { v: Sort; t: string }[] = [{ v: 'name', t: 'По имени' }, { v: 'date', t: 'По дате' }, { v: 'size', t: 'По размеру' }, { v: 'level', t: 'По уровню защиты' }]
const match = (c: VaultCase, f: Filter) => f === 'all' || (f === 'open' ? c.isUnlocked : f === 'locked' ? !c.isUnlocked : c.favorite)

export default function Home() {
  const store = useStore()
  const nav = useNavigate()
  const { cases, casesLoaded, account, storage, secondsLeft } = store
  const [filter, setFilter] = useState<Filter>('all')
  const [sort, setSort] = useState<Sort>(() => (localStorage.getItem('lokey.sort') as Sort) ?? 'date')
  const [searching, setSearching] = useState(false)
  const [query, setQuery] = useState('')
  const [hits, setHits] = useState<{ file: VaultFile; caseName: string }[]>([])
  const [recents, setRecents] = useState<{ file: VaultFile; caseName: string }[]>([])
  const [chooser, setChooser] = useState<null | 'upload' | 'camera' | 'unlock'>(null)
  const [sortOpen, setSortOpen] = useState(false)
  const searchRef = useRef<HTMLInputElement>(null)
  const [params, setParams] = useSearchParams()
  useEffect(() => {
    if (params.get('search')) { setSearching(true); setParams({}, { replace: true }); setTimeout(() => searchRef.current?.focus(), 60) }
  }, [params]) // eslint-disable-line react-hooks/exhaustive-deps

  const unlocked = cases.filter((c) => c.isUnlocked)
  const unlockedKey = unlocked.map((c) => c.id).join()

  useEffect(() => { store.refreshCases(); store.refreshStorage() }, []) // eslint-disable-line react-hooks/exhaustive-deps

  useEffect(() => {
    let cancel = false
    ;(async () => {
      const out: { file: VaultFile; caseName: string }[] = []
      for (const c of unlocked) {
        const fs = await vault.listFiles(c.id).catch(() => [])
        out.push(...fs.map((file) => ({ file, caseName: c.name })))
      }
      if (!cancel) setRecents(out.sort((a, b) => +b.file.createdAt - +a.file.createdAt).slice(0, 8))
    })()
    return () => { cancel = true }
  }, [unlockedKey]) // eslint-disable-line react-hooks/exhaustive-deps

  useEffect(() => {
    const t = query.trim()
    if (!t) { setHits([]); return }
    const h = setTimeout(async () => setHits(await vault.searchAll(t)), 250)
    return () => clearTimeout(h)
  }, [query])

  const visible = useMemo(() => {
    const q = query.trim().toLowerCase()
    const list = cases.filter((c) => match(c, filter) && (!q || c.name.toLowerCase().includes(q)))
    const rank = (l: string) => (l === 'critical' ? 0 : l === 'sensitive' ? 1 : 2)
    return [...list].sort((a, b) => sort === 'name' ? a.name.localeCompare(b.name, 'ru')
      : sort === 'size' ? b.bytes - a.bytes
      : sort === 'level' ? rank(a.level) - rank(b.level) || a.name.localeCompare(b.name, 'ru')
      : +b.updatedAt - +a.updatedAt)
  }, [cases, filter, query, sort])

  const h = new Date().getHours()
  const greet = h < 5 ? 'Доброй ночи' : h < 12 ? 'Доброе утро' : h < 18 ? 'Добрый день' : 'Добрый вечер'
  const heroSub = !cases.length ? 'Создайте первый кейс' : !unlocked.length ? 'Все кейсы защищены' : unlocked.length === cases.length ? 'Все кейсы открыты' : 'Остальные защищены'

  function quick(kind: 'upload' | 'camera') {
    if (!unlocked.length) { store.toast('Сначала откройте кейс', 'error'); return }
    if (unlocked.length === 1) nav(`/case/${unlocked[0].id}?intent=${kind}`)
    else setChooser(kind)
  }
  function chooseUnlock() {
    const locked = cases.filter((c) => !c.isUnlocked)
    if (locked.length === 1) nav(`/unlock/${locked[0].id}`)
    else if (locked.length > 1) setChooser('unlock')
  }
  const openCase = (c: VaultCase) => nav(c.isUnlocked ? `/case/${c.id}` : `/unlock/${c.id}`)

  if (casesLoaded && !cases.length) return <EmptyHome />

  const limit = Math.max(storage?.limitBytes ?? 5e9, 1)
  const opac = [1, 0.72, 0.55, 0.4, 0.3]

  return (
    <div className="screen stack">
      <div className="glow" />
      <header className="row" style={{ minHeight: 44, alignItems: 'center' }}>
        <div className="spacer" style={{ minWidth: 0 }}>
          <div style={{ fontSize: 14, fontWeight: 600, color: 'var(--text2)' }}>{greet}{account && <b style={{ color: 'var(--accent)', marginLeft: 6 }}>@{account.username}</b>}</div>
          <h1 className="h-xl" style={{ fontSize: 32, marginTop: 2 }}>Мои кейсы</h1>
        </div>
        <IconButton label={searching ? 'Закрыть поиск' : 'Поиск'} onClick={() => { setSearching(!searching); setQuery(''); setTimeout(() => searchRef.current?.focus(), 30) }}>
          {searching ? <X size={18} /> : <Search size={18} />}
        </IconButton>
        <span className="hide-mobile-sm"><IconButton label="Корзина" onClick={() => nav('/trash')}><Trash2 size={18} /></IconButton></span>
        <span className="hide-mobile-sm"><IconButton label="Аккаунт" onClick={() => nav('/settings')}><User size={18} /></IconButton></span>
      </header>

      <AnimatePresence>
        {searching && (
          <motion.div initial={{ opacity: 0, y: -8 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0, y: -8 }} className="stack" style={{ gap: 12 }}>
            <div className="field search">
              <Search size={18} color="var(--muted)" />
              <input ref={searchRef} placeholder="Поиск по кейсам и файлам" value={query} onChange={(e) => setQuery(e.target.value)} aria-label="Поиск" />
              {query && <button aria-label="Очистить" onClick={() => setQuery('')} style={{ color: 'var(--muted)' }}><X size={18} /></button>}
            </div>
            {query && (
              <div>
                <div className="caps" style={{ marginBottom: 8 }}>Файлы в открытых кейсах</div>
                {!hits.length ? <div className="muted" style={{ fontSize: 13, fontWeight: 500 }}>{unlocked.length ? 'Файлов с таким названием нет.' : 'Откройте кейс, чтобы искать по его файлам.'}</div> : (
                  <div className="card r20" style={{ padding: '0 12px' }}>
                    {hits.slice(0, 8).map((r) => (
                      <button key={r.file.id} className="list-row" style={{ minHeight: 52, padding: '8px 0' }} onClick={() => nav(`/file/${r.file.id}`)}>
                        <span style={{ width: 34, height: 34, borderRadius: 10, display: 'grid', placeItems: 'center', color: kindTint(r.file.kind), background: `color-mix(in srgb, ${kindTint(r.file.kind)} 15%, transparent)` }}><KindIcon kind={r.file.kind} size={15} /></span>
                        <span className="ellipsis"><div style={{ fontWeight: 700, fontSize: 14 }} className="ellipsis">{r.file.name}</div><div className="muted" style={{ fontSize: 12, fontWeight: 500 }}>{r.caseName}</div></span>
                      </button>
                    ))}
                  </div>
                )}
              </div>
            )}
          </motion.div>
        )}
      </AnimatePresence>

      <div className="home-top">
      {/* Hero */}
      <section className="card r28" style={{ background: 'var(--accent)', border: 0, color: 'var(--bg)', padding: 18, position: 'relative', overflow: 'hidden' }}>
        <BrandMark width={300} stem="var(--bg)" ring="var(--bg)" className="hero-mark" />
        <div className="row" style={{ fontSize: 13, fontWeight: 700, position: 'relative' }}>
          <ShieldCheck size={17} strokeWidth={2.4} /> Защита активна · AES-256
          <div className="spacer" />
          <AutoLockPill seconds={secondsLeft} total={store.autoLockMinutes * 60} />
        </div>
        <div className="row" style={{ alignItems: 'flex-end', marginTop: 14, position: 'relative' }}>
          <div className="spacer">
            <div className="row" style={{ alignItems: 'baseline', gap: 8 }}>
              <motion.span key={unlocked.length} initial={{ y: 12, opacity: 0 }} animate={{ y: 0, opacity: 1 }} style={{ fontSize: 68, fontWeight: 800, letterSpacing: -3.4, lineHeight: 1 }}>{unlocked.length}</motion.span>
              <span style={{ fontSize: 18, fontWeight: 700, opacity: 0.72 }}>из {cases.length} открыто</span>
            </div>
            <div style={{ fontSize: 14, fontWeight: 600, opacity: 0.78, marginTop: 4 }}>{heroSub}</div>
          </div>
          {unlocked.length > 0 ? (
            <button className="press row" onClick={() => { store.lockAll(); store.toast('Все кейсы закрыты') }} style={{ height: 44, padding: '0 16px', borderRadius: 999, background: 'var(--bg)', color: 'var(--text)', fontWeight: 700, fontSize: 14, gap: 8 }}>
              <Lock size={16} /> Закрыть все
            </button>
          ) : cases.length > 0 && (
            <button className="press row" onClick={chooseUnlock} style={{ height: 44, padding: '0 16px', borderRadius: 999, background: 'var(--bg)', color: 'var(--text)', fontWeight: 700, fontSize: 14, gap: 8 }}>
              <KeyRound size={16} /> Открыть кейс
            </button>
          )}
        </div>
        <div style={{ marginTop: 14, position: 'relative' }}>
          <div style={{ height: 8, borderRadius: 999, background: 'color-mix(in srgb, var(--bg) 14%, transparent)', overflow: 'hidden', display: 'flex', gap: 2 }}>
            {(storage?.perCase ?? []).filter((s) => s.bytes > 0).map((s, i) => (
              <motion.i key={s.caseID} initial={{ scaleX: 0 }} animate={{ scaleX: 1 }} transition={{ duration: 0.9, delay: 0.3, ease: 'easeOut' }}
                style={{ transformOrigin: 'left', display: 'block', height: '100%', width: `max(3px, ${(s.bytes / limit) * 100}%)`, background: `color-mix(in srgb, var(--bg) ${opac[Math.min(i, 4)] * 100}%, transparent)` }} />
            ))}
          </div>
          <div className="row mono" style={{ fontSize: 12, fontWeight: 700, marginTop: 8 }}>
            {fmtBytes(storage?.usedBytes ?? 0)} из {fmtBytes(limit)}<div className="spacer" /><span style={{ opacity: 0.78 }}>{fmtBytes(Math.max(0, limit - (storage?.usedBytes ?? 0)))} свободно</span>
          </div>
        </div>
      </section>

      <div className="row quick" style={{ gap: 10 }}>
        {([['camera', Camera, 'Камера'], ['upload', Upload, 'Загрузить'], ['new', FolderPlus, 'Новый кейс']] as const).map(([k, I, t]) => (
          <button key={k} className="card r20 press" onClick={() => (k === 'new' ? nav('/new') : quick(k))}
            style={{ flex: 1, height: 76, display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 7, fontSize: 13, fontWeight: 600 }}>
            <I size={21} color="var(--accent)" strokeWidth={2.2} />{t}
          </button>
        ))}
      </div>
      </div>

      {!searching && recents.length > 0 && (
        <div>
          <h3 className="h-sm" style={{ marginBottom: 10 }}>Недавние файлы</h3>
          <div className="chips" style={{ gap: 10 }}>
            {recents.map((r, i) => (
              <Appear key={r.file.id} i={i}>
                <button className="card r20 press" onClick={() => nav(`/file/${r.file.id}`)} style={{ width: 150, height: 130, padding: 12, display: 'flex', flexDirection: 'column', alignItems: 'flex-start', textAlign: 'left' }}>
                  <span style={{ width: 38, height: 38, borderRadius: 12, display: 'grid', placeItems: 'center', color: kindTint(r.file.kind), background: `color-mix(in srgb, ${kindTint(r.file.kind)} 16%, transparent)` }}><KindIcon kind={r.file.kind} /></span>
                  <span className="spacer" />
                  <span style={{ fontSize: 13, fontWeight: 700, display: '-webkit-box', WebkitLineClamp: 2, WebkitBoxOrient: 'vertical', overflow: 'hidden' }}>{r.file.name}</span>
                  <span className="muted ellipsis" style={{ fontSize: 11, fontWeight: 600, maxWidth: '100%' }}>{r.caseName}</span>
                </button>
              </Appear>
            ))}
          </div>
        </div>
      )}

      <div className="row" style={{ alignItems: 'baseline' }}>
        <h2 className="h-md" style={{ fontSize: 22 }}>Кейсы <span className="muted">{cases.length}</span></h2>
        <div className="spacer" />
        <button className="btn-link" onClick={() => setSortOpen(true)} style={{ fontSize: 14 }}><ArrowDownUp size={15} />Сортировка</button>
      </div>
      <div className="chips">
        {filters.map((f) => (
          <button key={f.v} className={`chip${filter === f.v ? ' on' : ''}`} onClick={() => setFilter(f.v)} aria-pressed={filter === f.v}>
            {f.t} <span className="n">{cases.filter((c) => match(c, f.v)).length}</span>
          </button>
        ))}
      </div>
      {!casesLoaded ? (
        <div className="grid2 wide">{[0, 1, 2, 3].map((i) => <div key={i} className="skeleton" style={{ height: 156 }} />)}</div>
      ) : !visible.length ? (
        <EmptyNote>{query ? 'Ничего не найдено' : 'Нет кейсов в этом фильтре'}</EmptyNote>
      ) : (
        <div className="grid2 wide">
          {visible.map((c, i) => <Appear key={c.id} i={i}><CaseCard c={c} seconds={secondsLeft} onClick={() => openCase(c)} wave={store.lockWave} delay={i * 0.08} /></Appear>)}
        </div>
      )}

      <Sheet open={!!chooser} onClose={() => setChooser(null)} label="Выбор кейса">
        <SheetHeader title={chooser === 'unlock' ? 'Какой кейс открыть?' : 'В какой кейс?'} onClose={() => setChooser(null)} />
        <div className="card r20" style={{ padding: '0 14px' }}>
          {(chooser === 'unlock' ? cases.filter((c) => !c.isUnlocked) : unlocked).map((c) => (
            <button key={c.id} className="list-row" onClick={() => { setChooser(null); nav(chooser === 'unlock' ? `/unlock/${c.id}` : `/case/${c.id}?intent=${chooser}`) }}>
              <span style={{ color: 'var(--accent)' }}><CaseGlyph icon={c.icon} /></span>
              <span className="spacer" style={{ fontWeight: 700 }}>{c.name}</span>
              <LevelTag level={c.level} />
            </button>
          ))}
        </div>
      </Sheet>
      <Sheet open={sortOpen} onClose={() => setSortOpen(false)} label="Сортировка">
        <SheetHeader title="Сортировка" onClose={() => setSortOpen(false)} />
        <div className="stack" style={{ gap: 8 }}>
          {sorts.map((s) => (
            <button key={s.v} className={`chip${sort === s.v ? ' on' : ''}`} style={{ height: 50, justifyContent: 'center' }}
              onClick={() => { setSort(s.v); localStorage.setItem('lokey.sort', s.v); setSortOpen(false) }}>{s.t}</button>
          ))}
        </div>
      </Sheet>
    </div>
  )
}

function AutoLockPill({ seconds, total }: { seconds: number | null; total: number }) {
  const f = seconds == null ? 1 : seconds / Math.max(total, 1)
  return (
    <span className="row mono" style={{ height: 34, padding: '0 12px 0 6px', borderRadius: 999, background: 'var(--bg)', color: 'var(--accent)', fontSize: 14, fontWeight: 700, gap: 8 }}
      aria-label={seconds == null ? 'Автоблокировка' : `До автоблокировки ${fmtClock(seconds)}`}>
      <svg width="24" height="24" viewBox="0 0 24 24" style={{ transform: 'rotate(-90deg)' }}>
        <circle cx="12" cy="12" r="9" fill="none" stroke="currentColor" strokeOpacity=".25" strokeWidth="3.5" />
        <circle cx="12" cy="12" r="9" fill="none" stroke="currentColor" strokeWidth="3.5" strokeLinecap="round" strokeDasharray={`${56.5 * f} 56.5`} style={{ transition: 'stroke-dasharray 1s linear' }} />
      </svg>
      <FinalSeconds seconds={seconds}>{fmtClock(seconds ?? total)}</FinalSeconds>
    </span>
  )
}

export function CaseCard({ c, seconds, onClick, wave = 0, delay = 0 }: { c: VaultCase; seconds: number | null; onClick: () => void; wave?: number; delay?: number }) {
  return (
    <button className="card press" onClick={onClick} aria-label={`${c.name}, ${c.isUnlocked ? 'открыт' : 'закрыт'}`}
      style={{ width: '100%', height: 156, padding: 14, display: 'flex', flexDirection: 'column', textAlign: 'left', position: 'relative', borderColor: c.isUnlocked ? 'color-mix(in srgb, var(--accent) 30%, transparent)' : undefined }}>
      <LockWaveStamp trigger={wave} delay={delay} />
      <span style={{ position: 'absolute', top: 0, left: 14, right: 14, height: 3, borderRadius: '0 0 3px 3px', background: levelColor[c.level] }} />
      <div className="row" style={{ alignItems: 'flex-start', width: '100%' }}>
        <span style={{ width: 42, height: 42, borderRadius: 14, display: 'grid', placeItems: 'center', color: c.isUnlocked ? 'var(--accent)' : 'var(--text2)', background: c.isUnlocked ? 'color-mix(in srgb, var(--accent) 14%, transparent)' : 'rgba(var(--ink), .06)' }}>
          <CaseGlyph icon={c.icon} />
        </span>
        <span className="spacer" />
        {c.isUnlocked ? (
          <span className="pill mono" style={{ color: 'var(--accent)', background: 'color-mix(in srgb, var(--accent) 14%, transparent)' }}><LockOpen size={13} />{seconds != null ? <FinalSeconds seconds={seconds}>{fmtClock(seconds)}</FinalSeconds> : 'открыт'}</span>
        ) : (
          <span style={{ width: 30, height: 30, borderRadius: '50%', display: 'grid', placeItems: 'center', background: 'var(--raised)', color: 'var(--muted)' }} aria-label="Закрыт"><Lock size={13} strokeWidth={2.6} /></span>
        )}
      </div>
      <span className="spacer" />
      <LevelTag level={c.level} />
      <span className="ellipsis" style={{ fontSize: 17, fontWeight: 700, maxWidth: '100%', marginTop: 3 }}>{c.name}</span>
      <span className="muted ellipsis" style={{ fontSize: 13, fontWeight: 500, maxWidth: '100%' }}>
        {c.isUnlocked ? `${c.fileCount} ${plural(c.fileCount, 'файл', 'файла', 'файлов')} · ${fmtBytes(c.bytes)}` : `Закрыт · ${fmtBytes(c.bytes)}`}
      </span>
    </button>
  )
}

function EmptyHome() {
  const nav = useNavigate()
  return (
    <div className="screen narrow stack" style={{ minHeight: '100vh', justifyContent: 'center', textAlign: 'center', alignItems: 'center' }}>
      <div className="glow" />
      <motion.div initial={{ scale: 0.8, opacity: 0 }} animate={{ scale: 1, opacity: 1 }} transition={{ type: 'spring', stiffness: 200, damping: 16 }}
        style={{ width: 120, height: 120, borderRadius: 36, display: 'grid', placeItems: 'center', background: 'var(--card)', border: '1px solid var(--border)' }}>
        <Swing><BrandMark width={80} /></Swing>
      </motion.div>
      <h1 className="h-lg">Создайте первый кейс</h1>
      <p className="sub" style={{ margin: 0, maxWidth: 380 }}>Кейс — это папка со своим ключом. Файлы шифруются прямо в браузере, сервер видит только шифртекст.</p>
      <button className="btn-primary" style={{ maxWidth: 360, marginTop: 8 }} onClick={() => nav('/new')}><FolderPlus size={20} />Новый кейс</button>
    </div>
  )
}
