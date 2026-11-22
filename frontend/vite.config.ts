import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'

export default defineConfig({
  define: { global: 'globalThis' },
  plugins: [react(), tailwindcss()],
  server: {
    proxy: {
      '^/api/health$': {
        target: 'http://localhost:8080',
        rewrite: () => '/actuator/health',
      },
      '/api': 'http://localhost:8080',
      '/ws': { target: 'http://localhost:8080', ws: true },
    },
  },
})
