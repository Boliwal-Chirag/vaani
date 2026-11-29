-- =============================================================================
-- V2__seed.sql  –  VAANI stable seed data
-- Source of truth: API.md §2. IDs and numbers MUST NOT change.
--
-- Customer balances are computed: SUM(sales.total_amount) - SUM(payments.amount).
-- Target opening balances:
--   cust-rahul   0    → no seeded activity
--   cust-sunita  1200 → 1 seeded sale, no payment
--   cust-amit    800  → 1 seeded sale, no payment
--   cust-priya   0    → no seeded activity
--   cust-vikram  450  → 1 seeded sale, no payment
--   cust-meena   0    → no seeded activity
--
-- Product stocks in API.md §2 are CURRENT levels (seed inserts them directly).
-- prod-dal (stock 18 < threshold 20) and prod-tea (stock 6 < threshold 10)
-- are intentionally below threshold from day one.
--
-- Seeded sale items use catalog unit prices where possible.
-- sale.total_amount is authoritative for balance computation.
-- =============================================================================

-- ---------------------------------------------------------------------------
-- Business
-- ---------------------------------------------------------------------------
INSERT INTO businesses (id, name) VALUES
    ('biz-1', 'Demo Kirana Store');

-- ---------------------------------------------------------------------------
-- Customers
-- ---------------------------------------------------------------------------
INSERT INTO customers (id, business_id, name, phone) VALUES
    ('cust-rahul',  'biz-1', 'Rahul',  NULL),
    ('cust-sunita', 'biz-1', 'Sunita', NULL),
    ('cust-amit',   'biz-1', 'Amit',   NULL),
    ('cust-priya',  'biz-1', 'Priya',  NULL),
    ('cust-vikram', 'biz-1', 'Vikram', NULL),
    ('cust-meena',  'biz-1', 'Meena',  NULL);

-- ---------------------------------------------------------------------------
-- Products
-- Stocks are the CURRENT levels from API.md §2.
-- Aliases are comma-separated Hinglish / common names for the name resolver.
-- ---------------------------------------------------------------------------
INSERT INTO products (id, business_id, name, unit, price, current_stock, low_stock_threshold, aliases) VALUES
    ('prod-rice',  'biz-1', 'Rice bag (25kg)',    'bag',    500, 40, 10, 'rice,chawal,basmati,chaawal'),
    ('prod-atta',  'biz-1', 'Wheat flour (10kg)', 'bag',    380, 25,  8, 'atta,wheat,flour,gehu,aata'),
    ('prod-sugar', 'biz-1', 'Sugar (1kg)',         'kg',     45, 60, 20, 'sugar,cheeni,chini,shakkar'),
    ('prod-dal',   'biz-1', 'Toor dal (1kg)',      'kg',    140, 18, 20, 'dal,toor,arhar,daal,toor dal,arhar dal'),
    ('prod-oil',   'biz-1', 'Sunflower oil (1L)',  'litre', 160, 30, 12, 'oil,tel,sunflower,cooking oil,refined oil'),
    ('prod-tea',   'biz-1', 'Tea (250g)',           'pack', 120,  6, 10, 'tea,chai,chay,chai patti'),
    ('prod-salt',  'biz-1', 'Salt (1kg)',           'pack',  22, 50, 15, 'salt,namak'),
    ('prod-soap',  'biz-1', 'Soap bar',             'piece', 35, 45, 20, 'soap,sabun,saabun,bar soap');

-- ---------------------------------------------------------------------------
-- Seeded sales to establish opening balances
-- All dated 2026-11-01 so they appear before any demo activity.
--
-- Sunita  balance 1200:
--   2 × Rice bag (500) = 1000
--   2 × Sugar (45)     =   90
--   1 × Oil (160)      =  160
--   items subtotal = 1250  → sale total_amount = 1200 (small negotiated discount; total is authoritative)
--
-- Amit  balance 800:
--   2 × Wheat flour (380) = 760
--   1 × Salt (22)         =  22
--   items subtotal = 782  → sale total_amount = 800 (credit tabs often round up; total is authoritative)
--
-- Vikram  balance 450:
--   1 × Wheat flour (380) = 380
--   2 × Soap bar (35)     =  70
--   items subtotal = 450  → sale total_amount = 450 ✓ (exact)
-- ---------------------------------------------------------------------------

