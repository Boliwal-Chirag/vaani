// In-memory mock database. Seed IDs and numbers match docs/API.md section 2 exactly.
// Balances are COMPUTED from sales and payments, never stored (same as the real backend).

import type {
  ConfirmResult,
  LedgerEntry,
  PaymentMethod,
  ProposedAction,
  SaleItem,
  TaskType,
} from "../api/types";
import { istDayKey, toIso } from "./time";

export const DAY = 86_400_000;
const HOUR = 3_600_000;
export const START_NOW = Date.parse("2026-11-27T18:00:00+05:30");

export interface DbCustomer { id: string; name: string; phone: string | null }
export interface DbProduct {
  id: string; name: string; unit: string; price: number;
  stock: number; threshold: number; aliases: string[];
}
export interface DbSale {
  id: string; ts: number; customerId: string; items: SaleItem[];
  totalAmount: number; paidAmount: number;
}
export interface DbPayment {
  id: string; ts: number; customerId: string; saleId: string | null;
  amount: number; method: PaymentMethod;
}
export interface DbTask {
  id: string; type: TaskType; title: string; dueTs: number;
  status: "PENDING" | "DONE"; customerId: string | null; amount: number | null;
}
export interface StoredAction {
  id: string; conversationId: string; proposed: ProposedAction;
  status: "PENDING" | "EXECUTED" | "CANCELLED"; result?: ConfirmResult;
}
export interface Conversation {
  id: string;
  pending?:
    | { kind: "rewrite"; message: string }
    | { kind: "stockcap"; message: string; productId: string; cap: number }
    | { kind: "customer"; message: string };
}

export interface Db {
  now: number;
  customers: DbCustomer[];
  products: DbProduct[];
  sales: DbSale[];
  payments: DbPayment[];
  tasks: DbTask[];
  actions: Map<string, StoredAction>;
  conversations: Map<string, Conversation>;
  counters: Record<string, number>;
}

function seed(): Db {
  const now = START_NOW;
  const products: DbProduct[] = [
    { id: "prod-rice", name: "Rice bag (25kg)", unit: "bag", price: 500, stock: 40, threshold: 10, aliases: ["rice", "chawal", "chaawal", "chaval"] },
    { id: "prod-atta", name: "Wheat flour (10kg)", unit: "bag", price: 380, stock: 25, threshold: 8, aliases: ["atta", "aata", "wheat", "flour"] },
    { id: "prod-sugar", name: "Sugar (1kg)", unit: "kg", price: 45, stock: 60, threshold: 20, aliases: ["sugar", "shakkar"] },
    { id: "prod-dal", name: "Toor dal (1kg)", unit: "kg", price: 140, stock: 18, threshold: 20, aliases: ["dal", "daal", "toor"] },
    { id: "prod-oil", name: "Sunflower oil (1L)", unit: "litre", price: 160, stock: 30, threshold: 12, aliases: ["oil", "tel", "sunflower"] },
    { id: "prod-tea", name: "Tea (250g)", unit: "pack", price: 120, stock: 6, threshold: 10, aliases: ["tea", "chai", "chay"] },
    { id: "prod-salt", name: "Salt (1kg)", unit: "pack", price: 22, stock: 50, threshold: 15, aliases: ["salt", "namak"] },
    { id: "prod-soap", name: "Soap bar", unit: "piece", price: 35, stock: 45, threshold: 20, aliases: ["soap", "sabun"] },
  ];
  const customers: DbCustomer[] = [
    { id: "cust-rahul", name: "Rahul", phone: null },
    { id: "cust-sunita", name: "Sunita", phone: null },
    { id: "cust-amit", name: "Amit", phone: null },
    { id: "cust-priya", name: "Priya", phone: null },
    { id: "cust-vikram", name: "Vikram", phone: null },
    { id: "cust-meena", name: "Meena", phone: null },
  ];
  const P = (id: string) => products.find((p) => p.id === id)!;
  const line = (id: string, q: number): SaleItem => ({
    productId: id, productName: P(id).name, quantity: q, unitPrice: P(id).price, lineTotal: P(id).price * q,
  });
  const sale = (id: string, ts: number, customerId: string, items: SaleItem[], paid: number): DbSale => ({
    id, ts, customerId, items, totalAmount: items.reduce((s, i) => s + i.lineTotal, 0), paidAmount: paid,
  });

  const sales: DbSale[] = [
    sale("sale-seed-1", now - 6 * DAY, "cust-rahul", [line("prod-rice", 1)], 500),
    sale("sale-seed-2", now - 5 * DAY, "cust-sunita", [line("prod-atta", 5)], 700),
    sale("sale-seed-3", now - 4 * DAY, "cust-amit", [line("prod-rice", 2)], 200),
    sale("sale-seed-4", now - 3 * DAY, "cust-vikram", [line("prod-atta", 1), line("prod-soap", 2)], 0),
    // dated today (backend clock) so the dashboard has numbers before the demo starts
    sale("sale-seed-5", now - 6 * HOUR, "cust-priya", [line("prod-sugar", 2)], 90),
    sale("sale-seed-6", now - 3 * HOUR, "cust-meena", [line("prod-soap", 3)], 105),
  ];
  const payments: DbPayment[] = [
    { id: "pay-seed-1", ts: sales[0].ts + 1, customerId: "cust-rahul", saleId: "sale-seed-1", amount: 500, method: "CASH" },
    { id: "pay-seed-2", ts: sales[1].ts + 1, customerId: "cust-sunita", saleId: "sale-seed-2", amount: 700, method: "UPI" },
    { id: "pay-seed-3", ts: sales[2].ts + 1, customerId: "cust-amit", saleId: "sale-seed-3", amount: 200, method: "CASH" },
    { id: "pay-seed-5", ts: sales[4].ts + 1, customerId: "cust-priya", saleId: "sale-seed-5", amount: 90, method: "CASH" },
    { id: "pay-seed-6", ts: sales[5].ts + 1, customerId: "cust-meena", saleId: "sale-seed-6", amount: 105, method: "UPI" },
  ];

  return {
    now, customers, products, sales, payments, tasks: [],
    actions: new Map(), conversations: new Map(),
    counters: { conv: 0, act: 0, sale: 100, pay: 100, task: 0, cust: 100 },
  };
}

