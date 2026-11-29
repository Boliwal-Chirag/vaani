import { AlertCircle, Inbox, RefreshCw } from "lucide-react";
import type { ReactNode } from "react";
import { toApiError } from "../api/client";

export function Skeleton({ className = "" }: { className?: string }) {
  return <div className={`animate-pulse rounded-xl bg-cream-deep ${className}`} aria-hidden />;
}

export function ListSkeleton({ rows = 5 }: { rows?: number }) {
  return (
    <div className="space-y-2.5" role="status" aria-label="Loading">
      {Array.from({ length: rows }).map((_, i) => (
        <Skeleton key={i} className="h-[68px]" />
      ))}
    </div>
  );
}

export function ErrorState({ error, onRetry }: { error: unknown; onRetry: () => void }) {
  const e = toApiError(error);
  return (
    <div className="flex flex-col items-center gap-3 rounded-2xl border border-brick/30 bg-brick-light p-6 text-center" role="alert">
      <AlertCircle className="h-8 w-8 text-brick" aria-hidden />
      <p className="text-[16px] font-semibold text-brick">{e.message}</p>
      <button className="btn-primary" onClick={onRetry}>
        <RefreshCw className="h-4 w-4" aria-hidden /> Try again
      </button>
    </div>
  );
}

export function EmptyState({ title, hint, children }: { title: string; hint?: string; children?: ReactNode }) {
  return (
    <div className="flex flex-col items-center gap-1.5 rounded-2xl border-[1.5px] border-dashed border-cream-line bg-white/50 px-6 py-9 text-center">
      <Inbox className="mb-1 h-7 w-7 text-ink-faint" aria-hidden />
      <p className="font-display text-[19px] font-bold">{title}</p>
      {hint && <p className="max-w-xs text-[15px] text-ink-soft">{hint}</p>}
      {children}
    </div>
  );
}
