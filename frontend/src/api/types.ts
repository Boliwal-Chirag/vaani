// Copied verbatim from docs/API.md section 3 (only 'export' keywords added).
// Do not edit by hand. Change docs/API.md first, then re-copy.

export type Money = number;            // integer rupees
export type ISODateTime = string;      // 2026-11-28T09:00:00+05:30
export type PaymentMethod = "CASH" | "UPI" | "CARD";
export type TaskType = "SUPPLIER_CALL" | "PAYMENT_FOLLOWUP" | "GENERAL";

export interface ApiError { error: { code: string; message: string } }

// ---------- Resources ----------
export interface Customer {
  id: string; name: string; phone: string | null;
  outstandingBalance: Money;          // computed: sales - payments (can be negative = credit)
}

export interface LedgerEntry {
  id: string; date: ISODateTime;
  type: "SALE" | "PAYMENT";
  description: string;                // "5 × Rice bag (25kg)" or "Payment (UPI)"
  amount: Money;                      // always positive; type tells direction
  balanceAfter: Money;
}
export interface CustomerDetail extends Customer { ledger: LedgerEntry[] }   // newest first

export interface Product {
  id: string; name: string; unit: string; price: Money;
  currentStock: number; lowStockThreshold: number;
  isLowStock: boolean;                // currentStock < lowStockThreshold
}

export interface CreateProductInput {
  name: string; unit: string; price: Money; currentStock: number;
  lowStockThreshold: number; aliases?: string;
}

export interface SaleItem {
  productId: string; productName: string;
  quantity: number; unitPrice: Money; lineTotal: Money;
}
export interface Sale {
  id: string; date: ISODateTime;
  customerId: string; customerName: string;
  items: SaleItem[];
  totalAmount: Money; paidAmount: Money; balanceAmount: Money;
}

export interface Task {
  id: string; type: TaskType; title: string; dueAt: ISODateTime;
  status: "PENDING" | "DONE";
  customerId: string | null;
  amount: Money | null;
  prompt: string | null;              // only PAYMENT_FOLLOWUP, e.g. "Did Rahul pay ₹1,000?"
}

export interface Dashboard {
  todaySales: Money;                  // sum of sale totals dated today (backend clock)
  todayCollected: Money;              // sum of payments dated today
  totalOutstanding: Money;            // sum of positive customer balances
  lowStock: Product[];
  topDebtors: Customer[];             // up to 3, highest balance first, balance > 0
  dueTaskCount: number;               // pending tasks with dueAt <= now
}

// ---------- Assistant ----------
export interface AssistantRequest {
  conversationId?: string;            // omit on first call; reuse the returned one afterwards
  message: string;
  taskId?: string;                    // set when replying to a due-task prompt
}

export interface AssistantResponse {
  conversationId: string;
  kind: "PROPOSAL" | "CLARIFICATION" | "ANSWER";
  reply: string;                      // ALWAYS show as the assistant bubble
  action: ProposedAction | null;      // non-null only when kind = "PROPOSAL"
}

export type WarningCode =
  | "NEW_CUSTOMER" | "PRICE_MISMATCH" | "LOW_STOCK_AFTER"
  | "METHOD_ASSUMED" | "PARTIAL_PAYMENT" | "OVERPAYMENT";

export type ProposedAction = {
  actionId: string;
  status: "PENDING_CONFIRMATION";
  warnings: { code: WarningCode; message: string }[];
} & (
  | { intent: "RECORD_SALE";    proposal: SaleProposal }
  | { intent: "RECORD_PAYMENT"; proposal: PaymentProposal }
  | { intent: "CREATE_TASK";    proposal: TaskProposal }
);

export interface TaskProposal {
  type: TaskType; title: string; dueAt: ISODateTime;
  customerId?: string | null; amount?: Money | null;
}

export interface SaleProposal {
  customer: { id: string | null; name: string; isNew: boolean };
  items: {
    productId: string; productName: string; quantity: number;
    unitPrice: Money; lineTotal: Money;
  }[];
  totalAmount: Money;
  paidAmount: Money;
  paymentMethod: PaymentMethod | null;  // null iff paidAmount = 0
  balanceAmount: Money;                 // backend-computed: totalAmount - paidAmount
  tasks: TaskProposal[];
}

export interface PaymentProposal {
  customer: { id: string; name: string };
  amount: Money;
  method: PaymentMethod;
  balanceAfter: Money;                  // backend-computed
  settlesTaskId: string | null;
}

export interface ConfirmResult {
  actionId: string;
  status: "EXECUTED";
  message: string;                      // e.g. "Sale recorded. Rahul owes ₹1,000."
  result: {
    saleId: string | null; paymentId: string | null;
    customerBalance: Money | null; taskIds: string[];
  };
}
