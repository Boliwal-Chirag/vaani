// Mock "backend brain": a tiny Hinglish parser plus the same rules the real backend follows
// (docs/API.md section 5). It is NOT part of the shipped logic when VITE_USE_MOCKS=false.

import type {
  AssistantRequest,
  AssistantResponse,
  ConfirmResult,
  PaymentMethod,
  PaymentProposal,
  ProposedAction,
  SaleProposal,
  TaskProposal,
  WarningCode,
} from "../api/types";
import { balanceOf, db, nextId, type Conversation, type DbProduct } from "./db";
import { atHour, toIso } from "./time";

export class MockHttpError extends Error {
  status: number;
  code: string;
  constructor(status: number, code: string, message: string) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

const nf = new Intl.NumberFormat("en-IN");
export const inr = (n: number) => `${n < 0 ? "-" : ""}₹${nf.format(Math.abs(n))}`;
const dueFmt = new Intl.DateTimeFormat("en-IN", {
  day: "numeric", month: "short", hour: "numeric", minute: "2-digit", hour12: true, timeZone: "Asia/Kolkata",
});
const fmtDue = (iso: string) => dueFmt.format(new Date(iso)).toUpperCase().replace(" AT ", ", ");

type Warning = { code: WarningCode; message: string };

// ------------------------------------------------------------------ sale maths

interface SaleInput {
  customerId?: string | null;
  customerName: string;
  items: { productId: string; quantity: number }[];
  totalAmount: number | null;
  paidAmount: number;
  paymentMethod: PaymentMethod | null;
  tasks: TaskProposal[];
  ensureFollowup: boolean;
}

function findCustomerByName(name: string) {
  const n = name.trim().toLowerCase();
  return db.customers.find((c) => c.name.toLowerCase() === n);
}

function stockCheck(items: { productId: string; quantity: number }[]) {
  const need = new Map<string, number>();
  for (const i of items) need.set(i.productId, (need.get(i.productId) ?? 0) + i.quantity);
  for (const [pid, q] of need) {
    const p = db.products.find((x) => x.id === pid)!;
    if (q > p.stock) throw new MockHttpError(409, "INSUFFICIENT_STOCK", `Only ${p.stock} ${p.name} in stock`);
  }
}

function computeSale(inp: SaleInput): { proposal: SaleProposal; warnings: Warning[] } {
  const warnings: Warning[] = [];
  const name = inp.customerName.trim();
  let cust = inp.customerId ? db.customers.find((c) => c.id === inp.customerId) : undefined;
  if (cust && cust.name.toLowerCase() !== name.toLowerCase() && name) cust = undefined; // renamed
  if (!cust && name) cust = findCustomerByName(name);
  if (!cust && !name) throw new MockHttpError(400, "VALIDATION_ERROR", "Customer name is required");
  const customer = cust
    ? { id: cust.id as string | null, name: cust.name, isNew: false }
    : { id: null as string | null, name, isNew: true };
  if (customer.isNew)
    warnings.push({ code: "NEW_CUSTOMER", message: `${name} is not in your customers yet. A new customer will be created.` });

  if (!inp.items.length) throw new MockHttpError(400, "VALIDATION_ERROR", "Add at least one item");
  const items = inp.items.map((i) => {
    const p = db.products.find((x) => x.id === i.productId);
    if (!p) throw new MockHttpError(404, "NOT_FOUND", "That product was not found");
    if (!Number.isInteger(i.quantity) || i.quantity < 1)
      throw new MockHttpError(400, "VALIDATION_ERROR", "Quantity must be a whole number, 1 or more");
    return {
      productId: p.id, productName: p.name, quantity: i.quantity, unitPrice: p.price, lineTotal: p.price * i.quantity,
    };
  });
  stockCheck(items);

  const sum = items.reduce((n, i) => n + i.lineTotal, 0);
  const totalAmount = inp.totalAmount ?? sum;
  if (totalAmount < 0 || !Number.isInteger(totalAmount))
    throw new MockHttpError(400, "VALIDATION_ERROR", "Total must be a whole number of rupees");
  if (inp.totalAmount != null && inp.totalAmount !== sum)
    warnings.push({
      code: "PRICE_MISMATCH",
      message: `Items add up to ${inr(sum)} but the total is ${inr(totalAmount)}.`,
    });

  const paidAmount = inp.paidAmount;
  if (!Number.isInteger(paidAmount) || paidAmount < 0)
    throw new MockHttpError(400, "VALIDATION_ERROR", "Paid amount must be a whole number of rupees");
  if (paidAmount > totalAmount)
    throw new MockHttpError(400, "VALIDATION_ERROR", "Paid amount cannot be more than the total");

  let paymentMethod: PaymentMethod | null = null;
  if (paidAmount > 0) {
    paymentMethod = inp.paymentMethod ?? "CASH";
    if (!inp.paymentMethod)
      warnings.push({ code: "METHOD_ASSUMED", message: "You did not say how it was paid. Assuming cash." });
  }
  const balanceAmount = totalAmount - paidAmount;

  const need = new Map<string, number>();
  for (const i of items) need.set(i.productId, (need.get(i.productId) ?? 0) + i.quantity);
  for (const [pid, q] of need) {
    const p = db.products.find((x) => x.id === pid)!;
    if (p.stock - q < p.threshold)
      warnings.push({ code: "LOW_STOCK_AFTER", message: `${p.name} will be low: ${p.stock - q} left after this sale.` });
  }

  // tasks: keep what the user sent, keep follow-ups in sync with the balance
  let tasks: TaskProposal[] = inp.tasks.map((t) => ({ ...t }));
  tasks = tasks
    .filter((t) => t.type !== "PAYMENT_FOLLOWUP" || balanceAmount > 0)
    .map((t) =>
      t.type === "PAYMENT_FOLLOWUP"
        ? { ...t, customerId: customer.id, amount: balanceAmount, title: `Collect ${inr(balanceAmount)} from ${customer.name}` }
        : t,
    );
  if (inp.ensureFollowup && balanceAmount > 0 && !tasks.some((t) => t.type === "PAYMENT_FOLLOWUP")) {
    tasks.push({
      type: "PAYMENT_FOLLOWUP",
      title: `Collect ${inr(balanceAmount)} from ${customer.name}`,
      customerId: customer.id,
      amount: balanceAmount,
      dueAt: toIso(atHour(db.now, 1, 10)),
    });
  }

  return {
    proposal: { customer, items, totalAmount, paidAmount, paymentMethod, balanceAmount, tasks },
    warnings,
  };
}

// ------------------------------------------------------------------ actions

function newAction(conversationId: string, a: Omit<ProposedAction, "actionId" | "status">): ProposedAction {
  const full = { ...a, actionId: nextId("act"), status: "PENDING_CONFIRMATION" } as ProposedAction;
  db.actions.set(full.actionId, { id: full.actionId, conversationId, proposed: full, status: "PENDING" });
  return full;
}

function paymentProposal(customerId: string, amount: number, method: PaymentMethod | null, settlesTaskId: string | null) {
  const c = db.customers.find((x) => x.id === customerId)!;
  const bal = balanceOf(customerId);
  const warnings: Warning[] = [];
  if (!method) warnings.push({ code: "METHOD_ASSUMED", message: "You did not say how it was paid. Assuming cash." });
  if (amount > bal) warnings.push({ code: "OVERPAYMENT", message: "This is more than the balance. The extra is kept as credit." });
  else if (amount < bal) warnings.push({ code: "PARTIAL_PAYMENT", message: "This is less than the balance. Some amount stays pending." });
  const proposal: PaymentProposal = {
    customer: { id: c.id, name: c.name },
    amount, method: method ?? "CASH", balanceAfter: bal - amount, settlesTaskId,
  };
  const after = proposal.balanceAfter;
  const tail = after > 0 ? `Their balance will be ${inr(after)}.` : after === 0 ? "Their balance will be ₹0." : `They will have ${inr(-after)} credit.`;
  return { proposal, warnings, reply: `Record ${inr(amount)} ${proposal.method} payment from ${c.name}? ${tail}` };
}

// ------------------------------------------------------------------ parsing helpers

const NUMWORDS: Record<string, number> = {
  ek: 1, one: 1, do: 2, two: 2, teen: 3, three: 3, char: 4, chaar: 4, four: 4, paanch: 5, panch: 5, five: 5,
  chhe: 6, chhah: 6, che: 6, six: 6, saat: 7, seven: 7, aath: 8, eight: 8, nau: 9, nine: 9, das: 10, ten: 10,
};
const UNITS = new Set(["bag", "bags", "kg", "kilo", "packet", "packets", "pack", "packs", "litre", "liter", "piece", "pieces", "pcs", "ka", "ke", "ki"]);
const HINTS: Record<string, string> = { cheeni: "sugar", chini: "sugar", cheene: "sugar" };
const STOP = new Set(["supplier", "sab", "sabko", "usko", "unko", "mujhe", "maine", "ye", "yeh"]);

function norm(t: string) {
  return t.toLowerCase().replace(/₹/g, " ").replace(/(\d),(?=\d{3})/g, "$1").replace(/\brs\.?\s*/g, " ").replace(/[!?;:"']/g, " ");
}
const words = (t: string) => t.match(/[a-z0-9]+/g) ?? [];

function lev(a: string, b: string) {
  const dp = Array.from({ length: a.length + 1 }, (_, i) => [i, ...Array(b.length).fill(0)]);
  for (let j = 1; j <= b.length; j++) dp[0][j] = j;
  for (let i = 1; i <= a.length; i++)
    for (let j = 1; j <= b.length; j++)
      dp[i][j] = Math.min(dp[i - 1][j] + 1, dp[i][j - 1] + 1, dp[i - 1][j - 1] + (a[i - 1] === b[j - 1] ? 0 : 1));
  return dp[a.length][b.length];
}

function findCustomer(tokens: string[]) {
  for (let i = 0; i < tokens.length; i++) {
    const t = tokens[i];
    for (const c of db.customers) {
      const n = c.name.toLowerCase();
      if (t === n || (n.length >= 4 && t.length >= 4 && lev(t, n) <= 1)) return c;
    }
  }
  return undefined;
}

function methodOf(text: string): PaymentMethod | null {
  if (/\b(upi|gpay|phonepe|paytm)\b/.test(text)) return "UPI";
  if (/\bcard\b/.test(text)) return "CARD";
  if (/\b(cash|nakad|nagad)\b/.test(text)) return "CASH";
  return null;
}

function parseWhen(text: string, defDay: number, defHour: number): number {
  let day = defDay;
  if (/\bparso\b/.test(text)) day = 2;
  else if (/\b(kal|tomorrow)\b/.test(text)) day = 1;
  else if (/\b(aaj|today)\b/.test(text)) day = 0;
  let hour = defHour;
  if (/\b(subah|morning)\b/.test(text)) hour = 9;
  else if (/\b(dopahar|afternoon)\b/.test(text)) hour = 13;
  else if (/\b(shaam|evening)\b/.test(text)) hour = 18;
  else if (/\b(raat|night)\b/.test(text)) hour = 20;
  const m = text.match(/\b(\d{1,2})\s*(baje|am|pm)\b/);
  if (m) {
    hour = Number(m[1]);
    if (m[2] === "pm" && hour < 12) hour += 12;
  }
  return atHour(db.now, day, hour);
}

interface Item { productId: string; quantity: number }

function extractItems(tokens: string[], cap?: { productId: string; cap: number }) {
  const items: Item[] = [];
  let lastIdx = -10;
  let lastProd = "";
  tokens.forEach((t, idx) => {
    const p = db.products.find((x) => x.aliases.includes(t));
    if (!p) return;
    if (p.id === lastProd && idx - lastIdx <= 1) { lastIdx = idx; return; } // "toor dal"
    let qty = 1;
    for (let k = 1; k <= 3 && idx - k >= 0; k++) {
      const w = tokens[idx - k];
      if (UNITS.has(w)) continue;
      if (/^\d+$/.test(w)) { qty = Number(w); break; }
      if (NUMWORDS[w]) { qty = NUMWORDS[w]; break; }
      break;
    }
    // quantity could also come after unit words just before: "rice 5 bag" is rare; ignore
    const existing = items.find((i) => i.productId === p.id);
    if (existing) existing.quantity += qty; else items.push({ productId: p.id, quantity: qty });
    lastIdx = idx; lastProd = p.id;
  });
  if (cap) for (const i of items) if (i.productId === cap.productId) i.quantity = Math.min(i.quantity, cap.cap);
  return items;
}

const reply = (conversationId: string, kind: AssistantResponse["kind"], text: string, action: ProposedAction | null = null): AssistantResponse => ({
  conversationId, kind, reply: text, action,
});

// ------------------------------------------------------------------ main entry

export function handleCommand(req: AssistantRequest): AssistantResponse {
  if (!req.message || !req.message.trim()) throw new MockHttpError(400, "VALIDATION_ERROR", "Message is required");
  let conv: Conversation | undefined = req.conversationId ? db.conversations.get(req.conversationId) : undefined;
  if (!conv) {
    conv = { id: req.conversationId ?? nextId("conv") };
    db.conversations.set(conv.id, conv);
  }
  const raw = req.message.trim();
  const text = norm(raw);

  // follow-up to a due-task prompt
  if (req.taskId) {
    const r = handleTaskReply(conv, text, req.taskId);
    if (r) return r;
  }

  // answer to an earlier clarification
  if (conv.pending) {
    const pending = conv.pending;
    const yes = /^\s*(haan|han|ha|haa|yes|y|ji|ok|okay|theek|sahi)\b/.test(text);
    const no = /^\s*(nahi|nahin|no|na|nope)\b/.test(text);
    if (pending.kind === "customer") {
      conv.pending = undefined;
      return parseCommand(conv, norm(`${raw} ko ${pending.message} becha`));
    }
    if (yes) {
      conv.pending = undefined;
      if (pending.kind === "rewrite") return parseCommand(conv, pending.message);
      return parseCommand(conv, pending.message, { productId: pending.productId, cap: pending.cap });
    }
    if (no) {
      conv.pending = undefined;
      return reply(conv.id, "ANSWER", "Okay, I have dropped that. What would you like to do?");
    }
    conv.pending = undefined;
  }
  return parseCommand(conv, text);
}

function parseCommand(conv: Conversation, text: string, cap?: { productId: string; cap: number }): AssistantResponse {
  const tokens = words(text);
  const customer = findCustomer(tokens);
  const items = extractItems(tokens, cap);
  const hintTok = tokens.find((t) => HINTS[t]);
  const saleVerb = /\b(becha|bechi|beche|bech|sold|sale|sell)\b/.test(text);
  const hasQtyWord = tokens.some((t) => /^\d+$/.test(t) || NUMWORDS[t]);

  // 1. questions
  const question = /\b(kitna|kitne|kitni|how|balance|bacha|bachi|bache|remaining|left|stock|owe|owes|baaki hai)\b/.test(text);
  if (question && !saleVerb) {
    if (items.length && /\b(bacha|bachi|bache|stock|left|kitna|kitne|how)\b/.test(text)) {
      const p = db.products.find((x) => x.id === items[0].productId)!;
      return reply(conv.id, "ANSWER", `You have ${p.stock} ${p.name} in stock.`);
    }
    if (customer) {
      const b = balanceOf(customer.id);
      const msg = b > 0 ? `${customer.name} owes ${inr(b)}.` : b < 0 ? `${customer.name} has ${inr(-b)} credit.` : `${customer.name} has nothing pending.`;
      return reply(conv.id, "ANSWER", msg);
    }
    return reply(conv.id, "CLARIFICATION", "Whose balance, or which product, do you mean?");
  }

  // 2. reminder only
  if (/\b(yaad|remind)\b/.test(text) && !saleVerb && !items.length) {
    const supplier = /\bsupplier\b/.test(text);
    const dueAt = toIso(parseWhen(text, 1, 9));
    const t: TaskProposal = {
      type: supplier ? "SUPPLIER_CALL" : "GENERAL",
      title: supplier ? "Call supplier" : `Reminder: ${text.replace(/\s+/g, " ").trim().slice(0, 60)}`,
      dueAt,
    };
    const action = newAction(conv.id, { intent: "CREATE_TASK", warnings: [], proposal: t });
    return reply(conv.id, "PROPOSAL", `Set reminder "${t.title}" for ${fmtDue(dueAt)}? Confirm?`, action);
  }

  // 3. payment received (no product involved)
  const payVerb = /\b(diya|diye|paid|mila|jama|payment|received|dediya|dediye)\b/.test(text);
  if (customer && !items.length && !hintTok && !saleVerb && payVerb) {
    const amount = Number((text.match(/\b(\d+)\b/) ?? [])[1]);
    if (!amount) return reply(conv.id, "CLARIFICATION", `How much did ${customer.name} pay?`);
    const pp = paymentProposal(customer.id, amount, methodOf(text), null);
    const action = newAction(conv.id, { intent: "RECORD_PAYMENT", warnings: pp.warnings, proposal: pp.proposal });
    return reply(conv.id, "PROPOSAL", pp.reply, action);
  }

  // 4. sale
  if (saleVerb || ((items.length || hintTok) && hasQtyWord)) {
    if (!items.length) {
      if (hintTok) {
        const alias = HINTS[hintTok];
        const p = db.products.find((x) => x.aliases.includes(alias))!;
        conv.pending = { kind: "rewrite", message: text.replace(hintTok, alias) };
        return reply(conv.id, "CLARIFICATION", `I couldn't find '${hintTok}' in your products. Did you mean ${p.name}?`);
      }
      return reply(conv.id, "CLARIFICATION", "I couldn't find that product in your list. Which product did you mean?");
    }

    // customer: known, or "<name> ko", else ask
    let customerName = customer?.name ?? "";
    if (!customerName) {
      const idx = tokens.findIndex((t, i) => tokens[i + 1] === "ko" && !/^\d+$/.test(t) && !NUMWORDS[t] && !STOP.has(t) && !db.products.some((p) => p.aliases.includes(t)));
      if (idx >= 0) customerName = tokens[idx][0].toUpperCase() + tokens[idx].slice(1);
    }
    if (!customerName) {
      conv.pending = { kind: "customer", message: text.replace(/\bbecha\b/g, "").trim() };
      return reply(conv.id, "CLARIFICATION", "Who is the customer? Tell me their name.");
    }

    // stock at proposal time -> clarification, no action
    for (const i of items) {
      const p = db.products.find((x) => x.id === i.productId) as DbProduct;
      if (i.quantity > p.stock) {
        if (p.stock > 0) {
          conv.pending = { kind: "stockcap", message: text, productId: p.id, cap: p.stock };
          return reply(conv.id, "CLARIFICATION", `Only ${p.stock} ${p.name} in stock. Sell ${p.stock} instead?`);
        }
        return reply(conv.id, "ANSWER", `${p.name} is out of stock.`);
      }
    }

    const totalM = text.match(/(\d+)\s*(?:rupaye|rupees|rupay|rs|mein|me|ka|total)\b/);
    const stated = totalM ? Number(totalM[1]) : null;
    const paidM = text.match(/(\d+)\s*(?:(cash|nakad|nagad|upi|gpay|phonepe|paytm|card)\s*)?(?:se\s*)?(?:diya|diye|de\s*diya|paid|mila|jama)\b/);
    const credit = /\b(baaki|udhaar|udhar|credit|later)\b/.test(text);
    const sum = items.reduce((n, i) => n + i.quantity * (db.products.find((p) => p.id === i.productId)?.price ?? 0), 0);
    const total = stated ?? sum;
    let paid = paidM ? Number(paidM[1]) : credit ? 0 : total;
    const method = methodOf(paidM ? `${paidM[2] ?? ""} ${text}` : text);

    // tasks the user asked for
    const tasks: TaskProposal[] = [];
    const sentences = text.split(/[.।]/);
    const supSentence = sentences.find((s) => /\bsupplier\b/.test(s) && /\b(call|yaad|remind)\b/.test(s));
    if (supSentence) tasks.push({ type: "SUPPLIER_CALL", title: "Call supplier", dueAt: toIso(parseWhen(supSentence, 1, 9)) });
    const baakiSentence = sentences.find((s) => /\b(baaki|udhaar|udhar|later)\b/.test(s) && /\b(dega|degi|denge|de\s*dega|dega)\b|\bkal\b|\bparso\b/.test(s));

    try {
      const { proposal, warnings } = computeSale({
        customerName, customerId: customer?.id ?? null, items, totalAmount: stated, paidAmount: Math.min(paid, total),
        paymentMethod: paid > 0 ? method : null, tasks, ensureFollowup: true,
      });
      if (baakiSentence) {
        const f = proposal.tasks.find((t) => t.type === "PAYMENT_FOLLOWUP");
        if (f) f.dueAt = toIso(parseWhen(baakiSentence, 1, 10));
      }
      const action = newAction(conv.id, { intent: "RECORD_SALE", warnings, proposal });
      const lines = proposal.items.map((i) => `${i.quantity} × ${i.productName}`).join(", ");
      const paidTxt = proposal.paidAmount > 0 ? `, ${inr(proposal.paidAmount)} paid` : ", nothing paid";
      return reply(conv.id, "PROPOSAL", `Sale to ${proposal.customer.name}: ${lines} for ${inr(proposal.totalAmount)}${paidTxt}. Confirm?`, action);
    } catch (e) {
      if (e instanceof MockHttpError) return reply(conv.id, e.code === "INSUFFICIENT_STOCK" ? "CLARIFICATION" : "ANSWER", e.message);
      throw e;
    }
  }

  return reply(
    conv.id, "ANSWER",
    "I can record sales and payments, set reminders, and answer questions like \"Rahul ka kitna baaki hai?\". Try: \"Rahul ko 2 rice bag becha 1000 mein\".",
  );
}

function handleTaskReply(conv: Conversation, text: string, taskId: string): AssistantResponse | null {
  const task = db.tasks.find((t) => t.id === taskId);
  if (!task || !task.customerId) return null;
  const tokens = words(text);
  if (extractItems(tokens).length || /\b(becha|sold)\b/.test(text)) return null; // looks like a new command
  const c = db.customers.find((x) => x.id === task.customerId)!;
  if (/^\s*(nahi|nahin|no|na|nope)\b/.test(text)) {
    return reply(conv.id, "ANSWER", `Okay, I will keep the reminder open. Tell me when ${c.name} pays.`);
  }
  const stated = Number((text.match(/\b(\d+)\b/) ?? [])[1]) || null;
  const amount = stated ?? task.amount ?? balanceOf(c.id);
  const pp = paymentProposal(c.id, amount, methodOf(text), task.id);
  const action = newAction(conv.id, { intent: "RECORD_PAYMENT", warnings: pp.warnings, proposal: pp.proposal });
  return reply(conv.id, "PROPOSAL", pp.reply, action);
}

// ------------------------------------------------------------------ PATCH / confirm / cancel

export function patchAction(id: string, body: unknown): ProposedAction {
  const a = db.actions.get(id);
  if (!a) throw new MockHttpError(404, "NOT_FOUND", "That action was not found");
  if (a.status !== "PENDING") throw new MockHttpError(409, "ACTION_NOT_PENDING", "This action was already handled");
  const incoming = (body as { proposal?: Record<string, unknown> } | null)?.proposal;
  if (!incoming || typeof incoming !== "object") throw new MockHttpError(400, "VALIDATION_ERROR", "proposal is required");
  const cur = a.proposed;

  if (cur.intent === "RECORD_SALE") {
    const p = incoming as unknown as SaleProposal;
    if (!Array.isArray(p.items)) throw new MockHttpError(400, "VALIDATION_ERROR", "items is required");
    const { proposal, warnings } = computeSale({
      customerId: p.customer?.id ?? null,
      customerName: p.customer?.name ?? "",
      items: p.items.map((i) => ({ productId: i.productId, quantity: Number(i.quantity) })),
      totalAmount: p.totalAmount == null ? null : Number(p.totalAmount),
      paidAmount: Number(p.paidAmount ?? 0),
      paymentMethod: p.paymentMethod ?? null,
      tasks: Array.isArray(p.tasks) ? p.tasks : [],
      ensureFollowup: false,
    });
    a.proposed = { ...cur, warnings, proposal };
  } else if (cur.intent === "RECORD_PAYMENT") {
    const p = incoming as unknown as PaymentProposal;
    const pp = paymentProposal(cur.proposal.customer.id, Number(p.amount), p.method ?? null, cur.proposal.settlesTaskId);
    a.proposed = { ...cur, warnings: pp.warnings, proposal: pp.proposal };
  } else {
    const p = incoming as unknown as TaskProposal;
    a.proposed = { ...cur, proposal: { ...cur.proposal, title: p.title ?? cur.proposal.title, dueAt: p.dueAt ?? cur.proposal.dueAt } };
  }
  return a.proposed;
}

export function cancelAction(id: string) {
  const a = db.actions.get(id);
  if (!a) throw new MockHttpError(404, "NOT_FOUND", "That action was not found");
  if (a.status === "EXECUTED") throw new MockHttpError(409, "ACTION_NOT_PENDING", "This action was already completed");
  a.status = "CANCELLED";
  return { actionId: id, status: "CANCELLED" as const };
}

export function confirmAction(id: string): ConfirmResult {
  const a = db.actions.get(id);
  if (!a) throw new MockHttpError(404, "NOT_FOUND", "That action was not found");
  if (a.status === "EXECUTED") return a.result!; // idempotent
  if (a.status === "CANCELLED") throw new MockHttpError(409, "ACTION_NOT_PENDING", "This action was cancelled");
  const act = a.proposed;
  let result: ConfirmResult;

  if (act.intent === "RECORD_SALE") {
    const p = act.proposal;
    stockCheck(p.items); // throws before any write = "rolled back"
    let customerId = p.customer.id;
    let customerName = p.customer.name;
    if (!customerId) {
      const existing = findCustomerByName(p.customer.name);
      if (existing) customerId = existing.id;
      else {
        customerId = nextId("cust");
        db.customers.push({ id: customerId, name: p.customer.name, phone: null });
      }
    }
    const saleId = nextId("sale");
    db.sales.unshift({
      id: saleId, ts: db.now, customerId, items: p.items.map((i) => ({ ...i })),
      totalAmount: p.totalAmount, paidAmount: p.paidAmount,
    });
    let paymentId: string | null = null;
    if (p.paidAmount > 0) {
      paymentId = nextId("pay");
      db.payments.push({ id: paymentId, ts: db.now + 1, customerId, saleId, amount: p.paidAmount, method: p.paymentMethod ?? "CASH" });
    }
    for (const i of p.items) db.products.find((x) => x.id === i.productId)!.stock -= i.quantity;
    const taskIds: string[] = [];
    for (const t of p.tasks) {
      const tid = nextId("task");
      taskIds.push(tid);
      db.tasks.push({
        id: tid, type: t.type, title: t.title, dueTs: Date.parse(t.dueAt), status: "PENDING",
        customerId: t.type === "PAYMENT_FOLLOWUP" ? customerId : t.customerId ?? null, amount: t.amount ?? null,
      });
    }
    const bal = balanceOf(customerId);
    customerName = db.customers.find((c) => c.id === customerId)!.name;
    const msg = bal > 0 ? `Sale recorded. ${customerName} owes ${inr(bal)}.` : bal < 0 ? `Sale recorded. ${customerName} has ${inr(-bal)} credit.` : "Sale recorded. Nothing pending.";
    result = { actionId: id, status: "EXECUTED", message: msg, result: { saleId, paymentId, customerBalance: bal, taskIds } };
  } else if (act.intent === "RECORD_PAYMENT") {
    const p = act.proposal;
    const paymentId = nextId("pay");
    db.payments.push({ id: paymentId, ts: db.now, customerId: p.customer.id, saleId: null, amount: p.amount, method: p.method });
    if (p.settlesTaskId) {
      const t = db.tasks.find((x) => x.id === p.settlesTaskId);
      if (t) t.status = "DONE";
    }
    const bal = balanceOf(p.customer.id);
    const msg = bal > 0 ? `Payment recorded. ${p.customer.name} still owes ${inr(bal)}.` : bal < 0 ? `Payment recorded. ${p.customer.name} has ${inr(-bal)} credit.` : `Payment recorded. ${p.customer.name} has nothing pending.`;
    result = { actionId: id, status: "EXECUTED", message: msg, result: { saleId: null, paymentId, customerBalance: bal, taskIds: [] } };
  } else {
    const t = act.proposal;
    const tid = nextId("task");
    db.tasks.push({ id: tid, type: t.type, title: t.title, dueTs: Date.parse(t.dueAt), status: "PENDING", customerId: t.customerId ?? null, amount: t.amount ?? null });
    result = { actionId: id, status: "EXECUTED", message: "Reminder saved.", result: { saleId: null, paymentId: null, customerBalance: null, taskIds: [tid] } };
  }
  a.status = "EXECUTED";
  a.result = result;
  return result;
}
