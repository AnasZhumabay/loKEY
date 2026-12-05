// Миниатюры фото: расшифровываются в памяти, по две за раз, только для небольших картинок.
// При закрытии кейса все blob-URL отзываются (clearThumbs), чтобы открытые данные не задерживались.
import { useEffect, useState } from 'react'
import { vault, VaultFile } from '../lib/vault'

const cache = new Map<string, { url: string; caseID: string }>()
const pending = new Map<string, Promise<string | null>>()
const queue: (() => void)[] = []
let running = 0
const MAX_THUMB_BYTES = 6 * 1024 * 1024

function schedule<T>(job: () => Promise<T>): Promise<T> {
  return new Promise((resolve, reject) => {
    const run = () => { running++; job().then(resolve, reject).finally(() => { running--; queue.shift()?.() }) }
    if (running < 2) run(); else queue.push(run)
  })
}

const mime = (k: string) => (k === 'png' ? 'image/png' : 'image/jpeg')
export const isImage = (k: string) => k === 'jpg' || k === 'png'

export function useThumb(f: VaultFile): string | null {
  const key = `${f.id}:${+f.updatedAt}`
  const [url, setUrl] = useState<string | null>(cache.get(key)?.url ?? null)
  useEffect(() => {
    if (!isImage(f.kind) || f.bytes > MAX_THUMB_BYTES || f.sealed || !vault.isUnlocked(f.caseID)) return
    const hit = cache.get(key)
    if (hit) { setUrl(hit.url); return }
    let alive = true
    let p = pending.get(key)
    if (!p) {
      p = schedule(async () => {
        try {
          const { data } = await vault.openFile(f.id)
          const u = URL.createObjectURL(new Blob([data as BlobPart], { type: mime(f.kind) }))
          cache.set(key, { url: u, caseID: f.caseID })
          return u
        } catch { return null } finally { pending.delete(key) }
      })
      pending.set(key, p)
    }
    p.then((u) => { if (alive) setUrl(u) })
    return () => { alive = false }
  }, [key, f.kind, f.bytes, f.sealed, f.caseID, f.id])
  return url
}

export function clearThumbs(caseID?: string) {
  for (const [k, v] of cache) if (!caseID || v.caseID === caseID) { URL.revokeObjectURL(v.url); cache.delete(k) }
}
