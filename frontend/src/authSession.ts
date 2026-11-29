export interface AuthAccount {
  id: string;
  email: string;
  businessId: string;
  shopName: string;
}

export interface AuthSession {
  accessToken: string;
  tokenType: "Bearer";
  expiresIn: number;
  account: AuthAccount;
}

const SESSION_KEY = "vaani-session";

export function readSession(): AuthSession | null {
  try {
    const raw = sessionStorage.getItem(SESSION_KEY);
    if (!raw) return null;
    const value = JSON.parse(raw) as AuthSession;
    return value?.accessToken && value?.account?.businessId ? value : null;
  } catch { return null; }
}

export function writeSession(session: AuthSession | null) {
  try {
    if (session) sessionStorage.setItem(SESSION_KEY, JSON.stringify(session));
    else sessionStorage.removeItem(SESSION_KEY);
  } catch { /* the current tab can still use an in-memory session */ }
}