export let db: Db = seed();

export function resetDb() {
  db = seed();
}

export function nextId(kind: "conv" | "act" | "sale" | "pay" | "task" | "cust"): string {
  db.counters[kind] += 1;
  return `${kind === "cust" ? "cust" : kind}-${db.counters[kind]}`;
}

// ---------- derived values (the "backend" computes these, the UI never does) ----------

export function balanceOf(customerId: string): number {
  const sales = db.sales.filter((s) => s.customerId === customerId).reduce((n, s) => n + s.totalAmount, 0);
  const paid = db.payments.filter((p) => p.customerId === customerId).reduce((n, p) => n + p.amount, 0);
  return sales - paid;
}

export function ledgerOf(customerId: string): LedgerEntry[] {
  type Row = { ts: number; order: number; e: Omit<LedgerEntry, "balanceAfter"> };
  const rows: Row[] = [];
  for (const s of db.sales.filter((x) => x.customerId === customerId)) {
    rows.push({
      ts: s.ts, order: 0,
      e: {
        id: s.id, date: toIso(s.ts), type: "SALE", amount: s.totalAmount,
        description: s.items.map((i) => `${i.quantity} × ${i.productName}`).join(", "),
      },
    });
  }
  for (const p of db.payments.filter((x) => x.customerId === customerId)) {
    rows.push({
      ts: p.ts, order: 1,
      e: { id: p.id, date: toIso(p.ts), type: "PAYMENT", amount: p.amount, description: `Payment (${p.method})` },
    });
  }
  rows.sort((a, b) => a.ts - b.ts || a.order - b.order);
  let running = 0;
  const out: LedgerEntry[] = rows.map((r) => {
    running += r.e.type === "SALE" ? r.e.amount : -r.e.amount;
    return { ...r.e, balanceAfter: running };
  });
  return out.reverse(); // newest first
}

export function sameIstDay(a: number, b: number) {
  return istDayKey(a) === istDayKey(b);
}
