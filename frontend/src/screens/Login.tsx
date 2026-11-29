import { KeyRound, LoaderCircle, Mail } from "lucide-react";
import { useState, type FormEvent } from "react";
import { Link, useLocation, useNavigate } from "react-router-dom";
import { useAuth } from "../AuthContext";
import { AuthFrame } from "../components/AuthFrame";

export default function Login() {
  const { signIn } = useAuth(); const navigate = useNavigate(); const location = useLocation();
  const [email, setEmail] = useState(""); const [password, setPassword] = useState("");
  const [error, setError] = useState(""); const [busy, setBusy] = useState(false);
  const submit = async (event: FormEvent) => {
    event.preventDefault(); setError(""); setBusy(true);
    try { await signIn({ email, password }); navigate(location.state?.from?.pathname ?? "/", { replace: true }); }
    catch (e) { setError(e instanceof Error ? e.message : "Couldn't sign in. Try again."); }
    finally { setBusy(false); }
  };
  return (
    <AuthFrame title="Welcome back" subtitle="Sign in to pick up where your shop left off."
      footer={<p className="text-center text-[15px] text-ink-soft">New to VAANI? <Link className="font-bold text-leaf underline underline-offset-4" to="/register">Create your shop account</Link></p>}>
      <form className="space-y-4" onSubmit={submit}>
        {error && <p role="alert" className="rounded-xl border border-brick/25 bg-brick-light px-3.5 py-3 text-[15px] font-semibold text-brick">{error}</p>}
        <label className="block"><span className="label">Email address</span>
          <span className="relative block"><Mail className="pointer-events-none absolute left-3.5 top-1/2 h-5 w-5 -translate-y-1/2 text-ink-faint" aria-hidden />
            <input className="field pl-11" type="email" autoComplete="email" required value={email} onChange={(e) => setEmail(e.target.value)} placeholder="you@example.com" /></span>
        </label>
        <label className="block"><span className="label">Password</span>
          <span className="relative block"><KeyRound className="pointer-events-none absolute left-3.5 top-1/2 h-5 w-5 -translate-y-1/2 text-ink-faint" aria-hidden />
            <input className="field pl-11" type="password" autoComplete="current-password" required value={password} onChange={(e) => setPassword(e.target.value)} placeholder="Enter your password" /></span>
        </label>
        <button className="btn-primary btn-lg w-full" disabled={busy} type="submit">
          {busy && <LoaderCircle className="h-5 w-5 animate-spin" aria-hidden />}{busy ? "Signing in…" : "Sign in to VAANI"}
        </button>
      </form>
    </AuthFrame>
  );
}
