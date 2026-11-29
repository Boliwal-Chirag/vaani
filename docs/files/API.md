# VAANI API Contract (prototype v0.2)

This file is the source of truth for the frontend and the backend. Any change to a shape, endpoint or rule goes through a PR that edits this file and is approved by both people.

## 1. Conventions

- **Base URL:** `/api/v1`. JSON only (except the audio upload). Field names are camelCase.
- **Authentication:** `POST /auth/register` creates an email/password account and a new, empty shop. `POST /auth/login` returns a bearer access token. Every other API route except `GET /health` requires `Authorization: Bearer <accessToken>`. The verified token determines the current `business_id`; clients cannot choose a shop ID for data queries.
- **IDs** are opaque strings. The frontend never parses them.
- **Money** is an integer in rupees (no decimals, no floats). This is a deliberate prototype shortcut. The frontend formats with `Intl.NumberFormat("en-IN")`.
- **Dates** are ISO 8601 with offset, e.g. `2026-11-28T09:00:00+05:30`. The backend runs in `Asia/Kolkata`. The frontend never uses its own clock for business logic (see `/demo/advance-day`).
- **Lists** are returned as bare JSON arrays. No pagination.
- **Errors** always look like this:

```json
{ "error": { "code": "INSUFFICIENT_STOCK", "message": "Only 3 rice bags in stock" } }
```

| Code | HTTP | Meaning |
|---|---|---|
| `VALIDATION_ERROR` | 400 | Malformed or invalid request |
| `NOT_FOUND` | 404 | Unknown ID |
| `INSUFFICIENT_STOCK` | 409 | Stock too low at edit or confirm time |
| `ACTION_NOT_PENDING` | 409 | Action was already cancelled, or already executed (for edit and cancel) |
| `LLM_UNAVAILABLE` | 502 | The LLM or STT provider failed or timed out. The frontend should offer to retry or type instead. |

`message` is always safe to show to the user.

- **Chat history lives in frontend memory.** There is no messages endpoint. The backend keeps its own short conversation context per `conversationId` (in memory is fine for the prototype).
- **CORS:** the backend allows the Vercel frontend origin and `http://localhost:5173`.

## 1.1 Authentication

`POST /auth/register` accepts `{ "shopName": "Sharma Kirana", "email": "owner@example.com", "password": "at least 10 characters" }` and `POST /auth/login` accepts `{ "email": "owner@example.com", "password": "..." }`. Both return an `AuthResponse` containing a 12-hour `accessToken`, token type, expiry, and account/shop identity. Passwords are stored as BCrypt hashes. Reusing an email returns 409; invalid credentials return 401.

New shops start with no customers, products, sales, or balances. Create their real inventory with `POST /products` before recording sales. The original seeded `biz-1` remains the prototype fixture and is not copied into new accounts.

---

## 2. Seed data (stable IDs)

The backend seeds this minimum and the frontend mock layer uses the same IDs. The backend may add more records but must not change these IDs or the Rahul numbers.

**Customers**

| id | name | starting balance |
|---|---|---|
| `cust-rahul` | Rahul | 0 |
| `cust-sunita` | Sunita | 1200 |
| `cust-amit` | Amit | 800 |
| `cust-priya` | Priya | 0 |
| `cust-vikram` | Vikram | 450 |
| `cust-meena` | Meena | 0 |

**Products**

| id | name | unit | price | stock | low-stock threshold |
|---|---|---|---|---|---|
| `prod-rice` | Rice bag (25kg) | bag | 500 | 40 | 10 |
| `prod-atta` | Wheat flour (10kg) | bag | 380 | 25 | 8 |
| `prod-sugar` | Sugar (1kg) | kg | 45 | 60 | 20 |
| `prod-dal` | Toor dal (1kg) | kg | 140 | 18 | 20 |
| `prod-oil` | Sunflower oil (1L) | litre | 160 | 30 | 12 |
| `prod-tea` | Tea (250g) | pack | 120 | 6 | 10 |
| `prod-salt` | Salt (1kg) | pack | 22 | 50 | 15 |
| `prod-soap` | Soap bar | piece | 35 | 45 | 20 |

