import { Banknote, Bell, Check, CircleSlash, Clock, Loader2, Pencil, PenLine, PhoneCall, TriangleAlert, UserPlus, X } from "lucide-react";
import type { ReactNode } from "react";
import type { PaymentProposal, SaleProposal, TaskProposal, TaskType, WarningCode } from "../api/types";
import { formatDue } from "../lib/formatDate";
import { formatINR } from "../lib/formatINR";
import { useChat, type CardState } from "../state/chat";
import { MoneyText } from "./MoneyText";

const WARNING_LABEL: Record<WarningCode, string> = {
  NEW_CUSTOMER: "New customer",
  PRICE_MISMATCH: "Price differs",
  LOW_STOCK_AFTER: "Low stock after",
  METHOD_ASSUMED: "Method assumed",
  PARTIAL_PAYMENT: "Partial payment",
  OVERPAYMENT: "Overpayment",
};

const TASK_LABEL: Record<TaskType, string> = {
  SUPPLIER_CALL: "Supplier call",
  PAYMENT_FOLLOWUP: "Payment follow-up",
  GENERAL: "Reminder",
};

/** One ruled line of the entry: label on the left, amount in the right-hand column. */
function Row({ label, children, strong }: { label: ReactNode; children: ReactNode; strong?: boolean }) {
  return (
    <div className={`flex items-baseline justify-between gap-4 py-1.5 ${strong ? "text-[17px] font-semibold" : "text-[16px]"}`}>
      <span className={strong ? "text-ink" : "text-ink-soft"}>{label}</span>
      <span className="text-right">{children}</span>
    </div>
  );
}

function MethodTag({ method }: { method: string }) {
  return <span className="ml-2 rounded-md bg-cream-deep px-1.5 py-0.5 text-[13px] font-semibold text-ink-soft">{method}</span>;
}

function TaskLine({ t, showType }: { t: TaskProposal; showType?: boolean }) {
  const Icon = t.type === "SUPPLIER_CALL" ? PhoneCall : t.type === "PAYMENT_FOLLOWUP" ? Banknote : Bell;
  return (
    <li className="flex items-start gap-3">
      <span className="mt-0.5 flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-saffron-light text-saffron-dark">
        <Icon className="h-4 w-4" aria-hidden />
      </span>
      <div className="min-w-0 flex-1">
        <p className="text-[16px] font-medium leading-snug">{t.title}</p>
        <p className="mt-0.5 flex items-center gap-1.5 text-[14px] text-ink-soft">
          <Clock className="h-3.5 w-3.5" aria-hidden />
          <span>{showType ? `${TASK_LABEL[t.type]}, ` : ""}{formatDue(t.dueAt)}</span>
        </p>
      </div>
    </li>
  );
}

/** Balance band: red-tinted while money is owed, green once settled. Always labelled, never colour alone. */
function BalanceBand({ label, settledLabel, amount }: { label: string; settledLabel: string; amount: number }) {
  const owed = amount > 0;
  return (
    <div className={`mt-2 flex items-center justify-between gap-3 rounded-xl px-4 py-3 ${owed ? "bg-brick-light" : "bg-leaf-light"}`}>
      <span className="text-[17px] font-semibold">{owed ? label : settledLabel}</span>
      <MoneyText amount={amount} tone="owed" className="font-display text-[28px] font-bold leading-none" />
    </div>
  );
}

