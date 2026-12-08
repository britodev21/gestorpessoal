-- Recorrências e parcelamentos (boleto, carnê), com RLS, e a ligação dos lançamentos previstos com eles.
-- Ver docs/database.md §3.4, §3.5, §4 e §5, e docs/architecture.md §10.5.
-- Ficam para as fases seguintes: transaction_id (compra no cartão), loan_contract_id, principal_amount e
-- interest_amount (empréstimos).

CREATE TABLE recurrence_rules (
    id                   uuid          PRIMARY KEY DEFAULT uuidv7(),
    tenant_id            uuid          NOT NULL REFERENCES tenants (id),
    direction            varchar(10)   NOT NULL,
    description          varchar(255)  NOT NULL,
    amount               numeric(15,2) NOT NULL,
    category_id          uuid          NOT NULL,
    financial_account_id uuid,
    frequency            varchar(30)   NOT NULL,
    interval_count       integer       NOT NULL DEFAULT 1,
    start_date           date          NOT NULL,
    end_date             date,
    next_occurrence      date,
    is_active            boolean       NOT NULL DEFAULT true,
    created_by           uuid          NOT NULL REFERENCES users (id),
    created_at           timestamptz   NOT NULL DEFAULT now(),
    updated_at           timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT recurrence_rules_tenant_id_key UNIQUE (tenant_id, id),
    CONSTRAINT recurrence_rules_category_fkey
        FOREIGN KEY (tenant_id, category_id) REFERENCES categories (tenant_id, id),
    CONSTRAINT recurrence_rules_account_fkey
        FOREIGN KEY (tenant_id, financial_account_id) REFERENCES financial_accounts (tenant_id, id),
    CONSTRAINT recurrence_rules_direction_check CHECK (direction IN ('OUT', 'IN')),
    CONSTRAINT recurrence_rules_amount_check CHECK (amount > 0),
    CONSTRAINT recurrence_rules_frequency_check CHECK (frequency IN ('DAILY', 'WEEKLY', 'MONTHLY', 'YEARLY')),
    CONSTRAINT recurrence_rules_interval_check CHECK (interval_count BETWEEN 1 AND 99),
    CONSTRAINT recurrence_rules_end_date_check CHECK (end_date IS NULL OR end_date >= start_date)
);

CREATE INDEX recurrence_rules_tenant_next_idx ON recurrence_rules (tenant_id, next_occurrence) WHERE is_active;
CREATE INDEX recurrence_rules_tenant_category_idx ON recurrence_rules (tenant_id, category_id);

ALTER TABLE recurrence_rules ENABLE ROW LEVEL SECURITY;
ALTER TABLE recurrence_rules FORCE ROW LEVEL SECURITY;

CREATE POLICY tenant_isolation ON recurrence_rules
    USING (tenant_id = app_current_tenant())
    WITH CHECK (tenant_id = app_current_tenant());

CREATE TABLE installment_plans (
    id                   uuid          PRIMARY KEY DEFAULT uuidv7(),
    tenant_id            uuid          NOT NULL REFERENCES tenants (id),
    source_type          varchar(30)   NOT NULL DEFAULT 'MANUAL',
    description          varchar(255)  NOT NULL,
    total_amount         numeric(15,2) NOT NULL,
    installment_count    integer       NOT NULL,
    first_due_date       date          NOT NULL,
    category_id          uuid,
    financial_account_id uuid,
    status               varchar(30)   NOT NULL DEFAULT 'ACTIVE',
    canceled_at          timestamptz,
    cancel_reason        varchar(255),
    created_by           uuid          NOT NULL REFERENCES users (id),
    created_at           timestamptz   NOT NULL DEFAULT now(),
    updated_at           timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT installment_plans_tenant_id_key UNIQUE (tenant_id, id),
    CONSTRAINT installment_plans_category_fkey
        FOREIGN KEY (tenant_id, category_id) REFERENCES categories (tenant_id, id),
    CONSTRAINT installment_plans_account_fkey
        FOREIGN KEY (tenant_id, financial_account_id) REFERENCES financial_accounts (tenant_id, id),
    -- CREDIT_CARD e LOAN entram nas fases correspondentes
    CONSTRAINT installment_plans_source_type_check CHECK (source_type IN ('MANUAL')),
    CONSTRAINT installment_plans_category_check CHECK (source_type <> 'MANUAL' OR category_id IS NOT NULL),
    CONSTRAINT installment_plans_total_check CHECK (total_amount > 0),
    CONSTRAINT installment_plans_count_check CHECK (installment_count BETWEEN 1 AND 480),
    CONSTRAINT installment_plans_status_check CHECK (status IN ('ACTIVE', 'CANCELED')),
    CONSTRAINT installment_plans_canceled_at_check CHECK ((status = 'CANCELED') = (canceled_at IS NOT NULL)),
    CONSTRAINT installment_plans_cancel_reason_check CHECK (status <> 'CANCELED' OR cancel_reason IS NOT NULL)
);

