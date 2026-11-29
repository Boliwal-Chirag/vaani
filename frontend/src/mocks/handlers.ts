import type { Customer, Dashboard, Product, Sale, Task } from "../api/types";
import { cancelAction, confirmAction, handleCommand, inr, MockHttpError, patchAction } from "./assistant";
import { balanceOf, db, DAY, ledgerOf, resetDb, sameIstDay, type DbProduct, type DbTask } from "./db";
import { toIso } from "./time";

const mockUsers = new Map<string, { password: string; id: string; businessId: string; shopName: string }>();
const authReply = (email: string, user: { id: string; businessId: string; shopName: string }) => ({
  accessToken: `mock-${user.businessId}`, tokenType: "Bearer", expiresIn: 43_200,
  account: { id: user.id, email, businessId: user.businessId, shopName: user.shopName },
});

const toProduct = (p: DbProduct): Product => ({
  id: p.id, name: p.name, unit: p.unit, price: p.price,
  currentStock: p.stock, lowStockThreshold: p.threshold, isLowStock: p.stock < p.threshold,
});
const toCustomer = (id: string): Customer => {
  const c = db.customers.find((x) => x.id === id)!;
  return { id: c.id, name: c.name, phone: c.phone, outstandingBalance: balanceOf(c.id) };
};
const toTask = (t: DbTask): Task => {
  const c = t.customerId ? db.customers.find((x) => x.id === t.customerId) : undefined;
  return {
    id: t.id, type: t.type, title: t.title, dueAt: toIso(t.dueTs), status: t.status,
    customerId: t.customerId, amount: t.amount,
    prompt: t.type === "PAYMENT_FOLLOWUP" && c && t.amount != null ? `Did ${c.name} pay ${inr(t.amount)}?` : null,
  };
};
const customersSorted = () =>
  db.customers.map((c) => toCustomer(c.id)).sort((a, b) => b.outstandingBalance - a.outstandingBalance || a.name.localeCompare(b.name));
const dueTasks = () => db.tasks.filter((t) => t.status === "PENDING" && t.dueTs <= db.now).sort((a, b) => a.dueTs - b.dueTs).map(toTask);

function dashboard(): Dashboard {
  const all = customersSorted();
  return {
    todaySales: db.sales.filter((s) => sameIstDay(s.ts, db.now)).reduce((n, s) => n + s.totalAmount, 0),
    todayCollected: db.payments.filter((p) => sameIstDay(p.ts, db.now)).reduce((n, p) => n + p.amount, 0),
    totalOutstanding: all.filter((c) => c.outstandingBalance > 0).reduce((n, c) => n + c.outstandingBalance, 0),
    lowStock: db.products.map(toProduct).filter((p) => p.isLowStock),
    topDebtors: all.filter((c) => c.outstandingBalance > 0).slice(0, 3),
    dueTaskCount: dueTasks().length,
  };
}

