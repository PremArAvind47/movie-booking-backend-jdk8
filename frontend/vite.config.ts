import { defineConfig } from "vitest/config";
import react from "@vitejs/plugin-react";

// The browser calls /api/... on the Vite server (port 5173).
// Vite forwards it to the gateway (port 8080). Same origin for the browser = no CORS problem.
export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy: {
      "/api": { target: process.env.GATEWAY_URL ?? "http://localhost:8080", changeOrigin: true },
    },
  },
  test: { environment: "jsdom", globals: true, setupFiles: "./src/test-setup.ts" },
});
