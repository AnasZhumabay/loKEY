import { defineConfig, loadEnv } from 'vite'
import react from '@vitejs/plugin-react'

// В разработке /v1 проксируется на локальный бэкенд (docker compose в ../backend).
// Сборки: сайт на https://app.lo-key.org (Firebase Hosting), API на другом домене.
// Адрес API — из .env.production / .env.staging (VITE_API_BASE), в коде его нет.
export default defineConfig(({ command, mode }) => {
  if (command === 'build' && !loadEnv(mode, process.cwd(), 'VITE_').VITE_API_BASE) {
    throw new Error(`VITE_API_BASE не задан для режима «${mode}» (см. .env.${mode})`)
  }
  return config
})

const config = {
  plugins: [react()],
  server: {
    port: 5173,
    proxy: {
      '/v1': { target: process.env.LOKEY_API ?? 'http://127.0.0.1:8080', changeOrigin: true },
      '/health': { target: process.env.LOKEY_API ?? 'http://127.0.0.1:8080', changeOrigin: true },
    },
  },
  build: { target: 'es2022', sourcemap: false },
}
