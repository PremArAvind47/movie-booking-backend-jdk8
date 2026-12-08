import { createContext, useContext, useEffect, useState, type ReactNode } from "react";
import { loadSession, saveSession, setUnauthorizedHandler, type Session } from "./api";

type AuthValue = {
  session: Session | null;
  isAdmin: boolean;
  signIn: (s: Session) => void;
  signOut: () => void;
};

const AuthContext = createContext<AuthValue | null>(null);

// Keeps "who is logged in" in one place so every page can read it.
export function AuthProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<Session | null>(loadSession());

  const signIn = (s: Session) => {
    saveSession(s);
    setSession(s);
  };
  const signOut = () => {
    saveSession(null);
    setSession(null);
  };

  // Token expired (after 15 min) -> the server answers 401 -> we log out.
  useEffect(() => setUnauthorizedHandler(signOut), []);

  const isAdmin = !!session?.roles.includes("ROLE_ADMIN") || !!session?.roles.includes("ADMIN");
  return <AuthContext.Provider value={{ session, isAdmin, signIn, signOut }}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthValue {
  const value = useContext(AuthContext);
  if (!value) throw new Error("useAuth must be used inside AuthProvider");
  return value;
}
