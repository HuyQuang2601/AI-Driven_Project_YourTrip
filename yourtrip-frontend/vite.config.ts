import region from '../yourtrip-backend/src/main/resources/default-region.json'
import { defineConfig } from 'vite'

export default defineConfig({
  define: { __REGION__: JSON.stringify(region) },
  esbuild: { jsx: 'automatic' },
  server: { proxy: { '/api': 'http://127.0.0.1:8080' } },
})