CREATE INDEX installment_plans_tenant_category_idx ON installment_plans (tenant_id, category_id);

ALTER TABLE installment_plans ENABLE ROW LEVEL SECURITY;
ALTER TABLE installment_plans FORCE ROW LEVEL SECURITY;

CREATE POLICY tenant_isolation ON installment_plans
    USING (tenant_id = app_current_tenant())
    WITH CHECK (tenant_id = app_current_tenant());

-- Cronograma original e imutável do parcelamento (RN-30): só SELECT e INSERT (§5).
CREATE TABLE installments (
    id                  uuid          PRIMARY KEY DEFAULT uuidv7(),
    tenant_id           uuid          NOT NULL REFERENCES tenants (id),
    installment_plan_id uuid          NOT NULL,
    number              integer       NOT NULL,
    amount              numeric(15,2) NOT NULL,
    due_date            date          NOT NULL,
    created_at          timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT installments_tenant_id_key UNIQUE (tenant_id, id),
    CONSTRAINT installments_plan_number_key UNIQUE (installment_plan_id, number),
    CONSTRAINT installments_plan_fkey
        FOREIGN KEY (tenant_id, installment_plan_id) REFERENCES installment_plans (tenant_id, id),
    CONSTRAINT installments_number_check CHECK (number >= 1),
    CONSTRAINT installments_amount_check CHECK (amount > 0)
);

ALTER TABLE installments ENABLE ROW LEVEL SECURITY;
ALTER TABLE installments FORCE ROW LEVEL SECURITY;

CREATE POLICY tenant_isolation ON installments
    USING (tenant_id = app_current_tenant())
    WITH CHECK (tenant_id = app_current_tenant());

REVOKE UPDATE ON installments FROM ${app_role};

-- Lançamentos gerados por recorrência ou parcela (docs/database.md §3.4)
ALTER TABLE scheduled_entries
    ADD COLUMN recurrence_rule_id uuid,
    ADD COLUMN recurrence_date    date,
    ADD COLUMN installment_id     uuid,
    ADD CONSTRAINT scheduled_entries_recurrence_rule_fkey
        FOREIGN KEY (tenant_id, recurrence_rule_id) REFERENCES recurrence_rules (tenant_id, id),
    ADD CONSTRAINT scheduled_entries_installment_fkey
        FOREIGN KEY (tenant_id, installment_id) REFERENCES installments (tenant_id, id),
    ADD CONSTRAINT scheduled_entries_installment_key UNIQUE (installment_id),
    DROP CONSTRAINT scheduled_entries_source_type_check,
    -- INVOICE entra na fase 5
    ADD CONSTRAINT scheduled_entries_source_type_check
        CHECK (source_type IN ('MANUAL', 'RECURRENCE', 'INSTALLMENT')),
    ADD CONSTRAINT scheduled_entries_recurrence_check
        CHECK ((source_type = 'RECURRENCE') = (recurrence_rule_id IS NOT NULL AND recurrence_date IS NOT NULL)),
    ADD CONSTRAINT scheduled_entries_recurrence_pair_check
        CHECK ((recurrence_rule_id IS NULL) = (recurrence_date IS NULL)),
    ADD CONSTRAINT scheduled_entries_installment_check
        CHECK ((source_type = 'INSTALLMENT') = (installment_id IS NOT NULL)),
    -- Parcelamento é sempre a pagar (RN-37)
    ADD CONSTRAINT scheduled_entries_installment_direction_check
        CHECK (source_type <> 'INSTALLMENT' OR direction = 'OUT');

-- Cada ocorrência é gerada uma vez só, mesmo que depois seja cancelada (RN-22)
CREATE UNIQUE INDEX scheduled_entries_recurrence_occurrence_key
    ON scheduled_entries (recurrence_rule_id, recurrence_date) WHERE recurrence_rule_id IS NOT NULL;