function SaleBody({ p }: { p: SaleProposal }) {
  return (
    <div>
      <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
        <h3 className="font-display text-[26px] font-bold leading-tight">{p.customer.name}</h3>
        {p.customer.isNew && (
          <span className="inline-flex items-center gap-1 rounded-full bg-saffron-light px-2.5 py-0.5 text-[14px] font-bold text-saffron-dark">
            <UserPlus className="h-3.5 w-3.5" aria-hidden /> New customer
          </span>
        )}
      </div>

      <ul className="mt-3 border-t border-cream-line">
        {p.items.map((i, idx) => (
          <li key={`${i.productId}-${idx}`} className="flex items-start justify-between gap-4 border-b border-cream-line py-3">
            <div className="min-w-0">
              <p className="text-[17px] font-medium leading-snug">{i.productName}</p>
              <p className="num text-[14px] text-ink-soft">{i.quantity} × {formatINR(i.unitPrice)}</p>
            </div>
            <MoneyText amount={i.lineTotal} className="shrink-0 text-[17px] font-semibold" />
          </li>
        ))}
      </ul>

      <div className="pt-1.5">
        <Row label="Total"><MoneyText amount={p.totalAmount} className="font-semibold" /></Row>
        <Row label={<>Paid{p.paymentMethod && <MethodTag method={p.paymentMethod} />}</>}><MoneyText amount={p.paidAmount} /></Row>
      </div>
      <div className="double-rule mt-1" />
      <BalanceBand label="Balance (udhaar)" settledLabel="Balance" amount={p.balanceAmount} />

      {p.tasks.length > 0 && (
        <div className="mt-5">
          <p className="mb-2 text-[15px] font-semibold">Reminders</p>
          <ul className="space-y-3">{p.tasks.map((t, i) => <TaskLine key={i} t={t} />)}</ul>
        </div>
      )}
    </div>
  );
}

function PaymentBody({ p }: { p: PaymentProposal }) {
  return (
    <div>
      <p className="text-[15px] text-ink-soft">Payment from</p>
      <h3 className="font-display text-[26px] font-bold leading-tight">{p.customer.name}</h3>
      <div className="mt-3 border-t border-cream-line pt-1.5">
        <Row label="Amount"><MoneyText amount={p.amount} className="text-[18px] font-semibold" /></Row>
        <Row label="Method"><span className="font-semibold">{p.method}</span></Row>
      </div>
      <div className="double-rule mt-1" />
      <BalanceBand label="Balance after" settledLabel="Balance after" amount={p.balanceAfter} />
      {p.settlesTaskId && <p className="mt-3 text-[14px] text-ink-soft">This also closes the payment follow-up.</p>}
    </div>
  );
}

function TaskBody({ p }: { p: TaskProposal }) {
  return (
    <div>
      <p className="mb-2 text-[15px] font-semibold">{TASK_LABEL[p.type]}</p>
      <ul><TaskLine t={p} /></ul>
    </div>
  );
}

