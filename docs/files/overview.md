# VAANI: Overview (scope and architecture)

VAANI is a voice-first business assistant for small retailers (kirana and general stores). A shopkeeper speaks or types a business event in Hinglish or English, and VAANI turns it into a reviewed, confirmed, correctly recorded transaction plus a follow-up.

This is a **hackathon prototype**. Anything not listed under "In scope" is out of scope.

Related docs:

- `docs/API.md`: the API contract and the source of truth for every request and response shape.
- `docs/BACKEND_TASKS.md`: the backend person's work.
- `docs/FRONTEND_TASKS.md`: the frontend person's work.

---

## 1. The one workflow we are building

> The shopkeeper records a sale → VAANI identifies the customer, products, quantities and payment → the owner reviews and confirms → the backend updates the sale, customer balance and stock → VAANI creates reminders → next day, VAANI asks whether the outstanding payment arrived → the owner confirms and the balance settles.

Everything we build either serves this workflow or is cut.

### Demo script (5 minutes)

| # | Scene | What the audience sees |
|---|---|---|
| 1 | Before | Home dashboard with seeded customers, stock and outstanding balances |
| 2 | Voice command | "Rahul ko paanch rice bag becha ₹2,500 mein, ₹1,500 cash diya, baaki kal dega. Kal subah supplier ko call yaad dilana." |
| 3 | Intelligence | Transcript, then a proposal card (customer, items, total, paid, balance, two reminders) |
| 4 | Confirmation | Edit one field, then Confirm |
| 5 | Proof | Rahul's balance is ₹1,000, rice stock is down by 5, ₹1,500 payment is in the ledger, two tasks are created |
| 6 | Next day | Presenter triggers "advance day". VAANI asks "Did Rahul pay ₹1,000?". Reply "haan, UPI se de diya", confirm, and the balance goes to ₹0 |

---

## 2. Scope

### In scope

- Mobile-first React PWA: Home dashboard, Assistant chat (voice and text), Customers (list and detail with ledger), Stock, Tasks.
- Voice to transcript to LLM extraction to **proposal** to owner confirmation to execution.
- Three actionable intents: `RECORD_SALE`, `RECORD_PAYMENT`, `CREATE_TASK`.
- Read-only answers such as "Rahul ka kitna baaki hai?".
- Partial payments and outstanding balances.
- Reminders and the next-day payment follow-up.
- Seeded demo shop with stable IDs.
- A dev-only "advance day" and "reset" control for the demo.

### Out of scope (do not build)

- Authentication and multi-user. There is one seeded business.
- Supplier management, product CRUD, customer CRUD screens. Data is seeded, and new customers appear only through a confirmed sale.
- Purchases and expenses, finance summary reports, analytics.
- Scribbling, multi-agent systems, vector DB, 14 languages. Only Hinglish and English.
- Push notifications. Due tasks are polled.
- Pagination, offline mode, i18n of the UI.

### Honest labelling for the pitch

- **Implemented:** the full sale to payment to stock to follow-up loop.
- **Mocked or seeded:** shop data, "tomorrow" (simulated by the demo clock).
- **Future vision:** everything under "Out of scope".

---

## 3. Core design rule

```
AI interprets  →  backend validates and calculates  →  owner approves  →  backend executes
```

1. **The LLM proposes, never executes.** It never touches the database and never decides whether an operation succeeded.
2. **The LLM returns names only.** It returns no IDs and no balances. The backend resolves names to IDs.
3. **The backend does all arithmetic.** Line totals, balances and stock are never taken from model output.
4. **No write happens without the owner's Confirm.** `/assistant/commands` creates a *proposal*, not a sale.
5. **Execution is atomic and idempotent.** One DB transaction, and `actionId` is the idempotency key.
6. **Text fallback always works.** If the microphone or STT fails, the user types.

---

## 4. Architecture

```mermaid
flowchart LR
  subgraph Client["React PWA (Vercel)"]
    UI[Screens + Chat]
    MIC[MediaRecorder]
  end
  subgraph Server["Spring Boot (Render)"]
    API[REST controllers]
    STT[SpeechService]
    LLM[LLMService + ActionParser]
    ASSIST[AssistantService]
    RESOLVE[Name resolver]
    TX[TransactionService]
    INV[InventoryService]
    TASK[TaskService]
  end
  DB[(PostgreSQL)]
  STTP[[STT provider]]
  LLMP[[LLM provider]]

  MIC -->|audio| API
  UI -->|text / confirm| API
  API --> STT --> STTP
  API --> ASSIST --> LLM --> LLMP
  ASSIST --> RESOLVE --> DB
  ASSIST -->|confirm| TX --> DB
  TX --> INV --> DB
  TX --> TASK --> DB
```

