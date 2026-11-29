import { Loader2, Plus, Trash2, X } from "lucide-react";
import { useEffect, useMemo, useState } from "react";
import type { PaymentMethod, Product, SaleProposal, TaskProposal } from "../api/types";
import type { SaleProposalPatch } from "../api/endpoints";
import { useProducts } from "../hooks/queries";
import { isoToLocalInput, localInputToIso } from "../lib/formatDate";
import { useChat } from "../state/chat";

interface FormItem { key: number; productId: string; qty: string }

let keySeq = 0;
const METHODS: PaymentMethod[] = ["CASH", "UPI", "CARD"];

/** Opens when `editingId` is set in the chat store. Only RECORD_SALE proposals are editable. */
export function EditProposalSheet() {
  const { editingId, messages, closeEdit } = useChat();
  const msg = messages.find((m) => m.id === editingId);
  if (!editingId || !msg?.card || msg.card.action.intent !== "RECORD_SALE") return null;
  return <SheetBody key={editingId + msg.card.action.actionId} messageId={editingId} proposal={msg.card.action.proposal} hadAssumedMethod={msg.card.action.warnings.some((w) => w.code === "METHOD_ASSUMED")} onClose={closeEdit} />;
}

function SheetBody({
  messageId, proposal: p, hadAssumedMethod, onClose,
}: { messageId: string; proposal: SaleProposal; hadAssumedMethod: boolean; onClose: () => void }) {
  const { saveEdit } = useChat();
  const products = useProducts();

  const [name, setName] = useState(p.customer.name);
  const [items, setItems] = useState<FormItem[]>(() => p.items.map((i) => ({ key: ++keySeq, productId: i.productId, qty: String(i.quantity) })));
  const [paid, setPaid] = useState(String(p.paidAmount));
  const [method, setMethod] = useState<PaymentMethod>(p.paymentMethod ?? "CASH");
  const [methodTouched, setMethodTouched] = useState(false);
  const origTotal = String(p.totalAmount);
  const [total, setTotal] = useState(origTotal);
  const [tasks, setTasks] = useState<TaskProposal[]>(() => p.tasks.map((t) => ({ ...t })));
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => { if (e.key === "Escape") onClose(); };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [onClose]);

  const catalog = useMemo(() => new Map<string, Product>((products.data ?? []).map((x) => [x.id, x])), [products.data]);

  const setItem = (key: number, patch: Partial<FormItem>) => setItems((l) => l.map((i) => (i.key === key ? { ...i, ...patch } : i)));
  const setTask = (idx: number, patch: Partial<TaskProposal>) => setTasks((l) => l.map((t, i) => (i === idx ? { ...t, ...patch } : t)));

  const addTask = () => {
    // No browser-clock guess at "tomorrow": copy an existing reminder's time, or leave it empty for the user to pick.
    setTasks((l) => [...l, { type: "GENERAL", title: "Reminder", dueAt: tasks[0]?.dueAt ?? "" }]);
  };

  const save = async () => {
    setError(null);
    if (!name.trim()) return setError("Enter the customer's name.");
    if (tasks.some((t) => !t.dueAt)) return setError("Pick a time for each reminder.");
    const built = items.map((i) => ({ ...i, q: Number(i.qty) }));
    if (!built.length) return setError("Add at least one item.");
    if (built.some((i) => !Number.isInteger(i.q) || i.q < 1)) return setError("Quantity must be a whole number, 1 or more.");
    const paidN = paid.trim() === "" ? 0 : Number(paid);
    if (!Number.isInteger(paidN) || paidN < 0) return setError("Paid amount must be a whole number of rupees.");
    if (total.trim() !== "" && (!Number.isInteger(Number(total)) || Number(total) < 0)) return setError("Total must be a whole number of rupees, or empty.");

    // PATCH body rules (docs/API.md section 4):
    //  - send the WHOLE proposal; computed fields are sent back as received and ignored by the backend
    //  - quantities/products changed and total untouched -> totalAmount: null (backend recalculates)
    const itemsChanged =
      JSON.stringify(built.map((i) => [i.productId, i.q])) !== JSON.stringify(p.items.map((i) => [i.productId, i.quantity]));
    let totalAmount: number | null;
    if (total.trim() === "") totalAmount = null;
    else if (total !== origTotal) totalAmount = Number(total);
    else totalAmount = itemsChanged ? null : p.totalAmount;

    const nameChanged = name.trim().toLowerCase() !== p.customer.name.toLowerCase();
    const proposal: SaleProposalPatch = {
      customer: nameChanged ? { id: null, name: name.trim(), isNew: false } : { ...p.customer },
      items: built.map((i, idx) => {
        const orig = p.items.find((o) => o.productId === i.productId);
        const cat = catalog.get(i.productId);
        return {
          productId: i.productId,
          productName: orig?.productName ?? cat?.name ?? "",
          quantity: i.q,
          unitPrice: orig?.unitPrice ?? cat?.price ?? 0,
          lineTotal: orig?.lineTotal ?? 0, // not computed here; the backend recalculates
        };
      }),
      totalAmount,
      paidAmount: paidN,
      paymentMethod: paidN > 0 ? (!methodTouched && hadAssumedMethod ? null : method) : null,
      balanceAmount: p.balanceAmount,
      tasks,
    };

    setSaving(true);
    const err = await saveEdit(messageId, proposal);
    setSaving(false);
    if (err) setError(err);
    else onClose();
  };

  return (
    <div className="fixed inset-x-0 top-0 z-50 flex h-[var(--app-h,100dvh)] items-end justify-center md:items-center md:p-6" role="dialog" aria-modal="true" aria-label="Edit proposal">
      <button className="absolute inset-0 bg-ink/50" aria-label="Close" onClick={onClose} />
      <div className="relative z-10 flex max-h-[94%] w-full max-w-lg animate-sheet flex-col rounded-t-3xl bg-cream shadow-2xl md:max-h-full md:animate-pop md:rounded-3xl">
        <div className="mx-auto mt-2.5 h-1.5 w-10 shrink-0 rounded-full bg-cream-edge/50 md:hidden" aria-hidden />
        <div className="flex items-start justify-between gap-3 px-5 pb-3 pt-3">
          <div>
            <h2 className="font-display text-[24px] font-bold leading-tight">Edit sale</h2>
            <p className="text-[15px] text-ink-soft">Nothing is saved until you confirm the sale.</p>
          </div>
          <button className="tap -mr-2 flex items-center justify-center rounded-full text-ink-soft" onClick={onClose} aria-label="Close"><X className="h-6 w-6" /></button>
        </div>

        <div className="space-y-5 overflow-y-auto px-5 pb-5">
          <div>
            <label className="label" htmlFor="ed-name">Customer</label>
            <input id="ed-name" className="field" value={name} onChange={(e) => setName(e.target.value)} autoComplete="off" />
          </div>

          <div>
            <p className="label">Items</p>
            <ul className="space-y-2">
              {items.map((i) => (
                <li key={i.key} className="flex items-center gap-2">
                  <select
                    className="field min-w-0 flex-1"
                    value={i.productId}
                    onChange={(e) => setItem(i.key, { productId: e.target.value })}
                    aria-label="Product"
                  >
                    {/* keep the current product selectable even before /products has loaded */}
                    {!catalog.has(i.productId) && <option value={i.productId}>{p.items.find((x) => x.productId === i.productId)?.productName ?? i.productId}</option>}
                    {(products.data ?? []).map((x) => <option key={x.id} value={x.id}>{x.name}</option>)}
                  </select>
                  <input
                    className="field num w-20 text-center"
                    inputMode="numeric"
                    value={i.qty}
                    onChange={(e) => setItem(i.key, { qty: e.target.value.replace(/[^\d]/g, "") })}
                    aria-label="Quantity"
                  />
                  <button
                    className="tap flex items-center justify-center rounded-xl text-brick active:bg-brick-light disabled:opacity-30"
                    disabled={items.length === 1}
                    onClick={() => setItems((l) => l.filter((x) => x.key !== i.key))}
                    aria-label="Remove item"
                  ><Trash2 className="h-5 w-5" /></button>
                </li>
              ))}
            </ul>
            <button
              className="btn-ghost mt-2 w-full"
              onClick={() => { const first = products.data?.[0]; if (first) setItems((l) => [...l, { key: ++keySeq, productId: first.id, qty: "1" }]); }}
              disabled={!products.data?.length}
            ><Plus className="h-4 w-4" /> Add item</button>
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="label" htmlFor="ed-total">Total (₹)</label>
              <input id="ed-total" className="field num" inputMode="numeric" placeholder="Auto" value={total} onChange={(e) => setTotal(e.target.value.replace(/[^\d]/g, ""))} />
            </div>
            <div>
              <label className="label" htmlFor="ed-paid">Paid (₹)</label>
              <input id="ed-paid" className="field num" inputMode="numeric" value={paid} onChange={(e) => setPaid(e.target.value.replace(/[^\d]/g, ""))} />
            </div>
          </div>
          <p className="-mt-3 text-[14px] text-ink-soft">Leave Total empty and VAANI works it out from the item prices.</p>

          {Number(paid || 0) > 0 && (
            <div>
              <p className="label">Payment method</p>
              <div className="grid grid-cols-3 gap-2" role="radiogroup" aria-label="Payment method">
                {METHODS.map((m) => (
                  <button
                    key={m} role="radio" aria-checked={method === m}
                    onClick={() => { setMethod(m); setMethodTouched(true); }}
                    className={`tap min-h-[48px] rounded-xl border text-[16px] font-semibold ${method === m ? "border-leaf bg-leaf text-white" : "border-cream-edge bg-white text-ink"}`}
                  >{m}</button>
                ))}
              </div>
            </div>
          )}

          <div>
            <p className="label">Reminders</p>
            {tasks.length === 0 && <p className="mb-2 text-[15px] text-ink-soft">No reminders.</p>}
            <ul className="space-y-3">
              {tasks.map((t, idx) => (
                <li key={idx} className="rounded-xl border border-cream-line bg-white p-3">
                  <div className="flex items-center gap-2">
                    <input
                      className="field min-w-0 flex-1 read-only:bg-cream-deep read-only:text-ink-soft"
                      value={t.title}
                      readOnly={t.type !== "GENERAL"} // the backend writes these titles itself, so editing would be ignored
                      onChange={(e) => setTask(idx, { title: e.target.value })}
                      aria-label="Reminder title"
                    />
                    <button className="tap flex items-center justify-center rounded-xl text-brick disabled:opacity-30" disabled={tasks.length === 1} onClick={() => setTasks((l) => l.filter((_, i) => i !== idx))} aria-label="Remove reminder"><Trash2 className="h-5 w-5" /></button>
                  </div>
                  <input
                    type="datetime-local" className="field mt-2"
                    value={isoToLocalInput(t.dueAt)}
                    onChange={(e) => e.target.value && setTask(idx, { dueAt: localInputToIso(e.target.value) })}
                    aria-label="Due time"
                  />
                </li>
              ))}
            </ul>
            {tasks.length === 1 && <p className="mt-2 text-[14px] text-ink-soft">The last reminder stays on the sale. Cancel the sale card instead if you don't want it.</p>}
            <button className="btn-ghost mt-2 w-full" onClick={addTask}><Plus className="h-4 w-4" /> Add reminder</button>
          </div>
        </div>

        <div className="pb-safe shrink-0 border-t border-cream-line bg-white px-5 pt-3 md:rounded-b-3xl">
          {error && <p role="alert" className="mb-2 rounded-xl bg-brick-light px-3 py-2.5 text-[15px] font-semibold text-brick">{error}</p>}
          <div className="flex gap-2.5 pb-3">
            <button className="btn-ghost" onClick={onClose} disabled={saving}>Close</button>
            <button className="btn-primary flex-1" onClick={save} disabled={saving}>
              {saving && <Loader2 className="h-4 w-4 animate-spin" aria-hidden />} Save changes
            </button>
          </div>
        </div>
      </div>
    </div>
  );
}
