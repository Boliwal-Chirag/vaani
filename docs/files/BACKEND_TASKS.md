# Backend tasks (Java + Spring Boot + PostgreSQL)

You own: the database, the REST API, the LLM and STT integration, validation, transactions and deployment.
Your source of truth is `docs/API.md`. Match its shapes exactly. If something is missing or wrong, change it through a PR to that file, not silently in code.

## Rules

1. **The LLM proposes, the backend decides.** The LLM output is untrusted. It returns names only (no IDs, no balances). You resolve IDs and compute all numbers.
2. **`/assistant/commands` never writes business data.** It only creates an `assistant_actions` row.
3. **Confirm is atomic and idempotent.** One transaction, and `actionId` is the idempotency key.
4. **Keep AI code separate from business code** (`ai/` vs `service/`) so each can be tested alone.
5. **Money is `int`/`long` rupees.** No `double` anywhere near money.
6. **Use a `Clock` bean** for "now" (Asia/Kolkata). Never call `LocalDateTime.now()` directly. The demo's advance-day depends on it.
7. **API keys only in environment variables.** Commit `.env.example`, never real keys.

## Suggested structure

```
backend/src/main/java/com/vaani/
  config/        Clock bean, CORS, springdoc, demo profile
  controller/    Assistant, Voice, Customer, Product, Sale, Task, Dashboard, Demo
  service/       AssistantService, TransactionService, InventoryService,
                 CustomerService, TaskService, NameResolver
  ai/            LLMService, SpeechService, ActionParser (JSON -> internal DTO)
  repository/  entity/  dto/  exception/
```

---

## M1: Skeleton

- [ ] Spring Boot project (Web, JPA, Validation, PostgreSQL, Flyway, springdoc).
- [ ] `GET /api/v1/health` returns `{ "status": "ok" }`.
- [ ] Global exception handler that returns the `{ error: { code, message } }` shape with the HTTP codes from `API.md`.
- [ ] CORS for the Vercel origin and `http://localhost:5173`.
- [ ] Dockerfile. Deploy to Render with a managed PostgreSQL. Share the live URL with the frontend person.
- [ ] `.env.example` with `DATABASE_URL`, `LLM_API_KEY`, `STT_API_KEY`, `ALLOWED_ORIGIN`.

**Done when:** the frontend person can hit `/health` on the deployed URL.

## M2: Schema, seed and read endpoints

- [ ] Flyway `V1__schema.sql` for the tables in `docs/overview.md` §5. Include `business_id` on business-owned tables.
- [ ] Flyway `V2__seed.sql` (or a seeder) that creates the exact IDs and numbers in `API.md` §2. Starting balances are created through seeded sales and payments, not a stored balance column.
- [ ] Balance is computed (sum of sales minus sum of payments per customer). Add a repository query or SQL view.
- [ ] Endpoints: `GET /dashboard`, `/customers`, `/customers/{id}` (ledger newest first with running `balanceAfter`), `/products` (`isLowStock`), `/sales` (max 20), `/tasks`, `/tasks/due`, `POST /tasks/{id}/complete`.
- [ ] `POST /tasks/{id}/complete` rejects `PAYMENT_FOLLOWUP` with `VALIDATION_ERROR`.
- [ ] springdoc OpenAPI is available at `/swagger-ui.html`.

**Done when:** every read endpoint returns the exact shape in `API.md` against seeded data, and a quick check in Postman matches the TypeScript types.

## M3: Text command to proposal (no execution)

- [ ] `LLMService`: one call to the LLM with structured JSON output. The prompt includes the current datetime from `Clock`, the list of intents, the rules for vague times ("kal subah" is 09:00), and a few Hinglish examples. The model returns names only.
- [ ] Internal DTO and `ActionParser` for the LLM JSON. Treat parse failure or timeout as `LLM_UNAVAILABLE`.
- [ ] Intents the LLM can return: `RECORD_SALE`, `RECORD_PAYMENT`, `CREATE_TASK`, `QUERY_BALANCE`, `QUERY_STOCK`, `UNKNOWN`.
- [ ] `NameResolver`: normalise (lowercase, trim, strip punctuation), then exact match, alias match (products have an internal `aliases` list, e.g. "chawal" matches rice), then fuzzy match (Levenshtein or trigram) with a threshold. Returns one match, many or none.
- [ ] `AssistantService` pipeline: LLM output, resolve names, check stock, compute `lineTotal`, `totalAmount`, `balanceAmount` and warnings, save `assistant_actions` (`PENDING_CONFIRMATION`), build the response. Apply every rule in `API.md` §5.
- [ ] Reply text comes from templates filled with computed values. Never use numbers from the LLM's prose.
- [ ] `CLARIFICATION` cases: product not found, several customers match, insufficient stock at proposal time.
- [ ] `ANSWER` cases: balance and stock questions read from the DB.
- [ ] Conversation context: keep the last ~10 messages per `conversationId` (in memory is fine) and pass them to the LLM, so a clarification reply works.
- [ ] Default `PAYMENT_FOLLOWUP` task (next day 10:00) when `balanceAmount > 0`.
- [ ] `POST /assistant/commands` endpoint.