### Technology

| Layer | Choice |
|---|---|
| Frontend | React + TypeScript, Vite, Tailwind, installable PWA, mobile-first |
| Backend | Java + Spring Boot, Spring Data JPA, Flyway, springdoc (OpenAPI) |
| Database | PostgreSQL (managed) |
| AI | One LLM (structured JSON output) and one STT service. API keys live on the server only. |
| Hosting | Vercel (frontend), Render with Docker (backend) |
| Repo | One GitHub monorepo: `frontend/`, `backend/`, `docs/` |

Check the hackathon rules for any required Wispr Flow integration before locking the STT provider. `POST /voice/transcriptions` is optional if dictation happens client-side.

### Request flows

**A. New command (sale)**

1. The frontend sends the text (or audio, then text) to `POST /assistant/commands`.
2. `AssistantService` sends the message plus recent context and the current datetime to the LLM and gets untrusted JSON.
3. The backend resolves customer and product names, checks stock, and computes totals and balance.
4. The backend stores an `assistant_actions` row with status `PENDING_CONFIRMATION` and returns `kind: "PROPOSAL"`.
5. The user can `PATCH` edits (the backend recomputes) and then `POST .../confirm`.
6. Confirm runs one DB transaction: sale, items, payment, conditional stock deduction, tasks, audit log. Any failure rolls everything back.

**B. Question** ("Rahul ka kitna baaki hai?"): the backend reads the data and returns `kind: "ANSWER"`. No action is created.

**C. Ambiguity** (unknown product, two matching customers, insufficient stock): the backend returns `kind: "CLARIFICATION"` with a question. The user replies on the same `conversationId`.

**D. Next-day follow-up**

1. The frontend polls `GET /tasks/due` and shows the task's `prompt` as an assistant bubble.
2. The user replies. The frontend calls `POST /assistant/commands` with the `taskId`.
3. The backend returns a `RECORD_PAYMENT` proposal with `settlesTaskId`.
4. On confirm, the backend records the payment and marks the task `DONE`.

---

## 5. Data model (PostgreSQL)

Every business-owned table carries `business_id` (a single seeded row in the prototype). Money is stored as integer rupees. **A customer's balance is computed** (sum of sales minus sum of payments), never stored.

| Table | Key columns |
|---|---|
| `businesses` | id, name |
| `customers` | id, business_id, name, phone |
| `products` | id, business_id, name, unit, price, current_stock, low_stock_threshold, aliases (internal, for Hinglish matching) |
| `sales` | id, business_id, customer_id, total_amount, created_at, source_action_id |
| `sale_items` | id, sale_id, product_id, quantity, unit_price |
| `payments` | id, business_id, customer_id, sale_id (nullable), amount, method, created_at, source_action_id |
| `stock_movements` | id, product_id, quantity_change, reason, ref_id, created_at |
| `tasks` | id, business_id, type, title, due_at, status, customer_id, amount, source_action_id |
| `assistant_actions` | id, conversation_id, intent, proposal_json, status, result_json, created_at |
| `audit_logs` | id, action_id, event, created_at |

Stock deduction uses a conditional update (`UPDATE products SET current_stock = current_stock - :q WHERE id = :id AND current_stock >= :q`). Zero rows updated means `INSUFFICIENT_STOCK` and a full rollback.

---

## 6. How we work

- **Contract first.** `docs/API.md` is the contract. Changing a shape means a PR that edits `docs/API.md`, and both people approve it. No silent changes.
- **Independent builds.** The frontend builds against a mock layer that returns exactly the contract shapes. The backend builds against real PostgreSQL. Switching the frontend to the real backend means changing one base URL.
- **Stable seed IDs.** The mocks and the real backend share the same IDs (`cust-rahul`, `prod-rice`, ...).
- **Git.** One monorepo. `main` is protected. Work on `feat/<area>-<thing>` branches, open PRs, and the other person reviews. Each person commits under their own GitHub identity.
- **Milestones** (vertical slices; each ends with something demonstrable):

| M | Goal |
|---|---|
| M1 | Skeleton: frontend shell and backend `/health`, both deployed |
| M2 | Seeded read screens: dashboard, customers, products, sales, tasks |
| M3 | Text command to proposal card (no execution yet) |
| M4 | Voice to transcript to proposal |
| M5 | Edit, confirm and cancel: sale, payment and stock are written |
| M6 | Tasks, due-task prompt and the payment follow-up loop |
| M7 | Error handling, demo controls, real-phone testing, deploy and rehearse |

If time runs short, cut in this order: voice (keep the text fallback), editing proposals, the CREATE_TASK intent. The sale → payment → follow-up loop is never cut.
