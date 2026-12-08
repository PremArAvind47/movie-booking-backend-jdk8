import { useState, type FormEvent } from "react";
import { useNavigate } from "react-router-dom";
import { login, type ApiError } from "../api";
import { useAuth } from "../auth";

export default function Login() {
  const { signIn } = useAuth();
  const navigate = useNavigate();
  const [username, setUsername] = useState("user");
  const [password, setPassword] = useState("user123");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(e: FormEvent) {
    e.preventDefault(); // do not reload the page
    setBusy(true);
    setError(null);
    try {
      signIn(await login(username, password));
      navigate("/");
    } catch (err) {
      setError((err as ApiError).message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <form onSubmit={submit} className="card narrow">
      <h2>Log in</h2>
      <label>
        Username
        <input value={username} onChange={(e) => setUsername(e.target.value)} />
      </label>
      <label>
        Password
        <input type="password" value={password} onChange={(e) => setPassword(e.target.value)} />
      </label>
      <button disabled={busy}>{busy ? "Please wait..." : "Log in"}</button>
      {error && <p className="error" role="alert">{error}</p>}
      <p className="hint">Demo users: user/user123, ravi/ravi123, admin/admin123</p>
    </form>
  );
}
