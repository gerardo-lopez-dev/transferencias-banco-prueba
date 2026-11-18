import react from '@vitejs/plugin-react'
import { defineConfig, loadEnv } from 'vite'

// The browser only talks to the BFF (ADR-019): never to the Java backend.
// BFF_URL comes from frontend/.env (or the process env) and is read only here, by the dev-server
// proxy. The empty prefix lets loadEnv read it without a VITE_ prefix, so it never reaches the bundle.
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '')
  const bffUrl = env.BFF_URL ?? 'http://localhost:3000'

  return {
    plugins: [react()],
    server: {
      proxy: {
        '/api': { target: bffUrl, changeOrigin: false },
        '/bff': { target: bffUrl, changeOrigin: false },
      },
    },
  }
})
