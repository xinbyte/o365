import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

// Served behind Spring Boot at /app in production.
export default defineConfig({
  plugins: [react()],
  base: '/app/',
  server: {
    port: 5173,
    proxy: { '/api': 'http://localhost:9527' },
  },
  preview: { port: 4173 },
  build: { outDir: 'dist', sourcemap: false },
})
