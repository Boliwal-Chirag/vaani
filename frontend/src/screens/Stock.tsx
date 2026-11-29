import { Search, TriangleAlert } from "lucide-react";
import { useState } from "react";
import { MoneyText } from "../components/MoneyText";
import { Page } from "../components/Page";
import { EmptyState, ErrorState, ListSkeleton } from "../components/states";
import { useProducts } from "../hooks/queries";
import { formatNumber } from "../lib/formatINR";

export default function Stock() {
  const q = useProducts();
  const [term, setTerm] = useState("");
  const list = (q.data ?? []).filter((p) => p.name.toLowerCase().includes(term.trim().toLowerCase()));
  const lowCount = (q.data ?? []).filter((p) => p.isLowStock).length;

  return (
    <Page title="Stock" subtitle={q.data ? (lowCount ? `${lowCount} item${lowCount > 1 ? "s" : ""} running low` : "Everything is well stocked") : undefined}>
      <div className="relative mb-4">
        <Search className="pointer-events-none absolute left-3.5 top-1/2 h-5 w-5 -translate-y-1/2 text-ink-soft" aria-hidden />
        <input className="field pl-11" placeholder="Search products" value={term} onChange={(e) => setTerm(e.target.value)} aria-label="Search products" />
      </div>
      {q.isPending && <ListSkeleton rows={6} />}
      {q.isError && <ErrorState error={q.error} onRetry={() => q.refetch()} />}
      {q.data && list.length === 0 && <EmptyState title="No products found" hint="Try a different name." />}
      {list.length > 0 && (
        <ul className="slip divide-y divide-cream-line overflow-hidden">
          {list.map((p) => (
            <li
              key={p.id}
              className={`flex min-h-[80px] items-center justify-between gap-4 px-4 py-3 ${p.isLowStock ? "bg-brick-light/50 shadow-[inset_5px_0_0_0_#B0301F]" : ""}`}
            >
              <div className="min-w-0">
                <p className="truncate text-[17px] font-medium">{p.name}</p>
                <p className="text-[15px] text-ink-soft"><MoneyText amount={p.price} /> per {p.unit}</p>
                <p className="text-[14px] text-ink-soft">Alert below {formatNumber(p.lowStockThreshold)}</p>
              </div>
              <div className="shrink-0 text-right">
                <p className={`num font-display text-[28px] font-bold leading-none ${p.isLowStock ? "text-brick" : "text-ink"}`}>
                  {formatNumber(p.currentStock)} <span className="font-sans text-[15px] font-medium text-ink-soft">{p.unit}</span>
                </p>
                {p.isLowStock ? (
                  <span className="mt-1.5 inline-flex items-center gap-1 rounded-full bg-brick px-2.5 py-0.5 text-[14px] font-bold text-white">
                    <TriangleAlert className="h-3.5 w-3.5" aria-hidden /> Low stock
                  </span>
                ) : (
                  <span className="mt-1 block text-[14px] text-ink-soft">in stock</span>
                )}
              </div>
            </li>
          ))}
        </ul>
      )}
    </Page>
  );
}
