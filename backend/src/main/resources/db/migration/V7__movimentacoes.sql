-- Movimentações: dinheiro que entrou, saiu ou mudou de conta (com RLS).
-- Ver docs/database.md §3.4, §4 e §5. A coluna import_fingerprint entra na fase 7 (importação).
-- Movimentações nunca são apagadas, só canceladas (RN-08): o papel da aplicação não recebe DELETE.

CREATE TABLE transactions (
    id                     uuid          PRIMARY KEY DEFAULT uuidv7(),
    tenant_id              uuid          NOT NULL REFERENCES tenants (id),
    transaction_type       varchar(30)   NOT NULL,
    status                 varchar(30)   NOT NULL DEFAULT 'POSTED',
    financial_account_id   uuid          NOT NULL,
    destination_account_id uuid,
    category_id            uuid,
    amount                 numeric(15,2) NOT NULL,
    transaction_date       date          NOT NULL,
    description            varchar(255)  NOT NULL,
    payment_method         varchar(30),
    notes                  varchar(1000),
    created_by             uuid          NOT NULL REFERENCES users (id),
    canceled_at            timestamptz,
    canceled_by            uuid          REFERENCES users (id),
    cancel_reason          varchar(255),
    created_at             timestamptz   NOT NULL DEFAULT now(),
    updated_at             timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT transactions_tenant_id_key UNIQUE (tenant_id, id),
    CONSTRAINT transactions_account_fkey
        FOREIGN KEY (tenant_id, financial_account_id) REFERENCES financial_accounts (tenant_id, id),
    CONSTRAINT transactions_destination_account_fkey
        FOREIGN KEY (tenant_id, destination_account_id) REFERENCES financial_accounts (tenant_id, id),
    CONSTRAINT transactions_category_fkey
        FOREIGN KEY (tenant_id, category_id) REFERENCES categories (tenant_id, id),
    CONSTRAINT transactions_type_check
        CHECK (transaction_type IN ('INCOME', 'EXPENSE', 'TRANSFER')),
    CONSTRAINT transactions_status_check
        CHECK (status IN ('POSTED', 'CANCELED')),
    CONSTRAINT transactions_payment_method_check
        CHECK (payment_method IN ('PIX', 'BOLETO', 'DEBIT_CARD', 'CREDIT_CARD', 'CASH', 'BANK_TRANSFER',
                                  'AUTO_DEBIT', 'OTHER')),
    CONSTRAINT transactions_amount_check CHECK (amount > 0),
    CONSTRAINT transactions_destination_check
        CHECK ((transaction_type = 'TRANSFER') = (destination_account_id IS NOT NULL)),
    CONSTRAINT transactions_distinct_accounts_check
        CHECK (destination_account_id IS NULL OR destination_account_id <> financial_account_id),
    CONSTRAINT transactions_transfer_category_check
        CHECK (transaction_type <> 'TRANSFER' OR category_id IS NULL),
    CONSTRAINT transactions_canceled_at_check
        CHECK ((status = 'CANCELED') = (canceled_at IS NOT NULL)),
    CONSTRAINT transactions_canceled_info_check
        CHECK (status <> 'CANCELED' OR (canceled_by IS NOT NULL AND cancel_reason IS NOT NULL))
);

CREATE INDEX transactions_tenant_date_idx ON transactions (tenant_id, transaction_date DESC);
CREATE INDEX transactions_tenant_account_date_idx ON transactions (tenant_id, financial_account_id, transaction_date);
CREATE INDEX transactions_tenant_destination_idx ON transactions (tenant_id, destination_account_id)
    WHERE destination_account_id IS NOT NULL;
CREATE INDEX transactions_tenant_category_idx ON transactions (tenant_id, category_id);

ALTER TABLE transactions ENABLE ROW LEVEL SECURITY;
ALTER TABLE transactions FORCE ROW LEVEL SECURITY;

CREATE POLICY tenant_isolation ON transactions
    USING (tenant_id = app_current_tenant())
    WITH CHECK (tenant_id = app_current_tenant());
