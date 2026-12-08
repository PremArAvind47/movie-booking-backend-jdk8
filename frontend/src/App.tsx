import { Link, Navigate, Route, Routes } from "react-router-dom";
import type { ReactNode } from "react";
import { useAuth } from "./auth";
import Login from "./pages/Login";
import Movies from "./pages/Movies";
import Bookings from "./pages/Bookings";
import Assistant from "./pages/Assistant";

// Only logged-in users may open this page. (The server checks again: this is only for comfort.)
function RequireLogin({ children }: { children: ReactNode }) {
  const { session } = useAuth();
  return session ? <>{children}</> : <Navigate to="/login" replace />;
}

export default function App() {
  const { session, signOut } = useAuth();
  return (
    <>
      <header className="bar">
        <strong>Cinema</strong>
        <nav>
          <Link to="/">Movies</Link>
          {session && <Link to="/bookings">Bookings</Link>}
          {session && <Link to="/assistant">AI assistant</Link>}
        </nav>
        <span className="who">
          {session ? (
            <>
              {session.username} ({session.roles.map((r) => r.replace("ROLE_", "")).join(", ")}){" "}
              <button onClick={signOut}>Log out</button>
            </>
          ) : (
            <Link to="/login">Log in</Link>
          )}
        </span>
      </header>
      <main>
        <Routes>
          <Route path="/" element={<Movies />} />
          <Route path="/login" element={<Login />} />
          <Route path="/bookings" element={<RequireLogin><Bookings /></RequireLogin>} />
          <Route path="/assistant" element={<RequireLogin><Assistant /></RequireLogin>} />
          <Route path="*" element={<p>Page not found.</p>} />
        </Routes>
      </main>
    </>
  );
}
