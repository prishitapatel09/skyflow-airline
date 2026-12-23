import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    // Dev proxy: the browser only talks to Vite (5173). Any request starting
    // with /api is forwarded to the Spring Boot backend (8080), so the browser
    // never makes a cross-origin call and we don't need CORS in development.
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
})
