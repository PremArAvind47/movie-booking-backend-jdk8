import { Component, lazy, Suspense, type ReactNode } from "react";
import { Link, Navigate, Route, Routes } from "react-router-dom";
import { useAuth } from "./auth";
import Login from "./pages/Login";
import Movies from "./pages/Movies";
import Bookings from "./pages/Bookings";
// lazy = this page is downloaded only when the user opens it (smaller first load)
const Assistant = lazy(() => import("./pages/Assistant"));

// If a page crashes while drawing, show a message instead of a white screen.
class ErrorBoundary extends Component<{ children: ReactNode }, { failed: boolean }> {
  state = { failed: false };
  static getDerivedStateFromError() {
    return { failed: true };
  }
  render() {
    return this.state.failed ? (
      <p className="error" role="alert">Something went wrong on this page. Please reload.</p>
    ) : (
      this.props.children
    );
  }
}

// Only logged-in users may open this page. (The server checks again: this is only for comfort.)
function RequireLogin({ children }: { children: ReactNode }) {
  const { session } = useAuth();
  return session ? <>{children}</> : <Navigate to="/login" replace />;
}

export default function App() {
  const { session, signOut } = useAuth();
  return (
    <>
      <a className="skip" href="#main">Skip to content</a>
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
      <main id="main">
        <ErrorBoundary>
        <Suspense fallback={<p>Loading...</p>}>
        <Routes>
          <Route path="/" element={<Movies />} />
          <Route path="/login" element={<Login />} />
          <Route path="/bookings" element={<RequireLogin><Bookings /></RequireLogin>} />
          <Route path="/assistant" element={<RequireLogin><Assistant /></RequireLogin>} />
          <Route path="*" element={<p>Page not found.</p>} />
        </Routes>
        </Suspense>
        </ErrorBoundary>
      </main>
    </>
  );
}
