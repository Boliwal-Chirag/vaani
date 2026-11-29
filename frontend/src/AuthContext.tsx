import { useQueryClient } from "@tanstack/react-query";
import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from "react";
import { API_BASE_URL } from "./api/client";
import { readSession, writeSession, type AuthSession } from "./authSession";

interface Credentials { email: string; password: string }
interface Registration extends Credentials { shopName: string }
interface AuthContextValue {
  session: AuthSession | null;
  signIn: (input: Credentials) => Promise<void>;
  signUp: (input: Registration) => Promise<void>;
  signOut: () => void;
}

const AuthContext = createContext<AuthContextValue | null>(null);

async function authRequest(path: string, body: object): Promise<AuthSession> {
  const response = await fetch(`${API_BASE_URL}/auth/${path}`, {
    method: "POST", headers: { Accept: "application/json", "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
  const data = await response.json().catch(() => null);
  if (!response.ok) throw new Error(data?.error?.message ?? "We couldn't sign you in. Please try again.");
  return data as AuthSession;
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<AuthSession | null>(readSession);
  const queryClient = useQueryClient();
  const accept = useCallback((value: AuthSession) => {
    queryClient.clear();
    writeSession(value);
    setSession(value);
  }, [queryClient]);
  const signIn = useCallback(async (input: Credentials) => accept(await authRequest("login", input)), [accept]);
  const signUp = useCallback(async (input: Registration) => accept(await authRequest("register", input)), [accept]);
  const signOut = useCallback(() => {
    queryClient.clear(); writeSession(null); setSession(null);
  }, [queryClient]);

  useEffect(() => {
    window.addEventListener("vaani:unauthorized", signOut);
    return () => window.removeEventListener("vaani:unauthorized", signOut);
  }, [signOut]);

  const value = useMemo(() => ({ session, signIn, signUp, signOut }), [session, signIn, signUp, signOut]);
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const value = useContext(AuthContext);
  if (!value) throw new Error("useAuth must be inside AuthProvider");
  return value;
}
