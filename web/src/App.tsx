import { lazy, Suspense, useState } from 'react'
import { BrowserRouter, Routes, Route, Navigate, useLocation } from 'react-router-dom'
import { motion, AnimatePresence } from 'framer-motion'
import { StoreProvider, useStore } from './lib/store'
import { BrandMark, Spinner } from './ui/kit'
import Auth from './screens/Auth'
import Home from './screens/Home'
import Shell from './ui/Shell'
import { LaunchSplash } from './ui/delight'

const NewCase = lazy(() => import('./screens/NewCase'))
const Unlock = lazy(() => import('./screens/Unlock'))
const CaseScreen = lazy(() => import('./screens/Case'))
const FileViewer = lazy(() => import('./screens/FileViewer'))
const Favorites = lazy(() => import('./screens/Lists').then((m) => ({ default: m.Favorites })))
const Journal = lazy(() => import('./screens/Lists').then((m) => ({ default: m.Journal })))
const Trash = lazy(() => import('./screens/Lists').then((m) => ({ default: m.Trash })))
const Settings = lazy(() => import('./screens/Settings'))
const Sessions = lazy(() => import('./screens/Settings').then((m) => ({ default: m.Sessions })))
const ChatList = lazy(() => import('./screens/ChatList'))
const ChatView = lazy(() => import('./screens/ChatView'))
const AddContact = lazy(() => import('./screens/ChatContacts').then((m) => ({ default: m.AddContact })))
const Safety = lazy(() => import('./screens/ChatContacts').then((m) => ({ default: m.Safety })))
const Plans = lazy(() => import('./screens/Settings').then((m) => ({ default: m.Plans })))

function Splash() {
  return (
    <div style={{ minHeight: '100vh', display: 'grid', placeItems: 'center' }}>
      <div className="glow" />
      <motion.div animate={{ opacity: [0.5, 1, 0.5] }} transition={{ repeat: Infinity, duration: 1.4 }}><BrandMark width={96} /></motion.div>
    </div>
  )
}

function Routed() {
  const store = useStore()
  const loc = useLocation()
  if (store.booting) return <Splash />
  if (!store.account) return <Auth />
  return (
    <Shell>
      <Suspense fallback={<div style={{ minHeight: '60vh', display: 'grid', placeItems: 'center' }}><Spinner size={26} /></div>}>
        <AnimatePresence mode="wait">
          <motion.div key={loc.pathname} initial={{ opacity: 0, y: 8 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0 }} transition={{ duration: 0.18 }}>
            <Routes location={loc}>
              <Route path="/" element={<Home />} />
              <Route path="/favorites" element={<Favorites />} />
              <Route path="/journal" element={<Journal />} />
              <Route path="/settings" element={<Settings />} />
              <Route path="/settings/sessions" element={<Sessions />} />
              <Route path="/settings/plans" element={<Plans />} />
              <Route path="/new" element={<NewCase />} />
              <Route path="/unlock/:id" element={<Unlock />} />
              <Route path="/case/:id" element={<CaseScreen />} />
              <Route path="/file/:id" element={<FileViewer />} />
              <Route path="/trash" element={<Trash />} />
              <Route path="/chats" element={<ChatList />} />
              <Route path="/chats/new" element={<AddContact />} />
              <Route path="/chat/:id" element={<ChatView />} />
              <Route path="/chat/:id/safety" element={<Safety />} />
              <Route path="*" element={<Navigate to="/" replace />} />
            </Routes>
          </motion.div>
        </AnimatePresence>
      </Suspense>
    </Shell>
  )
}

function WithSplash() {
  const store = useStore()
  const [splash, setSplash] = useState(() => { try { return !sessionStorage.getItem('lokey.splash') } catch { return false } })
  return <>
    <Routed />
    {splash && <LaunchSplash ready={!store.booting} onFinish={() => { try { sessionStorage.setItem('lokey.splash', '1') } catch { /* пусто */ } setSplash(false) }} />}
  </>
}

export default function App() {
  return (
    <BrowserRouter>
      <StoreProvider>
        <WithSplash />
      </StoreProvider>
    </BrowserRouter>
  )
}
