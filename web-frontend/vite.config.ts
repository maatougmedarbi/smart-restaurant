declare const process: { env: Record<string, string | undefined> };
import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

// In development (npm run dev), API calls go to the running gateway, so no CORS is needed.
// In Docker the built files are served by nginx behind the same gateway (same origin).
const gateway = process.env.GATEWAY_URL ?? 'http://localhost:8080';

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy: {
      '/api': gateway,
      '/bff': gateway,
      '/ws': gateway,
      '/healthz': gateway,
    },
  },
});