type Handler = (m: RegExpMatchArray, query: URLSearchParams, body: unknown) => unknown;
const routes: [string, RegExp, Handler][] = [
  ["POST", /^\/auth\/register$/, (_m, _q, body) => {
    const input = body as { shopName: string; email: string; password: string };
    const email = input.email.trim().toLowerCase();
    if (mockUsers.has(email)) throw new MockHttpError(409, "ACCOUNT_EXISTS", "An account with this email already exists");
    const user = { password: input.password, id: `user-${Date.now()}`, businessId: `biz-${Date.now()}`, shopName: input.shopName.trim() };
    mockUsers.set(email, user);
    return authReply(email, user);
  }],
  ["POST", /^\/auth\/login$/, (_m, _q, body) => {
    const input = body as { email: string; password: string };
    const email = input.email.trim().toLowerCase();
    const user = mockUsers.get(email);
    if (!user || user.password !== input.password) throw new MockHttpError(401, "INVALID_CREDENTIALS", "Email or password is incorrect");
    return authReply(email, user);
  }],
  ["GET", /^\/health$/, () => ({ status: "ok" })],
  ["GET", /^\/dashboard$/, () => dashboard()],
  ["GET", /^\/customers$/, () => customersSorted()],
  ["GET", /^\/customers\/([^/]+)$/, (m) => {
    const id = decodeURIComponent(m[1]);
    if (!db.customers.some((c) => c.id === id)) throw new MockHttpError(404, "NOT_FOUND", "Customer not found");
    return { ...toCustomer(id), ledger: ledgerOf(id) };
  }],
  ["GET", /^\/products$/, () => db.products.map(toProduct).sort((a, b) => a.name.localeCompare(b.name))],
  ["POST", /^\/products$/, (_m, _q, body) => {
    const input = body as { name: string; unit: string; price: number; currentStock: number; lowStockThreshold: number; aliases?: string };
    const product = { id: `prod-mock-${Date.now()}`, name: input.name, unit: input.unit, price: input.price, stock: input.currentStock, threshold: input.lowStockThreshold, aliases: (input.aliases ?? "").split(",").map((x) => x.trim()).filter(Boolean) };
    db.products.push(product);
    return toProduct(product);
  }],
  ["GET", /^\/sales$/, () =>
    db.sales.slice().sort((a, b) => b.ts - a.ts).slice(0, 20).map((s): Sale => ({
      id: s.id, date: toIso(s.ts), customerId: s.customerId,
      customerName: db.customers.find((c) => c.id === s.customerId)?.name ?? "",
      items: s.items, totalAmount: s.totalAmount, paidAmount: s.paidAmount, balanceAmount: s.totalAmount - s.paidAmount,
    }))],
  ["GET", /^\/tasks$/, (_m, q) => {
    const status = q.get("status") ?? "PENDING";
    if (status !== "PENDING" && status !== "DONE") throw new MockHttpError(400, "VALIDATION_ERROR", "status must be PENDING or DONE");
    return db.tasks.filter((t) => t.status === status).sort((a, b) => a.dueTs - b.dueTs).map(toTask);
  }],
  ["GET", /^\/tasks\/due$/, () => dueTasks()],
  ["POST", /^\/tasks\/([^/]+)\/complete$/, (m) => {
    const t = db.tasks.find((x) => x.id === decodeURIComponent(m[1]));
    if (!t) throw new MockHttpError(404, "NOT_FOUND", "Task not found");
    if (t.type === "PAYMENT_FOLLOWUP")
      throw new MockHttpError(400, "VALIDATION_ERROR", "A payment follow-up is closed by recording the payment.");
    t.status = "DONE";
    return toTask(t);
  }],
  ["POST", /^\/voice\/transcriptions$/, (_m, _q, body) => {
    const audio = body instanceof FormData ? body.get("audio") : null;
    if (!audio) throw new MockHttpError(400, "VALIDATION_ERROR", "audio is required");
    // Like the real backend: only formats Gemini accepts. The app must convert to WAV first.
    if (audio instanceof File && (audio.type !== "audio/wav" || audio.name !== "command.wav"))
      throw new MockHttpError(400, "VALIDATION_ERROR", "Audio must be a WAV file named command.wav.");
    if ((window as unknown as { __vaaniEmpty?: boolean }).__vaaniEmpty) return { transcript: "" };
    if ((window as unknown as { __vaaniFail?: boolean }).__vaaniFail)
      throw new MockHttpError(502, "LLM_UNAVAILABLE", "I couldn't process the audio right now. Please try again or type instead.");
    const followup = db.tasks.some((t) => t.type === "PAYMENT_FOLLOWUP" && t.status === "PENDING" && t.dueTs <= db.now);
    return {
      transcript: followup
        ? "haan, UPI se de diya"
        : "Rahul ko paanch rice bag becha 2500 mein, 1500 cash diya, baaki kal dega. Kal subah supplier ko call yaad dilana.",
    };
  }],
  ["POST", /^\/assistant\/commands$/, (_m, _q, body) => {
    if ((window as unknown as { __vaaniFail?: boolean }).__vaaniFail)
      throw new MockHttpError(502, "LLM_UNAVAILABLE", "The assistant is not available right now. Please retry or type your entry again.");
    return handleCommand(body as never);
  }],
  ["PATCH", /^\/assistant\/actions\/([^/]+)$/, (m, _q, body) => patchAction(decodeURIComponent(m[1]), body)],
  ["POST", /^\/assistant\/actions\/([^/]+)\/confirm$/, (m) => confirmAction(decodeURIComponent(m[1]))],
  ["POST", /^\/assistant\/actions\/([^/]+)\/cancel$/, (m) => cancelAction(decodeURIComponent(m[1]))],
  ["POST", /^\/demo\/advance-day$/, () => { db.now += DAY; return { now: toIso(db.now) }; }],
  ["POST", /^\/demo\/reset$/, () => { resetDb(); return { now: toIso(db.now) }; }],
];

export function handleMock(method: string, path: string, body: unknown): { status: number; body: unknown } {
  const [pathname, qs = ""] = path.split("?");
  try {
    for (const [m, re, fn] of routes) {
      if (m !== method) continue;
      const match = pathname.match(re);
      if (match) return { status: 200, body: fn(match, new URLSearchParams(qs), body) };
    }
    throw new MockHttpError(404, "NOT_FOUND", "Unknown endpoint");
  } catch (e) {
    if (e instanceof MockHttpError) return { status: e.status, body: { error: { code: e.code, message: e.message } } };
    console.error("[mock] unexpected error", e);
    return { status: 500, body: { error: { code: "INTERNAL_ERROR", message: "Mock server error" } } };
  }
}