-- ---- Sunita ----------------------------------------------------------------
INSERT INTO sales (id, business_id, customer_id, total_amount, created_at) VALUES
    ('sale-seed-sunita', 'biz-1', 'cust-sunita', 1200,
     '2026-11-01T10:00:00+05:30');

INSERT INTO sale_items (id, sale_id, product_id, quantity, unit_price) VALUES
    ('sitem-seed-sunita-1', 'sale-seed-sunita', 'prod-rice',  2, 500),
    ('sitem-seed-sunita-2', 'sale-seed-sunita', 'prod-sugar', 2,  45),
    ('sitem-seed-sunita-3', 'sale-seed-sunita', 'prod-oil',   1, 160);

-- ---- Amit ------------------------------------------------------------------
INSERT INTO sales (id, business_id, customer_id, total_amount, created_at) VALUES
    ('sale-seed-amit', 'biz-1', 'cust-amit', 800,
     '2026-11-01T11:00:00+05:30');

INSERT INTO sale_items (id, sale_id, product_id, quantity, unit_price) VALUES
    ('sitem-seed-amit-1', 'sale-seed-amit', 'prod-atta', 2, 380),
    ('sitem-seed-amit-2', 'sale-seed-amit', 'prod-salt', 1,  22);

-- ---- Vikram ----------------------------------------------------------------
INSERT INTO sales (id, business_id, customer_id, total_amount, created_at) VALUES
    ('sale-seed-vikram', 'biz-1', 'cust-vikram', 450,
     '2026-11-01T12:00:00+05:30');

INSERT INTO sale_items (id, sale_id, product_id, quantity, unit_price) VALUES
    ('sitem-seed-vikram-1', 'sale-seed-vikram', 'prod-atta', 1, 380),
    ('sitem-seed-vikram-2', 'sale-seed-vikram', 'prod-soap', 2,  35);

-- ---------------------------------------------------------------------------
-- Stock movements for seeded sales
-- The product stocks in the INSERT above are ALREADY the post-sale levels;
-- we record movements so the audit trail is consistent.
-- ---------------------------------------------------------------------------

-- Sunita's sale consumed: 2 rice, 2 sugar, 1 oil
INSERT INTO stock_movements (id, product_id, quantity_change, reason, ref_id, created_at) VALUES
    ('smov-seed-sunita-1', 'prod-rice',  -2, 'SALE', 'sale-seed-sunita', '2026-11-01T10:00:00+05:30'),
    ('smov-seed-sunita-2', 'prod-sugar', -2, 'SALE', 'sale-seed-sunita', '2026-11-01T10:00:00+05:30'),
    ('smov-seed-sunita-3', 'prod-oil',   -1, 'SALE', 'sale-seed-sunita', '2026-11-01T10:00:00+05:30');

-- Amit's sale consumed: 2 atta, 1 salt
INSERT INTO stock_movements (id, product_id, quantity_change, reason, ref_id, created_at) VALUES
    ('smov-seed-amit-1', 'prod-atta', -2, 'SALE', 'sale-seed-amit', '2026-11-01T11:00:00+05:30'),
    ('smov-seed-amit-2', 'prod-salt', -1, 'SALE', 'sale-seed-amit', '2026-11-01T11:00:00+05:30');

-- Vikram's sale consumed: 1 atta, 2 soap
INSERT INTO stock_movements (id, product_id, quantity_change, reason, ref_id, created_at) VALUES
    ('smov-seed-vikram-1', 'prod-atta', -1, 'SALE', 'sale-seed-vikram', '2026-11-01T12:00:00+05:30'),
    ('smov-seed-vikram-2', 'prod-soap', -2, 'SALE', 'sale-seed-vikram', '2026-11-01T12:00:00+05:30');
