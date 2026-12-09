-- Importação de extrato: lotes e linhas, com RLS, e o fingerprint das movimentações importadas.
-- Ver docs/database.md §3.4 e §3.6, docs/business-rules.md RN-50 a RN-59 e docs/architecture.md §10.9.
-- Na revisão a linha pode ficar incompleta (transferência sem a outra conta, despesa sem categoria): a confirmação
-- é que exige o que cada tipo pede (RN-56). Aqui só se garante que nada sobra fora do tipo.

ALTER TABLE transactions ADD COLUMN import_fingerprint char(64);

-- O fingerprint já inclui a conta do extrato, que numa transferência de entrada é o destino (RN-54).
CREATE UNIQUE INDEX transactions_import_fingerprint_key
    ON transactions (tenant_id, import_fingerprint) WHERE import_fingerprint IS NOT NULL;

CREATE TABLE import_batches (
    id                   uuid          PRIMARY KEY DEFAULT uuidv7(),
    tenant_id            uuid          NOT NULL REFERENCES tenants (id),
    financial_account_id uuid          NOT NULL,
    file_name            varchar(255)  NOT NULL,
    file_type            varchar(30)   NOT NULL,
    file_sha256          char(64)      NOT NULL,
    status               varchar(30)   NOT NULL DEFAULT 'PROCESSING',
    column_mapping       jsonb,
    total_rows           integer       NOT NULL DEFAULT 0,
    valid_rows           integer       NOT NULL DEFAULT 0,
    invalid_rows         integer       NOT NULL DEFAULT 0,
    duplicate_rows       integer       NOT NULL DEFAULT 0,
    error_message        varchar(1000),
    created_by           uuid          NOT NULL REFERENCES users (id),
    confirmed_at         timestamptz,
    created_at           timestamptz   NOT NULL DEFAULT now(),
    updated_at           timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT import_batches_tenant_id_key UNIQUE (tenant_id, id),
    CONSTRAINT import_batches_account_fkey
        FOREIGN KEY (tenant_id, financial_account_id) REFERENCES financial_accounts (tenant_id, id),
    CONSTRAINT import_batches_file_type_check CHECK (file_type IN ('CSV', 'XLSX')),
    CONSTRAINT import_batches_status_check
        CHECK (status IN ('PROCESSING', 'READY', 'CONFIRMED', 'CANCELED', 'FAILED')),
    CONSTRAINT import_batches_counts_check
        CHECK (total_rows >= 0 AND valid_rows >= 0 AND invalid_rows >= 0 AND duplicate_rows >= 0)
);

-- O mesmo arquivo para a mesma conta só uma vez enquanto o lote está vivo (RN-53).
CREATE UNIQUE INDEX import_batches_active_file_key
    ON import_batches (tenant_id, financial_account_id, file_sha256)
    WHERE status IN ('PROCESSING', 'READY', 'CONFIRMED');
CREATE INDEX import_batches_tenant_created_idx ON import_batches (tenant_id, created_at DESC);

ALTER TABLE import_batches ENABLE ROW LEVEL SECURITY;
ALTER TABLE import_batches FORCE ROW LEVEL SECURITY;

CREATE POLICY tenant_isolation ON import_batches
    USING (tenant_id = app_current_tenant())
    WITH CHECK (tenant_id = app_current_tenant());

CREATE TABLE import_rows (
    id                     uuid          PRIMARY KEY DEFAULT uuidv7(),
    tenant_id              uuid          NOT NULL REFERENCES tenants (id),
    import_batch_id        uuid          NOT NULL,
    row_number             integer       NOT NULL,
    raw_data               jsonb         NOT NULL,
    transaction_date       date,
    description            varchar(255),
    amount                 numeric(15,2),
    direction              varchar(10),
    row_type               varchar(30),
    category_id            uuid,
    counterpart_account_id uuid,
    scheduled_entry_id     uuid,
    fingerprint            char(64),
    status                 varchar(30)   NOT NULL DEFAULT 'PENDING',
    possible_duplicate     boolean       NOT NULL DEFAULT false,
    errors                 jsonb,
    transaction_id         uuid,
    created_at             timestamptz   NOT NULL DEFAULT now(),
    updated_at             timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT import_rows_tenant_id_key UNIQUE (tenant_id, id),
    CONSTRAINT import_rows_batch_row_key UNIQUE (import_batch_id, row_number),
    CONSTRAINT import_rows_transaction_key UNIQUE (transaction_id),
    CONSTRAINT import_rows_batch_fkey
        FOREIGN KEY (tenant_id, import_batch_id) REFERENCES import_batches (tenant_id, id),
    CONSTRAINT import_rows_category_fkey
        FOREIGN KEY (tenant_id, category_id) REFERENCES categories (tenant_id, id),
    CONSTRAINT import_rows_counterpart_fkey
        FOREIGN KEY (tenant_id, counterpart_account_id) REFERENCES financial_accounts (tenant_id, id),
    CONSTRAINT import_rows_entry_fkey
        FOREIGN KEY (tenant_id, scheduled_entry_id) REFERENCES scheduled_entries (tenant_id, id),
    CONSTRAINT import_rows_transaction_fkey
        FOREIGN KEY (tenant_id, transaction_id) REFERENCES transactions (tenant_id, id),
    CONSTRAINT import_rows_row_number_check CHECK (row_number >= 1),
    CONSTRAINT import_rows_amount_check CHECK (amount IS NULL OR amount > 0),
    CONSTRAINT import_rows_direction_check CHECK (direction IS NULL OR direction IN ('IN', 'OUT')),
    CONSTRAINT import_rows_type_check
        CHECK (row_type IS NULL OR row_type IN ('INCOME', 'EXPENSE', 'TRANSFER', 'SETTLEMENT')),
    CONSTRAINT import_rows_status_check
        CHECK (status IN ('PENDING', 'VALID', 'INVALID', 'DUPLICATE', 'IGNORED', 'IMPORTED')),
    CONSTRAINT import_rows_type_direction_check CHECK (row_type IS NULL OR direction IS NOT NULL),
    CONSTRAINT import_rows_income_check CHECK (row_type IS DISTINCT FROM 'INCOME' OR direction = 'IN'),
    CONSTRAINT import_rows_expense_check CHECK (row_type IS DISTINCT FROM 'EXPENSE' OR direction = 'OUT'),
    CONSTRAINT import_rows_counterpart_check
        CHECK (counterpart_account_id IS NULL OR row_type IS NOT DISTINCT FROM 'TRANSFER'),
    CONSTRAINT import_rows_entry_check
        CHECK (scheduled_entry_id IS NULL OR row_type IS NOT DISTINCT FROM 'SETTLEMENT'),
    CONSTRAINT import_rows_category_check
        CHECK (category_id IS NULL OR row_type IN ('INCOME', 'EXPENSE')),
    CONSTRAINT import_rows_imported_check CHECK ((status = 'IMPORTED') = (transaction_id IS NOT NULL))
);

CREATE INDEX import_rows_tenant_batch_idx ON import_rows (tenant_id, import_batch_id, row_number);

ALTER TABLE import_rows ENABLE ROW LEVEL SECURITY;
ALTER TABLE import_rows FORCE ROW LEVEL SECURITY;

CREATE POLICY tenant_isolation ON import_rows
    USING (tenant_id = app_current_tenant())
    WITH CHECK (tenant_id = app_current_tenant());
