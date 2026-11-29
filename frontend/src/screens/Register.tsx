import { KeyRound, LoaderCircle, Mail, Store } from "lucide-react";
import { useState, type FormEvent } from "react";
import { Link, useNavigate } from "react-router-dom";
import { useAuth } from "../AuthContext";
import { AuthFrame } from "../components/AuthFrame";

export default function Register() {
  const { signUp } = useAuth(); const navigate = useNavigate();
  const [shopName, setShopName] = useState(""); const [email, setEmail] = useState(""); const [password, setPassword] = useState("");
  const [error, setError] = useState(""); const [busy, setBusy] = useState(false);
  const submit = async (event: FormEvent) => {
    event.preventDefault(); setError(""); setBusy(true);
    try { await signUp({ shopName, email, password }); navigate("/", { replace: true }); }
    catch (e) { setError(e instanceof Error ? e.message : "Couldn't create your account. Try again."); }
    finally { setBusy(false); }
  };
  return (
    <AuthFrame title="Create your shop account" subtitle="Your shop gets its own private customers, stock, sales, and reminders."
      footer={<p className="text-center text-[15px] text-ink-soft">Already have an account? <Link className="font-bold text-leaf underline underline-offset-4" to="/login">Sign in</Link></p>}>
      <form className="space-y-4" onSubmit={submit}>
        {error && <p role="alert" className="rounded-xl border border-brick/25 bg-brick-light px-3.5 py-3 text-[15px] font-semibold text-brick">{error}</p>}
        <label className="block"><span className="label">Shop name</span>
          <span className="relative block"><Store className="pointer-events-none absolute left-3.5 top-1/2 h-5 w-5 -translate-y-1/2 text-ink-faint" aria-hidden />
            <input className="field pl-11" autoComplete="organization" required maxLength={80} value={shopName} onChange={(e) => setShopName(e.target.value)} placeholder="e.g. Sharma Kirana Store" /></span>
        </label>
        <label className="block"><span className="label">Your email</span>
          <span className="relative block"><Mail className="pointer-events-none absolute left-3.5 top-1/2 h-5 w-5 -translate-y-1/2 text-ink-faint" aria-hidden />
            <input className="field pl-11" type="email" autoComplete="email" required value={email} onChange={(e) => setEmail(e.target.value)} placeholder="you@example.com" /></span>
        </label>
        <label className="block"><span className="label">Password</span>
          <span className="relative block"><KeyRound className="pointer-events-none absolute left-3.5 top-1/2 h-5 w-5 -translate-y-1/2 text-ink-faint" aria-hidden />
            <input className="field pl-11" type="password" autoComplete="new-password" minLength={10} maxLength={64} required value={password} onChange={(e) => setPassword(e.target.value)} placeholder="At least 10 characters" /></span>
        </label>
        <p className="rounded-xl bg-cream px-3.5 py-3 text-[14px] leading-relaxed text-ink-soft">Your new shop starts empty—no demo sales or balances. Add your own products in Stock after signing up.</p>
        <button className="btn-primary btn-lg w-full" disabled={busy} type="submit">
          {busy && <LoaderCircle className="h-5 w-5 animate-spin" aria-hidden />}{busy ? "Creating your shop…" : "Create shop account"}
        </button>
      </form>
    </AuthFrame>
  );
}
