import { ChevronRight, Search } from "lucide-react";
import { useState } from "react";
import { Link } from "react-router-dom";
import { MoneyText } from "../components/MoneyText";
import { Page } from "../components/Page";
import { EmptyState, ErrorState, ListSkeleton } from "../components/states";
import { useCustomers } from "../hooks/queries";

export default function Customers() {
  const q = useCustomers();
  const [term, setTerm] = useState("");
  const list = (q.data ?? []).filter((c) => c.name.toLowerCase().includes(term.trim().toLowerCase()));

  return (
    <Page title="Customers" subtitle="Tap a name to see the khata">
      <div className="relative mb-4">
        <Search className="pointer-events-none absolute left-3.5 top-1/2 h-5 w-5 -translate-y-1/2 text-ink-soft" aria-hidden />
        <input className="field pl-11" placeholder="Search customers" value={term} onChange={(e) => setTerm(e.target.value)} aria-label="Search customers" />
      </div>
      {q.isPending && <ListSkeleton />}
      {q.isError && <ErrorState error={q.error} onRetry={() => q.refetch()} />}
      {q.data && list.length === 0 && <EmptyState title="No customers found" hint={term ? "Try a different name." : "Customers appear after a confirmed sale."} />}
      {list.length > 0 && (
        <ul className="slip divide-y divide-cream-line overflow-hidden">
          {list.map((c) => (
            <li key={c.id}>
              <Link to={`/customers/${c.id}`} className="flex min-h-[72px] items-center gap-3.5 px-4 py-3 active:bg-cream-deep md:hover:bg-cream/70">
                <span className="flex h-11 w-11 shrink-0 items-center justify-center rounded-full bg-leaf-light font-display text-[19px] font-bold text-leaf-dark" aria-hidden>
                  {c.name.charAt(0).toUpperCase()}
                </span>
                <span className="min-w-0 flex-1 truncate text-[17px] font-medium">{c.name}</span>
                <span className="text-right leading-tight">
                  <MoneyText amount={c.outstandingBalance} tone="owed" className="text-[17px]" />
                  {c.outstandingBalance > 0 && <span className="block text-[14px] text-ink-soft">owes you</span>}
                  {c.outstandingBalance === 0 && <span className="block text-[14px] text-ink-soft">Settled</span>}
                </span>
                <ChevronRight className="h-4 w-4 shrink-0 text-ink-faint" aria-hidden />
              </Link>
            </li>
          ))}
        </ul>
      )}
    </Page>
  );
}