`prod-dal` and `prod-tea` start below threshold so the dashboard shows low-stock items.

---

## 3. Types (TypeScript is the source of truth)

```ts
type Money = number;            // integer rupees
type ISODateTime = string;      // 2026-11-28T09:00:00+05:30
type PaymentMethod = "CASH" | "UPI" | "CARD";
type TaskType = "SUPPLIER_CALL" | "PAYMENT_FOLLOWUP" | "GENERAL";

interface ApiError { error: { code: string; message: string } }

// ---------- Resources ----------
interface Customer {
  id: string; name: string; phone: string | null;
  outstandingBalance: Money;          // computed: sales - payments (can be negative = credit)
}

interface LedgerEntry {
  id: string; date: ISODateTime;
  type: "SALE" | "PAYMENT";
  description: string;                // "5 × Rice bag (25kg)" or "Payment (UPI)"
  amount: Money;                      // always positive; type tells direction
  balanceAfter: Money;
}
interface CustomerDetail extends Customer { ledger: LedgerEntry[] }   // newest first

interface Product {
  id: string; name: string; unit: string; price: Money;
  currentStock: number; lowStockThreshold: number;
  isLowStock: boolean;                // currentStock < lowStockThreshold
}

interface SaleItem {
  productId: string; productName: string;
  quantity: number; unitPrice: Money; lineTotal: Money;
}
interface Sale {
  id: string; date: ISODateTime;
  customerId: string; customerName: string;
  items: SaleItem[];
  totalAmount: Money; paidAmount: Money; balanceAmount: Money;
}

interface Task {
  id: string; type: TaskType; title: string; dueAt: ISODateTime;
  status: "PENDING" | "DONE";
  customerId: string | null;
  amount: Money | null;
  prompt: string | null;              // only PAYMENT_FOLLOWUP, e.g. "Did Rahul pay ₹1,000?"
}

interface Dashboard {
  todaySales: Money;                  // sum of sale totals dated today (backend clock)
  todayCollected: Money;              // sum of payments dated today
  totalOutstanding: Money;            // sum of positive customer balances
  lowStock: Product[];
  topDebtors: Customer[];             // up to 3, highest balance first, balance > 0
  dueTaskCount: number;               // pending tasks with dueAt <= now
}

// ---------- Assistant ----------
interface AssistantRequest {
  conversationId?: string;            // omit on first call; reuse the returned one afterwards
  message: string;
  taskId?: string;                    // set when replying to a due-task prompt
}

interface AssistantResponse {
  conversationId: string;
  kind: "PROPOSAL" | "CLARIFICATION" | "ANSWER";
  reply: string;                      // ALWAYS show as the assistant bubble
  action: ProposedAction | null;      // non-null only when kind = "PROPOSAL"
}

type WarningCode =
  | "NEW_CUSTOMER" | "PRICE_MISMATCH" | "LOW_STOCK_AFTER"
  | "METHOD_ASSUMED" | "PARTIAL_PAYMENT" | "OVERPAYMENT";

type ProposedAction = {
  actionId: string;
  status: "PENDING_CONFIRMATION";
  warnings: { code: WarningCode; message: string }[];
} & (
  | { intent: "RECORD_SALE";    proposal: SaleProposal }
  | { intent: "RECORD_PAYMENT"; proposal: PaymentProposal }
  | { intent: "CREATE_TASK";    proposal: TaskProposal }
);

interface TaskProposal {
  type: TaskType; title: string; dueAt: ISODateTime;
  customerId?: string | null; amount?: Money | null;
}

interface SaleProposal {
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

interface PaymentProposal {
  customer: { id: string; name: string };
  amount: Money;
  method: PaymentMethod;
  balanceAfter: Money;                  // backend-computed
  settlesTaskId: string | null;
}

interface ConfirmResult {
  actionId: string;
  status: "EXECUTED";
  message: string;                      // e.g. "Sale recorded. Rahul owes ₹1,000."
  result: {
    saleId: string | null; paymentId: string | null;
    customerBalance: Money | null; taskIds: string[];
  };
}
```

---

## 4. Endpoints (18)

