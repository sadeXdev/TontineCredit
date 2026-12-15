import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'

export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: {
    port: 5173,
    proxy: {
      // Same origin for the browser: no CORS, and the SameSite=Strict refresh cookie just works
      '/api': { target: 'http://localhost:8080', changeOrigin: false },
      '/r': { target: 'http://localhost:8080', changeOrigin: false },
    },
  },
})