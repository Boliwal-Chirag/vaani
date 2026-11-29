import { ArrowDownLeft, ArrowLeft, ArrowUpRight } from "lucide-react";
import { Link, useParams } from "react-router-dom";
import { MoneyText } from "../components/MoneyText";
import { EmptyState, ErrorState, ListSkeleton, Skeleton } from "../components/states";
import { useCustomer } from "../hooks/queries";
import { formatDay } from "../lib/formatDate";

export default function CustomerDetail() {
  const { id = "" } = useParams();
  const q = useCustomer(id);

  return (
    <div className="mx-auto w-full max-w-lg px-4 pb-10 pt-3 md:max-w-5xl md:px-8 md:pt-8">
      <Link to="/customers" className="tap -ml-2 inline-flex items-center gap-1.5 rounded-xl px-2 text-[16px] font-semibold text-leaf">
        <ArrowLeft className="h-5 w-5" aria-hidden /> Customers
      </Link>

      {q.isPending && <div className="mt-3 space-y-3"><Skeleton className="h-32" /><ListSkeleton rows={4} /></div>}
      {q.isError && <div className="mt-3"><ErrorState error={q.error} onRetry={() => q.refetch()} /></div>}

      {q.data && (
        <div className="mt-3 lg:grid lg:grid-cols-[20rem_minmax(0,1fr)] lg:items-start lg:gap-x-12">
          <div className="slip overflow-hidden lg:sticky lg:top-6">
            <div className="px-5 pb-4 pt-5">
              <h1 className="font-display text-[30px] font-bold leading-tight">{q.data.name}</h1>
            </div>
            <div className={`px-5 pb-5 pt-4 ${q.data.outstandingBalance > 0 ? "bg-brick-light" : "bg-leaf-light"}`}>
              <p className="text-[16px] font-semibold">
                {q.data.outstandingBalance > 0 ? "Owes you" : q.data.outstandingBalance < 0 ? "Advance paid" : "Balance"}
              </p>
              <p className="mt-0.5 font-display text-[44px] font-bold leading-none"><MoneyText amount={q.data.outstandingBalance} tone="owed" /></p>
              {q.data.outstandingBalance === 0 && <p className="mt-1 text-[15px] text-ink-soft">All settled</p>}
            </div>
          </div>

          <div>
            <h2 className="mb-3 mt-8 border-b border-cream-line pb-2 font-display text-[20px] font-bold leading-tight lg:mt-0">Ledger</h2>
            {q.data.ledger.length === 0 ? (
              <EmptyState title="No entries yet" hint="Sales and payments will show up here." />
            ) : (
              <ul className="slip divide-y divide-cream-line">
                {q.data.ledger.map((e) => {
                  const sale = e.type === "SALE";
                  return (
                    <li key={e.id} className="flex items-center gap-3.5 px-4 py-3.5">
                      <span className={`flex h-10 w-10 shrink-0 items-center justify-center rounded-full ${sale ? "bg-brick-light text-brick" : "bg-leaf-light text-leaf"}`} aria-hidden>
                        {sale ? <ArrowUpRight className="h-[18px] w-[18px]" /> : <ArrowDownLeft className="h-[18px] w-[18px]" />}
                      </span>
                      <div className="min-w-0 flex-1">
                        <p className="truncate text-[16px] font-medium">{e.description}</p>
                        <p className="flex gap-2 text-[14px] text-ink-soft">
                          <span>{formatDay(e.date)}</span>
                          <span className="font-semibold">{sale ? "Sale" : "Payment"}</span>
                        </p>
                      </div>
                      <div className="shrink-0 text-right">
                        <p className={`num text-[17px] font-semibold ${sale ? "text-brick" : "text-leaf"}`}>
                          {sale ? "+" : "−"}<MoneyText amount={e.amount} />
                        </p>
                        <p className="text-[14px] text-ink-soft">Balance <MoneyText amount={e.balanceAfter} /></p>
                      </div>
                    </li>
                  );
                })}
              </ul>
            )}
          </div>
        </div>
      )}
    </div>
  );
}