### Read endpoints

| Method | Path | Returns |
|---|---|---|
| GET | `/dashboard` | `Dashboard` |
| GET | `/customers` | `Customer[]`, balance descending, then name |
| GET | `/customers/{id}` | `CustomerDetail`, or 404 |
| GET | `/products` | `Product[]`, by name |
| POST | `/products` | Creates a product in the authenticated shop and returns `Product` |
| GET | `/sales` | `Sale[]`, newest first, max 20 |
| GET | `/tasks?status=PENDING` | `Task[]`, by `dueAt` ascending. `status` is `PENDING` (default) or `DONE`. |
| GET | `/tasks/due` | `Task[]`: pending tasks with `dueAt <= now` (backend clock) |

### Tasks

`POST /tasks/{id}/complete` has no body and returns the updated `Task`.

- Allowed only for `GENERAL` and `SUPPLIER_CALL`.
- A `PAYMENT_FOLLOWUP` task can only be closed by confirming a `RECORD_PAYMENT` action that has `settlesTaskId`. Calling complete on it returns `VALIDATION_ERROR`.

### Voice

`POST /voice/transcriptions` takes `multipart/form-data` with a single `audio` field.

**Audio format (changed):** Gemini only accepts WAV, MP3, AIFF, AAC, OGG and FLAC, and browsers record WebM or MP4, so the frontend converts the recording to WAV before uploading: decode with `AudioContext`, resample to 16 kHz, mono, 16-bit PCM, and send it as `audio/wav`. A 5 to 10 second command is a few hundred KB. The backend limit is 5 MB per upload.

The backend accepts `audio/wav` (the format the frontend must send) and, best effort, `audio/mpeg`, `audio/ogg`, `audio/flac`, `audio/aac` and `audio/aiff`. Any other type returns `VALIDATION_ERROR` (400). Raw `audio/webm` and `audio/mp4` are not supported.

It returns:

```json
{ "transcript": "Rahul ko paanch rice bag becha 2500 mein..." }
```

- An empty transcript (`""`) means no speech was heard. The frontend shows "I didn't catch that" and does not call `/assistant/commands`.
- Hindi words are returned in Roman letters and numbers as digits. The frontend shows the transcript as an editable preview before sending it as a command.
- Failure returns `LLM_UNAVAILABLE` (502).
- If the Wispr Flow rules require client-side dictation, or the upload fails, the frontend skips this endpoint and calls `/assistant/commands` with the dictated or typed text. The assistant also accepts speech-recognition output, including Devanagari script and spoken number words ("do hazaar paanch sau").

### Assistant

**`POST /assistant/commands`** takes an `AssistantRequest` and returns an `AssistantResponse`. It never writes business data.

| `kind` | When | `action` |
|---|---|---|
| `PROPOSAL` | The message maps to a write intent | present |
| `CLARIFICATION` | The backend needs one more answer (see rules below) | `null` |
| `ANSWER` | A question, small talk, or an unsupported request | `null` |

**`PATCH /assistant/actions/{id}`** takes `{ "proposal": <same shape as the action's proposal> }` and returns a refreshed `ProposedAction`. Only a pending action can be edited, otherwise `ACTION_NOT_PENDING`.

- The frontend sends back the whole proposal with its edits.
- The backend **ignores** computed fields (`lineTotal`, `unitPrice`, `balanceAmount`, `balanceAfter`) and re-resolves and recalculates everything.
- Editable fields for `SaleProposal`: `customer.name` (or `customer.id`), `items[].productId`, `items[].quantity`, `totalAmount`, `paidAmount`, `paymentMethod`, and `tasks[]` (edit, add or remove).
- `totalAmount: null` in a PATCH body means "recalculate from catalog prices".
- Editing quantities without touching the total: the frontend sends `totalAmount: null`.
- A change that would exceed stock returns `INSUFFICIENT_STOCK` (409), and the previous proposal is kept.

**`POST /assistant/actions/{id}/confirm`** has no body and returns a `ConfirmResult`. It runs in one DB transaction. `actionId` is the idempotency key:

- Confirming an already `EXECUTED` action returns the **same 200 result** and creates nothing new.
- Confirming a `CANCELLED` action returns `ACTION_NOT_PENDING`.
- If stock changed since the proposal, it returns `INSUFFICIENT_STOCK` and the action stays pending, so the user can edit it.

**`POST /assistant/actions/{id}/cancel`** returns `{ "actionId": "...", "status": "CANCELLED" }`. Cancelling an `EXECUTED` action returns `ACTION_NOT_PENDING`. Cancelling an already cancelled action returns the same 200.

### Demo (dev only)

| Method | Path | Behaviour |
|---|---|---|
| POST | `/demo/advance-day` | Moves the backend clock forward 24h. Returns `{ "now": ISODateTime }`. |
| POST | `/demo/reset` | Wipes and reseeds the DB and resets the clock. Returns `{ "now": ISODateTime }`. |

These are only enabled when the `demo` Spring profile is on. Both are on for the hackathon deployment.

---

## 5. Assistant behaviour rules

These are the rules both sides rely on.

**Resolving names**

- **Customer:** an exact or fuzzy match gives `customer.id` and `isNew: false`. **No match creates a new customer** (`id: null`, `isNew: true`, warning `NEW_CUSTOMER`). **Several matches** return `CLARIFICATION` ("Which Rahul: Rahul Sharma or Rahul Verma?").
- **Product:** no match returns `CLARIFICATION` ("I couldn't find 'cheeni' in your products"). The backend matches against product names and internal aliases (e.g. "chawal" matches rice).
- **Insufficient stock at proposal time** returns `CLARIFICATION` ("Only 3 rice bags in stock. Sell 3 instead?") and no action is created. At PATCH or confirm time it is the `INSUFFICIENT_STOCK` error.

**Amounts**

- Items always use the catalog `unitPrice`.
- `totalAmount` is what the user said, if stated. Otherwise it is the sum of the lines.
- If the stated total differs from the sum of the lines, the proposal keeps the stated total and adds a `PRICE_MISMATCH` warning.
- `balanceAmount = totalAmount - paidAmount`. The LLM's own arithmetic is ignored.
- `paymentMethod` is `null` iff `paidAmount = 0`. If money was paid and no method was stated, it defaults to `CASH` with a `METHOD_ASSUMED` warning.
- After a sale, if any item would fall below its threshold, add `LOW_STOCK_AFTER`.

**Tasks inside a sale proposal**

- A `SUPPLIER_CALL` (or other task) is included when the user asked for it.
- If `balanceAmount > 0`, the backend ensures one `PAYMENT_FOLLOWUP` task exists. It uses the date the user stated, or **defaults to the next day at 10:00**. The owner can remove it in the confirmation card.
- Vague times: "kal subah" is 09:00 next day, "shaam" is 18:00, and a date with no time is 09:00.

**Replying to a due task (`taskId` set)**

- The backend injects the task's customer and amount as context.
- "haan, UPI se de diya" returns a `RECORD_PAYMENT` proposal with `amount` defaulting to `task.amount`, `method` as stated, and `settlesTaskId = taskId`.
- A payment lower than the balance adds `PARTIAL_PAYMENT`. A payment higher than the balance adds `OVERPAYMENT` (the balance goes negative and is shown as credit).
- On confirm, the payment is recorded and the task is marked `DONE`.
- "Nahi, kal dega" may return a `CREATE_TASK` proposal that reschedules the follow-up. This is a stretch goal.

**Questions** ("Rahul ka kitna baaki hai?", "kitna rice bacha hai?") return `ANSWER`. The backend reads the numbers from the DB and builds the `reply` itself.

**All `reply` text is built by the backend from templates and computed values**, never copied from LLM-generated numbers. Language: English with simple wording.

---

## 6. Example payloads

### 6.1 Sale proposal (Rahul)

`POST /assistant/commands`

```json
{ "message": "Rahul ko paanch rice bag becha 2500 mein, 1500 cash diya, baaki kal dega. Kal subah supplier ko call yaad dilana." }
```

Response:

