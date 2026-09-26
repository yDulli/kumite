import react from '@vitejs/plugin-react';
import { defineConfig } from 'vite';

// The build goes into build/dist; kumite-paper packs it into the plugin jar under web/.
// `npm run dev` proxies the API to a local test server with web.enabled: true on port 8080.
export default defineConfig({
  plugins: [react()],
  build: {
    outDir: 'build/dist',
    emptyOutDir: true,
    assetsDir: 'assets',
    sourcemap: false,
  },
  server: {
    proxy: {
      '/api': 'http://localhost:8080',
      '/avatar': 'http://localhost:8080',
      '/og': 'http://localhost:8080',
    },
  },
});
