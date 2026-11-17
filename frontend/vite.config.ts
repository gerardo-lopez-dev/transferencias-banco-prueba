import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// The browser only talks to the BFF (ADR-019): never to the Java backend.
const bffUrl = process.env.BFF_URL ?? 'http://localhost:3000'

export default defineConfig({
  plugins: [react()],
  server: {
    proxy: {
      '/api': { target: bffUrl, changeOrigin: false },
      '/bff': { target: bffUrl, changeOrigin: false },
    },
  },
})
