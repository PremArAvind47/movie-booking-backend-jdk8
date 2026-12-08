// All calls to the backend live here. Pages never use fetch directly.

export type ApiError = {
  status: number;
  code: string;
  message: string;
  requestId?: string;
};

export type Movie = { id: number; title: string; price: number; freeSeats: number };

export type Booking = {
  id: string;
  customerId: string;
  movieId: number;
  movieTitle: string;
  seats: number;
  amount: number;
  status: "CONFIRMED" | "PAYMENT_DECLINED" | "FAILED" | "NEEDS_ATTENTION";
  reason: string | null;
  createdAt: string;
};

export type Session = { token: string; username: string; roles: string[] };

const KEY = "cinema.session";

// sessionStorage = the login is forgotten when the tab is closed.
export function loadSession(): Session | null {
  try {
    const text = sessionStorage.getItem(KEY);
    return text ? (JSON.parse(text) as Session) : null;
  } catch {
    return null;
  }
}

export function saveSession(session: Session | null) {
  try {
    if (session) sessionStorage.setItem(KEY, JSON.stringify(session));
    else sessionStorage.removeItem(KEY);
  } catch {
    /* storage blocked: the login just lasts until the page reloads */
  }
}

// The token is a JWT: header.payload.signature. The payload is only base64 text, so the
// browser can READ the roles (to show or hide buttons). It can NOT trust them: the server checks.
export function decodeToken(token: string): { sub: string; roles: string[] } {
  const payload = token.split(".")[1].replace(/-/g, "+").replace(/_/g, "/");
  const json = JSON.parse(atob(payload));
  return { sub: json.sub, roles: json.roles ?? [] };
}

// Turn any failed answer into the same ApiError shape.
async function toApiError(res: Response): Promise<ApiError> {
  try {
    const body = await res.json();
    return {
      status: res.status,
      code: body.code ?? "ERROR",
      message: body.message ?? res.statusText,
      requestId: body.requestId,
    };
  } catch {
    return { status: res.status, code: "ERROR", message: res.statusText || "Request failed" };
  }
}

let onUnauthorized: () => void = () => {};
// App registers a function here: a 401 on a logged-in call = token expired -> go to login.
export function setUnauthorizedHandler(fn: () => void) {
  onUnauthorized = fn;
}

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const session = loadSession();
  const headers = new Headers(init.headers);
  if (init.body && !(init.body instanceof FormData)) headers.set("Content-Type", "application/json");
  if (session) headers.set("Authorization", `Bearer ${session.token}`);

  let res: Response;
  try {
    res = await fetch(path, { ...init, headers });
  } catch {
    throw { status: 0, code: "NETWORK", message: "Cannot reach the server. Is the gateway running?" } as ApiError;
  }
  if (!res.ok) {
    const error = await toApiError(res);
    if (res.status === 401 && session) onUnauthorized();
    throw error;
  }
  const text = await res.text();
  if (!text) return undefined as T;
  try {
    return JSON.parse(text) as T;
  } catch {
    return text as T; // the AI endpoints answer with plain text
  }
}

export async function login(username: string, password: string): Promise<Session> {
  const data = await request<{ token: string }>("/api/v1/auth/login", {
    method: "POST",
    body: JSON.stringify({ username, password }),
  });
  const info = decodeToken(data.token);
  return { token: data.token, username: info.sub, roles: info.roles };
}

export const getMovies = () => request<Movie[]>("/api/v1/movies");

export const createBooking = (movieId: number, seats: number) =>
  request<Booking>("/api/v1/bookings", { method: "POST", body: JSON.stringify({ movieId, seats }) });

export const getBooking = (id: string) => request<Booking>(`/api/v1/bookings/${encodeURIComponent(id)}`);

export const listBookings = () => request<Booking[]>("/api/v1/bookings");

// AI answers can be plain text or JSON; the backend gives text for /ask, /tools, /agent, /chat.
export async function askAi(kind: "ask" | "tools" | "agent", text: string): Promise<string> {
  const param = kind === "ask" ? "question" : kind === "tools" ? "question" : "task";
  const raw = await request<unknown>(`/api/v1/ai/${kind}?${param}=${encodeURIComponent(text)}`);
  return typeof raw === "string" ? raw : JSON.stringify(raw, null, 2);
}

// ---- Streaming (Server-Sent Events) ----
// The server sends: "data:piece\n\n" for every piece of the answer.
// A network read can cut a message in the middle, so we keep the unfinished part (rest).
export function parseSse(buffer: string): { pieces: string[]; rest: string } {
  const parts = buffer.replace(/\r\n/g, "\n").split("\n\n");
  const rest = parts.pop() ?? ""; // the last part may be unfinished
  const pieces = parts.map((event) =>
    event
      .split("\n")
      .filter((line) => line.startsWith("data:"))
      .map((line) => line.slice(5)) // only remove "data:" (a piece may start with a space)
      .join("\n"),
  );
  return { pieces, rest };
}

// EventSource cannot send an Authorization header, so we use fetch and read the body piece by piece.
export async function streamAi(question: string, onPiece: (piece: string) => void, signal?: AbortSignal) {
  const session = loadSession();
  const headers = new Headers();
  if (session) headers.set("Authorization", `Bearer ${session.token}`);
  let res: Response;
  try {
    res = await fetch(`/api/v1/ai/stream?question=${encodeURIComponent(question)}`, { headers, signal });
  } catch (e) {
    if ((e as Error).name === "AbortError") return;
    throw { status: 0, code: "NETWORK", message: "Cannot reach the server. Is the gateway running?" } as ApiError;
  }
  if (!res.ok) {
    const error = await toApiError(res);
    if (res.status === 401 && session) onUnauthorized();
    throw error;
  }
  const reader = res.body!.getReader();
  const decoder = new TextDecoder();
  let buffer = "";
  try {
    for (;;) {
      const { done, value } = await reader.read();
      if (done) break;
      buffer += decoder.decode(value, { stream: true });
      const { pieces, rest } = parseSse(buffer);
      buffer = rest;
      pieces.forEach(onPiece);
    }
  } catch (e) {
    if ((e as Error).name === "AbortError") return;
    throw { status: 0, code: "STREAM_BROKEN", message: "The answer stopped in the middle." } as ApiError;
  }
}