**Done when:** the Rahul example returns exactly the §6.1 payload. "Rahul ka kitna baaki hai?" returns an `ANSWER`. "5 cheeni" returns a `CLARIFICATION`.

## M4: Voice

- [ ] `SpeechService` plus `POST /voice/transcriptions` (multipart `audio`). Accept `audio/webm` and `audio/mp4`.
- [ ] Hinglish hint or prompt to the STT provider if it supports one.
- [ ] STT failure returns `LLM_UNAVAILABLE`.
- [ ] Check the hackathon rules for a required Wispr Flow integration. If dictation is client-side, this endpoint stays as a fallback.

**Done when:** a recorded Rahul sentence turns into a usable transcript.

## M5: Edit, confirm, cancel

- [ ] `PATCH /assistant/actions/{id}`: accept the full proposal, ignore computed fields, re-resolve, recalculate, re-validate stock, save, return the fresh `ProposedAction`. Only pending actions are editable (`ACTION_NOT_PENDING` otherwise). `totalAmount: null` means recalculate.
- [ ] `POST .../confirm` runs in **one `@Transactional` method** in this order:
  1. Lock and check the action is `PENDING_CONFIRMATION` (if already `EXECUTED`, return the stored `result_json`).
  2. Re-validate the proposal (customer exists or create it, products exist).
  3. Create the customer if `isNew`.
  4. Insert the sale and sale items.
  5. Insert the payment (if `paidAmount > 0`) linked to the sale.
  6. Deduct stock with `UPDATE products SET current_stock = current_stock - :q WHERE id = :id AND current_stock >= :q`. If 0 rows change, throw `INSUFFICIENT_STOCK` and roll back.
  7. Insert `stock_movements`.
  8. Insert tasks.
  9. Write `audit_logs` and save `result_json`, then set status to `EXECUTED`.
- [ ] `RECORD_PAYMENT` execution: insert the payment (`sale_id` null), mark `settlesTaskId` as `DONE`, write the audit log.
- [ ] `CREATE_TASK` execution: insert the task.
- [ ] `POST .../cancel`.
- [ ] Return `ConfirmResult` with the exact shape and a `message` built from a template.

**Done when:** after confirming Rahul's sale, the DB shows the sale, items, the ₹1,500 payment, stock down by 5, two tasks, and Rahul's computed balance is ₹1,000. A second confirm returns the same result and adds nothing.

## M6: Follow-up loop

- [ ] Task `prompt` for `PAYMENT_FOLLOWUP` is generated as "Did {name} pay ₹{amount}?".
- [ ] When `taskId` is on a command, add the task context (customer, amount) to the LLM prompt and build a `RECORD_PAYMENT` proposal with `settlesTaskId`, `amount` defaulting to `task.amount`, and warnings for partial or overpayment.
- [ ] `/tasks/due` uses `Clock`.
- [ ] `POST /demo/advance-day` and `POST /demo/reset`, enabled by the `demo` profile. The Clock bean must be mutable in demo mode.

**Done when:** the full demo runs through the API: sale, advance day, due task, reply, confirm, and Rahul's balance is 0.

## M7: Hardening and deploy

- [ ] Tests that matter (JUnit, with Testcontainers if time allows):
  - balance computation
  - confirm idempotency (double confirm creates one sale)
  - insufficient stock rolls back everything (no sale, no payment, no tasks)
  - concurrent confirms cannot oversell
  - `NameResolver` cases (alias, typo, ambiguous)
  - PATCH recalculation
- [ ] Log every LLM request and response (without keys) to make demo failures debuggable.
- [ ] LLM timeout (about 10s) and one retry.
- [ ] Verify `/demo/reset` restores the exact §2 seed.
- [ ] Rehearse the demo script against the deployed backend. Keep a 2-3 sentence list of known-good phrases to demo.

## Not doing

Auth, suppliers API, product or customer CRUD, finance summary, stock movement API, pagination, websockets, multi-agent anything.

## Prompting AI for your code

Give the assistant one module at a time and the relevant part of `API.md`. Ask it to inspect existing code first. Read generated code carefully for SQL, transaction boundaries and money arithmetic before you commit it.
