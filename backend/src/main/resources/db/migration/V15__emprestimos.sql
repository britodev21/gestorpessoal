-- Fase 10 — Empréstimos e financiamentos (docs/architecture.md §10.13, RN-100 a RN-106, docs/database.md §3.9).

-- Recebimento do empréstimo (RN-101): soma ao saldo da conta, sem categoria, e não é receita.
ALTER TABLE transactions DROP CONSTRAINT transactions_type_check;
ALTER TABLE transactions ADD CONSTRAINT transactions_type_check
    CHECK (transaction_type IN ('INCOME', 'EXPENSE', 'TRANSFER', 'OPENING_BALANCE', 'REFUND', 'LOAN_DISBURSEMENT'));
ALTER TABLE transactions ADD CONSTRAINT transactions_loan_disbursement_check
    CHECK (transaction_type <> 'LOAN_DISBURSEMENT' OR category_id IS NULL);

CREATE TABLE loan_contracts (
    id                          uuid          PRIMARY KEY DEFAULT uuidv7(),
    tenant_id                   uuid          NOT NULL REFERENCES tenants (id),
    name                        varchar(100)  NOT NULL,
    lender                      varchar(100),
    principal_amount            numeric(15,2) NOT NULL,
    amortization_system         varchar(20)   NOT NULL,
    interest_rate               numeric(10,6),
    installment_amount          numeric(15,2),
    total_installments          integer       NOT NULL,
    start_date                  date          NOT NULL,
    first_due_date              date          NOT NULL,
    category_id                 uuid          NOT NULL,
    financial_account_id        uuid,
    disbursement_transaction_id uuid,
    status                      varchar(30)   NOT NULL DEFAULT 'ACTIVE',
    canceled_at                 timestamptz,
    cancel_reason               varchar(255),
    notes                       varchar(1000),
    created_by                  uuid          NOT NULL REFERENCES users (id),
    created_at                  timestamptz   NOT NULL DEFAULT now(),
    updated_at                  timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT loan_contracts_tenant_id_key UNIQUE (tenant_id, id),
    CONSTRAINT loan_contracts_category_fkey
        FOREIGN KEY (tenant_id, category_id) REFERENCES categories (tenant_id, id),
    CONSTRAINT loan_contracts_account_fkey
        FOREIGN KEY (tenant_id, financial_account_id) REFERENCES financial_accounts (tenant_id, id),
    CONSTRAINT loan_contracts_disbursement_fkey
        FOREIGN KEY (tenant_id, disbursement_transaction_id) REFERENCES transactions (tenant_id, id),
    CONSTRAINT loan_contracts_principal_check CHECK (principal_amount > 0),
    CONSTRAINT loan_contracts_system_check CHECK (amortization_system IN ('PRICE', 'SAC', 'FIXED')),
    CONSTRAINT loan_contracts_rate_check CHECK (interest_rate IS NULL OR interest_rate >= 0),
    CONSTRAINT loan_contracts_rate_system_check
        CHECK ((amortization_system = 'FIXED') = (interest_rate IS NULL)),
    CONSTRAINT loan_contracts_installment_check
        CHECK ((amortization_system = 'FIXED') = (installment_amount IS NOT NULL)
               AND (installment_amount IS NULL OR installment_amount > 0)),
    CONSTRAINT loan_contracts_count_check CHECK (total_installments BETWEEN 1 AND 480),
    CONSTRAINT loan_contracts_disbursement_account_check
        CHECK (disbursement_transaction_id IS NULL OR financial_account_id IS NOT NULL),
    CONSTRAINT loan_contracts_status_check CHECK (status IN ('ACTIVE', 'CANCELED')),
    CONSTRAINT loan_contracts_canceled_check
        CHECK ((status = 'CANCELED') = (canceled_at IS NOT NULL AND cancel_reason IS NOT NULL))
);

CREATE INDEX loan_contracts_tenant_created_idx ON loan_contracts (tenant_id, created_at DESC);

ALTER TABLE loan_contracts ENABLE ROW LEVEL SECURITY;
ALTER TABLE loan_contracts FORCE ROW LEVEL SECURITY;

CREATE POLICY tenant_isolation ON loan_contracts
    USING (tenant_id = app_current_tenant())
    WITH CHECK (tenant_id = app_current_tenant());

-- O plano do contrato (RN-100): parcelas com lançamentos a pagar, como o manual, ligado ao contrato.
ALTER TABLE installment_plans ADD COLUMN loan_contract_id uuid;
ALTER TABLE installment_plans ADD CONSTRAINT installment_plans_loan_fkey
    FOREIGN KEY (tenant_id, loan_contract_id) REFERENCES loan_contracts (tenant_id, id);
ALTER TABLE installment_plans ADD CONSTRAINT installment_plans_loan_key UNIQUE (loan_contract_id);
ALTER TABLE installment_plans DROP CONSTRAINT installment_plans_source_type_check;
ALTER TABLE installment_plans ADD CONSTRAINT installment_plans_source_type_check
    CHECK (source_type IN ('MANUAL', 'CREDIT_CARD', 'LOAN'));
ALTER TABLE installment_plans ADD CONSTRAINT installment_plans_loan_check
    CHECK ((source_type = 'LOAN') = (loan_contract_id IS NOT NULL));
ALTER TABLE installment_plans DROP CONSTRAINT installment_plans_category_check;
ALTER TABLE installment_plans ADD CONSTRAINT installment_plans_category_check
    CHECK (source_type NOT IN ('MANUAL', 'LOAN') OR category_id IS NOT NULL);

-- Amortização e juros de cada parcela, quando o sistema os calcula (RN-103).
ALTER TABLE installments ADD COLUMN principal_amount numeric(15,2);
ALTER TABLE installments ADD COLUMN interest_amount numeric(15,2);
ALTER TABLE installments ADD CONSTRAINT installments_split_check
    CHECK ((principal_amount IS NULL) = (interest_amount IS NULL)
           AND (principal_amount IS NULL OR (principal_amount >= 0 AND interest_amount >= 0
                                             AND principal_amount + interest_amount = amount)));
