# Cinema frontend (React + Vite + TypeScript)

Run (backend must run first: `bash microservices/scripts/run-local.sh`, Ollama for the AI page):
```
cd frontend
npm install
npm run dev      # http://localhost:5173
npm test         # 19 tests (unit + component tests)
npm run build    # type check + production build
```
The browser calls `/api/...` on port 5173. Vite forwards it to the gateway (port 8080), see `vite.config.ts`.
Set `GATEWAY_URL` to use another gateway address.

Files: `src/api.ts` (all backend calls, token, errors, SSE stream), `src/auth.tsx` (who is logged in),
`src/hooks.ts` (React Query hooks + streaming hook with useReducer), `src/App.tsx` (menu, routes, guard, error boundary, lazy page),
`src/pages/` (Login, Movies, Bookings, Assistant, each with forms checked by zod).
Docker: `Dockerfile` + `nginx.conf.template` (nginx serves the build and forwards /api to the gateway); service `frontend` in `microservices/docker-compose.yml` (port 3000). Only `docker compose config` was run.
Demo users: user/user123, ravi/ravi123, admin/admin123.

Gaps: token kept in sessionStorage (a script injected into the page could read it); no CORS setup,
so a production build needs the same origin as the gateway or CORS on the gateway; no refresh of the token (401 = log in again).
