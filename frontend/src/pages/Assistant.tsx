import { useState, type FormEvent } from "react";
import { askAi, type ApiError } from "../api";
import { useStreamingAnswer } from "../hooks";

type Mode = "ask" | "chat" | "tools" | "agent";

const HELP: Record<Mode, string> = {
  ask: "Answers from our movie file, with proof (source). Checked before it is shown, so it comes all at once.",
  chat: "Plain chat. The words appear one by one while the model writes.",
  tools: "Can use tools: seats left, price, movie list, customer details (ADMIN only).",
  agent: "Solves a task in several steps using the tools. Slow.",
};

export default function Assistant() {
  const [mode, setMode] = useState<Mode>("ask");
  const [text, setText] = useState("");
  const [answer, setAnswer] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const stream = useStreamingAnswer();

  async function send(e: FormEvent) {
    e.preventDefault();
    setAnswer(null);
    setError(null);
    if (mode === "chat") {
      stream.ask(text);
      return;
    }
    setBusy(true);
    try {
      setAnswer(await askAi(mode, text));
    } catch (err) {
      const x = err as ApiError;
      setError(`${x.message} (${x.code})`);
    } finally {
      setBusy(false);
    }
  }

  const streaming = mode === "chat" && stream.status === "streaming";
  return (
    <>
      <h2>AI assistant</h2>
      <form onSubmit={send} className="card">
        <label>
          Mode
          <select value={mode} onChange={(e) => setMode(e.target.value as Mode)}>
            <option value="ask">Ask the movie file</option>
            <option value="chat">Chat (streaming)</option>
            <option value="tools">Ask with tools</option>
            <option value="agent">Agent (multi-step)</option>
          </select>
        </label>
        <p className="hint">{HELP[mode]}</p>
        <label>
          Your question
          <input value={text} onChange={(e) => setText(e.target.value)} placeholder="Who directed Inception?" />
        </label>
        <div className="row">
          <button disabled={busy || streaming || !text.trim()}>
            {busy ? "Thinking... (can take a minute)" : streaming ? "Writing..." : "Send"}
          </button>
          {streaming && (
            <button type="button" onClick={stream.stop}>
              Stop
            </button>
          )}
        </div>
      </form>
      <div aria-live="polite">
        {mode === "chat" ? (
          <>
            {stream.text && <pre className="answer">{stream.text}</pre>}
            {stream.error && <p className="error" role="alert">{stream.error}</p>}
          </>
        ) : (
          <>
            {answer && <pre className="answer">{answer}</pre>}
            {error && <p className="error" role="alert">{error}</p>}
          </>
        )}
      </div>
    </>
  );
}
