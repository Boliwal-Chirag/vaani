import { useQueryClient } from "@tanstack/react-query";
import { CalendarPlus, Loader2, RotateCcw, X } from "lucide-react";
import { useState } from "react";
import { toApiError } from "../api/client";
import { advanceDay, resetDemo } from "../api/endpoints";
import { formatDue } from "../lib/formatDate";
import { useChat } from "../state/chat";

/** Dev-only controls for the presentation. Hidden behind ?demo=1 or a long-press on the logo. */
export function DemoPanel({ open, onClose }: { open: boolean; onClose: () => void }) {
  const qc = useQueryClient();
  const { resetChat } = useChat();
  const [busy, setBusy] = useState<"advance" | "reset" | null>(null);
  const [now, setNow] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  if (!open) return null;

  const run = async (kind: "advance" | "reset") => {
    setBusy(kind);
    setError(null);
    try {
      const r = kind === "advance" ? await advanceDay() : await resetDemo();
      setNow(r.now);
      resetChat(); // clear the chat after either action (M6); the due follow-up is re-announced after the refetch
      await qc.invalidateQueries(); // refresh everything, including due tasks
      if (kind === "advance") onClose();
    } catch (e) {
      const err = toApiError(e);
      setError(
        err.code === "NOT_FOUND"
          ? "Demo controls are switched off on the server (the demo profile is not enabled)."
          : err.message,
      );
    } finally {
      setBusy(null);
    }
  };

  return (
    <div className="fixed inset-x-0 top-0 z-50 flex h-[var(--app-h,100dvh)] items-end justify-center md:items-center md:p-6" role="dialog" aria-modal="true" aria-label="Demo controls">
      <button className="absolute inset-0 bg-ink/50" aria-label="Close" onClick={onClose} />
      <div className="pb-safe relative z-10 w-full max-w-lg animate-sheet rounded-t-3xl bg-cream p-5 shadow-2xl md:animate-pop md:rounded-3xl">
        <div className="mb-1 flex items-center justify-between">
          <h2 className="font-display text-[24px] font-bold">Demo controls</h2>
          <button className="tap -mr-2 flex items-center justify-center rounded-full text-ink-soft" onClick={onClose} aria-label="Close"><X className="h-6 w-6" /></button>
        </div>
        <p className="mb-4 text-[15px] text-ink-soft">Presenter tools. They move the shop's clock, they don't change your phone's.</p>
        {now && <p className="mb-3 rounded-xl bg-leaf-light px-3 py-2.5 text-[15px] font-semibold text-leaf-dark">Shop time now: {formatDue(now)}</p>}
        {error && <p role="alert" className="mb-3 rounded-xl bg-brick-light px-3 py-2.5 text-[15px] font-semibold text-brick">{error}</p>}
        <div className="grid gap-2">
          <button className="btn-primary" disabled={busy !== null} onClick={() => run("advance")}>
            {busy === "advance" ? <Loader2 className="h-4 w-4 animate-spin" /> : <CalendarPlus className="h-4 w-4" />} Advance day (+24h)
          </button>
          <button className="btn-ghost" disabled={busy !== null} onClick={() => run("reset")}>
            {busy === "reset" ? <Loader2 className="h-4 w-4 animate-spin" /> : <RotateCcw className="h-4 w-4" />} Reset demo data
          </button>
        </div>
      </div>
    </div>
  );
}
