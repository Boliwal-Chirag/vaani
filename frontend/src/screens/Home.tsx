import { AlertTriangle, BellRing, ChevronRight, Mic } from "lucide-react";
import { Link } from "react-router-dom";
import { MoneyText } from "../components/MoneyText";
import { Page, Section } from "../components/Page";
import { EmptyState, ErrorState, ListSkeleton, Skeleton } from "../components/states";
import { useDashboard, useSales } from "../hooks/queries";
import { formatDay } from "../lib/formatDate";
import { formatNumber } from "../lib/formatINR";

/**
 * Phone: one column, in reading order (speak, due, summary, who owes, low stock, recent sales).
 * Desktop (lg): two columns. The wrappers use `contents` on phones so the `order-*` classes interleave
 * the two groups; from lg they become real blocks and the order classes no longer apply.
 */
export default function Home() {
  const dash = useDashboard();
  const sales = useSales();

  return (
    <Page wide title="Namaste" subtitle="Here is how your shop is doing">
      <div className="flex flex-col lg:grid lg:grid-cols-2 lg:items-start lg:gap-x-12">
        <div className="contents lg:block">
          <Link to="/assistant" className="order-1 flex items-center gap-4 rounded-2xl bg-leaf p-4 text-white active:bg-leaf-dark">
            <span className="flex h-14 w-14 shrink-0 items-center justify-center rounded-full bg-saffron text-ink"><Mic className="h-7 w-7" aria-hidden /></span>
            <span className="min-w-0 flex-1">
              <span className="block font-display text-[21px] font-bold leading-tight">Tap and speak</span>
              <span className="mt-0.5 block text-[15px] text-white/85">“Rahul ko 5 rice bag becha…”</span>
            </span>
            <ChevronRight className="h-5 w-5 text-white/80" aria-hidden />
          </Link>

          {dash.isPending && <div className="order-3 mt-5 space-y-3"><Skeleton className="h-24" /><Skeleton className="h-24" /></div>}
          {dash.isError && <div className="order-3 mt-5"><ErrorState error={dash.error} onRetry={() => dash.refetch()} /></div>}

          {dash.data && dash.data.dueTaskCount > 0 && (
            <Link to="/tasks" className="order-2 mt-4 flex items-center gap-3 rounded-2xl border border-saffron/50 bg-saffron-light px-4 py-3.5 text-saffron-dark">
              <BellRing className="h-5 w-5 shrink-0" aria-hidden />
              <span className="flex-1 text-[16px] font-bold">
                {dash.data.dueTaskCount} {dash.data.dueTaskCount === 1 ? "task is" : "tasks are"} due now
              </span>
              <ChevronRight className="h-5 w-5" aria-hidden />
            </Link>
          )}

          {dash.data && (
            <div className="slip order-3 mt-4 overflow-hidden">
              <div className="grid grid-cols-2 divide-x divide-cream-line">
                <div className="px-4 py-4">
                  <p className="text-[15px] text-ink-soft">Today's sales</p>
                  <p className="mt-0.5 font-display text-[30px] font-bold leading-tight"><MoneyText amount={dash.data.todaySales} /></p>
                </div>
                <div className="px-4 py-4">
                  <p className="text-[15px] text-ink-soft">Collected today</p>
                  <p className="mt-0.5 font-display text-[30px] font-bold leading-tight"><MoneyText amount={dash.data.todayCollected} /></p>
                </div>
              </div>
              <div className="double-rule" />
              <div className="flex items-end justify-between gap-3 bg-brick-light px-4 py-4">
                <p className="text-[16px] font-semibold leading-tight">Total outstanding<br /><span className="font-normal text-ink-soft">(udhaar)</span></p>
                <p className="font-display text-[34px] font-bold leading-none text-brick"><MoneyText amount={dash.data.totalOutstanding} className="text-brick" /></p>
              </div>
            </div>
          )}

          <Section title="Recent sales" className="order-6">
            {sales.isPending && <ListSkeleton rows={3} />}
            {sales.isError && <ErrorState error={sales.error} onRetry={() => sales.refetch()} />}
            {sales.data && sales.data.length === 0 && <EmptyState title="No sales yet" hint="Record one by voice." />}
            {sales.data && sales.data.length > 0 && (
              <ul className="slip divide-y divide-cream-line">
                {sales.data.slice(0, 4).map((s) => (
                  <li key={s.id} className="flex items-center justify-between gap-4 px-4 py-3.5">
                    <div className="min-w-0">
                      <p className="truncate text-[17px] font-medium">{s.customerName}</p>
                      <p className="truncate text-[14px] text-ink-soft">{s.items.map((i) => `${i.quantity} × ${i.productName}`).join(", ")}</p>
                      <p className="text-[14px] text-ink-soft">{formatDay(s.date)}</p>
                    </div>
                    <div className="shrink-0 text-right">
                      <MoneyText amount={s.totalAmount} className="text-[17px] font-semibold" />
                      {s.balanceAmount > 0 && <p className="text-[14px] font-semibold text-brick"><MoneyText amount={s.balanceAmount} /> due</p>}
                    </div>
                  </li>
                ))}
              </ul>
            )}
          </Section>
        </div>

        <div className="contents lg:block">
          {dash.data && (
            <>
              <Section title="Who owes you" className="order-4 lg:mt-0" right={<Link to="/customers" className="text-[15px] font-semibold text-leaf underline-offset-4 hover:underline">All customers</Link>}>
                {dash.data.topDebtors.length === 0 ? (
                  <EmptyState title="Nobody owes you" hint="Every customer is settled." />
                ) : (
                  <ul className="slip divide-y divide-cream-line">
                    {dash.data.topDebtors.map((c) => (
                      <li key={c.id}>
                        <Link to={`/customers/${c.id}`} className="tap flex min-h-[60px] items-center justify-between gap-3 px-4 py-3 active:bg-cream-deep">
                          <span className="min-w-0 truncate text-[17px] font-medium">{c.name}</span>
                          <span className="flex shrink-0 items-center gap-2">
                            <MoneyText amount={c.outstandingBalance} tone="owed" className="text-[17px]" />
                            <ChevronRight className="h-4 w-4 text-ink-faint" aria-hidden />
                          </span>
                        </Link>
                      </li>
                    ))}
                  </ul>
                )}
              </Section>

              <Section title="Running low" className="order-5" right={<Link to="/stock" className="text-[15px] font-semibold text-leaf underline-offset-4 hover:underline">All stock</Link>}>
                {dash.data.lowStock.length === 0 ? (
                  <EmptyState title="Stock looks fine" hint="Nothing is below its alert level." />
                ) : (
                  <ul className="slip divide-y divide-cream-line">
                    {dash.data.lowStock.map((p) => (
                      <li key={p.id} className="flex min-h-[60px] items-center justify-between gap-3 px-4 py-3">
                        <span className="flex min-w-0 items-center gap-2.5">
                          <AlertTriangle className="h-[18px] w-[18px] shrink-0 text-saffron-dark" aria-hidden />
                          <span className="truncate text-[17px] font-medium">{p.name}</span>
                        </span>
                        <span className="num shrink-0 text-[16px] font-bold text-brick">{formatNumber(p.currentStock)} {p.unit} left</span>
                      </li>
                    ))}
                  </ul>
                )}
              </Section>
            </>
          )}
        </div>
      </div>
    </Page>
  );
}
