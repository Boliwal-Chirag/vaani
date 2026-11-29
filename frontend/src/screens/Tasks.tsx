import { useMutation, useQueryClient } from "@tanstack/react-query";
import { Banknote, Bell, Check, Clock, Loader2, MessageCircle, PhoneCall, User } from "lucide-react";
import { useState } from "react";
import { useNavigate } from "react-router-dom";
import { toApiError } from "../api/client";
import { completeTask } from "../api/endpoints";
import type { Task, TaskType } from "../api/types";
import { MoneyText } from "../components/MoneyText";
import { Page } from "../components/Page";
import { EmptyState, ErrorState, ListSkeleton } from "../components/states";
import { useCustomers, useDueTasks, useTasks } from "../hooks/queries";
import { formatDue } from "../lib/formatDate";
import { useChat } from "../state/chat";

const ICON: Record<TaskType, typeof Bell> = { SUPPLIER_CALL: PhoneCall, PAYMENT_FOLLOWUP: Banknote, GENERAL: Bell };

export default function Tasks() {
  const [status, setStatus] = useState<"PENDING" | "DONE">("PENDING");
  const q = useTasks(status);
  const due = useDueTasks();
  const customers = useCustomers();
  const { askTask } = useChat();
  const nav = useNavigate();
  const qc = useQueryClient();
  const [rowError, setRowError] = useState<Record<string, string>>({});

  // "Due" is decided by the backend clock via GET /tasks/due, never the browser clock.
  const dueIds = new Set((due.data ?? []).map((t) => t.id));
  const nameOf = (id: string | null) => customers.data?.find((c) => c.id === id)?.name;

  const complete = useMutation({
    mutationFn: (id: string) => completeTask(id),
    onSuccess: () => { qc.invalidateQueries(); },
    onError: (e, id) => setRowError((m) => ({ ...m, [id]: toApiError(e).message })),
  });

  const act = (t: Task) => {
    if (t.type === "PAYMENT_FOLLOWUP") { askTask(t); nav("/assistant"); }
    else { setRowError((m) => ({ ...m, [t.id]: "" })); complete.mutate(t.id); }
  };

  return (
    <Page title="Tasks" subtitle="Reminders VAANI created for you">
      <div className="mb-5 grid grid-cols-2 gap-1 rounded-2xl bg-cream-deep p-1" role="tablist" aria-label="Task status">
        {(["PENDING", "DONE"] as const).map((s) => (
          <button
            key={s} role="tab" aria-selected={status === s}
            onClick={() => setStatus(s)}
            className={`tap min-h-[48px] rounded-xl text-[16px] font-semibold transition-colors ${status === s ? "bg-white text-leaf-dark shadow-sm ring-1 ring-cream-line" : "text-ink-soft"}`}
          >{s === "PENDING" ? "Pending" : "Done"}</button>
        ))}
      </div>

      {q.isPending && <ListSkeleton rows={3} />}
      {q.isError && <ErrorState error={q.error} onRetry={() => q.refetch()} />}
      {q.data && q.data.length === 0 && (
        <EmptyState title={status === "PENDING" ? "Nothing pending" : "Nothing done yet"} hint={status === "PENDING" ? "Reminders appear after you confirm a sale." : "Finished tasks show up here."} />
      )}

      {q.data && q.data.length > 0 && (
        <ul className="grid gap-3 md:grid-cols-2 md:items-start">
          {q.data.map((t) => {
            const Icon = ICON[t.type];
            const isDue = status === "PENDING" && dueIds.has(t.id);
            const who = nameOf(t.customerId);
            const working = complete.isPending && complete.variables === t.id;
            return (
              <li key={t.id} className={`slip p-4 ${isDue ? "border-saffron/60 bg-saffron-light/50 shadow-[inset_5px_0_0_0_#B0301F]" : ""}`}>
                <div className="flex items-start gap-3.5">
                  <span className="flex h-11 w-11 shrink-0 items-center justify-center rounded-full bg-cream-deep text-saffron-dark"><Icon className="h-5 w-5" aria-hidden /></span>
                  <div className="min-w-0 flex-1">
                    <p className="text-[17px] font-semibold leading-snug">{t.title}</p>
                    <div className="mt-1 flex flex-wrap items-center gap-x-4 gap-y-0.5 text-[15px] text-ink-soft">
                      <span className="inline-flex items-center gap-1.5"><Clock className="h-4 w-4" aria-hidden />{formatDue(t.dueAt)}</span>
                      {who && <span className="inline-flex items-center gap-1.5"><User className="h-4 w-4" aria-hidden />{who}</span>}
                      {t.amount != null && <span className="inline-flex items-center gap-1.5"><Banknote className="h-4 w-4" aria-hidden /><MoneyText amount={t.amount} className="font-semibold text-ink" /></span>}
                    </div>
                    {isDue && <span className="mt-2 inline-block rounded-full bg-brick px-2.5 py-0.5 text-[14px] font-bold text-white">Due now</span>}
                  </div>
                </div>
                {status === "PENDING" && (
                  <div className="mt-4">
                    {t.type === "PAYMENT_FOLLOWUP" ? (
                      <button className="btn-primary w-full" onClick={() => act(t)}><MessageCircle className="h-5 w-5" aria-hidden /> Ask in chat</button>
                    ) : (
                      <button className="btn-ghost w-full" disabled={working} onClick={() => act(t)}>
                        {working ? <Loader2 className="h-5 w-5 animate-spin" aria-hidden /> : <Check className="h-5 w-5" aria-hidden />} Mark done
                      </button>
                    )}
                    {rowError[t.id] && <p role="alert" className="mt-2 text-[15px] font-semibold text-brick">{rowError[t.id]}</p>}
                  </div>
                )}
              </li>
            );
          })}
        </ul>
      )}
    </Page>
  );
}
