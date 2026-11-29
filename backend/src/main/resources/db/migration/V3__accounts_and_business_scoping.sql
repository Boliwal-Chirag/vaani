CREATE TABLE app_users (
    id            TEXT PRIMARY KEY,
    business_id   TEXT NOT NULL REFERENCES businesses (id) ON DELETE CASCADE,
    email         TEXT NOT NULL,
    password_hash TEXT NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_app_users_email UNIQUE (email)
);

CREATE INDEX idx_app_users_business ON app_users (business_id);

ALTER TABLE assistant_actions ADD COLUMN business_id TEXT;
UPDATE assistant_actions SET business_id = 'biz-1' WHERE business_id IS NULL;
ALTER TABLE assistant_actions ALTER COLUMN business_id SET NOT NULL;
ALTER TABLE assistant_actions ADD CONSTRAINT fk_assistant_actions_business
    FOREIGN KEY (business_id) REFERENCES businesses (id) ON DELETE CASCADE;
CREATE INDEX idx_assistant_actions_business ON assistant_actions (business_id);
