-- Cartão de crédito básico: cartões, faturas e itens, com RLS; a compra parcelada e o lançamento da fatura.
-- Ver docs/database.md §3.3, §3.4, §3.5, §3.8, §4 e §5, e docs/architecture.md §10.6.
-- credit_cards não tem is_active: arquivar e reativar são os da conta (docs/database.md §3.8).

ALTER TABLE financial_accounts
    DROP CONSTRAINT financial_accounts_type_check,
    ADD CONSTRAINT financial_accounts_type_check CHECK (account_type IN ('BANK', 'WALLET', 'CASH', 'CREDIT_CARD'));

CREATE TABLE credit_cards (
    id                   uuid          PRIMARY KEY DEFAULT uuidv7(),
    tenant_id            uuid          NOT NULL REFERENCES tenants (id),
    financial_account_id uuid          NOT NULL,
    brand                varchar(30)   NOT NULL,
    credit_limit         numeric(15,2) NOT NULL,
    closing_day          smallint      NOT NULL,
    due_day              smallint      NOT NULL,
    created_at           timestamptz   NOT NULL DEFAULT now(),
    updated_at           timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT credit_cards_tenant_id_key UNIQUE (tenant_id, id),
    CONSTRAINT credit_cards_account_key UNIQUE (financial_account_id),
    CONSTRAINT credit_cards_account_fkey
        FOREIGN KEY (tenant_id, financial_account_id) REFERENCES financial_accounts (tenant_id, id),
    CONSTRAINT credit_cards_brand_check
        CHECK (brand IN ('VISA', 'MASTERCARD', 'ELO', 'AMEX', 'HIPERCARD', 'OTHER')),
    CONSTRAINT credit_cards_limit_check CHECK (credit_limit >= 0),
    CONSTRAINT credit_cards_closing_day_check CHECK (closing_day BETWEEN 1 AND 31),
    CONSTRAINT credit_cards_due_day_check CHECK (due_day BETWEEN 1 AND 31)
);

ALTER TABLE credit_cards ENABLE ROW LEVEL SECURITY;
ALTER TABLE credit_cards FORCE ROW LEVEL SECURITY;

CREATE POLICY tenant_isolation ON credit_cards
    USING (tenant_id = app_current_tenant())
    WITH CHECK (tenant_id = app_current_tenant());

CREATE TABLE invoices (
    id              uuid          PRIMARY KEY DEFAULT uuidv7(),
    tenant_id       uuid          NOT NULL REFERENCES tenants (id),
    credit_card_id  uuid          NOT NULL,
    reference_month date          NOT NULL,
    closing_date    date          NOT NULL,
    due_date        date          NOT NULL,
    total_amount    numeric(15,2) NOT NULL DEFAULT 0,
    created_at      timestamptz   NOT NULL DEFAULT now(),
    updated_at      timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT invoices_tenant_id_key UNIQUE (tenant_id, id),
    CONSTRAINT invoices_card_month_key UNIQUE (credit_card_id, reference_month),
    CONSTRAINT invoices_card_fkey
        FOREIGN KEY (tenant_id, credit_card_id) REFERENCES credit_cards (tenant_id, id),
    CONSTRAINT invoices_reference_month_check CHECK (EXTRACT(DAY FROM reference_month) = 1),
    CONSTRAINT invoices_total_check CHECK (total_amount >= 0)
);

ALTER TABLE invoices ENABLE ROW LEVEL SECURITY;
ALTER TABLE invoices FORCE ROW LEVEL SECURITY;

CREATE POLICY tenant_isolation ON invoices
    USING (tenant_id = app_current_tenant())
    WITH CHECK (tenant_id = app_current_tenant());

