import { useState, type FormEvent } from "react";
import { askAi, type ApiError } from "../api";

type Mode = "ask" | "tools" | "agent";

const HELP: Record<Mode, string> = {
  ask: "Answers from our movie file, with proof (source).",
  tools: "Can use tools: seats left, price, movie list, customer details (ADMIN only).",
  agent: "Solves a task in several steps using the tools. Slow.",
};

export default function Assistant() {
  const [mode, setMode] = useState<Mode>("ask");
  const [text, setText] = useState("");
  const [answer, setAnswer] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function send(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setAnswer(null);
    setError(null);
    try {
      setAnswer(await askAi(mode, text));
    } catch (err) {
      const x = err as ApiError;
      setError(`${x.message} (${x.code})`);
    } finally {
      setBusy(false);
    }
  }

  return (
    <>
      <h2>AI assistant</h2>
      <form onSubmit={send} className="card">
        <label>
          Mode
          <select value={mode} onChange={(e) => setMode(e.target.value as Mode)}>
            <option value="ask">Ask the movie file</option>
            <option value="tools">Ask with tools</option>
            <option value="agent">Agent (multi-step)</option>
          </select>
        </label>
        <p className="hint">{HELP[mode]}</p>
        <label>
          Your question
          <input value={text} onChange={(e) => setText(e.target.value)} placeholder="Who directed Inception?" />
        </label>
        <button disabled={busy || !text.trim()}>{busy ? "Thinking... (can take a minute)" : "Send"}</button>
      </form>
      {answer && <pre className="answer">{answer}</pre>}
      {error && <p className="error" role="alert">{error}</p>}
    </>
  );
}
