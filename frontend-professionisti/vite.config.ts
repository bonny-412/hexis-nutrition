import { defineConfig } from 'vitest/config'
import vue from '@vitejs/plugin-vue'
import tailwindcss from '@tailwindcss/vite'
import { fileURLToPath, URL } from 'node:url'

export default defineConfig({
  plugins: [vue(), tailwindcss()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: {
    // Accesso da remoto con un tunnel Cloudflare (`npm run dev:remoto` + `cloudflared tunnel --url
    // http://localhost:5173`): l'indirizzo *.trycloudflare.com cambia a ogni avvio, quindi si ammette il dominio.
    allowedHosts: ['.trycloudflare.com'],
    proxy: {
      // In modalità "remoto" il frontend chiama /api sulla propria origine e Vite lo gira al backend locale:
      // dal telefono "localhost:8080" sarebbe il telefono stesso. Il prefisso /api evita collisioni con le
      // rotte del router (/pazienti, /agenda…) e viene tolto prima di inoltrare.
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true,
        rewrite: (path) => path.replace(/^\/api/, ''),
        configure: (proxy) => {
          // Senza Origin il backend vede una richiesta dalla stessa origine e il CORS (che ammette solo
          // localhost:5173) non la blocca.
          proxy.on('proxyReq', (proxyReq) => proxyReq.removeHeader('origin'))
        },
      },
    },
  },

  test: {
    environment: 'jsdom',
    globals: true,
    clearMocks: true,
    setupFiles: ['./src/test/setup.ts'],
  },
})