-- installment_plans: a compra parcelada no cartão (RN-95)
ALTER TABLE installment_plans
    ADD COLUMN transaction_id uuid,
    ADD CONSTRAINT installment_plans_transaction_fkey
        FOREIGN KEY (tenant_id, transaction_id) REFERENCES transactions (tenant_id, id),
    ADD CONSTRAINT installment_plans_transaction_key UNIQUE (transaction_id),
    DROP CONSTRAINT installment_plans_source_type_check,
    -- LOAN entra na fase de empréstimos
    ADD CONSTRAINT installment_plans_source_type_check CHECK (source_type IN ('MANUAL', 'CREDIT_CARD')),
    ADD CONSTRAINT installment_plans_card_check
        CHECK ((source_type = 'CREDIT_CARD') = (transaction_id IS NOT NULL));

-- Item da fatura: só SELECT e INSERT; a compra cancelada deixa de contar, mas o item fica (RN-98, §5)
CREATE TABLE invoice_items (
    id             uuid          PRIMARY KEY DEFAULT uuidv7(),
    tenant_id      uuid          NOT NULL REFERENCES tenants (id),
    invoice_id     uuid          NOT NULL,
    transaction_id uuid          NOT NULL,
    installment_id uuid,
    amount         numeric(15,2) NOT NULL,
    created_at     timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT invoice_items_tenant_id_key UNIQUE (tenant_id, id),
    CONSTRAINT invoice_items_installment_key UNIQUE (installment_id),
    CONSTRAINT invoice_items_invoice_fkey
        FOREIGN KEY (tenant_id, invoice_id) REFERENCES invoices (tenant_id, id),
    CONSTRAINT invoice_items_transaction_fkey
        FOREIGN KEY (tenant_id, transaction_id) REFERENCES transactions (tenant_id, id),
    CONSTRAINT invoice_items_installment_fkey
        FOREIGN KEY (tenant_id, installment_id) REFERENCES installments (tenant_id, id),
    CONSTRAINT invoice_items_amount_check CHECK (amount > 0)
);

-- À vista: um item só por compra
CREATE UNIQUE INDEX invoice_items_single_key ON invoice_items (transaction_id) WHERE installment_id IS NULL;
CREATE INDEX invoice_items_tenant_transaction_idx ON invoice_items (tenant_id, transaction_id);
CREATE INDEX invoice_items_invoice_idx ON invoice_items (invoice_id);

ALTER TABLE invoice_items ENABLE ROW LEVEL SECURITY;
ALTER TABLE invoice_items FORCE ROW LEVEL SECURITY;

CREATE POLICY tenant_isolation ON invoice_items
    USING (tenant_id = app_current_tenant())
    WITH CHECK (tenant_id = app_current_tenant());

REVOKE UPDATE ON invoice_items FROM ${app_role};

-- Lançamento a pagar da fatura (RN-94): sem categoria e sempre a pagar
ALTER TABLE scheduled_entries
    ADD COLUMN invoice_id uuid,
    ADD CONSTRAINT scheduled_entries_invoice_fkey
        FOREIGN KEY (tenant_id, invoice_id) REFERENCES invoices (tenant_id, id),
    ADD CONSTRAINT scheduled_entries_invoice_key UNIQUE (invoice_id),
    DROP CONSTRAINT scheduled_entries_source_type_check,
    ADD CONSTRAINT scheduled_entries_source_type_check
        CHECK (source_type IN ('MANUAL', 'RECURRENCE', 'INSTALLMENT', 'INVOICE')),
    DROP CONSTRAINT scheduled_entries_category_check,
    ADD CONSTRAINT scheduled_entries_invoice_check CHECK ((source_type = 'INVOICE') = (invoice_id IS NOT NULL)),
    ADD CONSTRAINT scheduled_entries_category_check CHECK ((source_type = 'INVOICE') = (category_id IS NULL)),
    DROP CONSTRAINT scheduled_entries_installment_direction_check,
    ADD CONSTRAINT scheduled_entries_out_only_check
        CHECK (source_type NOT IN ('INSTALLMENT', 'INVOICE') OR direction = 'OUT');
