# Cinema frontend (React + Vite + TypeScript)

Run (backend must run first: `bash microservices/scripts/run-local.sh`, Ollama for the AI page):
```
cd frontend
npm install
npm run dev      # http://localhost:5173
npm test         # 2 unit tests
npm run build    # type check + production build
```
The browser calls `/api/...` on port 5173. Vite forwards it to the gateway (port 8080), see `vite.config.ts`.
Set `GATEWAY_URL` to use another gateway address.

Files: `src/api.ts` (all backend calls, token, errors), `src/auth.tsx` (who is logged in),
`src/App.tsx` (menu + routes), `src/pages/` (Login, Movies, Bookings, Assistant).
Demo users: user/user123, ravi/ravi123, admin/admin123.

Gaps: token kept in sessionStorage (a script injected into the page could read it); no CORS setup,
so a production build needs the same origin as the gateway or CORS on the gateway; no refresh of the token (401 = log in again).