```json
{
  "conversationId": "conv-1",
  "kind": "PROPOSAL",
  "reply": "Sold 5 rice bags to Rahul for ₹2,500, ₹1,500 paid. Confirm?",
  "action": {
    "actionId": "act-456",
    "status": "PENDING_CONFIRMATION",
    "intent": "RECORD_SALE",
    "warnings": [],
    "proposal": {
      "customer": { "id": "cust-rahul", "name": "Rahul", "isNew": false },
      "items": [{ "productId": "prod-rice", "productName": "Rice bag (25kg)",
                  "quantity": 5, "unitPrice": 500, "lineTotal": 2500 }],
      "totalAmount": 2500, "paidAmount": 1500, "paymentMethod": "CASH",
      "balanceAmount": 1000,
      "tasks": [
        { "type": "SUPPLIER_CALL", "title": "Call supplier",
          "dueAt": "2026-11-28T09:00:00+05:30" },
        { "type": "PAYMENT_FOLLOWUP", "title": "Collect ₹1,000 from Rahul",
          "customerId": "cust-rahul", "amount": 1000,
          "dueAt": "2026-11-28T10:00:00+05:30" }
      ]
    }
  }
}
```

### 6.2 Edit (change quantity to 4)

`PATCH /assistant/actions/act-456`

```json
{ "proposal": {
    "customer": { "id": "cust-rahul", "name": "Rahul", "isNew": false },
    "items": [{ "productId": "prod-rice", "productName": "Rice bag (25kg)",
                "quantity": 4, "unitPrice": 500, "lineTotal": 2500 }],
    "totalAmount": null, "paidAmount": 1500, "paymentMethod": "CASH",
    "balanceAmount": 1000, "tasks": [] } }
```

The response is a `ProposedAction` with `lineTotal: 2000`, `totalAmount: 2000`, `balanceAmount: 500`, and the follow-up task amount recalculated.

### 6.3 Confirm

`POST /assistant/actions/act-456/confirm`

```json
{ "actionId": "act-456", "status": "EXECUTED",
  "message": "Sale recorded. Rahul owes ₹1,000.",
  "result": { "saleId": "sale-123", "paymentId": "pay-124",
              "customerBalance": 1000, "taskIds": ["task-7", "task-8"] } }
```

### 6.4 Question

```json
{ "conversationId": "conv-1", "kind": "ANSWER",
  "reply": "Rahul owes ₹1,000.", "action": null }
```

### 6.5 Clarification

```json
{ "conversationId": "conv-1", "kind": "CLARIFICATION",
  "reply": "I couldn't find 'cheeni' in your products. Did you mean Sugar (1kg)?", "action": null }
```

The user answers "haan" on the same `conversationId`.

### 6.6 Next-day follow-up

1. `GET /tasks/due` returns:

```json
[{ "id": "task-8", "type": "PAYMENT_FOLLOWUP", "title": "Collect ₹1,000 from Rahul",
   "dueAt": "2026-11-28T10:00:00+05:30", "status": "PENDING",
   "customerId": "cust-rahul", "amount": 1000, "prompt": "Did Rahul pay ₹1,000?" }]
```

2. The frontend shows the `prompt` as an assistant bubble. The user replies "haan, UPI se de diya".
3. `POST /assistant/commands` with `{ "conversationId": "conv-1", "message": "haan, UPI se de diya", "taskId": "task-8" }` returns:

```json
{ "conversationId": "conv-1", "kind": "PROPOSAL",
  "reply": "Record ₹1,000 UPI payment from Rahul? His balance will be ₹0.",
  "action": { "actionId": "act-789", "status": "PENDING_CONFIRMATION",
    "intent": "RECORD_PAYMENT", "warnings": [],
    "proposal": { "customer": { "id": "cust-rahul", "name": "Rahul" },
                  "amount": 1000, "method": "UPI",
                  "balanceAfter": 0, "settlesTaskId": "task-8" } } }
```

4. Confirm records the payment and marks `task-8` as `DONE`.

### 6.7 Error

```json
{ "error": { "code": "INSUFFICIENT_STOCK", "message": "Only 3 Rice bag (25kg) in stock" } }
```

---

## 7. Changelog

| Version | Change |
|---|---|
| 0.1 | Initial contract |