export function ProposalCard({ messageId, card }: { messageId: string; card: CardState }) {
  const { confirm, cancel, openEdit } = useChat();
  const { action, status, resultMessage, error } = card;
  const busy = status === "confirming" || status === "cancelling" || status === "patching";
  const live = status === "pending" || busy;
  const done = status === "confirmed";
  const canEdit = action.intent === "RECORD_SALE";
  const confirmLabel = action.intent === "RECORD_SALE" ? "Confirm sale" : action.intent === "RECORD_PAYMENT" ? "Confirm payment" : "Confirm reminder";

  // The header is the contract with the shopkeeper: "Not saved yet" until Confirm has actually succeeded.
  const header = done
    ? { title: "Saved to your khata", sub: "", tone: "bg-leaf text-white", icon: <Check className="h-[18px] w-[18px]" aria-hidden /> }
    : status === "cancelled"
      ? { title: "Cancelled", sub: "Nothing was saved.", tone: "bg-cream-deep text-ink-soft", icon: <CircleSlash className="h-[18px] w-[18px]" aria-hidden /> }
      : status === "handled"
        ? { title: "Already handled", sub: "", tone: "bg-cream-deep text-ink-soft", icon: null }
        : status === "disabled"
          ? { title: "Unavailable", sub: "", tone: "bg-cream-deep text-ink-soft", icon: null }
          : {
              title: "Not saved yet",
              sub: status === "confirming" ? "Saving to your khata…" : "Check the details, then confirm.",
              tone: "bg-saffron-light text-saffron-dark",
              icon: <PenLine className="h-[18px] w-[18px]" aria-hidden />,
            };

  return (
    <article
      className={`w-full max-w-[34rem] overflow-hidden rounded-2xl border bg-white shadow-entry ${done ? "border-leaf/50" : "border-cream-line"} ${
        status === "cancelled" || status === "disabled" ? "opacity-70" : ""
      }`}
      aria-label="Proposed action"
    >
      <header className={`flex flex-wrap items-center gap-x-2.5 gap-y-0.5 px-5 py-2.5 ${header.tone}`}>
        {header.icon}
        <span className="text-[16px] font-bold">{header.title}</span>
        {header.sub && <span className="text-[15px]">{header.sub}</span>}
      </header>

      <div className={`margin-rule relative space-y-4 py-4 pl-10 pr-5 ${done ? "[&_h3]:pr-28" : ""}`}>
        {done && (
          <span
            className="pointer-events-none absolute right-4 top-3 -rotate-[8deg] animate-stamp rounded-md border-2 border-leaf px-2.5 py-0.5 font-display text-[16px] font-bold text-leaf"
            aria-hidden
          >
            Confirmed
          </span>
        )}

        {action.intent === "RECORD_SALE" && <SaleBody p={action.proposal} />}
        {action.intent === "RECORD_PAYMENT" && <PaymentBody p={action.proposal} />}
        {action.intent === "CREATE_TASK" && <TaskBody p={action.proposal} />}

        {action.warnings.length > 0 && live && (
          <ul className="space-y-2" aria-label="Warnings">
            {action.warnings.map((w, i) => (
              <li key={i} className="flex items-start gap-2.5 rounded-xl bg-amber-soft px-3 py-2.5 text-[15px] leading-snug text-amber-ink">
                <TriangleAlert className="mt-0.5 h-4 w-4 shrink-0" aria-hidden />
                <span><b>{WARNING_LABEL[w.code]}.</b> {w.message}</span>
              </li>
            ))}
          </ul>
        )}

        {error && (
          <p role="alert" className="rounded-xl bg-brick-light px-3 py-2.5 text-[15px] font-semibold leading-snug text-brick">
            {error.message}
            {live && (error.code === "NETWORK_ERROR" || error.code === "LLM_UNAVAILABLE") && " Tap Confirm to try again."}
            {live && error.code === "INSUFFICIENT_STOCK" && action.intent === "RECORD_SALE" && " Tap Edit to change the quantity."}
          </p>
        )}

        {done && resultMessage && (
          <p role="status" className="flex items-start gap-2 rounded-xl bg-leaf-light px-3 py-2.5 text-[16px] font-semibold leading-snug text-leaf-dark">
            <Check className="mt-1 h-4 w-4 shrink-0" aria-hidden /> {resultMessage}
          </p>
        )}
      </div>

      {live && (
        <div className="dash-rule grid gap-2.5 bg-cream/60 px-5 py-4">
          <button className="btn-primary btn-lg w-full" disabled={busy} onClick={() => confirm(messageId)}>
            {status === "confirming" ? <Loader2 className="h-5 w-5 animate-spin" aria-hidden /> : <Check className="h-5 w-5" aria-hidden />}
            {status === "confirming" ? "Saving…" : confirmLabel}
          </button>
          <div className={`grid gap-2.5 ${canEdit ? "grid-cols-2" : "grid-cols-1"}`}>
            {canEdit && (
              <button className="btn-ghost" disabled={busy} onClick={() => openEdit(messageId)} aria-label="Edit proposal">
                {status === "patching" ? <Loader2 className="h-4 w-4 animate-spin" aria-hidden /> : <Pencil className="h-4 w-4" aria-hidden />}
                Edit
              </button>
            )}
            <button className="btn-danger" disabled={busy} onClick={() => cancel(messageId)} aria-label="Cancel proposal">
              <X className="h-4 w-4" aria-hidden /> Cancel
            </button>
          </div>
        </div>
      )}
    </article>
  );
}
