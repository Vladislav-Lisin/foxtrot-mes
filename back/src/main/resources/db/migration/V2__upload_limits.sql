ALTER TABLE pending_uploads ADD COLUMN created_at timestamptz NOT NULL DEFAULT now();
CREATE INDEX idx_pending_uploads_created_at ON pending_uploads (created_at);

CREATE TABLE upload_budgets (
    user_id uuid PRIMARY KEY,
    day date NOT NULL,
    bytes bigint NOT NULL CHECK (bytes >= 0)
);
