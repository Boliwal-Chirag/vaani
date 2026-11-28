-- =============================================================================
-- V1__schema.sql  –  VAANI initial database schema
-- Overview §5: every business-owned table carries business_id.
-- Money is integer rupees. Balance is computed, never stored.
-- =============================================================================

-- ---------------------------------------------------------------------------
-- businesses
-- ---------------------------------------------------------------------------
CREATE TABLE businesses (
    id   TEXT PRIMARY KEY,
    name TEXT NOT NULL
);

-- ---------------------------------------------------------------------------
-- customers
-- ---------------------------------------------------------------------------
CREATE TABLE customers (
    id          TEXT    PRIMARY KEY,
    business_id TEXT    NOT NULL REFERENCES businesses (id),
    name        TEXT    NOT NULL,
    phone       TEXT
);

CREATE INDEX idx_customers_business ON customers (business_id);

-- ---------------------------------------------------------------------------
-- products
-- ---------------------------------------------------------------------------
CREATE TABLE products (
    id                  TEXT    PRIMARY KEY,
    business_id         TEXT    NOT NULL REFERENCES businesses (id),
    name                TEXT    NOT NULL,
    unit                TEXT    NOT NULL,
    price               INTEGER NOT NULL CHECK (price >= 0),
    current_stock       INTEGER NOT NULL CHECK (current_stock >= 0),
    low_stock_threshold INTEGER NOT NULL CHECK (low_stock_threshold >= 0),
    -- Comma-separated Hinglish aliases for name resolution (e.g. "chawal,rice")
    aliases             TEXT    NOT NULL DEFAULT ''
);

CREATE INDEX idx_products_business ON products (business_id);

-- ---------------------------------------------------------------------------
-- sales
-- ---------------------------------------------------------------------------
CREATE TABLE sales (
    id               TEXT        PRIMARY KEY,
    business_id      TEXT        NOT NULL REFERENCES businesses (id),
    customer_id      TEXT        NOT NULL REFERENCES customers (id),
    total_amount     INTEGER     NOT NULL CHECK (total_amount >= 0),
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    source_action_id TEXT                 -- nullable: null for seeded rows
);

CREATE INDEX idx_sales_business    ON sales (business_id);
CREATE INDEX idx_sales_customer    ON sales (customer_id);
CREATE INDEX idx_sales_created_at  ON sales (created_at DESC);

-- ---------------------------------------------------------------------------
-- sale_items
-- ---------------------------------------------------------------------------
CREATE TABLE sale_items (
    id         TEXT    PRIMARY KEY,
    sale_id    TEXT    NOT NULL REFERENCES sales (id) ON DELETE CASCADE,
    product_id TEXT    NOT NULL REFERENCES products (id),
    quantity   INTEGER NOT NULL CHECK (quantity > 0),
    unit_price INTEGER NOT NULL CHECK (unit_price >= 0)
);

CREATE INDEX idx_sale_items_sale    ON sale_items (sale_id);
CREATE INDEX idx_sale_items_product ON sale_items (product_id);

-- ---------------------------------------------------------------------------
-- payments
-- ---------------------------------------------------------------------------
CREATE TABLE payments (
    id               TEXT        PRIMARY KEY,
    business_id      TEXT        NOT NULL REFERENCES businesses (id),
    customer_id      TEXT        NOT NULL REFERENCES customers (id),
    sale_id          TEXT                 REFERENCES sales (id),   -- nullable
    amount           INTEGER     NOT NULL CHECK (amount > 0),
    method           TEXT        NOT NULL CHECK (method IN ('CASH', 'UPI', 'CARD')),
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    source_action_id TEXT
);

CREATE INDEX idx_payments_business   ON payments (business_id);
CREATE INDEX idx_payments_customer   ON payments (customer_id);
CREATE INDEX idx_payments_sale       ON payments (sale_id);
CREATE INDEX idx_payments_created_at ON payments (created_at DESC);

-- ---------------------------------------------------------------------------
-- stock_movements
-- ---------------------------------------------------------------------------
CREATE TABLE stock_movements (
    id              TEXT        PRIMARY KEY,
    product_id      TEXT        NOT NULL REFERENCES products (id),
    quantity_change INTEGER     NOT NULL,   -- negative = outgoing, positive = incoming
    reason          TEXT        NOT NULL,
    ref_id          TEXT,                   -- sale_id or other reference
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_stock_movements_product ON stock_movements (product_id);

-- ---------------------------------------------------------------------------
-- tasks
-- ---------------------------------------------------------------------------
CREATE TABLE tasks (
    id               TEXT        PRIMARY KEY,
    business_id      TEXT        NOT NULL REFERENCES businesses (id),
    type             TEXT        NOT NULL CHECK (type IN ('SUPPLIER_CALL', 'PAYMENT_FOLLOWUP', 'GENERAL')),
    title            TEXT        NOT NULL,
    due_at           TIMESTAMPTZ NOT NULL,
    status           TEXT        NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'DONE')),
    customer_id      TEXT                 REFERENCES customers (id),
    amount           INTEGER              CHECK (amount >= 0),
    prompt           TEXT,                -- populated only for PAYMENT_FOLLOWUP
    source_action_id TEXT
);

CREATE INDEX idx_tasks_business ON tasks (business_id);
CREATE INDEX idx_tasks_status   ON tasks (status, due_at ASC);

-- ---------------------------------------------------------------------------
-- assistant_actions
-- ---------------------------------------------------------------------------
CREATE TABLE assistant_actions (
    id              TEXT        PRIMARY KEY,
    conversation_id TEXT        NOT NULL,
    intent          TEXT        NOT NULL CHECK (intent IN (
                                    'RECORD_SALE', 'RECORD_PAYMENT',
                                    'CREATE_TASK', 'QUERY_BALANCE',
                                    'QUERY_STOCK', 'UNKNOWN'
                                )),
    proposal_json   TEXT,       -- JSON blob; TEXT to avoid dependency on jsonb for portability
    status          TEXT        NOT NULL DEFAULT 'PENDING_CONFIRMATION'
                                    CHECK (status IN ('PENDING_CONFIRMATION', 'EXECUTED', 'CANCELLED')),
    result_json     TEXT,       -- populated after execution (idempotency cache)
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_assistant_actions_conversation ON assistant_actions (conversation_id);
CREATE INDEX idx_assistant_actions_status       ON assistant_actions (status);

-- ---------------------------------------------------------------------------
-- audit_logs
-- ---------------------------------------------------------------------------
CREATE TABLE audit_logs (
    id         TEXT        PRIMARY KEY,
    action_id  TEXT        NOT NULL REFERENCES assistant_actions (id),
    event      TEXT        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_audit_logs_action ON audit_logs (action_id);
