-- Lançamentos previstos (a pagar e a receber) e as alocações das quitações (com RLS).
-- Ver docs/database.md §3.4, §4 e §5, e docs/architecture.md §10.4.
-- As colunas de recorrência, parcelamento e fatura entram nas fases 4 e 5, junto com as tabelas a que apontam.

CREATE TABLE scheduled_entries (
    id                   uuid          PRIMARY KEY DEFAULT uuidv7(),
    tenant_id            uuid          NOT NULL REFERENCES tenants (id),
    direction            varchar(10)   NOT NULL,
    source_type          varchar(30)   NOT NULL DEFAULT 'MANUAL',
    status               varchar(30)   NOT NULL DEFAULT 'PENDING',
    description          varchar(255)  NOT NULL,
    amount               numeric(15,2) NOT NULL,
    issue_date           date,
    due_date             date          NOT NULL,
    category_id          uuid,
    financial_account_id uuid,
    notes                varchar(1000),
    created_by           uuid          NOT NULL REFERENCES users (id),
    canceled_at          timestamptz,
    cancel_reason        varchar(255),
    created_at           timestamptz   NOT NULL DEFAULT now(),
    updated_at           timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT scheduled_entries_tenant_id_key UNIQUE (tenant_id, id),
    CONSTRAINT scheduled_entries_category_fkey
        FOREIGN KEY (tenant_id, category_id) REFERENCES categories (tenant_id, id),
    CONSTRAINT scheduled_entries_account_fkey
        FOREIGN KEY (tenant_id, financial_account_id) REFERENCES financial_accounts (tenant_id, id),
    CONSTRAINT scheduled_entries_direction_check CHECK (direction IN ('OUT', 'IN')),
    -- RECURRENCE e INSTALLMENT entram na fase 4; INVOICE, na fase 5
    CONSTRAINT scheduled_entries_source_type_check CHECK (source_type IN ('MANUAL')),
    CONSTRAINT scheduled_entries_status_check
        CHECK (status IN ('PENDING', 'PARTIALLY_PAID', 'PAID', 'CANCELED')),
    CONSTRAINT scheduled_entries_amount_check CHECK (amount > 0),
    -- Sem fatura nesta fase, todo lançamento tem categoria (RN-18)
    CONSTRAINT scheduled_entries_category_check CHECK (category_id IS NOT NULL),
    CONSTRAINT scheduled_entries_canceled_at_check CHECK ((status = 'CANCELED') = (canceled_at IS NOT NULL)),
    CONSTRAINT scheduled_entries_cancel_reason_check CHECK (status <> 'CANCELED' OR cancel_reason IS NOT NULL)
);

CREATE INDEX scheduled_entries_tenant_open_due_idx ON scheduled_entries (tenant_id, due_date)
    WHERE status IN ('PENDING', 'PARTIALLY_PAID');
CREATE INDEX scheduled_entries_tenant_direction_status_due_idx
    ON scheduled_entries (tenant_id, direction, status, due_date);
CREATE INDEX scheduled_entries_tenant_category_idx ON scheduled_entries (tenant_id, category_id);
CREATE INDEX scheduled_entries_tenant_account_idx ON scheduled_entries (tenant_id, financial_account_id)
    WHERE financial_account_id IS NOT NULL;

ALTER TABLE scheduled_entries ENABLE ROW LEVEL SECURITY;
ALTER TABLE scheduled_entries FORCE ROW LEVEL SECURITY;

CREATE POLICY tenant_isolation ON scheduled_entries
    USING (tenant_id = app_current_tenant())
    WITH CHECK (tenant_id = app_current_tenant());

-- Liga a quitação (a movimentação) aos lançamentos que ela quita. Imutável: só SELECT e INSERT (§5).
CREATE TABLE payment_allocations (
    id                 uuid          PRIMARY KEY DEFAULT uuidv7(),
    tenant_id          uuid          NOT NULL REFERENCES tenants (id),
    transaction_id     uuid          NOT NULL,
    scheduled_entry_id uuid          NOT NULL,
    amount             numeric(15,2) NOT NULL,
    interest_amount    numeric(15,2) NOT NULL DEFAULT 0,
    discount_amount    numeric(15,2) NOT NULL DEFAULT 0,
    created_at         timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT payment_allocations_tenant_id_key UNIQUE (tenant_id, id),
    CONSTRAINT payment_allocations_transaction_entry_key UNIQUE (transaction_id, scheduled_entry_id),
    CONSTRAINT payment_allocations_transaction_fkey
        FOREIGN KEY (tenant_id, transaction_id) REFERENCES transactions (tenant_id, id),
    CONSTRAINT payment_allocations_entry_fkey
        FOREIGN KEY (tenant_id, scheduled_entry_id) REFERENCES scheduled_entries (tenant_id, id),
    CONSTRAINT payment_allocations_amount_check CHECK (amount > 0),
    CONSTRAINT payment_allocations_interest_check CHECK (interest_amount >= 0),
    -- Desconto de 100% não é pagamento, é cancelamento (RN-13)
    CONSTRAINT payment_allocations_discount_check CHECK (discount_amount >= 0 AND discount_amount < amount)
);

CREATE INDEX payment_allocations_tenant_entry_idx ON payment_allocations (tenant_id, scheduled_entry_id);

ALTER TABLE payment_allocations ENABLE ROW LEVEL SECURITY;
ALTER TABLE payment_allocations FORCE ROW LEVEL SECURITY;

CREATE POLICY tenant_isolation ON payment_allocations
    USING (tenant_id = app_current_tenant())
    WITH CHECK (tenant_id = app_current_tenant());

REVOKE UPDATE ON payment_allocations FROM ${app_role};
